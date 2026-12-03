package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackSegmentTest {

    @Test
    void allTenVanillaRailShapesHaveOrthonormalFramesAndExpectedArcLengths() {
        BlockPos pos = new BlockPos(10, 64, -5);
        for (RailShape shape : RailShape.values()) {
            TrackSegment seg = TrackSegment.vanillaRail(pos, shape);
            double expectedLen = shape.isAscending()
                    ? TrackSegment.SQRT_TWO
                    : (MinecartMomentumPhysics.isCurvedVanillaRail(shape) ? TrackSegment.CURVE_ARC_LENGTH : 1.0D);
            assertEquals(expectedLen, seg.arcLength(), 1.0E-9D, "Arc length mismatch for " + shape);
            assertFalse(seg.isSplineType());

            for (int i = 0; i <= 8; i++) {
                double d = expectedLen * i / 8.0D;
                SplineCurve.Frame frame = seg.evaluateAtDistance(d);

                assertEquals(1.0D, frame.forward().length(), 1.0E-5D, "Unit forward for " + shape);
                assertEquals(1.0D, frame.up().length(), 1.0E-5D, "Unit up for " + shape);
                assertEquals(1.0D, frame.right().length(), 1.0E-5D, "Unit right for " + shape);
                assertEquals(0.0D, frame.forward().dot(frame.up()), 1.0E-5D, "Ortho fwd/up for " + shape);
                assertEquals(0.0D, frame.forward().dot(frame.right()), 1.0E-5D, "Ortho fwd/right for " + shape);

                // Quaternion rotates local +Z -> forward and local +Y -> up
                Vector3f qFwd = new Vector3f(0.0F, 0.0F, 1.0F).rotate(frame.orientation());
                Vector3f qUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(frame.orientation());
                assertEquals(frame.forward().x, qFwd.x, 1.0E-4D);
                assertEquals(frame.forward().y, qFwd.y, 1.0E-4D);
                assertEquals(frame.forward().z, qFwd.z, 1.0E-4D);
                assertEquals(frame.up().x, qUp.x, 1.0E-4D);
                assertEquals(frame.up().y, qUp.y, 1.0E-4D);
                assertEquals(frame.up().z, qUp.z, 1.0E-4D);
            }
        }
    }

    @Test
    void curvedVanillaRailsHaveC1ContinuousTangentsAtBlockBoundaries() {
        BlockPos pos = new BlockPos(0, 64, 0);

        // SOUTH_EAST: South edge (0.5, z=1) heading North (0,0,-1) -> East edge (1, z=0.5) heading East (1,0,0)
        TrackSegment se = TrackSegment.vanillaRail(pos, RailShape.SOUTH_EAST);
        SplineCurve.Frame seStart = se.evaluateAtDistance(0.0D);
        SplineCurve.Frame seEnd = se.evaluateAtDistance(se.arcLength());
        assertVecEquals(new Vec3(0.5D, 64.0625D, 1.0D), seStart.position(), 1.0E-6D);
        assertVecEquals(new Vec3(0.0D, 0.0D, -1.0D), seStart.forward(), 1.0E-6D);
        assertVecEquals(new Vec3(1.0D, 64.0625D, 0.5D), seEnd.position(), 1.0E-6D);
        assertVecEquals(new Vec3(1.0D, 0.0D, 0.0D), seEnd.forward(), 1.0E-6D);

        // SOUTH_WEST: South edge (0.5, z=1) heading North -> West edge (0, z=0.5) heading West (-1,0,0)
        TrackSegment sw = TrackSegment.vanillaRail(pos, RailShape.SOUTH_WEST);
        assertVecEquals(new Vec3(0.5D, 64.0625D, 1.0D), sw.evaluateAtDistance(0.0D).position(), 1.0E-6D);
        assertVecEquals(new Vec3(0.0D, 0.0D, -1.0D), sw.evaluateAtDistance(0.0D).forward(), 1.0E-6D);
        assertVecEquals(new Vec3(0.0D, 64.0625D, 0.5D), sw.evaluateAtDistance(sw.arcLength()).position(), 1.0E-6D);
        assertVecEquals(new Vec3(-1.0D, 0.0D, 0.0D), sw.evaluateAtDistance(sw.arcLength()).forward(), 1.0E-6D);

        // NORTH_WEST: North edge (0.5, z=0) heading South (0,0,1) -> West edge (0, z=0.5) heading West (-1,0,0)
        TrackSegment nw = TrackSegment.vanillaRail(pos, RailShape.NORTH_WEST);
        assertVecEquals(new Vec3(0.5D, 64.0625D, 0.0D), nw.evaluateAtDistance(0.0D).position(), 1.0E-6D);
        assertVecEquals(new Vec3(0.0D, 0.0D, 1.0D), nw.evaluateAtDistance(0.0D).forward(), 1.0E-6D);
        assertVecEquals(new Vec3(0.0D, 64.0625D, 0.5D), nw.evaluateAtDistance(nw.arcLength()).position(), 1.0E-6D);
        assertVecEquals(new Vec3(-1.0D, 0.0D, 0.0D), nw.evaluateAtDistance(nw.arcLength()).forward(), 1.0E-6D);

        // NORTH_EAST: North edge (0.5, z=0) heading South -> East edge (1, z=0.5) heading East (1,0,0)
        TrackSegment ne = TrackSegment.vanillaRail(pos, RailShape.NORTH_EAST);
        assertVecEquals(new Vec3(0.5D, 64.0625D, 0.0D), ne.evaluateAtDistance(0.0D).position(), 1.0E-6D);
        assertVecEquals(new Vec3(0.0D, 0.0D, 1.0D), ne.evaluateAtDistance(0.0D).forward(), 1.0E-6D);
        assertVecEquals(new Vec3(1.0D, 64.0625D, 0.5D), ne.evaluateAtDistance(ne.arcLength()).position(), 1.0E-6D);
        assertVecEquals(new Vec3(1.0D, 0.0D, 0.0D), ne.evaluateAtDistance(ne.arcLength()).forward(), 1.0E-6D);
    }

    @Test
    void ascendingRailsMatch45DegreeSlopesAndConnectToElevatedNeighbor() {
        BlockPos rampPos = new BlockPos(0, 64, 0);
        TrackSegment ramp = TrackSegment.vanillaRail(rampPos, RailShape.ASCENDING_EAST);
        SplineCurve.Frame start = ramp.evaluateAtDistance(0.0D);
        SplineCurve.Frame end = ramp.evaluateAtDistance(ramp.arcLength());

        assertVecEquals(new Vec3(0.0D, 64.0625D, 0.5D), start.position(), 1.0E-6D);
        assertVecEquals(new Vec3(1.0D, 65.0625D, 0.5D), end.position(), 1.0E-6D);
        assertEquals(Math.sqrt(0.5D), end.forward().x, 1.0E-6D);
        assertEquals(Math.sqrt(0.5D), end.forward().y, 1.0E-6D);

        // Elevated flat rail at (1, 65, 0) connects seamlessly at (1.0, 65.0625, 0.5)
        TrackSegment topFlat = TrackSegment.vanillaRail(new BlockPos(1, 65, 0), RailShape.EAST_WEST);
        assertTrue(TrackSegment.isEndpointConnected(topFlat, end.position(), end.forward()));
    }

    @Test
    void positionProjectionRoundTripsCleanlyForAllVanillaShapes() {
        BlockPos pos = new BlockPos(3, 70, -2);
        for (RailShape shape : RailShape.values()) {
            TrackSegment seg = TrackSegment.vanillaRail(pos, shape);
            double midDist = seg.arcLength() * 0.4D;
            Vec3 midPos = seg.evaluateAtDistance(midDist).position();
            double projected = seg.projectPositionToDistance(midPos);
            assertEquals(midDist, projected, 1.0E-4D, "Projection round-trip failed for " + shape);
        }
    }

    private static void assertVecEquals(Vec3 expected, Vec3 actual, double eps) {
        assertEquals(expected.x, actual.x, eps);
        assertEquals(expected.y, actual.y, eps);
        assertEquals(expected.z, actual.z, eps);
    }
}
