package org.librehaptics.minecraft.vr;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Defensive cached-reflection bridge to QuestCraft / Vivecraft ({@code ClientDataHolderVR} &amp; {@code VRState}).
 *
 * <p>Uses soft reflection so the mod:
 * <ul>
 *   <li>Requires zero compile-time dependency on Vivecraft / QuestCraft OpenXR jars,</li>
 *   <li>Survives internal Vivecraft updates across Minecraft 1.20.1–1.21.x without crashing,</li>
 *   <li>Automatically and safely falls back to PC Flat mode when Vivecraft is absent or toggled off.</li>
 * </ul>
 */
public final class VivecraftBridge {

    private final Consumer<String> logger;
    private boolean initialized;
    private boolean available;

    // VRState (optional modern Vivecraft VR active flag)
    private Field vrStateRunningField;

    // ClientDataHolderVR
    private Method getInstanceMethod;
    private Field completelyDisabledField;
    private Field vrSettingsField;
    private Field vrPlayerField;
    private Field bowTrackerField;
    private Field climbTrackerField;
    private Field backpackTrackerField;
    private Field rowTrackerField;
    private Field teleportTrackerField;

    // VRSettings
    private Field reverseHandsField;

    // VRPlayer & VRData
    private Method getVrDataWorldMethod;
    private Method getBodyYawRadMethod;

    // BowTracker
    private Field bowIsDrawingField;
    private Method bowGetDrawPercentMethod;
    private Method bowIsChargedMethod;

    // ClimbTracker
    private Method climbIsGrabbingControllerMethod;

    // BackpackTracker
    private Field backpackWasInField;

    // RowTracker
    private Method rowIsRowingMethod;
    private Field rowLeftOarField;
    private Field rowRightOarField;

    // TeleportTracker
    private Method teleportIsAimingMethod;

    public VivecraftBridge(Consumer<String> logger) {
        this.logger = logger != null ? logger : msg -> {};
    }

    public boolean isAvailable() {
        ensureInitialized();
        return available;
    }

    private void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            Class<?> dhClass = Class.forName("org.vivecraft.client_vr.ClientDataHolderVR");
            getInstanceMethod = dhClass.getMethod("getInstance");
            completelyDisabledField = findField(dhClass, "completelyDisabled");
            vrSettingsField = findField(dhClass, "vrSettings");
            vrPlayerField = findField(dhClass, "vrPlayer");
            bowTrackerField = findField(dhClass, "bowTracker");
            climbTrackerField = findField(dhClass, "climbTracker");
            backpackTrackerField = findField(dhClass, "backpackTracker");
            rowTrackerField = findField(dhClass, "rowTracker");
            teleportTrackerField = findField(dhClass, "teleportTracker");

            // Optional VRState.vrRunning (present in Vivecraft 1.20.1+ PCVR / QuestCraft)
            try {
                Class<?> vrStateClass = Class.forName("org.vivecraft.client_vr.VRState");
                vrStateRunningField = findField(vrStateClass, "vrRunning");
            } catch (Throwable ignored) {
                vrStateRunningField = null;
            }

            Class<?> vrSettingsClass = Class.forName("org.vivecraft.client_vr.settings.VRSettings");
            reverseHandsField = findField(vrSettingsClass, "reverseHands");

            Class<?> vrPlayerClass = Class.forName("org.vivecraft.client_vr.gameplay.VRPlayer");
            getVrDataWorldMethod = findMethod(vrPlayerClass, "getVRDataWorld");

            Class<?> vrDataClass = Class.forName("org.vivecraft.client_vr.VRData");
            getBodyYawRadMethod = findMethod(vrDataClass, "getBodyYawRad");

            Class<?> bowClass = findOptionalClass("org.vivecraft.client_vr.gameplay.trackers.BowTracker");
            if (bowClass != null) {
                bowIsDrawingField = findField(bowClass, "isDrawing");
                bowGetDrawPercentMethod = findMethod(bowClass, "getDrawPercent");
                bowIsChargedMethod = findMethod(bowClass, "isCharged");
            }

            Class<?> climbClass = findOptionalClass("org.vivecraft.client_vr.gameplay.trackers.ClimbTracker");
            if (climbClass != null) {
                climbIsGrabbingControllerMethod = findMethod(climbClass, "isGrabbingLadder", int.class);
            }

            Class<?> backpackClass = findOptionalClass("org.vivecraft.client_vr.gameplay.trackers.BackpackTracker");
            if (backpackClass != null) {
                backpackWasInField = findField(backpackClass, "wasIn");
            }

            Class<?> rowClass = findOptionalClass("org.vivecraft.client_vr.gameplay.trackers.RowTracker");
            if (rowClass != null) {
                rowIsRowingMethod = findMethod(rowClass, "isRowing");
                rowLeftOarField = findField(rowClass, "LOar");
                rowRightOarField = findField(rowClass, "ROar");
            }

            Class<?> tpClass = findOptionalClass("org.vivecraft.client_vr.gameplay.trackers.TeleportTracker");
            if (tpClass != null) {
                teleportIsAimingMethod = findMethod(tpClass, "isAiming");
            }

            available = true;
            logger.accept("Vivecraft OpenXR bridge initialized (QuestCraft / PCVR trackers active).");
        } catch (ClassNotFoundException ex) {
            available = false;
            logger.accept("Vivecraft not detected; running in standard PC Flat Minecraft client mode.");
        } catch (Throwable t) {
            available = false;
            logger.accept("Vivecraft reflection bridge degraded gracefully: " + t.getMessage());
        }
    }

    /**
     * Polls current Vivecraft VR pose &amp; trackers, falling back safely to vanilla orientation if unavailable.
     */
    public VRContextSnapshot poll(float vanillaYawDeg, boolean mainArmIsLeft) {
        ensureInitialized();
        if (!available) {
            return VRContextSnapshot.fallback(vanillaYawDeg, mainArmIsLeft);
        }

        try {
            if (vrStateRunningField != null && !Boolean.TRUE.equals(vrStateRunningField.get(null))) {
                return VRContextSnapshot.fallback(vanillaYawDeg, mainArmIsLeft);
            }

            Object dh = getInstanceMethod.invoke(null);
            if (dh == null) {
                return VRContextSnapshot.fallback(vanillaYawDeg, mainArmIsLeft);
            }

            if (completelyDisabledField != null && Boolean.TRUE.equals(completelyDisabledField.get(dh))) {
                return VRContextSnapshot.fallback(vanillaYawDeg, mainArmIsLeft);
            }

            Object vrPlayer = vrPlayerField != null ? vrPlayerField.get(dh) : null;
            Object vrData = (vrPlayer != null && getVrDataWorldMethod != null) ? getVrDataWorldMethod.invoke(vrPlayer) : null;
            if (vrData == null) {
                return VRContextSnapshot.fallback(vanillaYawDeg, mainArmIsLeft);
            }

            float bodyYawRad = (float) Math.toRadians(vanillaYawDeg);
            if (getBodyYawRadMethod != null) {
                Object yawObj = getBodyYawRadMethod.invoke(vrData);
                if (yawObj instanceof Float f && Float.isFinite(f)) {
                    bodyYawRad = f;
                }
            }

            boolean reverseHands = mainArmIsLeft;
            Object vrSettings = vrSettingsField != null ? vrSettingsField.get(dh) : null;
            if (vrSettings != null && reverseHandsField != null) {
                reverseHands = Boolean.TRUE.equals(reverseHandsField.get(vrSettings));
            }

            // BowTracker
            boolean bowDrawing = false;
            float bowDrawPct = 0.0f;
            boolean bowCharged = false;
            Object bowTracker = bowTrackerField != null ? bowTrackerField.get(dh) : null;
            if (bowTracker != null) {
                if (bowIsDrawingField != null) {
                    bowDrawing = Boolean.TRUE.equals(bowIsDrawingField.get(bowTracker));
                }
                if (bowDrawing && bowGetDrawPercentMethod != null) {
                    Object pct = bowGetDrawPercentMethod.invoke(bowTracker);
                    if (pct instanceof Float f && Float.isFinite(f)) {
                        bowDrawPct = Math.max(0.0f, Math.min(1.0f, f));
                    }
                }
                if (bowDrawing && bowIsChargedMethod != null) {
                    bowCharged = Boolean.TRUE.equals(bowIsChargedMethod.invoke(bowTracker));
                }
            }

            // ClimbTracker
            boolean climbMain = false;
            boolean climbOff = false;
            Object climbTracker = climbTrackerField != null ? climbTrackerField.get(dh) : null;
            if (climbTracker != null && climbIsGrabbingControllerMethod != null) {
                climbMain = Boolean.TRUE.equals(climbIsGrabbingControllerMethod.invoke(climbTracker, 0));
                climbOff = Boolean.TRUE.equals(climbIsGrabbingControllerMethod.invoke(climbTracker, 1));
            }

            // BackpackTracker
            boolean bpMain = false;
            boolean bpOff = false;
            Object bpTracker = backpackTrackerField != null ? backpackTrackerField.get(dh) : null;
            if (bpTracker != null && backpackWasInField != null) {
                Object arr = backpackWasInField.get(bpTracker);
                if (arr instanceof boolean[] flags && flags.length >= 2) {
                    bpMain = flags[0];
                    bpOff = flags[1];
                }
            }

            // RowTracker
            boolean rowing = false;
            float leftOar = 0.0f;
            float rightOar = 0.0f;
            Object rowTracker = rowTrackerField != null ? rowTrackerField.get(dh) : null;
            if (rowTracker != null && rowIsRowingMethod != null) {
                rowing = Boolean.TRUE.equals(rowIsRowingMethod.invoke(rowTracker));
                if (rowing) {
                    if (rowLeftOarField != null && rowLeftOarField.get(rowTracker) instanceof Float f) leftOar = f;
                    if (rowRightOarField != null && rowRightOarField.get(rowTracker) instanceof Float f) rightOar = f;
                }
            }

            // TeleportTracker
            boolean teleportAiming = false;
            Object tpTracker = teleportTrackerField != null ? teleportTrackerField.get(dh) : null;
            if (tpTracker != null && teleportIsAimingMethod != null) {
                teleportAiming = Boolean.TRUE.equals(teleportIsAimingMethod.invoke(tpTracker));
            }

            return new VRContextSnapshot(
                    true,
                    bodyYawRad,
                    reverseHands,
                    bowDrawing,
                    bowDrawPct,
                    bowCharged,
                    climbMain,
                    climbOff,
                    bpMain,
                    bpOff,
                    rowing,
                    leftOar,
                    rightOar,
                    teleportAiming
            );
        } catch (Throwable ignored) {
            return VRContextSnapshot.fallback(vanillaYawDeg, mainArmIsLeft);
        }
    }

    private static Class<?> findOptionalClass(String name) {
        try {
            return Class.forName(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Field findField(Class<?> cls, String name) {
        try {
            return cls.getField(name);
        } catch (NoSuchFieldException ignored) {
            try {
                Field f = cls.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (Throwable ignored2) {
                return null;
            }
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            return cls.getMethod(name, params);
        } catch (NoSuchMethodException ignored) {
            try {
                Method m = cls.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (Throwable ignored2) {
                return null;
            }
        }
    }
}
