package com.encantation.boat;

import net.minecraft.world.entity.vehicle.Boat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoatJumpPhysicsTest {

    @Test
    void calibratedBoatJumpReachesExact1Point5BlocksAtFullChargeAndScalesProportionally() {
        double g = BoatJumpPhysics.DEFAULT_BOAT_GRAVITY;

        double fullVy = BoatJumpPhysics.computeBoatJumpVelocity(1.0F);
        double fullApex = BoatJumpPhysics.simulateDiscreteBoatJumpApex(fullVy, g);
        assertEquals(1.50D, fullApex, 1.0E-5D, "Full-charge boat jump should peak at 1.50 blocks");

        double halfVy = BoatJumpPhysics.computeBoatJumpVelocity(0.5F);
        double halfApex = BoatJumpPhysics.simulateDiscreteBoatJumpApex(halfVy, g);
        assertEquals(0.75D, halfApex, 1.0E-5D, "Half-charge boat jump should peak at 0.75 blocks");

        double overheldVy = BoatJumpPhysics.computeBoatJumpVelocity(0.8F);
        double overheldApex = BoatJumpPhysics.simulateDiscreteBoatJumpApex(overheldVy, g);
        assertEquals(1.20D, overheldApex, 1.0E-5D, "Over-held 0.8-scale boat jump should peak at 1.20 blocks");

        assertEquals(0.0D, BoatJumpPhysics.computeBoatJumpVelocity(0.0F), 1.0E-9D);
        assertEquals(0.0D, BoatJumpPhysics.computeBoatJumpVelocity(-0.25F), 1.0E-9D);
        assertEquals(0.0D, BoatJumpPhysics.computeBoatJumpVelocity(Float.NaN), 1.0E-9D);

        double prevApex = 0.0D;
        for (int i = 1; i <= 10; i++) {
            float scale = i * 0.1F;
            double vy = BoatJumpPhysics.computeBoatJumpVelocity(scale);
            double apex = BoatJumpPhysics.simulateDiscreteBoatJumpApex(vy, g);
            assertEquals(1.50D * scale, apex, 1.0E-4D, "Jump apex should scale linearly with charge " + scale);
            assertTrue(apex > prevApex, "Jump apex must increase monotonically with charge scale");
            prevApex = apex;
        }
    }

    @Test
    void waterRestingBoatWithFullJumpClearsOneBlockAboveWaterShore() {
        // Full water block top is 8/9 = 0.8889; vanilla boat equilibrium draft is 0.65 * 0.5625 = 0.365625.
        double restingY = (8.0D / 9.0D) - (0.65D * 0.5625D);
        double fullApex = BoatJumpPhysics.simulateDiscreteBoatJumpApex(
                BoatJumpPhysics.computeBoatJumpVelocity(1.0F),
                BoatJumpPhysics.DEFAULT_BOAT_GRAVITY
        );
        // Bank block sitting 1 full block above the water block has its top at y = 2.0.
        assertTrue(restingY + fullApex > 2.0D,
                "Full-charge water jump should clear a 1-block-above-water shore, reached " + (restingY + fullApex));
    }

    @Test
    void onlyWaterSurfaceAndLandStatusesAllowJumping() {
        assertTrue(BoatJumpPhysics.canJumpFromStatus(Boat.Status.IN_WATER));
        assertTrue(BoatJumpPhysics.canJumpFromStatus(Boat.Status.ON_LAND));
        assertFalse(BoatJumpPhysics.canJumpFromStatus(Boat.Status.IN_AIR));
        assertFalse(BoatJumpPhysics.canJumpFromStatus(Boat.Status.UNDER_WATER));
        assertFalse(BoatJumpPhysics.canJumpFromStatus(Boat.Status.UNDER_FLOWING_WATER));
        assertFalse(BoatJumpPhysics.canJumpFromStatus(null));
    }
}
