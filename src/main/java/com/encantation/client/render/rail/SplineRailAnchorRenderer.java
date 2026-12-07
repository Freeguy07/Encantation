package com.encantation.client.render.rail;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.RailKind;
import com.encantation.rail.SplineConnection;
import com.encantation.rail.SplineRailAnchorBlock;
import com.encantation.rail.SplineRailAnchorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.Set;
import java.util.WeakHashMap;

/**
 * Renders each {@link SplineRailAnchorBlockEntity}'s 1x1 surface-mounted rail tile during the normal
 * section-culled {@code BlockEntityRenderer} pass, and renders all curved {@link SplineConnection}
 * ribbons in a dedicated world-space {@code AFTER_BLOCK_ENTITIES} pass so long spans never vanish
 * when an endpoint's 16x16x16 chunk section is off-screen, uncompiled, occluded, or unloaded, nor
 * clip against bobbing/tilted camera frustums.
 */
public final class SplineRailAnchorRenderer implements BlockEntityRenderer<SplineRailAnchorBlockEntity> {
    public static final int VIEW_DISTANCE_BLOCKS = 256;

    private record SpanPairKey(long posA, long posB) {
        static SpanPairKey of(BlockPos a, BlockPos b) {
            long la = a.asLong();
            long lb = b.asLong();
            return la <= lb ? new SpanPairKey(la, lb) : new SpanPairKey(lb, la);
        }
    }

    private record CachedTileEntry(
            int meshRevision,
            RailKind anchorKind,
            boolean powered,
            SplineRailMeshBuilder.BakedRailMesh mesh
    ) {
        boolean matches(int rev, RailKind kind, boolean pow) {
            return this.meshRevision == rev && this.anchorKind == kind && this.powered == pow;
        }
    }

    private record CachedSpanEntry(
            int subdivisions,
            int maxSegments,
            SplineRailMeshBuilder.BakedRailMesh mesh
    ) {
        boolean matches(int sub, int maxSeg) {
            return this.subdivisions == sub && this.maxSegments == maxSeg;
        }
    }

    private static final WeakHashMap<SplineConnection, CachedSpanEntry> SPAN_MESH_CACHE = new WeakHashMap<>();
    private static final ObjectOpenHashSet<SpanPairKey> DRAWN_SPAN_PAIRS = new ObjectOpenHashSet<>(64);

    private final WeakHashMap<SplineRailAnchorBlockEntity, CachedTileEntry> tileMeshCache = new WeakHashMap<>();

    public SplineRailAnchorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(
            SplineRailAnchorBlockEntity blockEntity,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        Level level = blockEntity.getLevel();
        if (level == null) {
            return;
        }
        BlockState state = blockEntity.getBlockState();
        if (!(state.getBlock() instanceof SplineRailAnchorBlock)) {
            return;
        }

        RailKind anchorKind = state.getValue(SplineRailAnchorBlock.RAIL_KIND);
        boolean powered = state.getValue(SplineRailAnchorBlock.POWERED);
        int meshRevision = blockEntity.getMeshRevision();

        CachedTileEntry entry = this.tileMeshCache.get(blockEntity);
        if (entry == null || !entry.matches(meshRevision, anchorKind, powered)) {
            SplineRailMeshBuilder.BakedRailMesh baked = SplineRailMeshBuilder.bakeAnchorTileMesh(
                    blockEntity,
                    anchorKind,
                    powered
            );
            entry = new CachedTileEntry(meshRevision, anchorKind, powered, baked);
            this.tileMeshCache.put(blockEntity, entry);
        }

        entry.mesh().render(level, poseStack.last(), bufferSource);
    }

    /**
     * World-space spline ribbon pass executed every frame in {@code AFTER_BLOCK_ENTITIES}:
     * <ul>
     *     <li>Evaluates visibility against a {@link Frustum} constructed from the exact active
     *         {@code modelViewMatrix} and {@code projectionMatrix} (including view-bobbing, FOV
     *         modifiers, and spline camera tilt).</li>
     *     <li>Deduplicates symmetric {@code (startPos, endPos)} connection pairs so each span draws
     *         at most once while remaining visible even if only the secondary endpoint chunk is loaded.</li>
     *     <li>Flushes {@code RenderType.entityCutoutNoCull(rail.png)} immediately so spline ribbons
     *         participate in the opaque depth buffer before translucent water/ice/glass render.</li>
     * </ul>
     */
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        PoseStack poseStack = event.getPoseStack();
        if (level == null || poseStack == null) {
            return;
        }
        Set<SplineRailAnchorBlockEntity> connectedAnchors = SplineRailAnchorBlockEntity.getLoadedConnectedAnchors(level);
        if (connectedAnchors.isEmpty()) {
            return;
        }

        Vec3 camPos = event.getCamera().getPosition();
        Frustum renderFrustum = new Frustum(event.getModelViewMatrix(), event.getProjectionMatrix());
        renderFrustum.prepare(camPos.x, camPos.y, camPos.z);

        int subdivisions = EncantationConfig.getLocalSplineRenderSubdivisionsPerBlock();
        int maxSegments = EncantationConfig.getLocalSplineRenderMaxSegments();
        MultiBufferSource.BufferSource bufferSource = mc.renderBuffers().bufferSource();

        DRAWN_SPAN_PAIRS.clear();
        boolean drewAny = false;
        try {
            // Pass 1: primary connections; Pass 2: secondary connections whose primary partner is unloaded.
            for (int pass = 0; pass < 2; pass++) {
                boolean wantPrimary = (pass == 0);
                for (SplineRailAnchorBlockEntity anchor : connectedAnchors) {
                    if (anchor.isRemoved() || anchor.getLevel() != level) {
                        continue;
                    }
                    for (SplineConnection conn : anchor.getConnections().values()) {
                        if (conn.isPrimary() != wantPrimary) {
                            continue;
                        }
                        AABB renderBox = conn.renderBoundingBox();
                        if (!isWithinRenderDistance(renderBox, camPos, VIEW_DISTANCE_BLOCKS)
                                || !renderFrustum.isVisible(renderBox)) {
                            continue;
                        }
                        SpanPairKey pairKey = SpanPairKey.of(conn.startPos(), conn.endPos());
                        if (!DRAWN_SPAN_PAIRS.add(pairKey)) {
                            continue;
                        }

                        CachedSpanEntry cached = SPAN_MESH_CACHE.get(conn);
                        if (cached == null || !cached.matches(subdivisions, maxSegments)) {
                            SplineRailMeshBuilder.BakedRailMesh baked = SplineRailMeshBuilder.bakeConnectionMesh(
                                    conn,
                                    subdivisions,
                                    maxSegments
                            );
                            cached = new CachedSpanEntry(subdivisions, maxSegments, baked);
                            SPAN_MESH_CACHE.put(conn, cached);
                        }

                        BlockPos originPos = conn.startPos();
                        poseStack.pushPose();
                        poseStack.translate(
                                originPos.getX() - camPos.x,
                                originPos.getY() - camPos.y,
                                originPos.getZ() - camPos.z
                        );
                        cached.mesh().render(level, poseStack.last(), bufferSource);
                        poseStack.popPose();
                        drewAny = true;
                    }
                }
            }
            if (drewAny) {
                bufferSource.endBatch(RenderType.entityCutoutNoCull(RailKind.NORMAL.vanillaTexture(false)));
            }
        } finally {
            DRAWN_SPAN_PAIRS.clear();
        }
    }

    @Override
    public AABB getRenderBoundingBox(SplineRailAnchorBlockEntity blockEntity) {
        return blockEntity.getTileRenderBoundingBox();
    }

    @Override
    public boolean shouldRenderOffScreen(SplineRailAnchorBlockEntity blockEntity) {
        return false;
    }

    @Override
    public boolean shouldRender(SplineRailAnchorBlockEntity blockEntity, Vec3 cameraPos) {
        return isWithinRenderDistance(blockEntity.getTileRenderBoundingBox(), cameraPos, this.getViewDistance());
    }

    public static boolean isWithinRenderDistance(AABB renderBox, Vec3 cameraPos, int viewDistanceBlocks) {
        double maxDist = viewDistanceBlocks;
        return renderBox.distanceToSqr(cameraPos) < maxDist * maxDist;
    }

    @Override
    public int getViewDistance() {
        return VIEW_DISTANCE_BLOCKS;
    }
}
