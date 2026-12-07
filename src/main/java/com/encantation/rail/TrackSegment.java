package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import javax.annotation.Nullable;

/**
 * Unified 1D parameterized track segment representing any rail in the world:
 * <ul>
 *   <li>{@link Kind#VANILLA_RAIL}: flat, 45° ascending, or smooth quarter-circle curved vanilla {@link BaseRailBlock}.</li>
 *   <li>{@link Kind#SINGLE_ANCHOR}: 1-block flush {@link SplineRailAnchorBlock} (floor, wall, ceiling, or slope).</li>
 *   <li>{@link Kind#STRAIGHT_LINK}: straight span between two adjacent collinear anchors.</li>
 *   <li>{@link Kind#SPLINE_CURVE}: 3D Hermite {@link SplineConnection} between two anchors.</li>
 * </ul>
 */
public final class TrackSegment {
    public static final double SQRT_TWO = Math.sqrt(2.0D);
    public static final double CURVE_RADIUS = 0.5D;
    public static final double CURVE_ARC_LENGTH = Math.PI * 0.25D; // 0.5 * (pi/2)
    private static final double MIN_CONNECT_DOT = 0.20D;
    private static final double MAX_CONNECT_GAP_SQ = 0.45D * 0.45D;

    public enum Kind {
        VANILLA_RAIL(0),
        SINGLE_ANCHOR(1),
        STRAIGHT_LINK(2),
        SPLINE_CURVE(3);

        private final byte id;

        Kind(int id) {
            this.id = (byte) id;
        }

        public byte id() {
            return this.id;
        }

        public static Kind fromId(byte id) {
            return switch (id) {
                case 0 -> VANILLA_RAIL;
                case 1 -> SINGLE_ANCHOR;
                case 2 -> STRAIGHT_LINK;
                case 3 -> SPLINE_CURVE;
                default -> VANILLA_RAIL;
            };
        }

        public boolean isSplineType() {
            return this != VANILLA_RAIL;
        }
    }

    public record NextSegment(
            TrackSegment segment,
            boolean derailedCorner,
            @Nullable BlockPos derailedCornerPos
    ) {
        public static NextSegment of(TrackSegment seg) {
            return new NextSegment(seg, false, null);
        }

        public static NextSegment derail(BlockPos cornerPos) {
            return new NextSegment(null, true, cornerPos);
        }
    }

    private final Kind kind;
    private final BlockPos startPos;
    private final BlockPos endPos;
    @Nullable
    private final RailShape vanillaShape;
    @Nullable
    private final SplineCurve curve;
    private final boolean edgeAnchored;
    private final double arcLength;

    private TrackSegment(
            Kind kind,
            BlockPos startPos,
            BlockPos endPos,
            @Nullable RailShape vanillaShape,
            @Nullable SplineCurve curve,
            boolean edgeAnchored,
            double arcLength
    ) {
        this.kind = kind;
        this.startPos = startPos.immutable();
        this.endPos = endPos.immutable();
        this.vanillaShape = vanillaShape;
        this.curve = curve;
        this.edgeAnchored = edgeAnchored;
        this.arcLength = arcLength;
    }

    public static TrackSegment vanillaRail(BlockPos pos, RailShape shape) {
        double len = vanillaArcLength(shape);
        return new TrackSegment(Kind.VANILLA_RAIL, pos, pos, shape, null, false, len);
    }

    public static TrackSegment singleAnchor(BlockPos pos, SplineCurve curve) {
        return new TrackSegment(Kind.SINGLE_ANCHOR, pos, pos, null, curve, false, curve.arcLength());
    }

    public static TrackSegment straightLink(BlockPos startPos, BlockPos endPos, SplineCurve curve) {
        return new TrackSegment(Kind.STRAIGHT_LINK, startPos, endPos, null, curve, false, curve.arcLength());
    }

    public static TrackSegment splineCurve(BlockPos startPos, BlockPos endPos, SplineCurve curve, boolean edgeAnchored) {
        return new TrackSegment(Kind.SPLINE_CURVE, startPos, endPos, null, curve, edgeAnchored, curve.arcLength());
    }

    public Kind kind() {
        return this.kind;
    }

    public BlockPos startPos() {
        return this.startPos;
    }

    public BlockPos endPos() {
        return this.endPos;
    }

    @Nullable
    public RailShape vanillaShape() {
        return this.vanillaShape;
    }

    @Nullable
    public SplineCurve curve() {
        return this.curve;
    }

    public boolean isEdgeAnchored() {
        return this.edgeAnchored;
    }

    public boolean isSplineType() {
        return this.kind.isSplineType();
    }

    public double arcLength() {
        return this.arcLength;
    }

    public static double vanillaArcLength(RailShape shape) {
        if (shape.isAscending()) {
            return SQRT_TWO;
        }
        if (MinecartMomentumPhysics.isCurvedVanillaRail(shape)) {
            return CURVE_ARC_LENGTH;
        }
        return 1.0D;
    }

    /**
     * Evaluates exact 3D position, unit tangent, surface up normal, right vector, and orientation
     * quaternion at arc-length distance {@code s} in {@code [0, arcLength()]}.
     */
    public SplineCurve.Frame evaluateAtDistance(double distance) {
        if (this.kind == Kind.VANILLA_RAIL) {
            return evaluateVanillaRail(this.startPos, this.vanillaShape, distance);
        }
        return this.curve.evaluateAtDistance(distance);
    }

    /**
     * Evaluates any of the 10 vanilla {@link RailShape}s analytically (straight, 45° slope, or
     * smooth radius-0.5 quarter-circle curve) with C1-continuous edge tangents.
     */
    public static SplineCurve.Frame evaluateVanillaRail(BlockPos pos, RailShape shape, double distance) {
        double len = vanillaArcLength(shape);
        double s = Math.max(0.0D, Math.min(len, distance));
        double x = pos.getX();
        double y = pos.getY() + RailPose.SURFACE_OFFSET;
        double z = pos.getZ();

        Vec3 p;
        Vec3 fwd;
        Vec3 up;

        switch (shape) {
            case NORTH_SOUTH -> {
                p = new Vec3(x + 0.5D, y, z + s);
                fwd = new Vec3(0.0D, 0.0D, 1.0D);
                up = new Vec3(0.0D, 1.0D, 0.0D);
            }
            case EAST_WEST -> {
                p = new Vec3(x + s, y, z + 0.5D);
                fwd = new Vec3(1.0D, 0.0D, 0.0D);
                up = new Vec3(0.0D, 1.0D, 0.0D);
            }
            case ASCENDING_EAST -> {
                double t = s / SQRT_TWO;
                p = new Vec3(x + t, y + t, z + 0.5D);
                fwd = new Vec3(1.0D / SQRT_TWO, 1.0D / SQRT_TWO, 0.0D);
                up = new Vec3(-1.0D / SQRT_TWO, 1.0D / SQRT_TWO, 0.0D);
            }
            case ASCENDING_WEST -> {
                double t = s / SQRT_TWO;
                p = new Vec3(x + 1.0D - t, y + t, z + 0.5D);
                fwd = new Vec3(-1.0D / SQRT_TWO, 1.0D / SQRT_TWO, 0.0D);
                up = new Vec3(1.0D / SQRT_TWO, 1.0D / SQRT_TWO, 0.0D);
            }
            case ASCENDING_NORTH -> {
                double t = s / SQRT_TWO;
                p = new Vec3(x + 0.5D, y + t, z + 1.0D - t);
                fwd = new Vec3(0.0D, 1.0D / SQRT_TWO, -1.0D / SQRT_TWO);
                up = new Vec3(0.0D, 1.0D / SQRT_TWO, 1.0D / SQRT_TWO);
            }
            case ASCENDING_SOUTH -> {
                double t = s / SQRT_TWO;
                p = new Vec3(x + 0.5D, y + t, z + t);
                fwd = new Vec3(0.0D, 1.0D / SQRT_TWO, 1.0D / SQRT_TWO);
                up = new Vec3(0.0D, 1.0D / SQRT_TWO, -1.0D / SQRT_TWO);
            }
            case SOUTH_EAST -> {
                double theta = s / CURVE_RADIUS; // [0, pi/2]: South edge (x+0.5, z+1) -> East edge (x+1, z+0.5)
                double cos = Math.cos(theta);
                double sin = Math.sin(theta);
                p = new Vec3(x + 1.0D - CURVE_RADIUS * cos, y, z + 1.0D - CURVE_RADIUS * sin);
                fwd = new Vec3(sin, 0.0D, -cos);
                up = new Vec3(0.0D, 1.0D, 0.0D);
            }
            case SOUTH_WEST -> {
                double theta = s / CURVE_RADIUS; // [0, pi/2]: South edge (x+0.5, z+1) -> West edge (x, z+0.5)
                double cos = Math.cos(theta);
                double sin = Math.sin(theta);
                p = new Vec3(x + CURVE_RADIUS * cos, y, z + 1.0D - CURVE_RADIUS * sin);
                fwd = new Vec3(-sin, 0.0D, -cos);
                up = new Vec3(0.0D, 1.0D, 0.0D);
            }
            case NORTH_WEST -> {
                double theta = s / CURVE_RADIUS; // [0, pi/2]: North edge (x+0.5, z) -> West edge (x, z+0.5)
                double cos = Math.cos(theta);
                double sin = Math.sin(theta);
                p = new Vec3(x + CURVE_RADIUS * cos, y, z + CURVE_RADIUS * sin);
                fwd = new Vec3(-sin, 0.0D, cos);
                up = new Vec3(0.0D, 1.0D, 0.0D);
            }
            case NORTH_EAST -> {
                double theta = s / CURVE_RADIUS; // [0, pi/2]: North edge (x+0.5, z) -> East edge (x+1, z+0.5)
                double cos = Math.cos(theta);
                double sin = Math.sin(theta);
                p = new Vec3(x + 1.0D - CURVE_RADIUS * cos, y, z + CURVE_RADIUS * sin);
                fwd = new Vec3(sin, 0.0D, cos);
                up = new Vec3(0.0D, 1.0D, 0.0D);
            }
            default -> {
                p = new Vec3(x + 0.5D, y, z + 0.5D);
                fwd = new Vec3(0.0D, 0.0D, 1.0D);
                up = new Vec3(0.0D, 1.0D, 0.0D);
            }
        }

        Vec3 right = up.cross(fwd).normalize();
        Quaternionf orient = MinecartMomentumPhysics.orientationFromBasis(right, up, fwd, new Quaternionf());
        return new SplineCurve.Frame(p, fwd, up, right, orient);
    }

    /**
     * Projects an arbitrary world position onto this segment's arc-length parameter {@code [0, arcLength()]}.
     */
    public double projectPositionToDistance(Vec3 worldPos) {
        if (this.kind != Kind.VANILLA_RAIL) {
            return MinecartMomentumPhysics.findClosestPointOnCurve(this.curve, worldPos).distance();
        }
        return projectPositionToVanillaDistance(this.startPos, this.vanillaShape, worldPos);
    }

    public static double projectPositionToVanillaDistance(BlockPos pos, RailShape shape, Vec3 worldPos) {
        double lx = worldPos.x - pos.getX();
        double lz = worldPos.z - pos.getZ();
        return switch (shape) {
            case NORTH_SOUTH -> Mth.clamp(lz, 0.0D, 1.0D);
            case EAST_WEST -> Mth.clamp(lx, 0.0D, 1.0D);
            case ASCENDING_EAST -> Mth.clamp(lx, 0.0D, 1.0D) * SQRT_TWO;
            case ASCENDING_WEST -> Mth.clamp(1.0D - lx, 0.0D, 1.0D) * SQRT_TWO;
            case ASCENDING_NORTH -> Mth.clamp(1.0D - lz, 0.0D, 1.0D) * SQRT_TWO;
            case ASCENDING_SOUTH -> Mth.clamp(lz, 0.0D, 1.0D) * SQRT_TWO;
            case SOUTH_EAST -> projectQuarterArc(1.0D - lx, 1.0D - lz);
            case SOUTH_WEST -> projectQuarterArc(lx, 1.0D - lz);
            case NORTH_WEST -> projectQuarterArc(lx, lz);
            case NORTH_EAST -> projectQuarterArc(1.0D - lx, lz);
        };
    }

    private static double projectQuarterArc(double dxFromCorner, double dzFromCorner) {
        double rx = Math.max(0.0D, dxFromCorner);
        double rz = Math.max(0.0D, dzFromCorner);
        if (rx < 1.0E-6D && rz < 1.0E-6D) {
            return CURVE_ARC_LENGTH * 0.5D;
        }
        double theta = Mth.clamp(Math.atan2(rz, rx), 0.0D, Math.PI * 0.5D);
        return theta * CURVE_RADIUS;
    }

    /**
     * Resolves a {@link TrackSegment} from the world for {@code (kind, startPos, endPos)}.
     */
    @Nullable
    public static TrackSegment resolve(
            Level level,
            Kind kind,
            @Nullable BlockPos startPos,
            @Nullable BlockPos endPos,
            @Nullable AbstractMinecart cart
    ) {
        if (startPos == null || !level.isLoaded(startPos)) {
            return null;
        }
        if (kind == Kind.VANILLA_RAIL) {
            BlockState state = level.getBlockState(startPos);
            if (!BaseRailBlock.isRail(state)) {
                return null;
            }
            RailShape shape = ((BaseRailBlock) state.getBlock()).getRailDirection(state, level, startPos, cart);
            return vanillaRail(startPos, shape);
        }
        if (!(level.getBlockEntity(startPos) instanceof SplineRailAnchorBlockEntity startBe)) {
            return null;
        }
        if (kind == Kind.SINGLE_ANCHOR) {
            return singleAnchor(startPos, startBe.getSingleAnchorCurve());
        }
        if (endPos == null) {
            return null;
        }
        if (kind == Kind.SPLINE_CURVE) {
            SplineConnection conn = startBe.getConnectionTo(endPos);
            if (conn == null || (!level.isClientSide && !startBe.verifyOrPruneLoadedPartner(endPos))) {
                return null;
            }
            return splineCurve(startPos, endPos, conn.curve(), conn.isEdgeAnchored());
        }
        if (!level.isLoaded(endPos)
                || !(level.getBlockEntity(endPos) instanceof SplineRailAnchorBlockEntity endBe)) {
            return null;
        }
        Vec3 dir = endBe.getAnchorPose().position().subtract(startBe.getAnchorPose().position());
        if (dir.lengthSqr() < 1.0E-4D) {
            return null;
        }
        RailPose startPose = startBe.getAnchorPose();
        if (startPose.forward().dot(dir) < 0.0D) startPose = startPose.flippedForward();
        RailPose endPose = endBe.getAnchorPose();
        if (endPose.forward().dot(dir) < 0.0D) endPose = endPose.flippedForward();
        return straightLink(startPos, endPos, SplineCurve.createStraight(startPose, endPose));
    }

    /**
     * Resolves the next connected {@link TrackSegment} when exiting {@code current} at
     * {@code (arrivalPos, exitPos, exitDir)} with speed {@code exitSpeedMag}, seamlessly bridging
     * vanilla rails, spline anchors, and 3D spline curves in one unified lookup.
     */
    @Nullable
    public static NextSegment findNext(
            Level level,
            TrackSegment current,
            boolean exitedForward,
            Vec3 exitPos,
            Vec3 exitDir,
            Vec3 exitUp,
            double exitSpeedMag,
            @Nullable Vec3 steerHint,
            @Nullable AbstractMinecart cart,
            MinecartEngineState state
    ) {
        BlockPos arrivalPos = exitedForward ? current.endPos() : current.startPos();
        BlockPos cameFromPos = exitedForward ? current.startPos() : current.endPos();

        // 1. Exiting an edge-anchored spline curve steps onto its endpoint anchor block.
        if (current.kind() == Kind.SPLINE_CURVE && current.isEdgeAnchored()) {
            TrackSegment anchorSeg = resolve(level, Kind.SINGLE_ANCHOR, arrivalPos, arrivalPos, cart);
            return anchorSeg != null ? NextSegment.of(anchorSeg) : null;
        }

        // 2. Exiting a spline anchor or legacy spline checks explicit splines & adjacent anchors first.
        if (current.isSplineType()) {
            boolean fromSingleAnchor = current.kind() == Kind.SINGLE_ANCHOR;
            RailTopology.RailGraphView view = RailTopology.ofLevel(level);
            RailTopology.AnchorTransition next = RailTopology.findNextSegment(
                    view, arrivalPos, cameFromPos, exitDir, steerHint, fromSingleAnchor
            );
            if (next != null && !next.straightLink() && !level.isClientSide
                    && level.getBlockEntity(arrivalPos) instanceof SplineRailAnchorBlockEntity arrivalBe
                    && !arrivalBe.verifyOrPruneLoadedPartner(next.endPos())) {
                next = RailTopology.findNextSegment(
                        view, arrivalPos, cameFromPos, exitDir, steerHint, fromSingleAnchor
                );
            }
            if (next != null) {
                Kind nextKind = next.straightLink()
                        ? (next.startPos().equals(next.endPos()) ? Kind.SINGLE_ANCHOR : Kind.STRAIGHT_LINK)
                        : Kind.SPLINE_CURVE;
                TrackSegment resolved = resolve(level, nextKind, next.startPos(), next.endPos(), cart);
                if (resolved != null) {
                    return NextSegment.of(resolved);
                }
            }
            // Fall through to adjacent floor vanilla rail ONLY if this anchor is upright-ish (never from ceilings/walls).
            if (exitUp.y > 0.25D) {
                return findAdjacentFloorSegment(level, arrivalPos, null, exitPos, exitDir, exitSpeedMag, cart, state, false);
            }
            return null;
        }

        // 3. Exiting a vanilla rail checks adjacent vanilla rails OR adjacent floor spline anchors.
        RailShape prevShape = current.vanillaShape();
        boolean ascendingUphill = prevShape != null && prevShape.isAscending() && exitDir.y > 0.25D;
        return findAdjacentFloorSegment(
                level, arrivalPos, prevShape, exitPos, exitDir, exitSpeedMag, cart, state, ascendingUphill
        );
    }

    @Nullable
    private static NextSegment findAdjacentFloorSegment(
            Level level,
            BlockPos fromPos,
            @Nullable RailShape prevVanillaShape,
            Vec3 exitPos,
            Vec3 exitDir,
            double exitSpeedMag,
            @Nullable AbstractMinecart cart,
            MinecartEngineState state,
            boolean ascendingUphill
    ) {
        if (exitDir.horizontalDistanceSqr() < 1.0E-4D) {
            return null;
        }
        Direction step = Direction.getNearest(exitDir.x, 0.0D, exitDir.z);
        BlockPos ahead = fromPos.relative(step);

        // Priority order matches Minecraft rail slope connectivity:
        // ascending uphill -> ahead.above() first; otherwise ahead, then ahead.below(), then ahead.above().
        BlockPos[] candidates = ascendingUphill
                ? new BlockPos[]{ahead.above(), ahead}
                : new BlockPos[]{ahead, ahead.below(), ahead.above()};

        for (BlockPos cand : candidates) {
            if (!level.isLoaded(cand) || state.isBlockIgnored(cand)) {
                continue;
            }
            BlockState candState = level.getBlockState(cand);
            if (BaseRailBlock.isRail(candState)) {
                RailShape nextShape = ((BaseRailBlock) candState.getBlock()).getRailDirection(candState, level, cand, cart);
                TrackSegment nextSeg = vanillaRail(cand, nextShape);
                if (!isEndpointConnected(nextSeg, exitPos, exitDir)) {
                    continue;
                }
                if (MinecartMomentumPhysics.shouldDerailVanillaCorner(prevVanillaShape, nextShape, exitSpeedMag)) {
                    return NextSegment.derail(cand);
                }
                return NextSegment.of(nextSeg);
            }
            if (candState.getBlock() instanceof SplineRailAnchorBlock
                    && candState.getValue(SplineRailAnchorBlock.ATTACHED_FACE) == Direction.DOWN) {
                TrackSegment anchorSeg = resolve(level, Kind.SINGLE_ANCHOR, cand, cand, cart);
                if (anchorSeg != null && isEndpointConnected(anchorSeg, exitPos, exitDir)) {
                    return NextSegment.of(anchorSeg);
                }
            }
        }
        return null;
    }

    /**
     * Checks that at least one endpoint of {@code candidate} connects near {@code exitPos} with a
     * compatible heading along {@code exitDir}.
     */
    static boolean isEndpointConnected(TrackSegment candidate, Vec3 exitPos, Vec3 exitDir) {
        SplineCurve.Frame startFrame = candidate.evaluateAtDistance(0.0D);
        double d0Sq = startFrame.position().distanceToSqr(exitPos);
        if (d0Sq <= MAX_CONNECT_GAP_SQ && startFrame.forward().dot(exitDir) > MIN_CONNECT_DOT) {
            return true;
        }
        SplineCurve.Frame endFrame = candidate.evaluateAtDistance(candidate.arcLength());
        double d1Sq = endFrame.position().distanceToSqr(exitPos);
        return d1Sq <= MAX_CONNECT_GAP_SQ && endFrame.forward().scale(-1.0D).dot(exitDir) > MIN_CONNECT_DOT;
    }
}
