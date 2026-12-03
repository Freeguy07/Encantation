package com.encantation.rail;

import com.encantation.config.EncantationConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic spline placement solver shared identically by the client Create-style preview
 * renderer and authoritative server placement handler.
 */
public final class RailPlacementSolver {
    private static final double START_BACKWARD_FLIP_DOT = -0.15D;
    private static final double END_CHORD_FLIP_DOT = -0.35D;
    private static final double SAME_PLANE_UP_DOT = 0.25D;
    private static final double MIN_EDGE_CHORD = 0.25D;
    private static final double ARC_LENGTH_PREFERENCE_MARGIN = 0.05D;
    private static final double STRAIGHT_GROUND_UP_MIN = 0.95D;
    private static final double STRAIGHT_GROUND_MAX_PITCH_Y = 0.05D;
    private static final double STRAIGHT_GROUND_ALIGN_MIN = 0.99D;

    private RailPlacementSolver() {
    }

    public record GeometrySolution(
            boolean valid,
            @Nullable SplineCurve curve,
            RailPose resolvedStartPose,
            RailPose resolvedEndPose,
            int spanRails,
            String statusTranslationKey
    ) {
    }

    public record Result(
            boolean valid,
            @Nullable SplineCurve curve,
            BlockPos startPos,
            RailPose resolvedStartPose,
            BlockPos endPos,
            RailPose resolvedEndPose,
            Direction endAttachedFace,
            boolean endIsExistingRail,
            boolean straightVanillaGround,
            int requiredRails,
            int availableRails,
            String statusTranslationKey
    ) {
        public boolean hasEnoughRails() {
            return this.availableRails >= this.requiredRails;
        }
    }

    private record EndpointInfo(
            BlockPos pos,
            Direction attachedFace,
            RailPose pose,
            boolean existingRail
    ) {
    }

    /**
     * Pure geometric curve solver shared by {@link #solve} and unit tests (independent of Level/Player).
     */
    public static GeometrySolution solveGeometry(
            RailPose baseStartPose,
            RailPose rawEndPose,
            boolean endIsExistingRail,
            boolean smoothCurve,
            int maxLength
    ) {
        return solveGeometry(baseStartPose, rawEndPose, endIsExistingRail, smoothCurve, maxLength, true, true, true, true);
    }

    /**
     * Pure geometric curve solver honoring per-end port availability on both endpoints so an anchor
     * can never branch multiple splines out of the same end or overlap an already-connected rail.
     *
     * @param startPositiveFree whether {@code +baseStartPose.forward()} end of the start rail is free
     * @param startNegativeFree whether {@code -baseStartPose.forward()} end of the start rail is free
     * @param endPositiveFree   whether {@code +rawEndPose.forward()} end of an existing end rail is free
     * @param endNegativeFree   whether {@code -rawEndPose.forward()} end of an existing end rail is free
     */
    public static GeometrySolution solveGeometry(
            RailPose baseStartPose,
            RailPose rawEndPose,
            boolean endIsExistingRail,
            boolean smoothCurve,
            int maxLength,
            boolean startPositiveFree,
            boolean startNegativeFree,
            boolean endPositiveFree,
            boolean endNegativeFree
    ) {
        if (!startPositiveFree && !startNegativeFree) {
            return new GeometrySolution(false, null, baseStartPose, rawEndPose, 0, "encantation.rail.status.rail_full");
        }
        if (endIsExistingRail && !endPositiveFree && !endNegativeFree) {
            return new GeometrySolution(false, null, baseStartPose, rawEndPose, 0, "encantation.rail.status.rail_full");
        }

        // Evaluate all allowed (start, end) port combinations jointly so that when an existing
        // target rail has only one free port, a start rail with both ends free automatically picks
        // the start direction that connects cleanly into that free port regardless of orientation.
        Vec3 centerChord = rawEndPose.position().subtract(baseStartPose.position());
        RailPose[] startCandidates = buildStartCandidates(baseStartPose, startPositiveFree, startNegativeFree);
        RailPose endCandidateA = rawEndPose;
        RailPose endCandidateB = rawEndPose.flippedForward();

        Candidate best = null;
        for (RailPose startCand : startCandidates) {
            boolean isBaseStart = startCand == baseStartPose;
            RailPose startEdgePose = startCand.offsetAlongForward(0.5D);
            double startChordDot = startCand.forward().dot(centerChord);

            if (endIsExistingRail) {
                if (endNegativeFree) {
                    SplineCurve curveA = SplineCurve.create(startEdgePose, endCandidateA.offsetAlongForward(-0.5D), smoothCurve);
                    if (isFlushAdjacentConnection(startEdgePose, curveA.end())) {
                        return new GeometrySolution(false, null, startCand, endCandidateA, 0, "encantation.rail.status.already_connected");
                    }
                    Candidate candA = makeCandidate(startCand, endCandidateA, curveA, maxLength, isBaseStart, startChordDot);
                    if (best == null || isCandidateBetter(candA, best)) {
                        best = candA;
                    }
                }
                if (endPositiveFree) {
                    SplineCurve curveB = SplineCurve.create(startEdgePose, endCandidateB.offsetAlongForward(-0.5D), smoothCurve);
                    if (isFlushAdjacentConnection(startEdgePose, curveB.end())) {
                        return new GeometrySolution(false, null, startCand, endCandidateB, 0, "encantation.rail.status.already_connected");
                    }
                    Candidate candB = makeCandidate(startCand, endCandidateB, curveB, maxLength, isBaseStart, startChordDot);
                    if (best == null || isCandidateBetter(candB, best)) {
                        best = candB;
                    }
                }
            } else {
                SplineCurve curveA = SplineCurve.create(startEdgePose, endCandidateA.offsetAlongForward(-0.5D), smoothCurve);
                if (isFlushAdjacentConnection(startEdgePose, curveA.end())) {
                    return new GeometrySolution(false, null, startCand, endCandidateA, 0, "encantation.rail.status.already_connected");
                }
                SplineCurve curveB = SplineCurve.create(startEdgePose, endCandidateB.offsetAlongForward(-0.5D), smoothCurve);
                if (isFlushAdjacentConnection(startEdgePose, curveB.end())) {
                    return new GeometrySolution(false, null, startCand, endCandidateB, 0, "encantation.rail.status.already_connected");
                }
                double chordDot = endCandidateA.forward().dot(centerChord);
                RailPose chosenEnd;
                SplineCurve chosenCurve;
                if ((chordDot < END_CHORD_FLIP_DOT && startCand.up().dot(endCandidateA.up()) > SAME_PLANE_UP_DOT)
                        || (curveA.minCurvatureRadius() < SplineCurve.MIN_CURVATURE_RADIUS
                        && curveB.minCurvatureRadius() >= SplineCurve.MIN_CURVATURE_RADIUS)) {
                    chosenEnd = endCandidateB;
                    chosenCurve = curveB;
                } else {
                    chosenEnd = endCandidateA;
                    chosenCurve = curveA;
                }
                Candidate cand = makeCandidate(startCand, chosenEnd, chosenCurve, maxLength, isBaseStart, startChordDot);
                if (best == null || isCandidateBetter(cand, best)) {
                    best = cand;
                }
            }
        }

        if (best == null) {
            return new GeometrySolution(false, null, baseStartPose, rawEndPose, 0, "encantation.rail.status.rail_full");
        }

        RailPose startAnchorPose = best.startPose();
        RailPose endAnchorPose = best.endPose();
        SplineCurve curve = best.curve();
        if (best.edgeChord() < MIN_EDGE_CHORD) {
            return new GeometrySolution(false, null, startAnchorPose, endAnchorPose, 0, "encantation.rail.status.already_connected");
        }

        SplineCurve.ValidationResult validation = best.validation();
        int spanRails = Math.max(1, curve.railCost());
        if (validation == SplineCurve.ValidationResult.SAME_POSITION) {
            return new GeometrySolution(false, curve, startAnchorPose, endAnchorPose, spanRails, "encantation.rail.status.second_point");
        }
        if (validation == SplineCurve.ValidationResult.TOO_FAR) {
            return new GeometrySolution(false, curve, startAnchorPose, endAnchorPose, spanRails, "encantation.rail.status.too_far");
        }
        if (validation == SplineCurve.ValidationResult.TOO_SHARP || validation == SplineCurve.ValidationResult.DEGENERATE) {
            return new GeometrySolution(false, curve, startAnchorPose, endAnchorPose, spanRails, "encantation.rail.status.too_sharp");
        }
        return new GeometrySolution(true, curve, startAnchorPose, endAnchorPose, spanRails, "encantation.rail.status.valid");
    }

    private record Candidate(
            RailPose startPose,
            RailPose endPose,
            SplineCurve curve,
            SplineCurve.ValidationResult validation,
            double edgeChord,
            boolean isBaseStart,
            double startChordDot
    ) {
        boolean isValid() {
            return this.edgeChord >= MIN_EDGE_CHORD && this.validation == SplineCurve.ValidationResult.VALID;
        }

        boolean isNotSharp() {
            return this.curve.minCurvatureRadius() >= SplineCurve.MIN_CURVATURE_RADIUS;
        }
    }

    private static RailPose[] buildStartCandidates(RailPose baseStartPose, boolean startPositiveFree, boolean startNegativeFree) {
        if (startPositiveFree && startNegativeFree) {
            return new RailPose[]{baseStartPose, baseStartPose.flippedForward()};
        }
        if (startPositiveFree) {
            return new RailPose[]{baseStartPose};
        }
        return new RailPose[]{baseStartPose.flippedForward()};
    }

    private static Candidate makeCandidate(
            RailPose startPose,
            RailPose endPose,
            SplineCurve curve,
            int maxLength,
            boolean isBaseStart,
            double startChordDot
    ) {
        double edgeChord = curve.start().position().distanceTo(curve.end().position());
        return new Candidate(startPose, endPose, curve, curve.validate(maxLength), edgeChord, isBaseStart, startChordDot);
    }

    private static boolean isCandidateBetter(Candidate cand, Candidate best) {
        if (cand.isValid() != best.isValid()) {
            return cand.isValid();
        }
        boolean candLongEnough = cand.edgeChord() >= MIN_EDGE_CHORD;
        boolean bestLongEnough = best.edgeChord() >= MIN_EDGE_CHORD;
        if (candLongEnough != bestLongEnough) {
            return candLongEnough;
        }
        if (cand.isNotSharp() != best.isNotSharp()) {
            return cand.isNotSharp();
        }
        if (cand.curve().arcLength() + ARC_LENGTH_PREFERENCE_MARGIN < best.curve().arcLength()) {
            return true;
        }
        if (best.curve().arcLength() + ARC_LENGTH_PREFERENCE_MARGIN < cand.curve().arcLength()) {
            return false;
        }
        if (Math.abs(cand.startChordDot() - best.startChordDot()) > Math.abs(START_BACKWARD_FLIP_DOT)) {
            return cand.startChordDot() > best.startChordDot();
        }
        return cand.isBaseStart() && !best.isBaseStart();
    }

    /**
     * Resolves a proposed edge-to-edge spline connection from {@code selection} to the aimed target block/face.
     */
    public static Result solve(
            Level level,
            Player player,
            RailPlacementSession.Selection selection,
            BlockPos clickedPos,
            Direction clickedFace,
            Vec3 playerLook,
            @Nullable Vec3 hitLocation,
            boolean smoothCurve
    ) {
        int availableRails = player.getAbilities().instabuild ? Integer.MAX_VALUE : countNormalRails(player);
        BlockPos startPos = selection.startPos();
        BlockState startState = level.getBlockState(startPos);
        if (!isAnyRailBlock(startState)) {
            return new Result(false, null, startPos, selection.startPose(), clickedPos, selection.startPose(),
                    Direction.DOWN, false, false, 0, availableRails, "encantation.rail.status.start_missing");
        }

        // Keep start pose locked to the authoritative anchor pose if the start is already an anchor.
        Direction startAttachedFace = startState.getBlock() instanceof SplineRailAnchorBlock
                ? startState.getValue(SplineRailAnchorBlock.ATTACHED_FACE)
                : Direction.DOWN;
        RailPose baseStartPose = selection.startPose();
        if (startState.getBlock() instanceof SplineRailAnchorBlock
                && level.getBlockEntity(startPos) instanceof SplineRailAnchorBlockEntity startAnchorBe) {
            if (!level.isClientSide) {
                startAnchorBe.reconcileLoadedPartners();
            }
            baseStartPose = startAnchorBe.getAnchorPose();
            if (baseStartPose.forward().dot(selection.startPose().forward()) < 0.0D) {
                baseStartPose = baseStartPose.flippedForward();
            }
        }

        EndpointInfo endpoint = resolveTargetEndpoint(level, player, clickedPos, clickedFace, playerLook, hitLocation);
        if (endpoint == null) {
            BlockPos blockedPos = level.getBlockState(clickedPos).canBeReplaced() ? clickedPos : clickedPos.relative(clickedFace);
            return new Result(false, null, startPos, baseStartPose, blockedPos, baseStartPose,
                    clickedFace.getOpposite(), false, false, 0, availableRails, "encantation.rail.status.blocked");
        }

        if (startPos.equals(endpoint.pos())) {
            return new Result(false, null, startPos, baseStartPose, endpoint.pos(), endpoint.pose(),
                    endpoint.attachedFace(), endpoint.existingRail(), false, 0, availableRails, "encantation.rail.status.second_point");
        }

        // Reject duplicate connection between the exact same two anchors.
        if (level.getBlockEntity(startPos) instanceof SplineRailAnchorBlockEntity startBe
                && startBe.getConnectionTo(endpoint.pos()) != null) {
            return new Result(false, null, startPos, baseStartPose, endpoint.pos(), endpoint.pose(),
                    endpoint.attachedFace(), endpoint.existingRail(), false, 0, availableRails, "encantation.rail.status.already_connected");
        }

        if (endpoint.existingRail() && !level.isClientSide
                && level.getBlockEntity(endpoint.pos()) instanceof SplineRailAnchorBlockEntity endBe) {
            endBe.reconcileLoadedPartners();
        }

        boolean startPosFree = !isRailPortOccupied(level, startPos, startAttachedFace, baseStartPose, true);
        boolean startNegFree = !isRailPortOccupied(level, startPos, startAttachedFace, baseStartPose, false);
        boolean endPosFree = !endpoint.existingRail()
                || !isRailPortOccupied(level, endpoint.pos(), endpoint.attachedFace(), endpoint.pose(), true);
        boolean endNegFree = !endpoint.existingRail()
                || !isRailPortOccupied(level, endpoint.pos(), endpoint.attachedFace(), endpoint.pose(), false);

        int maxLength = EncantationConfig.getSplineRailMaxLength(level.isClientSide);
        GeometrySolution geom = solveGeometry(
                baseStartPose, endpoint.pose(), endpoint.existingRail(), smoothCurve, maxLength,
                startPosFree, startNegFree, endPosFree, endNegFree
        );
        int requiredRails = geom.spanRails() > 0
                ? (endpoint.existingRail() ? geom.spanRails() : geom.spanRails() + 1)
                : 0;

        if (!geom.valid()) {
            return new Result(false, geom.curve(), startPos, geom.resolvedStartPose(), endpoint.pos(), geom.resolvedEndPose(),
                    endpoint.attachedFace(), endpoint.existingRail(), false, requiredRails, availableRails, geom.statusTranslationKey());
        }

        List<BlockPos> straightVanillaPositions = resolveStraightGroundVanillaPositions(
                level, player, startPos, startAttachedFace, geom.resolvedStartPose(),
                endpoint.pos(), endpoint.attachedFace(), geom.resolvedEndPose(), endpoint.existingRail()
        );
        boolean straightVanillaGround = !straightVanillaPositions.isEmpty();
        if (straightVanillaGround) {
            requiredRails = straightVanillaPositions.size();
        }

        if (!player.getAbilities().instabuild && availableRails < requiredRails) {
            return new Result(false, geom.curve(), startPos, geom.resolvedStartPose(), endpoint.pos(), geom.resolvedEndPose(),
                    endpoint.attachedFace(), endpoint.existingRail(), straightVanillaGround, requiredRails, availableRails,
                    "encantation.rail.status.not_enough_rails");
        }

        String validKey = straightVanillaGround ? "encantation.rail.status.valid_straight" : "encantation.rail.status.valid";
        return new Result(true, geom.curve(), startPos, geom.resolvedStartPose(), endpoint.pos(), geom.resolvedEndPose(),
                endpoint.attachedFace(), endpoint.existingRail(), straightVanillaGround, requiredRails, availableRails, validKey);
    }

    /**
     * Pure geometry check: returns the horizontal cardinal step {@link Direction} if
     * {@code startPos -> endPos} is a flat, axis-aligned straight line on the ground with distance >= 2
     * and both resolved endpoint poses flat and collinear along that step. Otherwise returns {@code null}.
     */
    @Nullable
    public static Direction detectStraightGroundDirection(
            BlockPos startPos,
            Direction startAttachedFace,
            RailPose resolvedStartPose,
            BlockPos endPos,
            Direction endAttachedFace,
            RailPose resolvedEndPose
    ) {
        if (startAttachedFace != Direction.DOWN || endAttachedFace != Direction.DOWN) {
            return null;
        }
        if (startPos.getY() != endPos.getY()) {
            return null;
        }
        int dx = endPos.getX() - startPos.getX();
        int dz = endPos.getZ() - startPos.getZ();
        if (dx != 0 && dz != 0) {
            return null;
        }
        int dist = Math.abs(dx) + Math.abs(dz);
        if (dist < 2) {
            return null;
        }
        if (resolvedStartPose.up().y < STRAIGHT_GROUND_UP_MIN || resolvedEndPose.up().y < STRAIGHT_GROUND_UP_MIN) {
            return null;
        }
        if (Math.abs(resolvedStartPose.forward().y) > STRAIGHT_GROUND_MAX_PITCH_Y
                || Math.abs(resolvedEndPose.forward().y) > STRAIGHT_GROUND_MAX_PITCH_Y) {
            return null;
        }
        Direction step;
        if (dx > 0) {
            step = Direction.EAST;
        } else if (dx < 0) {
            step = Direction.WEST;
        } else if (dz > 0) {
            step = Direction.SOUTH;
        } else {
            step = Direction.NORTH;
        }
        Vec3 stepVec = Vec3.atLowerCornerOf(step.getNormal());
        if (resolvedStartPose.forward().dot(stepVec) < STRAIGHT_GROUND_ALIGN_MIN
                || resolvedEndPose.forward().dot(stepVec) < STRAIGHT_GROUND_ALIGN_MIN) {
            return null;
        }
        return step;
    }

    /**
     * Returns the ordered list of {@link BlockPos} cells where vanilla rails should be placed for
     * {@code result} when it forms a straight ground track fully supported on sturdy ground with
     * replaceable intermediate cells; returns an empty list otherwise (keep as a spline).
     */
    public static List<BlockPos> resolveStraightGroundVanillaPositions(
            Level level,
            Player player,
            Result result
    ) {
        if (!result.valid()) {
            return List.of();
        }
        BlockState startState = level.getBlockState(result.startPos());
        Direction startAttachedFace = startState.getBlock() instanceof SplineRailAnchorBlock
                ? startState.getValue(SplineRailAnchorBlock.ATTACHED_FACE)
                : Direction.DOWN;
        return resolveStraightGroundVanillaPositions(
                level, player, result.startPos(), startAttachedFace, result.resolvedStartPose(),
                result.endPos(), result.endAttachedFace(), result.resolvedEndPose(), result.endIsExistingRail()
        );
    }

    private static List<BlockPos> resolveStraightGroundVanillaPositions(
            Level level,
            Player player,
            BlockPos startPos,
            Direction startAttachedFace,
            RailPose resolvedStartPose,
            BlockPos endPos,
            Direction endAttachedFace,
            RailPose resolvedEndPose,
            boolean endIsExistingRail
    ) {
        Direction step = detectStraightGroundDirection(
                startPos, startAttachedFace, resolvedStartPose, endPos, endAttachedFace, resolvedEndPose
        );
        if (step == null) {
            return List.of();
        }
        int dist = Math.abs(endPos.getX() - startPos.getX()) + Math.abs(endPos.getZ() - startPos.getZ());
        ItemStack held = player.getMainHandItem();
        BlockState vanillaRailTemplate = Blocks.RAIL.defaultBlockState();
        List<BlockPos> positions = new ArrayList<>(endIsExistingRail ? dist - 1 : dist);

        for (int i = 1; i < dist; i++) {
            BlockPos pos = startPos.relative(step, i);
            if (!canPlaceVanillaRailCell(level, player, held, vanillaRailTemplate, pos)) {
                return List.of();
            }
            positions.add(pos.immutable());
        }
        if (!endIsExistingRail) {
            if (!canPlaceVanillaRailCell(level, player, held, vanillaRailTemplate, endPos)) {
                return List.of();
            }
            positions.add(endPos.immutable());
        }
        return positions;
    }

    private static boolean canPlaceVanillaRailCell(
            Level level,
            Player player,
            ItemStack held,
            BlockState vanillaRailTemplate,
            BlockPos pos
    ) {
        if (!level.isInWorldBounds(pos) || !level.isLoaded(pos)) {
            return false;
        }
        if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, Direction.UP, held)) {
            return false;
        }
        if (!level.getBlockState(pos).canBeReplaced() || level.getFluidState(pos).is(FluidTags.LAVA)) {
            return false;
        }
        return Block.canSupportRigidBlock(level, pos.below()) && vanillaRailTemplate.canSurvive(level, pos);
    }

    /**
     * Returns {@code true} if the specified end ({@code +basePose.forward()} when {@code positiveEnd}
     * is {@code true}, else {@code -basePose.forward()}) of the existing rail/anchor at {@code pos}
     * is already connected to a spline curve or an adjacent collinear rail.
     */
    public static boolean isRailPortOccupied(
            Level level,
            BlockPos pos,
            Direction attachedFace,
            RailPose basePose,
            boolean positiveEnd
    ) {
        Vec3 outwardDir = positiveEnd ? basePose.forward() : basePose.forward().scale(-1.0D);
        if (level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity anchorBe
                && RailTopology.isAnchorPortOccupiedBySpline(anchorBe.getConnections().values(), outwardDir)) {
            return true;
        }
        RailTopology.RailGraphView view = RailTopology.ofLevel(level);
        if (RailTopology.findAdjacentStraightAnchor(view, pos, attachedFace, outwardDir) != null) {
            return true;
        }
        if (attachedFace == Direction.DOWN) {
            return hasAdjacentConnectedFloorRail(level, pos, basePose, positiveEnd, outwardDir);
        }
        return false;
    }

    private static boolean hasAdjacentConnectedFloorRail(
            Level level,
            BlockPos pos,
            RailPose basePose,
            boolean positiveEnd,
            Vec3 outwardDir
    ) {
        Direction step = RailTopology.horizontalRailAxis(basePose, positiveEnd);
        if (step == null) {
            return false;
        }
        double halfSpan = Math.abs(outwardDir.y) >= 0.25D ? Math.sqrt(0.5D) : 0.5D;
        Vec3 edgePos = basePose.position().add(outwardDir.scale(halfSpan));
        BlockPos ahead = pos.relative(step);
        BlockPos[] candidates = outwardDir.y > 0.25D
                ? new BlockPos[]{ahead.above(), ahead}
                : new BlockPos[]{ahead, ahead.below(), ahead.above()};

        for (BlockPos cand : candidates) {
            if (!level.isLoaded(cand)) {
                continue;
            }
            BlockState candState = level.getBlockState(cand);
            if (BaseRailBlock.isRail(candState)) {
                var shape = ((BaseRailBlock) candState.getBlock()).getRailDirection(candState, level, cand, null);
                TrackSegment candSeg = TrackSegment.vanillaRail(cand, shape);
                if (TrackSegment.isEndpointConnected(candSeg, edgePos, outwardDir)) {
                    return true;
                }
            } else if (candState.getBlock() instanceof SplineRailAnchorBlock
                    && candState.getValue(SplineRailAnchorBlock.ATTACHED_FACE) == Direction.DOWN) {
                TrackSegment anchorSeg = TrackSegment.resolve(level, TrackSegment.Kind.SINGLE_ANCHOR, cand, cand, null);
                if (anchorSeg != null && TrackSegment.isEndpointConnected(anchorSeg, edgePos, outwardDir)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private static EndpointInfo resolveTargetEndpoint(
            Level level,
            Player player,
            BlockPos clickedPos,
            Direction clickedFace,
            Vec3 playerLook,
            @Nullable Vec3 hitLocation
    ) {
        BlockState clickedState = level.getBlockState(clickedPos);
        if (isAnyRailBlock(clickedState)) {
            return resolveExistingRailEndpoint(level, clickedPos, clickedState, playerLook, hitLocation);
        }

        BlockPos endPos = clickedState.canBeReplaced() ? clickedPos : clickedPos.relative(clickedFace);
        Direction endAttachedFace = clickedFace.getOpposite();
        if (!level.isInWorldBounds(endPos)) {
            return null;
        }
        BlockState targetOccupant = level.getBlockState(endPos);
        if (isAnyRailBlock(targetOccupant)) {
            return resolveExistingRailEndpoint(level, endPos, targetOccupant, playerLook, hitLocation);
        }
        if (!targetOccupant.canBeReplaced()) {
            return null;
        }
        BlockPos supportPos = endPos.relative(endAttachedFace);
        if (!level.getBlockState(supportPos).isFaceSturdy(level, supportPos, endAttachedFace.getOpposite())) {
            return null;
        }
        RailPose pose = RailPose.resolveSurfacePlacementPose(
                level, endPos, endAttachedFace, playerLook, hitLocation, !player.isShiftKeyDown()
        );
        return new EndpointInfo(endPos, endAttachedFace, pose, false);
    }

    private static EndpointInfo resolveExistingRailEndpoint(
            Level level,
            BlockPos pos,
            BlockState state,
            Vec3 playerLook,
            @Nullable Vec3 hitLocation
    ) {
        if (state.getBlock() instanceof SplineRailAnchorBlock) {
            Direction attachedFace = state.getValue(SplineRailAnchorBlock.ATTACHED_FACE);
            RailPose pose = level.getBlockEntity(pos) instanceof SplineRailAnchorBlockEntity be
                    ? be.getAnchorPose()
                    : RailPose.resolveSurfacePlacementPose(level, pos, attachedFace, playerLook, hitLocation, false);
            return new EndpointInfo(pos, attachedFace, pose, true);
        }
        return new EndpointInfo(pos, Direction.DOWN, resolveVanillaAnchorPose(pos, state, playerLook), true);
    }

    /**
     * Resolves a strictly cardinal anchor pose when converting a vanilla floor rail to an anchor
     * (preserving ascending slope poses and snapping curved vanilla rails to the nearest cardinal axis).
     */
    public static RailPose resolveVanillaAnchorPose(BlockPos pos, BlockState state, Vec3 playerLook) {
        RailPose pose = RailPose.fromVanillaRail(pos, state, playerLook);
        // Flat curved vanilla rails produce a 45° diagonal tangent; snap flat floor poses to cardinal.
        if (Math.abs(pose.up().y) > 0.95D && Math.abs(pose.forward().y) < 0.05D) {
            double ax = Math.abs(pose.forward().x);
            double az = Math.abs(pose.forward().z);
            if (ax > 0.1D && az > 0.1D) {
                Direction cardinal = RailPose.resolveManualCardinalDirection(pos, Direction.DOWN, playerLook, null);
                return RailPose.of(RailPose.anchorPosition(pos, Direction.DOWN), Vec3.atLowerCornerOf(cardinal.getNormal()), new Vec3(0.0D, 1.0D, 0.0D));
            }
        }
        return pose;
    }

    private static boolean isFlushAdjacentConnection(RailPose startEdge, RailPose endEdge) {
        return startEdge.position().distanceTo(endEdge.position()) < MIN_EDGE_CHORD
                && startEdge.forward().dot(endEdge.forward()) > RailTopology.EDGE_ANCHORED_CONNECT_ALIGN_MIN;
    }

    public static boolean isAnyRailBlock(BlockState state) {
        return state.getBlock() instanceof BaseRailBlock || state.getBlock() instanceof SplineRailAnchorBlock;
    }

    public static int countNormalRails(Player player) {
        Inventory inv = player.getInventory();
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.is(Items.RAIL)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * Consumes {@code count} normal vanilla rails from the player's inventory (main hand first,
     * then hotbar/main inventory). Returns {@code true} if the full count was consumed.
     */
    public static boolean consumeNormalRails(Player player, int count) {
        if (player.getAbilities().instabuild || count <= 0) {
            return true;
        }
        if (countNormalRails(player) < count) {
            return false;
        }
        int remaining = count;
        Inventory inv = player.getInventory();
        int selectedSlot = inv.selected;
        ItemStack mainHand = player.getMainHandItem();
        if (mainHand.is(Items.RAIL)) {
            int take = Math.min(remaining, mainHand.getCount());
            mainHand.shrink(take);
            remaining -= take;
        }
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            if (i == selectedSlot) {
                continue;
            }
            ItemStack stack = inv.getItem(i);
            if (stack.is(Items.RAIL)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        return remaining == 0;
    }
}
