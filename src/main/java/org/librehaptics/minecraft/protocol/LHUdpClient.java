package org.librehaptics.minecraft.protocol;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.DatagramChannel;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Lightweight, zero-hot-path-allocation non-blocking UDP sender for 64-byte {@link LHEventPacket}
 * frames targeting LibreHaptics Player Lite / Core ({@code UdpEventReceiver}, default {@code 127.0.0.1:19800}).
 *
 * <p>Per LH defensive modding rules, this client uses a non-blocking {@link DatagramChannel},
 * reuses a single pre-allocated direct {@link ByteBuffer}, resolves numeric IPv4/loopback
 * literals without DNS calls, resolves non-literal hostnames asynchronously off the client thread,
 * and silently isolates network errors so Minecraft / QuestCraft gameplay never stalls.
 */
public final class LHUdpClient implements AutoCloseable {
    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 19800;
    private static final int MAX_BATCH_PACKETS = 8;

    private final Object sendLock = new Object();
    private final ByteBuffer txBuffer = ByteBuffer
            .allocateDirect(LHEventPacket.PACKET_SIZE_BYTES * MAX_BATCH_PACKETS)
            .order(ByteOrder.LITTLE_ENDIAN);
    private final AtomicInteger sequenceCounter = new AtomicInteger(0);
    private final AtomicLong endpointGeneration = new AtomicLong(0);
    private final AtomicLong sentPacketCount = new AtomicLong(0);
    private final AtomicLong errorCount = new AtomicLong(0);
    private final Consumer<String> debugLogger;

    private volatile String host;
    private volatile int port;
    private volatile String activeGameId;
    private volatile float globalIntensityScale = 1.0f;
    private volatile boolean enabled = true;
    private volatile boolean debugLogging = false;

    private DatagramChannel channel;
    private InetSocketAddress targetAddress;

    public LHUdpClient(String host, int port, Consumer<String> debugLogger) {
        this.debugLogger = debugLogger != null ? debugLogger : msg -> {};
        configureEndpoint(host, port);
    }

    public LHUdpClient() {
        this(DEFAULT_HOST, DEFAULT_PORT, null);
    }

    public void configureEndpoint(String newHost, int newPort) {
        String currentGameId;
        String resolvedHost;
        int resolvedPort;
        long gen;
        boolean needsAsyncResolve = false;

        synchronized (sendLock) {
            resolvedHost = (newHost == null || newHost.isBlank()) ? DEFAULT_HOST : newHost.trim();
            resolvedPort = (newPort > 0 && newPort <= 65535) ? newPort : DEFAULT_PORT;
            this.host = resolvedHost;
            this.port = resolvedPort;
            gen = endpointGeneration.incrementAndGet();

            InetAddress literal = tryParseLiteralOrLoopback(resolvedHost);
            if (literal != null) {
                this.targetAddress = new InetSocketAddress(literal, resolvedPort);
            } else {
                this.targetAddress = null;
                needsAsyncResolve = true;
            }
            ensureChannelLocked();
            currentGameId = this.activeGameId;
        }

        if (needsAsyncResolve) {
            final String pendingHost = resolvedHost;
            final int pendingPort = resolvedPort;
            final long pendingGen = gen;
            CompletableFuture.runAsync(() -> resolveHostnameAsync(pendingHost, pendingPort, pendingGen));
            return;
        }

        if (currentGameId != null && !currentGameId.isBlank()) {
            sendSetActiveGame(currentGameId);
        }
    }

    private void resolveHostnameAsync(String targetHost, int targetPort, long expectedGen) {
        try {
            InetAddress addr = InetAddress.getByName(targetHost);
            String gameToAnnounce = null;
            synchronized (sendLock) {
                if (endpointGeneration.get() != expectedGen) {
                    return;
                }
                this.targetAddress = new InetSocketAddress(addr, targetPort);
                gameToAnnounce = this.activeGameId;
            }
            if (gameToAnnounce != null && !gameToAnnounce.isBlank()) {
                sendSetActiveGame(gameToAnnounce);
            }
        } catch (Exception ex) {
            errorCount.incrementAndGet();
            if (debugLogging) {
                debugLogger.accept("Async DNS resolve failed for " + targetHost + ": " + ex.getMessage());
            }
        }
    }

    private static InetAddress tryParseLiteralOrLoopback(String rawHost) {
        if ("localhost".equalsIgnoreCase(rawHost) || "127.0.0.1".equals(rawHost)) {
            try {
                return InetAddress.getByAddress(rawHost, new byte[] { 127, 0, 0, 1 });
            } catch (Exception ignored) {
                return null;
            }
        }
        String[] parts = rawHost.split("\\.", -1);
        if (parts.length == 4) {
            byte[] octets = new byte[4];
            for (int i = 0; i < 4; i++) {
                String part = parts[i];
                if (part.isEmpty() || part.length() > 3) {
                    return null;
                }
                int val = 0;
                for (int j = 0; j < part.length(); j++) {
                    char ch = part.charAt(j);
                    if (ch < '0' || ch > '9') {
                        return null;
                    }
                    val = val * 10 + (ch - '0');
                }
                if (val > 255) {
                    return null;
                }
                octets[i] = (byte) val;
            }
            try {
                return InetAddress.getByAddress(octets);
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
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
            if (!ensureChannelLocked() || targetAddress == null) {
                return false;
            }
            try {
                txBuffer.clear();
                txBuffer.put(controlFrame, 0, LHEventPacket.PACKET_SIZE_BYTES);
                txBuffer.flip();
                int sent = channel.send(txBuffer, targetAddress);
                if (sent == LHEventPacket.PACKET_SIZE_BYTES) {
                    sentPacketCount.incrementAndGet();
                    if (debugLogging) {
                        debugLogger.accept("TX CTRL " + label);
                    }
                    return true;
                }
                errorCount.incrementAndGet();
                return false;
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
            if (!ensureChannelLocked() || targetAddress == null) {
                return;
            }
            try {
                int seq = sequenceCounter.incrementAndGet();
                txBuffer.clear();
                packet.writeTo(txBuffer, 0, seq, globalIntensityScale);
                txBuffer.position(0);
                txBuffer.limit(LHEventPacket.PACKET_SIZE_BYTES);
                int sent = channel.send(txBuffer, targetAddress);
                if (sent == LHEventPacket.PACKET_SIZE_BYTES) {
                    sentPacketCount.incrementAndGet();
                    if (debugLogging) {
                        debugLogger.accept(String.format(
                                "TX #%d hash=%s bus=%s zone=%s pos=(%.2f,%.2f,%.2f) spread=%.2f E=%.2f sharp=%.2f f=%.0fHz decay=%.0fms",
                                seq, LHEffectHash.toHex(packet.effectHash()), packet.busId(), packet.zoneHint(),
                                packet.entryPosX(), packet.entryPosY(), packet.entryPosZ(),
                                packet.spreadRadius(), packet.energy() * globalIntensityScale,
                                packet.attackSharpness(), packet.baseFreqHz(), packet.decayMs()));
                    }
                } else {
                    errorCount.incrementAndGet();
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
            if (!ensureChannelLocked() || targetAddress == null) {
                return;
            }
            int idx = 0;
            while (idx < packets.size()) {
                int chunk = Math.min(MAX_BATCH_PACKETS, packets.size() - idx);
                int byteLen = chunk * LHEventPacket.PACKET_SIZE_BYTES;
                try {
                    txBuffer.clear();
                    for (int i = 0; i < chunk; i++) {
                        LHEventPacket p = packets.get(idx + i);
                        int seq = sequenceCounter.incrementAndGet();
                        p.writeTo(txBuffer, i * LHEventPacket.PACKET_SIZE_BYTES, seq, globalIntensityScale);
                    }
                    txBuffer.position(0);
                    txBuffer.limit(byteLen);
                    int sent = channel.send(txBuffer, targetAddress);
                    if (sent == byteLen) {
                        sentPacketCount.addAndGet(chunk);
                        if (debugLogging) {
                            LHEventPacket first = packets.get(idx);
                            debugLogger.accept(String.format(
                                    "TX batch(%d) hash=%s first=%s/%s pos=(%.2f,%.2f,%.2f) E=%.2f sharp=%.2f",
                                    chunk, LHEffectHash.toHex(first.effectHash()), first.busId(), first.zoneHint(),
                                    first.entryPosX(), first.entryPosY(), first.entryPosZ(),
                                    first.energy() * globalIntensityScale, first.attackSharpness()));
                        }
                    } else {
                        errorCount.incrementAndGet();
                    }
                } catch (Exception ex) {
                    errorCount.incrementAndGet();
                }
                idx += chunk;
            }
        }
    }

    private boolean ensureChannelLocked() {
        try {
            if (channel == null || !channel.isOpen()) {
                channel = DatagramChannel.open();
                channel.configureBlocking(false);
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
            endpointGeneration.incrementAndGet();
            if (channel != null && channel.isOpen()) {
                try {
                    channel.close();
                } catch (Exception ignored) {
                }
            }
            channel = null;
        }
    }
}
