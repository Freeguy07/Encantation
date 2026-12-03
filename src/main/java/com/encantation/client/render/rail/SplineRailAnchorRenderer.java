package com.encantation.client.render.rail;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.RailKind;
import com.encantation.rail.SplineRailAnchorBlock;
import com.encantation.rail.SplineRailAnchorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.WeakHashMap;

/**
 * Renders each {@link SplineRailAnchorBlockEntity}'s surface-mounted 2D vanilla-textured rail tile
 * and every primary outgoing curved spline ribbon using cached baked geometry rebuilt only when the
 * anchor's {@code meshRevision}, block state, or plane subdivision config changes.
 */
public final class SplineRailAnchorRenderer implements BlockEntityRenderer<SplineRailAnchorBlockEntity> {
    private final WeakHashMap<SplineRailAnchorBlockEntity, CachedEntry> meshCache = new WeakHashMap<>();

    private record CachedEntry(
            int meshRevision,
            RailKind anchorKind,
            boolean powered,
            int subdivisions,
            int maxSegments,
            SplineRailMeshBuilder.BakedRailMesh mesh
    ) {
        boolean matches(int rev, RailKind kind, boolean pow, int sub, int maxSeg) {
            return this.meshRevision == rev
                    && this.anchorKind == kind
                    && this.powered == pow
                    && this.subdivisions == sub
                    && this.maxSegments == maxSeg;
        }
    }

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
        int subdivisions = EncantationConfig.getLocalSplineRenderSubdivisionsPerBlock();
        int maxSegments = EncantationConfig.getLocalSplineRenderMaxSegments();
        int meshRevision = blockEntity.getMeshRevision();

        CachedEntry entry = this.meshCache.get(blockEntity);
        if (entry == null || !entry.matches(meshRevision, anchorKind, powered, subdivisions, maxSegments)) {
            SplineRailMeshBuilder.BakedRailMesh baked = SplineRailMeshBuilder.bakeAnchorMesh(
                    blockEntity,
                    anchorKind,
                    powered,
                    subdivisions,
                    maxSegments
            );
            entry = new CachedEntry(meshRevision, anchorKind, powered, subdivisions, maxSegments, baked);
            this.meshCache.put(blockEntity, entry);
        }

        entry.mesh().render(level, poseStack.last(), bufferSource);
    }

    @Override
    public AABB getRenderBoundingBox(SplineRailAnchorBlockEntity blockEntity) {
        return blockEntity.computeRenderBoundingBox();
    }

    @Override
    public boolean shouldRenderOffScreen(SplineRailAnchorBlockEntity blockEntity) {
        return blockEntity.hasConnections();
    }

    @Override
    public int getViewDistance() {
        return 192;
    }
}
