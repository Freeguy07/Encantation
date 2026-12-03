package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SplineCameraMathTest {

    @Test
    void flatTracksInAllHeadingsProduceIdentityTiltAndZeroCameraSnap() {
        Vec3[] headings = new Vec3[]{
                new Vec3(0.0, 0.0, 1.0),    // South
                new Vec3(0.0, 0.0, -1.0),   // North
                new Vec3(1.0, 0.0, 0.0),    // East
                new Vec3(-1.0, 0.0, 0.0),   // West
                new Vec3(1.0, 0.0, 1.0).normalize(),
                new Vec3(-0.6, 0.0, -0.8).normalize()
        };

        Quaternionf identity = new Quaternionf();
        Quaternionf vanillaCam = vanillaCamera(-35.0F, 15.0F);
        Quaternionf tilt = new Quaternionf();
        Quaternionf composed = new Quaternionf();

        for (Vec3 fwd : headings) {
            Quaternionf trackQ = basisQuaternion(fwd, new Vec3(0.0, 1.0, 0.0));
            float mcYawRad = SplineCameraMath.extractHorizontalYawRad(trackQ);
            SplineCameraMath.extractTiltQuaternion(trackQ, mcYawRad, tilt);
            SplineCameraMath.composeTiltCameraRotation(tilt, vanillaCam, composed);

            assertQuatEquivalent(identity, tilt, 1.0E-4F);
            assertQuatEquivalent(vanillaCam, composed, 1.0E-4F);
        }
    }

    @Test
    void horizontalCurvesYieldExactIncrementalMinecraftYawAndKeepTiltIdentity() {
        Quaternionf south = basisQuaternion(new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));
        Quaternionf east = basisQuaternion(new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        Quaternionf west = basisQuaternion(new Vec3(-1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));

        // East -> South: MC yaw increases -90 -> 0 (+90 deg)
        assertEquals(90.0F, (float) Math.toDegrees(SplineCameraMath.extractIncrementalMcYawDeltaRad(east, south)), 1.0E-3F);
        // South -> West: MC yaw increases 0 -> +90 (+90 deg)
        assertEquals(90.0F, (float) Math.toDegrees(SplineCameraMath.extractIncrementalMcYawDeltaRad(south, west)), 1.0E-3F);
        // South -> East: MC yaw decreases 0 -> -90 (-90 deg)
        assertEquals(-90.0F, (float) Math.toDegrees(SplineCameraMath.extractIncrementalMcYawDeltaRad(south, east)), 1.0E-3F);

        // Trace a smooth East -> South quarter-turn spline: tracked yaw steers +90 deg while tilt stays IDENTITY.
        RailPose start = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose end = RailPose.of(new Vec3(5.5, 0.0, 5.5), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve curve = SplineCurve.create(start, end, false);

        Quaternionf prevQ = curve.evaluateAtDistance(0.0).orientation();
        float trackedYaw = SplineCameraMath.extractHorizontalYawRad(prevQ);
        float playerYRotDeg = -90.0F; // Looking East along track start
        Quaternionf identity = new Quaternionf();
        Quaternionf tilt = new Quaternionf();

        int steps = 32;
        for (int i = 1; i <= steps; i++) {
            Quaternionf currQ = curve.evaluateAtDistance((curve.arcLength() * i) / steps).orientation();
            float nextTrackedYaw = SplineCameraMath.advanceTrackedMcYawRad(trackedYaw, prevQ, currQ);
            float deltaDeg = (float) Math.toDegrees(SplineCameraMath.wrapRadians(nextTrackedYaw - trackedYaw));
            playerYRotDeg += deltaDeg;
            trackedYaw = nextTrackedYaw;
            prevQ = currQ;

            SplineCameraMath.extractTiltQuaternion(currQ, trackedYaw, tilt);
            assertQuatEquivalent(identity, tilt, 1.0E-3F);
        }

        // Player yRot smoothly rotated from -90 deg (East) to 0 deg (South)!
        assertEquals(0.0F, SplineCameraMath.wrapDegrees(playerYRotDeg), 1.0E-2F);
    }

    @Test
    void vertical360LoopHasZeroGimbalYawFlipInvertsOverCeilingAndReturnsToIdentity() {
        RailPose floor = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose wallUp = RailPose.of(new Vec3(5.0, 4.5, 0.5), new Vec3(0.0, 1.0, 0.0), new Vec3(-1.0, 0.0, 0.0));
        RailPose ceiling = RailPose.of(new Vec3(0.5, 9.0, 0.5), new Vec3(-1.0, 0.0, 0.0), new Vec3(0.0, -1.0, 0.0));
        RailPose wallDown = RailPose.of(new Vec3(-4.0, 4.5, 0.5), new Vec3(0.0, -1.0, 0.0), new Vec3(1.0, 0.0, 0.0));
        RailPose floorExit = RailPose.of(new Vec3(0.5, 0.0, 1.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));

        SplineCurve[] segments = new SplineCurve[]{
                SplineCurve.create(floor, wallUp, false),
                SplineCurve.create(wallUp, ceiling, false),
                SplineCurve.create(ceiling, wallDown, false),
                SplineCurve.create(wallDown, floorExit, false)
        };

        Quaternionf prevQ = segments[0].evaluateAtDistance(0.0).orientation();
        float entryYaw = SplineCameraMath.extractHorizontalYawRad(prevQ);
        float trackedYaw = entryYaw;
        Quaternionf tilt = new Quaternionf();
        Quaternionf composed = new Quaternionf();
        Quaternionf vanillaLookEast = vanillaCamera(-90.0F, 0.0F);

        for (int s = 0; s < segments.length; s++) {
            SplineCurve seg = segments[s];
            double len = seg.arcLength();
            for (int i = 1; i <= 24; i++) {
                Quaternionf currQ = seg.evaluateAtDistance((len * i) / 24.0).orientation();
                float nextYaw = SplineCameraMath.advanceTrackedMcYawRad(trackedYaw, prevQ, currQ);
                // Vertical loop must never suffer a sudden 180-degree gimbal yaw jump!
                float stepYawDeg = Math.abs((float) Math.toDegrees(SplineCameraMath.wrapRadians(nextYaw - trackedYaw)));
                assertTrue(stepYawDeg < 5.0F, "Unexpected gimbal yaw jump of " + stepYawDeg + " deg in segment " + s);

                trackedYaw = nextYaw;
                prevQ = currQ;

                SplineCameraMath.extractTiltQuaternion(currQ, trackedYaw, tilt);
                SplineCameraMath.composeTiltCameraRotation(tilt, vanillaLookEast, composed);
                assertTrue(SplineCameraMath.isFinite(tilt));
                assertTrue(SplineCameraMath.isFinite(composed));
                assertEquals(1.0D, Math.sqrt(composed.lengthSquared()), 1.0E-3D);
            }

            if (s == 1) {
                // At ceiling apex, camera up is inverted (-Y) and look points West (-X).
                Vector3f ceilingUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(composed);
                Vector3f ceilingLook = new Vector3f(0.0F, 0.0F, -1.0F).rotate(composed);
                assertEquals(-1.0F, ceilingUp.y, 2.0E-2F);
                assertEquals(-1.0F, ceilingLook.x, 2.0E-2F);
            }
        }

        // Returning to flat floor heading East leaves tilt cleanly at IDENTITY!
        assertQuatEquivalent(new Quaternionf(), tilt, 2.0E-2F);
    }

    @Test
    void verticalLoopPureVerticalEyeOffsetStaysInwardThroughout360Degrees() {
        RailPose floor = RailPose.of(new Vec3(0.5, 0.0625, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose wallUp = RailPose.of(new Vec3(4.9375, 4.5, 0.5), new Vec3(0.0, 1.0, 0.0), new Vec3(-1.0, 0.0, 0.0));
        RailPose ceiling = RailPose.of(new Vec3(0.5, 8.9375, 0.5), new Vec3(-1.0, 0.0, 0.0), new Vec3(0.0, -1.0, 0.0));
        RailPose wallDown = RailPose.of(new Vec3(-3.9375, 4.5, 0.5), new Vec3(0.0, -1.0, 0.0), new Vec3(1.0, 0.0, 0.0));
        RailPose floorExit = RailPose.of(new Vec3(0.5, 0.0625, 1.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));

        SplineCurve[] segments = new SplineCurve[]{
                SplineCurve.create(floor, wallUp, false),
                SplineCurve.create(wallUp, ceiling, false),
                SplineCurve.create(ceiling, wallDown, false),
                SplineCurve.create(wallDown, floorExit, false)
        };

        Quaternionf prevQ = segments[0].evaluateAtDistance(0.0).orientation();
        float trackedYaw = SplineCameraMath.extractHorizontalYawRad(prevQ);
        Quaternionf tilt = new Quaternionf();
        double localEyeY = 1.27D;

        for (int s = 0; s < segments.length; s++) {
            SplineCurve seg = segments[s];
            double len = seg.arcLength();
            for (int i = 0; i <= 24; i++) {
                SplineCurve.Frame frame = seg.evaluateAtDistance((len * i) / 24.0);
                Quaternionf currQ = frame.orientation();
                trackedYaw = SplineCameraMath.advanceTrackedMcYawRad(trackedYaw, prevQ, currQ);
                prevQ = currQ;

                SplineCameraMath.extractTiltQuaternion(currQ, trackedYaw, tilt);
                org.joml.Vector3d rotatedEyeOffset = new org.joml.Vector3d(0.0D, localEyeY, 0.0D);
                tilt.transform(rotatedEyeOffset);

                Vec3 eyeOffset = new Vec3(rotatedEyeOffset.x, rotatedEyeOffset.y, rotatedEyeOffset.z);
                assertEquals(localEyeY, eyeOffset.length(), 1.0E-4D);
                double inwardAlignment = eyeOffset.normalize().dot(frame.up());
                assertTrue(inwardAlignment > 0.98D,
                        "Expected eye offset to point strictly inward along track normal at seg " + s + " step " + i
                                + ", dot=" + inwardAlignment);
            }
        }
    }

    @Test
    void reversingAcrossOppositeParameterizedSeamPreservesContinuousVisualForward() {
        // Segment A runs East (0 -> 5); cart climbs partway, reverses, and crosses back at startPos (0,0,0)
        // onto Segment B parameterized West (0 -> -5). Visual forward must NOT flip 180 degrees!
        RailPose aStart = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose aEnd = RailPose.of(new Vec3(5.5, 0.0, 0.5), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve segA = SplineCurve.create(aStart, aEnd, false);

        RailPose bStart = RailPose.of(new Vec3(0.5, 0.0, 0.5), new Vec3(-1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        RailPose bEnd = RailPose.of(new Vec3(-4.5, 0.0, 0.5), new Vec3(-1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0));
        SplineCurve segB = SplineCurve.create(bStart, bEnd, false);

        MinecartEngineState state = new MinecartEngineState();
        BlockPos origin = BlockPos.ZERO;
        BlockPos eastPos = new BlockPos(5, 0, 0);
        BlockPos westPos = new BlockPos(-5, 0, 0);

        TrackSegment segATrack = TrackSegment.splineCurve(origin, eastPos, segA, false);
        TrackSegment segBTrack = TrackSegment.splineCurve(origin, westPos, segB, false);

        state.enterTrack(segATrack, 0.5D, 0.3D, segA.evaluateAtDistance(0.5D), false);
        assertFalse(state.isVisualForwardFlipped());
        Vector3f forwardBeforeSeam = new Vector3f(0.0F, 0.0F, 1.0F).rotate(state.getCurrentOrientation(new Quaternionf()));
        assertEquals(1.0F, forwardBeforeSeam.x, 1.0E-3F);

        // Simulate rolling backward across origin onto segB (which is parameterized toward -X).
        state.enterTrack(segBTrack, 0.1D, 0.2D, segB.evaluateAtDistance(0.1D), false);
        assertTrue(state.isVisualForwardFlipped(), "Expected visual forward flip flag to engage on opposite-parameterized seam");

        Vector3f forwardAfterSeam = new Vector3f(0.0F, 0.0F, 1.0F).rotate(state.getCurrentOrientation(new Quaternionf()));
        assertEquals(1.0F, forwardAfterSeam.x, 1.0E-3F, "Visual heading must remain continuous (+X) with zero 180-deg spin");

        // Up vector stays +Y and tilt stays IDENTITY.
        Vector3f upAfterSeam = new Vector3f(0.0F, 1.0F, 0.0F).rotate(state.getCurrentOrientation(new Quaternionf()));
        assertEquals(1.0F, upAfterSeam.y, 1.0E-3F);
        assertQuatEquivalent(new Quaternionf(), state.getInterpolatedTilt(1.0F, new Quaternionf()), 1.0E-3F);
    }

    @Test
    void nonFiniteInputsReturnSafeFallbacks() {
        Quaternionf nanQuat = new Quaternionf(Float.NaN, 0.0F, 0.0F, 1.0F);
        Quaternionf vanillaCam = vanillaCamera(20.0F, -10.0F);
        Quaternionf out = new Quaternionf();

        assertFalse(SplineCameraMath.isFinite(nanQuat));
        assertFalse(SplineCameraMath.isFinite(null));
        assertEquals(0.0F, SplineCameraMath.extractHorizontalYawRad(nanQuat), 1.0E-6F);
        assertEquals(0.0F, SplineCameraMath.extractIncrementalMcYawDeltaRad(nanQuat, new Quaternionf()), 1.0E-6F);
        assertEquals(0.0F, SplineCameraMath.wrapDegrees(Float.POSITIVE_INFINITY), 1.0E-6F);
        assertEquals(0.0F, SplineCameraMath.wrapRadians(Float.NaN), 1.0E-6F);

        SplineCameraMath.extractTiltQuaternion(nanQuat, 0.0F, out);
        assertQuatEquivalent(new Quaternionf(), out, 1.0E-5F);

        SplineCameraMath.composeTiltCameraRotation(nanQuat, vanillaCam, out);
        assertQuatEquivalent(vanillaCam, out, 1.0E-5F);
    }

    private static Quaternionf vanillaCamera(float yRotDeg, float xRotDeg) {
        return new Quaternionf().rotationYXZ(
                (float) Math.PI - (float) Math.toRadians(yRotDeg),
                (float) Math.toRadians(-xRotDeg),
                0.0F
        );
    }

    private static Quaternionf basisQuaternion(Vec3 forward, Vec3 up) {
        Vec3 fwd = forward.normalize();
        Vec3 orthoUp = up.subtract(fwd.scale(up.dot(fwd))).normalize();
        Vec3 right = orthoUp.cross(fwd).normalize();
        Matrix3d basis = new Matrix3d(
                right.x, right.y, right.z,
                orthoUp.x, orthoUp.y, orthoUp.z,
                fwd.x, fwd.y, fwd.z
        );
        return basis.getNormalizedRotation(new Quaternionf());
    }

    private static void assertQuatEquivalent(Quaternionf expected, Quaternionf actual, float tol) {
        float dot = expected.x * actual.x + expected.y * actual.y + expected.z * actual.z + expected.w * actual.w;
        float sign = dot < 0.0F ? -1.0F : 1.0F;
        assertEquals(expected.x, actual.x * sign, tol, "Quaternion X mismatch");
        assertEquals(expected.y, actual.y * sign, tol, "Quaternion Y mismatch");
        assertEquals(expected.z, actual.z * sign, tol, "Quaternion Z mismatch");
        assertEquals(expected.w, actual.w * sign, tol, "Quaternion W mismatch");
    }
}
