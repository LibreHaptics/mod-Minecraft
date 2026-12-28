package org.librehaptics.minecraft.haptics;

import org.librehaptics.minecraft.protocol.LHBusId;
import org.librehaptics.minecraft.protocol.LHEffectHash;
import org.librehaptics.minecraft.protocol.LHEventPacket;
import org.librehaptics.minecraft.protocol.LHFlags;
import org.librehaptics.minecraft.protocol.LHWaveShape;
import org.librehaptics.minecraft.protocol.LHZoneHint;
import org.librehaptics.minecraft.spatial.TcsProjection;

import java.util.ArrayList;
import java.util.List;

/**
 * Semantic-physical haptic synthesizer translating Minecraft (QuestCraft / PCVR Vivecraft / PC Flat)
 * gameplay phenomena into calibrated 64-byte {@link LHEventPacket} payloads conforming to
 * LibreHaptics ABI v1.1 &amp; LHFX v1.1.
 *
 * <p>Calibrated for real BLE ERM + EMS hardware (TrueGear ME02, bHaptics TactSuit, OWO, DIY):
 * <ul>
 *   <li>Pure unit-cylinder TCS coordinates for torso hits (lateral flank spanning &amp; flat-vest
 *       projection are handled downstream by {@code LoomLiteEngine} / PCVR Core).</li>
 *   <li>ERM-friendly durations (&gt;= 75 ms tactile cues, 120-210 ms combat impacts) with balanced
 *       incoming damage vs. weapon recoil scaling for Loom v2/v3 soft-clipping headroom.</li>
 *   <li>Ultra-gentle full-vest underwater surround (0.085-0.130 energy, 2.25 m spread, sine wave)
 *       paired with a crisp localized entry splash and gentle low-air cue.</li>
 *   <li>Explicit {@link LHFlags#PREFER_EMS} or {@link LHFlags#SUPPRESS_EMS} on every packet,
 *       zero {@link LHFlags#PENETRATION} bits on {@code PARAMETRIC} payloads, and deterministic
 *       32-bit FNV-1a {@code effect_hash} at offset {@code 0x3C}.</li>
 * </ul>
 */
public final class HapticSynthesizer {

    public static final String GAME_ID = "mod-Minecraft";

    // =========================================================================
    // Canonical Effect Names (metadata.id for LHFX v1.1 overrides & muting)
    // =========================================================================

    public static final String FX_DAMAGE_PROJECTILE = "DamageProjectile";
    public static final String FX_DAMAGE_MELEE = "DamageMelee";
    public static final String FX_DAMAGE_HEADSHOT = "DamageHeadshot";
    public static final String FX_DAMAGE_EXPLOSION = "DamageExplosion";
    public static final String FX_DAMAGE_FALL = "DamageFall";
    public static final String FX_DAMAGE_FIRE = "DamageFire";
    public static final String FX_DAMAGE_LIGHTNING = "DamageLightning";
    public static final String FX_DAMAGE_DROWNING = "DamageDrowning";
    public static final String FX_DAMAGE_FREEZING = "DamageFreezing";
    public static final String FX_DAMAGE_PRICKLY = "DamagePrickly";
    public static final String FX_DAMAGE_SONIC_BOOM = "DamageSonicBoom";
    public static final String FX_DAMAGE_MAGIC = "DamageMagic";
    public static final String FX_DAMAGE_STARVATION = "DamageStarvation";
    public static final String FX_DAMAGE_GENERIC = "DamageGeneric";

    public static final String FX_BOW_DRAW = "BowDraw";
    public static final String FX_BOW_FULL_DRAW = "BowFullDraw";
    public static final String FX_BOW_RELEASE = "BowRelease";
    public static final String FX_CROSSBOW_LOADED = "CrossbowLoaded";
    public static final String FX_CROSSBOW_FIRE = "CrossbowFire";
    public static final String FX_MELEE_SWORD = "MeleeSword";
    public static final String FX_MELEE_AXE = "MeleeAxe";
    public static final String FX_MELEE_MACE = "MeleeMace";
    public static final String FX_MELEE_TRIDENT = "MeleeTrident";
    public static final String FX_MELEE_TOOL = "MeleeTool";
    public static final String FX_MELEE_FIST = "MeleeFist";
    public static final String FX_SHIELD_BLOCK = "ShieldBlock";
    public static final String FX_ITEM_THROW = "ItemThrow";
    public static final String FX_MINING_TICK = "MiningTick";
    public static final String FX_BLOCK_BREAK = "BlockBreak";

    public static final String FX_EXPLOSION_SHOCKWAVE = "ExplosionShockwave";
    public static final String FX_THUNDER_RUMBLE = "ThunderRumble";
    public static final String FX_SOFT_LANDING = "SoftLanding";
    public static final String FX_WATER_SPLASH = "WaterSplash";
    public static final String FX_BURNING_PULSE = "BurningPulse";
    public static final String FX_FREEZING_PULSE = "FreezingPulse";
    public static final String FX_LOW_AIR_PULSE = "LowAirPulse";
    public static final String FX_HEARTBEAT_LUB = "HeartbeatLub";
    public static final String FX_HEARTBEAT_DUB = "HeartbeatDub";
    public static final String FX_HUNGER_GROWL = "HungerGrowl";
    public static final String FX_CONSUME_EAT_TICK = "ConsumeEatTick";
    public static final String FX_CONSUME_DRINK_TICK = "ConsumeDrinkTick";
    public static final String FX_POTION_BENEFICIAL = "PotionBeneficial";
    public static final String FX_POTION_HARMFUL = "PotionHarmful";
    public static final String FX_CONSUME_COMPLETE = "ConsumeComplete";

    public static final String FX_CLIMB_LATCH = "ClimbLatch";
    public static final String FX_BACKPACK_HOLSTER = "BackpackHolster";
    public static final String FX_SWIM_STROKE = "SwimStroke";
    public static final String FX_RIPTIDE_LAUNCH = "RiptideLaunch";
    public static final String FX_ROW_STROKE = "RowStroke";
    public static final String FX_TELEPORT_WHOOSH = "TeleportWhoosh";
    public static final String FX_ELYTRA_WIND = "ElytraWind";
    public static final String FX_FIREWORK_BOOST = "FireworkBoost";
    public static final String FX_RAIN_DROP = "RainDrop";
    public static final String FX_TOTEM_POP = "TotemPop";
    public static final String FX_PLAYER_DEATH = "PlayerDeath";
    public static final String FX_PORTAL_WARP = "PortalWarp";
    public static final String FX_ARMOR_BREAK_HEAD = "ArmorBreakHead";
    public static final String FX_TOOL_BREAK = "ToolBreak";
    public static final String FX_ARMOR_BREAK_FEET = "ArmorBreakFeet";
    public static final String FX_ARMOR_BREAK_TORSO = "ArmorBreakTorso";
    public static final String FX_LEVEL_UP = "LevelUp";

    /** Complete catalog of all canonical Minecraft effect names emitted by this synthesizer. */
    public static final List<String> ALL_EFFECT_NAMES = List.of(
            FX_DAMAGE_PROJECTILE, FX_DAMAGE_MELEE, FX_DAMAGE_HEADSHOT, FX_DAMAGE_EXPLOSION,
            FX_DAMAGE_FALL, FX_DAMAGE_FIRE, FX_DAMAGE_LIGHTNING, FX_DAMAGE_DROWNING,
            FX_DAMAGE_FREEZING, FX_DAMAGE_PRICKLY, FX_DAMAGE_SONIC_BOOM, FX_DAMAGE_MAGIC,
            FX_DAMAGE_STARVATION, FX_DAMAGE_GENERIC,
            FX_BOW_DRAW, FX_BOW_FULL_DRAW, FX_BOW_RELEASE, FX_CROSSBOW_LOADED, FX_CROSSBOW_FIRE,
            FX_MELEE_SWORD, FX_MELEE_AXE, FX_MELEE_MACE, FX_MELEE_TRIDENT, FX_MELEE_TOOL, FX_MELEE_FIST,
            FX_SHIELD_BLOCK, FX_ITEM_THROW, FX_MINING_TICK, FX_BLOCK_BREAK,
            FX_EXPLOSION_SHOCKWAVE, FX_THUNDER_RUMBLE, FX_SOFT_LANDING, FX_WATER_SPLASH,
            FX_BURNING_PULSE, FX_FREEZING_PULSE, FX_LOW_AIR_PULSE,
            FX_HEARTBEAT_LUB, FX_HEARTBEAT_DUB, FX_HUNGER_GROWL,
            FX_CONSUME_EAT_TICK, FX_CONSUME_DRINK_TICK, FX_POTION_BENEFICIAL, FX_POTION_HARMFUL, FX_CONSUME_COMPLETE,
            FX_CLIMB_LATCH, FX_BACKPACK_HOLSTER, FX_SWIM_STROKE, FX_RIPTIDE_LAUNCH, FX_ROW_STROKE, FX_TELEPORT_WHOOSH,
            FX_ELYTRA_WIND, FX_FIREWORK_BOOST, FX_RAIN_DROP,
            FX_TOTEM_POP, FX_PLAYER_DEATH, FX_PORTAL_WARP,
            FX_ARMOR_BREAK_HEAD, FX_TOOL_BREAK, FX_ARMOR_BREAK_FEET, FX_ARMOR_BREAK_TORSO, FX_LEVEL_UP
    );

    // Pre-computed FNV-1a 32-bit hashes (zero runtime hashing overhead)
    private static final int H_DAMAGE_PROJECTILE = LHEffectHash.fnv1a32(FX_DAMAGE_PROJECTILE);
    private static final int H_DAMAGE_MELEE = LHEffectHash.fnv1a32(FX_DAMAGE_MELEE);
    private static final int H_DAMAGE_HEADSHOT = LHEffectHash.fnv1a32(FX_DAMAGE_HEADSHOT);
    private static final int H_DAMAGE_EXPLOSION = LHEffectHash.fnv1a32(FX_DAMAGE_EXPLOSION);
    private static final int H_DAMAGE_FALL = LHEffectHash.fnv1a32(FX_DAMAGE_FALL);
    private static final int H_DAMAGE_FIRE = LHEffectHash.fnv1a32(FX_DAMAGE_FIRE);
    private static final int H_DAMAGE_LIGHTNING = LHEffectHash.fnv1a32(FX_DAMAGE_LIGHTNING);
    private static final int H_DAMAGE_DROWNING = LHEffectHash.fnv1a32(FX_DAMAGE_DROWNING);
    private static final int H_DAMAGE_FREEZING = LHEffectHash.fnv1a32(FX_DAMAGE_FREEZING);
    private static final int H_DAMAGE_PRICKLY = LHEffectHash.fnv1a32(FX_DAMAGE_PRICKLY);
    private static final int H_DAMAGE_SONIC_BOOM = LHEffectHash.fnv1a32(FX_DAMAGE_SONIC_BOOM);
    private static final int H_DAMAGE_MAGIC = LHEffectHash.fnv1a32(FX_DAMAGE_MAGIC);
    private static final int H_DAMAGE_STARVATION = LHEffectHash.fnv1a32(FX_DAMAGE_STARVATION);
    private static final int H_DAMAGE_GENERIC = LHEffectHash.fnv1a32(FX_DAMAGE_GENERIC);

    private static final int H_BOW_DRAW = LHEffectHash.fnv1a32(FX_BOW_DRAW);
    private static final int H_BOW_FULL_DRAW = LHEffectHash.fnv1a32(FX_BOW_FULL_DRAW);
    private static final int H_BOW_RELEASE = LHEffectHash.fnv1a32(FX_BOW_RELEASE);
    private static final int H_CROSSBOW_LOADED = LHEffectHash.fnv1a32(FX_CROSSBOW_LOADED);
    private static final int H_CROSSBOW_FIRE = LHEffectHash.fnv1a32(FX_CROSSBOW_FIRE);
    private static final int H_MELEE_SWORD = LHEffectHash.fnv1a32(FX_MELEE_SWORD);
    private static final int H_MELEE_AXE = LHEffectHash.fnv1a32(FX_MELEE_AXE);
    private static final int H_MELEE_MACE = LHEffectHash.fnv1a32(FX_MELEE_MACE);
    private static final int H_MELEE_TRIDENT = LHEffectHash.fnv1a32(FX_MELEE_TRIDENT);
    private static final int H_MELEE_TOOL = LHEffectHash.fnv1a32(FX_MELEE_TOOL);
    private static final int H_MELEE_FIST = LHEffectHash.fnv1a32(FX_MELEE_FIST);
    private static final int H_SHIELD_BLOCK = LHEffectHash.fnv1a32(FX_SHIELD_BLOCK);
    private static final int H_ITEM_THROW = LHEffectHash.fnv1a32(FX_ITEM_THROW);
    private static final int H_MINING_TICK = LHEffectHash.fnv1a32(FX_MINING_TICK);
    private static final int H_BLOCK_BREAK = LHEffectHash.fnv1a32(FX_BLOCK_BREAK);

    private static final int H_EXPLOSION_SHOCKWAVE = LHEffectHash.fnv1a32(FX_EXPLOSION_SHOCKWAVE);
    private static final int H_THUNDER_RUMBLE = LHEffectHash.fnv1a32(FX_THUNDER_RUMBLE);
    private static final int H_SOFT_LANDING = LHEffectHash.fnv1a32(FX_SOFT_LANDING);
    private static final int H_WATER_SPLASH = LHEffectHash.fnv1a32(FX_WATER_SPLASH);
    public static final int H_BURNING_PULSE = LHEffectHash.fnv1a32(FX_BURNING_PULSE);
    public static final int H_FREEZING_PULSE = LHEffectHash.fnv1a32(FX_FREEZING_PULSE);
    private static final int H_LOW_AIR_PULSE = LHEffectHash.fnv1a32(FX_LOW_AIR_PULSE);
    private static final int H_HEARTBEAT_LUB = LHEffectHash.fnv1a32(FX_HEARTBEAT_LUB);
    private static final int H_HEARTBEAT_DUB = LHEffectHash.fnv1a32(FX_HEARTBEAT_DUB);
    private static final int H_HUNGER_GROWL = LHEffectHash.fnv1a32(FX_HUNGER_GROWL);
    private static final int H_CONSUME_EAT_TICK = LHEffectHash.fnv1a32(FX_CONSUME_EAT_TICK);
    private static final int H_CONSUME_DRINK_TICK = LHEffectHash.fnv1a32(FX_CONSUME_DRINK_TICK);
    private static final int H_POTION_BENEFICIAL = LHEffectHash.fnv1a32(FX_POTION_BENEFICIAL);
    private static final int H_POTION_HARMFUL = LHEffectHash.fnv1a32(FX_POTION_HARMFUL);
    private static final int H_CONSUME_COMPLETE = LHEffectHash.fnv1a32(FX_CONSUME_COMPLETE);

    private static final int H_CLIMB_LATCH = LHEffectHash.fnv1a32(FX_CLIMB_LATCH);
    private static final int H_BACKPACK_HOLSTER = LHEffectHash.fnv1a32(FX_BACKPACK_HOLSTER);
    public static final int H_SWIM_STROKE = LHEffectHash.fnv1a32(FX_SWIM_STROKE);
    private static final int H_RIPTIDE_LAUNCH = LHEffectHash.fnv1a32(FX_RIPTIDE_LAUNCH);
    private static final int H_ROW_STROKE = LHEffectHash.fnv1a32(FX_ROW_STROKE);
    private static final int H_TELEPORT_WHOOSH = LHEffectHash.fnv1a32(FX_TELEPORT_WHOOSH);
    public static final int H_ELYTRA_WIND = LHEffectHash.fnv1a32(FX_ELYTRA_WIND);
    private static final int H_FIREWORK_BOOST = LHEffectHash.fnv1a32(FX_FIREWORK_BOOST);
    public static final int H_RAIN_DROP = LHEffectHash.fnv1a32(FX_RAIN_DROP);
    private static final int H_TOTEM_POP = LHEffectHash.fnv1a32(FX_TOTEM_POP);
    private static final int H_PLAYER_DEATH = LHEffectHash.fnv1a32(FX_PLAYER_DEATH);
    private static final int H_PORTAL_WARP = LHEffectHash.fnv1a32(FX_PORTAL_WARP);
    private static final int H_ARMOR_BREAK_HEAD = LHEffectHash.fnv1a32(FX_ARMOR_BREAK_HEAD);
    private static final int H_TOOL_BREAK = LHEffectHash.fnv1a32(FX_TOOL_BREAK);
    private static final int H_ARMOR_BREAK_FEET = LHEffectHash.fnv1a32(FX_ARMOR_BREAK_FEET);
    private static final int H_ARMOR_BREAK_TORSO = LHEffectHash.fnv1a32(FX_ARMOR_BREAK_TORSO);
    private static final int H_LEVEL_UP = LHEffectHash.fnv1a32(FX_LEVEL_UP);

    public enum DamageKind {
        MELEE,
        PROJECTILE,
        EXPLOSION,
        FALL,
        FIRE_LAVA,
        LIGHTNING,
        DROWNING,
        FREEZING,
        PRICKLY,
        MAGIC_POISON,
        SONIC_BOOM,
        STARVATION,
        GENERIC
    }

    public enum WeaponKind {
        SWORD,
        AXE,
        MACE,
        TRIDENT,
        TOOL,
        FIST
    }

    private HapticSynthesizer() {
    }

    /**
     * Synthesizes directional combat / environmental damage taken by the local player.
     *
     * <p>Calibrated for Loom v2/v3 soft-clipper dynamics (knee at 0.80): light grazes scale down
     * around 0.35-0.45 while heavy hits (>= 8 half-hearts) bypass sidechain ducking and push past 1.15.
     *
     * @param kind         classified damage category
     * @param damageAmount damage in half-hearts (20 = full player health)
     * @param hit          projected 3D TCS impact point (nullable for non-directional damage)
     * @param scale        category intensity multiplier
     */
    public static List<LHEventPacket> damage(DamageKind kind, float damageAmount, TcsProjection.HitPoint hit, float scale) {
        // Normalized 0..1 curve calibrated for uncorked Loom v2+v3 dynamics (light graze ~0.35 -> heavy >= 1.22)
        float dmgT = clamp(damageAmount / 10.0f, 0.05f, 1.0f);
        int heavyFlag = (damageAmount >= 8.0f) ? LHFlags.BYPASS_LIMITER : 0;
        List<LHEventPacket> out = new ArrayList<>(3);

        switch (kind) {
            case PROJECTILE -> {
                TcsProjection.HitPoint hp = hit != null ? hit : new TcsProjection.HitPoint(0f, 0.30f, 1.0f, LHZoneHint.TORSO, false);
                // ABI v1.1: NEVER set LHFlags.PENETRATION on C.1 PARAMETRIC payloads and NEVER set PREFER_EMS on torso/head/feet.
                int flags = LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS | heavyFlag
                        | (hp.isHeadshot() ? (LHFlags.HEADSHOT | LHFlags.BYPASS_LIMITER) : 0);
                float spread = hp.zoneHint() == LHZoneHint.HEAD ? 0.68f : lerp(0.42f, 0.58f, dmgT);
                float energy = lerp(0.36f, 1.25f, dmgT) * scale;
                float decay = lerp(120f, 175f, dmgT);
                int hash = hp.isHeadshot() ? H_DAMAGE_HEADSHOT : H_DAMAGE_PROJECTILE;
                addTorsoOrFlank(out, hp, spread, energy, 0.94f, 185f, -95f, decay,
                        LHWaveShape.IMPULSE, LHBusId.CRITICAL_IMPACT, flags, hash);
                addHeadshotCollarboneCue(out, hp, energy, decay, hash);
            }
            case MELEE -> {
                TcsProjection.HitPoint hp = hit != null ? hit : new TcsProjection.HitPoint(0f, 0.15f, 1.0f, LHZoneHint.TORSO, false);
                int flags = LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS | heavyFlag
                        | (hp.isHeadshot() ? (LHFlags.HEADSHOT | LHFlags.BYPASS_LIMITER) : 0);
                float spread = hp.zoneHint() == LHZoneHint.HEAD ? 0.68f : lerp(0.50f, 0.72f, dmgT);
                float energy = lerp(0.35f, 1.22f, dmgT) * scale;
                float decay = lerp(130f, 195f, dmgT);
                int hash = hp.isHeadshot() ? H_DAMAGE_HEADSHOT : H_DAMAGE_MELEE;
                addTorsoOrFlank(out, hp, spread, energy, 0.88f, 125f, -48f, decay,
                        LHWaveShape.SINE, LHBusId.CRITICAL_IMPACT, flags, hash);
                addHeadshotCollarboneCue(out, hp, energy, decay, hash);
            }
            case EXPLOSION -> {
                float cx = hit != null ? clamp(hit.x() * 0.55f, -0.55f, 0.55f) : 0f;
                float cy = hit != null ? clamp(hit.y() * 0.40f, -0.45f, 0.45f) : 0f;
                float cz = hit != null ? clamp(hit.z() * 0.65f, -0.65f, 0.65f) : 0.45f;
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.ACTIVE_BRAKING | LHFlags.BYPASS_LIMITER | LHFlags.SUPPRESS_EMS)
                        .pos(cx, cy, cz)
                        .spread(2.15f)
                        .energy(lerp(0.75f, 1.40f, dmgT) * scale)
                        .sharpness(0.78f)
                        .freq(32f)
                        .glide(-12f)
                        .decayMs(lerp(280f, 420f, dmgT))
                        .wave(LHWaveShape.NOISE)
                        .effectHash(H_DAMAGE_EXPLOSION)
                        .build());
            }
            case FALL -> {
                // Feet upward shockwave + lower torso compression (shared H_DAMAGE_FALL for clean deduplication)
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.FEET)
                        .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS | heavyFlag)
                        .pos(0f, TcsProjection.FEET_Y, 0f)
                        .spread(1.30f)
                        .energy(lerp(0.40f, 1.25f, dmgT) * scale)
                        .sharpness(0.75f)
                        .freq(44f)
                        .glide(20f)
                        .decayMs(lerp(150f, 225f, dmgT))
                        .wave(LHWaveShape.SINE)
                        .effectHash(H_DAMAGE_FALL)
                        .build());
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS | heavyFlag)
                        .pos(0f, -0.75f, 0.0f)
                        .spread(1.45f)
                        .energy(lerp(0.35f, 1.10f, dmgT) * scale)
                        .sharpness(0.60f)
                        .freq(52f)
                        .decayMs(lerp(145f, 210f, dmgT))
                        .wave(LHWaveShape.SINE)
                        .effectHash(H_DAMAGE_FALL)
                        .build());
            }
            case FIRE_LAVA -> {
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.SUPPRESS_EMS)
                        .pos(0f, 0.0f, 0.30f)
                        .spread(1.75f)
                        .energy(lerp(0.36f, 0.95f, dmgT) * scale)
                        .sharpness(0.40f)
                        .freq(145f)
                        .decayMs(190f)
                        .wave(LHWaveShape.NOISE)
                        .effectHash(H_DAMAGE_FIRE)
                        .build());
            }
            case LIGHTNING -> {
                // High-voltage full-body + dual arm EMS jolt (PREFER_EMS strictly on arms, SUPPRESS_EMS on torso)
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.ACTIVE_BRAKING | LHFlags.BYPASS_LIMITER | LHFlags.SUPPRESS_EMS)
                        .pos(0f, 0.25f, 0.20f)
                        .spread(2.20f)
                        .energy(1.35f * scale)
                        .sharpness(1.0f)
                        .freq(240f)
                        .decayMs(220f)
                        .wave(LHWaveShape.SQUARE)
                        .effectHash(H_DAMAGE_LIGHTNING)
                        .build());
                out.add(armPulse(false, LHBusId.CRITICAL_IMPACT, LHFlags.ACTIVE_BRAKING | LHFlags.BYPASS_LIMITER | LHFlags.PREFER_EMS,
                        1.10f * scale, 1.0f, 220f, 165f, LHWaveShape.SQUARE, H_DAMAGE_LIGHTNING));
                out.add(armPulse(true, LHBusId.CRITICAL_IMPACT, LHFlags.ACTIVE_BRAKING | LHFlags.BYPASS_LIMITER | LHFlags.PREFER_EMS,
                        1.10f * scale, 1.0f, 220f, 165f, LHWaveShape.SQUARE, H_DAMAGE_LIGHTNING));
            }
            case DROWNING -> {
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.SUPPRESS_EMS)
                        .pos(0f, 0.35f, 0.90f)
                        .spread(0.85f)
                        .energy(lerp(0.38f, 0.85f, dmgT) * scale)
                        .sharpness(0.28f)
                        .freq(46f)
                        .glide(-15f)
                        .decayMs(240f)
                        .wave(LHWaveShape.SINE)
                        .effectHash(H_DAMAGE_DROWNING)
                        .build());
            }
            case FREEZING -> {
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.SUPPRESS_EMS)
                        .pos(0f, 0.20f, 0.20f)
                        .spread(1.65f)
                        .energy(lerp(0.35f, 0.80f, dmgT) * scale)
                        .sharpness(0.34f)
                        .freq(250f)
                        .decayMs(180f)
                        .wave(LHWaveShape.TRIANGLE)
                        .effectHash(H_DAMAGE_FREEZING)
                        .build());
            }
            case PRICKLY -> {
                TcsProjection.HitPoint hp = hit != null ? hit : new TcsProjection.HitPoint(0f, -0.10f, 1.0f, LHZoneHint.TORSO, false);
                addTorsoOrFlank(out, hp, 0.50f, lerp(0.35f, 0.78f, dmgT) * scale, 0.90f, 240f, 0f, 105f,
                        LHWaveShape.IMPULSE, LHBusId.CRITICAL_IMPACT, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS, H_DAMAGE_PRICKLY);
            }
            case SONIC_BOOM -> {
                TcsProjection.HitPoint hp = hit != null ? hit : new TcsProjection.HitPoint(0f, 0.15f, 0.85f, LHZoneHint.TORSO, false);
                // ABI v1.1: PARAMETRIC payload (no LHFlags.PENETRATION)
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.ACTIVE_BRAKING | LHFlags.BYPASS_LIMITER | LHFlags.SUPPRESS_EMS)
                        .pos(hp.x() * 0.6f, 0.15f, hp.z() * 0.7f)
                        .spread(2.15f)
                        .energy(1.40f * scale)
                        .sharpness(0.95f)
                        .freq(38f)
                        .glide(90f)
                        .decayMs(400f)
                        .wave(LHWaveShape.SQUARE)
                        .effectHash(H_DAMAGE_SONIC_BOOM)
                        .build());
            }
            case MAGIC_POISON -> {
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.SUPPRESS_EMS)
                        .pos(0f, 0.0f, 0.50f)
                        .spread(1.35f)
                        .energy(lerp(0.36f, 0.88f, dmgT) * scale)
                        .sharpness(0.36f)
                        .freq(78f)
                        .glide(35f)
                        .decayMs(200f)
                        .wave(LHWaveShape.TRIANGLE)
                        .effectHash(H_DAMAGE_MAGIC)
                        .build());
            }
            case STARVATION -> {
                out.add(LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.SUPPRESS_EMS)
                        .pos(0f, -0.55f, 0.95f)
                        .spread(0.75f)
                        .energy(0.42f * scale)
                        .sharpness(0.24f)
                        .freq(45f)
                        .decayMs(210f)
                        .wave(LHWaveShape.SINE)
                        .effectHash(H_DAMAGE_STARVATION)
                        .build());
            }
            case GENERIC -> {
                float energy = lerp(0.36f, 1.15f, dmgT) * scale;
                float decay = lerp(125f, 185f, dmgT);
                int flags = LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS | heavyFlag;
                if (hit != null) {
                    addTorsoOrFlank(out, hit, 0.64f, energy, 0.80f, 125f, -35f, decay,
                            LHWaveShape.SINE, LHBusId.CRITICAL_IMPACT, flags, H_DAMAGE_GENERIC);
                    addHeadshotCollarboneCue(out, hit, energy, decay, H_DAMAGE_GENERIC);
                } else {
                    out.add(LHEventPacket.builder()
                            .bus(LHBusId.CRITICAL_IMPACT)
                            .zone(LHZoneHint.TORSO)
                            .flags(flags)
                            .pos(0f, 0.10f, 0.25f)
                            .spread(1.85f)
                            .energy(energy)
                            .sharpness(0.76f)
                            .freq(115f)
                            .decayMs(decay)
                            .wave(LHWaveShape.SINE)
                            .effectHash(H_DAMAGE_GENERIC)
                            .build());
                }
            }
        }
        return out;
    }

    /**
     * Progressive bowstring draw notch on the string-pulling arm + shoulder tension.
     */
    public static List<LHEventPacket> bowDrawStep(boolean isRightDrawHand, float drawPercent, boolean fullyCharged, float scale) {
        float pct = clamp(drawPercent, 0.05f, 1.0f);
        float energy = (0.26f + 0.28f * pct + (fullyCharged ? 0.16f : 0.0f)) * scale;
        float sharpness = fullyCharged ? 0.86f : 0.65f;
        float freq = 105f + pct * 95f;
        float decay = fullyCharged ? 95f : 78f;
        int armFlags = LHFlags.ACTIVE_BRAKING | (fullyCharged ? LHFlags.PREFER_EMS : LHFlags.SUPPRESS_EMS);
        int hash = fullyCharged ? H_BOW_FULL_DRAW : H_BOW_DRAW;

        return List.of(
                armPulse(isRightDrawHand, LHBusId.WEAPON_RECOIL, armFlags, energy, sharpness, freq, decay, LHWaveShape.TRIANGLE, hash),
                shoulderPulse(isRightDrawHand, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        energy * 0.72f, 0.50f, freq * 0.8f, decay + 12f, hash)
        );
    }

    /**
     * Crisp bow arrow release recoil (drawing arm snap + bow shoulder follow-through).
     */
    public static List<LHEventPacket> bowRelease(boolean isRightDrawHand, float drawPercent, float scale) {
        float power = clamp(0.55f + 0.40f * clamp(drawPercent, 0.1f, 1.0f), 0.55f, 0.95f) * scale;
        return List.of(
                armPulse(isRightDrawHand, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.PREFER_EMS,
                        power, 0.90f, 125f, 115f, LHWaveShape.IMPULSE, H_BOW_RELEASE),
                shoulderPulse(!isRightDrawHand, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        power * 0.75f, 0.68f, 88f, 135f, H_BOW_RELEASE)
        );
    }

    /**
     * Crossbow mechanical charge lock click.
     */
    public static List<LHEventPacket> crossbowLoaded(boolean isRightHand, float scale) {
        return List.of(
                armPulse(isRightHand, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        0.52f * scale, 0.84f, 195f, 85f, LHWaveShape.IMPULSE, H_CROSSBOW_LOADED),
                shoulderPulse(isRightHand, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        0.40f * scale, 0.62f, 140f, 95f, H_CROSSBOW_LOADED)
        );
    }

    /**
     * Crossbow heavy firing kick (arm EMS recoil + shoulder stock punch).
     */
    public static List<LHEventPacket> crossbowFire(boolean isRightHand, float scale) {
        return List.of(
                armPulse(isRightHand, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.PREFER_EMS,
                        0.95f * scale, 0.94f, 75f, 135f, LHWaveShape.IMPULSE, H_CROSSBOW_FIRE),
                shoulderPulse(isRightHand, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        0.85f * scale, 0.78f, 58f, 155f, H_CROSSBOW_FIRE)
        );
    }

    /**
     * Melee strike impact against an entity (scales by weapon type, charge strength, and critical strike).
     */
    public static List<LHEventPacket> meleeHit(boolean isRightHand, WeaponKind weapon, float chargeStrength, boolean isCrit, float scale) {
        float charge = clamp(chargeStrength, 0.35f, 1.0f);
        float critBoost = isCrit ? 1.28f : 1.0f;

        float baseEnergy;
        float sharpness;
        float freq;
        float decay;
        LHWaveShape shape;
        boolean preferEms;
        int hash;

        switch (weapon) {
            case SWORD -> {
                baseEnergy = 0.72f;
                sharpness = isCrit ? 0.95f : 0.88f;
                freq = 185f;
                decay = 105f;
                shape = LHWaveShape.IMPULSE;
                preferEms = true;
                hash = H_MELEE_SWORD;
            }
            case AXE -> {
                baseEnergy = 0.86f;
                sharpness = 0.92f;
                freq = 72f;
                decay = 135f;
                shape = LHWaveShape.SQUARE;
                preferEms = true;
                hash = H_MELEE_AXE;
            }
            case MACE -> {
                baseEnergy = 0.98f;
                sharpness = 0.94f;
                freq = 50f;
                decay = 175f;
                shape = LHWaveShape.SQUARE;
                preferEms = true;
                hash = H_MELEE_MACE;
            }
            case TRIDENT -> {
                baseEnergy = 0.78f;
                sharpness = 0.90f;
                freq = 155f;
                decay = 115f;
                shape = LHWaveShape.IMPULSE;
                preferEms = true;
                hash = H_MELEE_TRIDENT;
            }
            case TOOL -> {
                baseEnergy = 0.62f;
                sharpness = 0.78f;
                freq = 125f;
                decay = 100f;
                shape = LHWaveShape.SINE;
                preferEms = isCrit;
                hash = H_MELEE_TOOL;
            }
            default -> {
                baseEnergy = 0.52f;
                sharpness = 0.68f;
                freq = 95f;
                decay = 95f;
                shape = LHWaveShape.SINE;
                preferEms = isCrit;
                hash = H_MELEE_FIST;
            }
        }

        float e = clamp(baseEnergy * (0.62f + 0.38f * charge) * critBoost, 0.38f, 1.28f) * scale;
        int armFlags = LHFlags.ACTIVE_BRAKING | (preferEms ? LHFlags.PREFER_EMS : LHFlags.SUPPRESS_EMS);
        List<LHEventPacket> packets = new ArrayList<>(2);
        packets.add(armPulse(isRightHand, LHBusId.WEAPON_RECOIL, armFlags, e, sharpness, freq, decay, shape, hash));
        packets.add(shoulderPulse(isRightHand, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                e * (isCrit ? 0.85f : 0.68f), 0.68f, freq * 0.65f, decay + 22f, hash));
        return packets;
    }

    /**
     * Heavy shield block impact on the exact blocking arm + bracing torso thud.
     */
    public static List<LHEventPacket> shieldBlock(boolean isRightShieldHand, float scale) {
        return List.of(
                armPulse(isRightShieldHand, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.BYPASS_LIMITER | LHFlags.PREFER_EMS,
                        1.05f * scale, 0.95f, 68f, 145f, LHWaveShape.SQUARE, H_SHIELD_BLOCK),
                shoulderPulse(isRightShieldHand, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.BYPASS_LIMITER | LHFlags.SUPPRESS_EMS,
                        0.92f * scale, 0.78f, 55f, 170f, H_SHIELD_BLOCK)
        );
    }

    /**
     * Throw / cast impulse (trident, ender pearl, snowball, wind charge, fishing rod).
     */
    public static List<LHEventPacket> itemThrow(boolean isRightHand, float intensity, float scale) {
        float e = clamp(0.38f + 0.52f * clamp(intensity, 0.25f, 1.0f), 0.42f, 0.90f) * scale;
        int armFlags = LHFlags.ACTIVE_BRAKING | (intensity >= 0.80f ? LHFlags.PREFER_EMS : LHFlags.SUPPRESS_EMS);
        return List.of(
                armPulse(isRightHand, LHBusId.WEAPON_RECOIL, armFlags, e, 0.83f, 145f, 92f, LHWaveShape.IMPULSE, H_ITEM_THROW),
                shoulderPulse(isRightHand, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        e * 0.62f, 0.58f, 100f, 105f, H_ITEM_THROW)
        );
    }

    /**
     * Rhythmic mining chisel hit while breaking a block, scaled by block hardness.
     */
    public static List<LHEventPacket> miningTick(boolean isRightHand, float blockHardness, float scale) {
        float hardFactor = clamp(blockHardness / 5.0f, 0.15f, 1.0f);
        float e = (0.30f + 0.28f * hardFactor) * scale;
        float freq = 175f - hardFactor * 80f;
        return List.of(
                armPulse(isRightHand, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        e, 0.70f, freq, 78f, LHWaveShape.TRIANGLE, H_MINING_TICK),
                shoulderPulse(isRightHand, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        e * 0.55f, 0.50f, freq * 0.85f, 84f, H_MINING_TICK)
        );
    }

    /**
     * Crisp break pop when a block shatters.
     */
    public static List<LHEventPacket> blockBreak(boolean isRightHand, float blockHardness, float scale) {
        float hardFactor = clamp(blockHardness / 5.0f, 0.20f, 1.0f);
        float e = (0.48f + 0.30f * hardFactor) * scale;
        return List.of(
                armPulse(isRightHand, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        e, 0.85f, 150f, 105f, LHWaveShape.IMPULSE, H_BLOCK_BREAK),
                shoulderPulse(isRightHand, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        e * 0.65f, 0.64f, 108f, 118f, H_BLOCK_BREAK)
        );
    }

    /**
     * Nearby explosion directional sub-bass shockwave (even when outside direct damage radius).
     */
    public static List<LHEventPacket> explosionShockwave(double dx, double dy, double dz, float bodyYawRad, double distance, float maxDist, float scale) {
        if (distance >= maxDist || maxDist <= 0.1f) {
            return List.of();
        }
        float falloff = (float) Math.pow(1.0 - (distance / maxDist), 1.35);
        float e = clamp(0.38f + falloff * 1.40f, 0.38f, 1.75f) * scale;
        float[] core = TcsProjection.projectDirectionalCore(dx, dy, dz, bodyYawRad);
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.ENVIRONMENT)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS)
                .pos(core[0], core[1], core[2])
                .spread(2.15f)
                .energy(e)
                .sharpness(0.42f + 0.30f * falloff)
                .freq(26f)
                .glide(-8f)
                .decayMs(300f + 220f * falloff)
                .wave(LHWaveShape.NOISE)
                .effectHash(H_EXPLOSION_SHOCKWAVE)
                .build());
    }

    /**
     * Distant thunder / lightning bolt sub-bass rumble.
     */
    public static List<LHEventPacket> thunderRumble(double distance, float maxDist, float scale) {
        if (distance >= maxDist || maxDist <= 0.1f) {
            return List.of();
        }
        float falloff = (float) Math.pow(1.0 - (distance / maxDist), 1.15);
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.ENVIRONMENT)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, 0.20f, 0f)
                .spread(2.20f)
                .energy(clamp(0.32f + falloff * 0.90f, 0.32f, 1.22f) * scale)
                .sharpness(0.32f)
                .freq(30f)
                .decayMs(420f)
                .wave(LHWaveShape.NOISE)
                .effectHash(H_THUNDER_RUMBLE)
                .build());
    }

    /**
     * Non-damaging landing thud after jumping / dropping &gt; 2 blocks.
     */
    public static List<LHEventPacket> softLanding(float fallDistance, float scale) {
        float factor = clamp((fallDistance - 1.8f) / 3.2f, 0.25f, 1.0f);
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.ENVIRONMENT)
                .zone(LHZoneHint.FEET)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, -0.95f, 0f)
                .spread(1.30f)
                .energy(lerp(0.38f, 0.85f, factor) * scale)
                .sharpness(0.50f)
                .freq(48f)
                .decayMs(115f)
                .wave(LHWaveShape.SINE)
                .effectHash(H_SOFT_LANDING)
                .build());
    }

    /**
     * Single crisp water-entry splash when diving/stepping into water.
     */
    public static List<LHEventPacket> waterSplash(float entrySpeed, float scale) {
        float norm = clamp(entrySpeed / 0.55f, 0.25f, 1.0f);
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.ENVIRONMENT)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, 0.0f, 0.70f)
                .spread(0.88f)
                .energy(lerp(0.24f, 0.55f, norm) * scale)
                .sharpness(0.30f)
                .freq(72f)
                .glide(-20f)
                .decayMs(165f)
                .wave(LHWaveShape.NOISE)
                .effectHash(H_WATER_SPLASH)
                .build());
    }

    /**
     * Background fire crackle pulse while standing in fire / burning.
     */
    public static List<LHEventPacket> burningPulse(float scale) {
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.PLAYER_VITALS)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS | LHFlags.REPLACE_BY_HASH)
                .pos(0f, -0.15f, 0.35f)
                .spread(1.40f)
                .energy(0.45f * scale)
                .sharpness(0.22f)
                .freq(160f)
                .decayMs(155f)
                .wave(LHWaveShape.NOISE)
                .effectHash(H_BURNING_PULSE)
                .build());
    }

    /**
     * Background freezing shiver pulse inside powder snow.
     */
    public static List<LHEventPacket> freezingPulse(float freezePct, float scale) {
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.PLAYER_VITALS)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS | LHFlags.REPLACE_BY_HASH)
                .pos(0f, 0.30f, 0.20f)
                .spread(1.45f)
                .energy((0.25f + 0.35f * clamp(freezePct, 0f, 1f)) * scale)
                .sharpness(0.22f)
                .freq(245f)
                .decayMs(140f)
                .wave(LHWaveShape.TRIANGLE)
                .effectHash(H_FREEZING_PULSE)
                .build());
    }

    /**
     * Gentle localized low-oxygen chest tightness warning underwater.
     */
    public static List<LHEventPacket> lowAirPulse(float airPct, float scale) {
        float urgency = 1.0f - clamp(airPct, 0f, 1f);
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.PLAYER_VITALS)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, 0.35f, 0.92f)
                .spread(0.55f)
                .energy((0.15f + 0.17f * urgency) * scale)
                .sharpness(0.20f)
                .freq(46f)
                .decayMs(150f)
                .wave(LHWaveShape.SINE)
                .effectHash(H_LOW_AIR_PULSE)
                .build());
    }

    /**
     * Heartbeat single beat ("lub" or "dub") positioned at the canonical ABI v1.1 upper-left chest
     * point {@code (-0.30, 0.65, 0.95)} with {@code spread = 0.42} (rows R0+R1, avoiding rib margin R2).
     */
    public static List<LHEventPacket> heartbeatBeat(boolean isPrimaryLub, float healthRatio, float scale) {
        float urgency = 1.0f - clamp(healthRatio, 0f, 1f);
        float energy = (isPrimaryLub ? 0.68f : 0.44f) * (0.78f + 0.42f * urgency) * scale;
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.PLAYER_VITALS)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(TcsProjection.HEART_X, TcsProjection.HEART_Y, TcsProjection.HEART_Z)
                .spread(TcsProjection.HEART_SPREAD)
                .energy(energy)
                .sharpness(isPrimaryLub ? 0.45f : 0.32f)
                .freq(isPrimaryLub ? 54f : 44f)
                .decayMs(isPrimaryLub ? 115f : 90f)
                .wave(LHWaveShape.SINE)
                .effectHash(isPrimaryLub ? H_HEARTBEAT_LUB : H_HEARTBEAT_DUB)
                .build());
    }

    /**
     * Hunger stomach growl on lower front abdomen.
     */
    public static List<LHEventPacket> hungerGrowl(float scale) {
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.PLAYER_VITALS)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, -0.58f, 0.95f)
                .spread(0.68f)
                .energy(0.42f * scale)
                .sharpness(0.18f)
                .freq(42f)
                .glide(18f)
                .decayMs(240f)
                .wave(LHWaveShape.SINE)
                .effectHash(H_HUNGER_GROWL)
                .build());
    }

    /**
     * Eating chew / potion sip pulse.
     */
    public static List<LHEventPacket> consumeTick(boolean isDrink, float scale) {
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.UI_FEEDBACK)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, isDrink ? 0.45f : 0.65f, 0.92f)
                .spread(0.58f)
                .energy(0.38f * scale)
                .sharpness(isDrink ? 0.28f : 0.52f)
                .freq(isDrink ? 85f : 135f)
                .decayMs(80f)
                .wave(LHWaveShape.SINE)
                .effectHash(isDrink ? H_CONSUME_DRINK_TICK : H_CONSUME_EAT_TICK)
                .build());
    }

    /**
     * Consumption completion wave (food, beneficial potion, or harmful potion).
     */
    public static List<LHEventPacket> consumeComplete(boolean beneficialPotion, boolean harmfulPotion, float scale) {
        if (beneficialPotion) {
            return List.of(LHEventPacket.builder()
                    .bus(LHBusId.UI_FEEDBACK)
                    .zone(LHZoneHint.TORSO)
                    .flags(LHFlags.SUPPRESS_EMS)
                    .pos(0f, 0.15f, 0.85f)
                    .spread(1.35f)
                    .energy(0.72f * scale)
                    .sharpness(0.28f)
                    .freq(95f)
                    .glide(110f)
                    .decayMs(260f)
                    .wave(LHWaveShape.SINE)
                    .effectHash(H_POTION_BENEFICIAL)
                    .build());
        } else if (harmfulPotion) {
            return List.of(LHEventPacket.builder()
                    .bus(LHBusId.PLAYER_VITALS)
                    .zone(LHZoneHint.TORSO)
                    .flags(LHFlags.SUPPRESS_EMS)
                    .pos(0f, -0.10f, 0.80f)
                    .spread(1.25f)
                    .energy(0.78f * scale)
                    .sharpness(0.48f)
                    .freq(125f)
                    .glide(-70f)
                    .decayMs(250f)
                    .wave(LHWaveShape.TRIANGLE)
                    .effectHash(H_POTION_HARMFUL)
                    .build());
        }
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.UI_FEEDBACK)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, -0.20f, 0.90f)
                .spread(0.95f)
                .energy(0.52f * scale)
                .sharpness(0.24f)
                .freq(68f)
                .decayMs(175f)
                .wave(LHWaveShape.SINE)
                .effectHash(H_CONSUME_COMPLETE)
                .build());
    }

    /**
     * Vivecraft physical climbing latch pulse on grabbing arm + shoulder.
     */
    public static List<LHEventPacket> climbLatch(boolean isRightHand, float scale) {
        return List.of(
                armPulse(isRightHand, LHBusId.UI_FEEDBACK, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        0.62f * scale, 0.72f, 130f, 88f, LHWaveShape.SINE, H_CLIMB_LATCH),
                shoulderPulse(isRightHand, true, LHBusId.UI_FEEDBACK, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        0.48f * scale, 0.50f, 95f, 95f, H_CLIMB_LATCH)
        );
    }

    /**
     * Vivecraft over-shoulder backpack holster click on upper back shoulder.
     */
    public static List<LHEventPacket> backpackHolster(boolean isRightHand, float scale) {
        return List.of(
                shoulderPulse(isRightHand, false, LHBusId.UI_FEEDBACK, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                        0.68f * scale, 0.70f, 165f, 90f, H_BACKPACK_HOLSTER)
        );
    }

    /**
     * Minimal symmetrical full-vest underwater surround tuned for TrueGear v0.6.0 0-100 scaling.
     */
    public static List<LHEventPacket> swimStroke(float speedNorm, float scale) {
        float e = clamp(0.085f + 0.045f * clamp(speedNorm, 0.0f, 1.0f), 0.085f, 0.130f) * scale;
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.ENVIRONMENT)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS | LHFlags.REPLACE_BY_HASH)
                .pos(0f, 0.0f, 0.0f)
                .spread(2.25f)
                .energy(e)
                .sharpness(0.06f)
                .freq(45f)
                .decayMs(220f)
                .wave(LHWaveShape.SINE)
                .effectHash(H_SWIM_STROKE)
                .build());
    }

    /**
     * Riptide Trident spiral launch burst across torso and throwing arm (shared {@code RiptideLaunch} hash).
     */
    public static List<LHEventPacket> riptideLaunch(boolean isRightHand, float scale) {
        return List.of(
                LHEventPacket.builder()
                        .bus(LHBusId.ENVIRONMENT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS)
                        .pos(0f, 0.10f, 0.35f)
                        .spread(1.75f)
                        .energy(0.88f * scale)
                        .sharpness(0.68f)
                        .freq(72f)
                        .glide(135f)
                        .decayMs(280f)
                        .wave(LHWaveShape.SINE)
                        .effectHash(H_RIPTIDE_LAUNCH)
                        .build(),
                armPulse(isRightHand, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.PREFER_EMS,
                        0.82f * scale, 0.84f, 145f, 130f, LHWaveShape.TRIANGLE, H_RIPTIDE_LAUNCH)
        );
    }

    /**
     * Vivecraft boat rowing stroke on oar shoulder + arm.
     */
    public static List<LHEventPacket> rowStroke(boolean isRightOar, float force, float scale) {
        float e = clamp(0.32f + 0.36f * Math.abs(force), 0.28f, 0.72f) * scale;
        return List.of(
                shoulderPulse(isRightOar, false, LHBusId.ENVIRONMENT, LHFlags.SUPPRESS_EMS, e, 0.32f, 65f, 125f, H_ROW_STROKE),
                armPulse(isRightOar, LHBusId.ENVIRONMENT, LHFlags.SUPPRESS_EMS, e * 0.78f, 0.42f, 75f, 110f, LHWaveShape.SINE, H_ROW_STROKE)
        );
    }

    /**
     * Teleportation spatial whoosh.
     */
    public static List<LHEventPacket> teleportWhoosh(float scale) {
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.UI_FEEDBACK)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, 0.0f, 0.25f)
                .spread(1.55f)
                .energy(0.62f * scale)
                .sharpness(0.28f)
                .freq(80f)
                .glide(160f)
                .decayMs(175f)
                .wave(LHWaveShape.SINE)
                .effectHash(H_TELEPORT_WHOOSH)
                .build());
    }

    /**
     * Elytra glide wind buffeting.
     */
    public static List<LHEventPacket> elytraWind(float speedBlocksPerTick, float scale) {
        float speedNorm = clamp((speedBlocksPerTick - 0.5f) / 1.5f, 0.0f, 1.0f);
        if (speedNorm <= 0.05f) {
            return List.of();
        }
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.ENVIRONMENT)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS | LHFlags.REPLACE_BY_HASH)
                .pos(0f, 0.25f, 0.90f)
                .spread(0.85f)
                .energy((0.18f + 0.28f * speedNorm) * scale)
                .sharpness(0.18f)
                .freq(60f + speedNorm * 55f)
                .decayMs(120f)
                .wave(LHWaveShape.NOISE)
                .effectHash(H_ELYTRA_WIND)
                .build());
    }

    /**
     * Firework Rocket Elytra boost kick across the upper back.
     */
    public static List<LHEventPacket> fireworkBoost(float scale) {
        return List.of(
                LHEventPacket.builder()
                        .bus(LHBusId.WEAPON_RECOIL)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS)
                        .pos(0f, 0.25f, -0.85f)
                        .spread(1.65f)
                        .energy(0.98f * scale)
                        .sharpness(0.72f)
                        .freq(52f)
                        .glide(75f)
                        .decayMs(340f)
                        .wave(LHWaveShape.NOISE)
                        .effectHash(H_FIREWORK_BOOST)
                        .build()
        );
    }

    /**
     * Optional gentle single raindrop tick on upper shoulders/chest.
     */
    public static List<LHEventPacket> rainDrop(float randomX, boolean front, float scale) {
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.ENVIRONMENT)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS | LHFlags.REPLACE_BY_HASH)
                .pos(clamp(randomX, -0.75f, 0.75f), 0.72f, front ? 1.0f : -1.0f)
                .spread(0.46f)
                .energy(0.22f * scale)
                .sharpness(0.30f)
                .freq(220f)
                .decayMs(75f)
                .wave(LHWaveShape.IMPULSE)
                .effectHash(H_RAIN_DROP)
                .build());
    }

    /**
     * Totem of Undying resurrection burst across torso and both arms (shared {@code TotemPop} hash).
     */
    public static List<LHEventPacket> totemPop(float scale) {
        return List.of(
                LHEventPacket.builder()
                        .bus(LHBusId.CRITICAL_IMPACT)
                        .zone(LHZoneHint.TORSO)
                        .flags(LHFlags.ACTIVE_BRAKING | LHFlags.BYPASS_LIMITER | LHFlags.SUPPRESS_EMS)
                        .pos(0f, 0.15f, 0.20f)
                        .spread(2.25f)
                        .energy(1.35f * scale)
                        .sharpness(0.88f)
                        .freq(85f)
                        .glide(175f)
                        .decayMs(440f)
                        .wave(LHWaveShape.SINE)
                        .effectHash(H_TOTEM_POP)
                        .build(),
                armPulse(false, LHBusId.CRITICAL_IMPACT, LHFlags.ACTIVE_BRAKING | LHFlags.PREFER_EMS,
                        1.15f * scale, 0.88f, 140f, 240f, LHWaveShape.SINE, H_TOTEM_POP),
                armPulse(true, LHBusId.CRITICAL_IMPACT, LHFlags.ACTIVE_BRAKING | LHFlags.PREFER_EMS,
                        1.15f * scale, 0.88f, 140f, 240f, LHWaveShape.SINE, H_TOTEM_POP)
        );
    }

    /**
     * Dramatic player death shockwave.
     */
    public static List<LHEventPacket> playerDeath(float scale) {
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.CRITICAL_IMPACT)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.ACTIVE_BRAKING | LHFlags.BYPASS_LIMITER | LHFlags.SUPPRESS_EMS)
                .pos(0f, 0.0f, 0.0f)
                .spread(2.35f)
                .energy(1.40f * scale)
                .sharpness(0.65f)
                .freq(44f)
                .glide(-24f)
                .decayMs(650f)
                .wave(LHWaveShape.SINE)
                .effectHash(H_PLAYER_DEATH)
                .build());
    }

    /**
     * Dimension / portal transition warp pulse.
     */
    public static List<LHEventPacket> portalWarp(float scale) {
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.ENVIRONMENT)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, 0.0f, 0.0f)
                .spread(2.20f)
                .energy(0.95f * scale)
                .sharpness(0.28f)
                .freq(65f)
                .glide(140f)
                .decayMs(480f)
                .wave(LHWaveShape.TRIANGLE)
                .effectHash(H_PORTAL_WARP)
                .build());
    }

    /**
     * Crisp shatter pulse when armor or a held tool/weapon breaks mid-combat.
     */
    public static List<LHEventPacket> equipmentBreak(LHZoneHint zone, float scale) {
        return switch (zone) {
            case HEAD -> List.of(
                    LHEventPacket.builder()
                            .bus(LHBusId.CRITICAL_IMPACT).zone(LHZoneHint.HEAD)
                            .flags(LHFlags.ACTIVE_BRAKING | LHFlags.HEADSHOT | LHFlags.SUPPRESS_EMS)
                            .pos(0f, TcsProjection.HEAD_Y, 0.70f).spread(0.65f)
                            .energy(1.05f * scale).sharpness(0.92f).freq(240f).glide(-90f).decayMs(135f)
                            .wave(LHWaveShape.IMPULSE).effectHash(H_ARMOR_BREAK_HEAD)
                            .build(),
                    LHEventPacket.builder()
                            .bus(LHBusId.CRITICAL_IMPACT).zone(LHZoneHint.TORSO)
                            .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS)
                            .pos(0f, 0.78f, 0.90f).spread(0.55f)
                            .energy(0.72f * scale).sharpness(0.75f).freq(125f).glide(-35f).decayMs(120f)
                            .wave(LHWaveShape.TRIANGLE).effectHash(H_ARMOR_BREAK_HEAD)
                            .build());
            case ARM_LEFT -> List.of(
                    armPulse(false, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.PREFER_EMS,
                            1.15f * scale, 0.92f, 220f, 120f, LHWaveShape.IMPULSE, H_TOOL_BREAK),
                    shoulderPulse(false, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                            0.82f * scale, 0.72f, 150f, 130f, H_TOOL_BREAK));
            case ARM_RIGHT -> List.of(
                    armPulse(true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.PREFER_EMS,
                            1.15f * scale, 0.92f, 220f, 120f, LHWaveShape.IMPULSE, H_TOOL_BREAK),
                    shoulderPulse(true, true, LHBusId.WEAPON_RECOIL, LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS,
                            0.82f * scale, 0.72f, 150f, 130f, H_TOOL_BREAK));
            case FEET -> List.of(
                    LHEventPacket.builder()
                            .bus(LHBusId.CRITICAL_IMPACT).zone(LHZoneHint.FEET)
                            .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS)
                            .pos(0f, TcsProjection.FEET_Y, 0f).spread(1.25f)
                            .energy(1.00f * scale).sharpness(0.88f).freq(180f).decayMs(140f)
                            .wave(LHWaveShape.IMPULSE).effectHash(H_ARMOR_BREAK_FEET)
                            .build(),
                    LHEventPacket.builder()
                            .bus(LHBusId.CRITICAL_IMPACT).zone(LHZoneHint.TORSO)
                            .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS)
                            .pos(0f, -0.75f, 0.35f).spread(0.85f)
                            .energy(0.68f * scale).sharpness(0.70f).freq(95f).decayMs(125f)
                            .wave(LHWaveShape.TRIANGLE).effectHash(H_ARMOR_BREAK_FEET)
                            .build());
            default -> List.of(LHEventPacket.builder()
                    .bus(LHBusId.CRITICAL_IMPACT).zone(LHZoneHint.TORSO)
                    .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS)
                    .pos(0f, 0.15f, 0.25f).spread(1.55f)
                    .energy(1.15f * scale).sharpness(0.92f).freq(210f).glide(-100f).decayMs(155f)
                    .wave(LHWaveShape.IMPULSE).effectHash(H_ARMOR_BREAK_TORSO)
                    .build());
        };
    }

    /**
     * XP level-up shimmer across upper chest.
     */
    public static List<LHEventPacket> levelUp(float scale) {
        return List.of(LHEventPacket.builder()
                .bus(LHBusId.UI_FEEDBACK)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.SUPPRESS_EMS)
                .pos(0f, 0.45f, 0.90f)
                .spread(1.15f)
                .energy(0.60f * scale)
                .sharpness(0.38f)
                .freq(140f)
                .glide(120f)
                .decayMs(220f)
                .wave(LHWaveShape.SINE)
                .effectHash(H_LEVEL_UP)
                .build());
    }

    // =========================================================================
    // Helper builders (ABI v1.1 pure TCS geometry & explicit EMS flags)
    // =========================================================================

    private static void addTorsoOrFlank(
            List<LHEventPacket> out,
            TcsProjection.HitPoint hp,
            float spread,
            float energy,
            float sharpness,
            float freq,
            float glide,
            float decayMs,
            LHWaveShape wave,
            LHBusId bus,
            int flags,
            int effectHash
    ) {
        // Emit 1 clean directional packet; lateral flank spanning is handled by LoomLiteEngine / PCVR Core
        out.add(LHEventPacket.builder()
                .bus(bus).zone(hp.zoneHint()).flags(flags)
                .pos(hp.x(), hp.y(), hp.z())
                .spread(spread)
                .energy(energy).sharpness(sharpness).freq(freq).glide(glide).decayMs(decayMs)
                .wave(wave).effectHash(effectHash)
                .build());
    }

    /**
     * Adds a companion upper-chest collarbone cue (sharing the same {@code effectHash}) when a strike
     * lands on {@link LHZoneHint#HEAD}, so vest-only players without head hardware still feel headshots clearly.
     */
    private static void addHeadshotCollarboneCue(
            List<LHEventPacket> out,
            TcsProjection.HitPoint hp,
            float primaryEnergy,
            float primaryDecayMs,
            int effectHash
    ) {
        if (hp.zoneHint() != LHZoneHint.HEAD) {
            return;
        }
        out.add(LHEventPacket.builder()
                .bus(LHBusId.CRITICAL_IMPACT)
                .zone(LHZoneHint.TORSO)
                .flags(LHFlags.ACTIVE_BRAKING | LHFlags.SUPPRESS_EMS)
                .pos(clamp(hp.x() * 0.50f, -0.45f, 0.45f), 0.78f, hp.z() >= 0f ? 0.90f : -0.90f)
                .spread(0.55f)
                .energy(primaryEnergy * 0.65f)
                .sharpness(0.75f)
                .freq(95f)
                .glide(-22f)
                .decayMs(Math.max(110f, primaryDecayMs * 0.85f))
                .wave(LHWaveShape.TRIANGLE)
                .effectHash(effectHash)
                .build());
    }

    private static LHEventPacket armPulse(
            boolean isRightHand,
            LHBusId bus,
            int flags,
            float energy,
            float sharpness,
            float freq,
            float decayMs,
            LHWaveShape wave,
            int effectHash
    ) {
        return LHEventPacket.builder()
                .bus(bus)
                .zone(TcsProjection.armZone(isRightHand))
                .flags(flags)
                .pos(TcsProjection.armX(isRightHand), TcsProjection.ARM_Y, TcsProjection.ARM_Z)
                .spread(0.50f)
                .energy(energy)
                .sharpness(sharpness)
                .freq(freq)
                .decayMs(decayMs)
                .wave(wave)
                .effectHash(effectHash)
                .build();
    }

    private static LHEventPacket shoulderPulse(
            boolean isRightHand,
            boolean front,
            LHBusId bus,
            int flags,
            float energy,
            float sharpness,
            float freq,
            float decayMs,
            int effectHash
    ) {
        return LHEventPacket.builder()
                .bus(bus)
                .zone(LHZoneHint.TORSO)
                .flags(flags)
                .pos(TcsProjection.shoulderX(isRightHand), TcsProjection.SHOULDER_Y,
                        front ? TcsProjection.SHOULDER_FRONT_Z : TcsProjection.SHOULDER_BACK_Z)
                .spread(0.56f)
                .energy(energy)
                .sharpness(sharpness)
                .freq(freq)
                .decayMs(decayMs)
                .wave(LHWaveShape.SINE)
                .effectHash(effectHash)
                .build();
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * clamp(t, 0.0f, 1.0f);
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }
}
