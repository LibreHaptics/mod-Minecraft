package org.librehaptics.minecraft;

import org.junit.jupiter.api.Test;
import org.librehaptics.minecraft.protocol.LHZoneHint;
import org.librehaptics.minecraft.spatial.TcsProjection;

import static org.junit.jupiter.api.Assertions.*;

class TcsProjectionTest {

    @Test
    void cardinalAndDiagonalDirectionsOnPureUnitCylinder() {
        float yawSouth = 0.0f; // Minecraft yaw 0 -> facing +Z (South), right = -X (West)

        // Front (+Z) -> (0, 0, +1)
        var front = TcsProjection.projectWorldDelta(0, 0, 4.0, yawSouth, true);
        assertEquals(LHZoneHint.TORSO, front.zoneHint());
        assertEquals(1.0f, front.z(), 1e-4f, "Hit from +Z while facing +Z must land on Front (+Z)");
        assertEquals(0.0f, front.x(), 1e-4f);

        // Back (-Z) -> (0, 0, -1)
        var back = TcsProjection.projectWorldDelta(0, 0, -4.0, yawSouth, true);
        assertEquals(-1.0f, back.z(), 1e-4f, "Hit from -Z while facing +Z must land on Back (-Z)");
        assertEquals(0.0f, back.x(), 1e-4f);

        // Pure Right (West = -X) -> (+1, 0, 0) without Z flattening
        var right = TcsProjection.projectWorldDelta(-4.0, 0, 0, yawSouth, true);
        assertEquals(1.0f, right.x(), 1e-4f, "Direct right hit must sit at ux=+1.0 on unit cylinder");
        assertEquals(0.0f, right.z(), 1e-4f, "Direct right hit must preserve uz=0.0 (no flat-vest Z snap)");

        // Pure Left (East = +X) -> (-1, 0, 0) without Z flattening
        var left = TcsProjection.projectWorldDelta(4.0, 0, 0, yawSouth, true);
        assertEquals(-1.0f, left.x(), 1e-4f, "Direct left hit must sit at ux=-1.0 on unit cylinder");
        assertEquals(0.0f, left.z(), 1e-4f, "Direct left hit must preserve uz=0.0");

        // 45-degree Front-Right diagonal -> (cos45, y, sin45) ≈ (0.7071, 0, 0.7071)
        var diag = TcsProjection.projectWorldDelta(-3.0, 0, 3.0, yawSouth, true);
        float invSqrt2 = (float) (1.0 / Math.sqrt(2.0));
        assertEquals(invSqrt2, diag.x(), 1e-3f, "45-deg diagonal must preserve pure unit cylinder X");
        assertEquals(invSqrt2, diag.z(), 1e-3f, "45-deg diagonal must preserve pure unit cylinder Z");
    }

    @Test
    void rotatedVrBodyFacingEastYawMinus90() {
        // Minecraft yaw = -90 deg -> facing East (+X), right = South (+Z)
        float yawEast = (float) Math.toRadians(-90.0);

        var front = TcsProjection.projectWorldDelta(3.0, 0, 0, yawEast, true);
        assertEquals(1.0f, front.z(), 1e-3f, "Facing East (+X), enemy at +X is in Front");
        assertEquals(0.0f, front.x(), 1e-3f);

        var right = TcsProjection.projectWorldDelta(0, 0, 3.0, yawEast, true);
        assertEquals(1.0f, right.x(), 1e-3f, "Facing East (+X), enemy at +Z (South) is on Right");
        assertEquals(0.0f, right.z(), 1e-3f);
    }

    @Test
    void headshotAndFeetZonesDetectedFromExactImpactHeight() {
        var head = TcsProjection.projectWorldDelta(0, 0.50, 2.0, 0.0f, true);
        assertEquals(LHZoneHint.HEAD, head.zoneHint());
        assertTrue(head.isHeadshot());
        assertEquals(TcsProjection.HEAD_Y, head.y(), 1e-4f);

        var feet = TcsProjection.projectWorldDelta(0, -0.80, 2.0, 0.0f, true);
        assertEquals(LHZoneHint.FEET, feet.zoneHint());
        assertEquals(TcsProjection.FEET_Y, feet.y(), 1e-4f);
    }

    @Test
    void vanillaHurtDirReconstructsDirectionalHitEvenWithRotatedVrBody() {
        // Vanilla player facing South (yRot=0), hurtDir=+90 deg -> attacker in South (+Z)
        // Suppose VR body is turned 90 deg right (facing West, bodyYaw=+90 deg):
        // Attacker in South (+Z) is now to the player's LEFT (-X)!
        float vrBodyYawWest = (float) Math.toRadians(90.0);
        var hit = TcsProjection.projectFromVanillaHurtDir(90.0f, 0.0f, vrBodyYawWest);
        assertEquals(-1.0f, hit.x(), 1e-3f, "Attacker in South when VR body faces West must map to Left (-X)");
        assertEquals(0.0f, hit.z(), 1e-3f);
    }
}
