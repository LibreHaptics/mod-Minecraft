package org.librehaptics.minecraft.vr;

/**
 * Per-tick snapshot of Vivecraft / QuestCraft OpenXR state.
 * Falls back gracefully to vanilla flatscreen orientation when Vivecraft is not installed or VR is inactive.
 */
public record VRContextSnapshot(
        boolean vrActive,
        float bodyYawRad,
        boolean reverseHands,
        boolean bowDrawing,
        float bowDrawPercent,
        boolean bowCharged,
        boolean climbMainLatched,
        boolean climbOffLatched,
        boolean backpackMainIn,
        boolean backpackOffIn,
        boolean rowing,
        float leftOarForce,
        float rightOarForce,
        boolean teleportAiming
) {
    public static VRContextSnapshot fallback(float vanillaYawDeg, boolean mainArmIsLeft) {
        return new VRContextSnapshot(
                false,
                (float) Math.toRadians(vanillaYawDeg),
                mainArmIsLeft,
                false, 0.0f, false,
                false, false,
                false, false,
                false, 0.0f, 0.0f,
                false
        );
    }

    /**
     * Resolves whether Vivecraft controller index (0 = main, 1 = offhand) corresponds to the physical Right hand.
     */
    public boolean isControllerRightHand(int controllerIndex) {
        boolean isMain = (controllerIndex == 0);
        return reverseHands ? !isMain : isMain;
    }

    /**
     * Resolves whether a Minecraft hand (main vs offhand) corresponds to the physical Right hand.
     */
    public boolean isMainHandRight() {
        return !reverseHands;
    }
}
