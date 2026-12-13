package org.librehaptics.minecraft.protocol;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Lightweight, zero-thread, zero-hot-path-allocation UDP sender for 64-byte {@link LHEventPacket}
 * frames targeting LibreHaptics Player Lite / Core ({@code UdpEventReceiver}, default {@code 127.0.0.1:19800}).
 *
 * <p>Per LH defensive modding rules, this client creates zero background threads, reuses a single
 * pre-allocated TX buffer and {@link DatagramPacket}, and silently isolates network errors so
 * Minecraft / QuestCraft gameplay is never interrupted when Player is closed or restarting.
 */
public final class LHUdpClient implements AutoCloseable {
    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 19800;
    private static final int MAX_BATCH_PACKETS = 8;

    private final Object sendLock = new Object();
    private final byte[] txBytes = new byte[LHEventPacket.PACKET_SIZE_BYTES * MAX_BATCH_PACKETS];
    private final ByteBuffer txBuffer = ByteBuffer.wrap(txBytes).order(ByteOrder.LITTLE_ENDIAN);
    private final DatagramPacket txDatagram = new DatagramPacket(txBytes, txBytes.length);
    private final AtomicInteger sequenceCounter = new AtomicInteger(0);
    private final AtomicLong sentPacketCount = new AtomicLong(0);
    private final AtomicLong errorCount = new AtomicLong(0);
    private final Consumer<String> debugLogger;

    private volatile String host;
    private volatile int port;
    private volatile String activeGameId;
    private volatile float globalIntensityScale = 1.0f;
    private volatile boolean enabled = true;
    private volatile boolean debugLogging = false;

    private DatagramSocket socket;
    private InetAddress targetAddress;

    public LHUdpClient(String host, int port, Consumer<String> debugLogger) {
        this.debugLogger = debugLogger != null ? debugLogger : msg -> {};
        configureEndpoint(host, port);
    }

    public LHUdpClient() {
        this(DEFAULT_HOST, DEFAULT_PORT, null);
    }

    public void configureEndpoint(String newHost, int newPort) {
        String currentGameId;
        synchronized (sendLock) {
            this.host = (newHost == null || newHost.isBlank()) ? DEFAULT_HOST : newHost.trim();
            this.port = (newPort > 0 && newPort <= 65535) ? newPort : DEFAULT_PORT;
            this.targetAddress = null;
            ensureSocketLocked();
            currentGameId = this.activeGameId;
        }
        if (currentGameId != null && !currentGameId.isBlank()) {
            sendSetActiveGame(currentGameId);
        }
    }

    public void setGlobalIntensityScale(float scale) {
        this.globalIntensityScale = Math.max(0.0f, Math.min(2.0f, Float.isFinite(scale) ? scale : 1.0f));
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setDebugLogging(boolean debugLogging) {
        this.debugLogging = debugLogging;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public String getActiveGameId() {
        return activeGameId;
    }

    public long getSentPacketCount() {
        return sentPacketCount.get();
    }

    public long getErrorCount() {
        return errorCount.get();
    }

    /**
     * Announces the active game identifier via ABI v1.1+ Control.SetActiveGame (gated only by {@code enabled}).
     */
    public boolean sendSetActiveGame(String gameId) {
        if (gameId == null || gameId.isBlank()) {
            return false;
        }
        String trimmed = gameId.trim();
        this.activeGameId = trimmed;
        if (!enabled) {
            return false;
        }
        return sendControlBytes(LHEventPacket.createSetActiveGameControlBytes(trimmed), "SetActiveGame:" + trimmed);
    }

    /**
     * Stops active sustained voices matching {@code effectHash} via ABI v1.1+ Control.StopByHash.
     * Allowed regardless of {@code enabled} so lingering voices are always cleared on disable/shutdown.
     */
    public boolean sendStopByHash(int effectHash) {
        if (effectHash == 0) {
            return false;
        }
        return sendControlBytes(LHEventPacket.createStopByHashControlBytes(effectHash),
                "StopByHash:" + LHEffectHash.toHex(effectHash));
    }

    private boolean sendControlBytes(byte[] controlFrame, String label) {
        synchronized (sendLock) {
            if (!ensureSocketLocked()) {
                return false;
            }
            try {
                System.arraycopy(controlFrame, 0, txBytes, 0, LHEventPacket.PACKET_SIZE_BYTES);
                txDatagram.setData(txBytes, 0, LHEventPacket.PACKET_SIZE_BYTES);
                socket.send(txDatagram);
                sentPacketCount.incrementAndGet();
                if (debugLogging) {
                    debugLogger.accept("TX CTRL " + label);
                }
                return true;
            } catch (Exception ex) {
                errorCount.incrementAndGet();
                return false;
            }
        }
    }

    public void send(LHEventPacket packet) {
        if (!enabled || packet == null || globalIntensityScale <= 0.001f) {
            return;
        }
        synchronized (sendLock) {
            if (!ensureSocketLocked()) {
                return;
            }
            try {
                int seq = sequenceCounter.incrementAndGet();
                packet.writeTo(txBuffer, 0, seq, globalIntensityScale);
                txDatagram.setData(txBytes, 0, LHEventPacket.PACKET_SIZE_BYTES);
                socket.send(txDatagram);
                sentPacketCount.incrementAndGet();
                if (debugLogging) {
                    debugLogger.accept(String.format(
                            "TX #%d hash=%s bus=%s zone=%s pos=(%.2f,%.2f,%.2f) spread=%.2f E=%.2f sharp=%.2f f=%.0fHz decay=%.0fms",
                            seq, LHEffectHash.toHex(packet.effectHash()), packet.busId(), packet.zoneHint(),
                            packet.entryPosX(), packet.entryPosY(), packet.entryPosZ(),
                            packet.spreadRadius(), packet.energy() * globalIntensityScale,
                            packet.attackSharpness(), packet.baseFreqHz(), packet.decayMs()));
                }
            } catch (Exception ex) {
                errorCount.incrementAndGet();
            }
        }
    }

    /**
     * Sends multiple packets atomically inside a single UDP datagram ({@code N * 64} bytes),
     * matching {@code UdpEventReceiver.ProcessDatagram}'s multi-packet loop and {@code effect_hash} deduplication.
     */
    public void sendBatch(List<LHEventPacket> packets) {
        if (!enabled || packets == null || packets.isEmpty() || globalIntensityScale <= 0.001f) {
            return;
        }
        if (packets.size() == 1) {
            send(packets.get(0));
            return;
        }
        synchronized (sendLock) {
            if (!ensureSocketLocked()) {
                return;
            }
            int idx = 0;
            while (idx < packets.size()) {
                int chunk = Math.min(MAX_BATCH_PACKETS, packets.size() - idx);
                int byteLen = chunk * LHEventPacket.PACKET_SIZE_BYTES;
                try {
                    for (int i = 0; i < chunk; i++) {
                        LHEventPacket p = packets.get(idx + i);
                        int seq = sequenceCounter.incrementAndGet();
                        p.writeTo(txBuffer, i * LHEventPacket.PACKET_SIZE_BYTES, seq, globalIntensityScale);
                    }
                    txDatagram.setData(txBytes, 0, byteLen);
                    socket.send(txDatagram);
                    sentPacketCount.addAndGet(chunk);
                    if (debugLogging) {
                        LHEventPacket first = packets.get(idx);
                        debugLogger.accept(String.format(
                                "TX batch(%d) hash=%s first=%s/%s pos=(%.2f,%.2f,%.2f) E=%.2f sharp=%.2f",
                                chunk, LHEffectHash.toHex(first.effectHash()), first.busId(), first.zoneHint(),
                                first.entryPosX(), first.entryPosY(), first.entryPosZ(),
                                first.energy() * globalIntensityScale, first.attackSharpness()));
                    }
                } catch (Exception ex) {
                    errorCount.incrementAndGet();
                }
                idx += chunk;
            }
        }
    }

    private boolean ensureSocketLocked() {
        try {
            if (socket == null || socket.isClosed()) {
                socket = new DatagramSocket();
            }
            if (targetAddress == null) {
                targetAddress = InetAddress.getByName(host);
                txDatagram.setAddress(targetAddress);
                txDatagram.setPort(port);
            }
            return true;
        } catch (Exception ex) {
            errorCount.incrementAndGet();
            return false;
        }
    }

    @Override
    public void close() {
        synchronized (sendLock) {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
            socket = null;
        }
    }
}
