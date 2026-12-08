package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecartMomentumPhysicsTest {

    @Test
    void poweredRailBoostCapsAt8BpsAndNeverSlowsFasterCarts() {
        double cap = MinecartMomentumPhysics.POWERED_RAIL_MAX_SPEED_LAND;
        assertEquals(0.40D, cap, 1.0E-9D);

        // From near-rest, repeated boosts accelerate up to 8 b/s and stop there.
        double speed = 0.05D;
        for (int i = 0; i < 30; i++) {
            speed = MinecartMomentumPhysics.applyPoweredRailBoost(speed, cap);
        }
        assertEquals(cap, speed, 1.0E-9D);

        // Carts already moving at 16 b/s (coal) or 32 b/s (lava) keep their full speed.
        assertEquals(0.80D, MinecartMomentumPhysics.applyPoweredRailBoost(0.80D, cap), 1.0E-9D);
        assertEquals(1.60D, MinecartMomentumPhysics.applyPoweredRailBoost(1.60D, cap), 1.0E-9D);
        assertEquals(-1.20D, MinecartMomentumPhysics.applyPoweredRailBoost(-1.20D, cap), 1.0E-9D);
    }

    @Test
    void playerPushCapsAt1BpsAndNeverSlowsFasterCarts() {
        double cap = MinecartMomentumPhysics.PLAYER_PUSH_MAX_SPEED_LAND;
        assertEquals(0.05D, cap, 1.0E-9D);

        double speed = 0.0D;
        for (int i = 0; i < 20; i++) {
            speed = MinecartMomentumPhysics.applyPlayerPushCap(speed, 1.0D, 0.015D, cap);
        }
        assertEquals(cap, speed, 1.0E-9D);

        // Pushing a cart already going 8 b/s or 16 b/s does not slow it down.
        assertEquals(0.40D, MinecartMomentumPhysics.applyPlayerPushCap(0.40D, 1.0D, 0.02D, cap), 1.0E-9D);
        assertEquals(0.80D, MinecartMomentumPhysics.applyPlayerPushCap(0.80D, 1.0D, 0.02D, cap), 1.0E-9D);
    }

    @Test
    void furnaceFuelTiersMatchLava32Coal16Other8Single8MinuteFuelAndRejectNonFuel() {
        int eightMinTicks = 8 * 60 * 20; // 9,600 ticks
        assertEquals(eightMinTicks, MinecartMomentumPhysics.FURNACE_SINGLE_FUEL_TICKS);

        // Lava bucket -> 32 b/s (1.6 b/t), 9,600 ticks (8 minutes)
        assertEquals(1.60D, MinecartMomentumPhysics.computeFuelSpeedCap(true, false, 20000), 1.0E-9D);
        assertEquals(eightMinTicks, MinecartMomentumPhysics.computeFuelTicks(true, false, 20000));

        // Coal / Charcoal -> 16 b/s (0.8 b/t), 9,600 ticks (8 minutes)
        assertEquals(0.80D, MinecartMomentumPhysics.computeFuelSpeedCap(false, true, 1600), 1.0E-9D);
        assertEquals(eightMinTicks, MinecartMomentumPhysics.computeFuelTicks(false, true, 1600));

        // Other burnable fuels (e.g. planks, blaze rod, stick) -> 8 b/s (0.4 b/t), 9,600 ticks (8 minutes)
        assertEquals(0.40D, MinecartMomentumPhysics.computeFuelSpeedCap(false, false, 300), 1.0E-9D);
        assertEquals(eightMinTicks, MinecartMomentumPhysics.computeFuelTicks(false, false, 300));
        assertEquals(eightMinTicks, MinecartMomentumPhysics.computeFuelTicks(false, false, 100));

        // Non-fuel item -> 0 (rejected)
        assertEquals(0.0D, MinecartMomentumPhysics.computeFuelSpeedCap(false, false, 0), 1.0E-9D);
        assertEquals(0, MinecartMomentumPhysics.computeFuelTicks(false, false, 0));

        // Only 1 fuel can be in a furnace minecart at a time
        assertTrue(MinecartMomentumPhysics.canAcceptFurnaceFuel(0, false));
        assertFalse(MinecartMomentumPhysics.canAcceptFurnaceFuel(1, true));
        assertFalse(MinecartMomentumPhysics.canAcceptFurnaceFuel(eightMinTicks, true));
        assertFalse(MinecartMomentumPhysics.canAcceptFurnaceFuel(0, true));

        // Furnace acceleration reaches each fuel tier cap without slowing faster downhill carts
        for (double tierCap : new double[]{
                MinecartMomentumPhysics.FURNACE_SPEED_OTHER,
                MinecartMomentumPhysics.FURNACE_SPEED_COAL,
                MinecartMomentumPhysics.FURNACE_SPEED_LAVA
        }) {
            double v = 0.0D;
            for (int tick = 0; tick < 200; tick++) {
                v = MinecartMomentumPhysics.applyFurnaceAccel(v, 1.0D, tierCap);
            }
            assertEquals(tierCap, v, 1.0E-9D);
            assertEquals(2.5D, MinecartMomentumPhysics.applyFurnaceAccel(2.5D, 1.0D, tierCap), 1.0E-9D);
        }
    }

    @Test
    void furnaceAccelerationRampsGraduallyOver2s4s8sAndUsesFueledRollingDrag() {
        // All minecarts use uniform 0.998 rail rolling drag whether empty, occupied, or fueled
        double railDrag = MinecartMomentumPhysics.railDragFor(false, true, false);
        assertEquals(0.998D, railDrag, 1.0E-9D);
        assertEquals(0.998D, MinecartMomentumPhysics.railDragFor(false, false, false), 1.0E-9D);
        assertEquals(0.998D, MinecartMomentumPhysics.railDragFor(true, false, false), 1.0E-9D);
        assertEquals(0.998D * 0.95D, MinecartMomentumPhysics.railDragFor(false, false, true), 1.0E-9D);
        assertEquals(0.998D * 0.95D, MinecartMomentumPhysics.railDragFor(true, false, true), 1.0E-9D);
        assertEquals(0.998D * 0.95D,
                MinecartMomentumPhysics.railDragFor(false, true, true), 1.0E-9D);

        // Even the slowest fuel tier overcomes 45-degree slope gravity (0.0078125) from rest
        assertTrue(MinecartMomentumPhysics.applyFurnaceAccel(0.0D, 1.0D, MinecartMomentumPhysics.FURNACE_SPEED_OTHER) > 0.008D);

        // Other fuel -> ~2 seconds (40 ticks) to 8 b/s (0.40 b/t)
        assertRampUpTiming(MinecartMomentumPhysics.FURNACE_SPEED_OTHER, 40, railDrag);
        // Coal / charcoal -> ~4 seconds (80 ticks) to 16 b/s (0.80 b/t)
        assertRampUpTiming(MinecartMomentumPhysics.FURNACE_SPEED_COAL, 80, railDrag);
        // Lava bucket -> ~8 seconds (160 ticks) to 32 b/s (1.60 b/t)
        assertRampUpTiming(MinecartMomentumPhysics.FURNACE_SPEED_LAVA, 160, railDrag);
    }

    private static void assertRampUpTiming(double tierCap, int expectedTicks, double drag) {
        double v = 0.0D;
        int reachedTick = -1;
        double halfWaySpeed = 0.0D;
        for (int tick = 1; tick <= expectedTicks + 20; tick++) {
            v = MinecartMomentumPhysics.applyFurnaceAccel(v, 1.0D, tierCap) * drag;
            if (tick == expectedTicks / 2) {
                halfWaySpeed = v;
            }
            if (reachedTick < 0 && v >= tierCap * 0.985D) {
                reachedTick = tick;
            }
        }
        assertTrue(halfWaySpeed > tierCap * 0.40D && halfWaySpeed < tierCap * 0.65D,
                "Expected smooth gradual ramp at halfway tick for cap=" + tierCap + ", got " + halfWaySpeed);
        assertTrue(reachedTick >= expectedTicks - 3 && reachedTick <= expectedTicks + 3,
                "Expected cap=" + tierCap + " to be reached in ~" + expectedTicks + " ticks, got " + reachedTick);
    }

    @Test
    void vanillaAscendingRampLaunchesAlong45DegreeVectorAndRejectsDownhill() {
        double speed = 0.80D; // 16 b/s
        double expectedComponent = speed / Math.sqrt(2.0D);

        TrackSegment eastSeg = TrackSegment.vanillaRail(BlockPos.ZERO, RailShape.ASCENDING_EAST);
        Vec3 east = eastSeg.evaluateAtDistance(eastSeg.arcLength()).forward().scale(speed);
        assertEquals(expectedComponent, east.x, 1.0E-6D);
        assertEquals(expectedComponent, east.y, 1.0E-6D);
        assertEquals(0.0D, east.z, 1.0E-6D);

        TrackSegment westSeg = TrackSegment.vanillaRail(BlockPos.ZERO, RailShape.ASCENDING_WEST);
        Vec3 west = westSeg.evaluateAtDistance(westSeg.arcLength()).forward().scale(speed);
        assertEquals(-expectedComponent, west.x, 1.0E-6D);
        assertEquals(expectedComponent, west.y, 1.0E-6D);

        TrackSegment northSeg = TrackSegment.vanillaRail(BlockPos.ZERO, RailShape.ASCENDING_NORTH);
        Vec3 north = northSeg.evaluateAtDistance(northSeg.arcLength()).forward().scale(speed);
        assertEquals(expectedComponent, north.y, 1.0E-6D);
        assertEquals(-expectedComponent, north.z, 1.0E-6D);

        TrackSegment southSeg = TrackSegment.vanillaRail(BlockPos.ZERO, RailShape.ASCENDING_SOUTH);
        Vec3 south = southSeg.evaluateAtDistance(southSeg.arcLength()).forward().scale(speed);
        assertEquals(expectedComponent, south.y, 1.0E-6D);
        assertEquals(expectedComponent, south.z, 1.0E-6D);

        // Going downhill off an ascending rail exits downward, NOT upward
        Vec3 downhillExit = eastSeg.evaluateAtDistance(0.0D).forward().scale(-speed);
        assertTrue(downhillExit.y < 0.0D);

        // Flat or curved rails have zero vertical launch component
        TrackSegment flatSeg = TrackSegment.vanillaRail(BlockPos.ZERO, RailShape.EAST_WEST);
        assertEquals(0.0D, flatSeg.evaluateAtDistance(flatSeg.arcLength()).forward().y, 1.0E-9D);
        TrackSegment curveSeg = TrackSegment.vanillaRail(BlockPos.ZERO, RailShape.SOUTH_EAST);
        assertEquals(0.0D, curveSeg.evaluateAtDistance(curveSeg.arcLength()).forward().y, 1.0E-9D);
    }

    @Test
    void ballisticJumpProducesGenuineParabolicRangeFor8And16And32Bps() {
        double range8 = simulateJumpDistance(0.40D);
        double range16 = simulateJumpDistance(0.80D);
        double range32 = simulateJumpDistance(1.60D);

        // True parabolic ranges (~3.5+ blocks at 8 b/s, ~13+ at 16 b/s, ~42+ at 32 b/s)
        assertTrue(range8 > 3.0D, "8 b/s ramp jump should clear at least 3 blocks, got " + range8);
        assertTrue(range16 > 12.0D, "16 b/s ramp jump should clear at least 12 blocks, got " + range16);
        assertTrue(range32 > 38.0D, "32 b/s ramp jump should clear at least 38 blocks, got " + range32);
        assertTrue(range16 > range8 * 3.0D);
        assertTrue(range32 > range16 * 2.5D);
    }

    private static double simulateJumpDistance(double launchSpeed) {
        TrackSegment ramp = TrackSegment.vanillaRail(BlockPos.ZERO, RailShape.ASCENDING_EAST);
        Vec3 launch = ramp.evaluateAtDistance(ramp.arcLength()).forward().scale(launchSpeed);
        double x = 0.0D;
        double y = 0.0D;
        double vx = launch.x;
        double vy = launch.y;
        for (int tick = 0; tick < 200; tick++) {
            x += vx;
            y += vy;
            vy = (vy - 0.04D) * MinecartMomentumPhysics.AIR_DRAG;
            vx *= MinecartMomentumPhysics.AIR_DRAG;
            if (tick > 0 && y <= 0.0D) {
                break;
            }
        }
        return x;
    }

    @Test
    void landingVelocityProjectionConvertsFallEnergyIntoSlopedRailMomentum() {
        // Falling forward (+X) and downward (-Y) onto an ASCENDING_WEST rail (which slopes down toward +X)
        Vec3 airVel = new Vec3(0.70D, -0.70D, 0.0D);
        TrackSegment landingRamp = TrackSegment.vanillaRail(BlockPos.ZERO, RailShape.ASCENDING_WEST);
        SplineCurve.Frame frame = landingRamp.evaluateAtDistance(landingRamp.arcLength() * 0.5D);
        double signedSpeed = airVel.dot(frame.forward());
        Vec3 railVel = frame.forward().scale(signedSpeed);
        // Tangent along downhill is (+1/sqrt2, -1/sqrt2, 0); |signedSpeed| = 1.4/sqrt2 = ~0.99 b/t (~19.8 b/s, uncapped!)
        assertTrue(Math.abs(signedSpeed) > 0.95D, "Downward momentum should convert into uncapped rail speed, got " + signedSpeed);
        assertTrue(railVel.x > 0.65D, "Projected rail velocity should continue forward (+X), got " + railVel);
        assertEquals(0.0D, railVel.z, 1.0E-9D);
    }

    @Test
    void findClosestPointOnCurveCatchesAirborneCartMidSpan() {
        RailPose start = new RailPose(new Vec3(0.5D, 0.0625D, 0.5D), new Vec3(1, 0, 0), new Vec3(0, 1, 0));
        RailPose end = new RailPose(new Vec3(8.5D, 0.0625D, 4.5D), new Vec3(1, 0, 0), new Vec3(0, 1, 0));
        SplineCurve curve = new SplineCurve(start, end, 4.0D, 4.0D);

        SplineCurve.Frame mid = curve.evaluateAtDistance(curve.arcLength() * 0.5D);
        Vec3 cartPos = mid.position().add(0.0D, 0.25D, 0.0D);
        MinecartMomentumPhysics.CurveProjection proj = MinecartMomentumPhysics.findClosestPointOnCurve(curve, cartPos);

        assertEquals(curve.arcLength() * 0.5D, proj.distance(), 0.08D);
        assertTrue(Math.sqrt(proj.distSq()) < MinecartMomentumPhysics.MID_SPAN_CATCH_RADIUS);
    }

    @Test
    void splineDetachmentHandlesUprightFastInvertedStalledCeilingWallRideAndVerticalClimb() {
        Vec3 upright = new Vec3(0, 1, 0);
        Vec3 ceilingUp = new Vec3(0, -1, 0);
        Vec3 wallUp = new Vec3(1, 0, 0);
        Vec3 horizFwd = new Vec3(0, 0, 1);
        Vec3 verticalFwd = new Vec3(0, 1, 0);

        // Upright track never detaches even at 0 speed
        assertFalse(MinecartMomentumPhysics.evaluateSplineDetachment(upright, horizFwd, 0.0D, 10).shouldDetach());

        // Fast inverted loop stays attached and resets stall counter
        var fastLoop = MinecartMomentumPhysics.evaluateSplineDetachment(ceilingUp, horizFwd, 0.30D, 2);
        assertFalse(fastLoop.shouldDetach());
        assertEquals(0, fastLoop.nextStallTicks());

        // Very slow inverted (< 0.04) detaches immediately
        assertTrue(MinecartMomentumPhysics.evaluateSplineDetachment(ceilingUp, horizFwd, 0.02D, 0).shouldDetach());

        // Marginally slow inverted (0.08 < 0.12) uses 3-tick grace before detaching
        var tick1 = MinecartMomentumPhysics.evaluateSplineDetachment(ceilingUp, horizFwd, 0.08D, 0);
        assertFalse(tick1.shouldDetach());
        assertEquals(1, tick1.nextStallTicks());
        var tick2 = MinecartMomentumPhysics.evaluateSplineDetachment(ceilingUp, horizFwd, 0.08D, tick1.nextStallTicks());
        assertFalse(tick2.shouldDetach());
        assertEquals(2, tick2.nextStallTicks());
        var tick3 = MinecartMomentumPhysics.evaluateSplineDetachment(ceilingUp, horizFwd, 0.08D, tick2.nextStallTicks());
        assertTrue(tick3.shouldDetach());

        // Sideways wall-ride stalls after grace ticks when below 0.10 b/t
        int stall = 0;
        boolean detached = false;
        for (int i = 0; i < MinecartMomentumPhysics.DETACH_GRACE_TICKS; i++) {
            var res = MinecartMomentumPhysics.evaluateSplineDetachment(wallUp, horizFwd, 0.05D, stall);
            detached = res.shouldDetach();
            stall = res.nextStallTicks();
        }
        assertTrue(detached);

        // Straight vertical climb on a wall does NOT detach (rolls back naturally under gravity)
        assertFalse(MinecartMomentumPhysics.evaluateSplineDetachment(wallUp, verticalFwd, 0.01D, 10).shouldDetach());
    }

    @Test
    void sharpVanillaCornersDerailAbove8Point5BpsExceptDiagonalStaircases() {
        // 8 b/s (0.40 b/t) is completely safe on sharp corners
        assertFalse(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.EAST_WEST, RailShape.SOUTH_WEST, 0.40D));
        assertFalse(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.EAST_WEST, RailShape.SOUTH_WEST, 0.425D));

        // > 8.5 b/s derails off sharp 90-degree corners
        assertTrue(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.EAST_WEST, RailShape.SOUTH_WEST, 0.45D));
        assertTrue(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.NORTH_SOUTH, RailShape.NORTH_EAST, 0.80D));
        assertTrue(MinecartMomentumPhysics.shouldDerailVanillaCorner(null, RailShape.SOUTH_EAST, 1.60D));

        // Complementary vanilla diagonal staircases never derail even at 32 b/s
        assertFalse(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.SOUTH_WEST, RailShape.NORTH_EAST, 1.60D));
        assertFalse(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.NORTH_EAST, RailShape.SOUTH_WEST, 1.60D));
        assertFalse(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.SOUTH_EAST, RailShape.NORTH_WEST, 1.60D));
        assertFalse(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.NORTH_WEST, RailShape.SOUTH_EAST, 1.60D));

        // Straight and ascending rails never derail
        assertFalse(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.EAST_WEST, RailShape.EAST_WEST, 1.60D));
        assertFalse(MinecartMomentumPhysics.shouldDerailVanillaCorner(RailShape.EAST_WEST, RailShape.ASCENDING_EAST, 1.60D));
    }

    @Test
    void ballisticOrientationPitchesNoseUpAndDownAcrossAllHeadings() {
        double[][] headings = {
                {1.0D, 0.0D},    // East
                {-1.0D, 0.0D},   // West
                {0.0D, 1.0D},    // South
                {0.0D, -1.0D},   // North
                {0.7071D, 0.7071D},
                {-0.7071D, 0.7071D}
        };
        double pitchRad = Math.toRadians(45.0D);

        for (double[] h : headings) {
            double len = Math.hypot(h[0], h[1]);
            double hx = h[0] / len;
            double hz = h[1] / len;

            Quaternionf qUp = MinecartMomentumPhysics.computeBallisticOrientation(
                    new Vec3(hx, 1.0D, hz), hx, hz, new Quaternionf()
            );
            Vector3f fwdUp = new Vector3f(0.0F, 0.0F, 1.0F).rotate(qUp);
            Vector3f upUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(qUp);
            assertEquals(Math.sin(pitchRad), fwdUp.y, 1.0E-4D);
            assertEquals(Math.cos(pitchRad), Math.hypot(fwdUp.x, fwdUp.z), 1.0E-4D);
            assertTrue(upUp.y > 0.5F, "Cart local up should stay upright while climbing");

            Quaternionf qDown = MinecartMomentumPhysics.computeBallisticOrientation(
                    new Vec3(hx, -1.0D, hz), hx, hz, new Quaternionf()
            );
            Vector3f fwdDown = new Vector3f(0.0F, 0.0F, 1.0F).rotate(qDown);
            Vector3f upDown = new Vector3f(0.0F, 1.0F, 0.0F).rotate(qDown);
            assertEquals(-Math.sin(pitchRad), fwdDown.y, 1.0E-4D);
            assertEquals(Math.cos(pitchRad), Math.hypot(fwdDown.x, fwdDown.z), 1.0E-4D);
            assertTrue(upDown.y > 0.5F, "Cart local up should stay upright while diving");
        }
    }

    @Test
    void elevationEnergyConservesMechanicalEnergyWithoutExponentialRunaway() {
        double safeMax = MinecartMomentumPhysics.MAX_SAFE_SPEED_LAND;

        // Dropping 20 blocks in 1-block steps yields v = sqrt(v0^2 + 2 * g * 20)
        double v = 0.10D;
        for (int i = 0; i < 20; i++) {
            v = MinecartMomentumPhysics.applyElevationEnergy(v, 1.0D, safeMax, false);
        }
        double expected = Math.sqrt(0.10D * 0.10D + 2.0D * MinecartMomentumPhysics.RAIL_GRAVITY_LAND * 20.0D);
        assertEquals(expected, v, 1.0E-9D);

        // Climbing back up the same 20 blocks returns to the exact starting speed
        for (int i = 0; i < 20; i++) {
            v = MinecartMomentumPhysics.applyElevationEnergy(v, -1.0D, safeMax, false);
        }
        assertEquals(0.10D, v, 1.0E-9D);

        // Climbing past available kinetic energy stalls cleanly at 0.0
        assertEquals(0.0D, MinecartMomentumPhysics.applyElevationEnergy(0.20D, -5.0D, safeMax, false), 1.0E-9D);

        // Negative signed speed preserves sign when accelerating downhill or slowing uphill
        double negDown = MinecartMomentumPhysics.applyElevationEnergy(-0.40D, 2.0D, safeMax, false);
        assertTrue(negDown < -0.40D);
        assertEquals(-Math.sqrt(0.40D * 0.40D + 2.0D * MinecartMomentumPhysics.RAIL_GRAVITY_LAND * 2.0D), negDown, 1.0E-9D);
    }

    @Test
    void tieredFurnaceFuelBurnsHighestTierFirstWithoutCheapFuelExploit() {
        // Lava + sticks runs at 32 b/s only while lava ticks remain, then drops cleanly to 8 b/s
        assertEquals(MinecartMomentumPhysics.FURNACE_SPEED_LAVA,
                MinecartMomentumPhysics.resolveActiveFuelTierSpeed(10, 0, 5000), 1.0E-9D);
        assertEquals(MinecartMomentumPhysics.FURNACE_SPEED_OTHER,
                MinecartMomentumPhysics.resolveActiveFuelTierSpeed(0, 0, 5000), 1.0E-9D);

        // Lava -> Coal -> Other -> Empty progression
        assertEquals(MinecartMomentumPhysics.FURNACE_SPEED_LAVA,
                MinecartMomentumPhysics.resolveActiveFuelTierSpeed(1, 100, 100), 1.0E-9D);
        assertEquals(MinecartMomentumPhysics.FURNACE_SPEED_COAL,
                MinecartMomentumPhysics.resolveActiveFuelTierSpeed(0, 100, 100), 1.0E-9D);
        assertEquals(MinecartMomentumPhysics.FURNACE_SPEED_OTHER,
                MinecartMomentumPhysics.resolveActiveFuelTierSpeed(0, 0, 100), 1.0E-9D);
        assertEquals(0.0D,
                MinecartMomentumPhysics.resolveActiveFuelTierSpeed(0, 0, 0), 1.0E-9D);
    }

    @Test
    void vanillaRailCatchHeightPreventsAirborneVacuumAndSupportsAscendingRamps() {
        // Cart right on flat rail at y=64 -> caught
        assertTrue(MinecartMomentumPhysics.isVanillaRailWithinCatchHeight(64.0625D, 64, false, true));
        assertTrue(MinecartMomentumPhysics.isVanillaRailWithinCatchHeight(64.55D, 64, false, true));

        // Airborne cart jumping 0.9 or 1.5 blocks above a flat rail at y=64 -> NOT vacuumed down
        assertFalse(MinecartMomentumPhysics.isVanillaRailWithinCatchHeight(64.90D, 64, false, true));
        assertFalse(MinecartMomentumPhysics.isVanillaRailWithinCatchHeight(65.50D, 64, false, true));

        // Ascending rail at y=64 reaches y=65.0625 -> caught up to 1.25 above railY, rejected above
        assertTrue(MinecartMomentumPhysics.isVanillaRailWithinCatchHeight(65.0625D, 64, true, true));
        assertTrue(MinecartMomentumPhysics.isVanillaRailWithinCatchHeight(65.20D, 64, true, false));
        assertFalse(MinecartMomentumPhysics.isVanillaRailWithinCatchHeight(65.60D, 64, true, true));
    }

    @Test
    void clearExitPositionClearsCeilingAndMatchesVisualCenterAcrossAllNormals() {
        // Floor rail: zero shift
        Vec3 floorRaw = new Vec3(10.5D, 64.0625D, 0.5D);
        Vec3 floorClear = MinecartMomentumPhysics.computeClearExitPositionMath(floorRaw, new Vec3(0.0D, 1.0D, 0.0D));
        assertEquals(floorRaw.x, floorClear.x, 1.0E-9D);
        assertEquals(floorRaw.y, floorClear.y, 1.0E-9D);
        assertEquals(floorRaw.z, floorClear.z, 1.0E-9D);

        // Ceiling rail at y + 0.9375: shifted -0.70 Y so upright AABB [y+0.2375, y+0.9375] is 100% below ceiling y+1
        Vec3 ceilRaw = new Vec3(10.5D, 64.9375D, 0.5D);
        Vec3 ceilUp = new Vec3(0.0D, -1.0D, 0.0D);
        Vec3 ceilClear = MinecartMomentumPhysics.computeClearExitPositionMath(ceilRaw, ceilUp);
        assertEquals(ceilRaw.x, ceilClear.x, 1.0E-9D);
        assertEquals(64.2375D, ceilClear.y, 1.0E-9D);
        assertTrue(ceilClear.y + 0.70D <= 65.0D, "Upright cart AABB top must stay completely clear of solid ceiling block y+1");

        // Wall rail: visual center matches rawExitPos + exitUp * 0.35 == clearPos + (0, 0.35, 0)
        Vec3 wallRaw = new Vec3(10.0625D, 64.5D, 0.5D);
        Vec3 wallUp = new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 wallClear = MinecartMomentumPhysics.computeClearExitPositionMath(wallRaw, wallUp);
        Vec3 onTrackCenter = wallRaw.add(wallUp.scale(MinecartMomentumPhysics.CART_HALF_HEIGHT));
        Vec3 airborneCenter = wallClear.add(0.0D, MinecartMomentumPhysics.CART_HALF_HEIGHT, 0.0D);
        assertEquals(onTrackCenter.x, airborneCenter.x, 1.0E-9D);
        assertEquals(onTrackCenter.y, airborneCenter.y, 1.0E-9D);
        assertEquals(onTrackCenter.z, airborneCenter.z, 1.0E-9D);
    }

    @Test
    void ceilingLightProbeSamplesOpenAirInsteadOfSolidCeilingBlock() {
        Vec3 ceilCartPos = new Vec3(4.5D, 64.9375D, 4.5D);
        Vec3 ceilUp = new Vec3(0.0D, -1.0D, 0.0D);
        Vec3 probe = MinecartMomentumPhysics.computeLightProbePoint(
                ceilCartPos, ceilUp, MinecartMomentumPhysics.CART_HALF_HEIGHT
        );
        // Probe lands at y = 64.5875 inside air block y=64 (NOT solid ceiling block y=65!)
        assertEquals(64.5875D, probe.y, 1.0E-9D);
        assertEquals(64, (int) Math.floor(probe.y));
    }

    @Test
    void centerPivotedExitEyeMatchesOnTrackEyeAtStartAndVanillaAtEnd() {
        Vec3 ceilRaw = new Vec3(0.5D, 64.9375D, 0.5D);
        Vec3 ceilUp = new Vec3(0.0D, -1.0D, 0.0D);
        Vec3 ceilClear = MinecartMomentumPhysics.computeClearExitPositionMath(ceilRaw, ceilUp);
        double localEyeY = 1.45D;

        // 180-degree inverted tilt quaternion around Z (maps +Y to -Y)
        Quaternionf invertedTilt = new Quaternionf().rotationZ((float) Math.PI);
        org.joml.Vector3d onTrackOffset = new org.joml.Vector3d(0.0D, localEyeY, 0.0D);
        invertedTilt.transform(onTrackOffset);
        Vec3 onTrackEye = ceilRaw.add(onTrackOffset.x, onTrackOffset.y, onTrackOffset.z);

        // At t=0 (invertedTilt): center-pivoted eye around ceilClear equals onTrackEye to 0.000!
        Vec3 exitEyeT0 = MinecartMomentumPhysics.computeCenterPivotedEyePosition(ceilClear, localEyeY, invertedTilt);
        assertEquals(onTrackEye.x, exitEyeT0.x, 1.0E-5D);
        assertEquals(onTrackEye.y, exitEyeT0.y, 1.0E-5D);
        assertEquals(onTrackEye.z, exitEyeT0.z, 1.0E-5D);

        // At t=1 (identity): center-pivoted eye equals exact upright vanilla eye ceilClear + (0, localEyeY, 0)
        Vec3 exitEyeT1 = MinecartMomentumPhysics.computeCenterPivotedEyePosition(ceilClear, localEyeY, new Quaternionf());
        assertEquals(ceilClear.x, exitEyeT1.x, 1.0E-5D);
        assertEquals(ceilClear.y + localEyeY, exitEyeT1.y, 1.0E-5D);
        assertEquals(ceilClear.z, exitEyeT1.z, 1.0E-5D);
    }

    @Test
    void ballisticOrientationAlignsForwardWith3DFlightVelocity() {
        Vec3 upwardLaunch = new Vec3(0.5D, 0.5D, 0.0D);
        Quaternionf q = MinecartMomentumPhysics.computeBallisticOrientation(upwardLaunch, 1.0D, 0.0D, new Quaternionf());
        Vector3f fwd = new Vector3f(0.0F, 0.0F, 1.0F).rotate(q);
        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F).rotate(q);

        assertEquals(Math.sqrt(0.5D), fwd.x, 1.0E-4D);
        assertEquals(Math.sqrt(0.5D), fwd.y, 1.0E-4D);
        assertEquals(0.0D, fwd.z, 1.0E-4D);
        assertTrue(up.y > 0.5F, "Ballistic up vector should stay upright on 45-deg launch");
        assertEquals(0.0F, fwd.dot(up), 1.0E-4F);
    }

    @Test
    void cartCollisionTransfersMomentumCleanlyForRearEndHeadOnAndSpeedCap() {
        double maxLand = MinecartMomentumPhysics.MAX_SAFE_SPEED_LAND;

        // 80 b/s (4.0 b/t) rear-end into stationary cart: target launches forward, pusher slows, momentum conserved
        MinecartMomentumPhysics.CartCollisionResult rearEnd = MinecartMomentumPhysics.resolveCartCollision(
                4.0D, 0.0D, false, false, 0.0D, maxLand, maxLand
        );
        assertTrue(rearEnd.targetSpeed() > 3.5D, "Target should receive strong forward impulse, got " + rearEnd.targetSpeed());
        assertTrue(rearEnd.pusherSpeed() < 0.5D, "Pusher should slow sharply on impact, got " + rearEnd.pusherSpeed());
        assertTrue(rearEnd.pusherSpeed() <= rearEnd.targetSpeed(), "Pusher must never exceed target after impact");
        assertEquals(4.0D, rearEnd.pusherSpeed() + rearEnd.targetSpeed(), 1.0E-9D);

        // 80 b/s head-on collision: symmetric rebound, never passes through
        MinecartMomentumPhysics.CartCollisionResult headOn = MinecartMomentumPhysics.resolveCartCollision(
                4.0D, -4.0D, false, false, 0.0D, maxLand, maxLand
        );
        assertEquals(-3.4D, headOn.pusherSpeed(), 1.0E-9D);
        assertEquals(3.4D, headOn.targetSpeed(), 1.0E-9D);
        assertTrue(headOn.pusherSpeed() <= headOn.targetSpeed());

        // Faster cart catching slower cart transfers momentum and preserves ordering
        MinecartMomentumPhysics.CartCollisionResult overtake = MinecartMomentumPhysics.resolveCartCollision(
                1.6D, 0.4D, false, false, 0.0D, maxLand, maxLand
        );
        assertTrue(overtake.targetSpeed() > overtake.pusherSpeed());
        assertEquals(2.0D, overtake.pusherSpeed() + overtake.targetSpeed(), 1.0E-9D);

        // Target with lower cap (e.g., water) clamps pusher to target cap so pusher never clips through
        double maxWater = MinecartMomentumPhysics.MAX_SAFE_SPEED_WATER;
        MinecartMomentumPhysics.CartCollisionResult capped = MinecartMomentumPhysics.resolveCartCollision(
                4.0D, 0.0D, false, false, 0.0D, maxLand, maxWater
        );
        assertTrue(capped.targetSpeed() <= maxWater + 1.0E-9D);
        assertTrue(capped.pusherSpeed() <= capped.targetSpeed() + 1.0E-9D);
    }

    @Test
    void fueledFurnaceCollisionCouplesSmoothlyAndRamsHeavy() {
        double maxLand = MinecartMomentumPhysics.MAX_SAFE_SPEED_LAND;
        double lavaCap = MinecartMomentumPhysics.FURNACE_SPEED_LAVA;

        // Coupled lava furnace locomotive pushing an empty cart slowed by drag: smooth push up to cap
        MinecartMomentumPhysics.CartCollisionResult coupled = MinecartMomentumPhysics.resolveCartCollision(
                1.595D, 1.536D, true, false, lavaCap, maxLand, maxLand
        );
        assertEquals(lavaCap, coupled.targetSpeed(), 1.0E-9D);
        assertEquals(1.595D, coupled.pusherSpeed(), 1.0E-9D);
        assertTrue(coupled.pusherSpeed() <= coupled.targetSpeed());

        // High-speed ramming by heavier fueled furnace transfers more momentum while keeping pusher <= target
        MinecartMomentumPhysics.CartCollisionResult ram = MinecartMomentumPhysics.resolveCartCollision(
                1.60D, 0.0D, true, false, lavaCap, maxLand, maxLand
        );
        assertTrue(ram.targetSpeed() > 1.30D);
        assertTrue(ram.pusherSpeed() > 0.70D);
        assertTrue(ram.pusherSpeed() <= ram.targetSpeed());
    }

    @Test
    void cartContactBlockingRespectsParallelTracksOverpassesAndDirection() {
        Vec3 dir = new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 prev = new Vec3(0.0D, 0.35D, 0.5D);
        Vec3 cand = new Vec3(0.20D, 0.35D, 0.5D);

        // Same-track cart right ahead within spacing -> blocked
        assertTrue(MinecartMomentumPhysics.isCartContactBlocking(prev, cand, dir, new Vec3(1.10D, 0.35D, 0.5D)));
        // Exact overlap -> blocked
        assertTrue(MinecartMomentumPhysics.isCartContactBlocking(prev, cand, dir, cand));
        // Farther ahead than contact spacing -> not blocked
        assertFalse(MinecartMomentumPhysics.isCartContactBlocking(prev, cand, dir, new Vec3(1.40D, 0.35D, 0.5D)));
        // Adjacent parallel track 1 block sideways -> NOT blocked
        assertFalse(MinecartMomentumPhysics.isCartContactBlocking(prev, cand, dir, new Vec3(0.80D, 0.35D, 1.5D)));
        // Vertical overpass 1 block above -> NOT blocked
        assertFalse(MinecartMomentumPhysics.isCartContactBlocking(prev, cand, dir, new Vec3(0.80D, 1.35D, 0.5D)));
        // Cart strictly behind moving away -> NOT blocked
        assertFalse(MinecartMomentumPhysics.isCartContactBlocking(prev, cand, dir, new Vec3(-0.30D, 0.35D, 0.5D)));
    }

    @Test
    void sweptSubstepSimulationPreventsHighSpeedTunnelingAndClipping() {
        double maxLand = MinecartMomentumPhysics.MAX_SAFE_SPEED_LAND;

        // 1. Rear-end at 80 b/s (4.0 b/t) into stationary cart
        double[] rearResult = simulateTwoTrackCarts(0.0D, 4.0D, 3.0D, 0.0D, false, 0.0D, maxLand, 20);
        assertTrue(rearResult[0] >= MinecartMomentumPhysics.CART_CONTACT_SPACING - 0.15D,
                "80 b/s rear-end must never clip or pass through target; minGap=" + rearResult[0]);
        assertTrue(rearResult[2] > 2.5D,
                "Stationary target should be launched forward at high speed; vB=" + rearResult[2]);

        // 2. Head-on at 80 b/s (+4.0 vs -4.0)
        double[] headOnResult = simulateTwoTrackCarts(0.0D, 4.0D, 3.0D, -4.0D, false, 0.0D, maxLand, 20);
        assertTrue(headOnResult[0] >= MinecartMomentumPhysics.CART_CONTACT_SPACING - 0.15D,
                "80 b/s head-on must never tunnel past each other; minGap=" + headOnResult[0]);
        assertTrue(headOnResult[1] < -1.0D && headOnResult[2] > 1.0D,
                "Head-on carts should rebound in opposite directions; vA=" + headOnResult[1] + ", vB=" + headOnResult[2]);

        // 3. Coupled fueled lava furnace pushing an empty cart from rest over 180 ticks
        double[] trainResult = simulateTwoTrackCarts(
                0.0D, 0.0D, 1.05D, 0.0D, true, MinecartMomentumPhysics.FURNACE_SPEED_LAVA, maxLand, 180
        );
        assertTrue(trainResult[0] >= MinecartMomentumPhysics.CART_CONTACT_SPACING - 0.15D,
                "Coupled furnace train must not clip into pushed cart; minGap=" + trainResult[0]);
        assertTrue(trainResult[1] > 1.50D && trainResult[2] > 1.50D,
                "Lava furnace should accelerate empty cart smoothly past 30 b/s; vA=" + trainResult[1] + ", vB=" + trainResult[2]);
    }

    /**
     * Simulates two carts on a straight +X rail using the same swept substep size and collision
     * resolver as {@link MinecartEngine}, returning {@code {minGap, finalVA, finalVB}}.
     */
    private static double[] simulateTwoTrackCarts(
            double xA, double vA, double xB, double vB,
            boolean aIsFueledFurnace, double aFuelCap, double maxSpeed, int ticks
    ) {
        double minGap = xB - xA;
        Vec3 posX = new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 negX = new Vec3(-1.0D, 0.0D, 0.0D);

        for (int t = 0; t < ticks; t++) {
            // Advance front cart B first when moving away (mirrors server front-to-back cascade)
            if (aIsFueledFurnace) {
                vA = MinecartMomentumPhysics.applyFurnaceAccel(vA, 1.0D, aFuelCap);
            }
            vA *= MinecartMomentumPhysics.railDragFor(true, aIsFueledFurnace, false);
            vB *= MinecartMomentumPhysics.railDragFor(false, false, false);

            boolean bFirst = vB > 0.02D;
            for (int turn = 0; turn < 2; turn++) {
                boolean moveA = (turn == 0) ? !bFirst : bFirst;
                double pos = moveA ? xA : xB;
                double vel = moveA ? vA : vB;
                double otherPos = moveA ? xB : xA;
                double otherVel = moveA ? vB : vA;
                double remaining = Math.abs(vel);
                double sign = vel >= 0.0D ? 1.0D : -1.0D;
                Vec3 dir = sign > 0.0D ? posX : negX;

                while (remaining > 1.0E-6D) {
                    double step = Math.min(MinecartMomentumPhysics.CART_TRACK_SUBSTEP_MAX, remaining);
                    double cand = pos + sign * step;
                    Vec3 curC = new Vec3(pos, 0.35D, 0.5D);
                    Vec3 candC = new Vec3(cand, 0.35D, 0.5D);
                    Vec3 otherC = new Vec3(otherPos, 0.35D, 0.5D);

                    if (MinecartMomentumPhysics.isCartContactBlocking(curC, candC, dir, otherC)) {
                        if (step > 0.06D) {
                            double halfCand = pos + sign * (step * 0.5D);
                            if (!MinecartMomentumPhysics.isCartContactBlocking(curC, new Vec3(halfCand, 0.35D, 0.5D), dir, otherC)) {
                                pos = halfCand;
                            }
                        }
                        MinecartMomentumPhysics.CartCollisionResult res = MinecartMomentumPhysics.resolveCartCollision(
                                Math.abs(vel), otherVel * sign,
                                moveA && aIsFueledFurnace, !moveA && aIsFueledFurnace,
                                aFuelCap, maxSpeed, maxSpeed
                        );
                        vel = sign * res.pusherSpeed();
                        otherVel = sign * res.targetSpeed();
                        break;
                    }
                    pos = cand;
                    remaining -= step;
                }

                if (moveA) {
                    xA = pos;
                    vA = vel;
                    vB = otherVel;
                } else {
                    xB = pos;
                    vB = vel;
                    vA = otherVel;
                }
                minGap = Math.min(minGap, xB - xA);
            }
        }
        return new double[]{minGap, vA, vB};
    }

    @Test
    void bumperStopDistanceKeepsCartHitboxFlushAgainstBlockFaceOnFlatAndDescendingRails() {
        double halfWidth = 0.49D;

        // 1-block flat rail (EAST_WEST / SINGLE_ANCHOR, endpoint on block boundary +0.5 from center):
        // Forward stop at 0.51 -> front face at 0.51 + 0.49 = 1.00 (flush, zero penetration into block x >= 1.0)
        double flatFwd = MinecartMomentumPhysics.computeBumperStopDistance(1.0D, true, 0.5D, halfWidth, 1.0D);
        assertEquals(0.51D, flatFwd, 1.0E-9D);

        // Backward stop at 0.49 -> rear face at 0.49 - 0.49 = 0.00 (flush against block x <= 0.0)
        double flatBack = MinecartMomentumPhysics.computeBumperStopDistance(1.0D, false, 0.5D, halfWidth, 1.0D);
        assertEquals(0.49D, flatBack, 1.0E-9D);

        // 45-degree descending rail (ASCENDING_EAST exited backward toward x = 0, arcLength = sqrt(2)):
        // Stops at s = 0.49 * sqrt(2), which evaluates to world x = 0.49 (flush against block x <= 0.0)
        TrackSegment slope = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.ASCENDING_EAST);
        double slopeBack = MinecartMomentumPhysics.computeBumperStopDistance(
                slope.arcLength(), false, 0.5D, halfWidth, 1.0D / Math.sqrt(2.0D)
        );
        SplineCurve.Frame stoppedOnSlope = slope.evaluateAtDistance(slopeBack);
        assertEquals(0.49D, stoppedOnSlope.position().x, 1.0E-6D);

        // Short quarter-circle curved rail (arcLength = pi/4 ~ 0.7854) caps cleanly at midpoint
        double curveFwd = MinecartMomentumPhysics.computeBumperStopDistance(
                TrackSegment.CURVE_ARC_LENGTH, true, 0.5D, halfWidth, 1.0D
        );
        assertEquals(TrackSegment.CURVE_ARC_LENGTH * 0.5D, curveFwd, 1.0E-9D);

        // Legacy center-anchored spline (endpoint at block center, proj = 0.0) stops 0.05 before endpoint
        double legacyFwd = MinecartMomentumPhysics.computeBumperStopDistance(5.0D, true, 0.0D, halfWidth, 1.0D);
        assertEquals(4.95D, legacyFwd, 1.0E-9D);
    }

    @Test
    void safeCellInteriorOriginFitsStrictlyInsideRailCellWithoutTouchingNeighborBlocks() {
        BlockPos cell = new BlockPos(10, 64, -4);
        double halfW = 0.49D;
        double height = 0.70D;

        Vec3[] normals = new Vec3[]{
                new Vec3(0.0D, 1.0D, 0.0D),                       // Floor
                new Vec3(0.0D, -1.0D, 0.0D),                      // Ceiling
                new Vec3(1.0D, 0.0D, 0.0D),                       // Wall
                new Vec3(-1.0D, 1.0D, 0.0D).normalize()           // 45-deg slope
        };

        for (Vec3 up : normals) {
            Vec3 origin = MinecartMomentumPhysics.computeSafeCellInteriorOrigin(cell, up, height);
            assertTrue(origin.x - halfW > cell.getX() + 1.0E-4D, "minX must clear west neighbor");
            assertTrue(origin.x + halfW < cell.getX() + 1.0D - 1.0E-4D, "maxX must clear east neighbor");
            assertTrue(origin.y > cell.getY() + 1.0E-4D, "minY must clear floor neighbor");
            assertTrue(origin.y + height < cell.getY() + 1.0D - 1.0E-4D, "maxY must clear ceiling neighbor");
            assertTrue(origin.z - halfW > cell.getZ() + 1.0E-4D, "minZ must clear north neighbor");
            assertTrue(origin.z + halfW < cell.getZ() + 1.0D - 1.0E-4D, "maxZ must clear south neighbor");
        }
    }

    @Test
    void clampBlockedVelocityAxesZeroesImpactedAxesAndPreservesTangentialSlideAndOpposingMotion() {
        // High-speed 80 b/s (4.0 b/t) plunge at 45 deg into a solid wall (X blocked, Y free)
        Vec3 plungeStep = new Vec3(0.32D, -0.32D, 0.0D);
        Vec3 wallActual = new Vec3(0.01D, -0.32D, 0.0D);
        Vec3 postWallVel = MinecartMomentumPhysics.clampBlockedVelocityAxes(
                plungeStep, wallActual, new Vec3(2.83D, -2.83D, 0.0D)
        );
        assertEquals(0.0D, postWallVel.x, 1.0E-9D);
        assertEquals(-2.83D, postWallVel.y, 1.0E-9D);

        // High-speed plunge into a solid floor (Y blocked, X free to skid forward)
        Vec3 floorActual = new Vec3(0.32D, -0.02D, 0.0D);
        Vec3 postFloorVel = MinecartMomentumPhysics.clampBlockedVelocityAxes(
                plungeStep, floorActual, new Vec3(2.83D, -2.83D, 0.0D)
        );
        assertEquals(2.83D, postFloorVel.x, 1.0E-9D);
        assertEquals(0.0D, postFloorVel.y, 1.0E-9D);

        // Upward velocity (+Y) is NOT zeroed if a downward alignment sweep (-Y) touches the floor below
        Vec3 alignStep = new Vec3(0.30D, -0.05D, 0.0D);
        Vec3 alignActual = new Vec3(0.30D, 0.0D, 0.0D);
        Vec3 upwardLaunchVel = MinecartMomentumPhysics.clampBlockedVelocityAxes(
                alignStep, alignActual, new Vec3(1.20D, 0.60D, 0.0D)
        );
        assertEquals(1.20D, upwardLaunchVel.x, 1.0E-9D);
        assertEquals(0.60D, upwardLaunchVel.y, 1.0E-9D);
    }

    @Test
    void containerCapacitySlowdownScalesToExact2xDampingAtFullCapacity() {
        // Slot fill normalization handles 64-stack items, 16-stack items, and non-stackable 1-stack tools/potions
        assertEquals(0.0D, MinecartMomentumPhysics.computeNormalizedSlotFill(0, 64, 64), 1.0E-9D);
        assertEquals(0.5D, MinecartMomentumPhysics.computeNormalizedSlotFill(32, 64, 64), 1.0E-9D);
        assertEquals(1.0D, MinecartMomentumPhysics.computeNormalizedSlotFill(64, 64, 64), 1.0E-9D);
        assertEquals(0.5D, MinecartMomentumPhysics.computeNormalizedSlotFill(8, 16, 64), 1.0E-9D);
        assertEquals(1.0D, MinecartMomentumPhysics.computeNormalizedSlotFill(1, 1, 64), 1.0E-9D);

        // Quantization round-trip (0..255 byte sync)
        assertEquals(0, MinecartMomentumPhysics.quantizeFillRatio(0.0D));
        assertEquals(255, MinecartMomentumPhysics.quantizeFillRatio(1.0D));
        assertEquals(0.0D, MinecartMomentumPhysics.dequantizeFillRatio(0), 1.0E-9D);
        assertEquals(1.0D, MinecartMomentumPhysics.dequantizeFillRatio(255), 1.0E-9D);
        assertEquals(0.5D, MinecartMomentumPhysics.dequantizeFillRatio(MinecartMomentumPhysics.quantizeFillRatio(0.5D)), 0.004D);

        // Empty (0.0) = d^1 (1x slowdown); Half (0.5) = d^1.5 (1.5x slowdown); Full (1.0) = d^2 (exact 2x slowdown)
        double emptyRail = MinecartMomentumPhysics.railDragFor(false, false, false, 0.0D);
        double halfRail = MinecartMomentumPhysics.railDragFor(false, false, false, 0.5D);
        double fullRail = MinecartMomentumPhysics.railDragFor(false, false, false, 1.0D);
        assertEquals(MinecartMomentumPhysics.RAIL_DRAG, emptyRail, 1.0E-9D);
        assertEquals(Math.pow(MinecartMomentumPhysics.RAIL_DRAG, 1.5D), halfRail, 1.0E-9D);
        assertEquals(MinecartMomentumPhysics.RAIL_DRAG * MinecartMomentumPhysics.RAIL_DRAG, fullRail, 1.0E-9D);

        // 1 tick at full capacity equals 2 ticks when empty -> exact half stopping distance / half speed half-life
        double brakeEmpty = MinecartMomentumPhysics.scaleDragByFillRatio(MinecartMomentumPhysics.UNPOWERED_BRAKE_FACTOR, 0.0D);
        double brakeFull = MinecartMomentumPhysics.scaleDragByFillRatio(MinecartMomentumPhysics.UNPOWERED_BRAKE_FACTOR, 1.0D);
        assertEquals(0.50D, brakeEmpty, 1.0E-9D);
        assertEquals(0.25D, brakeFull, 1.0E-9D);

        double skidEmpty = MinecartMomentumPhysics.scaleDragByFillRatio(MinecartMomentumPhysics.GROUND_SKID_DRAG, 0.0D);
        double skidFull = MinecartMomentumPhysics.scaleDragByFillRatio(MinecartMomentumPhysics.GROUND_SKID_DRAG, 1.0D);
        assertEquals(0.86D, skidEmpty, 1.0E-9D);
        assertEquals(0.86D * 0.86D, skidFull, 1.0E-9D);
    }

    @Test
    void horseJumpChargeCurveMatchesVanillaSweetSpotAndOverholdDecay() {
        assertEquals(0.0F, MinecartMomentumPhysics.computeHorseJumpScale(0), 1.0E-6F);
        assertEquals(0.0F, MinecartMomentumPhysics.computeHorseJumpScale(-5), 1.0E-6F);

        for (int tick = 1; tick <= 9; tick++) {
            assertEquals(tick * 0.1F, MinecartMomentumPhysics.computeHorseJumpScale(tick), 1.0E-6F);
        }
        // Sweet spot at tick 10 = 1.0
        assertEquals(1.0F, MinecartMomentumPhysics.computeHorseJumpScale(10), 1.0E-6F);
        // Over-holding past tick 10 settles smoothly toward 0.8
        assertEquals(0.9F, MinecartMomentumPhysics.computeHorseJumpScale(11), 1.0E-6F);
        assertTrue(MinecartMomentumPhysics.computeHorseJumpScale(20) > 0.8F
                && MinecartMomentumPhysics.computeHorseJumpScale(20) < 0.85F);
        assertEquals(0.8F, MinecartMomentumPhysics.computeHorseJumpScale(1000), 1.0E-3F);
    }

    @Test
    void calibratedMinecartJumpReachesExact1Point5BlocksAtFullChargeAndScalesProportionally() {
        double g = MinecartMomentumPhysics.DEFAULT_MINECART_GRAVITY_LAND;
        double drag = MinecartMomentumPhysics.AIR_DRAG;

        double fullVy = MinecartMomentumPhysics.computeMinecartJumpVelocity(1.0F);
        double fullApex = MinecartMomentumPhysics.simulateDiscreteJumpApex(fullVy, g, drag);
        assertEquals(1.50D, fullApex, 1.0E-4D);

        double halfVy = MinecartMomentumPhysics.computeMinecartJumpVelocity(0.5F);
        double halfApex = MinecartMomentumPhysics.simulateDiscreteJumpApex(halfVy, g, drag);
        assertEquals(0.75D, halfApex, 1.0E-4D);

        double overheldVy = MinecartMomentumPhysics.computeMinecartJumpVelocity(0.8F);
        double overheldApex = MinecartMomentumPhysics.simulateDiscreteJumpApex(overheldVy, g, drag);
        assertEquals(1.20D, overheldApex, 1.0E-4D);

        assertEquals(0.0D, MinecartMomentumPhysics.computeMinecartJumpVelocity(0.0F), 1.0E-9D);

        double prevApex = 0.0D;
        for (int step = 1; step <= 10; step++) {
            float scale = step * 0.1F;
            double vy = MinecartMomentumPhysics.computeMinecartJumpVelocity(scale);
            double apex = MinecartMomentumPhysics.simulateDiscreteJumpApex(vy, g, drag);
            assertTrue(apex > prevApex, "Jump apex must increase monotonically with charge scale");
            prevApex = apex;
        }
    }

    @Test
    void manualRiderHandbrakeDeceleratesOpposingTravelAndStopsWithoutSignReversal() {
        // Forward input aligned with travel direction does not brake
        assertEquals(0.80D, MinecartMomentumPhysics.applyRiderHandbrake(0.80D, 1.0D), 1.0E-9D);
        assertEquals(-0.80D, MinecartMomentumPhysics.applyRiderHandbrake(-0.80D, -1.0D), 1.0E-9D);
        assertEquals(0.80D, MinecartMomentumPhysics.applyRiderHandbrake(0.80D, 0.0D), 1.0E-9D);

        // Reverse input opposing travel actively decelerates and triggers braking spark threshold
        double afterOneTick = MinecartMomentumPhysics.applyRiderHandbrake(0.80D, -1.0D);
        assertTrue(afterOneTick < 0.80D);
        assertTrue(0.80D - afterOneTick >= MinecartMomentumPhysics.BRAKE_SPARK_MIN_DECEL);

        // Repeated reverse handbraking brings high-speed positive and negative carts cleanly to 0.0 without reversing sign
        double posSpeed = 1.60D;
        for (int t = 0; t < 40; t++) {
            posSpeed = MinecartMomentumPhysics.applyRiderHandbrake(posSpeed, -1.0D);
            assertTrue(posSpeed >= 0.0D, "Handbrake must never flip positive speed negative");
        }
        assertEquals(0.0D, posSpeed, 1.0E-9D);

        double negSpeed = -1.60D;
        for (int t = 0; t < 40; t++) {
            negSpeed = MinecartMomentumPhysics.applyRiderHandbrake(negSpeed, 1.0D);
            assertTrue(negSpeed <= 0.0D, "Handbrake must never flip negative speed positive");
        }
        assertEquals(0.0D, negSpeed, 1.0E-9D);
    }

    @Test
    void curvedRailOutwardNormalPointsAwayFromInsideCornerForAllCurvedShapes() {
        // SOUTH_EAST connects +Z and +X (inside corner at +X,+Z -> outward centrifugal normal points -X,-Z)
        Vec3 se = CavernsAndChasmsCompat.computeCurvedRailOutwardNormal(RailShape.SOUTH_EAST);
        assertTrue(se.x < -0.7D && se.z < -0.7D);
        assertEquals(1.0D, se.length(), 1.0E-6D);

        // SOUTH_WEST connects +Z and -X (inside corner at -X,+Z -> outward normal points +X,-Z)
        Vec3 sw = CavernsAndChasmsCompat.computeCurvedRailOutwardNormal(RailShape.SOUTH_WEST);
        assertTrue(sw.x > 0.7D && sw.z < -0.7D);
        assertEquals(1.0D, sw.length(), 1.0E-6D);

        // NORTH_WEST connects -Z and -X (inside corner at -X,-Z -> outward normal points +X,+Z)
        Vec3 nw = CavernsAndChasmsCompat.computeCurvedRailOutwardNormal(RailShape.NORTH_WEST);
        assertTrue(nw.x > 0.7D && nw.z > 0.7D);
        assertEquals(1.0D, nw.length(), 1.0E-6D);

        // NORTH_EAST connects -Z and +X (inside corner at +X,-Z -> outward normal points -X,+Z)
        Vec3 ne = CavernsAndChasmsCompat.computeCurvedRailOutwardNormal(RailShape.NORTH_EAST);
        assertTrue(ne.x < -0.7D && ne.z > 0.7D);
        assertEquals(1.0D, ne.length(), 1.0E-6D);
    }

    @Test
    void frontImpactDamageScalesLinearlyFrom8BpsTo10DamageAt32BpsAndCaps() {
        // At or below 8 b/s (0.40 b/t), including powered rail & basic fuel speeds, deals zero damage
        assertEquals(0.0F, MinecartMomentumPhysics.computeFrontImpactDamage(0.0D), 1.0E-6F);
        assertEquals(0.0F, MinecartMomentumPhysics.computeFrontImpactDamage(0.3992D), 1.0E-6F);
        assertEquals(0.0F, MinecartMomentumPhysics.computeFrontImpactDamage(8.0D / 20.0D), 1.0E-6F);
        assertEquals(0.0F, MinecartMomentumPhysics.computeFrontImpactDamage(-8.0D / 20.0D), 1.0E-6F);

        // Above 8 b/s scales linearly up to 10.0 damage (5 hearts) at 32 b/s (lava furnace top speed)
        assertTrue(MinecartMomentumPhysics.computeFrontImpactDamage(8.5D / 20.0D) > 0.0F);
        assertEquals(10.0F / 3.0F, MinecartMomentumPhysics.computeFrontImpactDamage(16.0D / 20.0D), 1.0E-4F);
        assertEquals(5.0F, MinecartMomentumPhysics.computeFrontImpactDamage(20.0D / 20.0D), 1.0E-4F);
        assertEquals(10.0F, MinecartMomentumPhysics.computeFrontImpactDamage(32.0D / 20.0D), 1.0E-4F);
        assertEquals(10.0F, MinecartMomentumPhysics.computeFrontImpactDamage(-32.0D / 20.0D), 1.0E-4F);

        // Speeds above 32 b/s remain capped at 10.0 damage (5 hearts)
        assertEquals(10.0F, MinecartMomentumPhysics.computeFrontImpactDamage(48.0D / 20.0D), 1.0E-4F);
        assertEquals(10.0F, MinecartMomentumPhysics.computeFrontImpactDamage(80.0D / 20.0D), 1.0E-4F);
    }

    @Test
    void frontSideSweepDetectsFrontHitsPreventsTunnelingAndRejectsSideTopAndRearContacts() {
        double halfW = 0.49D;
        double halfH = 0.35D;
        Vec3 east = new Vec3(1.0D, 0.0D, 0.0D);

        // Head-on dead-center zombie (0.6 wide, 1.8 tall) ahead of the cart
        AABB deadCenterMob = new AABB(1.7D, 0.0D, 0.2D, 2.3D, 1.8D, 0.8D);
        assertTrue(MinecartMomentumPhysics.isFrontSideSweepHit(
                new Vec3(0.5D, 0.41D, 0.5D), new Vec3(2.1D, 0.41D, 0.5D), east, halfW, halfH, deadCenterMob
        ));

        // High-speed 60 b/s single-tick sweep (3.0 blocks) through narrow mob without tunneling
        assertTrue(MinecartMomentumPhysics.isFrontSideSweepHit(
                new Vec3(0.2D, 0.41D, 0.5D), new Vec3(3.2D, 0.41D, 0.5D), east, halfW, halfH, deadCenterMob
        ));

        // Off-center mob clipped by the front-left corner of the cart
        AABB frontCornerMob = new AABB(1.7D, 0.0D, 0.85D, 2.3D, 1.8D, 1.45D);
        assertTrue(MinecartMomentumPhysics.isFrontSideSweepHit(
                new Vec3(0.5D, 0.41D, 0.5D), new Vec3(2.1D, 0.41D, 0.5D), east, halfW, halfH, frontCornerMob
        ));

        // Mob already stepping right in front of the bumper at tick start
        AABB overlappingFrontMob = new AABB(0.95D, 0.0D, 0.2D, 1.55D, 1.8D, 0.8D);
        assertTrue(MinecartMomentumPhysics.isFrontSideSweepHit(
                new Vec3(0.5D, 0.41D, 0.5D), new Vec3(1.3D, 0.41D, 0.5D), east, halfW, halfH, overlappingFrontMob
        ));

        // Side brush: mob alongside the cart touching the left side (not in front) -> rejected
        AABB sideMob = new AABB(0.2D, 0.0D, 0.95D, 0.8D, 1.8D, 1.55D);
        assertFalse(MinecartMomentumPhysics.isFrontSideSweepHit(
                new Vec3(0.5D, 0.41D, 0.5D), new Vec3(1.3D, 0.41D, 0.5D), east, halfW, halfH, sideMob
        ));

        // Rear bump: mob behind the moving cart -> rejected
        AABB rearMob = new AABB(-0.55D, 0.0D, 0.2D, 0.05D, 1.8D, 0.8D);
        assertFalse(MinecartMomentumPhysics.isFrontSideSweepHit(
                new Vec3(0.5D, 0.41D, 0.5D), new Vec3(1.3D, 0.41D, 0.5D), east, halfW, halfH, rearMob
        ));

        // Overhead jump: mob feet directly above the cart -> rejected
        AABB overheadMob = new AABB(0.2D, 0.72D, 0.2D, 0.8D, 2.52D, 0.8D);
        assertFalse(MinecartMomentumPhysics.isFrontSideSweepHit(
                new Vec3(0.5D, 0.41D, 0.5D), new Vec3(1.3D, 0.41D, 0.5D), east, halfW, halfH, overheadMob
        ));

        // 3D airborne/ramp diagonal hit along (+X, -Y) diving nose-first into a mob below
        Vec3 diagDive = new Vec3(1.0D, -1.0D, 0.0D).normalize();
        AABB belowMob = new AABB(1.7D, 0.0D, 0.2D, 2.3D, 1.8D, 0.8D);
        assertTrue(MinecartMomentumPhysics.isFrontSideSweepHit(
                new Vec3(0.5D, 2.5D, 0.5D), new Vec3(2.0D, 1.0D, 0.5D), diagDive, halfW, halfH, belowMob
        ));
    }

    @Test
    void frontImpactKnockbackAndCartSlowdownBehavePhysically() {
        Vec3 east = new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 hitCenter = new Vec3(1.2D, 0.41D, 0.5D);
        Vec3 mobSlightlyLeft = new Vec3(2.0D, 0.9D, 0.7D);

        Vec3 kbLow = MinecartMomentumPhysics.computeFrontImpactKnockback(
                east, hitCenter, mobSlightlyLeft, 12.0D / 20.0D, 0.0D
        );
        Vec3 kbHigh = MinecartMomentumPhysics.computeFrontImpactKnockback(
                east, hitCenter, mobSlightlyLeft, 32.0D / 20.0D, 0.0D
        );
        assertTrue(kbLow.x > 0.0D && kbLow.y > 0.0D && kbLow.z > 0.0D);
        assertTrue(kbHigh.x > kbLow.x, "Faster impact should deliver stronger forward knockback");
        assertTrue(kbHigh.y > kbLow.y, "Faster impact should deliver stronger upward lift");
        assertTrue(kbHigh.z > 0.0D, "Mob offset toward +Z should be deflected toward +Z");

        // Mob offset toward -Z should be deflected toward -Z
        Vec3 kbRight = MinecartMomentumPhysics.computeFrontImpactKnockback(
                east, hitCenter, new Vec3(2.0D, 0.9D, 0.3D), 24.0D / 20.0D, 0.0D
        );
        assertTrue(kbRight.z < 0.0D, "Mob offset toward -Z should be deflected toward -Z");

        // Knockback resistance scales knockback down cleanly (1.0 = immune)
        Vec3 kbHalfResist = MinecartMomentumPhysics.computeFrontImpactKnockback(
                east, hitCenter, mobSlightlyLeft, 32.0D / 20.0D, 0.5D
        );
        assertEquals(kbHigh.x * 0.5D, kbHalfResist.x, 1.0E-6D);
        assertEquals(Vec3.ZERO, MinecartMomentumPhysics.computeFrontImpactKnockback(
                east, hitCenter, mobSlightlyLeft, 32.0D / 20.0D, 1.0D
        ));

        // Cart speed retention: regular cart retains 90%/hit, fueled furnace retains 95%/hit, never flips sign
        assertEquals(1.44D, MinecartMomentumPhysics.applyFrontImpactCartSlowdown(1.60D, 1, false), 1.0E-9D);
        assertEquals(1.52D, MinecartMomentumPhysics.applyFrontImpactCartSlowdown(1.60D, 1, true), 1.0E-9D);
        assertEquals(-1.44D, MinecartMomentumPhysics.applyFrontImpactCartSlowdown(-1.60D, 1, false), 1.0E-9D);
        assertEquals(1.60D * 0.81D, MinecartMomentumPhysics.applyFrontImpactCartSlowdown(1.60D, 2, false), 1.0E-9D);
    }
}

