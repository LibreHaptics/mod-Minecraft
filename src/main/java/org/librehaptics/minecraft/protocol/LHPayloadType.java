package org.librehaptics.minecraft.protocol;

/**
 * Payload encoding modes matching {@code LibreHaptics.Common.ABI.LH_PayloadType}.
 */
public enum LHPayloadType {
    PARAMETRIC(0),
    PCM_STREAM(1),
    LEGACY(2);

    public final byte code;

    LHPayloadType(int code) {
        this.code = (byte) code;
    }
}
