package org.librehaptics.minecraft;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
//? if >=26.1 {
/*import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;
*///?} else {
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;
//?}
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import org.librehaptics.minecraft.config.LibreHapticsConfig;
import org.librehaptics.minecraft.haptics.HapticSynthesizer;
import org.librehaptics.minecraft.haptics.PlayerHapticsController;
import org.librehaptics.minecraft.protocol.LHEventPacket;
import org.librehaptics.minecraft.protocol.LHUdpClient;
import org.librehaptics.minecraft.protocol.LHZoneHint;
import org.librehaptics.minecraft.spatial.TcsProjection;
import org.librehaptics.minecraft.vr.VivecraftBridge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Entrypoint for LibreHaptics for Minecraft (Fabric Client Mod for QuestCraft Standalone, PCVR Vivecraft, and PC Flat).
 * Streams native 64-byte ABI v1.1 {@link LHEventPacket} frames over UDP {@code 127.0.0.1:19800}
 * (overridable via {@code LH_UDP_HOST} / {@code LH_UDP_PORT} or {@code config/librehaptics.json}).
 */
public final class LibreHapticsMod implements ClientModInitializer {
    public static final String MOD_ID = "librehaptics_minecraft";
    public static final Logger LOGGER = LoggerFactory.getLogger("LibreHaptics");
    private static final AtomicLong LAST_HOOK_ERR_NS = new AtomicLong(0L);

    private static volatile PlayerHapticsController controller;
    private static Path configPath;

    public static PlayerHapticsController getController() {
        return controller;
    }

    public static void logHookError(String hook, Throwable t) {
        long now = System.nanoTime();
        long prev = LAST_HOOK_ERR_NS.get();
        if ((now - prev) >= 30_000_000_000L && LAST_HOOK_ERR_NS.compareAndSet(prev, now)) {
            LOGGER.warn("[LH] Isolated error in {}: {}", hook, t.toString());
        }
    }

    @Override
    public void onInitializeClient() {
        configPath = FabricLoader.getInstance().getConfigDir().resolve("librehaptics.json");
        LibreHapticsConfig config = LibreHapticsConfig.loadOrCreate(configPath);
        String effectiveHost = config.resolveEffectiveHost();
        int effectivePort = config.resolveEffectivePort();

        LHUdpClient udpClient = new LHUdpClient(effectiveHost, effectivePort, msg -> LOGGER.info("[LH] {}", msg));
        udpClient.setGlobalIntensityScale(config.globalIntensity);
        udpClient.setEnabled(config.enabled);
        udpClient.setDebugLogging(config.debugLog);

        VivecraftBridge vrBridge = new VivecraftBridge(msg -> LOGGER.info("[LH-VR] {}", msg));
        controller = new PlayerHapticsController(udpClient, vrBridge, config);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            PlayerHapticsController ctrl = controller;
            if (ctrl != null) {
                ctrl.onClientTick(mc);
            }
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> {
            PlayerHapticsController ctrl = controller;
            if (ctrl != null) {
                ctrl.onWorldJoin();
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            PlayerHapticsController ctrl = controller;
            if (ctrl != null) {
                ctrl.resetSession();
            }
        });

        udpClient.sendSetActiveGame(HapticSynthesizer.GAME_ID);

        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            PlayerHapticsController ctrl = controller;
            if (ctrl != null) {
                ctrl.stopAllSustained();
                ctrl.getClient().close();
            }
        });

        registerClientCommands();

        LOGGER.info("LibreHaptics for Minecraft initialized -> UDP {}:{} (intensity={}, enabled={})",
                effectiveHost, effectivePort, config.globalIntensity, config.enabled);
    }

    private void registerClientCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(literal("lh")
                    .then(literal("status").executes(ctx -> {
                        PlayerHapticsController ctrl = controller;
                        if (ctrl == null) return 0;
                        LibreHapticsConfig cfg = ctrl.getConfig();
                        LHUdpClient udp = ctrl.getClient();
                        String mode = ctrl.isVivecraftDetected()
                                ? (ctrl.getLatestVrSnapshot().vrActive() ? "VR Active" : "Vivecraft Standby")
                                : "PC Flat";
                        ctx.getSource().sendFeedback(Component.literal(String.format(
                                Locale.ROOT,
                                "[LibreHaptics] %s | UDP %s:%d | Scale=%.2f | Mode=%s | Sent=%d (Err=%d)",
                                cfg.enabled ? "ON" : "OFF",
                                udp.getHost(), udp.getPort(),
                                cfg.globalIntensity,
                                mode,
                                udp.getSentPacketCount(), udp.getErrorCount()
                        )));
                        return 1;
                    }))
                    .then(literal("toggle").executes(ctx -> {
                        PlayerHapticsController ctrl = controller;
                        if (ctrl == null) return 0;
                        LibreHapticsConfig cfg = ctrl.getConfig();
                        cfg.enabled = !cfg.enabled;
                        cfg.save(configPath);
                        ctrl.updateConfig(cfg);
                        ctx.getSource().sendFeedback(Component.literal("[LibreHaptics] Enabled: " + cfg.enabled));
                        return 1;
                    }))
                    .then(literal("debug").executes(ctx -> {
                        PlayerHapticsController ctrl = controller;
                        if (ctrl == null) return 0;
                        LibreHapticsConfig cfg = ctrl.getConfig();
                        cfg.debugLog = !cfg.debugLog;
                        cfg.save(configPath);
                        ctrl.updateConfig(cfg);
                        ctx.getSource().sendFeedback(Component.literal("[LibreHaptics] Debug logging: " + cfg.debugLog));
                        return 1;
                    }))
                    .then(literal("reload").executes(ctx -> {
                        PlayerHapticsController ctrl = controller;
                        if (ctrl == null) return 0;
                        LibreHapticsConfig reloaded = LibreHapticsConfig.loadOrCreate(configPath);
                        ctrl.updateConfig(reloaded);
                        ctx.getSource().sendFeedback(Component.literal(String.format(
                                Locale.ROOT,
                                "[LibreHaptics] Reloaded config -> %s:%d (scale=%.2f)",
                                reloaded.resolveEffectiveHost(), reloaded.resolveEffectivePort(), reloaded.globalIntensity)));
                        return 1;
                    }))
                    .then(literal("intensity")
                            .then(argument("value", FloatArgumentType.floatArg(0.0f, 2.0f))
                                    .executes(ctx -> {
                                        PlayerHapticsController ctrl = controller;
                                        if (ctrl == null) return 0;
                                        float val = FloatArgumentType.getFloat(ctx, "value");
                                        LibreHapticsConfig cfg = ctrl.getConfig();
                                        cfg.globalIntensity = val;
                                        cfg.save(configPath);
                                        ctrl.updateConfig(cfg);
                                        ctx.getSource().sendFeedback(Component.literal(
                                                String.format(Locale.ROOT, "[LibreHaptics] Global intensity set to %.2f", val)));
                                        return 1;
                                    })))
                    .then(literal("test")
                            .then(argument("effect", StringArgumentType.word())
                                    .executes(ctx -> {
                                        String effect = StringArgumentType.getString(ctx, "effect").toLowerCase(Locale.ROOT);
                                        return runTestEffect(ctx.getSource()::sendFeedback, effect);
                                    }))
                            .executes(ctx -> runTestEffect(ctx.getSource()::sendFeedback, "hit_front")))
            );
        });
    }

    private static int runTestEffect(java.util.function.Consumer<Component> feedback, String effect) {
        PlayerHapticsController ctrl = controller;
        if (ctrl == null) return 0;
        List<LHEventPacket> packets = switch (effect) {
            case "hit_front", "front" -> HapticSynthesizer.damage(HapticSynthesizer.DamageKind.MELEE, 8f,
                    new TcsProjection.HitPoint(0f, 0.25f, 1.0f, LHZoneHint.TORSO, false), 1.0f);
            case "hit_back", "back" -> HapticSynthesizer.damage(HapticSynthesizer.DamageKind.PROJECTILE, 8f,
                    new TcsProjection.HitPoint(0f, 0.25f, -1.0f, LHZoneHint.TORSO, false), 1.0f);
            case "hit_left", "left" -> HapticSynthesizer.damage(HapticSynthesizer.DamageKind.MELEE, 8f,
                    new TcsProjection.HitPoint(-1.0f, 0.20f, 0.0f, LHZoneHint.TORSO, false), 1.0f);
            case "hit_right", "right" -> HapticSynthesizer.damage(HapticSynthesizer.DamageKind.MELEE, 8f,
                    new TcsProjection.HitPoint(1.0f, 0.20f, 0.0f, LHZoneHint.TORSO, false), 1.0f);
            case "headshot", "head" -> HapticSynthesizer.damage(HapticSynthesizer.DamageKind.PROJECTILE, 10f,
                    new TcsProjection.HitPoint(0f, TcsProjection.HEAD_Y, 0.75f, LHZoneHint.HEAD, true), 1.0f);
            case "bow" -> HapticSynthesizer.bowRelease(true, 1.0f, 1.0f);
            case "crossbow" -> HapticSynthesizer.crossbowFire(true, 1.0f);
            case "sword" -> HapticSynthesizer.meleeHit(true, HapticSynthesizer.WeaponKind.SWORD, 1.0f, true, 1.0f);
            case "shield" -> HapticSynthesizer.shieldBlock(false, 1.0f);
            case "explosion", "tnt" -> HapticSynthesizer.damage(HapticSynthesizer.DamageKind.EXPLOSION, 14f, null, 1.0f);
            case "fall" -> HapticSynthesizer.damage(HapticSynthesizer.DamageKind.FALL, 8f, null, 1.0f);
            case "lightning" -> HapticSynthesizer.damage(HapticSynthesizer.DamageKind.LIGHTNING, 10f, null, 1.0f);
            case "heartbeat" -> HapticSynthesizer.heartbeatBeat(true, 0.15f, 1.0f);
            case "riptide" -> HapticSynthesizer.riptideLaunch(true, 1.0f);
            case "totem" -> HapticSynthesizer.totemPop(1.0f);
            case "death" -> HapticSynthesizer.playerDeath(1.0f);
            default -> {
                feedback.accept(Component.literal(
                        "[LibreHaptics] Unknown test. Try: front, back, left, right, headshot, bow, crossbow, sword, shield, explosion, fall, lightning, heartbeat, riptide, totem, death"));
                yield List.of();
            }
        };
        if (!packets.isEmpty()) {
            ctrl.getClient().sendBatch(packets);
            feedback.accept(Component.literal("[LibreHaptics] Sent test '" + effect + "' (" + packets.size() + " pkt)"));
            return 1;
        }
        return 0;
    }
}
