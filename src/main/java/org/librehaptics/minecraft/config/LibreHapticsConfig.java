package org.librehaptics.minecraft.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.librehaptics.minecraft.protocol.LHUdpClient;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

/**
 * Persistent JSON configuration stored at {@code config/librehaptics.json} in the Minecraft / QuestCraft instance.
 *
 * <p>Target UDP endpoint may be overridden at runtime via environment variables
 * {@code LH_UDP_HOST} and {@code LH_UDP_PORT} (falling back to the JSON config, then {@code 127.0.0.1:19800}).
 */
public final class LibreHapticsConfig {
    public static final String ENV_UDP_HOST = "LH_UDP_HOST";
    public static final String ENV_UDP_PORT = "LH_UDP_PORT";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public boolean enabled = true;
    public String host = LHUdpClient.DEFAULT_HOST;
    public int port = LHUdpClient.DEFAULT_PORT;
    public float globalIntensity = 1.0f;
    public boolean debugLog = false;

    // Module toggles
    public boolean combatDamage = true;
    public boolean weaponsAndTools = true;
    public boolean explosionsAndWeather = true;
    public boolean vitalsAndHeartbeat = true;
    public boolean environmentalHazards = true;
    public boolean vrLocomotionAndBody = true;
    public boolean rainDrops = false; // subtle optional background rain

    // Fine-tuning multipliers
    public float damageIntensity = 1.0f;
    public float weaponIntensity = 0.90f;
    public float environmentIntensity = 0.85f;
    public float vitalsIntensity = 0.75f;
    public float locomotionIntensity = 0.65f;

    /**
     * Threshold in half-hearts (20 = full health) below which low-health heartbeat activates.
     */
    public float lowHealthHeartbeatThreshold = 6.0f;

    /**
     * Maximum distance in blocks to feel shockwaves from nearby explosions.
     */
    public float maxExplosionDistanceBlocks = 18.0f;

    public static LibreHapticsConfig loadOrCreate(Path configPath) {
        if (configPath != null && Files.exists(configPath)) {
            try (Reader reader = Files.newBufferedReader(configPath, StandardCharsets.UTF_8)) {
                LibreHapticsConfig loaded = GSON.fromJson(reader, LibreHapticsConfig.class);
                if (loaded != null) {
                    loaded.sanitize();
                    return loaded;
                }
            } catch (Exception ignored) {
                // Fall back to safe defaults if file is corrupted
            }
        }
        LibreHapticsConfig defaults = new LibreHapticsConfig();
        defaults.save(configPath);
        return defaults;
    }

    public void save(Path configPath) {
        if (configPath == null) {
            return;
        }
        sanitize();
        try {
            Path parent = configPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(configPath, StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException ignored) {
        }
    }

    /**
     * Resolves the effective UDP target host: {@code LH_UDP_HOST} env var -> config {@code host} -> {@code 127.0.0.1}.
     */
    public String resolveEffectiveHost() {
        return resolveEffectiveHost(System::getenv);
    }

    public String resolveEffectiveHost(Function<String, String> envLookup) {
        if (envLookup != null) {
            String envHost = envLookup.apply(ENV_UDP_HOST);
            if (envHost != null && !envHost.isBlank()) {
                return envHost.trim();
            }
        }
        return (host == null || host.isBlank()) ? LHUdpClient.DEFAULT_HOST : host.trim();
    }

    /**
     * Resolves the effective UDP target port: {@code LH_UDP_PORT} env var -> config {@code port} -> {@code 19800}.
     */
    public int resolveEffectivePort() {
        return resolveEffectivePort(System::getenv);
    }

    public int resolveEffectivePort(Function<String, String> envLookup) {
        if (envLookup != null) {
            String envPort = envLookup.apply(ENV_UDP_PORT);
            if (envPort != null && !envPort.isBlank()) {
                try {
                    int parsed = Integer.parseInt(envPort.trim());
                    if (parsed > 0 && parsed <= 65535) {
                        return parsed;
                    }
                } catch (NumberFormatException ignored) {
                    // Fall back to config value
                }
            }
        }
        return (port > 0 && port <= 65535) ? port : LHUdpClient.DEFAULT_PORT;
    }

    public void sanitize() {
        if (host == null || host.isBlank()) host = LHUdpClient.DEFAULT_HOST;
        if (port <= 0 || port > 65535) port = LHUdpClient.DEFAULT_PORT;
        globalIntensity = clamp(globalIntensity, 0.0f, 2.0f, 1.0f);
        damageIntensity = clamp(damageIntensity, 0.0f, 2.0f, 1.0f);
        weaponIntensity = clamp(weaponIntensity, 0.0f, 2.0f, 0.9f);
        environmentIntensity = clamp(environmentIntensity, 0.0f, 2.0f, 0.85f);
        vitalsIntensity = clamp(vitalsIntensity, 0.0f, 2.0f, 0.75f);
        locomotionIntensity = clamp(locomotionIntensity, 0.0f, 2.0f, 0.65f);
        lowHealthHeartbeatThreshold = clamp(lowHealthHeartbeatThreshold, 1.0f, 14.0f, 6.0f);
        maxExplosionDistanceBlocks = clamp(maxExplosionDistanceBlocks, 4.0f, 40.0f, 18.0f);
    }

    private static float clamp(float val, float min, float max, float fallback) {
        if (!Float.isFinite(val)) return fallback;
        return Math.max(min, Math.min(max, val));
    }
}
