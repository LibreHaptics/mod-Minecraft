package org.librehaptics.minecraft;

import org.junit.jupiter.api.Test;
import org.librehaptics.minecraft.config.LibreHapticsConfig;
import org.librehaptics.minecraft.haptics.HapticSynthesizer;
import org.librehaptics.minecraft.haptics.PlayerHapticsController;
import org.librehaptics.minecraft.protocol.*;
import org.librehaptics.minecraft.vr.VRContextSnapshot;
import org.librehaptics.minecraft.vr.VivecraftBridge;

import java.lang.reflect.Field;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LHEventPacketBinaryTest {

    @Test
    void fnv1a32MatchesCanonicalAbiV11ParityVectors() {
        assertEquals(0xE7060113, LHEffectHash.fnv1a32("Flashlight"), "Flashlight must match canonical 0xE7060113");
        assertEquals(0xE7060113, LHEffectHash.fnv1a32("FLASHLIGHT"), "FNV-1a must be ASCII case-insensitive");
        assertEquals(0xE7060113, LHEffectHash.fnv1a32("flashlight"), "FNV-1a must be ASCII case-insensitive");

        assertEquals(0x850757E7, LHEffectHash.fnv1a32("Shotgun2x"), "Shotgun2x must match canonical 0x850757E7");
        assertEquals(0x850757E7, LHEffectHash.fnv1a32("shotgun2x"), "Shotgun2x lowercase must match canonical 0x850757E7");

        assertEquals(0, LHEffectHash.fnv1a32(null), "null effectName must hash to 0");
        assertEquals(0, LHEffectHash.fnv1a32(""), "empty effectName must hash to 0");
        assertEquals("0xE7060113", LHEffectHash.toHex(LHEffectHash.fnv1a32("Flashlight")));
        assertEquals("0x850757E7", LHEffectHash.toHex(LHEffectHash.fnv1a32("Shotgun2x")));
    }

    @Test
    void binaryLayoutMatchesAbiV11ByteForByteIncludingEffectHash() {
        LHEventPacket pkt = LHEventPacket.builder()
                .targetDisplayTimeNs(0x1122334455667788L)
                .sequenceId(42)
                .bus(LHBusId.WEAPON_RECOIL)
                .payloadType(LHPayloadType.PARAMETRIC)
                .zone(LHZoneHint.ARM_RIGHT)
                .flags(LHFlags.ACTIVE_BRAKING | LHFlags.PREFER_EMS)
                .pos(1.40f, 0.35f, 0.25f)
                .spread(0.50f)
                .energy(0.95f)
                .sharpness(0.92f)
                .freq(180.0f)
                .glide(-120.0f)
                .decayMs(55.0f)
                .wave(LHWaveShape.IMPULSE)
                .effectName("Flashlight")
                .build();

        byte[] raw = pkt.toBytes();
        assertEquals(64, raw.length, "LH_EventPacket must be strictly 64 bytes");

        ByteBuffer buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x1122334455667788L, buf.getLong(0));
        assertEquals(42, buf.getInt(8));
        assertEquals((byte) 1, buf.get(12));   // WeaponRecoil
        assertEquals((byte) 0, buf.get(13));   // Parametric
        assertEquals((byte) 3, buf.get(14));   // ArmRight
        assertEquals((byte) 0, buf.get(15));   // reserved_byte
        assertEquals(0x0010, LHFlags.PREFER_EMS);
        assertEquals(0x0020, LHFlags.SUPPRESS_EMS);
        assertEquals((short) (0x01 | 0x10), buf.getShort(16)); // ActiveBraking | PreferEms
        assertEquals((short) 0, buf.getShort(18)); // reserved_flags
        assertEquals(1.40f, buf.getFloat(20), 1e-6f);
        assertEquals(0.35f, buf.getFloat(24), 1e-6f);
        assertEquals(0.25f, buf.getFloat(28), 1e-6f);
        assertEquals(0.50f, buf.getFloat(32), 1e-6f);
        assertEquals(0.95f, buf.getFloat(36), 1e-6f);
        assertEquals(0.92f, buf.getFloat(40), 1e-6f);
        assertEquals(180.0f, buf.getFloat(44), 1e-6f);
        assertEquals(-120.0f, buf.getFloat(48), 1e-6f);
        assertEquals(55.0f, buf.getFloat(52), 1e-6f);
        assertEquals((byte) 4, buf.get(56));   // Impulse
        assertEquals((byte) 0, buf.get(57), "Reserved byte at 0x39 must be 0");
        assertEquals((byte) 0, buf.get(58), "Reserved byte at 0x3A must be 0");
        assertEquals((byte) 0, buf.get(59), "Reserved byte at 0x3B must be 0");
        assertEquals(0xE7060113, buf.getInt(60), "effect_hash at 0x3C..0x3F must be Little-Endian FNV-1a");

        // Verify withScaledEnergy preserves effectHash
        LHEventPacket scaled = pkt.withScaledEnergy(0.5f);
        assertEquals(0xE7060113, scaled.effectHash());
        assertEquals(0.475f, scaled.energy(), 1e-5f);

        // Verify SUPPRESS_EMS and default effect_hash = 0
        byte[] suppressedRaw = LHEventPacket.builder().flags(LHFlags.SUPPRESS_EMS).build().toBytes();
        ByteBuffer supBuf = ByteBuffer.wrap(suppressedRaw).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals((short) 0x0020, supBuf.getShort(16));
        assertEquals(0, supBuf.getInt(60));
    }

    @Test
    void sanitizesNonFiniteAndOutOfRangeValues() {
        LHEventPacket pkt = new LHEventPacket(
                0L, 1, LHBusId.CRITICAL_IMPACT, LHPayloadType.PARAMETRIC, LHZoneHint.TORSO, LHFlags.NONE,
                Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
                -5.0f, 99.0f, 5.0f, 9999.0f, Float.NaN, 0.0f, LHWaveShape.SINE,
                LHEffectHash.fnv1a32("Shotgun2x")
        );
        assertEquals(0.0f, pkt.entryPosX());
        assertEquals(0.0f, pkt.entryPosY());
        assertEquals(1.0f, pkt.entryPosZ());
        assertEquals(0.01f, pkt.spreadRadius());
        assertEquals(2.0f, pkt.energy());
        assertEquals(1.0f, pkt.attackSharpness());
        assertEquals(500.0f, pkt.baseFreqHz());
        assertEquals(0.0f, pkt.freqGlideHz());
        assertEquals(1.0f, pkt.decayMs());
        assertEquals(0x850757E7, pkt.effectHash());
    }

    @Test
    void udpClientTransmitsSingleAndBatchedDatagramsOverLoopback() throws Exception {
        try (DatagramSocket receiver = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
             LHUdpClient client = new LHUdpClient("127.0.0.1", receiver.getLocalPort(), null)) {
            receiver.setSoTimeout(2000);
            client.setGlobalIntensityScale(0.5f);

            LHEventPacket p1 = LHEventPacket.builder()
                    .bus(LHBusId.CRITICAL_IMPACT)
                    .energy(1.0f)
                    .effectName("Flashlight")
                    .build();
            LHEventPacket p2 = LHEventPacket.builder()
                    .bus(LHBusId.WEAPON_RECOIL)
                    .energy(0.8f)
                    .effectName("Shotgun2x")
                    .build();

            // 1. Batched send (2 * 64 = 128 bytes)
            client.sendBatch(List.of(p1, p2));

            byte[] rxBuf = new byte[256];
            DatagramPacket dgram = new DatagramPacket(rxBuf, rxBuf.length);
            receiver.receive(dgram);

            assertEquals(128, dgram.getLength(), "2 batched packets must produce a 128-byte datagram");
            ByteBuffer bb = ByteBuffer.wrap(rxBuf, 0, 128).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(1, bb.getInt(8));
            assertEquals(0.5f, bb.getFloat(36), 1e-5f);
            assertEquals(0xE7060113, bb.getInt(60));
            assertEquals(2, bb.getInt(64 + 8));
            assertEquals(0.4f, bb.getFloat(64 + 36), 1e-5f);
            assertEquals(0x850757E7, bb.getInt(64 + 60));

            // 2. Single send reusing internal TX DatagramPacket (64 bytes)
            client.send(p2);
            DatagramPacket dgram2 = new DatagramPacket(rxBuf, rxBuf.length);
            receiver.receive(dgram2);

            assertEquals(64, dgram2.getLength(), "Single packet must produce a 64-byte datagram");
            ByteBuffer bb2 = ByteBuffer.wrap(rxBuf, 0, 64).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(3, bb2.getInt(8));
            assertEquals(0x850757E7, bb2.getInt(60));
            assertEquals(3L, client.getSentPacketCount());
            assertEquals(0L, client.getErrorCount());
        }
    }

    @Test
    void configResolvesEnvironmentOverridesWithFallback() {
        LibreHapticsConfig cfg = new LibreHapticsConfig();
        cfg.host = "192.168.1.50";
        cfg.port = 19888;

        Map<String, String> env = Map.of(
                LibreHapticsConfig.ENV_UDP_HOST, "10.0.0.5",
                LibreHapticsConfig.ENV_UDP_PORT, "20123"
        );
        assertEquals("10.0.0.5", cfg.resolveEffectiveHost(env::get));
        assertEquals(20123, cfg.resolveEffectivePort(env::get));

        // Invalid or empty env falls back cleanly to JSON config
        Map<String, String> badEnv = Map.of(
                LibreHapticsConfig.ENV_UDP_HOST, "   ",
                LibreHapticsConfig.ENV_UDP_PORT, "not-a-port"
        );
        assertEquals("192.168.1.50", cfg.resolveEffectiveHost(badEnv::get));
        assertEquals(19888, cfg.resolveEffectivePort(badEnv::get));

        // Blank config falls back to canonical 127.0.0.1:19800
        cfg.host = "";
        cfg.port = -1;
        assertEquals(LHUdpClient.DEFAULT_HOST, cfg.resolveEffectiveHost(k -> null));
        assertEquals(LHUdpClient.DEFAULT_PORT, cfg.resolveEffectivePort(k -> null));
    }

    @Test
    void vivecraftBridgeDegradesGracefullyInPcFlatMode() {
        VivecraftBridge bridge = new VivecraftBridge(null);
        assertFalse(bridge.isAvailable(), "Vivecraft must not be detected in standard unit test classpath");
        VRContextSnapshot snap = bridge.poll(90.0f, false);
        assertFalse(snap.vrActive());
        assertEquals((float) Math.toRadians(90.0), snap.bodyYawRad(), 1e-5f);
        assertTrue(snap.isMainHandRight());
    }

    @Test
    void wave6ControlPacketsEncodeStrictlyAndReannounceOnEndpointChange() throws Exception {
        assertEquals((byte) 3, LHPayloadType.CONTROL.code);
        assertEquals(0x0040, LHFlags.REPLACE_BY_HASH);
        assertEquals(0x0080, LHFlags.STOP_BY_HASH);
        assertEquals(0x0100, LHFlags.SUSTAINED);
        assertEquals(0x0200, LHFlags.SUPPRESS_VIBRO);

        byte[] setGameRaw = LHEventPacket.createSetActiveGameControlBytes("mod-Minecraft");
        assertEquals(64, setGameRaw.length);
        assertEquals((byte) 3, setGameRaw[0x0D]);
        assertEquals((byte) 1, setGameRaw[0x24]);
        assertEquals("mod-Minecraft", new String(setGameRaw, 0x28, 13, java.nio.charset.StandardCharsets.UTF_8));
        assertEquals((byte) 0, setGameRaw[0x28 + 13]);

        int hash = LHEffectHash.fnv1a32("ElytraWind");
        byte[] stopRaw = LHEventPacket.createStopByHashControlBytes(hash);
        assertEquals(64, stopRaw.length);
        ByteBuffer stopBuf = ByteBuffer.wrap(stopRaw).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals((byte) 3, stopBuf.get(0x0D));
        assertEquals((byte) 2, stopBuf.get(0x24));
        assertEquals(hash, stopBuf.getInt(0x3C));

        try (DatagramSocket receiver = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
             LHUdpClient client = new LHUdpClient("127.0.0.1", receiver.getLocalPort(), null)) {
            receiver.setSoTimeout(2000);
            // Control packets must still transmit when globalIntensityScale == 0.0f
            client.setGlobalIntensityScale(0.0f);
            assertTrue(client.sendSetActiveGame("mod-Minecraft"));
            assertTrue(client.sendStopByHash(hash));

            byte[] buf = new byte[128];
            DatagramPacket rx1 = new DatagramPacket(buf, buf.length);
            receiver.receive(rx1);
            assertEquals(64, rx1.getLength());
            assertEquals((byte) 3, buf[0x0D]);
            assertEquals((byte) 1, buf[0x24]);

            DatagramPacket rx2 = new DatagramPacket(buf, buf.length);
            receiver.receive(rx2);
            assertEquals(64, rx2.getLength());
            assertEquals((byte) 3, buf[0x0D]);
            assertEquals((byte) 2, buf[0x24]);

            // Endpoint reconfiguration re-announces cached activeGameId
            client.configureEndpoint("127.0.0.1", receiver.getLocalPort());
            DatagramPacket rx3 = new DatagramPacket(buf, buf.length);
            receiver.receive(rx3);
            assertEquals(64, rx3.getLength());
            assertEquals((byte) 1, buf[0x24]);
        }
    }

    @Test
    void updateConfigDisablesAfterStoppingSustainedAndReannouncesSetActiveGameOnReenable() throws Exception {
        try (DatagramSocket receiver = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
             LHUdpClient client = new LHUdpClient("127.0.0.1", receiver.getLocalPort(), null)) {
            receiver.setSoTimeout(2000);

            LibreHapticsConfig cfg = new LibreHapticsConfig();
            cfg.host = "127.0.0.1";
            cfg.port = receiver.getLocalPort();
            cfg.enabled = true;

            PlayerHapticsController controller = new PlayerHapticsController(client, new VivecraftBridge(null), cfg);
            // Mark an active sustained loop as active (simulating player standing in fire)
            Field activeFireField = PlayerHapticsController.class.getDeclaredField("activeFire");
            activeFireField.setAccessible(true);
            activeFireField.setBoolean(controller, true);

            // 1. Disabling via in-place config mutation (like /lh toggle) must transmit StopByHash BEFORE setting client disabled
            cfg.enabled = false;
            controller.updateConfig(cfg);

            byte[] buf = new byte[128];
            DatagramPacket rxStop = new DatagramPacket(buf, buf.length);
            receiver.receive(rxStop);
            assertEquals(64, rxStop.getLength());
            ByteBuffer stopBb = ByteBuffer.wrap(buf, 0, 64).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals((byte) 3, stopBb.get(0x0D));
            assertEquals((byte) 2, stopBb.get(0x24)); // ControlOp.StopByHash
            assertEquals(HapticSynthesizer.H_BURNING_PULSE, stopBb.getInt(0x3C));
            assertFalse(activeFireField.getBoolean(controller));

            // 2. Re-enabling via in-place config mutation must enable client first and announce SetActiveGame("mod-Minecraft")
            cfg.enabled = true;
            controller.updateConfig(cfg);

            DatagramPacket rxGame = new DatagramPacket(buf, buf.length);
            receiver.receive(rxGame);
            assertEquals(64, rxGame.getLength());
            assertEquals((byte) 3, buf[0x0D]);
            assertEquals((byte) 1, buf[0x24]); // ControlOp.SetActiveGame
            assertEquals(HapticSynthesizer.GAME_ID,
                    new String(buf, 0x28, HapticSynthesizer.GAME_ID.length(), java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    @Test
    void udpClientUsesDirectByteBufferAndUnchangedEndpointDoesNotReannounce() throws Exception {
        try (DatagramSocket receiver = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
             LHUdpClient client = new LHUdpClient("127.0.0.1", receiver.getLocalPort(), null)) {
            receiver.setSoTimeout(300);

            Field txBufferField = LHUdpClient.class.getDeclaredField("txBuffer");
            txBufferField.setAccessible(true);
            ByteBuffer txBuf = (ByteBuffer) txBufferField.get(client);
            assertTrue(txBuf.isDirect(), "LHUdpClient must use a direct ByteBuffer to avoid NIO heap copies");

            LibreHapticsConfig cfg = new LibreHapticsConfig();
            cfg.host = "127.0.0.1";
            cfg.port = receiver.getLocalPort();
            cfg.enabled = true;
            cfg.globalIntensity = 0.75f;

            PlayerHapticsController controller = new PlayerHapticsController(client, new VivecraftBridge(null), cfg);
            assertTrue(client.sendSetActiveGame(HapticSynthesizer.GAME_ID));

            byte[] buf = new byte[128];
            DatagramPacket initial = new DatagramPacket(buf, buf.length);
            receiver.receive(initial);
            assertEquals(64, initial.getLength());
            long sentBefore = client.getSentPacketCount();

            // Updating intensity/debug while staying enabled with the same host/port must NOT emit SetActiveGame
            cfg.globalIntensity = 1.25f;
            cfg.debugLog = true;
            controller.updateConfig(cfg);

            assertThrows(SocketTimeoutException.class, () -> receiver.receive(new DatagramPacket(buf, buf.length)));
            assertEquals(sentBefore, client.getSentPacketCount());
            assertEquals(0L, client.getErrorCount());
        }
    }
}
