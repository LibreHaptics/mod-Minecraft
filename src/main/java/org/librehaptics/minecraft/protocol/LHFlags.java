package org.librehaptics.minecraft.protocol;

/**
 * Bitmask modifiers matching {@code LibreHaptics.Common.ABI.LH_Flags} (ABI v1.1).
 */
public final class LHFlags {
    public static final int NONE = 0;
    public static final int ACTIVE_BRAKING = 1 << 0; // 0x0001
    public static final int BYPASS_LIMITER = 1 << 1; // 0x0002
    /** Selects union variant C.2 (Trajectory); MUST NOT be set on C.1 Parametric payloads. */
    public static final int PENETRATION = 1 << 2;    // 0x0004
    public static final int HEADSHOT = 1 << 3;       // 0x0008
    public static final int PREFER_EMS = 1 << 4;      // 0x0010
    public static final int SUPPRESS_EMS = 1 << 5;    // 0x0020
    public static final int REPLACE_BY_HASH = 1 << 6; // 0x0040 (Wave 6)
    public static final int STOP_BY_HASH = 1 << 7;    // 0x0080 (Wave 6)
    public static final int SUSTAINED = 1 << 8;       // 0x0100 (Wave 6)
    public static final int SUPPRESS_VIBRO = 1 << 9;  // 0x0200 (Wave 6)

    private LHFlags() {
    }
}
