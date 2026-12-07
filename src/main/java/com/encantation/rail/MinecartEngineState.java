package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Unified 3-mode state container ({@link Mode#ON_TRACK}, {@link Mode#AIRBORNE}, {@link Mode#GROUND})
 * for each {@link AbstractMinecart}, providing a single full-3D orientation pipeline, revision-keyed
 * {@link TrackSegment} caching, monotonic packet sequencing, and gentle deadband convergence.
 */
public final class MinecartEngineState {
    public enum Mode {
        ON_TRACK(0),
        AIRBORNE(1),
        GROUND(2);

        private final byte id;

        Mode(int id) {
            this.id = (byte) id;
        }

        public byte id() {
            return this.id;
        }

        public static Mode fromId(byte id) {
            return switch (id) {
                case 0 -> ON_TRACK;
                case 1 -> AIRBORNE;
                case 2 -> GROUND;
                default -> GROUND;
            };
        }
    }

    public record PendingClientSync(
            Mode mode,
            int seq,
            boolean snap,
            boolean vanillaFallbackReset,
            TrackSegment.Kind trackKind,
            BlockPos startPos,
            BlockPos endPos,
            double distance,
            double speed,
            Vec3 pos,
            Vec3 vel,
            boolean hasExitUp,
            Vec3 exitUp,
            int containerFillByte,
            boolean activelyBraking
    ) {
    }

    private record ExitedSegmentRecord(
            TrackSegment.Kind kind,
            BlockPos startPos,
            BlockPos endPos,
            double arcLength,
            boolean exitedForward,
            boolean nextEnteredForward
    ) {
        boolean matches(TrackSegment.Kind kind, BlockPos startPos, BlockPos endPos) {
            return this.kind == kind && this.startPos.equals(startPos) && this.endPos.equals(endPos);
        }
    }

    private record ForwardTrackMatch(double signedDistanceError, boolean serverMovingSameDirection, double mappedServerSpeed) {
    }

    record HistoryLagMatch(double signedDistanceError, double mappedServerSpeed) {
    }

    static final double HARD_SNAP_DISTANCE_ERROR = 2.5D;
    static final double AIRBORNE_HARD_SNAP_ERROR = 3.0D;
    private static final int MAX_RECENT_EXITED_SEGMENTS = 12;
    private static final int MAX_FORWARD_PROBE_HOPS = 8;
    private static final int MAX_PENDING_CLIENT_SYNCS = 8;
    private static final double SPEED_SNAP_DIFF_THRESHOLD = 0.08D;
    private static final double SPEED_BLEND_ALPHA = 0.35D;
    private static final double DEADBAND_BASE = 0.14D;
    private static final double DEADBAND_SPEED_FACTOR = 1.15D;
    private static final double DEADBAND_BLEED_RATE = 0.05D;
    private static final double EXCESS_CONVERGENCE_RATE = 0.20D;
    private static final double MAX_CORRECTION_BASE = 0.08D;
    private static final double MAX_CORRECTION_SPEED_FACTOR = 0.35D;
    private static final double AIR_DEADBAND_BASE = 0.18D;
    private static final double AIR_DEADBAND_SPEED_FACTOR = 0.90D;
    private static final double AIR_DEADBAND_BLEED_RATE = 0.06D;
    private static final double AIR_EXCESS_CONVERGENCE_RATE = 0.25D;
    private static final double AIR_MAX_CORRECTION_BASE = 0.12D;
    private static final double AIR_MAX_CORRECTION_SPEED_FACTOR = 0.40D;
    private static final double CONTINUOUS_SEAM_MAX_GAP_SQ = 6.25D;
    private static final float AIRBORNE_ORIENT_SLERP_ALPHA = 0.35F;
    private static final float VANILLA_RAIL_ORIENT_SLERP_ALPHA = 0.45F;
    private static final int EXIT_TILT_BLEND_TICKS = 6;
    private static final Quaternionf IDENTITY = new Quaternionf();

    private Mode mode = Mode.GROUND;
    private boolean engineInitialized;
    private int stateSeq;
    private int syncTickCounter;

    // ON_TRACK segment state.
    private TrackSegment.Kind trackKind = TrackSegment.Kind.VANILLA_RAIL;
    @Nullable
    private BlockPos startPos;
    @Nullable
    private BlockPos endPos;
    private double prevDistance;
    private double distance;
    private boolean prevTickCrossedSeam;
    private double trackSpeed;
    private Vec3 lastWorldTangent = new Vec3(0.0D, 0.0D, 1.0D);
    private Vec3 lastTrackUp = new Vec3(0.0D, 1.0D, 0.0D);

    // Per-segment resolved cache invalidated on segment switch, vanilla RailShape change, or anchor meshRevision change.
    @Nullable
    private Level cachedLevel;
    @Nullable
    private TrackSegment cachedSegment;
    @Nullable
    private RailShape cachedVanillaShape;
    private int cachedStartRevision = Integer.MIN_VALUE;
    private int cachedEndRevision = Integer.MIN_VALUE;

    // Recent exited segments remembered on client (newest first) so delayed server packets never rewind seams.
    private final Deque<ExitedSegmentRecord> recentExitedSegments = new ArrayDeque<>(MAX_RECENT_EXITED_SEGMENTS);

    // Incoming client sync payloads buffered until the start of the next 20Hz client tick.
    private final Deque<PendingClientSync> pendingClientSyncs = new ArrayDeque<>(4);

    // Client-side deadband reconciliation residuals.
    private double clientDistanceError;
    private Vec3 clientPosError = Vec3.ZERO;

    // Unified 3D orientation pipeline (all 3 modes: yRot=90, xRot=0).
    private boolean flipVisualForward;
    private final Quaternionf prevOrientation = new Quaternionf();
    private final Quaternionf currOrientation = new Quaternionf();
    private float prevTrackedMcYawRad;
    private float currTrackedMcYawRad;
    private boolean orientationInitialized;
    private double lastHorizDirX;
    private double lastHorizDirZ = 1.0D;

    // Smooth visual/camera tilt blend-out after leaving a tilted/inverted spline.
    private final Quaternionf exitTiltStart = new Quaternionf();
    private int prevExitTiltRemaining;
    private int exitTiltTicksRemaining;
    private boolean exitTiltCenterPivoted;

    // Unified per-block capture/reentry/derail cooldowns (in ticks) & stall tracking.
    private final Map<BlockPos, Integer> blockCooldowns = new HashMap<>(4);
    private int stallTicks;

    // Synced container fill level (0..255), queued horse-charged jump, jump cooldown, and braking/spark state.
    private int containerFillByte;
    private float pendingJumpScale;
    private int jumpCooldownTicks;
    private boolean activelyBraking;
    private long lastClientLandingSparkGameTime = Long.MIN_VALUE;

    // Transient per-game-tick guards for front-to-back train stepping and client projection.
    private long lastEngineTickGameTime = Long.MIN_VALUE;
    private boolean engineTickInProgress;

    public Mode mode() {
        return this.mode;
    }

    public boolean hasTickedAt(long gameTime) {
        return this.lastEngineTickGameTime == gameTime;
    }

    public boolean isTickInProgress() {
        return this.engineTickInProgress;
    }

    void beginEngineTick(long gameTime) {
        this.lastEngineTickGameTime = gameTime;
        this.engineTickInProgress = true;
    }

    void endEngineTick() {
        this.engineTickInProgress = false;
    }

    public boolean isOnTrack() {
        return this.mode == Mode.ON_TRACK;
    }

    public boolean isOnSpline() {
        return this.mode == Mode.ON_TRACK && this.trackKind.isSplineType();
    }

    public boolean isAirborne() {
        return this.mode == Mode.AIRBORNE;
    }

    public boolean isGround() {
        return this.mode == Mode.GROUND;
    }

    public boolean isEngineInitialized() {
        return this.engineInitialized;
    }

    void markEngineInitialized() {
        this.engineInitialized = true;
    }

    public int stateSeq() {
        return this.stateSeq;
    }

    public TrackSegment.Kind trackKind() {
        return this.trackKind;
    }

    @Nullable
    public BlockPos startPos() {
        return this.startPos;
    }

    @Nullable
    public BlockPos endPos() {
        return this.endPos;
    }

    public double distance() {
        return this.distance;
    }

    public double prevDistance() {
        return this.prevDistance;
    }

    public double trackSpeed() {
        return this.trackSpeed;
    }

    void setTrackSpeed(double speed) {
        this.trackSpeed = speed;
    }

    public Vec3 lastWorldTangent() {
        return this.lastWorldTangent;
    }

    public Vec3 lastTrackUp() {
        return this.lastTrackUp;
    }

    public double clientDistanceError() {
        return this.clientDistanceError;
    }

    public Vec3 clientPosError() {
        return this.clientPosError;
    }

    public boolean isOrientationInitialized() {
        return this.orientationInitialized;
    }

    public boolean isVisualForwardFlipped() {
        return this.flipVisualForward;
    }

    /**
     * When {@code ON_TRACK}, cart rotates around its wheel contact origin {@code (0, 0, 0)}.
     * When {@code AIRBORNE} or {@code GROUND}, cart rotates around its visual center {@code (0, 0.35, 0)}
     * so ceiling/wall exits shift the hitbox out of solid blocks with zero visual pop.
     */
    public boolean isPivotAtCenter() {
        return this.mode != Mode.ON_TRACK;
    }

    /**
     * Camera &amp; passenger body tilt/turning applies uniformly on all engine-managed rails
     * (both 3D spline rails and vanilla straight/curved/ascending rails) for seamless transitions.
     */
    public boolean shouldTiltCamera() {
        return this.mode == Mode.ON_TRACK && this.orientationInitialized;
    }

    public boolean isExitTiltBlending() {
        return !shouldTiltCamera() && (this.prevExitTiltRemaining > 0 || this.exitTiltTicksRemaining > 0);
    }

    public boolean isExitTiltCenterPivoted() {
        return this.exitTiltCenterPivoted;
    }

    public boolean isBlockIgnored(@Nullable BlockPos pos) {
        if (pos == null || this.blockCooldowns.isEmpty()) {
            return false;
        }
        Integer remaining = this.blockCooldowns.get(pos);
        return remaining != null && remaining > 0;
    }

    public void ignoreBlock(@Nullable BlockPos pos, int ticks) {
        if (pos == null || ticks <= 0) {
            return;
        }
        this.blockCooldowns.merge(pos.immutable(), ticks, Math::max);
    }

    public int stallTicks() {
        return this.stallTicks;
    }

    public void setStallTicks(int stallTicks) {
        this.stallTicks = Math.max(0, stallTicks);
    }

    public int containerFillByte() {
        return this.containerFillByte;
    }

    public boolean setContainerFillByte(int fillByte) {
        int clamped = Mth.clamp(fillByte, 0, 255);
        if (this.containerFillByte == clamped) {
            return false;
        }
        this.containerFillByte = clamped;
        return true;
    }

    public double containerFillRatio() {
        return MinecartMomentumPhysics.dequantizeFillRatio(this.containerFillByte);
    }

    public int jumpCooldownTicks() {
        return this.jumpCooldownTicks;
    }

    public void setJumpCooldownTicks(int ticks) {
        this.jumpCooldownTicks = Math.max(0, ticks);
    }

    public void queuePendingJump(float jumpScale) {
        if (Float.isFinite(jumpScale) && jumpScale > 0.0F) {
            this.pendingJumpScale = Mth.clamp(jumpScale, 0.0F, 1.0F);
        }
    }

    public float consumePendingJump() {
        float queued = this.pendingJumpScale;
        this.pendingJumpScale = 0.0F;
        return queued;
    }

    public void clearPendingJump() {
        this.pendingJumpScale = 0.0F;
    }

    public boolean isActivelyBraking() {
        return this.activelyBraking;
    }

    public void setActivelyBraking(boolean activelyBraking) {
        this.activelyBraking = activelyBraking;
    }

    public boolean tryMarkClientLandingSparks(long gameTime) {
        if (this.lastClientLandingSparkGameTime != Long.MIN_VALUE
                && Math.abs(gameTime - this.lastClientLandingSparkGameTime) < 3L) {
            return false;
        }
        this.lastClientLandingSparkGameTime = gameTime;
        return true;
    }

    public void tickCooldowns() {
        if (this.jumpCooldownTicks > 0) {
            this.jumpCooldownTicks--;
        }
        if (this.blockCooldowns.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<BlockPos, Integer>> it = this.blockCooldowns.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Integer> entry = it.next();
            int next = entry.getValue() - 1;
            if (next <= 0) {
                it.remove();
            } else {
                entry.setValue(next);
            }
        }
    }

    public void tickExitTiltBlend() {
        this.prevExitTiltRemaining = this.exitTiltTicksRemaining;
        if (this.exitTiltTicksRemaining > 0) {
            this.exitTiltTicksRemaining--;
        }
    }

    public boolean shouldSyncThisTick() {
        return (++this.syncTickCounter % 2) == 0;
    }

    @Nullable
    public TrackSegment resolveTrackSegment(Level level, @Nullable AbstractMinecart cart) {
        if (this.mode != Mode.ON_TRACK || level == null || this.startPos == null || !level.isLoaded(this.startPos)) {
            invalidateSegmentCache();
            return null;
        }
        if (this.trackKind == TrackSegment.Kind.VANILLA_RAIL) {
            BlockState blockState = level.getBlockState(this.startPos);
            if (!BaseRailBlock.isRail(blockState)) {
                invalidateSegmentCache();
                return null;
            }
            RailShape shape = ((BaseRailBlock) blockState.getBlock())
                    .getRailDirection(blockState, level, this.startPos, cart);
            if (this.cachedSegment != null
                    && this.cachedLevel == level
                    && this.cachedVanillaShape == shape
                    && this.cachedSegment.kind() == TrackSegment.Kind.VANILLA_RAIL
                    && this.startPos.equals(this.cachedSegment.startPos())) {
                return this.cachedSegment;
            }
            TrackSegment seg = TrackSegment.vanillaRail(this.startPos, shape);
            this.cachedLevel = level;
            this.cachedSegment = seg;
            this.cachedVanillaShape = shape;
            this.cachedStartRevision = Integer.MIN_VALUE;
            this.cachedEndRevision = Integer.MIN_VALUE;
            return seg;
        }

        if (!(level.getBlockEntity(this.startPos) instanceof SplineRailAnchorBlockEntity startBe)) {
            invalidateSegmentCache();
            return null;
        }
        if (this.trackKind == TrackSegment.Kind.SPLINE_CURVE
                && this.endPos != null
                && !level.isClientSide
                && !startBe.verifyOrPruneLoadedPartner(this.endPos)) {
            invalidateSegmentCache();
            return null;
        }
        int startRev = startBe.getMeshRevision();
        int endRev = Integer.MIN_VALUE;
        if (this.trackKind == TrackSegment.Kind.STRAIGHT_LINK && this.endPos != null && !this.startPos.equals(this.endPos)) {
            if (!level.isLoaded(this.endPos)
                    || !(level.getBlockEntity(this.endPos) instanceof SplineRailAnchorBlockEntity endBe)) {
                invalidateSegmentCache();
                return null;
            }
            endRev = endBe.getMeshRevision();
        }
        if (this.cachedSegment != null
                && this.cachedLevel == level
                && this.cachedSegment.kind() == this.trackKind
                && this.cachedStartRevision == startRev
                && this.cachedEndRevision == endRev) {
            return this.cachedSegment;
        }

        TrackSegment resolved = TrackSegment.resolve(level, this.trackKind, this.startPos, this.endPos, cart);
        if (resolved == null) {
            invalidateSegmentCache();
            return null;
        }
        this.cachedLevel = level;
        this.cachedSegment = resolved;
        this.cachedVanillaShape = null;
        this.cachedStartRevision = startRev;
        this.cachedEndRevision = endRev;
        return resolved;
    }

    /**
     * Returns {@code true} when {@link #resolveTrackSegment} cannot resolve solely because a
     * required chunk is currently unloaded (as opposed to the rail block being broken).
     */
    public boolean isWaitingForUnloadedTrackChunk(@Nullable Level level) {
        if (this.mode != Mode.ON_TRACK || level == null) {
            return false;
        }
        if (this.startPos != null && !level.isLoaded(this.startPos)) {
            return true;
        }
        return this.trackKind == TrackSegment.Kind.STRAIGHT_LINK
                && this.endPos != null
                && !this.endPos.equals(this.startPos)
                && !level.isLoaded(this.endPos);
    }

    /**
     * Freezes interpolation state in place for one tick while waiting on an unloaded chunk,
     * preserving {@link #trackSpeed()} so the cart resumes cleanly once the chunk loads.
     */
    public void holdForUnloadedChunk() {
        this.prevDistance = this.distance;
        this.prevTickCrossedSeam = false;
        clearPreviousSegment();
        this.prevOrientation.set(this.currOrientation);
    }

    public void invalidateSegmentCache() {
        this.cachedLevel = null;
        this.cachedSegment = null;
        this.cachedVanillaShape = null;
        this.cachedStartRevision = Integer.MIN_VALUE;
        this.cachedEndRevision = Integer.MIN_VALUE;
    }

    /**
     * Evaluates the smooth curve-locked 3D position along the current {@link TrackSegment} at
     * {@code partialTick} when the cart remained on a single segment during the last tick.
     */
    @Nullable
    public Vec3 getInterpolatedTrackPosition(Level level, @Nullable AbstractMinecart cart, float partialTick) {
        if (this.mode != Mode.ON_TRACK || this.prevTickCrossedSeam) {
            return null;
        }
        TrackSegment seg = resolveTrackSegment(level, cart);
        if (seg == null) {
            return null;
        }
        double arcLength = seg.arcLength();
        if (this.prevDistance < 0.0D || this.distance < 0.0D
                || this.prevDistance > arcLength || this.distance > arcLength) {
            return null;
        }
        double d = Mth.lerp(Mth.clamp(partialTick, 0.0F, 1.0F), this.prevDistance, this.distance);
        return seg.evaluateAtDistance(d).position();
    }

    /**
     * Enters a {@link TrackSegment} (either freshly from air/ground, on spawn, or via crisp landing
     * snap), initializing or seamlessly continuing orientation.
     */
    public void enterTrack(
            TrackSegment segment,
            double distance,
            double speed,
            SplineCurve.Frame initialFrame,
            boolean snap
    ) {
        boolean wasOnTrack = this.mode == Mode.ON_TRACK && this.orientationInitialized;
        clearExitTiltBlend();

        this.mode = Mode.ON_TRACK;
        this.engineInitialized = true;
        this.stateSeq++;
        this.trackKind = segment.kind();
        this.startPos = segment.startPos();
        this.endPos = segment.endPos();
        this.prevDistance = distance;
        this.distance = distance;
        this.prevTickCrossedSeam = true;
        this.trackSpeed = speed;
        this.lastWorldTangent = initialFrame.forward();
        this.lastTrackUp = initialFrame.up();
        updateLastHorizDir(initialFrame.forward(), speed);
        this.syncTickCounter = 0;
        this.clientDistanceError = 0.0D;
        this.clientPosError = Vec3.ZERO;
        this.stallTicks = 0;
        clearPreviousSegment();
        invalidateSegmentCache();

        if (!wasOnTrack || snap) {
            initializeOrientation(initialFrame.orientation(), speed);
        } else {
            updateFlipForSeam(initialFrame.forward());
            updateCurrOrientationWithoutAdvancingPrev(initialFrame.orientation());
        }
    }

    void switchServerSegment(TrackSegment nextSeg, boolean nextFlip) {
        clearExitTiltBlend();
        this.stateSeq++;
        this.trackKind = nextSeg.kind();
        this.startPos = nextSeg.startPos();
        this.endPos = nextSeg.endPos();
        invalidateSegmentCache();
        this.prevTickCrossedSeam = true;
        this.syncTickCounter = 0;
        this.flipVisualForward = nextFlip;
    }

    void switchPredictedSegment(
            TrackSegment nextSeg,
            boolean nextFlip,
            double prevArcLength,
            boolean prevExitedForward,
            boolean nextEnteredForward
    ) {
        clearExitTiltBlend();
        if (this.startPos != null && this.endPos != null) {
            this.recentExitedSegments.addFirst(new ExitedSegmentRecord(
                    this.trackKind,
                    this.startPos,
                    this.endPos,
                    prevArcLength,
                    prevExitedForward,
                    nextEnteredForward
            ));
            while (this.recentExitedSegments.size() > MAX_RECENT_EXITED_SEGMENTS) {
                this.recentExitedSegments.removeLast();
            }
        }

        this.stateSeq++;
        this.trackKind = nextSeg.kind();
        this.startPos = nextSeg.startPos();
        this.endPos = nextSeg.endPos();
        invalidateSegmentCache();
        this.prevTickCrossedSeam = true;
        if (prevExitedForward != nextEnteredForward) {
            this.clientDistanceError = -this.clientDistanceError;
        }
        this.flipVisualForward = nextFlip;
    }

    public void updateTrackProgress(double distance, double speed, SplineCurve.Frame frame, boolean crossedSeam) {
        this.prevDistance = crossedSeam ? distance : this.distance;
        this.distance = distance;
        this.prevTickCrossedSeam = crossedSeam;
        this.trackSpeed = speed;
        this.lastWorldTangent = frame.forward();
        this.lastTrackUp = frame.up();
        updateLastHorizDir(frame.forward(), speed);
        advanceOrientationTick(frame.orientation());
    }

    /**
     * Transitions from {@code ON_TRACK} or {@code GROUND} into {@link Mode#AIRBORNE}, preserving
     * exact exit orientation so center-pivoted airborne rendering has zero pop even on ceiling exits.
     */
    public void transitionToAirborne(Vec3 exitVel, @Nullable Vec3 exitUp) {
        boolean wasSpline = shouldTiltCamera();
        if (wasSpline) {
            captureExitTiltFromCurrent(true);
        }
        this.mode = Mode.AIRBORNE;
        this.engineInitialized = true;
        this.stateSeq++;
        clearTrackFields();
        this.clientPosError = Vec3.ZERO;
        this.syncTickCounter = 0;
        this.stallTicks = 0;
        this.pendingJumpScale = 0.0F;
        this.activelyBraking = false;
        updateLastHorizDir(exitVel, 1.0D);

        if (!this.orientationInitialized) {
            if (exitUp != null && exitUp.lengthSqr() > 1.0E-4D) {
                initializeFromExitUpAndVel(exitUp, exitVel);
            } else {
                MinecartMomentumPhysics.computeBallisticOrientation(
                        exitVel, this.lastHorizDirX, this.lastHorizDirZ, this.currOrientation
                );
                this.prevOrientation.set(this.currOrientation);
                this.orientationInitialized = true;
            }
        } else {
            // Keep exact exit orientation at t=0 so center-pivoted airborne pose matches last ON_TRACK frame!
            this.prevOrientation.set(this.currOrientation);
        }
    }

    /**
     * Transitions into {@link Mode#GROUND}, snapping orientation upright when landing from air.
     */
    public void transitionToGround(Vec3 vel, boolean snapUpright) {
        boolean wasSpline = shouldTiltCamera();
        if (wasSpline) {
            captureExitTiltFromCurrent(true);
        }
        this.mode = Mode.GROUND;
        this.engineInitialized = true;
        this.stateSeq++;
        clearTrackFields();
        this.clientPosError = Vec3.ZERO;
        this.syncTickCounter = 0;
        this.stallTicks = 0;
        this.pendingJumpScale = 0.0F;
        this.activelyBraking = false;
        updateLastHorizDir(vel, 1.0D);

        Quaternionf target = MinecartMomentumPhysics.computeUprightOrientation(
                this.lastHorizDirX, this.lastHorizDirZ, new Quaternionf()
        );
        if (!this.orientationInitialized || snapUpright) {
            this.currOrientation.set(target);
            this.prevOrientation.set(target);
            this.orientationInitialized = true;
        } else {
            this.prevOrientation.set(this.currOrientation);
            this.currOrientation.slerp(target, 0.55F);
        }
    }

    /**
     * Advances orientation smoothly each tick while in {@link Mode#AIRBORNE} or {@link Mode#GROUND}.
     */
    public void updateFreeOrientation(Vec3 velocity, boolean airborne) {
        if (velocity.horizontalDistanceSqr() > 1.0E-4D) {
            updateLastHorizDir(velocity, 1.0D);
        }
        Quaternionf target = airborne
                ? MinecartMomentumPhysics.computeBallisticOrientation(
                        velocity, this.lastHorizDirX, this.lastHorizDirZ, new Quaternionf())
                : MinecartMomentumPhysics.computeUprightOrientation(
                        this.lastHorizDirX, this.lastHorizDirZ, new Quaternionf());

        if (!this.orientationInitialized) {
            this.currOrientation.set(target);
            this.prevOrientation.set(target);
            this.orientationInitialized = true;
            return;
        }
        this.prevOrientation.set(this.currOrientation);
        // Ensure shortest-path slerp (positive dot product) so inverted carts roll cleanly upright.
        if (this.currOrientation.dot(target) < 0.0F) {
            target.mul(-1.0F);
        }
        float alpha = airborne ? AIRBORNE_ORIENT_SLERP_ALPHA : 0.50F;
        this.currOrientation.slerp(target, alpha).normalize();
    }

    /**
     * Resets engine state back to vanilla control (only used when momentum physics is disabled and
     * a cart exits a spline rail back onto vanilla rails/ground).
     */
    public void resetToVanilla() {
        if (shouldTiltCamera()) {
            captureExitTiltFromCurrent(true);
        }
        this.mode = Mode.GROUND;
        this.engineInitialized = false;
        clearTrackFields();
        this.clientPosError = Vec3.ZERO;
        this.orientationInitialized = false;
        this.flipVisualForward = false;
        this.stallTicks = 0;
        this.pendingJumpScale = 0.0F;
        this.activelyBraking = false;
    }

    public void enqueueClientSync(PendingClientSync sync) {
        if (sync.vanillaFallbackReset()) {
            this.pendingClientSyncs.clear();
            this.pendingClientSyncs.addLast(sync);
            return;
        }
        while (this.pendingClientSyncs.size() >= MAX_PENDING_CLIENT_SYNCS) {
            this.pendingClientSyncs.removeFirst();
        }
        this.pendingClientSyncs.addLast(sync);
    }

    public boolean hasPendingClientSync() {
        return !this.pendingClientSyncs.isEmpty();
    }

    /**
     * Drains all buffered server sync packets at the start of a 20Hz client tick (right after
     * {@code setOldPosAndRot()} and right before {@code MinecartEngine.tickClient}), preventing
     * mid-tick packet arrivals from mutating interpolation state between render frames.
     *
     * @return {@code true} if the final applied packet was a {@code vanillaFallbackReset} so the
     *         caller should let vanilla handle this tick.
     */
    public boolean flushPendingClientSync(@Nullable AbstractMinecart cart, @Nullable Level level) {
        if (this.pendingClientSyncs.isEmpty()) {
            return false;
        }
        boolean appliedVanillaReset = false;
        while (!this.pendingClientSyncs.isEmpty()) {
            PendingClientSync sync = this.pendingClientSyncs.pollFirst();
            if (sync.vanillaFallbackReset()) {
                resetToVanilla();
                if (cart != null) {
                    cart.setPos(sync.pos().x, sync.pos().y, sync.pos().z);
                    cart.setDeltaMovement(sync.vel());
                }
                appliedVanillaReset = true;
                continue;
            }
            appliedVanillaReset = false;
            applyClientSync(
                    cart,
                    level,
                    sync.mode(),
                    sync.seq(),
                    sync.snap(),
                    sync.trackKind(),
                    sync.startPos(),
                    sync.endPos(),
                    sync.distance(),
                    sync.speed(),
                    sync.pos(),
                    sync.vel(),
                    sync.hasExitUp(),
                    sync.exitUp(),
                    sync.containerFillByte(),
                    sync.activelyBraking()
            );
        }
        return appliedVanillaReset;
    }

    /**
     * Applies an authoritative server sync packet on the client across all 3 modes.
     */
    public void applyClientSync(
            @Nullable AbstractMinecart cart,
            @Nullable Level level,
            Mode serverMode,
            int serverSeq,
            boolean snap,
            TrackSegment.Kind serverTrackKind,
            BlockPos serverStartPos,
            BlockPos serverEndPos,
            double serverDistance,
            double serverSpeed,
            Vec3 serverPos,
            Vec3 serverVel,
            boolean hasExitUp,
            Vec3 exitUp,
            int serverContainerFillByte,
            boolean serverActivelyBraking
    ) {
        this.engineInitialized = true;
        this.containerFillByte = Mth.clamp(serverContainerFillByte, 0, 255);
        this.activelyBraking = serverActivelyBraking;

        // Ignore slightly stale packets when client prediction is ahead on a sequence-numbered seam.
        if (!snap && serverSeq > 0 && serverSeq < this.stateSeq) {
            double absSpeed = Math.max(Math.abs(serverSpeed), Math.abs(this.trackSpeed));
            double hardSnapDist = Math.max(HARD_SNAP_DISTANCE_ERROR, absSpeed * 8.0D);
            if (this.mode == Mode.ON_TRACK && serverMode == Mode.ON_TRACK && !this.recentExitedSegments.isEmpty()) {
                TrackSegment currSeg = resolveTrackSegment(level, cart);
                if (currSeg != null) {
                    HistoryLagMatch lagMatch = computeHistoryLagError(
                            currSeg.arcLength(),
                            serverTrackKind,
                            serverStartPos,
                            serverEndPos,
                            serverDistance,
                            serverSpeed
                    );
                    if (lagMatch != null && Math.abs(lagMatch.signedDistanceError()) <= hardSnapDist) {
                        this.clientDistanceError = lagMatch.signedDistanceError();
                        reconcileTrackSpeed(lagMatch.mappedServerSpeed(), lagMatch.signedDistanceError());
                        return;
                    }
                }
            }
            int maxStaleSeq = Math.min(16, Math.max(6, (int) Math.ceil(absSpeed * 8.0D) + 2));
            if (this.stateSeq - serverSeq <= maxStaleSeq) {
                return;
            }
        }

        if (serverMode == Mode.ON_TRACK) {
            applyClientOnTrackSync(
                    cart, level, serverSeq, snap, serverTrackKind, serverStartPos, serverEndPos,
                    serverDistance, serverSpeed
            );
            return;
        }

        applyClientFreeSync(cart, serverMode, serverSeq, snap, serverPos, serverVel, hasExitUp, exitUp);
    }

    @Nullable
    HistoryLagMatch computeHistoryLagError(
            double currArcLength,
            TrackSegment.Kind serverKind,
            BlockPos serverStartPos,
            BlockPos serverEndPos,
            double serverDistance,
            double serverSpeed
    ) {
        ExitedSegmentRecord newest = this.recentExitedSegments.peekFirst();
        if (newest == null) {
            return null;
        }
        boolean currEnteredForward = newest.nextEnteredForward();
        double clientPastEntry = currEnteredForward
                ? Math.max(0.0D, this.distance)
                : Math.max(0.0D, currArcLength - this.distance);

        double interveningArc = 0.0D;
        for (ExitedSegmentRecord rec : this.recentExitedSegments) {
            if (rec.matches(serverKind, serverStartPos, serverEndPos)) {
                double serverBeforeExit = rec.exitedForward()
                        ? Math.max(0.0D, rec.arcLength() - serverDistance)
                        : Math.max(0.0D, serverDistance);
                double totalLag = -(serverBeforeExit + interveningArc + clientPastEntry);
                double signedLagErr = currEnteredForward ? totalLag : -totalLag;
                double alongPathSpeed = rec.exitedForward() ? serverSpeed : -serverSpeed;
                double mappedServerSpeed = currEnteredForward ? alongPathSpeed : -alongPathSpeed;
                return new HistoryLagMatch(signedLagErr, mappedServerSpeed);
            }
            interveningArc += rec.arcLength();
        }
        return null;
    }

    @Nullable
    private ForwardTrackMatch probeAheadToServerSegment(
            @Nullable AbstractMinecart cart,
            Level level,
            TrackSegment currSeg,
            TrackSegment.Kind serverKind,
            BlockPos serverStartPos,
            BlockPos serverEndPos,
            double serverDistance,
            double serverSpeed,
            double maxProbeDist
    ) {
        if (Math.abs(this.trackSpeed) <= 1.0E-4D) {
            return null;
        }
        boolean probeForward = this.trackSpeed >= 0.0D;
        double accumulatedDist = probeForward
                ? Math.max(0.0D, currSeg.arcLength() - this.distance)
                : Math.max(0.0D, this.distance);
        double probeSpeedMag = Math.max(Math.abs(this.trackSpeed), Math.abs(serverSpeed));

        TrackSegment walkSeg = currSeg;
        boolean walkForward = probeForward;
        for (int hop = 0; hop < MAX_FORWARD_PROBE_HOPS && accumulatedDist <= maxProbeDist; hop++) {
            double exitDist = walkForward ? walkSeg.arcLength() : 0.0D;
            SplineCurve.Frame exitFrame = walkSeg.evaluateAtDistance(exitDist);
            Vec3 exitDir = walkForward ? exitFrame.forward() : exitFrame.forward().scale(-1.0D);
            TrackSegment.NextSegment next = TrackSegment.findNext(
                    level,
                    walkSeg,
                    walkForward,
                    exitFrame.position(),
                    exitDir,
                    exitFrame.up(),
                    probeSpeedMag,
                    null,
                    cart,
                    this
            );
            if (next == null || next.derailedCorner() || next.segment() == null) {
                return null;
            }
            TrackSegment nextSeg = next.segment();
            boolean nextEnteredForward = MinecartEngine.resolveEntryForward(nextSeg, exitFrame.position(), exitDir);
            if (nextSeg.kind() == serverKind
                    && nextSeg.startPos().equals(serverStartPos)
                    && nextSeg.endPos().equals(serverEndPos)) {
                double serverDistIntoNext = nextEnteredForward
                        ? Math.max(0.0D, serverDistance)
                        : Math.max(0.0D, nextSeg.arcLength() - serverDistance);
                double totalAhead = accumulatedDist + serverDistIntoNext;
                double signedErr = probeForward ? totalAhead : -totalAhead;
                double alongPathSpeed = nextEnteredForward ? serverSpeed : -serverSpeed;
                double mappedSpeed = probeForward ? alongPathSpeed : -alongPathSpeed;
                boolean sameDir = alongPathSpeed >= -1.0E-4D;
                return new ForwardTrackMatch(signedErr, sameDir, mappedSpeed);
            }
            accumulatedDist += nextSeg.arcLength();
            walkSeg = nextSeg;
            walkForward = nextEnteredForward;
        }
        return null;
    }

    void reconcileTrackSpeed(double targetSpeed, double distError) {
        if (!Double.isFinite(targetSpeed)) {
            return;
        }
        double diff = Math.abs(targetSpeed - this.trackSpeed);
        boolean signChanged = (targetSpeed > 1.0E-4D && this.trackSpeed < -1.0E-4D)
                || (targetSpeed < -1.0E-4D && this.trackSpeed > 1.0E-4D);
        boolean stopped = Math.abs(targetSpeed) <= 1.0E-4D && Math.abs(this.trackSpeed) > 1.0E-4D;
        double absSpeed = Math.max(Math.abs(targetSpeed), Math.abs(this.trackSpeed));
        double deadband = Math.max(DEADBAND_BASE, absSpeed * DEADBAND_SPEED_FACTOR);
        if (signChanged || stopped || diff > SPEED_SNAP_DIFF_THRESHOLD || Math.abs(distError) > deadband) {
            this.trackSpeed = targetSpeed;
        } else {
            this.trackSpeed = Mth.lerp(SPEED_BLEND_ALPHA, this.trackSpeed, targetSpeed);
        }
    }

    private void applyClientOnTrackSync(
            @Nullable AbstractMinecart cart,
            @Nullable Level level,
            int serverSeq,
            boolean snap,
            TrackSegment.Kind serverKind,
            BlockPos serverStartPos,
            BlockPos serverEndPos,
            double serverDistance,
            double serverSpeed
    ) {
        boolean wasAirborne = this.mode == Mode.AIRBORNE && this.orientationInitialized;
        Vec3 preSyncAirVel = (wasAirborne && cart != null) ? cart.getDeltaMovement() : Vec3.ZERO;
        boolean wasOnTrack = this.mode == Mode.ON_TRACK;
        boolean sameSegment = wasOnTrack
                && this.trackKind == serverKind
                && serverStartPos.equals(this.startPos)
                && serverEndPos.equals(this.endPos);

        double absSpeed = Math.max(Math.abs(serverSpeed), Math.abs(this.trackSpeed));
        double hardSnapDist = Math.max(HARD_SNAP_DISTANCE_ERROR, absSpeed * 8.0D);

        if (sameSegment) {
            this.stateSeq = Math.max(this.stateSeq, serverSeq);
            double err = serverDistance - this.distance;
            if ((snap && Math.abs(err) > 0.5D) || Math.abs(err) > hardSnapDist) {
                this.trackSpeed = serverSpeed;
                this.prevDistance = serverDistance;
                this.distance = serverDistance;
                this.prevTickCrossedSeam = true;
                this.clientDistanceError = 0.0D;
                TrackSegment seg = resolveTrackSegment(level, cart);
                if (seg != null) {
                    SplineCurve.Frame frame = seg.evaluateAtDistance(this.distance);
                    this.lastWorldTangent = frame.forward();
                    this.lastTrackUp = frame.up();
                    initializeOrientation(frame.orientation(), serverSpeed);
                    if (cart != null) {
                        snapCartAndPassengers(cart, frame.position(), frame.forward().scale(serverSpeed));
                    }
                }
            } else {
                this.clientDistanceError = err;
                reconcileTrackSpeed(serverSpeed, err);
            }
            return;
        }

        // If the server is slightly ahead on a subsequent connected segment, keep the client on its
        // current segment and bleed the continuous forward error smoothly instead of clamping-lunging
        // onto the new segment's entry endpoint.
        if (!snap && wasOnTrack && this.orientationInitialized && level != null) {
            TrackSegment currSeg = resolveTrackSegment(level, cart);
            if (currSeg != null) {
                ForwardTrackMatch match = probeAheadToServerSegment(
                        cart, level, currSeg, serverKind, serverStartPos, serverEndPos,
                        serverDistance, serverSpeed, hardSnapDist
                );
                if (match != null
                        && match.serverMovingSameDirection()
                        && Math.abs(match.signedDistanceError()) <= hardSnapDist) {
                    this.clientDistanceError = match.signedDistanceError();
                    reconcileTrackSpeed(match.mappedServerSpeed(), match.signedDistanceError());
                    return;
                }
            }
        }

        clearExitTiltBlend();

        this.mode = Mode.ON_TRACK;
        this.stateSeq = Math.max(this.stateSeq, serverSeq);
        this.trackKind = serverKind;
        this.startPos = serverStartPos.immutable();
        this.endPos = serverEndPos.immutable();
        this.prevDistance = serverDistance;
        this.distance = serverDistance;
        this.prevTickCrossedSeam = true;
        this.trackSpeed = serverSpeed;
        this.clientDistanceError = 0.0D;
        this.clientPosError = Vec3.ZERO;
        clearPreviousSegment();
        invalidateSegmentCache();

        if (cart != null) {
            lockRendererYaw(cart);
        }

        TrackSegment seg = resolveTrackSegment(level, cart);
        if (seg == null) {
            return;
        }
        SplineCurve.Frame frame = seg.evaluateAtDistance(this.distance);
        this.lastWorldTangent = frame.forward();
        this.lastTrackUp = frame.up();
        updateLastHorizDir(frame.forward(), serverSpeed);

        if (wasAirborne && level != null && level.isClientSide && tryMarkClientLandingSparks(level.getGameTime())) {
            CavernsAndChasmsCompat.emitLandingSparks(level, frame, preSyncAirVel, serverSpeed);
        }

        double seamGap = Math.max(Math.sqrt(CONTINUOUS_SEAM_MAX_GAP_SQ), absSpeed * 8.0D);
        boolean continuous = !snap
                && wasOnTrack
                && this.orientationInitialized
                && (cart == null || cart.position().distanceToSqr(frame.position()) <= seamGap * seamGap);

        if (!continuous) {
            initializeOrientation(frame.orientation(), serverSpeed);
            if (cart != null) {
                snapCartAndPassengers(cart, frame.position(), frame.forward().scale(serverSpeed));
            }
        } else {
            updateFlipForSeam(frame.forward());
            if (cart != null) {
                double projDist = seg.projectPositionToDistance(cart.position());
                double projErr = serverDistance - projDist;
                Vec3 projPos = seg.evaluateAtDistance(projDist).position();
                if (projPos.distanceToSqr(cart.position()) <= 0.36D && Math.abs(projErr) <= hardSnapDist) {
                    this.prevDistance = projDist;
                    this.distance = projDist;
                    this.clientDistanceError = projErr;
                }
            }
        }
    }

    private void applyClientFreeSync(
            @Nullable AbstractMinecart cart,
            Mode serverMode,
            int serverSeq,
            boolean snap,
            Vec3 serverPos,
            Vec3 serverVel,
            boolean hasExitUp,
            Vec3 exitUp
    ) {
        Mode prevMode = this.mode;
        boolean modeChanged = prevMode != serverMode;
        if (modeChanged && shouldTiltCamera()) {
            captureExitTiltFromCurrent(true);
        }

        this.mode = serverMode;
        this.stateSeq = Math.max(this.stateSeq, serverSeq);
        if (modeChanged) {
            clearTrackFields();
        }
        updateLastHorizDir(serverVel, 1.0D);

        if (cart != null) {
            lockRendererYaw(cart);
            cart.setDeltaMovement(serverVel);
            double distSq = cart.position().distanceToSqr(serverPos);
            double hardSnap = Math.max(AIRBORNE_HARD_SNAP_ERROR, serverVel.length() * 5.0D);
            boolean shouldSnapPos = snap || distSq > hardSnap * hardSnap;

            // On an ON_TRACK -> AIRBORNE transition with a ceiling/wall shift, snap the shifted
            // origin immediately so center-pivoted rendering matches the last on-track frame seamlessly!
            if (modeChanged && prevMode == Mode.ON_TRACK && hasExitUp && exitUp.y < 0.95D) {
                shouldSnapPos = true;
            }

            if (shouldSnapPos) {
                this.clientPosError = Vec3.ZERO;
                snapCartAndPassengers(cart, serverPos, serverVel);
            } else {
                this.clientPosError = serverPos.subtract(cart.position());
            }
        }

        if (!this.orientationInitialized || (snap && serverMode == Mode.GROUND)) {
            if (serverMode == Mode.AIRBORNE && hasExitUp && exitUp.lengthSqr() > 1.0E-4D) {
                initializeFromExitUpAndVel(exitUp, serverVel);
            } else if (serverMode == Mode.AIRBORNE) {
                MinecartMomentumPhysics.computeBallisticOrientation(
                        serverVel, this.lastHorizDirX, this.lastHorizDirZ, this.currOrientation
                );
                this.prevOrientation.set(this.currOrientation);
                this.orientationInitialized = true;
            } else {
                MinecartMomentumPhysics.computeUprightOrientation(
                        this.lastHorizDirX, this.lastHorizDirZ, this.currOrientation
                );
                this.prevOrientation.set(this.currOrientation);
                this.orientationInitialized = true;
            }
        } else if (modeChanged && prevMode == Mode.ON_TRACK) {
            // Preserve exact last on-track orientation at t=0 so ceiling/wall exit has zero visual jump.
            this.prevOrientation.set(this.currOrientation);
        }
    }

    public static double computeDistanceCorrection(double error, double speed) {
        if (!Double.isFinite(error) || Math.abs(error) < 1.0E-4D) {
            return 0.0D;
        }
        double absErr = Math.abs(error);
        double absSpeed = Double.isFinite(speed) ? Math.abs(speed) : 0.0D;
        double deadband = Math.max(DEADBAND_BASE, absSpeed * DEADBAND_SPEED_FACTOR);
        double mag;
        if (absErr <= deadband) {
            mag = absErr * DEADBAND_BLEED_RATE;
        } else {
            mag = deadband * DEADBAND_BLEED_RATE + (absErr - deadband) * EXCESS_CONVERGENCE_RATE;
        }
        double maxStep = Math.max(MAX_CORRECTION_BASE, absSpeed * MAX_CORRECTION_SPEED_FACTOR);
        mag = Math.min(absErr, Math.min(mag, maxStep));
        return Math.copySign(mag, error);
    }

    public static Vec3 computePosCorrection(Vec3 error, double speed) {
        double lenSq = error.lengthSqr();
        if (!Double.isFinite(lenSq) || lenSq < 1.0E-6D) {
            return Vec3.ZERO;
        }
        double absErr = Math.sqrt(lenSq);
        double absSpeed = Double.isFinite(speed) ? Math.abs(speed) : 0.0D;
        double deadband = Math.max(AIR_DEADBAND_BASE, absSpeed * AIR_DEADBAND_SPEED_FACTOR);
        double mag;
        if (absErr <= deadband) {
            mag = absErr * AIR_DEADBAND_BLEED_RATE;
        } else {
            mag = deadband * AIR_DEADBAND_BLEED_RATE + (absErr - deadband) * AIR_EXCESS_CONVERGENCE_RATE;
        }
        double maxStep = Math.max(AIR_MAX_CORRECTION_BASE, absSpeed * AIR_MAX_CORRECTION_SPEED_FACTOR);
        mag = Math.min(absErr, Math.min(mag, maxStep));
        return error.scale(mag / absErr);
    }

    public static double computeCrossSeamLagError(
            double prevArcLength,
            boolean prevExitedForward,
            double serverDistOnPrev,
            double currArcLength,
            boolean currEnteredForward,
            double clientDistOnCurr
    ) {
        double serverBeforeSeam = prevExitedForward
                ? Math.max(0.0D, prevArcLength - serverDistOnPrev)
                : Math.max(0.0D, serverDistOnPrev);
        double clientPastSeam = currEnteredForward
                ? Math.max(0.0D, clientDistOnCurr)
                : Math.max(0.0D, currArcLength - clientDistOnCurr);
        double totalLag = -(serverBeforeSeam + clientPastSeam);
        return currEnteredForward ? totalLag : -totalLag;
    }

    double consumeClientDistanceCorrection(double currentSpeed) {
        double correction = computeDistanceCorrection(this.clientDistanceError, currentSpeed);
        this.clientDistanceError -= correction;
        if (Math.abs(this.clientDistanceError) < 1.0E-4D) {
            correction += this.clientDistanceError;
            this.clientDistanceError = 0.0D;
        }
        return correction;
    }

    Vec3 consumeClientPosCorrection(double currentSpeed) {
        Vec3 correction = computePosCorrection(this.clientPosError, currentSpeed);
        this.clientPosError = this.clientPosError.subtract(correction);
        if (this.clientPosError.lengthSqr() < 1.0E-6D) {
            correction = correction.add(this.clientPosError);
            this.clientPosError = Vec3.ZERO;
        }
        return correction;
    }

    public Quaternionf getInterpolatedOrientation(float partialTick, Quaternionf out) {
        if (!this.orientationInitialized) {
            return out.identity();
        }
        return this.prevOrientation.slerp(this.currOrientation, Mth.clamp(partialTick, 0.0F, 1.0F), out);
    }

    public Quaternionf getCurrentOrientation(Quaternionf out) {
        return this.orientationInitialized ? out.set(this.currOrientation) : out.identity();
    }

    /**
     * Returns the interpolated world-space up vector of the minecart (used for ceiling/wall light
     * probing so upside-down carts sample open air instead of the solid ceiling block).
     */
    public Vec3 getInterpolatedTrackUp(float partialTick) {
        if (!this.orientationInitialized || this.mode != Mode.ON_TRACK) {
            return new Vec3(0.0D, 1.0D, 0.0D);
        }
        Quaternionf rot = getInterpolatedOrientation(partialTick, new Quaternionf());
        Vector3f upVec = new Vector3f(0.0F, 1.0F, 0.0F).rotate(rot);
        if (!Float.isFinite(upVec.x) || !Float.isFinite(upVec.y) || !Float.isFinite(upVec.z)) {
            return this.lastTrackUp;
        }
        return new Vec3(upVec.x, upVec.y, upVec.z);
    }

    public float getInterpolatedTrackedMcYawRad(float partialTick) {
        return this.orientationInitialized
                ? SplineCameraMath.lerpAngleRad(this.prevTrackedMcYawRad, this.currTrackedMcYawRad, partialTick)
                : 0.0F;
    }

    public Quaternionf getInterpolatedTilt(float partialTick, Quaternionf out) {
        if (!this.orientationInitialized) {
            return out.identity();
        }
        Quaternionf trackRot = getInterpolatedOrientation(partialTick, out);
        return SplineCameraMath.extractTiltQuaternion(trackRot, getInterpolatedTrackedMcYawRad(partialTick), out);
    }

    public Quaternionf getInterpolatedExitTilt(float partialTick, Quaternionf out) {
        if (!isExitTiltBlending()) {
            return out.identity();
        }
        float pt = Mth.clamp(partialTick, 0.0F, 1.0F);
        float rem = this.prevExitTiltRemaining + (this.exitTiltTicksRemaining - this.prevExitTiltRemaining) * pt;
        float progress = 1.0F - Mth.clamp(rem / EXIT_TILT_BLEND_TICKS, 0.0F, 1.0F);
        float easeOut = 1.0F - (1.0F - progress) * (1.0F - progress);
        return this.exitTiltStart.slerp(IDENTITY, easeOut, out);
    }

    private void captureExitTiltFromCurrent(boolean centerPivoted) {
        if (!this.orientationInitialized) {
            return;
        }
        Quaternionf currentTilt = getInterpolatedTilt(1.0F, new Quaternionf());
        if (SplineCameraMath.isFinite(currentTilt) && Math.abs(currentTilt.w) < 0.9995F) {
            this.exitTiltStart.set(currentTilt);
            this.prevExitTiltRemaining = EXIT_TILT_BLEND_TICKS;
            this.exitTiltTicksRemaining = EXIT_TILT_BLEND_TICKS;
            this.exitTiltCenterPivoted = centerPivoted;
        }
    }

    private void clearExitTiltBlend() {
        this.prevExitTiltRemaining = 0;
        this.exitTiltTicksRemaining = 0;
        this.exitTiltCenterPivoted = false;
        this.exitTiltStart.identity();
    }

    private void clearTrackFields() {
        this.startPos = null;
        this.endPos = null;
        this.prevDistance = 0.0D;
        this.distance = 0.0D;
        this.prevTickCrossedSeam = false;
        this.trackSpeed = 0.0D;
        this.clientDistanceError = 0.0D;
        clearPreviousSegment();
        invalidateSegmentCache();
    }

    private void clearPreviousSegment() {
        this.recentExitedSegments.clear();
    }

    private void initializeOrientation(Quaternionf rawOrientation, double speed) {
        this.flipVisualForward = speed < -1.0E-4D;
        SplineCameraMath.applyVisualFlip(rawOrientation, this.flipVisualForward, this.currOrientation);
        this.prevOrientation.set(this.currOrientation);
        float yaw = SplineCameraMath.extractHorizontalYawRad(this.currOrientation);
        this.prevTrackedMcYawRad = yaw;
        this.currTrackedMcYawRad = yaw;
        this.orientationInitialized = true;
    }

    private void initializeFromExitUpAndVel(Vec3 exitUp, Vec3 exitVel) {
        Vec3 up = exitUp.normalize();
        Vec3 fwd = exitVel.lengthSqr() > 1.0E-6D
                ? exitVel.normalize()
                : new Vec3(this.lastHorizDirX, 0.0D, this.lastHorizDirZ).normalize();
        Vec3 right = up.cross(fwd);
        if (right.lengthSqr() < 1.0E-6D) {
            MinecartMomentumPhysics.computeBallisticOrientation(
                    exitVel, this.lastHorizDirX, this.lastHorizDirZ, this.currOrientation
            );
        } else {
            right = right.normalize();
            Vec3 orthoFwd = right.cross(up).normalize();
            MinecartMomentumPhysics.orientationFromBasis(right, up, orthoFwd, this.currOrientation);
        }
        this.prevOrientation.set(this.currOrientation);
        float yaw = SplineCameraMath.extractHorizontalYawRad(this.currOrientation);
        this.prevTrackedMcYawRad = yaw;
        this.currTrackedMcYawRad = yaw;
        this.orientationInitialized = true;
    }

    private void updateFlipForSeam(Vec3 nextRawForward) {
        if (!this.orientationInitialized) {
            this.flipVisualForward = false;
            return;
        }
        Vector3f prevFwd = new Vector3f(0.0F, 0.0F, 1.0F).rotate(this.currOrientation);
        this.flipVisualForward = (prevFwd.x * nextRawForward.x + prevFwd.y * nextRawForward.y + prevFwd.z * nextRawForward.z) < 0.0D;
    }

    private void updateCurrOrientationWithoutAdvancingPrev(Quaternionf rawOrientation) {
        Quaternionf target = SplineCameraMath.applyVisualFlip(
                rawOrientation, this.flipVisualForward, new Quaternionf()
        );
        if (this.trackKind == TrackSegment.Kind.VANILLA_RAIL && this.orientationInitialized) {
            float dot = this.prevOrientation.dot(target);
            if (dot < 0.0F) {
                target.mul(-1.0F);
                dot = -dot;
            }
            if (dot < 0.99999F) {
                this.prevOrientation.slerp(target, VANILLA_RAIL_ORIENT_SLERP_ALPHA, this.currOrientation).normalize();
            } else {
                this.currOrientation.set(target);
            }
        } else {
            this.currOrientation.set(target);
        }
        this.currTrackedMcYawRad = SplineCameraMath.advanceTrackedMcYawRad(
                this.prevTrackedMcYawRad, this.prevOrientation, this.currOrientation
        );
    }

    private void advanceOrientationTick(Quaternionf rawOrientation) {
        if (!this.orientationInitialized) {
            initializeOrientation(rawOrientation, this.trackSpeed);
            return;
        }
        this.prevOrientation.set(this.currOrientation);
        this.prevTrackedMcYawRad = this.currTrackedMcYawRad;
        updateCurrOrientationWithoutAdvancingPrev(rawOrientation);
    }

    private void updateLastHorizDir(Vec3 dir, double sign) {
        double sx = dir.x * (sign < -1.0E-4D ? -1.0D : 1.0D);
        double sz = dir.z * (sign < -1.0E-4D ? -1.0D : 1.0D);
        double hSq = sx * sx + sz * sz;
        if (hSq > 1.0E-5D) {
            double inv = 1.0D / Math.sqrt(hSq);
            this.lastHorizDirX = sx * inv;
            this.lastHorizDirZ = sz * inv;
        }
    }

    public static void lockRendererYaw(AbstractMinecart cart) {
        cart.setYRot(90.0F);
        cart.yRotO = 90.0F;
        cart.setXRot(0.0F);
        cart.xRotO = 0.0F;
    }

    public static void snapCartAndPassengers(AbstractMinecart cart, Vec3 pos, Vec3 vel) {
        cart.setPos(pos.x, pos.y, pos.z);
        cart.setDeltaMovement(vel);
        cart.setOldPosAndRot();
        for (Entity passenger : cart.getPassengers()) {
            cart.positionRider(passenger);
            passenger.setOldPosAndRot();
        }
    }

    public void save(CompoundTag root) {
        save(root, null);
    }

    public void save(CompoundTag root, @Nullable String dimensionId) {
        if (this.mode != Mode.ON_TRACK || !this.trackKind.isSplineType()
                || this.startPos == null || this.endPos == null) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putLong("start", this.startPos.asLong());
        tag.putLong("end", this.endPos.asLong());
        tag.putDouble("dist", this.distance);
        tag.putDouble("speed", this.trackSpeed);
        tag.putBoolean("straight", this.trackKind != TrackSegment.Kind.SPLINE_CURVE);
        tag.putByte("kind", this.trackKind.id());
        if (dimensionId != null && !dimensionId.isEmpty()) {
            tag.putString("dimension", dimensionId);
        }
        root.put("encantation_spline_ride", tag);
    }

    public void load(CompoundTag root) {
        load(root, null);
    }

    public void load(CompoundTag root, @Nullable String currentDimensionId) {
        if (!root.contains("encantation_spline_ride")) {
            resetLoadedStateToGround();
            return;
        }
        CompoundTag tag = root.getCompound("encantation_spline_ride");
        if (currentDimensionId != null && !currentDimensionId.isEmpty() && tag.contains("dimension", 8)) {
            String savedDim = tag.getString("dimension");
            if (!savedDim.isEmpty() && !savedDim.equals(currentDimensionId)) {
                resetLoadedStateToGround();
                return;
            }
        }
        BlockPos start = BlockPos.of(tag.getLong("start"));
        BlockPos end = BlockPos.of(tag.getLong("end"));
        TrackSegment.Kind kind;
        if (tag.contains("kind")) {
            kind = TrackSegment.Kind.fromId(tag.getByte("kind"));
        } else {
            boolean straight = tag.getBoolean("straight");
            kind = !straight
                    ? TrackSegment.Kind.SPLINE_CURVE
                    : (start.equals(end) ? TrackSegment.Kind.SINGLE_ANCHOR : TrackSegment.Kind.STRAIGHT_LINK);
        }
        this.mode = Mode.ON_TRACK;
        this.engineInitialized = true;
        this.stateSeq = 0;
        this.trackKind = kind;
        this.startPos = start;
        this.endPos = end;
        this.distance = tag.getDouble("dist");
        this.prevDistance = this.distance;
        this.prevTickCrossedSeam = true;
        this.trackSpeed = tag.getDouble("speed");
        invalidateSegmentCache();
        this.clientDistanceError = 0.0D;
        this.clientPosError = Vec3.ZERO;
        clearPreviousSegment();
        this.flipVisualForward = false;
        this.orientationInitialized = false;
    }

    private void resetLoadedStateToGround() {
        this.mode = Mode.GROUND;
        this.engineInitialized = false;
        this.pendingClientSyncs.clear();
        clearTrackFields();
        this.orientationInitialized = false;
    }
}
