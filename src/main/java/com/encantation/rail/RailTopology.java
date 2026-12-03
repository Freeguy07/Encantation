package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Single source of truth for spline rail connectivity, axis/slope geometry predicates,
 * redstone power strip propagation, adjacent-anchor linking, segment selection, and
 * loaded-partner orphan reconciliation.
 * <p>
 * All graph operations run against the lightweight {@link RailGraphView} abstraction so they
 * execute identically on a live {@link Level} and against in-memory fakes in unit tests.
 */
public final class RailTopology {
    /** Minimum dot product to classify an anchor's forward axis as aligned with a cardinal direction. */
    public static final double CARDINAL_ALIGN_MIN = 0.92D;
    /** Minimum tangent dot product for entering an edge-anchored spline span. */
    public static final double EDGE_ANCHORED_CONNECT_ALIGN_MIN = 0.85D;
    /** Minimum tangent dot product for legacy center-to-center anchor entry. */
    public static final double LEGACY_ENTRY_ALIGN_MIN = 0.20D;
    /** Minimum tangent dot product for legacy center-to-center segment traversal. */
    public static final double LEGACY_TRAVERSAL_ALIGN_MIN = 0.25D;
    /** Minimum alignment between travel direction and step vector when chaining adjacent anchors. */
    public static final double ADJACENT_STEP_DIR_MIN = 0.55D;
    /** Minimum alignment between an adjacent anchor's axis and the step vector between anchors. */
    public static final double ADJACENT_AXIS_ALIGN_MIN = 0.70D;
    /** Weight applied to a rider's left/right steering input when choosing among branching connections. */
    public static final double RIDER_STEER_WEIGHT = 0.35D;
    /** Vanilla Minecraft powered/activator rail redstone propagation distance limit. */
    public static final int MAX_POWER_PROPAGATION_STEPS = 8;

    private RailTopology() {
    }

    /**
     * Read-only snapshot of a {@link SplineRailAnchorBlock} and its block entity.
     */
    public record AnchorNode(
            BlockPos pos,
            Direction attachedFace,
            RailKind railKind,
            RailPose pose,
            Map<BlockPos, SplineConnection> connections
    ) {
    }

    /**
     * Read-only snapshot of a vanilla {@link PoweredRailBlock} (powered or activator rail).
     */
    public record VanillaPoweredRailNode(
            BlockPos pos,
            RailKind railKind,
            RailShape shape
    ) {
    }

    /**
     * Read-only world abstraction for rail topology and redstone queries.
     */
    public interface RailGraphView {
        boolean isLoaded(BlockPos pos);

        @Nullable
        AnchorNode anchorAt(BlockPos pos);

        @Nullable
        VanillaPoweredRailNode vanillaPoweredRailAt(BlockPos pos);

        boolean hasNeighborSignal(BlockPos pos);
    }

    public static RailGraphView ofLevel(Level level) {
        return new LevelRailGraphView(level);
    }

    private record LevelRailGraphView(Level level) implements RailGraphView {
        @Override
        public boolean isLoaded(BlockPos pos) {
            return this.level.isLoaded(pos);
        }

        @Nullable
        @Override
        public AnchorNode anchorAt(BlockPos pos) {
            if (!this.level.isLoaded(pos)) {
                return null;
            }
            BlockState state = this.level.getBlockState(pos);
            if (!(state.getBlock() instanceof SplineRailAnchorBlock)) {
                return null;
            }
            if (!(this.level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be)) {
                return null;
            }
            return new AnchorNode(
                    pos.immutable(),
                    state.getValue(SplineRailAnchorBlock.ATTACHED_FACE),
                    state.getValue(SplineRailAnchorBlock.RAIL_KIND),
                    be.getAnchorPose(),
                    be.getConnections()
            );
        }

        @Nullable
        @Override
        public VanillaPoweredRailNode vanillaPoweredRailAt(BlockPos pos) {
            if (!this.level.isLoaded(pos)) {
                return null;
            }
            BlockState state = this.level.getBlockState(pos);
            if (!(state.getBlock() instanceof PoweredRailBlock railBlock)) {
                return null;
            }
            RailKind kind = railBlock.isActivatorRail() ? RailKind.ACTIVATOR : RailKind.POWERED;
            RailShape shape = railBlock.getRailDirection(state, this.level, pos, null);
            return new VanillaPoweredRailNode(pos.immutable(), kind, shape);
        }

        @Override
        public boolean hasNeighborSignal(BlockPos pos) {
            return this.level.isLoaded(pos) && this.level.hasNeighborSignal(pos);
        }
    }

    // -------------------------------------------------------------------------
    // Pure Axis & Slope Geometry Predicates
    // -------------------------------------------------------------------------

    /**
     * Returns the nearest 3D cardinal direction aligned with {@code pose.forward()} (or its opposite
     * when {@code positive == false}), or {@code null} if diagonal.
     */
    @Nullable
    public static Direction cardinalHeadingDirection(RailPose pose, boolean positive) {
        Vec3 dir = positive ? pose.forward() : pose.forward().scale(-1.0D);
        Direction nearest = Direction.getNearest(dir.x, dir.y, dir.z);
        Vec3 nearestVec = Vec3.atLowerCornerOf(nearest.getNormal());
        return dir.dot(nearestVec) > CARDINAL_ALIGN_MIN ? nearest : null;
    }

    /**
     * Returns the horizontal cardinal direction ({@code NORTH/SOUTH/EAST/WEST}) aligned with
     * {@code pose}'s forward axis, supporting both flat and 45-degree ascending floor rail poses.
     */
    @Nullable
    public static Direction horizontalRailAxis(RailPose pose, boolean positive) {
        Vec3 dir = positive ? pose.forward() : pose.forward().scale(-1.0D);
        double horizSq = dir.x * dir.x + dir.z * dir.z;
        if (horizSq < 0.25D) {
            return null;
        }
        double invLen = 1.0D / Math.sqrt(horizSq);
        double hx = dir.x * invLen;
        double hz = dir.z * invLen;
        Direction nearest = Math.abs(hx) >= Math.abs(hz)
                ? (hx >= 0.0D ? Direction.EAST : Direction.WEST)
                : (hz >= 0.0D ? Direction.SOUTH : Direction.NORTH);
        double align = hx * nearest.getStepX() + hz * nearest.getStepZ();
        return align > CARDINAL_ALIGN_MIN ? nearest : null;
    }

    /**
     * Returns {@code true} when a floor rail pose ascends upward along {@code horizontalStep},
     * invariant to the sign of {@code pose.forward()}.
     */
    public static boolean isAscendingToward(RailPose pose, Direction horizontalStep) {
        if (horizontalStep.getAxis() == Direction.Axis.Y) {
            return false;
        }
        Vec3 fwd = pose.forward();
        double horizDot = fwd.x * horizontalStep.getStepX() + fwd.z * horizontalStep.getStepZ();
        if (Math.abs(horizDot) < 0.25D) {
            return false;
        }
        double signedY = horizDot > 0.0D ? fwd.y : -fwd.y;
        return signedY > 0.25D;
    }

    public static boolean isRailShapeCollinearWithStep(RailShape shape, Direction step) {
        return switch (step) {
            case NORTH, SOUTH -> shape == RailShape.NORTH_SOUTH
                    || shape == RailShape.ASCENDING_NORTH
                    || shape == RailShape.ASCENDING_SOUTH;
            case EAST, WEST -> shape == RailShape.EAST_WEST
                    || shape == RailShape.ASCENDING_EAST
                    || shape == RailShape.ASCENDING_WEST;
            default -> false;
        };
    }

    public static boolean isRailShapeAscendingToward(RailShape shape, Direction step) {
        return switch (step) {
            case EAST -> shape == RailShape.ASCENDING_EAST;
            case WEST -> shape == RailShape.ASCENDING_WEST;
            case NORTH -> shape == RailShape.ASCENDING_NORTH;
            case SOUTH -> shape == RailShape.ASCENDING_SOUTH;
            default -> false;
        };
    }

    /**
     * Returns the cardinal horizontal step from {@code from} to {@code to} when they are horizontally
     * adjacent (ignoring Y offset), or {@code null} otherwise.
     */
    @Nullable
    public static Direction horizontalStepBetween(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        if (dx == 1 && dz == 0) return Direction.EAST;
        if (dx == -1 && dz == 0) return Direction.WEST;
        if (dx == 0 && dz == 1) return Direction.SOUTH;
        if (dx == 0 && dz == -1) return Direction.NORTH;
        return null;
    }

    // -------------------------------------------------------------------------
    // Floor Anchor Collinearity & Vanilla Rail Neighbor Recognition
    // -------------------------------------------------------------------------

    /**
     * Returns {@code true} when {@code pos} holds a floor-mounted anchor whose horizontal axis
     * is collinear with {@code horizontalStep} (including 45-degree ascending floor anchors).
     */
    public static boolean isCollinearFloorAnchor(RailGraphView view, BlockPos pos, Direction horizontalStep) {
        if (horizontalStep.getAxis() == Direction.Axis.Y) {
            return false;
        }
        AnchorNode anchor = view.anchorAt(pos);
        if (anchor == null || anchor.attachedFace() != Direction.DOWN) {
            return false;
        }
        Direction axisPos = horizontalRailAxis(anchor.pose(), true);
        return axisPos == horizontalStep || axisPos == horizontalStep.getOpposite();
    }

    /**
     * Returns {@code true} when a vanilla floor rail should recognize a floor-mounted anchor at
     * {@code anchorPos} as a connectable neighbor along {@code horizontalStep}. Unlike vanilla
     * rails, anchors have a fixed axis and cannot curve 90 degrees into a perpendicular neighbor.
     */
    public static boolean isFloorAnchorConnectableFrom(
            RailGraphView view,
            BlockPos anchorPos,
            @Nullable Direction horizontalStep
    ) {
        AnchorNode anchor = view.anchorAt(anchorPos);
        if (anchor == null || anchor.attachedFace() != Direction.DOWN) {
            return false;
        }
        if (horizontalStep == null || horizontalStep.getAxis() == Direction.Axis.Y) {
            return true;
        }
        Direction axisPos = horizontalRailAxis(anchor.pose(), true);
        // Non-cardinal anchors can connect from any side; cardinal anchors only along their axis.
        return axisPos == null || axisPos == horizontalStep || axisPos == horizontalStep.getOpposite();
    }

    // -------------------------------------------------------------------------
    // Redstone Power Propagation Along Collinear Rail Strips
    // -------------------------------------------------------------------------

    /**
     * Walks collinear powered/activator rails from an anchor at {@code pos} in direction {@code step},
     * bridging across both {@link SplineRailAnchorBlock}s and vanilla {@link PoweredRailBlock}s
     * (including ascending/descending floor slopes) up to {@link #MAX_POWER_PROPAGATION_STEPS}.
     */
    public static boolean findSignalAlongStrip(
            RailGraphView view,
            BlockPos pos,
            Direction attachedFace,
            Direction step,
            RailKind expectedKind,
            int depth
    ) {
        if (depth >= MAX_POWER_PROPAGATION_STEPS) {
            return false;
        }
        if (attachedFace == Direction.DOWN) {
            AnchorNode anchor = view.anchorAt(pos);
            boolean ascendingTowardStep = anchor != null && isAscendingToward(anchor.pose(), step);
            return checkFloorRailStep(view, pos, step, ascendingTowardStep, expectedKind, depth);
        }

        BlockPos nextPos = pos.relative(step);
        AnchorNode nextAnchor = view.anchorAt(nextPos);
        if (nextAnchor == null
                || nextAnchor.railKind() != expectedKind
                || nextAnchor.attachedFace() != attachedFace) {
            return false;
        }
        if (cardinalHeadingDirection(nextAnchor.pose(), true) != step
                && cardinalHeadingDirection(nextAnchor.pose(), false) != step) {
            return false;
        }
        return view.hasNeighborSignal(nextPos)
                || findSignalAlongStrip(view, nextPos, attachedFace, step, expectedKind, depth + 1);
    }

    private static boolean checkFloorRailStep(
            RailGraphView view,
            BlockPos pos,
            Direction step,
            boolean ascendingTowardStep,
            RailKind expectedKind,
            int depth
    ) {
        if (ascendingTowardStep) {
            return checkFloorRailCandidate(view, pos.relative(step).above(), step, expectedKind, depth);
        }
        BlockPos ahead = pos.relative(step);
        return checkFloorRailCandidate(view, ahead, step, expectedKind, depth)
                || checkFloorRailCandidate(view, ahead.below(), step, expectedKind, depth);
    }

    private static boolean checkFloorRailCandidate(
            RailGraphView view,
            BlockPos candidatePos,
            Direction step,
            RailKind expectedKind,
            int depth
    ) {
        if (!view.isLoaded(candidatePos)) {
            return false;
        }
        AnchorNode anchor = view.anchorAt(candidatePos);
        if (anchor != null) {
            if (anchor.attachedFace() != Direction.DOWN
                    || anchor.railKind() != expectedKind
                    || !isCollinearFloorAnchor(view, candidatePos, step)) {
                return false;
            }
            return view.hasNeighborSignal(candidatePos)
                    || findSignalAlongStrip(view, candidatePos, Direction.DOWN, step, expectedKind, depth + 1);
        }
        VanillaPoweredRailNode vanilla = view.vanillaPoweredRailAt(candidatePos);
        if (vanilla != null) {
            if (vanilla.railKind() != expectedKind || !isRailShapeCollinearWithStep(vanilla.shape(), step)) {
                return false;
            }
            if (view.hasNeighborSignal(candidatePos)) {
                return true;
            }
            if (depth + 1 >= MAX_POWER_PROPAGATION_STEPS) {
                return false;
            }
            return checkFloorRailStep(view, candidatePos, step,
                    isRailShapeAscendingToward(vanilla.shape(), step), expectedKind, depth + 1);
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Segment & Connection Traversal Queries
    // -------------------------------------------------------------------------

    /**
     * Picks the best outgoing {@link SplineConnection} from {@code connections} aligned with
     * {@code preferredDir}, optionally excluding {@code excludedEndPos} and biasing by a rider's
     * left/right steering vector.
     */
    @Nullable
    public static SplineConnection pickBestConnection(
            Collection<SplineConnection> connections,
            Vec3 preferredDir,
            @Nullable BlockPos excludedEndPos,
            double minAlign,
            @Nullable Vec3 steerHint
    ) {
        SplineConnection best = null;
        double bestScore = -Double.MAX_VALUE;

        for (SplineConnection conn : connections) {
            if (excludedEndPos != null && conn.endPos().equals(excludedEndPos)) {
                continue;
            }
            Vec3 outDir = conn.startPose().forward();
            double align = outDir.dot(preferredDir);
            double requiredAlign = conn.isEdgeAnchored()
                    ? Math.max(EDGE_ANCHORED_CONNECT_ALIGN_MIN, minAlign)
                    : minAlign;
            if (align < requiredAlign) {
                continue;
            }
            Vec3 steerBasis = outDir;
            if (steerHint != null && conn.isEdgeAnchored()) {
                Vec3 chord = conn.endPose().position().subtract(conn.startPose().position());
                if (chord.lengthSqr() > 1.0E-4D) {
                    steerBasis = chord.normalize();
                }
            }
            double score = align + (steerHint != null ? steerBasis.dot(steerHint) * RIDER_STEER_WEIGHT : 0.0D);
            if (score > bestScore) {
                bestScore = score;
                best = conn;
            }
        }
        return best;
    }

    /** Minimum outward tangent alignment to treat an anchor port/end as occupied by a spline connection. */
    public static final double PORT_OCCUPIED_ALIGN_MIN = 0.50D;

    /**
     * Returns {@code true} if the anchor port facing {@code outwardDir} already has a spline
     * connection attached (or the anchor already has 2+ connections, saturating both ends).
     */
    public static boolean isAnchorPortOccupiedBySpline(
            Collection<SplineConnection> connections,
            Vec3 outwardDir
    ) {
        if (connections.isEmpty()) {
            return false;
        }
        if (connections.size() >= 2) {
            return true;
        }
        if (outwardDir.lengthSqr() < 1.0E-6D) {
            return false;
        }
        Vec3 norm = outwardDir.normalize();
        for (SplineConnection conn : connections) {
            if (conn.startPose().forward().dot(norm) > PORT_OCCUPIED_ALIGN_MIN) {
                return true;
            }
        }
        return false;
    }

    /**
     * Finds a collinear adjacent {@link SplineRailAnchorBlock} on the same supporting surface
     * along {@code dir}, used to chain straight flush rail strips across floor, walls, and ceilings.
     */
    @Nullable
    public static BlockPos findAdjacentStraightAnchor(
            RailGraphView view,
            BlockPos pos,
            Direction attachedFace,
            Vec3 dir
    ) {
        Direction step = Direction.getNearest(dir.x, dir.y, dir.z);
        if (step == attachedFace || step == attachedFace.getOpposite()
                || dir.dot(Vec3.atLowerCornerOf(step.getNormal())) < ADJACENT_STEP_DIR_MIN) {
            return null;
        }
        BlockPos candidate = pos.relative(step);
        AnchorNode candidateAnchor = view.anchorAt(candidate);
        if (candidateAnchor == null || candidateAnchor.attachedFace() != attachedFace) {
            return null;
        }
        Vec3 stepVec = Vec3.atLowerCornerOf(step.getNormal());
        if (Math.abs(candidateAnchor.pose().forward().dot(stepVec)) < ADJACENT_AXIS_ALIGN_MIN) {
            return null;
        }
        return candidate;
    }

    /**
     * Transition target returned by {@link #findNextSegment} for spline/anchor graph traversal.
     */
    public record AnchorTransition(BlockPos startPos, BlockPos endPos, boolean straightLink) {
    }

    /**
     * Resolves the next connected segment when a minecart arrives at {@code arrivalPos} traveling
     * along {@code exitDir}, checking explicit {@link SplineConnection}s first and adjacent
     * collinear anchors second.
     */
    @Nullable
    public static AnchorTransition findNextSegment(
            RailGraphView view,
            BlockPos arrivalPos,
            BlockPos cameFromPos,
            Vec3 exitDir,
            @Nullable Vec3 steerHint,
            boolean fromSingleAnchor
    ) {
        AnchorNode arrival = view.anchorAt(arrivalPos);
        if (arrival == null) {
            return null;
        }
        BlockPos excludedEnd = fromSingleAnchor ? null : cameFromPos;
        SplineConnection best = pickBestConnection(
                arrival.connections().values(), exitDir, excludedEnd, LEGACY_TRAVERSAL_ALIGN_MIN, steerHint
        );
        if (best != null) {
            return new AnchorTransition(arrivalPos, best.endPos(), false);
        }
        BlockPos straightNext = findAdjacentStraightAnchor(view, arrivalPos, arrival.attachedFace(), exitDir);
        if (straightNext != null && !straightNext.equals(cameFromPos)) {
            return fromSingleAnchor
                    ? new AnchorTransition(straightNext, straightNext, true)
                    : new AnchorTransition(arrivalPos, straightNext, true);
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Asymmetric / Orphaned Connection Reconciliation
    // -------------------------------------------------------------------------

    /**
     * Identifies outgoing connections from {@code anchorPos} whose partner chunk is currently loaded
     * in {@code view} but whose partner anchor is missing or lacks a reciprocal edge back to
     * {@code anchorPos}. Unloaded partners are never touched (avoiding forced chunk loads).
     */
    public static List<BlockPos> findOrphanedConnectionTargets(
            RailGraphView view,
            BlockPos anchorPos,
            Map<BlockPos, SplineConnection> connections
    ) {
        if (connections.isEmpty()) {
            return Collections.emptyList();
        }
        List<BlockPos> orphaned = null;
        for (SplineConnection conn : connections.values()) {
            BlockPos partnerPos = conn.endPos();
            if (partnerPos.equals(anchorPos)) {
                if (orphaned == null) orphaned = new ArrayList<>();
                orphaned.add(partnerPos);
                continue;
            }
            if (!view.isLoaded(partnerPos)) {
                continue;
            }
            AnchorNode partner = view.anchorAt(partnerPos);
            if (partner == null || !partner.connections().containsKey(anchorPos)) {
                if (orphaned == null) orphaned = new ArrayList<>();
                orphaned.add(partnerPos);
            }
        }
        return orphaned != null ? orphaned : Collections.emptyList();
    }
}
