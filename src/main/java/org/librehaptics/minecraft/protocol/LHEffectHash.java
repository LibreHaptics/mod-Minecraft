package org.librehaptics.minecraft.protocol;

/**
 * Canonical LibreHaptics ABI v1.1 &amp; LHFX v1.1 32-bit FNV-1a effect name hashing (ASCII lowercase).
 *
 * <p>Parity vectors guaranteed identical across C, C#, Java, and Lua:
 * <ul>
 *   <li>{@code fnv1a32("Flashlight") == 0xE7060113}</li>
 *   <li>{@code fnv1a32("Shotgun2x") == 0x850757E7}</li>
 *   <li>{@code fnv1a32(null) == 0} and {@code fnv1a32("") == 0}</li>
 * </ul>
 */
public final class LHEffectHash {
    /** 32-bit FNV-1a offset basis ({@code 2166136261u}). */
    public static final int OFFSET_BASIS = 0x811C9DC5;
    /** 32-bit FNV-1a prime ({@code 16777619u}). */
    public static final int PRIME = 0x01000193;

    private LHEffectHash() {
    }

    /**
     * Computes the 32-bit FNV-1a hash of {@code effectName} lowercased in ASCII.
     *
     * @param effectName effect identifier (nullable)
     * @return 32-bit unsigned FNV-1a hash represented as a Java {@code int}, or {@code 0} for null/empty
     */
    public static int fnv1a32(String effectName) {
        if (effectName == null || effectName.isEmpty()) {
            return 0;
        }
        int hash = OFFSET_BASIS;
        for (int i = 0; i < effectName.length(); i++) {
            char c = effectName.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c + 32);
            }
            hash ^= (c & 0xFF);
            hash *= PRIME;
        }
        return hash;
    }

    /**
     * Formats a 32-bit effect hash as canonical uppercase hex ({@code 0xXXXXXXXX}).
     */
    public static String toHex(int hash) {
        return String.format("0x%08X", hash);
    }
}
