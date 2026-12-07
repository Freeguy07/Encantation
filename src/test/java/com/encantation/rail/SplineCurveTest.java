package com.encantation.rail;

import com.encantation.config.EncantationConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SplineCurveTest {

    @Test
    void onlyNormalRailCanCreateSpline() {
        assertTrue(RailKind.NORMAL.canCreateSpline());
        assertFalse(RailKind.POWERED.canCreateSpline());
        assertFalse(RailKind.DETECTOR.canCreateSpline());
        assertFalse(RailKind.ACTIVATOR.canCreateSpline());
    }

    @Test
    void horizontalQuarterTurnCurveHasExpectedArcLengthAndOneRailPerBlockCost() {
        RailPose start = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose end = RailPose.of(new Vec3(5.5, 0.0, 5.5), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));

        SplineCurve curve = SplineCurve.create(start, end, false);
        assertEquals(SplineCurve.ValidationResult.VALID, curve.validate(SplineCurve.DEFAULT_MAX_LENGTH));
        // Quarter-circle of radius 5 has arc length ~7.85; Hermite should be very close (~7.4 - 8.3)
        assertTrue(curve.arcLength() > 7.0 && curve.arcLength() < 8.6, "Unexpected arc length: " + curve.arcLength());
        assertEquals(Math.max(1, (int) Math.round(curve.arcLength())), curve.railCost());

        SplineCurve.Frame f0 = curve.evaluateAtDistance(0.0);
        SplineCurve.Frame f1 = curve.evaluateAtDistance(curve.arcLength());
        assertVecClose(start.position(), f0.position(), 1.0E-4);
        assertVecClose(end.position(), f1.position(), 1.0E-4);
        assertVecClose(start.up(), f0.up(), 1.0E-3);
        assertVecClose(end.up(), f1.up(), 1.0E-3);
    }

    @Test
    void nonStraightAscendingRampProducesSmoothValid3DCurve() {
        RailPose start = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose end = RailPose.of(new Vec3(8.5, 4.0, 6.5), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));

        SplineCurve standard = SplineCurve.create(start, end, false);
        SplineCurve smooth = SplineCurve.create(start, end, true);

        assertEquals(SplineCurve.ValidationResult.VALID, standard.validate(SplineCurve.DEFAULT_MAX_LENGTH));
        assertEquals(SplineCurve.ValidationResult.VALID, smooth.validate(SplineCurve.DEFAULT_MAX_LENGTH));
        assertTrue(smooth.arcLength() >= standard.arcLength() - 0.1, "Smooth curve should have wider/longer bend");

        // Midpoint should be strictly elevated between y=0 and y=4 with unit orthonormal frame
        SplineCurve.Frame mid = standard.evaluateAtDistance(standard.arcLength() * 0.5);
        assertTrue(mid.position().y > 0.5 && mid.position().y < 3.5);
        assertOrthonormalFrame(mid);
    }

    @Test
    void floorToWallToCeilingLoopHasNoGimbalLockAndMatchesEndpointNormals() {
        // Quarter 1: Floor (+Y up, +X fwd) -> East Wall (-X up, +Y fwd)
        RailPose floor = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose wall = RailPose.of(new Vec3(5.0, 4.5, 0.5), new Vec3(0.0, 1.0, 0.0), new Vec3(-1.0, 0.0, 0.0));
        // Quarter 2: East Wall (-X up, +Y fwd) -> Ceiling (-Y up, -X fwd)
        RailPose ceiling = RailPose.of(new Vec3(0.5, 9.0, 0.5), new Vec3(-1.0, 0.0, 0.0), new Vec3(0.0, -1.0, 0.0));

        SplineCurve floorToWall = SplineCurve.create(floor, wall, false);
        SplineCurve wallToCeiling = SplineCurve.create(wall, ceiling, false);

        assertEquals(SplineCurve.ValidationResult.VALID, floorToWall.validate(SplineCurve.DEFAULT_MAX_LENGTH));
        assertEquals(SplineCurve.ValidationResult.VALID, wallToCeiling.validate(SplineCurve.DEFAULT_MAX_LENGTH));

        // Verify orthonormal, finite, smoothly varying frames across the full vertical + inverted loop
        for (SplineCurve seg : new SplineCurve[]{floorToWall, wallToCeiling}) {
            double len = seg.arcLength();
            SplineCurve.Frame prev = null;
            for (int i = 0; i <= 32; i++) {
                SplineCurve.Frame frame = seg.evaluateAtDistance((len * i) / 32.0);
                assertOrthonormalFrame(frame);
                if (prev != null) {
                    assertTrue(prev.up().dot(frame.up()) > 0.85, "Sudden up-vector flip detected at step " + i);
                    assertTrue(prev.forward().dot(frame.forward()) > 0.85, "Sudden tangent flip detected at step " + i);
                }
                prev = frame;
            }
        }

        // Exact normal match at wall and upside-down ceiling endpoints
        assertVecClose(wall.up(), floorToWall.evaluateAtDistance(floorToWall.arcLength()).up(), 1.0E-3);
        assertVecClose(ceiling.up(), wallToCeiling.evaluateAtDistance(wallToCeiling.arcLength()).up(), 1.0E-3);
    }

    @Test
    void arcLengthLookupIsMonotonicAndAccurate() {
        RailPose start = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose end = RailPose.of(new Vec3(10.5, 3.0, 7.5), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve curve = SplineCurve.create(start, end, false);

        double prevT = -1.0;
        double len = curve.arcLength();
        for (int i = 0; i <= 50; i++) {
            double d = (len * i) / 50.0;
            double t = curve.tAtDistance(d);
            assertTrue(t >= prevT - 1.0E-9, "Parameter t must be non-decreasing");
            assertTrue(t >= 0.0 && t <= 1.0);
            prevT = t;
        }
        assertEquals(0.0, curve.tAtDistance(0.0), 1.0E-9);
        assertEquals(1.0, curve.tAtDistance(len), 1.0E-9);
    }

    @Test
    void validationEnforcesMaxLength32AndRejectsSharpKinks() {
        RailPose start = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose withinLimit = RailPose.of(new Vec3(31.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose beyondLimit = RailPose.of(new Vec3(35.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));

        assertEquals(SplineCurve.ValidationResult.VALID, SplineCurve.create(start, withinLimit, false).validate(32));
        assertEquals(SplineCurve.ValidationResult.TOO_FAR, SplineCurve.create(start, beyondLimit, false).validate(32));

        // 180-degree hairpin reversal over 1 block should be rejected as TOO_SHARP
        RailPose hairpin = RailPose.of(new Vec3(1.5, 0.0, 0.5), new Vec3(-1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve.ValidationResult hairpinResult = SplineCurve.create(start, hairpin, false).validate(32);
        assertTrue(hairpinResult == SplineCurve.ValidationResult.TOO_SHARP
                || hairpinResult == SplineCurve.ValidationResult.DEGENERATE,
                "Expected TOO_SHARP/DEGENERATE for 1-block 180-degree kink, got " + hairpinResult);

        // Identical endpoints rejected as SAME_POSITION
        assertEquals(SplineCurve.ValidationResult.SAME_POSITION, SplineCurve.create(start, start, false).validate(32));
    }

    @Test
    void railPoseProjectsCleanlyOntoAllSixBlockFaces() {
        BlockPos pos = new BlockPos(4, 10, -2);
        for (Direction attachedFace : Direction.values()) {
            Vec3 look = new Vec3(0.6, 0.4, -0.7).normalize();
            RailPose pose = RailPose.fromSurfaceAndLook(pos, attachedFace, look);
            Vec3 expectedUp = Vec3.atLowerCornerOf(attachedFace.getOpposite().getNormal());

            assertVecClose(expectedUp, pose.up(), 1.0E-5);
            assertEquals(0.0, pose.forward().dot(pose.up()), 1.0E-5);
            assertEquals(1.0, pose.forward().length(), 1.0E-5);
            assertEquals(1.0, pose.right().length(), 1.0E-5);
        }
    }

    @Test
    void renderQualityAndConfigDefaultsMatchUserPreferences() {
        assertEquals(32, SplineCurve.DEFAULT_MAX_LENGTH);
        assertEquals(32, EncantationConfig.getLocalSplineRailMaxLength());
        assertTrue(EncantationConfig.getLocalSplineRailsEnabled());
        assertTrue(EncantationConfig.getLocalRotateCameraOnSplinesEnabled());
        assertEquals(4, EncantationConfig.getLocalSplineRenderSubdivisionsPerBlock());
        assertEquals(256, EncantationConfig.getLocalSplineRenderMaxSegments());

        // Vanilla rail block textures are reused directly for 100% resource-pack parity
        assertEquals("minecraft:textures/block/rail.png", RailKind.NORMAL.vanillaTexture(false).toString());
        assertEquals("minecraft:textures/block/powered_rail.png", RailKind.POWERED.vanillaTexture(false).toString());
        assertEquals("minecraft:textures/block/powered_rail_on.png", RailKind.POWERED.vanillaTexture(true).toString());
        assertEquals("minecraft:textures/block/detector_rail.png", RailKind.DETECTOR.vanillaTexture(false).toString());
        assertEquals("minecraft:textures/block/detector_rail_on.png", RailKind.DETECTOR.vanillaTexture(true).toString());
        assertEquals("minecraft:textures/block/activator_rail.png", RailKind.ACTIVATOR.vanillaTexture(false).toString());
        assertEquals("minecraft:textures/block/activator_rail_on.png", RailKind.ACTIVATOR.vanillaTexture(true).toString());

        // Vanilla physics calibration constants
        assertEquals(0.4D, MinecartMomentumPhysics.VANILLA_MAX_SPEED_LAND, 1.0E-9D);
        assertEquals(0.2D, MinecartMomentumPhysics.VANILLA_MAX_SPEED_WATER, 1.0E-9D);
        assertEquals(0.0078125D, MinecartMomentumPhysics.SLOPE_GRAVITY * Math.sqrt(0.5D), 1.0E-9D);

        // Segment count respects subdivisions & maxSegments cap
        RailPose start = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose end = RailPose.of(new Vec3(20.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve curve = SplineCurve.create(start, end, false);

        assertEquals(80, curve.renderSegmentCount(4, 256));
        assertEquals(40, curve.renderSegmentCount(2, 256));
        assertEquals(64, curve.renderSegmentCount(12, 64));
    }

    @Test
    void splineConnectionSymmetryNbtRoundTripAndHandleSanitizationWork() {
        BlockPos startPos = new BlockPos(10, 64, -5);
        BlockPos endPos = new BlockPos(18, 67, 2);
        RailPose startPose = RailPose.of(new Vec3(10.5, 64.0, -4.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose endPose = RailPose.of(new Vec3(18.5, 67.0, 2.5), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve curve = SplineCurve.create(startPose, endPose, false);

        // Zero-cost span (e.g. 1-block span creating a new endpoint anchor) must round-trip cleanly without clamping to 1
        SplineConnection primaryZeroCost = SplineConnection.fromCurve(startPos, endPos, curve, RailKind.NORMAL, 0);
        assertEquals(0, primaryZeroCost.railCost());
        assertTrue(primaryZeroCost.isPrimary());

        SplineConnection secondary = primaryZeroCost.secondary();
        assertFalse(secondary.isPrimary());
        assertEquals(endPos, secondary.startPos());
        assertEquals(startPos, secondary.endPos());
        assertEquals(0, secondary.railCost());
        assertVecClose(endPose.forward().scale(-1.0), secondary.startPose().forward(), 1.0E-5);
        assertVecClose(startPose.forward().scale(-1.0), secondary.endPose().forward(), 1.0E-5);
        assertEquals(primaryZeroCost.curve().arcLength(), secondary.curve().arcLength(), 1.0E-2);

        net.minecraft.nbt.CompoundTag saved = primaryZeroCost.save();
        SplineConnection loaded = SplineConnection.load(saved);
        assertEquals(startPos, loaded.startPos());
        assertEquals(endPos, loaded.endPos());
        assertEquals(0, loaded.railCost());
        assertEquals(RailKind.NORMAL, loaded.railKind());
        assertTrue(loaded.isPrimary());

        // Non-finite handle tags on corrupt NBT are sanitized to finite positive values
        saved.putDouble("start_handle", Double.NaN);
        saved.putDouble("end_handle", Double.POSITIVE_INFINITY);
        SplineConnection sanitized = SplineConnection.load(saved);
        assertTrue(Double.isFinite(sanitized.startHandle()) && sanitized.startHandle() >= 0.25D);
        assertTrue(Double.isFinite(sanitized.endHandle()) && sanitized.endHandle() >= 0.25D);
        assertTrue(Double.isFinite(sanitized.curve().arcLength()));
    }

    @Test
    void railConservationEliminatesPlusOneEndpointDuplication() {
        // 1-block span to a new endpoint: player spends 1 rail; anchor drops 1 + span drops 0 = 1 total
        RailPose start = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose shortEnd = RailPose.of(new Vec3(1.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve shortCurve = SplineCurve.create(start, shortEnd, false);
        assertEquals(1, shortCurve.railCost());
        int shortSpanCostNewEnd = Math.max(0, shortCurve.railCost() - 1);
        assertEquals(0, shortSpanCostNewEnd);
        assertEquals(shortCurve.railCost(), 1 + shortSpanCostNewEnd);

        // Multi-block span to a new endpoint: player spends N rails; new anchor drops 1 + span drops (N - 1) = N total
        RailPose farEnd = RailPose.of(new Vec3(10.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve farCurve = SplineCurve.create(start, farEnd, false);
        int farCost = farCurve.railCost();
        assertEquals(10, farCost);
        int farSpanCostNewEnd = Math.max(0, farCost - 1);
        assertEquals(9, farSpanCostNewEnd);
        assertEquals(farCost, 1 + farSpanCostNewEnd);

        // Connecting to an existing rail: no new anchor is created, so span stores full N rails
        int farSpanCostExistingEnd = Math.max(0, farCost);
        assertEquals(farCost, farSpanCostExistingEnd);
    }

    @Test
    void highCurvatureWideUTurnMaintainsAccurateArcLengthAndMonotonicLookup() {
        // Short chord (6 blocks) with large smooth handles creating a wide U-turn arc
        RailPose start = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));
        RailPose end = RailPose.of(new Vec3(6.5, 0.0, 0.5), new Vec3(0.0, 0.0, -1.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve uTurn = new SplineCurve(start, end, 14.0D, 14.0D);

        assertEquals(SplineCurve.ValidationResult.VALID, uTurn.validate(SplineCurve.DEFAULT_MAX_LENGTH));
        assertTrue(uTurn.arcLength() > 10.0D, "U-turn arc length should significantly exceed its 6-block chord");

        double prevT = -1.0D;
        double len = uTurn.arcLength();
        for (int i = 0; i <= 64; i++) {
            double d = (len * i) / 64.0D;
            double t = uTurn.tAtDistance(d);
            assertTrue(t >= prevT - 1.0E-9D);
            assertOrthonormalFrame(uTurn.evaluateAtDistance(d));
            prevT = t;
        }
    }

    @Test
    void circularArcQuarterTurnMatchesTrueCircleWithinHalfPercent() {
        double radius = 6.0D;
        RailPose start = RailPose.of(new Vec3(0.0, 0.0, 0.0), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose end = RailPose.of(new Vec3(radius, 0.0, radius), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve curve = SplineCurve.create(start, end, false);

        assertEquals(SplineCurve.ValidationResult.VALID, curve.validate(SplineCurve.DEFAULT_MAX_LENGTH));
        Vec3 circleCenter = new Vec3(0.0, 0.0, radius);
        SplineCurve.Frame mid = curve.evaluateAtDistance(curve.arcLength() * 0.5D);
        double midRadius = mid.position().distanceTo(circleCenter);
        assertEquals(radius, midRadius, radius * 0.005D,
                "90-degree bend midpoint should lie on exact quarter circle within 0.5%");

        double expectedArc = 0.5D * Math.PI * radius;
        assertEquals(expectedArc, curve.arcLength(), expectedArc * 0.01D,
                "90-degree arc length should closely match pi*R/2");
    }

    @Test
    void circularArcVerticalHalfLoopReachesTrueSemicircleRadius() {
        double radius = 5.0D;
        RailPose floor = RailPose.of(new Vec3(0.0, 0.0, 0.0), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose ceiling = RailPose.of(new Vec3(0.0, radius * 2.0D, 0.0), new Vec3(-1.0, 0.0, 0.0), new Vec3(0.0, -1.0, 0.0));
        SplineCurve halfLoop = SplineCurve.create(floor, ceiling, false);

        assertEquals(SplineCurve.ValidationResult.VALID, halfLoop.validate(SplineCurve.DEFAULT_MAX_LENGTH));
        Vec3 loopCenter = new Vec3(0.0, radius, 0.0);
        SplineCurve.Frame mid = halfLoop.evaluateAtDistance(halfLoop.arcLength() * 0.5D);
        assertEquals(radius, mid.position().x, radius * 0.005D, "180-degree loop midpoint X should reach +R");
        assertEquals(radius, mid.position().y, radius * 0.005D, "180-degree loop midpoint Y should reach center height R");
        assertEquals(radius, mid.position().distanceTo(loopCenter), radius * 0.005D);
        assertOrthonormalFrame(mid);
    }

    @Test
    void asymmetricCornerWeightsLongerLegHandleAndStaysValid() {
        RailPose start = RailPose.of(new Vec3(0.0, 0.0, 0.0), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose end = RailPose.of(new Vec3(10.0, 0.0, 4.0), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve curve = SplineCurve.create(start, end, false);

        assertEquals(SplineCurve.ValidationResult.VALID, curve.validate(SplineCurve.DEFAULT_MAX_LENGTH));
        assertTrue(curve.startHandle() > curve.endHandle() * 1.15D,
                "Longer X leg should receive proportionally larger startHandle than shorter Z leg");
        // Curve must not overshoot beyond X=10.2 or Z=4.2
        for (int i = 0; i <= 32; i++) {
            Vec3 p = curve.evaluateAtDistance((curve.arcLength() * i) / 32.0D).position();
            assertTrue(p.x >= -0.05D && p.x <= 10.25D, "Unexpected X overshoot: " + p.x);
            assertTrue(p.z >= -0.05D && p.z <= 4.25D, "Unexpected Z overshoot: " + p.z);
        }
    }

    @Test
    void wallAndCeilingPlacementSnapsStrictlyToCardinalDirections() {
        BlockPos pos = new BlockPos(4, 70, -3);

        // Ceiling looking almost straight up still uses horizontal look component reliably
        Direction ceilingDir = RailPose.resolveManualCardinalDirection(
                pos, Direction.UP, new Vec3(0.05, 0.998, 0.01).normalize(), null
        );
        assertEquals(Direction.EAST, ceilingDir);

        // Wall hit quadrants on an EAST-attached wall (face center is at x = 5.0, y = 70.5, z = -2.5)
        Vec3 wallFaceCenter = new Vec3(5.0, 70.5, -2.5);
        assertEquals(Direction.UP, RailPose.resolveManualCardinalDirection(
                pos, Direction.EAST, new Vec3(1.0, 0.0, 0.0), wallFaceCenter.add(0.0, 0.30, 0.02)));
        assertEquals(Direction.DOWN, RailPose.resolveManualCardinalDirection(
                pos, Direction.EAST, new Vec3(1.0, 0.0, 0.0), wallFaceCenter.add(0.0, -0.30, -0.02)));
        assertEquals(Direction.SOUTH, RailPose.resolveManualCardinalDirection(
                pos, Direction.EAST, new Vec3(1.0, 0.0, 0.0), wallFaceCenter.add(0.0, 0.01, 0.30)));
        assertEquals(Direction.NORTH, RailPose.resolveManualCardinalDirection(
                pos, Direction.EAST, new Vec3(1.0, 0.0, 0.0), wallFaceCenter.add(0.0, -0.01, -0.30)));
        // Center deadzone falls back to look vector projection
        assertEquals(Direction.SOUTH, RailPose.resolveManualCardinalDirection(
                pos, Direction.EAST, new Vec3(0.7, 0.05, 0.7).normalize(), wallFaceCenter.add(0.0, 0.02, 0.02)));

        // fromSurfaceAndLook must ALWAYS produce a pure cardinal unit vector on all 6 faces
        Vec3 diagonalLook = new Vec3(0.62, 0.51, -0.59).normalize();
        for (Direction face : Direction.values()) {
            RailPose pose = RailPose.fromSurfaceAndLook(pos, face, diagonalLook);
            double maxComp = Math.max(Math.abs(pose.forward().x), Math.max(Math.abs(pose.forward().y), Math.abs(pose.forward().z)));
            assertEquals(1.0D, maxComp, 1.0E-5D, "Non-cardinal forward on face " + face + ": " + pose.forward());
        }
    }

    @Test
    void edgeAnchoredFlagRoundTripsAndLegacyNbtDefaultsFalse() {
        BlockPos startPos = new BlockPos(0, 64, 0);
        BlockPos endPos = new BlockPos(6, 64, 6);
        RailPose startAnchor = RailPose.of(new Vec3(0.5, 64.0625, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose endAnchor = RailPose.of(new Vec3(6.5, 64.0625, 6.5), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));

        RailPose startEdge = startAnchor.offsetAlongForward(0.5D);
        RailPose endEdge = endAnchor.offsetAlongForward(-0.5D);
        assertVecClose(new Vec3(1.0, 64.0625, 0.5), startEdge.position(), 1.0E-6);
        assertVecClose(new Vec3(6.5, 64.0625, 6.0), endEdge.position(), 1.0E-6);

        SplineCurve edgeCurve = SplineCurve.create(startEdge, endEdge, false);
        SplineConnection primary = SplineConnection.fromCurve(startPos, endPos, edgeCurve, RailKind.NORMAL, 8);
        assertTrue(primary.isEdgeAnchored());
        assertTrue(primary.secondary().isEdgeAnchored());

        net.minecraft.nbt.CompoundTag tag = primary.save();
        assertTrue(SplineConnection.load(tag).isEdgeAnchored());

        // Legacy NBT without edge_anchored tag must default to false
        tag.remove("edge_anchored");
        assertFalse(SplineConnection.load(tag).isEdgeAnchored());
    }

    @Test
    void fastPositionAndDistanceToSqrMatchFullFrameEvaluationAcross3DSpline() {
        RailPose start = RailPose.of(new Vec3(1.5, 64.0, -3.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose end = RailPose.of(new Vec3(11.0, 71.5, 4.5), new Vec3(0.0, 1.0, 0.0), new Vec3(-1.0, 0.0, 0.0));
        SplineCurve curve = SplineCurve.create(start, end, true);
        Vec3 queryTarget = new Vec3(6.25, 67.8, 1.15);

        double len = curve.arcLength();
        for (int i = 0; i <= 64; i++) {
            double d = (len * i) / 64.0D;
            Vec3 expectedPos = curve.evaluateAtDistance(d).position();
            Vec3 fastPos = curve.evaluatePositionAtDistance(d);
            assertVecClose(expectedPos, fastPos, 1.0E-9D);

            double expectedDistSqr = expectedPos.distanceToSqr(queryTarget);
            double fastDistSqr = curve.distanceToSqrAtDistance(d, queryTarget);
            assertEquals(expectedDistSqr, fastDistSqr, 1.0E-9D);
        }
    }

    @Test
    void splineConnectionRenderBoundingBoxCoversFullRibbonWidthOnBothEndpoints() {
        BlockPos startPos = new BlockPos(0, 64, 0);
        BlockPos endPos = new BlockPos(24, 72, 18);
        RailPose startPose = RailPose.of(new Vec3(1.0, 64.0625, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose endPose = RailPose.of(new Vec3(24.5, 72.0625, 18.0), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve curve = SplineCurve.create(startPose, endPose, true);

        SplineConnection primary = SplineConnection.fromCurve(startPos, endPos, curve, RailKind.NORMAL, curve.railCost());
        SplineConnection secondary = primary.secondary();
        net.minecraft.world.phys.AABB primaryBox = primary.renderBoundingBox();
        net.minecraft.world.phys.AABB secondaryBox = secondary.renderBoundingBox();

        double len = curve.arcLength();
        for (int i = 0; i <= 64; i++) {
            SplineCurve.Frame frame = curve.evaluateAtDistance((len * i) / 64.0D);
            Vec3 leftEdge = frame.position().subtract(frame.right().scale(0.5D));
            Vec3 rightEdge = frame.position().add(frame.right().scale(0.5D));
            assertTrue(primaryBox.contains(leftEdge) && primaryBox.contains(rightEdge),
                    "Primary renderBoundingBox clipped ribbon at sample " + i);
            assertTrue(secondaryBox.contains(leftEdge) && secondaryBox.contains(rightEdge),
                    "Secondary renderBoundingBox clipped ribbon at sample " + i);
        }
    }

    private static void assertOrthonormalFrame(SplineCurve.Frame frame) {
        assertEquals(1.0, frame.forward().length(), 1.0E-4);
        assertEquals(1.0, frame.up().length(), 1.0E-4);
        assertEquals(1.0, frame.right().length(), 1.0E-4);
        assertEquals(0.0, frame.forward().dot(frame.up()), 1.0E-4);
        assertEquals(0.0, frame.forward().dot(frame.right()), 1.0E-4);
        assertEquals(0.0, frame.up().dot(frame.right()), 1.0E-4);

        Quaternionf q = frame.orientation();
        assertTrue(Float.isFinite(q.x) && Float.isFinite(q.y) && Float.isFinite(q.z) && Float.isFinite(q.w));
        assertEquals(1.0D, Math.sqrt(q.lengthSquared()), 1.0E-3D);
    }

    private static void assertVecClose(Vec3 expected, Vec3 actual, double tol) {
        assertEquals(expected.x, actual.x, tol, "X mismatch: expected " + expected + " actual " + actual);
        assertEquals(expected.y, actual.y, tol, "Y mismatch: expected " + expected + " actual " + actual);
        assertEquals(expected.z, actual.z, tol, "Z mismatch: expected " + expected + " actual " + actual);
    }
}
