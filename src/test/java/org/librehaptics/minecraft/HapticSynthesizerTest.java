package org.librehaptics.minecraft;

import org.junit.jupiter.api.Test;
import org.librehaptics.minecraft.haptics.HapticSynthesizer;
import org.librehaptics.minecraft.protocol.*;
import org.librehaptics.minecraft.spatial.TcsProjection;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HapticSynthesizerTest {

    @Test
    void allDamageKindsSynthesizeValidPacketsWithExplicitEmsFlagsAndNoPenetrationBit() {
        TcsProjection.HitPoint frontHit = new TcsProjection.HitPoint(0f, 0.2f, 1.0f, LHZoneHint.TORSO, false);
        for (HapticSynthesizer.DamageKind kind : HapticSynthesizer.DamageKind.values()) {
            List<LHEventPacket> packets = HapticSynthesizer.damage(kind, 6.0f, frontHit, 1.0f);
            assertFalse(packets.isEmpty(), "DamageKind " + kind + " must emit at least one packet");
            int batchHash = packets.get(0).effectHash();
            assertNotEquals(0, batchHash, "DamageKind " + kind + " must stamp a non-zero effect_hash");
            for (LHEventPacket p : packets) {
                assertEquals(LHBusId.CRITICAL_IMPACT, p.busId());
                assertEquals(LHPayloadType.PARAMETRIC, p.payloadType());
                assertEquals(0, p.flags() & LHFlags.PENETRATION,
                        "DamageKind " + kind + " MUST NOT set PENETRATION on PARAMETRIC payload (ABI v1.1)");
                assertEquals(batchHash, p.effectHash(),
                        "All packets in DamageKind " + kind + " batch must share the same effect_hash for deduplication");
                assertTrue(p.energy() > 0.1f, "Energy must be positive for " + kind);
                assertTrue(p.spreadRadius() >= 0.42f, "Spread must match adaptive 4x5 topology for " + kind);
                boolean hasPrefer = (p.flags() & LHFlags.PREFER_EMS) != 0;
                boolean hasSuppress = (p.flags() & LHFlags.SUPPRESS_EMS) != 0;
                assertTrue(hasPrefer ^ hasSuppress, "DamageKind " + kind + " must explicitly set either PREFER_EMS or SUPPRESS_EMS");
                if (p.zoneHint() == LHZoneHint.TORSO || p.zoneHint() == LHZoneHint.HEAD || p.zoneHint() == LHZoneHint.FEET) {
                    assertEquals(0, p.flags() & LHFlags.PREFER_EMS,
                            "Safety invariant: TORSO/HEAD/FEET must NEVER set PREFER_EMS (" + kind + ")");
                }
            }
        }
    }

    @Test
    void projectileDamageOmitsPenetrationAndHandlesHeadshotCleanly() {
        TcsProjection.HitPoint chestHit = new TcsProjection.HitPoint(0f, 0.25f, 1.0f, LHZoneHint.TORSO, false);
        List<LHEventPacket> bodyPkts = HapticSynthesizer.damage(HapticSynthesizer.DamageKind.PROJECTILE, 2.0f, chestHit, 1.0f);
        assertEquals(1, bodyPkts.size());
        LHEventPacket body = bodyPkts.get(0);
        assertEquals(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS, body.flags(),
                "Light 2-HP PROJECTILE torso hit must set ACTIVE_BRAKING | SUPPRESS_EMS without PENETRATION or PREFER_EMS");
        assertTrue(body.energy() >= 0.35f && body.energy() <= 0.70f,
                "Light 2-HP projectile hit scales proportionally for Loom v2 (actual=" + body.energy() + ")");
        assertTrue(body.decayMs() >= 115.0f, "Projectile decay must exceed ERM spin-up window (>= 115ms)");
        assertEquals(LHEffectHash.fnv1a32(HapticSynthesizer.FX_DAMAGE_PROJECTILE), body.effectHash());

        TcsProjection.HitPoint headHit = new TcsProjection.HitPoint(0f, TcsProjection.HEAD_Y, 0.75f, LHZoneHint.HEAD, true);
        List<LHEventPacket> headPkts = HapticSynthesizer.damage(HapticSynthesizer.DamageKind.PROJECTILE, 10.0f, headHit, 1.0f);
        assertEquals(2, headPkts.size(), "Headshot must emit HEAD + companion upper-chest collarbone cue");
        LHEventPacket head = headPkts.get(0);
        LHEventPacket collar = headPkts.get(1);
        assertEquals(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS | LHFlags.HEADSHOT | LHFlags.BYPASS_LIMITER, head.flags(),
                "Heavy PROJECTILE headshot must set ACTIVE_BRAKING | SUPPRESS_EMS | HEADSHOT | BYPASS_LIMITER");
        assertEquals(LHZoneHint.TORSO, collar.zoneHint());
        assertNotEquals(0, collar.flags() & LHFlags.SUPPRESS_EMS);
        assertEquals(LHEffectHash.fnv1a32(HapticSynthesizer.FX_DAMAGE_HEADSHOT), head.effectHash());
        assertEquals(head.effectHash(), collar.effectHash(), "Headshot packets must share effect_hash");
    }

    @Test
    void underwaterSwimmingIsFullVestMinimalWhisperAndLowAirIsGentle() {
        LHEventPacket swim = HapticSynthesizer.swimStroke(1.0f, 1.0f).get(0);
        assertEquals(0.0f, swim.entryPosX(), 1e-4f, "Symmetrical full-vest swim cue sits at center X=0");
        assertEquals(0.0f, swim.entryPosY(), 1e-4f, "Symmetrical full-vest swim cue sits at center Y=0");
        assertEquals(0.0f, swim.entryPosZ(), 1e-4f, "Symmetrical full-vest swim cue sits at center Z=0");
        assertTrue(swim.spreadRadius() >= 2.0f, "Swim spread must wrap all torso motors symmetrically");
        assertTrue(swim.energy() >= 0.08f && swim.energy() <= 0.14f, "Swim energy must stay at minimal underwater whisper level (actual=" + swim.energy() + ")");
        assertEquals(0.06f, swim.attackSharpness(), 1e-4f);
        assertEquals(LHWaveShape.SINE, swim.waveShape());
        assertNotEquals(0, swim.flags() & LHFlags.SUPPRESS_EMS);
        assertEquals(LHFlags.REPLACE_BY_HASH, swim.flags() & LHFlags.REPLACE_BY_HASH);
        assertEquals(0, swim.flags() & LHFlags.SUSTAINED, "Slow 420ms swimStroke must NOT set SUSTAINED");

        LHEventPacket lowAir = HapticSynthesizer.lowAirPulse(0.1f, 1.0f).get(0);
        assertTrue(lowAir.spreadRadius() < 0.80f, "LowAirPulse spread must stay localized (< 0.80)");
        assertTrue(lowAir.energy() <= 0.35f, "LowAirPulse must stay gentle");

        LHEventPacket splash = HapticSynthesizer.waterSplash(0.5f, 1.0f).get(0);
        assertEquals(LHEffectHash.fnv1a32(HapticSynthesizer.FX_WATER_SPLASH), splash.effectHash());
        assertNotEquals(0, splash.flags() & LHFlags.SUPPRESS_EMS);
    }

    @Test
    void heartbeatUsesCanonicalAbiV11UpperLeftChestCoordinates() {
        LHEventPacket lub = HapticSynthesizer.heartbeatBeat(true, 0.2f, 1.0f).get(0);
        LHEventPacket dub = HapticSynthesizer.heartbeatBeat(false, 0.2f, 1.0f).get(0);

        for (LHEventPacket beat : List.of(lub, dub)) {
            assertEquals(LHBusId.PLAYER_VITALS, beat.busId());
            assertEquals(LHZoneHint.TORSO, beat.zoneHint());
            assertEquals(-0.30f, beat.entryPosX(), 1e-5f, "Heartbeat X must be canonical -0.30");
            assertEquals(0.65f, beat.entryPosY(), 1e-5f, "Heartbeat Y must be canonical 0.65 (rows R0+R1)");
            assertEquals(0.95f, beat.entryPosZ(), 1e-5f, "Heartbeat Z must be canonical 0.95");
            assertEquals(0.42f, beat.spreadRadius(), 1e-5f, "Heartbeat spread must be canonical 0.42");
            assertNotEquals(0, beat.flags() & LHFlags.SUPPRESS_EMS);
            assertEquals(0, beat.flags() & LHFlags.PREFER_EMS);
        }
        assertEquals(LHEffectHash.fnv1a32(HapticSynthesizer.FX_HEARTBEAT_LUB), lub.effectHash());
        assertEquals(LHEffectHash.fnv1a32(HapticSynthesizer.FX_HEARTBEAT_DUB), dub.effectHash());
        assertNotEquals(lub.effectHash(), dub.effectHash());
    }

    @Test
    void lateralFlankDamageEmitsSingleCleanCylinderPacket() {
        TcsProjection.HitPoint rightFlank = TcsProjection.projectWorldDelta(-3.0, 0.0, 0.0, 0.0f, true);
        List<LHEventPacket> packets = HapticSynthesizer.damage(HapticSynthesizer.DamageKind.MELEE, 8.0f, rightFlank, 1.0f);
        assertEquals(1, packets.size(), "Lateral flank must emit 1 clean packet (engine handles flank spanning)");
        LHEventPacket p = packets.get(0);
        assertEquals(LHZoneHint.TORSO, p.zoneHint());
        assertEquals(1.0f, p.entryPosX(), 1e-4f);
        assertEquals(0.0f, p.entryPosZ(), 1e-4f);
        assertEquals(0, p.flags() & LHFlags.PREFER_EMS, "Torso flank hit must NEVER set PREFER_EMS");
        assertNotEquals(0, p.flags() & LHFlags.SUPPRESS_EMS);
    }

    @Test
    void weaponsTargetCalibratedTrueGearAndOwoArmCoordinatesWithSharedBatchHashes() {
        List<LHEventPacket> sword = HapticSynthesizer.meleeHit(true, HapticSynthesizer.WeaponKind.SWORD, 1.0f, true, 1.0f);
        assertEquals(2, sword.size());
        LHEventPacket arm = sword.get(0);
        assertEquals(LHZoneHint.ARM_RIGHT, arm.zoneHint());
        assertEquals(TcsProjection.ARM_X, arm.entryPosX(), 1e-4f);
        assertEquals(TcsProjection.ARM_Y, arm.entryPosY(), 1e-4f);
        assertEquals(TcsProjection.ARM_Z, arm.entryPosZ(), 1e-4f);
        assertNotEquals(0, arm.flags() & LHFlags.PREFER_EMS, "Sword hit arm must explicitly set PREFER_EMS");
        assertNotEquals(0, sword.get(1).flags() & LHFlags.SUPPRESS_EMS, "Companion shoulder vest pulse must set SUPPRESS_EMS");
        assertEquals(arm.effectHash(), sword.get(1).effectHash(), "Multi-zone sword batch must share effect_hash");

        List<LHEventPacket> leftShield = HapticSynthesizer.shieldBlock(false, 1.0f);
        assertEquals(LHZoneHint.ARM_LEFT, leftShield.get(0).zoneHint());
        assertEquals(-TcsProjection.ARM_X, leftShield.get(0).entryPosX(), 1e-4f);
        assertNotEquals(0, leftShield.get(0).flags() & LHFlags.PREFER_EMS);
        assertEquals(leftShield.get(0).effectHash(), leftShield.get(1).effectHash());

        List<LHEventPacket> bow = HapticSynthesizer.bowRelease(true, 1.0f, 1.0f);
        assertNotEquals(0, bow.get(0).flags() & LHFlags.PREFER_EMS);
        assertNotEquals(0, bow.get(1).flags() & LHFlags.SUPPRESS_EMS);
        assertEquals(bow.get(0).effectHash(), bow.get(1).effectHash());

        List<LHEventPacket> crossbow = HapticSynthesizer.crossbowFire(true, 1.0f);
        assertNotEquals(0, crossbow.get(0).flags() & LHFlags.PREFER_EMS);
        assertEquals(crossbow.get(0).effectHash(), crossbow.get(1).effectHash());
        assertTrue(crossbow.get(0).energy() <= 1.05f, "Rebalanced crossbow recoil must leave headroom for incoming damage");

        List<LHEventPacket> bowNonCrit = HapticSynthesizer.meleeHit(true, HapticSynthesizer.WeaponKind.SWORD, 1.0f, false, 1.0f);
        assertTrue(bowNonCrit.get(0).energy() <= 0.80f, "Standing sword hit must stay below the 0.80 soft-clip knee");

        List<LHEventPacket> riptide = HapticSynthesizer.riptideLaunch(true, 1.0f);
        assertEquals(2, riptide.size());
        assertEquals(LHZoneHint.TORSO, riptide.get(0).zoneHint());
        assertNotEquals(0, riptide.get(0).flags() & LHFlags.SUPPRESS_EMS);
        assertEquals(LHZoneHint.ARM_RIGHT, riptide.get(1).zoneHint());
        assertNotEquals(0, riptide.get(1).flags() & LHFlags.PREFER_EMS);
        assertEquals(riptide.get(0).effectHash(), riptide.get(1).effectHash());
        assertEquals(LHEffectHash.fnv1a32(HapticSynthesizer.FX_RIPTIDE_LAUNCH), riptide.get(0).effectHash());
    }

    @Test
    void allSynthesizedEventsEnforceAbiV11InvariantsAndZeroHashCollisions() {
        // Verify zero FNV-1a collisions across the entire effect catalog
        Set<Integer> uniqueHashes = new HashSet<>();
        for (String name : HapticSynthesizer.ALL_EFFECT_NAMES) {
            int hash = LHEffectHash.fnv1a32(name);
            assertNotEquals(0, hash, "Effect name '" + name + "' must produce non-zero hash");
            assertTrue(uniqueHashes.add(hash), "Hash collision detected for effect '" + name + "' (" + LHEffectHash.toHex(hash) + ")");
        }

        // Collect representative batches from EVERY synthesizer method
        List<List<LHEventPacket>> batches = new ArrayList<>();
        TcsProjection.HitPoint front = new TcsProjection.HitPoint(0f, 0.2f, 1.0f, LHZoneHint.TORSO, false);
        TcsProjection.HitPoint head = new TcsProjection.HitPoint(0f, TcsProjection.HEAD_Y, 0.7f, LHZoneHint.HEAD, true);
        for (HapticSynthesizer.DamageKind kind : HapticSynthesizer.DamageKind.values()) {
            batches.add(HapticSynthesizer.damage(kind, 8f, front, 1f));
        }
        batches.add(HapticSynthesizer.damage(HapticSynthesizer.DamageKind.PROJECTILE, 8f, head, 1f));
        batches.add(HapticSynthesizer.bowDrawStep(true, 0.5f, false, 1f));
        batches.add(HapticSynthesizer.bowDrawStep(true, 1.0f, true, 1f));
        batches.add(HapticSynthesizer.bowRelease(true, 1.0f, 1f));
        batches.add(HapticSynthesizer.crossbowLoaded(true, 1f));
        batches.add(HapticSynthesizer.crossbowFire(true, 1f));
        for (HapticSynthesizer.WeaponKind weapon : HapticSynthesizer.WeaponKind.values()) {
            batches.add(HapticSynthesizer.meleeHit(true, weapon, 1.0f, false, 1f));
        }
        batches.add(HapticSynthesizer.shieldBlock(false, 1f));
        batches.add(HapticSynthesizer.itemThrow(true, 0.85f, 1f));
        batches.add(HapticSynthesizer.miningTick(true, 3.0f, 1f));
        batches.add(HapticSynthesizer.blockBreak(true, 3.0f, 1f));
        batches.add(HapticSynthesizer.explosionShockwave(0, 0, 5, 0f, 5.0, 18.0f, 1f));
        batches.add(HapticSynthesizer.thunderRumble(10.0, 42.0f, 1f));
        batches.add(HapticSynthesizer.softLanding(3.0f, 1f));
        batches.add(HapticSynthesizer.waterSplash(0.4f, 1f));
        batches.add(HapticSynthesizer.burningPulse(1f));
        batches.add(HapticSynthesizer.freezingPulse(0.6f, 1f));
        batches.add(HapticSynthesizer.lowAirPulse(0.1f, 1f));
        batches.add(HapticSynthesizer.heartbeatBeat(true, 0.2f, 1f));
        batches.add(HapticSynthesizer.heartbeatBeat(false, 0.2f, 1f));
        batches.add(HapticSynthesizer.hungerGrowl(1f));
        batches.add(HapticSynthesizer.consumeTick(false, 1f));
        batches.add(HapticSynthesizer.consumeTick(true, 1f));
        batches.add(HapticSynthesizer.consumeComplete(true, false, 1f));
        batches.add(HapticSynthesizer.consumeComplete(false, true, 1f));
        batches.add(HapticSynthesizer.consumeComplete(false, false, 1f));
        batches.add(HapticSynthesizer.climbLatch(false, 1f));
        batches.add(HapticSynthesizer.backpackHolster(true, 1f));
        batches.add(HapticSynthesizer.swimStroke(0.5f, 1f));
        batches.add(HapticSynthesizer.riptideLaunch(true, 1f));
        batches.add(HapticSynthesizer.rowStroke(true, 0.8f, 1f));
        batches.add(HapticSynthesizer.teleportWhoosh(1f));
        batches.add(HapticSynthesizer.elytraWind(1.2f, 1f));
        batches.add(HapticSynthesizer.fireworkBoost(1f));
        batches.add(HapticSynthesizer.rainDrop(0.2f, true, 1f));
        batches.add(HapticSynthesizer.totemPop(1f));
        batches.add(HapticSynthesizer.playerDeath(1f));
        batches.add(HapticSynthesizer.portalWarp(1f));
        batches.add(HapticSynthesizer.equipmentBreak(LHZoneHint.HEAD, 1f));
        batches.add(HapticSynthesizer.equipmentBreak(LHZoneHint.ARM_LEFT, 1f));
        batches.add(HapticSynthesizer.equipmentBreak(LHZoneHint.ARM_RIGHT, 1f));
        batches.add(HapticSynthesizer.equipmentBreak(LHZoneHint.FEET, 1f));
        batches.add(HapticSynthesizer.equipmentBreak(LHZoneHint.TORSO, 1f));
        batches.add(HapticSynthesizer.levelUp(1f));

        Set<Integer> emittedHashes = new HashSet<>();
        for (List<LHEventPacket> batch : batches) {
            assertFalse(batch.isEmpty());
            int batchHash = batch.get(0).effectHash();
            assertNotEquals(0, batchHash);
            emittedHashes.add(batchHash);
            for (LHEventPacket p : batch) {
                assertEquals(LHPayloadType.PARAMETRIC, p.payloadType());
                assertEquals(0, p.flags() & LHFlags.PENETRATION, "PARAMETRIC packet must never set PENETRATION");
                boolean prefer = (p.flags() & LHFlags.PREFER_EMS) != 0;
                boolean suppress = (p.flags() & LHFlags.SUPPRESS_EMS) != 0;
                assertTrue(prefer ^ suppress, "Every packet must explicitly set PREFER_EMS xor SUPPRESS_EMS");
                if (p.zoneHint() == LHZoneHint.TORSO || p.zoneHint() == LHZoneHint.HEAD || p.zoneHint() == LHZoneHint.FEET) {
                    assertFalse(prefer, "TORSO/HEAD/FEET must never set PREFER_EMS");
                }
                assertEquals(batchHash, p.effectHash(), "Multi-packet batch must share one effect_hash");
            }
        }
        assertEquals(uniqueHashes, emittedHashes, "ALL_EFFECT_NAMES catalog must match every emitted synthesizer hash");
        assertEquals(61, HapticSynthesizer.ALL_EFFECT_NAMES.size(), "Expected 61 canonical effects including RiptideLaunch");
    }

    @Test
    void explosionRangeAndBatchSizesAreCalibrated() {
        assertFalse(HapticSynthesizer.explosionShockwave(0, 0, 5, 0f, 5.0, 18.0f, 1.0f).isEmpty());
        assertTrue(HapticSynthesizer.explosionShockwave(0, 0, 25, 0f, 25.0, 18.0f, 1.0f).isEmpty());
        assertTrue(HapticSynthesizer.thunderRumble(50.0, 42.0f, 1.0f).isEmpty());
        assertEquals(3, HapticSynthesizer.totemPop(1.0f).size());
        assertEquals(1, HapticSynthesizer.playerDeath(1.0f).size());
        assertEquals(2, HapticSynthesizer.climbLatch(false, 1.0f).size());
        assertEquals(1, HapticSynthesizer.backpackHolster(true, 1.0f).size());
        assertEquals(2, HapticSynthesizer.rowStroke(true, 0.8f, 1.0f).size());
        assertEquals(1, HapticSynthesizer.fireworkBoost(1.0f).size());
    }

    @Test
    void uncorkedDamageScalingEquipmentBreakTorsoCuesAndWave6ContinuousLoops() {
        TcsProjection.HitPoint front = new TcsProjection.HitPoint(0f, 0.2f, 1.0f, LHZoneHint.TORSO, false);

        LHEventPacket graze = HapticSynthesizer.damage(HapticSynthesizer.DamageKind.MELEE, 1.0f, front, 1.0f).get(0);
        LHEventPacket heavy = HapticSynthesizer.damage(HapticSynthesizer.DamageKind.MELEE, 10.0f, front, 1.0f).get(0);
        assertEquals(0, graze.flags() & LHFlags.BYPASS_LIMITER, "Light graze must not bypass limiter");
        assertNotEquals(0, heavy.flags() & LHFlags.BYPASS_LIMITER, "Heavy hit must set BYPASS_LIMITER");
        assertTrue(graze.energy() >= 0.34f && graze.energy() <= 0.50f);
        assertTrue(heavy.energy() >= 1.15f && heavy.energy() > graze.energy() * 2.0f);

        // Equipment break HEAD & FEET include companion TORSO cues with SUPPRESS_EMS and shared hash
        List<LHEventPacket> headBreak = HapticSynthesizer.equipmentBreak(LHZoneHint.HEAD, 1.0f);
        assertEquals(2, headBreak.size());
        assertEquals(LHZoneHint.HEAD, headBreak.get(0).zoneHint());
        assertEquals(LHZoneHint.TORSO, headBreak.get(1).zoneHint());
        assertNotEquals(0, headBreak.get(1).flags() & LHFlags.SUPPRESS_EMS);
        assertEquals(headBreak.get(0).effectHash(), headBreak.get(1).effectHash());

        List<LHEventPacket> feetBreak = HapticSynthesizer.equipmentBreak(LHZoneHint.FEET, 1.0f);
        assertEquals(2, feetBreak.size());
        assertEquals(LHZoneHint.FEET, feetBreak.get(0).zoneHint());
        assertEquals(LHZoneHint.TORSO, feetBreak.get(1).zoneHint());
        assertEquals(0, feetBreak.get(0).flags() & LHFlags.PREFER_EMS);
        assertNotEquals(0, feetBreak.get(1).flags() & LHFlags.SUPPRESS_EMS);
        assertEquals(feetBreak.get(0).effectHash(), feetBreak.get(1).effectHash());

        // Slow continuous loops (>= 160 ms) set REPLACE_BY_HASH | SUPPRESS_EMS without SUSTAINED watchdog
        for (LHEventPacket p : List.of(
                HapticSynthesizer.burningPulse(1.0f).get(0),
                HapticSynthesizer.freezingPulse(0.5f, 1.0f).get(0),
                HapticSynthesizer.swimStroke(0.5f, 1.0f).get(0),
                HapticSynthesizer.elytraWind(1.2f, 1.0f).get(0),
                HapticSynthesizer.rainDrop(0.1f, true, 1.0f).get(0))) {
            int expected = LHFlags.SUPPRESS_EMS | LHFlags.REPLACE_BY_HASH;
            assertEquals(expected, p.flags() & expected);
            assertEquals(0, p.flags() & LHFlags.SUSTAINED, "Slow loops (>= 160 ms) must omit SUSTAINED");
        }
        LHEventPacket rain = HapticSynthesizer.rainDrop(0.2f, true, 1.0f).get(0);
        assertEquals(75.0f, rain.decayMs(), 1e-4f);
        assertEquals(0.30f, rain.attackSharpness(), 1e-4f);
    }
}
