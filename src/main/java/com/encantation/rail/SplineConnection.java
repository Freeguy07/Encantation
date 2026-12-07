package com.encantation.rail;

import com.encantation.Encantation;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;

/**
 * Persistent spline connection stored on {@link SplineRailAnchorBlockEntity}.
 * Both endpoint anchors store a symmetric copy; only {@link #primary} renders the shared mesh
 * to avoid double-drawing.
 */
public final class SplineConnection {
    public static final int SCHEMA_VERSION = 1;

    private final BlockPos startPos;
    private final BlockPos endPos;
    private final RailPose startPose;
    private final RailPose endPose;
    private final double startHandle;
    private final double endHandle;
    private final RailKind railKind;
    private final int railCost;
    private final boolean primary;
    private final boolean edgeAnchored;

    @Nullable
    private volatile SplineCurve cachedCurve;
    @Nullable
    private volatile AABB cachedRenderBox;

    public SplineConnection(
            BlockPos startPos,
            BlockPos endPos,
            RailPose startPose,
            RailPose endPose,
            double startHandle,
            double endHandle,
            RailKind railKind,
            int railCost,
            boolean primary,
            boolean edgeAnchored
    ) {
        this.startPos = startPos.immutable();
        this.endPos = endPos.immutable();
        this.startPose = startPose;
        this.endPose = endPose;
        this.startHandle = sanitizeHandle(startHandle);
        this.endHandle = sanitizeHandle(endHandle);
        this.railKind = railKind != null ? railKind : RailKind.NORMAL;
        this.railCost = Math.max(0, railCost);
        this.primary = primary;
        this.edgeAnchored = edgeAnchored;
    }

    public static SplineConnection fromCurve(BlockPos startPos, BlockPos endPos, SplineCurve curve, RailKind railKind, int railCost) {
        return new SplineConnection(
                startPos,
                endPos,
                curve.start(),
                curve.end(),
                curve.startHandle(),
                curve.endHandle(),
                railKind,
                railCost,
                true,
                true
        );
    }

    /**
     * Returns the opposite-endpoint secondary connection traversing from {@link #endPos} back to
     * {@link #startPos} along the exact same 3D curve.
     */
    public SplineConnection secondary() {
        return new SplineConnection(
                this.endPos,
                this.startPos,
                this.endPose.flippedForward(),
                this.startPose.flippedForward(),
                this.endHandle,
                this.startHandle,
                this.railKind,
                this.railCost,
                false,
                this.edgeAnchored
        );
    }

    public BlockPos startPos() {
        return this.startPos;
    }

    public BlockPos endPos() {
        return this.endPos;
    }

    public RailPose startPose() {
        return this.startPose;
    }

    public RailPose endPose() {
        return this.endPose;
    }

    public double startHandle() {
        return this.startHandle;
    }

    public double endHandle() {
        return this.endHandle;
    }

    public RailKind railKind() {
        return this.railKind;
    }

    public int railCost() {
        return this.railCost;
    }

    /**
     * {@code true} on the canonical owner half of a symmetric anchor pair. Governs both shared
     * client mesh rendering and server-side spatial indexing so each span is drawn and indexed once.
     */
    public boolean isPrimary() {
        return this.primary;
    }

    /**
     * {@code true} when this connection starts at the start anchor's exit edge (+0.5) and ends at
     * the end anchor's entry edge (-0.5); {@code false} for legacy center-to-center saves.
     */
    public boolean isEdgeAnchored() {
        return this.edgeAnchored;
    }

    public SplineCurve curve() {
        SplineCurve curve = this.cachedCurve;
        if (curve == null) {
            curve = new SplineCurve(this.startPose, this.endPose, this.startHandle, this.endHandle);
            this.cachedCurve = curve;
        }
        return curve;
    }

    public AABB boundingBox() {
        return curve().boundingBox();
    }

    /**
     * Returns a cached world-space frustum/distance culling AABB covering the entire curved ribbon
     * with 2.0 blocks of total margin around the centerline so view-bobbing and steep angles never clip.
     */
    public AABB renderBoundingBox() {
        AABB box = this.cachedRenderBox;
        if (box == null) {
            box = boundingBox().inflate(1.25D);
            this.cachedRenderBox = box;
        }
        return box;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("schema_version", SCHEMA_VERSION);
        tag.putLong("start_pos", this.startPos.asLong());
        tag.putLong("end_pos", this.endPos.asLong());
        tag.put("start_pose", this.startPose.save());
        tag.put("end_pose", this.endPose.save());
        tag.putDouble("start_handle", this.startHandle);
        tag.putDouble("end_handle", this.endHandle);
        tag.putString("rail_kind", this.railKind.getSerializedName());
        tag.putInt("rail_cost", this.railCost);
        tag.putBoolean("primary", this.primary);
        tag.putBoolean("edge_anchored", this.edgeAnchored);
        return tag;
    }

    /**
     * Parses a persisted connection tag, returning {@code null} (with a warning log) if required
     * endpoint coordinates are missing or degenerate (self-loop).
     */
    @Nullable
    public static SplineConnection tryLoad(CompoundTag tag) {
        if (!tag.contains("start_pos", Tag.TAG_LONG)
                || !tag.contains("end_pos", Tag.TAG_LONG)) {
            Encantation.LOGGER.warn("Skipping corrupt SplineConnection NBT missing start_pos or end_pos");
            return null;
        }
        BlockPos startPos = BlockPos.of(tag.getLong("start_pos"));
        BlockPos endPos = BlockPos.of(tag.getLong("end_pos"));
        if (startPos.equals(endPos)) {
            Encantation.LOGGER.warn("Skipping degenerate self-loop SplineConnection at {}", startPos);
            return null;
        }
        RailPose startPose = RailPose.load(tag.getCompound("start_pose"));
        RailPose endPose = RailPose.load(tag.getCompound("end_pose"));
        double startHandle = sanitizeHandle(tag.getDouble("start_handle"));
        double endHandle = sanitizeHandle(tag.getDouble("end_handle"));
        String kindName = tag.getString("rail_kind");
        RailKind railKind = RailKind.fromSerializedName(kindName);
        if (railKind == null) {
            Encantation.LOGGER.warn("Unknown SplineConnection rail_kind '{}' at {}->{}; defaulting to NORMAL",
                    kindName, startPos, endPos);
            railKind = RailKind.NORMAL;
        }
        int railCost = tag.contains("rail_cost") ? Math.max(0, tag.getInt("rail_cost")) : 1;
        boolean primary = tag.getBoolean("primary");
        boolean edgeAnchored = tag.getBoolean("edge_anchored");
        return new SplineConnection(
                startPos, endPos, startPose, endPose, startHandle, endHandle,
                railKind, railCost, primary, edgeAnchored
        );
    }

    public static SplineConnection load(CompoundTag tag) {
        SplineConnection loaded = tryLoad(tag);
        if (loaded != null) {
            return loaded;
        }
        BlockPos startPos = BlockPos.of(tag.getLong("start_pos"));
        BlockPos endPos = BlockPos.of(tag.getLong("end_pos"));
        return new SplineConnection(
                startPos, endPos,
                RailPose.load(tag.getCompound("start_pose")),
                RailPose.load(tag.getCompound("end_pose")),
                sanitizeHandle(tag.getDouble("start_handle")),
                sanitizeHandle(tag.getDouble("end_handle")),
                RailKind.NORMAL,
                1,
                tag.getBoolean("primary"),
                tag.getBoolean("edge_anchored")
        );
    }

    private static double sanitizeHandle(double handle) {
        return Double.isFinite(handle) ? Math.max(0.25D, handle) : 1.0D;
    }
}
