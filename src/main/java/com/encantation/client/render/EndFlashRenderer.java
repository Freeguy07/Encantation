package com.encantation.client.render;

import com.encantation.Encantation;
import com.encantation.lighting.EndFlashMath;
import com.encantation.lighting.EndFlashState;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Renders End flash visuals in The End sky:
 * <ul>
 *     <li><b>Celestial dome mode</b>: For each active exploding star, renders an expanding bright
 *         supernova halo ({@code end_flash.png}) and an expanding, incandescent square star core
 *         locked to the star's exact equatorial coordinates on the rotating End celestial dome,
 *         both fading out together as the star dies.</li>
 *     <li><b>Fallback vanilla skybox mode</b>: Renders the directional smooth cross-shaped
 *         {@code end_flash.png} flare at vanilla 1.21.9 geometry ({@code 120.0F} distance,
 *         {@code 60.0F} scale).</li>
 * </ul>
 */
public final class EndFlashRenderer {
    public static final ResourceLocation END_FLASH_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "textures/environment/end_flash.png");

    private static final float END_FLASH_HEIGHT = 120.0F;
    private static final float END_FLASH_SCALE = 60.0F;
    private static final float MIN_EXPANDED_CORE_HALF_SIZE = 0.36F;

    private static final Matrix4f IDENTITY_MATRIX = new Matrix4f();
    private static final Vector3f CENTER_VIEW_SCRATCH = new Vector3f();
    private static final Vector3f RIGHT_SCRATCH = new Vector3f();
    private static final Vector3f UP_SCRATCH = new Vector3f();

    private EndFlashRenderer() {
    }

    /**
     * Renders all active exploding stars and their bright camera-facing supernova halos in The End's
     * equatorial celestial coordinate frame ({@code equatorialPose = frustum * endCelestialRotation}).
     */
    public static void renderExplodingStars(
            Matrix4f equatorialPose,
            EndFlashState state,
            float partialTick,
            float skyScale
    ) {
        if (!Float.isFinite(skyScale) || skyScale <= 0.001F) {
            return;
        }

        int slotCount = state.getSlotCount();
        boolean anyActive = false;
        for (int i = 0; i < slotCount; i++) {
            EndFlashState.FlashSlot slot = state.getSlot(i);
            if (slot.isStarBound() && slot.getIntensity(partialTick) > 0.001F) {
                anyActive = true;
                break;
            }
        }
        if (!anyActive) {
            return;
        }

        // Caller (CelestialStarRenderer.renderEndSkyInternal) already enables additive blending and depthMask(false)
        // in a try/finally scope; only toggle face culling locally for camera-facing billboards.
        RenderSystem.disableCull();
        try {
            Tesselator tesselator = Tesselator.getInstance();

            // Pass 1: Smooth camera-facing billboard supernova halos (textured with end_flash.png, always facing player).
            // Uses position_tex (discard only at alpha == 0.0) instead of position_tex_color (which hard-discards
            // at alpha < 0.1 and creates a visible cutoff ring around the soft outer glow and during fadeout).
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, END_FLASH_TEXTURE);

            for (int i = 0; i < slotCount; i++) {
                EndFlashState.FlashSlot slot = state.getSlot(i);
                if (!slot.isStarBound()) {
                    continue;
                }
                float rawIntensity = slot.getIntensity(partialTick);
                if (rawIntensity <= 0.001F) {
                    continue;
                }
                float progressU = slot.getProgressU(partialTick);
                float haloSize = EndFlashMath.haloHalfSize(progressU, rawIntensity);
                if (haloSize <= 0.01F) {
                    continue;
                }

                float cx = slot.getUx() * CelestialSphereMath.STAR_SPHERE_RADIUS;
                float cy = slot.getUy() * CelestialSphereMath.STAR_SPHERE_RADIUS;
                float cz = slot.getUz() * CelestialSphereMath.STAR_SPHERE_RADIUS;

                // Transform star center into view space (camera at origin) and align halo billboard toward the player
                CENTER_VIEW_SCRATCH.set(cx, cy, cz);
                equatorialPose.transformPosition(CENTER_VIEW_SCRATCH);
                float vx = CENTER_VIEW_SCRATCH.x;
                float vy = CENTER_VIEW_SCRATCH.y;
                float vz = CENTER_VIEW_SCRATCH.z;

                EndFlashMath.buildCameraBillboardAxes(vx, vy, vz, RIGHT_SCRATCH, UP_SCRATCH);
                float rx = RIGHT_SCRATCH.x * haloSize;
                float ry = RIGHT_SCRATCH.y * haloSize;
                float rz = RIGHT_SCRATCH.z * haloSize;
                float upX = UP_SCRATCH.x * haloSize;
                float upY = UP_SCRATCH.y * haloSize;
                float upZ = UP_SCRATCH.z * haloSize;

                // Blend the star's own cosmic tint gently into white so end_flash.png keeps its smooth luminous aura
                float tintR = 0.65F + 0.35F * slot.getStarR();
                float tintG = 0.65F + 0.35F * slot.getStarG();
                float tintB = 0.65F + 0.35F * slot.getStarB();
                float alpha = Math.min(1.0F, EndFlashMath.haloAlpha(progressU, rawIntensity) * skyScale);

                RenderSystem.setShaderColor(tintR, tintG, tintB, alpha);
                BufferBuilder haloBuffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                haloBuffer.addVertex(IDENTITY_MATRIX, vx - rx - upX, vy - ry - upY, vz - rz - upZ).setUv(0.0F, 0.0F);
                haloBuffer.addVertex(IDENTITY_MATRIX, vx + rx - upX, vy + ry - upY, vz + rz - upZ).setUv(1.0F, 0.0F);
                haloBuffer.addVertex(IDENTITY_MATRIX, vx + rx + upX, vy + ry + upY, vz + rz + upZ).setUv(1.0F, 1.0F);
                haloBuffer.addVertex(IDENTITY_MATRIX, vx - rx + upX, vy - ry + upY, vz - rz + upZ).setUv(0.0F, 1.0F);
                BufferUploader.drawWithShader(haloBuffer.buildOrThrow());
            }
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            // Pass 2: Expanding, incandescent square star cores matching the celestial dome's square stars
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder coreBuffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            boolean hasCores = false;

            for (int i = 0; i < slotCount; i++) {
                EndFlashState.FlashSlot slot = state.getSlot(i);
                if (!slot.isStarBound()) {
                    continue;
                }
                float rawIntensity = slot.getIntensity(partialTick);
                if (rawIntensity <= 0.001F) {
                    continue;
                }
                float progressU = slot.getProgressU(partialTick);
                float coreAlpha = EndFlashMath.starCoreAlpha(progressU, rawIntensity) * skyScale;
                if (coreAlpha <= 0.0001F) {
                    continue;
                }

                float scale = EndFlashMath.starExpansionScale(progressU, rawIntensity);
                float baseHalf = slot.getBaseHalfSize();
                float expandedMax = Math.max(baseHalf * 2.4F, MIN_EXPANDED_CORE_HALF_SIZE);
                float normExpand = (scale - 1.0F) / 3.2F;
                float coreHalfSize = normExpand >= 0.0F
                        ? baseHalf + normExpand * (expandedMax - baseHalf)
                        : Math.max(0.06F, baseHalf * scale);

                float ux = slot.getUx();
                float uy = slot.getUy();
                float uz = slot.getUz();
                float cx = ux * CelestialSphereMath.STAR_SPHERE_RADIUS;
                float cy = uy * CelestialSphereMath.STAR_SPHERE_RADIUS;
                float cz = uz * CelestialSphereMath.STAR_SPHERE_RADIUS;

                CelestialSphereMath.buildStarTangentAxes(ux, uy, uz, slot.getRollRad(), RIGHT_SCRATCH, UP_SCRATCH);
                float rx = RIGHT_SCRATCH.x * coreHalfSize;
                float ry = RIGHT_SCRATCH.y * coreHalfSize;
                float rz = RIGHT_SCRATCH.z * coreHalfSize;
                float upX = UP_SCRATCH.x * coreHalfSize;
                float upY = UP_SCRATCH.y * coreHalfSize;
                float upZ = UP_SCRATCH.z * coreHalfSize;

                // Incandescent white-hot core tinted subtly with the exploding star's original color
                float whiteMix = Math.min(1.0F, 0.35F + 0.65F * rawIntensity);
                float r = slot.getStarR() + whiteMix * (1.0F - slot.getStarR());
                float g = slot.getStarG() + whiteMix * (1.0F - slot.getStarG());
                float b = slot.getStarB() + whiteMix * (1.0F - slot.getStarB());
                float a = Math.min(1.0F, coreAlpha);

                coreBuffer.addVertex(equatorialPose, cx + rx - upX, cy + ry - upY, cz + rz - upZ).setColor(r, g, b, a);
                coreBuffer.addVertex(equatorialPose, cx + rx + upX, cy + ry + upY, cz + rz + upZ).setColor(r, g, b, a);
                coreBuffer.addVertex(equatorialPose, cx - rx + upX, cy - ry + upY, cz - rz + upZ).setColor(r, g, b, a);
                coreBuffer.addVertex(equatorialPose, cx - rx - upX, cy - ry - upY, cz - rz - upZ).setColor(r, g, b, a);
                hasCores = true;
            }
            if (hasCores) {
                BufferUploader.drawWithShader(coreBuffer.buildOrThrow());
            } else {
                var empty = coreBuffer.build();
                if (empty != null) {
                    empty.close();
                }
            }
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.enableCull();
        }
    }

    /**
     * Fallback angle-based renderer used when the End celestial dome is disabled.
     */
    public static void render(
            PoseStack poseStack,
            float skyIntensity,
            float xAngleDeg,
            float yAngleDeg
    ) {
        if (!Float.isFinite(skyIntensity) || skyIntensity <= 0.001F) {
            return;
        }
        float alpha = Math.min(1.0F, skyIntensity);

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(yAngleDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(xAngleDeg));

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO
        );
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, END_FLASH_TEXTURE);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);

        Matrix4f pose = poseStack.last().pose();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.addVertex(pose, -END_FLASH_SCALE, -END_FLASH_SCALE, -END_FLASH_HEIGHT).setUv(0.0F, 0.0F);
        buffer.addVertex(pose, END_FLASH_SCALE, -END_FLASH_SCALE, -END_FLASH_HEIGHT).setUv(1.0F, 0.0F);
        buffer.addVertex(pose, END_FLASH_SCALE, END_FLASH_SCALE, -END_FLASH_HEIGHT).setUv(1.0F, 1.0F);
        buffer.addVertex(pose, -END_FLASH_SCALE, END_FLASH_SCALE, -END_FLASH_HEIGHT).setUv(0.0F, 1.0F);
        BufferUploader.drawWithShader(buffer.buildOrThrow());

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        poseStack.popPose();
    }
}
