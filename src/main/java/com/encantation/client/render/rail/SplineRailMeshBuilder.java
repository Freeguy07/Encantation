package com.encantation.client.render.rail;

import com.encantation.rail.RailKind;
import com.encantation.rail.RailPose;
import com.encantation.rail.SplineConnection;
import com.encantation.rail.SplineCurve;
import com.encantation.rail.SplineRailAnchorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bakes and renders flat 2D ribbon-plane geometry for spline rails and surface-mounted anchors,
 * reusing Minecraft's vanilla rail block textures directly for full vanilla and resource-pack parity.
 */
public final class SplineRailMeshBuilder {
    private static final double RAIL_HALF_WIDTH = 0.5D;
    private static final double SPECIAL_ANCHOR_OVERLAY_BIAS = 0.0015D;
    private static final double TILE_BOUNDARY_EPS = 1.0E-5D;

    private static final double LIGHT_INWARD_INSET = 0.05D;
    private static final double LIGHT_PRIMARY_UP_OFFSET = 0.12D;
    private static final double LIGHT_FALLBACK_UP_OFFSET = 0.45D;

    private SplineRailMeshBuilder() {
    }

    private record RibbonQuad(
            Vector3f p0L, Vector3f p1L, Vector3f p1R, Vector3f p0R,
            float v0, float v1,
            BlockPos lightPos0, BlockPos lightFallback0,
            BlockPos lightPos1, BlockPos lightFallback1
    ) {
    }

    private record TexturedLayer(ResourceLocation texture, List<RibbonQuad> quads) {
    }

    /**
     * Cached baked 2D-plane mesh for a {@link SplineRailAnchorBlockEntity}.
     */
    public static final class BakedRailMesh {
        private final List<TexturedLayer> layers;

        BakedRailMesh(List<TexturedLayer> layers) {
            this.layers = layers;
        }

        public void render(Level level, PoseStack.Pose pose, MultiBufferSource bufferSource) {
            for (TexturedLayer layer : this.layers) {
                VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(layer.texture()));
                for (RibbonQuad q : layer.quads()) {
                    int l0 = sampleLightColor(level, q.lightPos0(), q.lightFallback0());
                    int l1 = sampleLightColor(level, q.lightPos1(), q.lightFallback1());
                    emitVertex(consumer, pose, q.p0L(), 0.0F, q.v0(), l0);
                    emitVertex(consumer, pose, q.p1L(), 0.0F, q.v1(), l1);
                    emitVertex(consumer, pose, q.p1R(), 1.0F, q.v1(), l1);
                    emitVertex(consumer, pose, q.p0R(), 1.0F, q.v0(), l0);
                }
            }
        }

        private static void emitVertex(
                VertexConsumer consumer, PoseStack.Pose pose,
                Vector3f pos, float u, float v, int light
        ) {
            // Emit upward normal (+Y) so entityCutoutNoCull produces uniform 1.0 diffuse brightness
            // matching vanilla rails' "shade: false" model while preserving full world lightmap lighting.
            consumer.addVertex(pose, pos.x, pos.y, pos.z)
                    .setColor(255, 255, 255, 255)
                    .setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light)
                    .setNormal(pose, 0.0F, 1.0F, 0.0F);
        }
    }

    public static BakedRailMesh bakeAnchorMesh(
            SplineRailAnchorBlockEntity blockEntity,
            RailKind anchorKind,
            boolean powered,
            int subdivisionsPerBlock,
            int maxSegments
    ) {
        Vec3 origin = Vec3.atLowerCornerOf(blockEntity.getBlockPos());
        Map<ResourceLocation, List<RibbonQuad>> layers = new LinkedHashMap<>(2);
        Map<BlockPos, SplineConnection> connections = blockEntity.getConnections();
        int connCount = connections.size();
        boolean allEdgeAnchored = true;
        for (SplineConnection conn : connections.values()) {
            if (!conn.isEdgeAnchored()) {
                allEdgeAnchored = false;
                break;
            }
        }

        if (connCount == 0 || allEdgeAnchored) {
            // Edge-anchored splines begin and end flush at the anchor's +/-0.5 outer edges, so the
            // anchor always renders as a complete 1x1 rail tile with zero overlap or Z-fighting.
            List<RibbonQuad> target = layers.computeIfAbsent(anchorKind.vanillaTexture(powered), k -> new ArrayList<>());
            addFlatAnchorTile(target, origin, blockEntity.getAnchorPose(), -0.5D, 0.5D, 0.0F, 1.0F, 0.0D);
        } else if (anchorKind != RailKind.NORMAL) {
            List<RibbonQuad> target = layers.computeIfAbsent(anchorKind.vanillaTexture(powered), k -> new ArrayList<>());
            addFlatAnchorTile(target, origin, blockEntity.getAnchorPose(), -0.5D, 0.5D, 0.0F, 1.0F, SPECIAL_ANCHOR_OVERLAY_BIAS);
        } else if (connCount == 1) {
            // Legacy center-anchored open endpoint: render only the 0.5-block open side away from the curve.
            SplineConnection onlyConn = connections.values().iterator().next();
            List<RibbonQuad> target = layers.computeIfAbsent(RailKind.NORMAL.vanillaTexture(false), k -> new ArrayList<>());
            addFlatAnchorTile(target, origin, onlyConn.startPose(), -0.5D, 0.0D, 0.5F, 1.0F, 0.0D);
        }

        for (SplineConnection connection : connections.values()) {
            if (!connection.isPrimary()) {
                continue;
            }
            List<RibbonQuad> target = layers.computeIfAbsent(connection.railKind().vanillaTexture(false), k -> new ArrayList<>());
            addCurveRibbon(target, origin, connection.curve(), subdivisionsPerBlock, maxSegments);
        }

        List<TexturedLayer> built = new ArrayList<>(layers.size());
        for (Map.Entry<ResourceLocation, List<RibbonQuad>> entry : layers.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                built.add(new TexturedLayer(entry.getKey(), List.copyOf(entry.getValue())));
            }
        }
        return new BakedRailMesh(List.copyOf(built));
    }

    private static void addCurveRibbon(
            List<RibbonQuad> out,
            Vec3 origin,
            SplineCurve curve,
            int subdivisionsPerBlock,
            int maxSegments
    ) {
        int segCount = curve.renderSegmentCount(subdivisionsPerBlock, maxSegments);
        double arcLen = curve.arcLength();
        if (arcLen <= TILE_BOUNDARY_EPS) {
            return;
        }

        double prevDist = 0.0D;
        SplineCurve.Frame prev = curve.evaluateAtDistance(0.0D);

        for (int i = 1; i <= segCount; i++) {
            double targetDist = (i == segCount) ? arcLen : (arcLen * i) / segCount;
            while (prevDist + TILE_BOUNDARY_EPS < targetDist) {
                double tileOrigin = Math.floor(prevDist + TILE_BOUNDARY_EPS);
                double stepDist = Math.min(targetDist, tileOrigin + 1.0D);
                SplineCurve.Frame curr = curve.evaluateAtDistance(stepDist);

                float v0 = (float) Math.max(0.0D, Math.min(1.0D, prevDist - tileOrigin));
                float v1 = (float) Math.max(0.0D, Math.min(1.0D, stepDist - tileOrigin));
                out.add(buildQuad(
                        origin,
                        prev.position(), prev.forward(), prev.up(), prev.right(),
                        curr.position(), curr.forward().scale(-1.0D), curr.up(), curr.right(),
                        v0, v1
                ));

                prev = curr;
                prevDist = stepDist;
            }
        }
    }

    private static void addFlatAnchorTile(
            List<RibbonQuad> out,
            Vec3 origin,
            RailPose pose,
            double startOffset,
            double endOffset,
            float v0,
            float v1,
            double normalBias
    ) {
        Vec3 fwd = pose.forward();
        Vec3 up = pose.up();
        Vec3 right = pose.right();
        Vec3 center = normalBias != 0.0D ? pose.position().add(up.scale(normalBias)) : pose.position();
        Vec3 p0 = center.add(fwd.scale(startOffset));
        Vec3 p1 = center.add(fwd.scale(endOffset));
        out.add(buildQuad(origin, p0, fwd, up, right, p1, fwd.scale(-1.0D), up, right, v0, v1));
    }

    private static RibbonQuad buildQuad(
            Vec3 origin,
            Vec3 pos0, Vec3 inward0, Vec3 up0, Vec3 right0,
            Vec3 pos1, Vec3 inward1, Vec3 up1, Vec3 right1,
            float v0, float v1
    ) {
        Vec3 rel0 = pos0.subtract(origin);
        Vec3 rel1 = pos1.subtract(origin);
        Vec3 halfR0 = right0.scale(RAIL_HALF_WIDTH);
        Vec3 halfR1 = right1.scale(RAIL_HALF_WIDTH);
        return new RibbonQuad(
                toVec3f(rel0.subtract(halfR0)),
                toVec3f(rel1.subtract(halfR1)),
                toVec3f(rel1.add(halfR1)),
                toVec3f(rel0.add(halfR0)),
                v0, v1,
                primaryLightPos(pos0, inward0, up0),
                fallbackLightPos(pos0, inward0, up0),
                primaryLightPos(pos1, inward1, up1),
                fallbackLightPos(pos1, inward1, up1)
        );
    }

    /**
     * Computes the primary lightmap sample block for a rail ribbon endpoint, nudging slightly inward
     * along the quad and off the supporting surface so endpoints on exact integer block boundaries
     * never cross into adjacent solid walls or ceilings.
     */
    public static BlockPos primaryLightPos(Vec3 worldPos, Vec3 inwardDir, Vec3 up) {
        return BlockPos.containing(
                worldPos.add(inwardDir.scale(LIGHT_INWARD_INSET)).add(up.scale(LIGHT_PRIMARY_UP_OFFSET))
        );
    }

    /**
     * Computes a secondary lightmap sample block further into open space along {@code up} used when
     * {@link #primaryLightPos} intersects a solid block on tight corners or overhangs.
     */
    public static BlockPos fallbackLightPos(Vec3 worldPos, Vec3 inwardDir, Vec3 up) {
        return BlockPos.containing(
                worldPos.add(inwardDir.scale(LIGHT_INWARD_INSET)).add(up.scale(LIGHT_FALLBACK_UP_OFFSET))
        );
    }

    private static int sampleLightColor(Level level, BlockPos primary, BlockPos fallback) {
        var primaryState = level.getBlockState(primary);
        if (!primaryState.isSolidRender(level, primary)) {
            return LevelRenderer.getLightColor(level, primaryState, primary);
        }
        if (!fallback.equals(primary)) {
            var fallbackState = level.getBlockState(fallback);
            if (!fallbackState.isSolidRender(level, fallback)) {
                return LevelRenderer.getLightColor(level, fallbackState, fallback);
            }
        }
        int maxSky = 0;
        int maxBlock = 0;
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
            BlockPos neighbor = primary.relative(dir);
            var neighborState = level.getBlockState(neighbor);
            if (!neighborState.isSolidRender(level, neighbor)) {
                int packed = LevelRenderer.getLightColor(level, neighborState, neighbor);
                int block = (packed >> 4) & 0xF;
                int sky = (packed >> 20) & 0xF;
                if (sky > maxSky) {
                    maxSky = sky;
                }
                if (block > maxBlock) {
                    maxBlock = block;
                }
            }
        }
        return (maxSky << 20) | (maxBlock << 4);
    }

    private static Vector3f toVec3f(Vec3 v) {
        return new Vector3f((float) v.x, (float) v.y, (float) v.z);
    }
}
