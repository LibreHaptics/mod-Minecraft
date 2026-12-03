package org.librehaptics.minecraft;

import org.librehaptics.minecraft.haptics.HapticSynthesizer;
import org.librehaptics.minecraft.protocol.LHUdpClient;
import org.librehaptics.minecraft.spatial.TcsProjection;

import java.util.Locale;

/**
 * CLI helper used for live cross-language UDP verification against LibreHaptics Player Lite / Core
 * (C# {@code UdpEventReceiver} + {@code LoomLiteEngine}).
 *
 * <p>Usage: {@code java ... MinecraftUdpSmokeCli <port> <scenario>}
 */
public final class MinecraftUdpSmokeCli {
    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: MinecraftUdpSmokeCli <port> <scenario>");
            System.exit(2);
        }
        int port = Integer.parseInt(args[0]);
        String scenario = args[1].toLowerCase(Locale.ROOT);

        try (LHUdpClient client = new LHUdpClient("127.0.0.1", port, null)) {
            switch (scenario) {
                case "front_melee" -> {
                    var hit = TcsProjection.projectWorldDelta(0.0, 0.1, 3.0, 0.0f, true);
                    client.sendBatch(HapticSynthesizer.damage(HapticSynthesizer.DamageKind.MELEE, 8.0f, hit, 1.0f));
                }
                case "back_arrow" -> {
                    var hit = TcsProjection.projectWorldDelta(0.0, 0.1, -3.0, 0.0f, true);
                    client.sendBatch(HapticSynthesizer.damage(HapticSynthesizer.DamageKind.PROJECTILE, 8.0f, hit, 1.0f));
                }
                case "right_flank" -> {
                    var hit = TcsProjection.projectWorldDelta(-3.0, 0.0, 0.0, 0.0f, true);
                    client.sendBatch(HapticSynthesizer.damage(HapticSynthesizer.DamageKind.MELEE, 8.0f, hit, 1.0f));
                }
                case "right_sword_crit" -> client.sendBatch(
                        HapticSynthesizer.meleeHit(true, HapticSynthesizer.WeaponKind.SWORD, 1.0f, true, 1.0f));
                case "left_shield_block" -> client.sendBatch(
                        HapticSynthesizer.shieldBlock(false, 1.0f));
                case "explosion_front" -> client.sendBatch(
                        HapticSynthesizer.explosionShockwave(0.0, 0.0, 4.0, 0.0f, 4.0, 18.0f, 1.0f));
                case "heartbeat" -> client.sendBatch(
                        HapticSynthesizer.heartbeatBeat(true, 0.15f, 1.0f));
                default -> {
                    System.err.println("Unknown scenario: " + scenario);
                    System.exit(3);
                }
            }
            System.out.println("SENT_PACKETS=" + client.getSentPacketCount());
        }
    }
}
