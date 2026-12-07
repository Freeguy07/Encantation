package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecartEngineTest {

    @Test
    void modeTransitionsPreserveCeilingOrientationAtExitAndSnapCrisplyOnRailLanding() {
        MinecartEngineState state = new MinecartEngineState();

        // Riding inverted on a ceiling spline heading East (+X), up = (0, -1, 0)
        RailPose startPose = RailPose.of(new Vec3(0.5D, 64.9375D, 0.5D), new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D));
        RailPose endPose = RailPose.of(new Vec3(5.5D, 64.9375D, 0.5D), new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D));
        SplineCurve ceilingCurve = SplineCurve.createStraight(startPose, endPose);
        TrackSegment ceilSeg = TrackSegment.splineCurve(new BlockPos(0, 64, 0), new BlockPos(5, 64, 0), ceilingCurve, false);

        SplineCurve.Frame exitFrame = ceilSeg.evaluateAtDistance(ceilSeg.arcLength());
        state.enterTrack(ceilSeg, ceilSeg.arcLength(), 0.6D, exitFrame, true);
        assertEquals(MinecartEngineState.Mode.ON_TRACK, state.mode());
        assertTrue(state.shouldTiltCamera());
        assertFalse(state.isPivotAtCenter());

        // Transition ON_TRACK -> AIRBORNE off the ceiling rail
        state.ignoreBlock(new BlockPos(5, 64, 0), 5);
        state.transitionToAirborne(new Vec3(0.6D, 0.0D, 0.0D), exitFrame.up());
        assertEquals(MinecartEngineState.Mode.AIRBORNE, state.mode());
        assertTrue(state.isPivotAtCenter(), "Airborne mode must pivot around cart center for zero ceiling-exit pop");
        assertTrue(state.isExitTiltBlending(), "Exiting inverted spline must start smooth center-pivoted exit tilt blend");
        assertTrue(state.isExitTiltCenterPivoted());
        assertFalse(state.shouldTiltCamera());

        // At t=0 after exit, cart orientation is still inverted (zero visual pop!)
        Vector3f upAtExit = new Vector3f(0.0F, 1.0F, 0.0F).rotate(state.getInterpolatedOrientation(0.0F, new Quaternionf()));
        assertEquals(-1.0F, upAtExit.y, 1.0E-3F);

        // Over airborne ticks, cart smoothly rolls right-side up toward ballistic arc
        for (int t = 0; t < 15; t++) {
            state.updateFreeOrientation(new Vec3(0.6D, -0.3D, 0.0D), true);
            state.tickExitTiltBlend();
        }
        Vector3f upMidAir = new Vector3f(0.0F, 1.0F, 0.0F).rotate(state.getInterpolatedOrientation(1.0F, new Quaternionf()));
        assertTrue(upMidAir.y > 0.7F, "Airborne cart should smoothly right itself in mid-air");
        assertFalse(state.isExitTiltBlending(), "Exit tilt blend should finish cleanly");

        // Crisp snap landing onto a flat vanilla rail: orientation snaps immediately upright, camera tilt stays active (identity on flat rail)
        TrackSegment landingRail = TrackSegment.vanillaRail(new BlockPos(12, 60, 0), RailShape.EAST_WEST);
        SplineCurve.Frame landFrame = landingRail.evaluateAtDistance(0.5D);
        state.enterTrack(landingRail, 0.5D, 0.6D, landFrame, true);

        assertEquals(MinecartEngineState.Mode.ON_TRACK, state.mode());
        assertFalse(state.isPivotAtCenter());
        assertTrue(state.shouldTiltCamera(), "All ON_TRACK rails participate in unified camera tilt/turning");
        assertFalse(state.isExitTiltBlending(), "Landing on rail cancels any lingering exit tilt");

        // prevOrientation == currOrientation == exact upright rail frame (zero floaty landing pitch!)
        Vector3f upOnLandT0 = new Vector3f(0.0F, 1.0F, 0.0F).rotate(state.getInterpolatedOrientation(0.0F, new Quaternionf()));
        Vector3f upOnLandT1 = new Vector3f(0.0F, 1.0F, 0.0F).rotate(state.getInterpolatedOrientation(1.0F, new Quaternionf()));
        assertEquals(1.0F, upOnLandT0.y, 1.0E-4F);
        assertEquals(1.0F, upOnLandT1.y, 1.0E-4F);
    }

    @Test
    void vanilla45DegreeRailTiltsCartAndCameraSeamlesslyAcrossSplineRampTransition() {
        MinecartEngineState state = new MinecartEngineState();

        // Spline ramp ascending East at 45 degrees -> vanilla ASCENDING_EAST powered rail
        Vec3 rampFwd = new Vec3(1.0D, 1.0D, 0.0D).normalize();
        Vec3 rampUp = new Vec3(-1.0D, 1.0D, 0.0D).normalize();
        SplineCurve splineRamp = SplineCurve.createStraight(
                RailPose.of(new Vec3(0.0D, 64.0625D, 0.5D), rampFwd, rampUp),
                RailPose.of(new Vec3(2.0D, 66.0625D, 0.5D), rampFwd, rampUp)
        );
        TrackSegment splineSeg = TrackSegment.splineCurve(new BlockPos(0, 64, 0), new BlockPos(2, 66, 0), splineRamp, false);
        state.enterTrack(splineSeg, splineSeg.arcLength(), 0.5D, splineSeg.evaluateAtDistance(splineSeg.arcLength()), true);
        assertTrue(state.shouldTiltCamera());

        TrackSegment poweredRamp = TrackSegment.vanillaRail(new BlockPos(2, 66, 0), RailShape.ASCENDING_EAST);
        SplineCurve.Frame rampMid = poweredRamp.evaluateAtDistance(poweredRamp.arcLength() * 0.5D);
        state.switchPredictedSegment(poweredRamp, false, splineSeg.arcLength(), true, true);
        state.updateTrackProgress(poweredRamp.arcLength() * 0.5D, 0.5D, rampMid, true);

        assertTrue(state.isOnTrack());
        assertFalse(state.isOnSpline());
        assertTrue(state.shouldTiltCamera(), "Vanilla ascending rails must keep camera tilt seamlessly active");
        assertFalse(state.isExitTiltBlending(), "Transitioning spline ramp -> vanilla powered ramp must NOT drop camera tilt");

        Vector3f cartFwd = new Vector3f(0.0F, 0.0F, 1.0F).rotate(state.getInterpolatedOrientation(1.0F, new Quaternionf()));
        assertEquals(Math.sqrt(0.5D), cartFwd.x, 1.0E-4D);
        assertEquals(Math.sqrt(0.5D), cartFwd.y, 1.0E-4D);

        Quaternionf cameraTilt = state.getInterpolatedTilt(1.0F, new Quaternionf());
        Vector3f tiltedUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(cameraTilt);
        assertEquals(-Math.sqrt(0.5D), tiltedUp.x, 1.0E-4D);
        assertEquals(Math.sqrt(0.5D), tiltedUp.y, 1.0E-4D);
    }

    @Test
    void vanillaFlatToRampAndCurvedRailSmoothlyTiltAndTurnCamera() {
        MinecartEngineState state = new MinecartEngineState();

        // Start flat heading East (+X)
        TrackSegment flat = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.EAST_WEST);
        state.enterTrack(flat, 0.5D, 0.4D, flat.evaluateAtDistance(0.5D), true);
        float startYaw = state.getInterpolatedTrackedMcYawRad(1.0F);

        // Transition onto 45-degree ascending rail: smoothly pitches over multiple ticks instead of instant 1-tick jerk
        TrackSegment ramp = TrackSegment.vanillaRail(new BlockPos(1, 64, 0), RailShape.ASCENDING_EAST);
        state.switchServerSegment(ramp, false);
        state.updateTrackProgress(0.3D, 0.4D, ramp.evaluateAtDistance(0.3D), true);
        Vector3f fwdTick1 = new Vector3f(0.0F, 0.0F, 1.0F).rotate(state.getInterpolatedOrientation(1.0F, new Quaternionf()));
        assertTrue(fwdTick1.y > 0.20F && fwdTick1.y < 0.55F,
                "First tick on vanilla ramp should smoothly ease into 45 deg pitch, got y=" + fwdTick1.y);

        for (int i = 0; i < 10; i++) {
            state.updateTrackProgress(0.6D, 0.4D, ramp.evaluateAtDistance(0.6D), false);
        }
        Vector3f fwdSettled = new Vector3f(0.0F, 0.0F, 1.0F).rotate(state.getInterpolatedOrientation(1.0F, new Quaternionf()));
        assertEquals(Math.sqrt(0.5D), fwdSettled.y, 1.0E-2D);

        // Curved vanilla rail (NORTH_WEST entered from West edge heading East -> turning North) smoothly turns yaw -90 deg
        MinecartEngineState turnState = new MinecartEngineState();
        TrackSegment westApproach = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.EAST_WEST);
        turnState.enterTrack(westApproach, 0.9D, 0.4D, westApproach.evaluateAtDistance(0.9D), true);
        float initialYaw = turnState.getInterpolatedTrackedMcYawRad(1.0F);

        TrackSegment curve = TrackSegment.vanillaRail(new BlockPos(1, 64, 0), RailShape.NORTH_WEST);
        // Entering NORTH_WEST at West edge (s = arcLength) heading East means moving backward along curve (flip = true)
        turnState.switchServerSegment(curve, true);
        turnState.updateTrackProgress(curve.arcLength() * 0.5D, -0.4D, curve.evaluateAtDistance(curve.arcLength() * 0.5D), true);

        TrackSegment northExit = TrackSegment.vanillaRail(new BlockPos(1, 64, -1), RailShape.NORTH_SOUTH);
        turnState.switchServerSegment(northExit, true);
        for (int i = 0; i < 12; i++) {
            turnState.updateTrackProgress(0.5D, -0.4D, northExit.evaluateAtDistance(0.5D), i == 0);
        }
        float turnedDelta = SplineCameraMath.wrapRadians(turnState.getInterpolatedTrackedMcYawRad(1.0F) - initialYaw);
        assertEquals(-Math.PI * 0.5D, turnedDelta, 0.05D, "East -> North turn should rotate MC yaw by -90 deg");
        assertEquals(startYaw, initialYaw, 1.0E-5F);
    }

    @Test
    void staleServerPacketDoesNotRewindClientPredictedSeam() {
        MinecartEngineState state = new MinecartEngineState();
        TrackSegment seg1 = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.EAST_WEST);
        TrackSegment seg2 = TrackSegment.vanillaRail(new BlockPos(1, 64, 0), RailShape.EAST_WEST);

        state.enterTrack(seg1, 0.9D, 0.5D, seg1.evaluateAtDistance(0.9D), true);
        int seqOnSeg1 = state.stateSeq();

        // Client predicts crossing onto seg2
        state.switchPredictedSegment(seg2, false, seg1.arcLength(), true, true);
        state.updateTrackProgress(0.4D, 0.5D, seg2.evaluateAtDistance(0.4D), true);
        int seqOnSeg2 = state.stateSeq();
        assertTrue(seqOnSeg2 > seqOnSeg1);

        // Delayed server packet from seg1 arrives (serverSeq < client stateSeq)
        state.applyClientSync(
                null, null,
                MinecartEngineState.Mode.ON_TRACK,
                seqOnSeg1,
                false,
                TrackSegment.Kind.VANILLA_RAIL,
                seg1.startPos(), seg1.endPos(),
                0.85D, 0.5D,
                Vec3.ZERO, Vec3.ZERO, false, Vec3.ZERO,
                128, true
        );

        // Client must NOT rewind back to seg1, while still updating synced fill & braking metadata
        assertEquals(seg2.startPos(), state.startPos());
        assertEquals(seqOnSeg2, state.stateSeq());
        assertEquals(128, state.containerFillByte());
        assertTrue(state.isActivelyBraking());
    }

    @Test
    void distanceAndAirbornePositionCorrectionsConvergeGentlyWithinDeadband() {
        // Small 1-tick lag inside deadband bleeds gently (no pulsing)
        double smallErr = MinecartEngineState.computeDistanceCorrection(0.25D, 0.40D);
        assertTrue(smallErr > 0.0D && smallErr < 0.03D, "Deadband distance bleed should be gentle: " + smallErr);

        // Larger error outside deadband converges faster but stays rate-limited
        double largeErr = MinecartEngineState.computeDistanceCorrection(1.50D, 0.40D);
        assertTrue(largeErr > smallErr && largeErr <= 0.1401D, "Large error should converge briskly yet stay bounded: " + largeErr);

        // Airborne 3D error behaves symmetrically
        Vec3 airSmall = MinecartEngineState.computePosCorrection(new Vec3(0.20D, -0.10D, 0.0D), 0.50D);
        assertTrue(airSmall.length() > 0.0D && airSmall.length() < 0.03D);

        Vec3 airLarge = MinecartEngineState.computePosCorrection(new Vec3(1.50D, 0.0D, 0.0D), 0.50D);
        assertTrue(airLarge.length() > airSmall.length() && airLarge.length() <= 0.2001D);
    }

    @Test
    void crossSeamLagErrorComputesContinuousSignedOffset() {
        // Server is 0.2 blocks before the end of seg1 (len 1.0 -> dist 0.8), client is 0.3 blocks into seg2 (dist 0.3)
        // Total client lead = 0.5 blocks -> server minus client = -0.5 blocks
        double lag = MinecartEngineState.computeCrossSeamLagError(1.0D, true, 0.8D, 1.0D, true, 0.3D);
        assertEquals(-0.5D, lag, 1.0E-9D);

        // Same lag when seg2 is parameterized in reverse (entered at end -> distance decreases from 1.0 to 0.7)
        double lagRev = MinecartEngineState.computeCrossSeamLagError(1.0D, true, 0.8D, 1.0D, false, 0.7D);
        assertEquals(0.5D, lagRev, 1.0E-9D);
    }

    @Test
    void nbtSaveLoadRoundTripsSplineRideStateAndLegacyTagFormat() {
        MinecartEngineState state = new MinecartEngineState();
        RailPose a = RailPose.of(new Vec3(0.5D, 64.0625D, 0.5D), new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D));
        RailPose b = RailPose.of(new Vec3(5.5D, 64.0625D, 0.5D), new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D));
        SplineCurve curve = SplineCurve.createStraight(a, b);
        TrackSegment seg = TrackSegment.splineCurve(new BlockPos(0, 64, 0), new BlockPos(5, 64, 0), curve, true);
        state.enterTrack(seg, 2.25D, 0.75D, seg.evaluateAtDistance(2.25D), true);

        CompoundTag root = new CompoundTag();
        state.save(root);
        assertTrue(root.contains("encantation_spline_ride"));

        MinecartEngineState loaded = new MinecartEngineState();
        loaded.load(root);
        assertEquals(MinecartEngineState.Mode.ON_TRACK, loaded.mode());
        assertEquals(TrackSegment.Kind.SPLINE_CURVE, loaded.trackKind());
        assertEquals(new BlockPos(0, 64, 0), loaded.startPos());
        assertEquals(new BlockPos(5, 64, 0), loaded.endPos());
        assertEquals(2.25D, loaded.distance(), 1.0E-9D);
        assertEquals(0.75D, loaded.trackSpeed(), 1.0E-9D);

        // Legacy NBT tag without "kind" field still loads cleanly
        CompoundTag legacyRoot = new CompoundTag();
        CompoundTag legacyTag = new CompoundTag();
        legacyTag.putLong("start", new BlockPos(3, 64, 3).asLong());
        legacyTag.putLong("end", new BlockPos(3, 64, 3).asLong());
        legacyTag.putDouble("dist", 0.5D);
        legacyTag.putDouble("speed", 0.3D);
        legacyTag.putBoolean("straight", true);
        legacyRoot.put("encantation_spline_ride", legacyTag);

        MinecartEngineState fromLegacy = new MinecartEngineState();
        fromLegacy.load(legacyRoot);
        assertEquals(TrackSegment.Kind.SINGLE_ANCHOR, fromLegacy.trackKind());
        assertEquals(0.5D, fromLegacy.distance(), 1.0E-9D);
    }

    @Test
    void unifiedBlockCooldownsTrackMultipleBlocksAndExpireIndependently() {
        MinecartEngineState state = new MinecartEngineState();
        BlockPos start = new BlockPos(10, 70, 2);
        BlockPos end = new BlockPos(18, 70, 2);
        BlockPos other = new BlockPos(20, 70, 2);

        state.ignoreBlock(start, 2);
        state.ignoreBlock(end, 4);
        // Smaller update must not shorten an existing longer cooldown
        state.ignoreBlock(end, 1);

        assertTrue(state.isBlockIgnored(start));
        assertTrue(state.isBlockIgnored(end));
        assertFalse(state.isBlockIgnored(other));
        assertFalse(state.isBlockIgnored(null));

        state.tickCooldowns();
        assertTrue(state.isBlockIgnored(start));
        assertTrue(state.isBlockIgnored(end));

        state.tickCooldowns();
        assertFalse(state.isBlockIgnored(start), "2-tick cooldown should expire after 2 ticks");
        assertTrue(state.isBlockIgnored(end), "4-tick cooldown should still be active after 2 ticks");

        state.tickCooldowns();
        state.tickCooldowns();
        assertFalse(state.isBlockIgnored(end), "4-tick cooldown should expire after 4 ticks");
    }

    @Test
    void crossDimensionSaveLoadResetsTrackBindingOnDimensionMismatch() {
        MinecartEngineState state = new MinecartEngineState();
        RailPose startPose = RailPose.of(new Vec3(10.5D, 64.0625D, 20.5D), new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D));
        RailPose endPose = RailPose.of(new Vec3(18.5D, 64.0625D, 20.5D), new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D));
        TrackSegment seg = TrackSegment.splineCurve(
                new BlockPos(10, 64, 20),
                new BlockPos(18, 64, 20),
                SplineCurve.createStraight(startPose, endPose),
                true
        );
        state.enterTrack(seg, 3.5D, 0.9D, seg.evaluateAtDistance(3.5D), true);

        CompoundTag root = new CompoundTag();
        state.save(root, "minecraft:overworld");

        // Same dimension reload restores ON_TRACK
        MinecartEngineState sameDim = new MinecartEngineState();
        sameDim.load(root, "minecraft:overworld");
        assertEquals(MinecartEngineState.Mode.ON_TRACK, sameDim.mode());
        assertEquals(new BlockPos(10, 64, 20), sameDim.startPos());
        assertEquals(3.5D, sameDim.distance(), 1.0E-9D);

        // Portal transfer into The Nether rejects Overworld track coordinates
        MinecartEngineState crossDim = new MinecartEngineState();
        crossDim.load(root, "minecraft:the_nether");
        assertEquals(MinecartEngineState.Mode.GROUND, crossDim.mode());
        assertFalse(crossDim.isOnTrack());
        assertEquals(null, crossDim.startPos());
        assertEquals(null, crossDim.endPos());
    }

    @Test
    void holdForUnloadedChunkPreservesDistanceAndSpeed() {
        MinecartEngineState state = new MinecartEngineState();
        TrackSegment seg = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.EAST_WEST);
        state.enterTrack(seg, 0.4D, 1.2D, seg.evaluateAtDistance(0.4D), true);

        state.holdForUnloadedChunk();
        assertEquals(MinecartEngineState.Mode.ON_TRACK, state.mode());
        assertEquals(0.4D, state.distance(), 1.0E-9D);
        assertEquals(0.4D, state.prevDistance(), 1.0E-9D);
        assertEquals(1.2D, state.trackSpeed(), 1.0E-9D);
    }

    @Test
    void pendingClientSyncQueueDefersMutationUntilTickFlushAndHandlesVanillaReset() {
        MinecartEngineState state = new MinecartEngineState();
        TrackSegment seg = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.EAST_WEST);
        state.enterTrack(seg, 0.4D, 0.5D, seg.evaluateAtDistance(0.4D), true);
        int seqBefore = state.stateSeq();

        state.enqueueClientSync(new MinecartEngineState.PendingClientSync(
                MinecartEngineState.Mode.ON_TRACK,
                seqBefore,
                false,
                false,
                TrackSegment.Kind.VANILLA_RAIL,
                seg.startPos(),
                seg.endPos(),
                0.55D,
                0.54D,
                Vec3.ZERO,
                Vec3.ZERO,
                false,
                Vec3.ZERO,
                200,
                true
        ));

        // Mid-tick: nothing mutated yet while queued
        assertTrue(state.hasPendingClientSync());
        assertEquals(0.5D, state.trackSpeed(), 1.0E-9D);
        assertEquals(0, state.containerFillByte());
        assertFalse(state.isActivelyBraking());

        // Start of next 20Hz tick: flush applies sync cleanly
        assertFalse(state.flushPendingClientSync(null, null));
        assertFalse(state.hasPendingClientSync());
        assertEquals(200, state.containerFillByte());
        assertTrue(state.isActivelyBraking());
        assertTrue(state.trackSpeed() > 0.5D && state.trackSpeed() < 0.54D,
                "Small same-segment speed delta should blend smoothly, got " + state.trackSpeed());

        // Vanilla fallback reset queued and flushed returns true and clears engineInitialized
        state.enqueueClientSync(new MinecartEngineState.PendingClientSync(
                MinecartEngineState.Mode.GROUND,
                seqBefore + 1,
                true,
                true,
                TrackSegment.Kind.VANILLA_RAIL,
                BlockPos.ZERO,
                BlockPos.ZERO,
                0.0D,
                0.0D,
                new Vec3(1.0D, 64.0D, 1.0D),
                Vec3.ZERO,
                false,
                Vec3.ZERO,
                0,
                false
        ));
        assertTrue(state.flushPendingClientSync(null, null));
        assertFalse(state.isEngineInitialized());
        assertEquals(MinecartEngineState.Mode.GROUND, state.mode());
    }

    @Test
    void multiSegmentHistoryComputesContinuousLagAcrossSeveralPredictedSeams() {
        MinecartEngineState state = new MinecartEngineState();
        TrackSegment seg0 = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.EAST_WEST);
        TrackSegment seg1 = TrackSegment.vanillaRail(new BlockPos(1, 64, 0), RailShape.EAST_WEST);
        TrackSegment seg2 = TrackSegment.vanillaRail(new BlockPos(2, 64, 0), RailShape.EAST_WEST);
        TrackSegment seg3 = TrackSegment.vanillaRail(new BlockPos(3, 64, 0), RailShape.EAST_WEST);

        state.enterTrack(seg0, 0.8D, 1.2D, seg0.evaluateAtDistance(0.8D), true);
        state.switchPredictedSegment(seg1, false, seg0.arcLength(), true, true);
        state.switchPredictedSegment(seg2, false, seg1.arcLength(), true, true);
        // Enter seg3 in reverse parameterization (at arcLength = 1.0, moving toward 0.0)
        state.switchPredictedSegment(seg3, true, seg2.arcLength(), true, false);
        state.updateTrackProgress(0.75D, -1.2D, seg3.evaluateAtDistance(0.75D), true);

        // Server is still on seg0 at distance 0.7 (0.3 before end of seg0)
        // Intervening: seg1 (1.0) + seg2 (1.0) = 2.0
        // Client past entry on seg3 (entered at 1.0 -> at 0.75) = 0.25
        // Total scalar lag = 0.3 + 2.0 + 0.25 = 2.55 blocks; in seg3's reversed coords -> +2.55
        MinecartEngineState.HistoryLagMatch match = state.computeHistoryLagError(
                seg3.arcLength(),
                TrackSegment.Kind.VANILLA_RAIL,
                seg0.startPos(),
                seg0.endPos(),
                0.7D,
                1.15D
        );
        assertNotNull(match);
        assertEquals(2.55D, match.signedDistanceError(), 1.0E-9D);
        assertEquals(-1.15D, match.mappedServerSpeed(), 1.0E-9D);
    }

    @Test
    void highSpeedStalePacketWindowPreventsRewindDuringLagSpike() {
        MinecartEngineState state = new MinecartEngineState();
        TrackSegment seg0 = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.EAST_WEST);
        state.enterTrack(seg0, 0.9D, 1.4D, seg0.evaluateAtDistance(0.9D), true);
        int seqOnSeg0 = state.stateSeq();

        TrackSegment latest = seg0;
        for (int i = 1; i <= 9; i++) {
            TrackSegment next = TrackSegment.vanillaRail(new BlockPos(i, 64, 0), RailShape.EAST_WEST);
            state.switchPredictedSegment(next, false, latest.arcLength(), true, true);
            latest = next;
        }
        state.updateTrackProgress(0.3D, 1.4D, latest.evaluateAtDistance(0.3D), true);
        int seqOnLatest = state.stateSeq();
        assertEquals(9, seqOnLatest - seqOnSeg0);

        // Delayed packet from seg0 arrives while client is 9 segments ahead at 1.4 b/t (28 b/s)
        state.applyClientSync(
                null, null,
                MinecartEngineState.Mode.ON_TRACK,
                seqOnSeg0,
                false,
                TrackSegment.Kind.VANILLA_RAIL,
                seg0.startPos(), seg0.endPos(),
                0.85D, 1.4D,
                Vec3.ZERO, Vec3.ZERO, false, Vec3.ZERO,
                0, false
        );

        assertEquals(latest.startPos(), state.startPos(), "High-speed lag spike must not rewind client to old segment");
        assertEquals(seqOnLatest, state.stateSeq());
    }

    @Test
    void predictedSeamPreservesResidualDistanceErrorWithSignAdjustment() {
        MinecartEngineState state = new MinecartEngineState();
        TrackSegment seg0 = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.EAST_WEST);
        TrackSegment seg1 = TrackSegment.vanillaRail(new BlockPos(1, 64, 0), RailShape.EAST_WEST);
        TrackSegment seg2 = TrackSegment.vanillaRail(new BlockPos(2, 64, 0), RailShape.EAST_WEST);

        state.enterTrack(seg0, 0.5D, 0.4D, seg0.evaluateAtDistance(0.5D), true);
        // Same-segment sync puts server +0.30 ahead of client
        state.applyClientSync(
                null, null,
                MinecartEngineState.Mode.ON_TRACK,
                state.stateSeq(),
                false,
                TrackSegment.Kind.VANILLA_RAIL,
                seg0.startPos(), seg0.endPos(),
                0.8D, 0.4D,
                Vec3.ZERO, Vec3.ZERO, false, Vec3.ZERO,
                0, false
        );

        // Cross same-direction seam: positive residual error stays positive
        state.switchPredictedSegment(seg1, false, seg0.arcLength(), true, true);
        double corrSameDir = state.consumeClientDistanceCorrection(0.4D);
        assertTrue(corrSameDir > 0.0D, "Same-direction seam should preserve positive distance error, got " + corrSameDir);

        // Cross reversed-parameterization seam: residual error flips negative
        state.switchPredictedSegment(seg2, true, seg1.arcLength(), true, false);
        double corrFlipped = state.consumeClientDistanceCorrection(0.4D);
        assertTrue(corrFlipped < 0.0D, "Reversed seam should flip residual distance error sign, got " + corrFlipped);
    }

    @Test
    void reconcileTrackSpeedBlendsSmallDeltasAndSnapsOnReversalStopOrLargeJump() {
        MinecartEngineState state = new MinecartEngineState();
        TrackSegment seg = TrackSegment.vanillaRail(new BlockPos(0, 64, 0), RailShape.EAST_WEST);
        state.enterTrack(seg, 0.5D, 0.40D, seg.evaluateAtDistance(0.5D), true);

        // Small delta within deadband blends smoothly instead of snapping
        state.reconcileTrackSpeed(0.44D, 0.05D);
        assertEquals(0.414D, state.trackSpeed(), 1.0E-6D);

        // Large jump (> 0.08) snaps immediately (e.g. powered rail boost / hard bump)
        state.reconcileTrackSpeed(0.60D, 0.05D);
        assertEquals(0.60D, state.trackSpeed(), 1.0E-9D);

        // Sign reversal snaps immediately (e.g. bumper bounce)
        state.reconcileTrackSpeed(-0.04D, 0.05D);
        assertEquals(-0.04D, state.trackSpeed(), 1.0E-9D);

        // Full stop snaps immediately to 0
        state.reconcileTrackSpeed(0.0D, 0.0D);
        assertEquals(0.0D, state.trackSpeed(), 1.0E-9D);
    }
}
