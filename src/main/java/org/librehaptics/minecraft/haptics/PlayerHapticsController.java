package org.librehaptics.minecraft.haptics;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
//? if >=1.20.5 {
import net.minecraft.core.component.DataComponents;
//?}
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
//? if <1.20.5 {
/*import net.minecraft.world.item.HoneyBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.PotionUtils;
*///?} else {
import net.minecraft.world.item.alchemy.PotionContents;
//?}
//? if >=1.21.2 {
import net.minecraft.world.item.component.Consumable;
//?}
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.librehaptics.minecraft.config.LibreHapticsConfig;
import org.librehaptics.minecraft.protocol.LHEventPacket;
import org.librehaptics.minecraft.protocol.LHUdpClient;
import org.librehaptics.minecraft.protocol.LHZoneHint;
import org.librehaptics.minecraft.spatial.TcsProjection;
import org.librehaptics.minecraft.vr.VRContextSnapshot;
import org.librehaptics.minecraft.vr.VivecraftBridge;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;

/**
 * Core stateful haptic controller running strictly on the Minecraft client thread (zero background threads).
 *
 * <p>Implements defensive modding principles across QuestCraft, PCVR Vivecraft, and PC Flat:
 * <ul>
 *   <li>Strict local-player filtering (never triggers on remote multiplayer players),</li>
 *   <li>Null-safe guards during level transitions / respawns / loading screens,</li>
 *   <li>Deduplication between {@code ClientboundDamageEventPacket} and {@code LocalPlayer.hurtTo},</li>
 *   <li>Rate-limiting on continuous signals (heartbeat, mining, fire, swim, rain, elytra).</li>
 * </ul>
 */
public final class PlayerHapticsController {

    //? if >=1.21.2 {
    private static final byte EVENT_TOTEM = EntityEvent.PROTECTED_FROM_DEATH;
    //?} else {
    /*private static final byte EVENT_TOTEM = EntityEvent.TALISMAN_ACTIVATE;
    *///?}

    private static final long UNSET_MS = -1_000_000L;

    private final LHUdpClient client;
    private final VivecraftBridge vrBridge;
    private final LongSupplier clockMs;
    private volatile LibreHapticsConfig config;

    private VRContextSnapshot latestVr = VRContextSnapshot.fallback(0f, false);

    // Health / damage deduplication state
    private float lastHealth = -1.0f;
    private float lastAbsorption = 0.0f;
    private int prevHurtTime = 0;
    private boolean wasDead = false;
    private DamageSource pendingDamageSource = null;
    private Vec3 pendingDamageSourcePos = null;
    private long pendingDamageTimestampMs = UNSET_MS;
    private boolean pendingDamageEmitted = true;
    private long lastDamageEmitMs = UNSET_MS;
    private long lastTotemPopMs = UNSET_MS;

    // Crossbow / Bow state
    private boolean wasVrBowDrawing = false;
    private float lastVrBowDrawPct = 0.0f;
    private int lastBowStep = 0;
    private boolean bowFullNotified = false;
    private boolean wasCrossbowCharging = false;

    // Locomotion & VR tracker edge states
    private boolean prevClimbMain = false;
    private boolean prevClimbOff = false;
    private boolean prevBackpackMain = false;
    private boolean prevBackpackOff = false;
    private boolean prevTeleportAiming = false;
    private Vec3 lastPlayerPos = null;
    private boolean wasOnGround = true;
    private boolean wasInWater = false;
    private boolean prevAutoSpinAttack = false;
    private float peakAirFallDistance = 0.0f;
    private int lastXpLevel = -1;
    private ResourceKey<Level> lastDimension = null;

    // Rate-limiters (monotonic ms timestamps)
    private long lastMiningTickMs = UNSET_MS;
    private long lastFirePulseMs = UNSET_MS;
    private long lastFreezePulseMs = UNSET_MS;
    private long lastLowAirPulseMs = UNSET_MS;
    private long lastWaterSplashMs = UNSET_MS;
    private long lastSwimPulseMs = UNSET_MS;
    private long lastRowPulseMs = UNSET_MS;
    private long lastElytraPulseMs = UNSET_MS;
    private long lastConsumeTickMs = UNSET_MS;
    private long lastHungerPulseMs = UNSET_MS;
    private long lastRainDropMs = UNSET_MS;
    private long lastShieldBlockMs = UNSET_MS;

    // Wave 6 active sustained loop flags
    private boolean activeFire = false;
    private boolean activeFreeze = false;
    private boolean activeSwim = false;
    private boolean activeElytra = false;
    private boolean activeRain = false;

    // Lub-dub cardiac cycle (zero threads, pure tick clock!)
    private long nextHeartbeatMs = 0L;
    private long pendingDubMs = 0L;
    private boolean heartbeatInitialized = false;
    private boolean pendingDubActive = false;
    private float pendingDubHealthRatio = 0.25f;

    private static LongSupplier createDefaultClockMs() {
        final long epochNs = System.nanoTime();
        return () -> (System.nanoTime() - epochNs) / 1_000_000L;
    }

    public PlayerHapticsController(LHUdpClient client, VivecraftBridge vrBridge, LibreHapticsConfig config) {
        this(client, vrBridge, config, createDefaultClockMs());
    }

    public PlayerHapticsController(LHUdpClient client, VivecraftBridge vrBridge, LibreHapticsConfig config, LongSupplier clockMs) {
        this.client = client;
        this.vrBridge = vrBridge;
        this.config = config;
        this.clockMs = clockMs != null ? clockMs : createDefaultClockMs();
    }

    public void updateConfig(LibreHapticsConfig newConfig) {
        boolean wasEnabled = client.isEnabled();
        this.config = newConfig;
        String effectiveHost = newConfig.resolveEffectiveHost();
        int effectivePort = newConfig.resolveEffectivePort();
        boolean endpointChanged = !effectiveHost.equals(client.getHost()) || effectivePort != client.getPort();
        client.setGlobalIntensityScale(newConfig.globalIntensity);
        client.setDebugLogging(newConfig.debugLog);
        if (!newConfig.enabled) {
            stopAllSustained();
            client.setEnabled(false);
            if (endpointChanged) {
                client.configureEndpoint(effectiveHost, effectivePort);
            }
        } else {
            client.setEnabled(true);
            if (endpointChanged) {
                String currentGameId = client.getActiveGameId();
                boolean hadGameId = currentGameId != null && !currentGameId.isBlank();
                client.configureEndpoint(effectiveHost, effectivePort);
                if (!wasEnabled && !hadGameId) {
                    client.sendSetActiveGame(HapticSynthesizer.GAME_ID);
                }
            } else if (!wasEnabled) {
                client.sendSetActiveGame(HapticSynthesizer.GAME_ID);
            }
        }
    }

    public void onWorldJoin() {
        if (config != null && config.enabled) {
            client.sendSetActiveGame(HapticSynthesizer.GAME_ID);
        }
    }

    public LibreHapticsConfig getConfig() {
        return config;
    }

    public LHUdpClient getClient() {
        return client;
    }

    public VRContextSnapshot getLatestVrSnapshot() {
        return latestVr;
    }

    public boolean isVivecraftDetected() {
        return vrBridge.isAvailable();
    }

    public void stopAllSustained() {
        if (activeFire) {
            client.sendStopByHash(HapticSynthesizer.H_BURNING_PULSE);
            activeFire = false;
        }
        if (activeFreeze) {
            client.sendStopByHash(HapticSynthesizer.H_FREEZING_PULSE);
            activeFreeze = false;
        }
        if (activeSwim) {
            client.sendStopByHash(HapticSynthesizer.H_SWIM_STROKE);
            activeSwim = false;
        }
        if (activeElytra) {
            client.sendStopByHash(HapticSynthesizer.H_ELYTRA_WIND);
            activeElytra = false;
        }
        if (activeRain) {
            client.sendStopByHash(HapticSynthesizer.H_RAIN_DROP);
            activeRain = false;
        }
    }

    public void resetSession() {
        stopAllSustained();
        lastHealth = -1.0f;
        lastAbsorption = 0.0f;
        prevHurtTime = 0;
        wasDead = false;
        pendingDamageSource = null;
        pendingDamageSourcePos = null;
        pendingDamageTimestampMs = UNSET_MS;
        pendingDamageEmitted = true;
        lastDamageEmitMs = UNSET_MS;
        lastTotemPopMs = UNSET_MS;
        lastMiningTickMs = UNSET_MS;
        lastFirePulseMs = UNSET_MS;
        lastFreezePulseMs = UNSET_MS;
        lastLowAirPulseMs = UNSET_MS;
        lastWaterSplashMs = UNSET_MS;
        lastSwimPulseMs = UNSET_MS;
        lastRowPulseMs = UNSET_MS;
        lastElytraPulseMs = UNSET_MS;
        lastConsumeTickMs = UNSET_MS;
        lastHungerPulseMs = UNSET_MS;
        lastRainDropMs = UNSET_MS;
        lastShieldBlockMs = UNSET_MS;
        wasVrBowDrawing = false;
        lastVrBowDrawPct = 0.0f;
        lastBowStep = 0;
        bowFullNotified = false;
        wasCrossbowCharging = false;
        prevClimbMain = false;
        prevClimbOff = false;
        prevBackpackMain = false;
        prevBackpackOff = false;
        prevTeleportAiming = false;
        lastPlayerPos = null;
        wasOnGround = true;
        wasInWater = false;
        prevAutoSpinAttack = false;
        peakAirFallDistance = 0.0f;
        lastXpLevel = -1;
        lastDimension = null;
        nextHeartbeatMs = 0L;
        pendingDubMs = 0L;
        heartbeatInitialized = false;
        pendingDubActive = false;
    }

    /**
     * Main 20 Hz client tick update.
     */
    public void onClientTick(Minecraft mc) {
        if (mc == null || !config.enabled) {
            stopAllSustained();
            return;
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            if (lastHealth >= 0f || activeFire || activeFreeze || activeSwim || activeElytra || activeRain) {
                resetSession();
            }
            return;
        }
        if (mc.isPaused()) {
            stopAllSustained();
            pendingDubActive = false;
            return;
        }

        long now = clockMs.getAsLong();
        boolean mainArmIsLeft = player.getMainArm() == HumanoidArm.LEFT;
        latestVr = vrBridge.poll(player.getYRot(), mainArmIsLeft);

        // First tick initialization (prevent spurious hits/level-ups on world join)
        if (lastHealth < 0.0f) {
            lastHealth = player.getHealth();
            lastAbsorption = player.getAbsorptionAmount();
            prevHurtTime = player.hurtTime;
            wasDead = player.isDeadOrDying();
            lastXpLevel = player.experienceLevel;
            lastDimension = level.dimension();
            lastPlayerPos = player.position();
            wasOnGround = player.onGround();
            wasInWater = player.isInWater();
            prevAutoSpinAttack = player.isAutoSpinAttack();
            return;
        }

        if (player.isSpectator()) {
            stopAllSustained();
            pendingDubActive = false;
            heartbeatInitialized = false;
            lastHealth = player.getHealth();
            lastAbsorption = player.getAbsorptionAmount();
            prevHurtTime = player.hurtTime;
            wasOnGround = player.onGround();
            wasInWater = player.isInWater();
            prevAutoSpinAttack = player.isAutoSpinAttack();
            lastPlayerPos = player.position();
            peakAirFallDistance = 0.0f;
            return;
        }

        // Dimension / Portal transition check
        ResourceKey<Level> currentDim = level.dimension();
        if (lastDimension != null && !lastDimension.equals(currentDim)) {
            if (config.vrLocomotionAndBody) {
                emit(HapticSynthesizer.portalWarp(config.environmentIntensity));
            }
            lastDimension = currentDim;
            lastPlayerPos = player.position();
            peakAirFallDistance = 0.0f;
        }

        // Death / Respawn tracking
        boolean isDead = player.isDeadOrDying() || player.getHealth() <= 0.0f;
        if (isDead) {
            if (!wasDead) {
                wasDead = true;
                stopAllSustained();
                heartbeatInitialized = false;
                pendingDubActive = false;
                if (config.combatDamage) {
                    emit(HapticSynthesizer.playerDeath(config.damageIntensity));
                }
            }
            lastHealth = 0.0f;
            lastAbsorption = 0.0f;
            return;
        } else if (wasDead) {
            wasDead = false;
            lastHealth = player.getHealth();
            lastAbsorption = player.getAbsorptionAmount();
        }

        // Multi-path damage detection (HP drop, hurtTime flash edge, or zero-HP DamageEvent packet)
        float currentTotalHp = player.getHealth() + player.getAbsorptionAmount();
        float prevTotalHp = lastHealth + lastAbsorption;
        int curHurtTime = player.hurtTime;
        boolean hurtTimeTriggered = curHurtTime > prevHurtTime && curHurtTime >= 8;

        if (currentTotalHp < prevTotalHp - 0.01f) {
            float dmg = prevTotalHp - currentTotalHp;
            processPlayerDamage(player, dmg, now);
        } else if (hurtTimeTriggered && (now - lastDamageEmitMs) >= 110L) {
            // Light fallback: red hurt animation triggered on client even if hurtTo/HP delta was bypassed
            processPlayerDamage(player, 2.0f, now);
        } else if (!pendingDamageEmitted && pendingDamageSource != null && (now - pendingDamageTimestampMs) >= 35L) {
            // Damage event arrived with zero HP loss (e.g. snowball / resistance / full absorption)
            pendingDamageEmitted = true;
            DamageSource src = pendingDamageSource;
            Vec3 srcPos = pendingDamageSourcePos;
            pendingDamageSource = null;
            pendingDamageSourcePos = null;
            if (now - lastDamageEmitMs >= 110L) {
                emitDamage(player, src, srcPos, 1.0f, now);
            }
        }
        lastHealth = player.getHealth();
        lastAbsorption = player.getAbsorptionAmount();
        prevHurtTime = curHurtTime;

        // Pending dub beat of heartbeat
        if (pendingDubActive && now >= pendingDubMs) {
            pendingDubActive = false;
            if (config.vitalsAndHeartbeat && !isDead) {
                emit(HapticSynthesizer.heartbeatBeat(false, pendingDubHealthRatio, config.vitalsIntensity));
            }
        }

        // Low-health heartbeat cycle
        tickHeartbeat(player, now);

        // Weapons: VR BowTracker + vanilla bow/crossbow charge
        tickWeapons(player, now);

        // VR physical trackers (climbing, backpack, rowing, teleport) + swimming + elytra + landing
        tickLocomotionAndVr(player, level, now);

        // Environmental & status vitals (fire, freezing, drowning air, hunger, eating chews, rain)
        tickEnvironmentAndVitals(player, level, now);

        // XP level up
        if (player.experienceLevel > lastXpLevel && lastXpLevel >= 0) {
            if (config.vrLocomotionAndBody) {
                emit(HapticSynthesizer.levelUp(config.locomotionIntensity));
            }
        }
        lastXpLevel = player.experienceLevel;
    }

    // =========================================================================
    // Event Hooks invoked by Mixins
    // =========================================================================

    /**
     * Called from {@code ClientPacketListenerMixin} on {@code ClientboundDamageEventPacket} for the LOCAL player only.
     */
    public void onDamageEventPacket(LocalPlayer player, DamageSource source, Vec3 sourcePos) {
        if (!config.enabled || !config.combatDamage || player == null || player.isSpectator() || wasDead) {
            return;
        }
        long now = clockMs.getAsLong();
        if (now - lastDamageEmitMs < 65L) {
            return;
        }
        // ClientPacketListenerMixin and LivingEntityMixin both observe handleDamageEvent; preserve richer sourcePos
        boolean preserveExistingPos = !pendingDamageEmitted
                && (now - pendingDamageTimestampMs) < 50L
                && pendingDamageSourcePos != null
                && sourcePos == null;
        this.pendingDamageSource = source != null ? source : this.pendingDamageSource;
        if (!preserveExistingPos) {
            this.pendingDamageSourcePos = sourcePos;
        }
        this.pendingDamageTimestampMs = now;
        this.pendingDamageEmitted = false;
    }

    /**
     * Called from {@code LocalPlayerMixin} on {@code LocalPlayer.hurtTo(float newHealth)}.
     */
    public void onPlayerHurtTo(LocalPlayer player, float newHealth) {
        if (!config.enabled || !config.combatDamage || player == null || player.isSpectator() || wasDead) {
            return;
        }
        long now = clockMs.getAsLong();
        float currentHp = player.getHealth();
        float delta = Math.max(lastHealth - newHealth, currentHp - newHealth);
        if (delta > 0.01f) {
            processPlayerDamage(player, delta, now);
        }
        lastHealth = Math.max(0.0f, newHealth);
    }

    /**
     * Called from {@code ClientPacketListenerMixin} on {@code ClientboundExplodePacket}.
     */
    public void onExplosion(LocalPlayer player, Vec3 center) {
        if (!config.enabled || !config.explosionsAndWeather || player == null || center == null
                || player.isSpectator() || wasDead || player.isDeadOrDying()) {
            return;
        }
        Vec3 chest = getPlayerChestPos(player);
        double dx = center.x - chest.x;
        double dy = center.y - chest.y;
        double dz = center.z - chest.z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        emit(HapticSynthesizer.explosionShockwave(
                dx, dy, dz,
                latestVr.bodyYawRad(),
                dist,
                config.maxExplosionDistanceBlocks,
                config.environmentIntensity));
    }

    /**
     * Called from {@code ClientPacketListenerMixin} when a {@code LIGHTNING_BOLT} spawns nearby.
     */
    public void onLightningSpawn(LocalPlayer player, double x, double y, double z) {
        if (!config.enabled || !config.explosionsAndWeather || player == null
                || player.isSpectator() || wasDead || player.isDeadOrDying()) {
            return;
        }
        double dist = player.position().distanceTo(new Vec3(x, y, z));
        emit(HapticSynthesizer.thunderRumble(dist, 42.0f, config.environmentIntensity));
    }

    /**
     * Triggered on shield block or shield disable (via {@code EntityEvent} on &lt;=1.21.4 or {@code SoundEvents.SHIELD_*} on &gt;=1.21.5).
     */
    public void onShieldBlock(LocalPlayer player, boolean disabled) {
        if (!config.enabled || !config.weaponsAndTools || player == null
                || player.isSpectator() || wasDead || player.isDeadOrDying()) {
            return;
        }
        long now = clockMs.getAsLong();
        if (now - lastShieldBlockMs < 80L) {
            return;
        }
        lastShieldBlockMs = now;
        boolean rightShield = resolveShieldHandIsRight(player);
        float boost = disabled ? 1.25f : 1.0f;
        emit(HapticSynthesizer.shieldBlock(rightShield, config.weaponIntensity * boost));
    }

    /**
     * Called from {@code LocalPlayerMixin} / {@code ClientPacketListenerMixin} for entity status bytes.
     */
    public void onLocalPlayerEntityEvent(LocalPlayer player, byte eventId) {
        if (!config.enabled || player == null || player.isSpectator()) {
            return;
        }
        if (eventId == EVENT_TOTEM) {
            if (config.combatDamage) {
                long now = clockMs.getAsLong();
                if (now - lastTotemPopMs < 250L) {
                    return;
                }
                lastTotemPopMs = now;
                emit(HapticSynthesizer.totemPop(config.damageIntensity));
            }
            return;
        }
        if (wasDead || player.isDeadOrDying()) {
            return;
        }
        //? if <1.21.5 {
        if (eventId == EntityEvent.ATTACK_BLOCKED || eventId == EntityEvent.SHIELD_DISABLED) {
            onShieldBlock(player, eventId == EntityEvent.SHIELD_DISABLED);
            return;
        }
        //?}
        if (config.weaponsAndTools && eventId == EntityEvent.MAINHAND_BREAK) {
            boolean right = isHandRight(player, InteractionHand.MAIN_HAND);
            emit(HapticSynthesizer.equipmentBreak(TcsProjection.armZone(right), config.weaponIntensity));
        } else if (config.weaponsAndTools && eventId == EntityEvent.OFFHAND_BREAK) {
            boolean right = isHandRight(player, InteractionHand.OFF_HAND);
            emit(HapticSynthesizer.equipmentBreak(TcsProjection.armZone(right), config.weaponIntensity));
        } else if (config.combatDamage && eventId == EntityEvent.HEAD_BREAK) {
            emit(HapticSynthesizer.equipmentBreak(LHZoneHint.HEAD, config.damageIntensity));
        } else if (config.combatDamage && (eventId == EntityEvent.CHEST_BREAK || eventId == EntityEvent.LEGS_BREAK)) {
            emit(HapticSynthesizer.equipmentBreak(LHZoneHint.TORSO, config.damageIntensity));
        } else if (config.combatDamage && eventId == EntityEvent.FEET_BREAK) {
            emit(HapticSynthesizer.equipmentBreak(LHZoneHint.FEET, config.damageIntensity));
        }
    }

    /**
     * Called from {@code MultiPlayerGameModeMixin} on {@code attack(Player, Entity)}.
     */
    public void onMeleeAttack(LocalPlayer player, Entity target) {
        if (!config.enabled || !config.weaponsAndTools || player == null || target == null
                || player.isSpectator() || wasDead || player.isDeadOrDying()) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        HapticSynthesizer.WeaponKind weaponKind = classifyWeapon(stack);
        float charge = player.getAttackStrengthScale(0.5f);
        float fallDist = (float) player.fallDistance;
        boolean isCrit = fallDist > 0.0f
                && !player.onGround()
                && !player.onClimbable()
                && !player.isInWater()
                && !player.isPassenger()
                && charge > 0.9f;
        float weaponScale = config.weaponIntensity;
        if (weaponKind == HapticSynthesizer.WeaponKind.MACE && fallDist > 1.5f) {
            weaponScale *= 1.0f + Math.min(0.45f, fallDist / 12.0f);
        }
        boolean rightHand = isHandRight(player, InteractionHand.MAIN_HAND);
        emit(HapticSynthesizer.meleeHit(rightHand, weaponKind, charge, isCrit, weaponScale));
    }

    /**
     * Called from {@code MultiPlayerGameModeMixin} on {@code continueDestroyBlock}.
     */
    public void onMiningTick(LocalPlayer player, ClientLevel level, BlockPos pos) {
        if (!config.enabled || !config.weaponsAndTools || player == null || level == null || pos == null
                || player.isSpectator() || wasDead || player.isDeadOrDying()) {
            return;
        }
        long now = clockMs.getAsLong();
        if (now - lastMiningTickMs < 130L) {
            return;
        }
        lastMiningTickMs = now;
        BlockState state = level.getBlockState(pos);
        float hardness = Math.max(0.2f, state.getDestroySpeed(level, pos));
        boolean rightHand = isHandRight(player, InteractionHand.MAIN_HAND);
        emit(HapticSynthesizer.miningTick(rightHand, hardness, config.weaponIntensity));
    }

    /**
     * Called from {@code MultiPlayerGameModeMixin} on {@code destroyBlock} return == true.
     */
    public void onBlockBroken(LocalPlayer player, ClientLevel level, BlockPos pos, BlockState brokenState) {
        if (!config.enabled || !config.weaponsAndTools || player == null
                || player.isSpectator() || wasDead || player.isDeadOrDying()) {
            return;
        }
        float hardness = (level != null && pos != null && brokenState != null)
                ? Math.max(0.2f, brokenState.getDestroySpeed(level, pos))
                : 1.5f;
        boolean rightHand = isHandRight(player, InteractionHand.MAIN_HAND);
        emit(HapticSynthesizer.blockBreak(rightHand, hardness, config.weaponIntensity));
    }

    /**
     * Called from {@code MultiPlayerGameModeMixin} at HEAD of {@code useItem(Player, InteractionHand)}.
     */
    public void onUseItem(LocalPlayer player, InteractionHand hand) {
        if (!config.enabled || !config.weaponsAndTools || player == null || hand == null
                || player.isSpectator() || wasDead || player.isDeadOrDying()) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty()) {
            return;
        }
        boolean rightHand = isHandRight(player, hand);

        if (stack.is(Items.FIREWORK_ROCKET) && player.isFallFlying()) {
            if (config.vrLocomotionAndBody) {
                emit(HapticSynthesizer.fireworkBoost(config.weaponIntensity));
            }
            return;
        }

        if (stack.is(Items.CROSSBOW) && CrossbowItem.isCharged(stack)) {
            emit(HapticSynthesizer.crossbowFire(rightHand, config.weaponIntensity));
            return;
        }

        //? if >=1.21 {
        if (stack.is(Items.ENDER_PEARL) || stack.is(Items.WIND_CHARGE)) {
        //?} else {
        /*if (stack.is(Items.ENDER_PEARL)) {
        *///?}
            emit(HapticSynthesizer.itemThrow(rightHand, 0.72f, config.weaponIntensity));
        } else if (stack.is(Items.SNOWBALL) || stack.is(Items.EGG) || stack.is(Items.FISHING_ROD)) {
            emit(HapticSynthesizer.itemThrow(rightHand, 0.42f, config.weaponIntensity));
        }
    }

    /**
     * Called from {@code MultiPlayerGameModeMixin} at HEAD of {@code releaseUsingItem(Player)}.
     */
    public void onReleaseUsingItem(LocalPlayer player) {
        if (!config.enabled || !config.weaponsAndTools || player == null || !player.isUsingItem()
                || player.isSpectator() || wasDead || player.isDeadOrDying()) {
            return;
        }
        ItemStack using = player.getUseItem();
        if (using.isEmpty()) {
            return;
        }
        int usedTicks = player.getTicksUsingItem();
        if (using.is(Items.BOW) && usedTicks >= 3) {
            float power = Math.min(1.0f, usedTicks / 20.0f);
            boolean drawRight = latestVr.vrActive()
                    ? latestVr.isControllerRightHand(0)
                    : isHandRight(player, player.getUsedItemHand());
            emit(HapticSynthesizer.bowRelease(drawRight, Math.max(power, lastVrBowDrawPct), config.weaponIntensity));
            wasVrBowDrawing = false;
            lastVrBowDrawPct = 0.0f;
            lastBowStep = 0;
            bowFullNotified = false;
        } else if (using.is(Items.TRIDENT) && usedTicks >= 10) {
            boolean rightHand = isHandRight(player, player.getUsedItemHand());
            emit(HapticSynthesizer.itemThrow(rightHand, 0.88f, config.weaponIntensity));
        }
    }

    /**
     * Called from {@code LivingEntityMixin} at HEAD of {@code completeUsingItem()} for the LOCAL player.
     */
    public void onConsumeComplete(LocalPlayer player, ItemStack stack) {
        if (!config.enabled || !config.vitalsAndHeartbeat || player == null || stack == null || stack.isEmpty()
                || player.isSpectator() || wasDead || player.isDeadOrDying()) {
            return;
        }
        if (!isConsumableStack(stack)) {
            return;
        }

        boolean beneficial = false;
        boolean harmful = false;
        //? if >=1.20.5 {
        PotionContents potionContents = stack.get(DataComponents.POTION_CONTENTS);
        if (potionContents != null) {
            for (MobEffectInstance eff : potionContents.getAllEffects()) {
                if (eff.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                    harmful = true;
                } else if (eff.getEffect().value().isBeneficial()) {
                    beneficial = true;
                }
            }
        }
        //?} else {
        /*for (MobEffectInstance eff : PotionUtils.getMobEffects(stack)) {
            if (eff.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                harmful = true;
            } else if (eff.getEffect().isBeneficial()) {
                beneficial = true;
            }
        }
        *///?}
        emit(HapticSynthesizer.consumeComplete(beneficial, harmful, config.vitalsIntensity));
    }

    // =========================================================================
    // Internal Per-Tick Subsystems
    // =========================================================================

    private void processPlayerDamage(LocalPlayer player, float damageAmount, long now) {
        if (!config.combatDamage || damageAmount <= 0.01f) {
            return;
        }
        if (now - lastDamageEmitMs < 65L) {
            return;
        }

        DamageSource src;
        Vec3 srcPos = null;
        if (pendingDamageSource != null && (now - pendingDamageTimestampMs) < 250L) {
            src = pendingDamageSource;
            srcPos = pendingDamageSourcePos;
            pendingDamageSource = null;
            pendingDamageSourcePos = null;
            pendingDamageEmitted = true;
        } else {
            src = player.getLastDamageSource();
            if (src != null) {
                srcPos = src.getSourcePosition();
            }
        }
        emitDamage(player, src, srcPos, damageAmount, now);
    }

    private void emitDamage(LocalPlayer player, DamageSource src, Vec3 explicitSrcPos, float damageAmount, long now) {
        lastDamageEmitMs = now;
        HapticSynthesizer.DamageKind kind = classifyDamage(src);
        TcsProjection.HitPoint hitPoint = resolveHitPoint(player, src, explicitSrcPos);
        emit(HapticSynthesizer.damage(kind, damageAmount, hitPoint, config.damageIntensity));
    }

    private TcsProjection.HitPoint resolveHitPoint(LocalPlayer player, DamageSource src, Vec3 explicitSrcPos) {
        Vec3 chest = getPlayerChestPos(player);
        float bodyYawRad = latestVr.bodyYawRad();

        // 1. Exact direct entity (arrow, trident, zombie, etc.)
        if (src != null) {
            Entity direct = src.getDirectEntity();
            if (direct != null && direct != player) {
                boolean exactHeight = direct instanceof Projectile;
                Vec3 pos = exactHeight
                        ? direct.position()
                        : direct.position().add(0.0, direct.getBbHeight() * 0.65, 0.0);
                return TcsProjection.projectWorldDelta(
                        pos.x - chest.x, pos.y - chest.y, pos.z - chest.z, bodyYawRad, exactHeight);
            }

            Vec3 srcPos = explicitSrcPos != null ? explicitSrcPos : src.getSourcePosition();
            if (srcPos != null) {
                return TcsProjection.projectWorldDelta(
                        srcPos.x - chest.x, srcPos.y - chest.y, srcPos.z - chest.z, bodyYawRad, false);
            }

            Entity attacker = src.getEntity();
            if (attacker != null && attacker != player) {
                Vec3 pos = attacker.position().add(0.0, attacker.getBbHeight() * 0.65, 0.0);
                return TcsProjection.projectWorldDelta(
                        pos.x - chest.x, pos.y - chest.y, pos.z - chest.z, bodyYawRad, false);
            }
        }

        // 2. Vanilla hurtDir fallback (works on multiplayer servers without Vivecraft server plugin!)
        float hurtDir = player.getHurtDir();
        if (Float.isFinite(hurtDir)) {
            return TcsProjection.projectFromVanillaHurtDir(hurtDir, player.getYRot(), bodyYawRad);
        }

        return null;
    }

    private void tickHeartbeat(LocalPlayer player, long now) {
        if (!config.vitalsAndHeartbeat) {
            return;
        }
        float hp = player.getHealth();
        if (hp <= 0.0f || hp > config.lowHealthHeartbeatThreshold) {
            heartbeatInitialized = false;
            pendingDubActive = false;
            nextHeartbeatMs = 0L;
            return;
        }

        float ratio = Math.max(0.0f, Math.min(1.0f, hp / Math.max(1.0f, config.lowHealthHeartbeatThreshold)));
        // Dynamic BPM: 72 BPM at threshold -> 126 BPM at 1 HP
        float bpm = 126.0f - ratio * 54.0f;
        long cycleMs = (long) (60000.0f / bpm);
        long dubOffsetMs = (long) (cycleMs * 0.24f);

        if (!heartbeatInitialized || now >= nextHeartbeatMs) {
            emit(HapticSynthesizer.heartbeatBeat(true, ratio, config.vitalsIntensity));
            pendingDubMs = now + dubOffsetMs;
            pendingDubActive = true;
            pendingDubHealthRatio = ratio;
            nextHeartbeatMs = now + cycleMs;
            heartbeatInitialized = true;
        }
    }

    private void tickWeapons(LocalPlayer player, long now) {
        if (!config.weaponsAndTools) {
            return;
        }

        // 1. Vivecraft physical BowTracker
        if (latestVr.vrActive()) {
            boolean drawing = latestVr.bowDrawing();
            if (drawing) {
                float pct = latestVr.bowDrawPercent();
                int step = (int) Math.floor(pct * 6.0f); // 6 tactile tension notches
                boolean drawRight = latestVr.isControllerRightHand(0);
                if (step > lastBowStep && step > 0) {
                    boolean full = latestVr.bowCharged() && !bowFullNotified;
                    if (full) {
                        bowFullNotified = true;
                    }
                    emit(HapticSynthesizer.bowDrawStep(drawRight, pct, full, config.weaponIntensity));
                    lastBowStep = step;
                } else if (latestVr.bowCharged() && !bowFullNotified) {
                    bowFullNotified = true;
                    emit(HapticSynthesizer.bowDrawStep(drawRight, 1.0f, true, config.weaponIntensity));
                }
                lastVrBowDrawPct = pct;
            } else if (wasVrBowDrawing) {
                if (lastVrBowDrawPct >= 0.12f) {
                    boolean drawRight = latestVr.isControllerRightHand(0);
                    emit(HapticSynthesizer.bowRelease(drawRight, lastVrBowDrawPct, config.weaponIntensity));
                }
                lastVrBowDrawPct = 0.0f;
                lastBowStep = 0;
                bowFullNotified = false;
            }
            wasVrBowDrawing = drawing;
        } else if (player.isUsingItem() && player.getUseItem().is(Items.BOW)) {
            // Flatscreen / fallback bow draw ticks
            float pct = Math.min(1.0f, player.getTicksUsingItem() / 20.0f);
            int step = (int) Math.floor(pct * 5.0f);
            if (step > lastBowStep && step > 0) {
                boolean drawRight = isHandRight(player, player.getUsedItemHand());
                emit(HapticSynthesizer.bowDrawStep(drawRight, pct, step >= 5, config.weaponIntensity));
                lastBowStep = step;
            }
        } else if (!wasVrBowDrawing) {
            lastBowStep = 0;
            bowFullNotified = false;
        }

        // 2. Crossbow charge completion click
        boolean chargingCrossbow = player.isUsingItem() && player.getUseItem().is(Items.CROSSBOW);
        if (chargingCrossbow) {
            //? if >=1.21 {
            int chargeDuration = CrossbowItem.getChargeDuration(player.getUseItem(), player);
            //?} else {
            /*int chargeDuration = CrossbowItem.getChargeDuration(player.getUseItem());
            *///?}
            if (!wasCrossbowCharging && player.getTicksUsingItem() >= chargeDuration) {
                wasCrossbowCharging = true;
                boolean rightHand = isHandRight(player, player.getUsedItemHand());
                emit(HapticSynthesizer.crossbowLoaded(rightHand, config.weaponIntensity));
            }
        } else {
            wasCrossbowCharging = false;
        }
    }

    private void tickLocomotionAndVr(LocalPlayer player, ClientLevel level, long now) {
        if (!config.vrLocomotionAndBody) {
            if (activeSwim) {
                client.sendStopByHash(HapticSynthesizer.H_SWIM_STROKE);
                activeSwim = false;
            }
            if (activeElytra) {
                client.sendStopByHash(HapticSynthesizer.H_ELYTRA_WIND);
                activeElytra = false;
            }
            return;
        }

        // 1. Vivecraft Climbing latches (Main & Off hand)
        if (latestVr.vrActive()) {
            if (latestVr.climbMainLatched() && !prevClimbMain) {
                emit(HapticSynthesizer.climbLatch(latestVr.isControllerRightHand(0), config.locomotionIntensity));
            }
            if (latestVr.climbOffLatched() && !prevClimbOff) {
                emit(HapticSynthesizer.climbLatch(latestVr.isControllerRightHand(1), config.locomotionIntensity));
            }
            prevClimbMain = latestVr.climbMainLatched();
            prevClimbOff = latestVr.climbOffLatched();

            // 2. Vivecraft Backpack over-shoulder reach
            if (latestVr.backpackMainIn() && !prevBackpackMain) {
                emit(HapticSynthesizer.backpackHolster(latestVr.isControllerRightHand(0), config.locomotionIntensity));
            }
            if (latestVr.backpackOffIn() && !prevBackpackOff) {
                emit(HapticSynthesizer.backpackHolster(latestVr.isControllerRightHand(1), config.locomotionIntensity));
            }
            prevBackpackMain = latestVr.backpackMainIn();
            prevBackpackOff = latestVr.backpackOffIn();

            // 3. Vivecraft Boat Rowing
            if (latestVr.rowing() && now - lastRowPulseMs >= 260L) {
                float l = Math.abs(latestVr.leftOarForce());
                float r = Math.abs(latestVr.rightOarForce());
                if (l > 0.20f || r > 0.20f) {
                    lastRowPulseMs = now;
                    if (l >= r) {
                        emit(HapticSynthesizer.rowStroke(false, l, config.locomotionIntensity));
                    } else {
                        emit(HapticSynthesizer.rowStroke(true, r, config.locomotionIntensity));
                    }
                }
            }

            // 4. Vivecraft Teleport release whoosh (aiming -> not aiming + position jumped > 2.2 blocks)
            Vec3 curPos = player.position();
            if (prevTeleportAiming && !latestVr.teleportAiming() && lastPlayerPos != null) {
                if (curPos.distanceToSqr(lastPlayerPos) > 4.5) {
                    emit(HapticSynthesizer.teleportWhoosh(config.locomotionIntensity));
                }
            }
            prevTeleportAiming = latestVr.teleportAiming();
            lastPlayerPos = curPos;
        }

        // 5. Water entry splash + subtle active horizontal swimming resistance
        boolean inWaterNow = player.isInWater();
        Vec3 vel = player.getDeltaMovement();
        if (inWaterNow && !wasInWater && (now - lastWaterSplashMs) >= 500L) {
            lastWaterSplashMs = now;
            emit(HapticSynthesizer.waterSplash((float) vel.length(), config.environmentIntensity));
        }
        wasInWater = inWaterNow;

        if (player.isUnderWater() || player.isSwimming()) {
            if (now - lastSwimPulseMs >= 420L) {
                lastSwimPulseMs = now;
                float speed = (float) vel.length();
                emit(HapticSynthesizer.swimStroke(Math.min(1.0f, speed * 3.0f), config.locomotionIntensity));
                activeSwim = true;
            }
        } else if (activeSwim) {
            client.sendStopByHash(HapticSynthesizer.H_SWIM_STROKE);
            activeSwim = false;
        }

        // 6. Elytra glide wind buffeting
        if (player.isFallFlying()) {
            float speed = (float) player.getDeltaMovement().length();
            if (speed > 0.55f) {
                if (now - lastElytraPulseMs >= 160L) {
                    lastElytraPulseMs = now;
                    emit(HapticSynthesizer.elytraWind(speed, config.locomotionIntensity));
                    activeElytra = true;
                }
            } else if (activeElytra) {
                client.sendStopByHash(HapticSynthesizer.H_ELYTRA_WIND);
                activeElytra = false;
            }
        } else if (activeElytra) {
            client.sendStopByHash(HapticSynthesizer.H_ELYTRA_WIND);
            activeElytra = false;
        }

        // 7. Riptide Trident spiral launch
        boolean autoSpin = player.isAutoSpinAttack();
        if (autoSpin && !prevAutoSpinAttack) {
            boolean rightHand = isHandRight(player, player.getMainHandItem().is(Items.TRIDENT)
                    ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
            emit(HapticSynthesizer.riptideLaunch(rightHand, config.locomotionIntensity));
        }
        prevAutoSpinAttack = autoSpin;

        // 8. Soft non-damaging landing thud
        float curFallDist = (float) player.fallDistance;
        if (!player.onGround() && !player.isInWater() && !player.isFallFlying()) {
            if (curFallDist > peakAirFallDistance) {
                peakAirFallDistance = curFallDist;
            }
        } else if (player.onGround() && !wasOnGround) {
            if (peakAirFallDistance >= 2.0f && peakAirFallDistance < 3.6f && (now - lastDamageEmitMs) > 120L) {
                emit(HapticSynthesizer.softLanding(peakAirFallDistance, config.locomotionIntensity));
            }
            peakAirFallDistance = 0.0f;
        }
        wasOnGround = player.onGround();
    }

    private void tickEnvironmentAndVitals(LocalPlayer player, ClientLevel level, long now) {
        // Eating / Drinking chew ticks
        if (config.vitalsAndHeartbeat && player.isUsingItem()) {
            ItemStack using = player.getUseItem();
            if (isConsumableStack(using)) {
                if (now - lastConsumeTickMs >= 260L) {
                    lastConsumeTickMs = now;
                    boolean isDrink = using.is(Items.POTION) || using.is(Items.MILK_BUCKET) || using.is(Items.HONEY_BOTTLE);
                    emit(HapticSynthesizer.consumeTick(isDrink, config.vitalsIntensity));
                }
            }
        }

        // On fire continuous crackle
        if (config.environmentalHazards && player.isOnFire()) {
            if (now - lastFirePulseMs >= 480L) {
                lastFirePulseMs = now;
                emit(HapticSynthesizer.burningPulse(config.environmentIntensity));
                activeFire = true;
            }
        } else if (activeFire) {
            client.sendStopByHash(HapticSynthesizer.H_BURNING_PULSE);
            activeFire = false;
        }

        // Freezing shiver in powder snow
        float frozen = player.getPercentFrozen();
        if (config.environmentalHazards && frozen > 0.20f) {
            if (now - lastFreezePulseMs >= 550L) {
                lastFreezePulseMs = now;
                emit(HapticSynthesizer.freezingPulse(frozen, config.environmentIntensity));
                activeFreeze = true;
            }
        } else if (activeFreeze) {
            client.sendStopByHash(HapticSynthesizer.H_FREEZING_PULSE);
            activeFreeze = false;
        }

        // Low oxygen underwater warning (gentle & non-fatiguing)
        int maxAir = Math.max(1, player.getMaxAirSupply());
        float airPct = (float) player.getAirSupply() / maxAir;
        if (config.environmentalHazards && player.isUnderWater() && airPct < 0.30f && airPct > 0.0f && now - lastLowAirPulseMs >= 1400L) {
            lastLowAirPulseMs = now;
            emit(HapticSynthesizer.lowAirPulse(airPct, config.vitalsIntensity));
        }

        // Hunger stomach growl
        int food = player.getFoodData().getFoodLevel();
        if (config.vitalsAndHeartbeat && food <= 6 && food > 0 && now - lastHungerPulseMs >= 7500L) {
            lastHungerPulseMs = now;
            emit(HapticSynthesizer.hungerGrowl(config.vitalsIntensity));
        }

        // Optional ultra-light raindrop pulses
        if (config.rainDrops && config.environmentalHazards && level.isRaining()) {
            if (now - lastRainDropMs >= 320L) {
                BlockPos headPos = BlockPos.containing(player.getX(), player.getBoundingBox().maxY, player.getZ());
                if (level.isRainingAt(headPos)) {
                    lastRainDropMs = now;
                    ThreadLocalRandom rng = ThreadLocalRandom.current();
                    if (rng.nextFloat() < 0.45f) {
                        float rx = (rng.nextFloat() * 1.5f) - 0.75f;
                        emit(HapticSynthesizer.rainDrop(rx, rng.nextBoolean(), config.environmentIntensity));
                        activeRain = true;
                    }
                } else if (activeRain) {
                    client.sendStopByHash(HapticSynthesizer.H_RAIN_DROP);
                    activeRain = false;
                }
            }
        } else if (activeRain) {
            client.sendStopByHash(HapticSynthesizer.H_RAIN_DROP);
            activeRain = false;
        }
    }

    // =========================================================================
    // Classification & Helper Methods (version-adapted via Stonecutter)
    // =========================================================================

    private static boolean isConsumableStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        //? if >=1.21.2 {
        Consumable consumable = stack.get(DataComponents.CONSUMABLE);
        return stack.get(DataComponents.FOOD) != null
                || consumable != null
                || stack.get(DataComponents.POTION_CONTENTS) != null;
        //?} elif >=1.20.5 {
        /*return stack.get(DataComponents.FOOD) != null
                || stack.get(DataComponents.POTION_CONTENTS) != null
                || stack.is(Items.POTION)
                || stack.is(Items.MILK_BUCKET)
                || stack.is(Items.HONEY_BOTTLE);
        *///?} else {
        /*Item item = stack.getItem();
        return stack.isEdible()
                || item instanceof PotionItem
                || item instanceof HoneyBottleItem
                || item instanceof MilkBucketItem;
        *///?}
    }

    private static HapticSynthesizer.DamageKind classifyDamage(DamageSource src) {
        if (src == null) {
            return HapticSynthesizer.DamageKind.GENERIC;
        }
        if (src.is(DamageTypeTags.IS_EXPLOSION)) return HapticSynthesizer.DamageKind.EXPLOSION;
        if (src.is(DamageTypeTags.IS_PROJECTILE)) return HapticSynthesizer.DamageKind.PROJECTILE;
        if (src.is(DamageTypeTags.IS_FALL)) return HapticSynthesizer.DamageKind.FALL;
        if (src.is(DamageTypeTags.IS_FIRE)) return HapticSynthesizer.DamageKind.FIRE_LAVA;
        if (src.is(DamageTypeTags.IS_LIGHTNING)) return HapticSynthesizer.DamageKind.LIGHTNING;
        if (src.is(DamageTypeTags.IS_DROWNING)) return HapticSynthesizer.DamageKind.DROWNING;
        if (src.is(DamageTypeTags.IS_FREEZING)) return HapticSynthesizer.DamageKind.FREEZING;

        ResourceKey<DamageType> key = src.typeHolder().unwrapKey().orElse(null);
        if (key != null) {
            if (key.equals(DamageTypes.SONIC_BOOM)) return HapticSynthesizer.DamageKind.SONIC_BOOM;
            if (key.equals(DamageTypes.CACTUS) || key.equals(DamageTypes.SWEET_BERRY_BUSH) || key.equals(DamageTypes.THORNS)) {
                return HapticSynthesizer.DamageKind.PRICKLY;
            }
            if (key.equals(DamageTypes.MAGIC) || key.equals(DamageTypes.INDIRECT_MAGIC) || key.equals(DamageTypes.WITHER)
                    || key.equals(DamageTypes.DRAGON_BREATH)) {
                return HapticSynthesizer.DamageKind.MAGIC_POISON;
            }
            if (key.equals(DamageTypes.STARVE)) return HapticSynthesizer.DamageKind.STARVATION;
            if (key.equals(DamageTypes.PLAYER_ATTACK) || key.equals(DamageTypes.MOB_ATTACK)
                    || key.equals(DamageTypes.MOB_ATTACK_NO_AGGRO)
                    //? if >=1.21.2 {
                    || key.equals(DamageTypes.MACE_SMASH)
                    //?}
            ) {
                return HapticSynthesizer.DamageKind.MELEE;
            }
        }
        if (src.getDirectEntity() instanceof Projectile) {
            return HapticSynthesizer.DamageKind.PROJECTILE;
        }
        if (src.getDirectEntity() != null) {
            return HapticSynthesizer.DamageKind.MELEE;
        }
        return HapticSynthesizer.DamageKind.GENERIC;
    }

    /**
     * Classifies held melee weapon using Minecraft item tags ({@link ItemTags}) instead of removed item subclasses
     * ({@code SwordItem}/{@code DiggerItem} were removed in MC 1.21.5+), ensuring uniform behavior from 1.20.1 through 1.21.8+.
     */
    private static HapticSynthesizer.WeaponKind classifyWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return HapticSynthesizer.WeaponKind.FIST;
        }
        if (stack.is(ItemTags.SWORDS)) return HapticSynthesizer.WeaponKind.SWORD;
        if (stack.is(ItemTags.AXES)) return HapticSynthesizer.WeaponKind.AXE;
        //? if >=1.21 {
        if (stack.is(Items.MACE)) return HapticSynthesizer.WeaponKind.MACE;
        //?}
        if (stack.is(Items.TRIDENT)) return HapticSynthesizer.WeaponKind.TRIDENT;
        if (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)) {
            return HapticSynthesizer.WeaponKind.TOOL;
        }
        return HapticSynthesizer.WeaponKind.FIST;
    }

    private boolean isHandRight(LocalPlayer player, InteractionHand hand) {
        boolean mainIsRight = latestVr.vrActive()
                ? latestVr.isMainHandRight()
                : (player.getMainArm() == HumanoidArm.RIGHT);
        return (hand == InteractionHand.MAIN_HAND) == mainIsRight;
    }

    private boolean resolveShieldHandIsRight(LocalPlayer player) {
        if (player.isUsingItem() && player.getUseItem().is(Items.SHIELD)) {
            return isHandRight(player, player.getUsedItemHand());
        }
        if (player.getOffhandItem().is(Items.SHIELD)) {
            return isHandRight(player, InteractionHand.OFF_HAND);
        }
        return isHandRight(player, InteractionHand.MAIN_HAND);
    }

    private static Vec3 getPlayerChestPos(LocalPlayer player) {
        return new Vec3(player.getX(), player.getY() + player.getBbHeight() * 0.65, player.getZ());
    }

    private void emit(List<LHEventPacket> packets) {
        if (packets != null && !packets.isEmpty()) {
            client.sendBatch(packets);
        }
    }
}
