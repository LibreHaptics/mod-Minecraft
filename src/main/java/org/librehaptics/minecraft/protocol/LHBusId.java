package org.librehaptics.minecraft.protocol;

/**
 * Mixer bus IDs matching {@code LibreHaptics.Common.ABI.LH_BusID}.
 */
public enum LHBusId {
    /** Direct damage, hits, explosions hitting the player. Triggers -24 dB sidechain ducking on Env &amp; Vitals. */
    CRITICAL_IMPACT(0),
    /** Bow/crossbow recoil, melee impact, shield block, tool hits. Additive with soft-clipper. */
    WEAPON_RECOIL(1),
    /** Distant explosions, thunder, rain, water/wind, landing shockwaves. Ducked by CriticalImpact. */
    ENVIRONMENT(2),
    /** Low-health heartbeat, hunger, drowning, fire/freeze background vitals. Ducked by CriticalImpact. */
    PLAYER_VITALS(3),
    /** Backpack holster, climbing latches, eating chews, XP/UI confirmations. */
    UI_FEEDBACK(4);

    public final byte code;

    LHBusId(int code) {
        this.code = (byte) code;
    }
}
