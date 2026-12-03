package org.librehaptics.minecraft.protocol;

/**
 * Base synthesis wave shapes matching {@code LibreHaptics.Common.ABI.LH_WaveShape}.
 */
public enum LHWaveShape {
    SINE(0),
    TRIANGLE(1),
    SQUARE(2),
    NOISE(3),
    IMPULSE(4);

    public final byte code;

    LHWaveShape(int code) {
        this.code = (byte) code;
    }
}
