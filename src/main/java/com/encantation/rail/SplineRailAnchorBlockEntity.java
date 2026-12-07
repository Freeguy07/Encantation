package com.encantation.rail;

import com.encantation.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Block entity attached to each {@link SplineRailAnchorBlock} holding its 3D {@link RailPose}
 * and all connected {@link SplineConnection} curves.
 */
public class SplineRailAnchorBlockEntity extends BlockEntity {
    private static final ConcurrentHashMap<Level, ConcurrentHashMap<Long, Set<SplineRailAnchorBlockEntity>>> SPATIAL_INDEX =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Level, Set<SplineRailAnchorBlockEntity>> CONNECTED_ANCHORS_BY_LEVEL =
            new ConcurrentHashMap<>();

    private RailPose anchorPose;
    private final Map<BlockPos, SplineConnection> connections = new LinkedHashMap<>();
    private final Map<BlockPos, SplineConnection> unmodifiableConnections = Collections.unmodifiableMap(this.connections);
    private final Set<Long> indexedChunks = new HashSet<>();
    private final AABB tileRenderBoundingBox;

    private boolean dropsSuppressed;
    private long detectorActiveUntilTick = Long.MIN_VALUE;
    private int detectorComparatorSignal;

    // Incremented whenever connections or pose change so renderers and cart curve caches invalidate.
    private int meshRevision;
    @Nullable
    private AABB cachedRenderBoundingBox;
    private int cachedRenderBoxRevision = Integer.MIN_VALUE;
    @Nullable
    private SplineCurve cachedSingleAnchorCurve;
    private int cachedSingleAnchorCurveRevision = Integer.MIN_VALUE;

    public SplineRailAnchorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SPLINE_RAIL_ANCHOR_BE.get(), pos, state);
        Direction attachedFace = state.hasProperty(SplineRailAnchorBlock.ATTACHED_FACE)
                ? state.getValue(SplineRailAnchorBlock.ATTACHED_FACE)
                : Direction.DOWN;
        this.anchorPose = RailPose.fromSurfaceAndLook(pos, attachedFace, new Vec3(0.0D, 0.0D, 1.0D));
        this.tileRenderBoundingBox = new AABB(pos).inflate(0.5D);
    }

    public static Set<SplineRailAnchorBlockEntity> getPrimaryAnchorsInChunk(Level level, int chunkX, int chunkZ) {
        Map<Long, Set<SplineRailAnchorBlockEntity>> byChunk = SPATIAL_INDEX.get(level);
        if (byChunk == null) {
            return Collections.emptySet();
        }
        Set<SplineRailAnchorBlockEntity> set = byChunk.get(ChunkPos.asLong(chunkX, chunkZ));
        return set != null && !set.isEmpty() ? Collections.unmodifiableSet(set) : Collections.emptySet();
    }

    /**
     * Returns all currently loaded {@link SplineRailAnchorBlockEntity} instances in {@code level}
     * that hold at least one outgoing {@link SplineConnection} (primary or secondary).
     */
    public static Set<SplineRailAnchorBlockEntity> getLoadedConnectedAnchors(Level level) {
        Set<SplineRailAnchorBlockEntity> set = CONNECTED_ANCHORS_BY_LEVEL.get(level);
        return set != null && !set.isEmpty() ? set : Collections.emptySet();
    }

    /**
     * Releases all spatial index entries owned by {@code level} when a dimension or world unloads,
     * preventing {@link Level} instances from being retained across world switches.
     */
    public static void clearSpatialIndex(Level level) {
        if (level != null) {
            SPATIAL_INDEX.remove(level);
            CONNECTED_ANCHORS_BY_LEVEL.remove(level);
        }
    }

    /**
     * Releases all client-side spatial index maps when disconnecting from a world/server.
     */
    public static void clearClientSpatialIndexes() {
        SPATIAL_INDEX.keySet().removeIf(lvl -> lvl.isClientSide);
        CONNECTED_ANCHORS_BY_LEVEL.keySet().removeIf(lvl -> lvl.isClientSide);
    }

    private void reindexSpatial() {
        unregisterSpatial();
        if (this.level == null || this.isRemoved() || this.connections.isEmpty()) {
            return;
        }
        CONNECTED_ANCHORS_BY_LEVEL.computeIfAbsent(this.level, ignored -> ConcurrentHashMap.newKeySet()).add(this);
        for (SplineConnection conn : this.connections.values()) {
            if (!conn.isPrimary()) {
                continue;
            }
            AABB box = conn.boundingBox().inflate(MinecartMomentumPhysics.MID_SPAN_CATCH_RADIUS + 0.15D);
            int minCx = ((int) Math.floor(box.minX)) >> 4;
            int maxCx = ((int) Math.floor(box.maxX)) >> 4;
            int minCz = ((int) Math.floor(box.minZ)) >> 4;
            int maxCz = ((int) Math.floor(box.maxZ)) >> 4;
            ConcurrentHashMap<Long, Set<SplineRailAnchorBlockEntity>> byChunk =
                    SPATIAL_INDEX.computeIfAbsent(this.level, ignored -> new ConcurrentHashMap<>());
            for (int cx = minCx; cx <= maxCx; cx++) {
                for (int cz = minCz; cz <= maxCz; cz++) {
                    long key = ChunkPos.asLong(cx, cz);
                    byChunk.computeIfAbsent(key, ignored -> ConcurrentHashMap.newKeySet()).add(this);
                    this.indexedChunks.add(key);
                }
            }
        }
    }

    private void unregisterSpatial() {
        if (this.level != null) {
            Set<SplineRailAnchorBlockEntity> levelConnected = CONNECTED_ANCHORS_BY_LEVEL.get(this.level);
            if (levelConnected != null) {
                levelConnected.remove(this);
                if (levelConnected.isEmpty()) {
                    CONNECTED_ANCHORS_BY_LEVEL.remove(this.level, levelConnected);
                }
            }
        }
        if (this.indexedChunks.isEmpty()) {
            return;
        }
        if (this.level != null) {
            ConcurrentHashMap<Long, Set<SplineRailAnchorBlockEntity>> byChunk = SPATIAL_INDEX.get(this.level);
            if (byChunk != null) {
                for (long key : this.indexedChunks) {
                    Set<SplineRailAnchorBlockEntity> set = byChunk.get(key);
                    if (set != null) {
                        set.remove(this);
                        if (set.isEmpty()) {
                            byChunk.remove(key, set);
                        }
                    }
                }
            }
        }
        this.indexedChunks.clear();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level != null && !this.level.isClientSide) {
            reconcileLoadedPartners();
        }
        reindexSpatial();
    }

    @Override
    public void setRemoved() {
        unregisterSpatial();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        unregisterSpatial();
        super.onChunkUnloaded();
    }

    public RailPose getAnchorPose() {
        return this.anchorPose;
    }

    public void setAnchorPose(RailPose pose) {
        this.anchorPose = pose;
        markUpdated();
    }

    /**
     * Returns the cached 1-block straight {@link SplineCurve} spanning this anchor from
     * {@code -0.5} to {@code +0.5} along its forward axis, rebuilt only when {@link #meshRevision} changes.
     */
    public SplineCurve getSingleAnchorCurve() {
        SplineCurve cached = this.cachedSingleAnchorCurve;
        if (cached != null && this.cachedSingleAnchorCurveRevision == this.meshRevision) {
            return cached;
        }
        SplineCurve computed = SplineCurve.createStraight(
                this.anchorPose.offsetAlongForward(-0.5D),
                this.anchorPose.offsetAlongForward(0.5D)
        );
        this.cachedSingleAnchorCurve = computed;
        this.cachedSingleAnchorCurveRevision = this.meshRevision;
        return computed;
    }

    public Map<BlockPos, SplineConnection> getConnections() {
        return this.unmodifiableConnections;
    }

    @Nullable
    public SplineConnection getConnectionTo(BlockPos otherPos) {
        return this.connections.get(otherPos);
    }

    public boolean hasConnections() {
        return !this.connections.isEmpty();
    }

    public void addConnection(SplineConnection connection) {
        BlockPos partnerPos = connection.endPos().immutable();
        this.connections.put(partnerPos, connection);
        if (this.level instanceof ServerLevel serverLevel) {
            SplineRailOrphanSavedData.get(serverLevel).clearPendingDetachPair(this.worldPosition, partnerPos);
        }
        reindexSpatial();
        markUpdated();
    }

    @Nullable
    public SplineConnection removeConnectionTo(BlockPos otherPos) {
        SplineConnection removed = this.connections.remove(otherPos);
        if (removed != null) {
            reindexSpatial();
            markUpdated();
        }
        return removed;
    }

    /**
     * Prunes any connections whose partner was detached while this chunk was unloaded or whose
     * currently loaded partner anchor is missing / lacks a reciprocal edge back to this anchor.
     * Never force-loads unloaded chunks.
     */
    public boolean reconcileLoadedPartners() {
        if (this.level == null || this.level.isClientSide || this.isRemoved()) {
            return false;
        }
        boolean removedAny = false;
        if (this.level instanceof ServerLevel serverLevel) {
            Set<BlockPos> pending = SplineRailOrphanSavedData.get(serverLevel).consumePendingDetaches(this.worldPosition);
            for (BlockPos brokenPartner : pending) {
                if (this.connections.remove(brokenPartner) != null) {
                    removedAny = true;
                }
            }
        }
        if (!this.connections.isEmpty()) {
            List<BlockPos> orphaned = RailTopology.findOrphanedConnectionTargets(
                    RailTopology.ofLevel(this.level), this.worldPosition, this.connections
            );
            for (BlockPos partnerPos : orphaned) {
                if (this.connections.remove(partnerPos) != null) {
                    removedAny = true;
                }
            }
        }
        if (!removedAny) {
            return false;
        }
        reindexSpatial();
        markUpdated();
        return true;
    }

    /**
     * Lazily verifies a single outgoing connection on the server when accessed for traversal.
     * Returns {@code false} if the connection was detached via tombstone or orphaned by a loaded partner.
     */
    public boolean verifyOrPruneLoadedPartner(BlockPos partnerPos) {
        if (this.level == null || this.level.isClientSide) {
            return true;
        }
        if (this.level instanceof ServerLevel serverLevel) {
            Set<BlockPos> pending = SplineRailOrphanSavedData.get(serverLevel).consumePendingDetaches(this.worldPosition);
            if (!pending.isEmpty()) {
                boolean removedAny = false;
                for (BlockPos broken : pending) {
                    if (this.connections.remove(broken) != null) {
                        removedAny = true;
                    }
                }
                if (removedAny) {
                    reindexSpatial();
                    markUpdated();
                }
                if (!this.connections.containsKey(partnerPos)) {
                    return false;
                }
            }
        }
        if (!this.level.isLoaded(partnerPos)) {
            return true;
        }
        if (this.level.getBlockEntity(partnerPos) instanceof SplineRailAnchorBlockEntity partner
                && partner.getConnectionTo(this.worldPosition) != null) {
            return true;
        }
        removeConnectionTo(partnerPos);
        return false;
    }

    /**
     * Detaches every connection stored on this anchor, removes reciprocal entries on loaded
     * partners, and records tombstones for unloaded partners so they never duplicate refunded rails.
     */
    public List<SplineConnection> detachAllConnections(Level level) {
        if (level instanceof ServerLevel serverLevel) {
            Set<BlockPos> pending = SplineRailOrphanSavedData.get(serverLevel).consumePendingDetaches(this.worldPosition);
            for (BlockPos brokenPartner : pending) {
                this.connections.remove(brokenPartner);
            }
        }
        if (this.connections.isEmpty()) {
            unregisterSpatial();
            return Collections.emptyList();
        }
        List<SplineConnection> detached = new ArrayList<>(this.connections.values());
        this.connections.clear();
        unregisterSpatial();
        this.meshRevision++;
        for (SplineConnection connection : detached) {
            BlockPos partnerPos = connection.endPos();
            if (level.isLoaded(partnerPos)) {
                if (level.getBlockEntity(partnerPos) instanceof SplineRailAnchorBlockEntity partner) {
                    partner.removeConnectionTo(this.worldPosition);
                }
            } else if (level instanceof ServerLevel serverLevel) {
                SplineRailOrphanSavedData.get(serverLevel).recordPendingDetach(partnerPos, this.worldPosition);
            }
        }
        return detached;
    }

    public void suppressDrops() {
        this.dropsSuppressed = true;
    }

    public boolean isDropsSuppressed() {
        return this.dropsSuppressed;
    }

    public int getMeshRevision() {
        return this.meshRevision;
    }

    public void triggerDetector(Level level, int comparatorSignal) {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof SplineRailAnchorBlock block)
                || state.getValue(SplineRailAnchorBlock.RAIL_KIND) != RailKind.DETECTOR) {
            return;
        }
        this.detectorActiveUntilTick = level.getGameTime() + 10L;
        int clamped = Math.max(0, Math.min(15, comparatorSignal));
        boolean signalChanged = this.detectorComparatorSignal != clamped;
        this.detectorComparatorSignal = clamped;
        if (!state.getValue(SplineRailAnchorBlock.POWERED)) {
            level.setBlock(this.worldPosition, state.setValue(SplineRailAnchorBlock.POWERED, true), Block.UPDATE_ALL);
            level.updateNeighborsAt(this.worldPosition, block);
            level.updateNeighborsAt(this.worldPosition.relative(state.getValue(SplineRailAnchorBlock.ATTACHED_FACE)), block);
            level.updateNeighbourForOutputSignal(this.worldPosition, block);
        } else if (signalChanged) {
            level.updateNeighbourForOutputSignal(this.worldPosition, block);
        }
        level.scheduleTick(this.worldPosition, block, 10);
    }

    public boolean isDetectorStillOccupied(long gameTime) {
        return gameTime < this.detectorActiveUntilTick;
    }

    public int getDetectorComparatorSignal() {
        return this.detectorComparatorSignal;
    }

    @Nullable
    public Direction cardinalHeadingDirection(boolean positive) {
        return RailTopology.cardinalHeadingDirection(this.anchorPose, positive);
    }

    @Nullable
    public Direction horizontalRailAxisDirection(boolean positive) {
        return RailTopology.horizontalRailAxis(this.anchorPose, positive);
    }

    /**
     * Returns the precomputed world-space render bounding box for this anchor's 1x1 surface tile.
     */
    public AABB getTileRenderBoundingBox() {
        return this.tileRenderBoundingBox;
    }

    /**
     * Computes a combined world bounding box covering this anchor and all primary outgoing spline
     * curves, cached per {@link #meshRevision}.
     */
    public AABB computeRenderBoundingBox() {
        AABB cached = this.cachedRenderBoundingBox;
        if (cached != null && this.cachedRenderBoxRevision == this.meshRevision) {
            return cached;
        }
        AABB box = new AABB(this.worldPosition).inflate(0.5D);
        for (SplineConnection connection : this.connections.values()) {
            if (connection.isPrimary()) {
                box = box.minmax(connection.boundingBox());
            }
        }
        AABB computed = box.inflate(1.0D);
        this.cachedRenderBoundingBox = computed;
        this.cachedRenderBoxRevision = this.meshRevision;
        return computed;
    }

    private void markUpdated() {
        this.meshRevision++;
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_ALL);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("anchor_pose", this.anchorPose.save());
        ListTag connList = new ListTag();
        for (SplineConnection connection : this.connections.values()) {
            connList.add(connection.save());
        }
        tag.put("connections", connList);
        tag.putInt("detector_comparator", this.detectorComparatorSignal);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("anchor_pose", Tag.TAG_COMPOUND)) {
            this.anchorPose = RailPose.load(tag.getCompound("anchor_pose"));
        }
        this.connections.clear();
        if (tag.contains("connections", Tag.TAG_LIST)) {
            ListTag connList = tag.getList("connections", Tag.TAG_COMPOUND);
            for (int i = 0; i < connList.size(); i++) {
                SplineConnection conn = SplineConnection.tryLoad(connList.getCompound(i));
                if (conn != null) {
                    this.connections.put(conn.endPos().immutable(), conn);
                }
            }
        }
        this.detectorComparatorSignal = tag.getInt("detector_comparator");
        this.meshRevision++;
        if (this.level != null) {
            reindexSpatial();
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveAdditional(tag, registries);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
