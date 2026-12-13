package org.librehaptics.minecraft.protocol;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Strict 64-byte binary LibreHaptics event frame matching {@code LibreHaptics.Common.ABI.LH_EventPacket} (ABI v1.1).
 *
 * <pre>
 * Offset  Size  Field
 * 0x00    8     uint64 target_display_time_ns (0 = immediate)
 * 0x08    4     uint32 sequence_id
 * 0x0C    1     uint8  bus_id
 * 0x0D    1     uint8  payload_type
 * 0x0E    1     uint8  zone_hint
 * 0x0F    1     uint8  reserved_byte (0)
 * 0x10    2     uint16 flags
 * 0x12    2     uint16 reserved_flags (0)
 * 0x14    4     float  entry_pos_x
 * 0x18    4     float  entry_pos_y
 * 0x1C    4     float  entry_pos_z
 * 0x20    4     float  spread_radius [0.01 .. 2.50]
 * 0x24    4     float  energy        [0.00 .. 2.00]
 * 0x28    4     float  attack_sharpness [0.0 .. 1.0]
 * 0x2C    4     float  base_freq_hz  [5.0 .. 500.0]
 * 0x30    4     float  freq_glide_hz [-450.0 .. +450.0]
 * 0x34    4     float  decay_ms      [1.0 .. 2000.0]
 * 0x38    1     uint8  wave_shape
 * 0x39    3     uint8[3] reserved    (0, 0, 0)
 * 0x3C    4     uint32 effect_hash   (FNV-1a 32-bit lowercase ASCII; 0 = procedural only)
 * Total: 64 bytes (little-endian)
 * </pre>
 */
public record LHEventPacket(
        long targetDisplayTimeNs,
        int sequenceId,
        LHBusId busId,
        LHPayloadType payloadType,
        LHZoneHint zoneHint,
        int flags,
        float entryPosX,
        float entryPosY,
        float entryPosZ,
        float spreadRadius,
        float energy,
        float attackSharpness,
        float baseFreqHz,
        float freqGlideHz,
        float decayMs,
        LHWaveShape waveShape,
        int effectHash
) {
    public static final int PACKET_SIZE_BYTES = 64;
    public static final byte CONTROL_OP_SET_ACTIVE_GAME = 1;
    public static final byte CONTROL_OP_STOP_BY_HASH = 2;
    public static final int MAX_GAME_ID_BYTES = 24;

    public LHEventPacket {
        busId = busId != null ? busId : LHBusId.CRITICAL_IMPACT;
        payloadType = payloadType != null ? payloadType : LHPayloadType.PARAMETRIC;
        zoneHint = zoneHint != null ? zoneHint : LHZoneHint.TORSO;
        waveShape = waveShape != null ? waveShape : LHWaveShape.SINE;
        entryPosX = sanitizeFinite(entryPosX, 0.0f);
        entryPosY = sanitizeFinite(entryPosY, 0.0f);
        entryPosZ = sanitizeFinite(entryPosZ, 1.0f);
        spreadRadius = clamp(sanitizeFinite(spreadRadius, 0.50f), 0.01f, 2.50f);
        energy = clamp(sanitizeFinite(energy, 0.0f), 0.0f, 2.0f);
        attackSharpness = clamp(sanitizeFinite(attackSharpness, 0.5f), 0.0f, 1.0f);
        baseFreqHz = clamp(sanitizeFinite(baseFreqHz, 120.0f), 5.0f, 500.0f);
        freqGlideHz = clamp(sanitizeFinite(freqGlideHz, 0.0f), -450.0f, 450.0f);
        decayMs = clamp(sanitizeFinite(decayMs, 60.0f), 1.0f, 2000.0f);
    }

    /**
     * Writes this packet into {@code buffer} at {@code offset} (64 bytes, little-endian).
     */
    public void writeTo(ByteBuffer buffer, int offset, int overrideSequenceId, float energyScale) {
        if (buffer.order() != ByteOrder.LITTLE_ENDIAN) {
            throw new IllegalArgumentException("ByteBuffer must use LITTLE_ENDIAN byte order");
        }
        float scaledEnergy = clamp(energy * sanitizeFinite(energyScale, 1.0f), 0.0f, 2.0f);

        buffer.putLong(offset, targetDisplayTimeNs);
        buffer.putInt(offset + 8, overrideSequenceId);
        buffer.put(offset + 12, busId.code);
        buffer.put(offset + 13, payloadType.code);
        buffer.put(offset + 14, zoneHint.code);
        buffer.put(offset + 15, (byte) 0);
        buffer.putShort(offset + 16, (short) (flags & 0xFFFF));
        buffer.putShort(offset + 18, (short) 0);
        buffer.putFloat(offset + 20, entryPosX);
        buffer.putFloat(offset + 24, entryPosY);
        buffer.putFloat(offset + 28, entryPosZ);
        buffer.putFloat(offset + 32, spreadRadius);
        buffer.putFloat(offset + 36, scaledEnergy);
        buffer.putFloat(offset + 40, attackSharpness);
        buffer.putFloat(offset + 44, baseFreqHz);
        buffer.putFloat(offset + 48, freqGlideHz);
        buffer.putFloat(offset + 52, decayMs);
        buffer.put(offset + 56, waveShape.code);
        buffer.put(offset + 57, (byte) 0);
        buffer.put(offset + 58, (byte) 0);
        buffer.put(offset + 59, (byte) 0);
        buffer.putInt(offset + 60, effectHash);
    }

    public byte[] toBytes() {
        byte[] bytes = new byte[PACKET_SIZE_BYTES];
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        writeTo(buf, 0, sequenceId, 1.0f);
        return bytes;
    }

    public LHEventPacket withScaledEnergy(float scale) {
        return new LHEventPacket(
                targetDisplayTimeNs, sequenceId, busId, payloadType, zoneHint, flags,
                entryPosX, entryPosY, entryPosZ, spreadRadius,
                energy * scale, attackSharpness, baseFreqHz, freqGlideHz, decayMs, waveShape, effectHash
        );
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Creates a 64-byte ABI v1.1+ Control frame announcing the active game ID (up to 24 UTF-8 bytes at 0x28..0x3F).
     */
    public static byte[] createSetActiveGameControlBytes(String gameId) {
        byte[] bytes = new byte[PACKET_SIZE_BYTES];
        bytes[0x0D] = LHPayloadType.CONTROL.code;
        bytes[0x24] = CONTROL_OP_SET_ACTIVE_GAME;
        if (gameId != null && !gameId.isBlank()) {
            byte[] utf8 = gameId.trim().getBytes(StandardCharsets.UTF_8);
            int len = Math.min(utf8.length, MAX_GAME_ID_BYTES);
            System.arraycopy(utf8, 0, bytes, 0x28, len);
        }
        return bytes;
    }

    /**
     * Creates a 64-byte ABI v1.1+ Control frame stopping active sustained voices by 32-bit FNV-1a {@code effectHash}.
     */
    public static byte[] createStopByHashControlBytes(int effectHash) {
        byte[] bytes = new byte[PACKET_SIZE_BYTES];
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        buf.put(0x0D, LHPayloadType.CONTROL.code);
        buf.put(0x24, CONTROL_OP_STOP_BY_HASH);
        buf.putInt(0x3C, effectHash);
        return bytes;
    }

    private static float sanitizeFinite(float value, float fallback) {
        return Float.isFinite(value) ? value : fallback;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    public static final class Builder {
        private long targetDisplayTimeNs = 0L;
        private int sequenceId = 0;
        private LHBusId busId = LHBusId.CRITICAL_IMPACT;
        private LHPayloadType payloadType = LHPayloadType.PARAMETRIC;
        private LHZoneHint zoneHint = LHZoneHint.TORSO;
        private int flags = LHFlags.ACTIVE_BRAKING;
        private float entryPosX = 0.0f;
        private float entryPosY = 0.2f;
        private float entryPosZ = 1.0f;
        private float spreadRadius = 0.50f;
        private float energy = 0.6f;
        private float attackSharpness = 0.7f;
        private float baseFreqHz = 140.0f;
        private float freqGlideHz = 0.0f;
        private float decayMs = 65.0f;
        private LHWaveShape waveShape = LHWaveShape.SINE;
        private int effectHash = 0;

        public Builder targetDisplayTimeNs(long ns) { this.targetDisplayTimeNs = ns; return this; }
        public Builder sequenceId(int seq) { this.sequenceId = seq; return this; }
        public Builder bus(LHBusId bus) { this.busId = bus; return this; }
        public Builder payloadType(LHPayloadType type) { this.payloadType = type; return this; }
        public Builder zone(LHZoneHint zone) { this.zoneHint = zone; return this; }
        public Builder flags(int flags) { this.flags = flags; return this; }
        public Builder pos(float x, float y, float z) {
            this.entryPosX = x;
            this.entryPosY = y;
            this.entryPosZ = z;
            return this;
        }
        public Builder spread(float radius) { this.spreadRadius = radius; return this; }
        public Builder energy(float energy) { this.energy = energy; return this; }
        public Builder sharpness(float sharpness) { this.attackSharpness = sharpness; return this; }
        public Builder freq(float hz) { this.baseFreqHz = hz; return this; }
        public Builder glide(float glideHz) { this.freqGlideHz = glideHz; return this; }
        public Builder decayMs(float ms) { this.decayMs = ms; return this; }
        public Builder wave(LHWaveShape shape) { this.waveShape = shape; return this; }
        public Builder effectHash(int hash) { this.effectHash = hash; return this; }
        public Builder effectName(String name) { this.effectHash = LHEffectHash.fnv1a32(name); return this; }

        public LHEventPacket build() {
            return new LHEventPacket(
                    targetDisplayTimeNs, sequenceId, busId, payloadType, zoneHint, flags,
                    entryPosX, entryPosY, entryPosZ, spreadRadius,
                    energy, attackSharpness, baseFreqHz, freqGlideHz, decayMs, waveShape, effectHash
            );
        }
    }
}
