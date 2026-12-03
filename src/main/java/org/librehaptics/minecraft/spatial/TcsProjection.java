package org.librehaptics.minecraft.spatial;

import org.librehaptics.minecraft.protocol.LHZoneHint;

/**
 * Exact 3D spatial transformation from Minecraft world space (right-handed Y-up, +Z = South yaw 0)
 * to LibreHaptics Torso Coordinate System (TCS: -X Left / +X Right, -Y Waist / +Y Collarbone, -Z Back / +Z Front).
 *
 * <p>Follows LibreHaptics ABI v1.1 pure spatial geometry:
 * <ul>
 *   <li>Torso hits: pure normalized unit cylinder vector {@code (ux, y, uz)} with {@code y} in {@code [-0.85, +0.85]}
 *       (side flank spanning and flat-vest projection are handled downstream by Loom engines)</li>
 *   <li>Arm actuators (TrueGear v2.1 / OWO): {@code (±1.40, 0.35, 0.25)}</li>
 *   <li>Head: {@code Y = +1.35}, Feet: {@code Y = -1.25}</li>
 * </ul>
 */
public final class TcsProjection {

    public static final float ARM_X = 1.40f;
    public static final float ARM_Y = 0.35f;
    public static final float ARM_Z = 0.25f;

    public static final float SHOULDER_X = 0.68f;
    public static final float SHOULDER_Y = 0.60f;
    public static final float SHOULDER_FRONT_Z = 0.92f;
    public static final float SHOULDER_BACK_Z = -0.92f;

    public static final float HEAD_Y = 1.35f;
    public static final float FEET_Y = -1.25f;

    /** Canonical ABI v1.1 upper-left chest reference point for heartbeat (rows R0+R1, avoiding rib margin R2). */
    public static final float HEART_X = -0.30f;
    public static final float HEART_Y = 0.65f;
    public static final float HEART_Z = 0.95f;
    public static final float HEART_SPREAD = 0.42f;

    private TcsProjection() {
    }

    /**
     * Projected hit point in pure LibreHaptics TCS coordinates.
     */
    public record HitPoint(float x, float y, float z, LHZoneHint zoneHint, boolean isHeadshot) {
    }

    /**
     * Projects a Minecraft world-space delta {@code (dx, dy, dz) = sourcePos - playerChestPos}
     * onto the player's TCS torso surface using {@code bodyYawRad} (Minecraft / Vivecraft yaw convention:
     * {@code forward = (-sin(yaw), 0, cos(yaw))}, {@code right = (-cos(yaw), 0, -sin(yaw))}).
     *
     * @param dx                world X offset from player chest to hit/attacker
     * @param dy                world Y offset from player chest to hit/attacker
     * @param dz                world Z offset from player chest to hit/attacker
     * @param bodyYawRad        VR torso yaw in radians (or vanilla {@code player.getYRot() * DEG_TO_RAD})
     * @param hasExactHitHeight true if {@code dy} represents an actual impact height (e.g. projectile or close contact)
     */
    public static HitPoint projectWorldDelta(double dx, double dy, double dz, float bodyYawRad, boolean hasExactHitHeight) {
        double sinY = Math.sin(bodyYawRad);
        double cosY = Math.cos(bodyYawRad);

        // Minecraft right-handed Y-up:
        // yaw = 0 -> facing +Z (South), right = -X (West)
        double localForward = -dx * sinY + dz * cosY;
        double localRight = -dx * cosY - dz * sinY;
        double horizLen = Math.hypot(localRight, localForward);

        float ux;
        float uz;
        if (horizLen > 1e-5) {
            ux = (float) (localRight / horizLen);
            uz = (float) (localForward / horizLen);
        } else {
            ux = 0.0f;
            uz = 1.0f;
        }

        // Map vertical offset to torso/head/feet
        float tcsY;
        boolean headshot = false;
        LHZoneHint zone = LHZoneHint.TORSO;

        if (hasExactHitHeight && horizLen < 4.5) {
            if (dy > 0.36) {
                tcsY = HEAD_Y;
                zone = LHZoneHint.HEAD;
                headshot = true;
            } else if (dy < -0.58) {
                tcsY = FEET_Y;
                zone = LHZoneHint.FEET;
            } else {
                tcsY = clamp((float) (dy / 0.42), -0.85f, 0.85f);
            }
        } else {
            double totalDist = Math.hypot(horizLen, dy);
            if (totalDist > 1e-5) {
                double sinElev = dy / totalDist;
                if (sinElev > 0.78) {
                    tcsY = HEAD_Y;
                    zone = LHZoneHint.HEAD;
                    headshot = true;
                } else if (sinElev < -0.78) {
                    tcsY = FEET_Y;
                    zone = LHZoneHint.FEET;
                } else {
                    tcsY = clamp((float) (sinElev * 1.15), -0.80f, 0.80f);
                }
            } else {
                tcsY = 0.20f;
            }
        }

        // Pure normalized unit torso cylinder (ux, y, uz) — flat-vest & flank projection belong to Loom engines
        float tcsX = clamp(ux, -1.0f, 1.0f);
        float tcsZ = clamp(uz, -1.0f, 1.0f);

        if (zone == LHZoneHint.HEAD) {
            tcsX = clamp(ux * 0.35f, -0.40f, 0.40f);
            tcsZ = clamp(uz * 0.80f, -0.80f, 0.80f);
        } else if (zone == LHZoneHint.FEET) {
            tcsX = clamp(ux * 0.30f, -0.35f, 0.35f);
            tcsZ = clamp(uz * 0.40f, -0.45f, 0.45f);
        }

        return new HitPoint(tcsX, tcsY, tcsZ, zone, headshot);
    }

    /**
     * Reconstructs a world-space horizontal vector pointing from the player toward the damage source
     * from Minecraft's vanilla {@code player.getHurtDir()} (degrees) and {@code playerYRotDeg},
     * then projects it into the player's real VR torso orientation {@code vrBodyYawRad}.
     */
    public static HitPoint projectFromVanillaHurtDir(float hurtDirDeg, float playerYRotDeg, float vrBodyYawRad) {
        double worldAngleRad = Math.toRadians(hurtDirDeg + playerYRotDeg);
        double dx = Math.cos(worldAngleRad);
        double dz = Math.sin(worldAngleRad);
        return projectWorldDelta(dx, 0.15, dz, vrBodyYawRad, false);
    }

    /**
     * Projects a directional vector for broad volumetric effects (like nearby explosions),
     * keeping the centroid inside the torso core so a wide H-VBAP spread washes over the entire vest
     * with strongest intensity on the blast-facing side.
     */
    public static float[] projectDirectionalCore(double dx, double dy, double dz, float bodyYawRad) {
        double sinY = Math.sin(bodyYawRad);
        double cosY = Math.cos(bodyYawRad);
        double localForward = -dx * sinY + dz * cosY;
        double localRight = -dx * cosY - dz * sinY;
        double len = Math.sqrt(localRight * localRight + dy * dy + localForward * localForward);
        if (len < 1e-5) {
            return new float[]{0.0f, 0.0f, 0.35f};
        }
        float x = clamp((float) (localRight / len) * 0.55f, -0.65f, 0.65f);
        float y = clamp((float) (dy / len) * 0.45f, -0.55f, 0.55f);
        float z = clamp((float) (localForward / len) * 0.70f, -0.75f, 0.75f);
        return new float[]{x, y, z};
    }

    public static float armX(boolean isRightHand) {
        return isRightHand ? ARM_X : -ARM_X;
    }

    public static LHZoneHint armZone(boolean isRightHand) {
        return isRightHand ? LHZoneHint.ARM_RIGHT : LHZoneHint.ARM_LEFT;
    }

    public static LHZoneHint handZone(boolean isRightHand) {
        return isRightHand ? LHZoneHint.HAND_RIGHT : LHZoneHint.HAND_LEFT;
    }

    public static float shoulderX(boolean isRightHand) {
        return isRightHand ? SHOULDER_X : -SHOULDER_X;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
