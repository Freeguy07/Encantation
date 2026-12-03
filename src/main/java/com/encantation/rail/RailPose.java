package com.encantation.rail;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Immutable 3D rail anchor pose consisting of world contact {@link #position}, unit {@link #forward}
 * tangent, and unit surface {@link #up} normal (orthonormalized into a right-handed basis where
 * {@code right = up x forward}).
 */
public record RailPose(Vec3 position, Vec3 forward, Vec3 up) {
    public static final double SURFACE_OFFSET = 0.0625D; // 1/16 block off the supporting block face
    private static final double EPS = 1.0E-6D;
    private static final double SQRT_HALF = Math.sqrt(0.5D);
    private static final double WALL_HIT_DEADZONE = 0.08D;

    private static final StreamCodec<ByteBuf, Vec3> VEC3_STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x,
            ByteBufCodecs.DOUBLE, Vec3::y,
            ByteBufCodecs.DOUBLE, Vec3::z,
            Vec3::new
    );

    public static final StreamCodec<ByteBuf, RailPose> STREAM_CODEC = StreamCodec.composite(
            VEC3_STREAM_CODEC, RailPose::position,
            VEC3_STREAM_CODEC, RailPose::forward,
            VEC3_STREAM_CODEC, RailPose::up,
            RailPose::of
    );

    /**
     * Constructs an orthonormalized {@link RailPose} guaranteeing {@code |forward| = |up| = 1}
     * and {@code forward . up = 0}.
     */
    public static RailPose of(Vec3 position, Vec3 forward, Vec3 up) {
        Vec3 normUp = safeNormalize(up, new Vec3(0.0D, 1.0D, 0.0D));
        Vec3 projFwd = forward.subtract(normUp.scale(forward.dot(normUp)));
        Vec3 normFwd = safeNormalize(projFwd, fallbackTangent(normUp));
        return new RailPose(position, normFwd, normUp);
    }

    public Vec3 right() {
        return this.up.cross(this.forward).normalize();
    }

    public RailPose flippedForward() {
        return new RailPose(this.position, this.forward.scale(-1.0D), this.up);
    }

    public RailPose offsetAlongForward(double delta) {
        return new RailPose(this.position.add(this.forward.scale(delta)), this.forward, this.up);
    }

    /**
     * Computes the world contact position on a block cell for a rail mounted flush on
     * {@code attachedFace} (where {@code attachedFace} points FROM the rail cell INTO the
     * supporting solid block, e.g. {@link Direction#DOWN} for floor, {@link Direction#UP} for ceiling).
     */
    public static Vec3 anchorPosition(BlockPos pos, Direction attachedFace) {
        Vec3 center = Vec3.atCenterOf(pos);
        Vec3 intoSupport = Vec3.atLowerCornerOf(attachedFace.getNormal());
        return center.add(intoSupport.scale(0.5D - SURFACE_OFFSET));
    }

    /**
     * Derives a cardinal {@link RailPose} on the surface defined by {@code attachedFace}
     * (4 cardinal directions on the surface plane).
     */
    public static RailPose fromSurfaceAndLook(BlockPos pos, Direction attachedFace, Vec3 lookVec) {
        return fromSurfaceAndLook(pos, attachedFace, lookVec, 4);
    }

    /**
     * Derives a {@link RailPose} on {@code attachedFace} snapping heading onto {@code headingSteps}
     * evenly spaced angles around the surface normal (4 = cardinal-only).
     */
    public static RailPose fromSurfaceAndLook(BlockPos pos, Direction attachedFace, Vec3 lookVec, int headingSteps) {
        Vec3 surfaceNormal = Vec3.atLowerCornerOf(attachedFace.getOpposite().getNormal());
        Vec3 refA = fallbackTangent(surfaceNormal);
        Vec3 refB = surfaceNormal.cross(refA).normalize();

        Vec3 projected = lookVec.subtract(surfaceNormal.scale(lookVec.dot(surfaceNormal)));
        if (projected.lengthSqr() < EPS) {
            projected = refA;
        } else {
            projected = projected.normalize();
        }

        double angle = Math.atan2(projected.dot(refB), projected.dot(refA));
        double step = (Math.PI * 2.0D) / Math.max(4, headingSteps);
        double snapped = Math.round(angle / step) * step;
        Vec3 forward = refA.scale(Math.cos(snapped)).add(refB.scale(Math.sin(snapped))).normalize();

        return of(anchorPosition(pos, attachedFace), forward, surfaceNormal);
    }

    /**
     * Deterministic, cardinal-only surface placement pose shared by the client placement arrow
     * indicator and authoritative server placement:
     * <ul>
     *   <li>Auto-aligns with adjacent rails on the same surface (unless {@code allowAutoAlign} is false).</li>
     *   <li>On floors and ceilings, derives cardinal heading from horizontal look (never degenerates looking straight up/down).</li>
     *   <li>On walls, uses the cursor's hit quadrant relative to the block face center (top/bottom = vertical, left/right = horizontal) with look fallback near the center deadzone.</li>
     * </ul>
     */
    public static RailPose resolveSurfacePlacementPose(
            @Nullable Level level,
            BlockPos placePos,
            Direction attachedFace,
            Vec3 playerLook,
            @Nullable Vec3 hitLocation,
            boolean allowAutoAlign
    ) {
        Vec3 surfaceNormal = Vec3.atLowerCornerOf(attachedFace.getOpposite().getNormal());
        if (level != null && allowAutoAlign) {
            Direction neighborDir = findNeighborAlignedCardinal(level, placePos, attachedFace, playerLook);
            if (neighborDir != null) {
                return of(anchorPosition(placePos, attachedFace), Vec3.atLowerCornerOf(neighborDir.getNormal()), surfaceNormal);
            }
        }
        Direction manual = resolveManualCardinalDirection(placePos, attachedFace, playerLook, hitLocation);
        return of(anchorPosition(placePos, attachedFace), Vec3.atLowerCornerOf(manual.getNormal()), surfaceNormal);
    }

    /**
     * Resolves a pure manual cardinal heading on {@code attachedFace} without world lookups
     * (used by {@link #resolveSurfacePlacementPose} and unit tests).
     */
    public static Direction resolveManualCardinalDirection(
            BlockPos placePos,
            Direction attachedFace,
            Vec3 playerLook,
            @Nullable Vec3 hitLocation
    ) {
        Vec3 safeLook = (playerLook != null && playerLook.lengthSqr() > EPS) ? playerLook : new Vec3(0.0D, 0.0D, 1.0D);
        if (attachedFace.getAxis() == Direction.Axis.Y) {
            // Floor & ceiling: always use horizontal player facing so looking straight up/down never flips erratically.
            double hx = safeLook.x;
            double hz = safeLook.z;
            if (hx * hx + hz * hz > 1.0E-4D) {
                return Math.abs(hx) >= Math.abs(hz)
                        ? (hx >= 0.0D ? Direction.EAST : Direction.WEST)
                        : (hz >= 0.0D ? Direction.SOUTH : Direction.NORTH);
            }
            if (hitLocation != null) {
                double rx = hitLocation.x - (placePos.getX() + 0.5D);
                double rz = hitLocation.z - (placePos.getZ() + 0.5D);
                if (rx * rx + rz * rz > 1.0E-4D) {
                    return Math.abs(rx) >= Math.abs(rz)
                            ? (rx >= 0.0D ? Direction.EAST : Direction.WEST)
                            : (rz >= 0.0D ? Direction.SOUTH : Direction.NORTH);
                }
            }
            return Direction.SOUTH;
        }

        // Wall faces (NORTH/SOUTH/EAST/WEST): horizontal tangent is X (for N/S walls) or Z (for E/W walls).
        Direction horizPos = attachedFace.getAxis() == Direction.Axis.Z ? Direction.EAST : Direction.SOUTH;
        Vec3 horizVec = Vec3.atLowerCornerOf(horizPos.getNormal());

        if (hitLocation != null) {
            Vec3 faceCenter = Vec3.atCenterOf(placePos).add(Vec3.atLowerCornerOf(attachedFace.getNormal()).scale(0.5D));
            Vec3 rel = hitLocation.subtract(faceCenter);
            double dy = rel.y;
            double dh = rel.dot(horizVec);
            if (Math.max(Math.abs(dy), Math.abs(dh)) > WALL_HIT_DEADZONE) {
                if (Math.abs(dy) >= Math.abs(dh)) {
                    return dy >= 0.0D ? Direction.UP : Direction.DOWN;
                }
                return dh >= 0.0D ? horizPos : horizPos.getOpposite();
            }
        }

        // Near deadzone (or null hitLocation): project look onto wall plane cleanly.
        double ly = safeLook.y;
        double lh = safeLook.dot(horizVec);
        if (ly * ly + lh * lh > 0.02D) {
            if (Math.abs(ly) >= Math.abs(lh)) {
                return ly >= 0.0D ? Direction.UP : Direction.DOWN;
            }
            return lh >= 0.0D ? horizPos : horizPos.getOpposite();
        }
        return Direction.UP;
    }

    @Nullable
    private static Direction findNeighborAlignedCardinal(
            Level level, BlockPos placePos, Direction attachedFace, Vec3 playerLook
    ) {
        Direction bestDir = null;
        int bestScore = 0;

        for (Direction dir : Direction.values()) {
            if (dir.getAxis() == attachedFace.getAxis()) {
                continue;
            }
            BlockPos neighborPos = placePos.relative(dir);
            int score = scoreNeighborRail(level, neighborPos, attachedFace, dir);
            if (score == 0 && attachedFace == Direction.DOWN) {
                // Vanilla floor rails also connect up/down 1 block to adjacent slopes.
                score = Math.max(
                        scoreNeighborRail(level, neighborPos.above(), Direction.DOWN, dir),
                        scoreNeighborRail(level, neighborPos.below(), Direction.DOWN, dir)
                );
            }
            if (score > bestScore) {
                bestScore = score;
                bestDir = dir;
            }
        }
        if (bestDir == null) {
            return null;
        }
        // Orient forward sign away from the neighbor (continuing the strip), or along playerLook if both sides exist.
        Direction opposite = bestDir.getOpposite();
        boolean hasOpposite = scoreNeighborRail(level, placePos.relative(opposite), attachedFace, opposite) > 0;
        if (hasOpposite && playerLook != null) {
            Vec3 bestVec = Vec3.atLowerCornerOf(bestDir.getNormal());
            return bestVec.dot(playerLook) >= 0.0D ? bestDir : opposite;
        }
        return opposite;
    }

    private static int scoreNeighborRail(Level level, BlockPos neighborPos, Direction attachedFace, Direction stepToNeighbor) {
        if (!level.isLoaded(neighborPos)) {
            return 0;
        }
        BlockState state = level.getBlockState(neighborPos);
        if (state.getBlock() instanceof SplineRailAnchorBlock) {
            if (state.getValue(SplineRailAnchorBlock.ATTACHED_FACE) != attachedFace) {
                return 0;
            }
            if (level.getBlockEntity(neighborPos) instanceof SplineRailAnchorBlockEntity be) {
                Direction hPos = be.cardinalHeadingDirection(true);
                Direction hNeg = be.cardinalHeadingDirection(false);
                if (hPos == stepToNeighbor || hNeg == stepToNeighbor) {
                    return 3; // Neighbor anchor is collinear with this step!
                }
            }
            return 1;
        }
        if (attachedFace == Direction.DOWN && state.getBlock() instanceof BaseRailBlock railBlock) {
            RailShape shape = state.getValue(railBlock.getShapeProperty());
            return RailTopology.isRailShapeCollinearWithStep(shape, stepToNeighbor) ? 3 : 2;
        }
        return 0;
    }

    /**
     * Derives a {@link RailPose} matching a vanilla floor {@link BaseRailBlock}'s {@link RailShape},
     * choosing the direction sign closest to {@code preferredForward}.
     */
    public static RailPose fromVanillaRail(BlockPos pos, BlockState state, Vec3 preferredForward) {
        RailShape shape = RailShape.NORTH_SOUTH;
        if (state.getBlock() instanceof BaseRailBlock railBlock) {
            shape = state.getValue(railBlock.getShapeProperty());
        }
        return fromVanillaRailShape(pos, shape, preferredForward);
    }

    public static RailPose fromVanillaRailShape(BlockPos pos, RailShape shape, Vec3 preferredForward) {
        Vec3 baseCenter = anchorPosition(pos, Direction.DOWN);
        Vec3 forward;
        Vec3 up = new Vec3(0.0D, 1.0D, 0.0D);

        switch (shape) {
            case EAST_WEST -> forward = new Vec3(1.0D, 0.0D, 0.0D);
            case NORTH_SOUTH -> forward = new Vec3(0.0D, 0.0D, 1.0D);
            case ASCENDING_EAST -> {
                baseCenter = baseCenter.add(0.0D, 0.5D, 0.0D);
                forward = new Vec3(SQRT_HALF, SQRT_HALF, 0.0D);
                up = new Vec3(-SQRT_HALF, SQRT_HALF, 0.0D);
            }
            case ASCENDING_WEST -> {
                baseCenter = baseCenter.add(0.0D, 0.5D, 0.0D);
                forward = new Vec3(-SQRT_HALF, SQRT_HALF, 0.0D);
                up = new Vec3(SQRT_HALF, SQRT_HALF, 0.0D);
            }
            case ASCENDING_NORTH -> {
                baseCenter = baseCenter.add(0.0D, 0.5D, 0.0D);
                forward = new Vec3(0.0D, SQRT_HALF, -SQRT_HALF);
                up = new Vec3(0.0D, SQRT_HALF, SQRT_HALF);
            }
            case ASCENDING_SOUTH -> {
                baseCenter = baseCenter.add(0.0D, 0.5D, 0.0D);
                forward = new Vec3(0.0D, SQRT_HALF, SQRT_HALF);
                up = new Vec3(0.0D, SQRT_HALF, -SQRT_HALF);
            }
            case SOUTH_EAST -> forward = new Vec3(SQRT_HALF, 0.0D, -SQRT_HALF);
            case SOUTH_WEST -> forward = new Vec3(SQRT_HALF, 0.0D, SQRT_HALF);
            case NORTH_WEST -> forward = new Vec3(-SQRT_HALF, 0.0D, SQRT_HALF);
            case NORTH_EAST -> forward = new Vec3(-SQRT_HALF, 0.0D, -SQRT_HALF);
            default -> forward = new Vec3(0.0D, 0.0D, 1.0D);
        }

        if (preferredForward != null && forward.dot(preferredForward) < 0.0D) {
            forward = forward.scale(-1.0D);
        }
        return of(baseCenter, forward, up);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("px", this.position.x);
        tag.putDouble("py", this.position.y);
        tag.putDouble("pz", this.position.z);
        tag.putDouble("fx", this.forward.x);
        tag.putDouble("fy", this.forward.y);
        tag.putDouble("fz", this.forward.z);
        tag.putDouble("ux", this.up.x);
        tag.putDouble("uy", this.up.y);
        tag.putDouble("uz", this.up.z);
        return tag;
    }

    public static RailPose load(CompoundTag tag) {
        return of(
                new Vec3(tag.getDouble("px"), tag.getDouble("py"), tag.getDouble("pz")),
                new Vec3(tag.getDouble("fx"), tag.getDouble("fy"), tag.getDouble("fz")),
                new Vec3(tag.getDouble("ux"), tag.getDouble("uy"), tag.getDouble("uz"))
        );
    }

    private static Vec3 safeNormalize(Vec3 v, Vec3 fallback) {
        double lenSq = v.lengthSqr();
        if (!Double.isFinite(lenSq) || lenSq < EPS * EPS) {
            return fallback;
        }
        return v.scale(1.0D / Math.sqrt(lenSq));
    }

    private static Vec3 fallbackTangent(Vec3 normal) {
        // Choose a deterministic tangent orthogonal to any 3D surface normal (floor, wall, or ceiling).
        if (Math.abs(normal.y) > 0.9D) {
            return new Vec3(0.0D, 0.0D, 1.0D);
        }
        return new Vec3(0.0D, 1.0D, 0.0D);
    }
}
