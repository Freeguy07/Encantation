package com.encantation.boat;

import com.encantation.rail.MinecartMomentumPhysics;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoatAirPhysicsTest {
    @Test
    void ballisticTiltPitchesUpWhenAscendingAndDownWhenFallingAcrossAllCardinals() {
        double[][] cardinals = {
                {0.0D, 1.0D},   // South (+Z)
                {0.0D, -1.0D},  // North (-Z)
                {1.0D, 0.0D},   // East (+X)
                {-1.0D, 0.0D}   // West (-X)
        };
        for (double[] dir : cardinals) {
            double hx = dir[0];
            double hz = dir[1];

            Quaternionf qUp = BoatAirPhysics.computeBallisticTilt(new Vec3(hx * 0.4D, 0.4D, hz * 0.4D), 0.0F, new Quaternionf());
            Vector3f fwdUp = new Vector3f((float) hx, 0.0F, (float) hz).rotate(qUp);
            assertEquals(Math.sin(Math.toRadians(45.0D)), fwdUp.y, 1.0E-4D,
                    "Ascending boat should pitch +45 deg upward along movement direction");
            assertTrue(fwdUp.x * hx + fwdUp.z * hz > 0.70D, "Horizontal direction should remain aligned");

            Quaternionf qDown = BoatAirPhysics.computeBallisticTilt(new Vec3(hx * 0.4D, -0.4D, hz * 0.4D), 0.0F, new Quaternionf());
            Vector3f fwdDown = new Vector3f((float) hx, 0.0F, (float) hz).rotate(qDown);
            assertEquals(-Math.sin(Math.toRadians(45.0D)), fwdDown.y, 1.0E-4D,
                    "Falling boat should pitch -45 deg downward into movement direction");
            assertTrue(fwdDown.x * hx + fwdDown.z * hz > 0.70D, "Horizontal direction should remain aligned");
        }
    }

    @Test
    void ballisticTiltMatchesMinecartPitchMagnitudeAndClampsAt70Degrees() {
        Vec3 sampleVel = new Vec3(0.30D, -0.50D, 0.10D);
        Quaternionf boatTilt = BoatAirPhysics.computeBallisticTilt(sampleVel, 0.0F, new Quaternionf());
        Quaternionf cartRot = MinecartMomentumPhysics.computeBallisticOrientation(sampleVel, 0.0D, 1.0D, new Quaternionf());

        Vector3f boatUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(boatTilt);
        Vector3f cartUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(cartRot);
        assertEquals(cartUp.x, boatUp.x, 1.0E-4F);
        assertEquals(cartUp.y, boatUp.y, 1.0E-4F);
        assertEquals(cartUp.z, boatUp.z, 1.0E-4F);

        // Extreme downward dive clamps at 70 degrees.
        Quaternionf steepDive = BoatAirPhysics.computeBallisticTilt(new Vec3(0.05D, -3.0D, 0.0D), 0.0F, new Quaternionf());
        Vector3f diveFwd = new Vector3f(1.0F, 0.0F, 0.0F).rotate(steepDive);
        assertEquals(-Math.sin(Math.toRadians(70.0D)), diveFwd.y, 1.0E-4D);
    }

    @Test
    void purelyVerticalMovementFallsBackToBoatHeadingAndHandlesInvalidInputs() {
        // yRot = -90 deg faces East (+X) in Minecraft: (-sin(-90), cos(-90)) = (+1, 0).
        Quaternionf dropEast = BoatAirPhysics.computeBallisticTilt(new Vec3(0.0D, -0.6D, 0.0D), -90.0F, new Quaternionf());
        Vector3f eastNose = new Vector3f(1.0F, 0.0F, 0.0F).rotate(dropEast);
        assertTrue(eastNose.y < -0.90F, "Pure vertical drop facing East should pitch East nose downward");

        // Zero / non-finite velocity returns identity.
        assertTrue(BoatAirPhysics.isEffectivelyIdentity(
                BoatAirPhysics.computeBallisticTilt(Vec3.ZERO, 45.0F, new Quaternionf())
        ));
        assertTrue(BoatAirPhysics.isEffectivelyIdentity(
                BoatAirPhysics.computeBallisticTilt(new Vec3(Double.NaN, -1.0D, 0.0D), 0.0F, new Quaternionf())
        ));
        assertTrue(BoatAirPhysics.isEffectivelyIdentity(
                BoatAirPhysics.computeBallisticTilt(new Vec3(0.5D, 0.0D, 0.0D), 0.0F, new Quaternionf())
        ));
    }

    @Test
    void stepTiltQuaternionSlerpsInAirAndConvergesCleanlyToIdentityOnLanding() {
        Quaternionf curr = new Quaternionf();
        Quaternionf diveTarget = BoatAirPhysics.computeBallisticTilt(new Vec3(0.0D, -0.8D, 0.4D), 0.0F, new Quaternionf());

        for (int tick = 0; tick < 12; tick++) {
            BoatAirPhysics.stepTiltQuaternion(curr, diveTarget, true);
        }
        assertFalse(BoatAirPhysics.isEffectivelyIdentity(curr), "Airborne boat should build noticeable tilt");
        assertTrue(Math.abs(curr.dot(diveTarget)) > 0.99F, "Airborne slerp should converge toward ballistic target");

        for (int tick = 0; tick < 20; tick++) {
            BoatAirPhysics.stepTiltQuaternion(curr, null, false);
        }
        assertTrue(BoatAirPhysics.isEffectivelyIdentity(curr), "Grounded/floating boat should recover cleanly to identity");
        assertEquals(1.0F, curr.w, 1.0E-5F);
    }

    @Test
    void fallImpactThresholdsProtectSmallJumpsAndTriggerOnLargeDrops() {
        // Land threshold is 3.0 blocks: 1.5-block charged jump and <= 3.0 drops are safe.
        assertFalse(BoatAirPhysics.shouldTriggerFallImpact(0.0D, false));
        assertFalse(BoatAirPhysics.shouldTriggerFallImpact(BoatJumpPhysics.MAX_BOAT_JUMP_HEIGHT, false));
        assertFalse(BoatAirPhysics.shouldTriggerFallImpact(3.0D, false));
        assertTrue(BoatAirPhysics.shouldTriggerFallImpact(3.01D, false));
        assertTrue(BoatAirPhysics.shouldTriggerFallImpact(25.0D, false));

        // Water threshold is 8.0 blocks: moderate drops cushioned, great drops (> 8) damage the boat.
        assertFalse(BoatAirPhysics.shouldTriggerFallImpact(BoatJumpPhysics.MAX_BOAT_JUMP_HEIGHT, true));
        assertFalse(BoatAirPhysics.shouldTriggerFallImpact(5.0D, true));
        assertFalse(BoatAirPhysics.shouldTriggerFallImpact(8.0D, true));
        assertTrue(BoatAirPhysics.shouldTriggerFallImpact(8.01D, true));
        assertTrue(BoatAirPhysics.shouldTriggerFallImpact(40.0D, true));

        // Non-finite or negative heights never trigger impact.
        assertFalse(BoatAirPhysics.shouldTriggerFallImpact(-5.0D, false));
        assertFalse(BoatAirPhysics.shouldTriggerFallImpact(Double.NaN, true));
        assertFalse(BoatAirPhysics.shouldTriggerFallImpact(Double.POSITIVE_INFINITY, false));

        // Water status classification.
        assertTrue(BoatAirPhysics.isWaterStatus(Boat.Status.IN_WATER));
        assertTrue(BoatAirPhysics.isWaterStatus(Boat.Status.UNDER_WATER));
        assertTrue(BoatAirPhysics.isWaterStatus(Boat.Status.UNDER_FLOWING_WATER));
        assertFalse(BoatAirPhysics.isWaterStatus(Boat.Status.ON_LAND));
        assertFalse(BoatAirPhysics.isWaterStatus(Boat.Status.IN_AIR));
        assertFalse(BoatAirPhysics.isWaterStatus(null));

        // Bare-hand player hit amount = 1.0F (+10.0F damage in VehicleEntity.hurt).
        assertEquals(1.0F, BoatAirPhysics.IMPACT_HURT_AMOUNT, 1.0E-6F);
    }
}
