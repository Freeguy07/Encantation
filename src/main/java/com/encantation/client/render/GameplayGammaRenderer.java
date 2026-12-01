package com.encantation.client.render;

import com.encantation.Encantation;
import com.encantation.lighting.DarknessVisionMath;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.ARBTextureBarrier;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL45;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.NVTextureBarrier;

/**
 * Applies gameplay-only gamma correction and fused eye-adapted darkness color suppression to the
 * main framebuffer after world rendering and before HUD/menu rendering so menus and HUD remain
 * unaffected.
 *
 * <p>On OpenGL 4.5 / {@code ARB_texture_barrier} / {@code NV_texture_barrier} GPUs, performs
 * a single-pass in-place read-modify-write via {@code texelFetch(gl_FragCoord.xy)} and a
 * static fullscreen triangle (zero scratch VRAM, zero {@code glBlitFrameBuffer}, 50% lower
 * framebuffer bandwidth). Automatically falls back to a scratch {@link TextureTarget} on
 * legacy / macOS drivers.</p>
 */
public final class GameplayGammaRenderer {
    public static final ResourceLocation SHADER_LOCATION =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "gamma_blit");

    private enum BarrierMode {
        UNINITIALIZED,
        GL45_CORE,
        ARB_EXT,
        NV_EXT,
        NONE
    }

    @Nullable
    private static ShaderInstance shader;
    @Nullable
    private static Uniform gammaExponentUniform;
    @Nullable
    private static Uniform darknessSuppressionUniform;
    @Nullable
    private static Uniform shadowHeadroomUniform;
    @Nullable
    private static RenderTarget lastSamplerTarget;
    private static float lastUploadedGammaExponent = Float.NaN;
    private static float lastUploadedDarknessSuppression = Float.NaN;
    private static float lastUploadedShadowHeadroom = Float.NaN;

    @Nullable
    private static TextureTarget scratchTarget;
    @Nullable
    private static VertexBuffer fullscreenTriangleBuffer;
    private static BarrierMode barrierMode = BarrierMode.UNINITIALIZED;

    private GameplayGammaRenderer() {
    }

    public static void setShader(@Nullable ShaderInstance instance) {
        shader = instance;
        gammaExponentUniform = instance != null ? instance.getUniform("GammaExponent") : null;
        darknessSuppressionUniform = instance != null ? instance.getUniform("DarknessSuppression") : null;
        shadowHeadroomUniform = instance != null ? instance.getUniform("ShadowHeadroom") : null;
        lastSamplerTarget = null;
        lastUploadedGammaExponent = Float.NaN;
        lastUploadedDarknessSuppression = Float.NaN;
        lastUploadedShadowHeadroom = Float.NaN;
    }

    public static void applyGameplayGamma(
            Minecraft minecraft,
            boolean renderLevel,
            float darknessSuppression
    ) {
        if (minecraft == null || !renderLevel || minecraft.level == null) {
            if (scratchTarget != null && (minecraft == null || minecraft.screen == null)) {
                destroyScratchTarget();
            }
            return;
        }

        int slider = GammaHelper.DEFAULT_SLIDER;
        if (minecraft.options instanceof EncantationGammaOptions gammaOptions) {
            slider = gammaOptions.encantation$getDisplayGammaSlider();
        }

        float effectiveSuppression = DarknessVisionMath.isActive(darknessSuppression)
                ? Math.min(1.0F, darknessSuppression)
                : 0.0F;
        float shadowHeadroom = DarknessVisionTracker.getUploadedCaveShadowHeadroom();
        float gammaBoost = DarknessVisionMath.gammaBoostFromSuppression(effectiveSuppression);
        float gammaExponent = GammaHelper.computeEffectiveExponent(slider, gammaBoost);

        if (GammaHelper.isNeutralExponent(gammaExponent)
                && effectiveSuppression <= 0.0F
                && shadowHeadroom <= 0.0001F) {
            // Release fallback scratch VRAM when gamma, darkness suppression, and shadow headroom are all inactive.
            if (scratchTarget != null && minecraft.screen == null) {
                destroyScratchTarget();
            }
            return;
        }

        ShaderInstance gammaShader = shader;
        if (gammaShader == null) {
            return;
        }

        RenderTarget mainTarget = minecraft.getMainRenderTarget();
        if (mainTarget == null || mainTarget.width <= 0 || mainTarget.height <= 0) {
            return;
        }

        RenderSystem.assertOnRenderThread();

        BarrierMode mode = resolveBarrierMode();
        boolean inPlace = mode != BarrierMode.NONE
                && mainTarget.frameBufferId > 0
                && mainTarget.getColorTextureId() > 0;

        RenderTarget sourceTarget;
        if (inPlace) {
            // mainTarget is already bound for write by GameRenderer.render right before this hook.
            issueTextureBarrier(mode);
            sourceTarget = mainTarget;
        } else {
            int blitWidth = mainTarget.viewWidth > 0 ? mainTarget.viewWidth : mainTarget.width;
            int blitHeight = mainTarget.viewHeight > 0 ? mainTarget.viewHeight : mainTarget.height;
            TextureTarget scratch = ensureScratchTarget(blitWidth, blitHeight);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scratch.frameBufferId);
            GlStateManager._glBlitFrameBuffer(
                    0, 0, blitWidth, blitHeight,
                    0, 0, scratch.width, scratch.height,
                    GL11.GL_COLOR_BUFFER_BIT,
                    GL11.GL_NEAREST
            );
            mainTarget.bindWrite(true);
            sourceTarget = scratch;
        }

        GlStateManager._colorMask(true, true, true, false);
        GlStateManager._disableDepthTest();
        GlStateManager._depthMask(false);
        GlStateManager._disableBlend();

        if (lastSamplerTarget != sourceTarget) {
            gammaShader.setSampler("DiffuseSampler", sourceTarget);
            lastSamplerTarget = sourceTarget;
        }
        if (gammaExponentUniform != null && lastUploadedGammaExponent != gammaExponent) {
            gammaExponentUniform.set(gammaExponent);
            lastUploadedGammaExponent = gammaExponent;
        }
        if (darknessSuppressionUniform != null && lastUploadedDarknessSuppression != effectiveSuppression) {
            darknessSuppressionUniform.set(effectiveSuppression);
            lastUploadedDarknessSuppression = effectiveSuppression;
        }
        if (shadowHeadroomUniform != null && lastUploadedShadowHeadroom != shadowHeadroom) {
            shadowHeadroomUniform.set(shadowHeadroom);
            lastUploadedShadowHeadroom = shadowHeadroom;
        }
        gammaShader.apply();

        VertexBuffer triangle = ensureFullscreenTriangleBuffer();
        triangle.bind();
        triangle.draw();
        VertexBuffer.unbind();

        gammaShader.clear();
        GlStateManager._depthMask(true);
        GlStateManager._colorMask(true, true, true, true);
    }

    public static void close() {
        destroyScratchTarget();
        if (fullscreenTriangleBuffer != null) {
            fullscreenTriangleBuffer.close();
            fullscreenTriangleBuffer = null;
        }
        lastSamplerTarget = null;
        lastUploadedGammaExponent = Float.NaN;
        lastUploadedDarknessSuppression = Float.NaN;
        lastUploadedShadowHeadroom = Float.NaN;
    }

    private static BarrierMode resolveBarrierMode() {
        BarrierMode cached = barrierMode;
        if (cached != BarrierMode.UNINITIALIZED) {
            return cached;
        }
        try {
            GLCapabilities caps = GL.getCapabilities();
            if (caps.OpenGL45) {
                cached = BarrierMode.GL45_CORE;
            } else if (caps.GL_ARB_texture_barrier) {
                cached = BarrierMode.ARB_EXT;
            } else if (caps.GL_NV_texture_barrier) {
                cached = BarrierMode.NV_EXT;
            } else {
                cached = BarrierMode.NONE;
            }
        } catch (IllegalStateException ex) {
            cached = BarrierMode.NONE;
        }
        barrierMode = cached;
        return cached;
    }

    private static void issueTextureBarrier(BarrierMode mode) {
        switch (mode) {
            case GL45_CORE -> GL45.glTextureBarrier();
            case ARB_EXT -> ARBTextureBarrier.glTextureBarrier();
            case NV_EXT -> NVTextureBarrier.glTextureBarrierNV();
            default -> {
            }
        }
    }

    private static VertexBuffer ensureFullscreenTriangleBuffer() {
        if (fullscreenTriangleBuffer == null) {
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            BufferBuilder builder = RenderSystem.renderThreadTesselator()
                    .begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.BLIT_SCREEN);
            // Single CCW fullscreen triangle mapping Position.xy * 2 - 1 to NDC (-1,-1), (3,-1), (-1,3).
            builder.addVertex(0.0F, 0.0F, 0.0F);
            builder.addVertex(2.0F, 0.0F, 0.0F);
            builder.addVertex(0.0F, 2.0F, 0.0F);
            buffer.bind();
            buffer.upload(builder.buildOrThrow());
            VertexBuffer.unbind();
            fullscreenTriangleBuffer = buffer;
        }
        return fullscreenTriangleBuffer;
    }

    private static TextureTarget ensureScratchTarget(int width, int height) {
        if (scratchTarget == null) {
            scratchTarget = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        } else if (scratchTarget.width != width || scratchTarget.height != height) {
            scratchTarget.resize(width, height, Minecraft.ON_OSX);
        }
        return scratchTarget;
    }

    private static void destroyScratchTarget() {
        if (scratchTarget != null) {
            if (lastSamplerTarget == scratchTarget) {
                lastSamplerTarget = null;
            }
            scratchTarget.destroyBuffers();
            scratchTarget = null;
        }
    }
}
