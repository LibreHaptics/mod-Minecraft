package org.librehaptics.minecraft.protocol;

/**
 * Anatomical zone hints matching {@code LibreHaptics.Common.ABI.LH_ZoneHint}.
 */
public enum LHZoneHint {
    TORSO(0),
    HEAD(1),
    ARM_LEFT(2),
    ARM_RIGHT(3),
    HAND_LEFT(4),
    HAND_RIGHT(5),
    FEET(6);

    public final byte code;

    LHZoneHint(int code) {
        this.code = (byte) code;
    }
}
