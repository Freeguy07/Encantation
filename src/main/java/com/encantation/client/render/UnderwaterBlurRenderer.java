package com.encantation.client.render;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * Applies a subtle fullscreen Gaussian blur and barrel fisheye post-processing pass to the 3D world
 * while the camera is submerged in water ({@link FogType#WATER}), leaving HUD, crosshair, and menus sharp.
 *
 * <p>Uses a {@code GL_LINEAR} / {@code GL_CLAMP_TO_EDGE} scratch {@link TextureTarget} so neighboring
 * texel taps never race with writes to the main framebuffer, fuses gameplay gamma correction into the
 * same fullscreen draw to avoid a second post-process pass, and automatically reclaims scratch VRAM
 * shortly after surfacing or changing dimensions.</p>
 */
public final class UnderwaterBlurRenderer {
    public static final ResourceLocation SHADER_LOCATION =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "underwater_blur");

    /** Seconds above water after fade-out finishes before releasing scratch FBO VRAM. */
    private static final float SCRATCH_IDLE_RELEASE_SECONDS = 5.0F;

    private static volatile boolean blurEnabled = EncantationConfig.getLocalUnderwaterBlurOverlayEnabled();
    private static volatile boolean fisheyeEnabled = EncantationConfig.getLocalUnderwaterFisheyeOverlayEnabled();
    private static volatile boolean pendingScratchRelease;
    private static volatile boolean pendingStateReset;

    @Nullable
    private static ShaderInstance shader;
    @Nullable
    private static Uniform invScreenSizeUniform;
    @Nullable
    private static Uniform blurRadiusUniform;
    @Nullable
    private static Uniform fisheyeParamsUniform;
    @Nullable
    private static Uniform gammaExponentUniform;
    @Nullable
    private static RenderTarget lastSamplerTarget;

    private static int lastUploadedWidth = -1;
    private static int lastUploadedHeight = -1;
    private static float lastUploadedBlurRadius = Float.NaN;
    private static float lastUploadedFisheyeStrength = Float.NaN;
    private static float lastUploadedGammaExponent = Float.NaN;

    @Nullable
    private static TextureTarget scratchTarget;
    @Nullable
    private static VertexBuffer fullscreenTriangleBuffer;

    @Nullable
    private static ClientLevel lastTrackedLevel;
    @Nullable
    private static ResourceKey<Level> lastTrackedDimension;
    private static float rawIntensity;
    private static long lastFrameNanos;
    private static float dryIdleSeconds;

    private UnderwaterBlurRenderer() {
    }

    public static void reloadConfig() {
        boolean nextBlur = EncantationConfig.getLocalUnderwaterBlurOverlayEnabled();
        boolean nextFisheye = EncantationConfig.getLocalUnderwaterFisheyeOverlayEnabled();
        blurEnabled = nextBlur;
        fisheyeEnabled = nextFisheye;
        if (!nextBlur && !nextFisheye) {
            pendingStateReset = true;
            pendingScratchRelease = true;
        }
    }

    public static void setShader(@Nullable ShaderInstance instance) {
        shader = instance;
        invScreenSizeUniform = instance != null ? instance.getUniform("InvScreenSize") : null;
        blurRadiusUniform = instance != null ? instance.getUniform("BlurRadiusPx") : null;
        fisheyeParamsUniform = instance != null ? instance.getUniform("FisheyeParams") : null;
        gammaExponentUniform = instance != null ? instance.getUniform("GammaExponent") : null;
        resetUniformCache();
    }

    @Nullable
    public static ShaderInstance getShader() {
        return shader;
    }

    public static void reset() {
        if (RenderSystem.isOnRenderThread()) {
            resetRenderThreadState();
            destroyScratchTarget();
            pendingStateReset = false;
            pendingScratchRelease = false;
        } else {
            pendingStateReset = true;
            pendingScratchRelease = true;
        }
    }

    /**
     * Applies the underwater blur/fisheye post-processing pass (with fused gameplay gamma correction)
     * when active.
     *
     * @return {@code true} if the pass ran and already applied gameplay gamma correction;
     *         {@code false} if inactive (caller should run standalone gameplay gamma if needed).
     */
    public static boolean applyUnderwaterBlur(Minecraft minecraft, boolean renderLevel) {
        if (pendingStateReset) {
            pendingStateReset = false;
            resetRenderThreadState();
        }
        if (pendingScratchRelease) {
            pendingScratchRelease = false;
            destroyScratchTarget();
        }

        if (minecraft == null || !renderLevel || minecraft.level == null) {
            resetRenderThreadState();
            return false;
        }

        boolean applyBlur = blurEnabled;
        boolean applyFisheye = fisheyeEnabled;
        if (!applyBlur && !applyFisheye) {
            rawIntensity = 0.0F;
            lastFrameNanos = 0L;
            dryIdleSeconds = 0.0F;
            if (scratchTarget != null) {
                destroyScratchTarget();
            }
            return false;
        }

        ClientLevel level = minecraft.level;
        ResourceKey<Level> dimension = level.dimension();
        if (level != lastTrackedLevel || dimension != lastTrackedDimension) {
            lastTrackedLevel = level;
            lastTrackedDimension = dimension;
            rawIntensity = 0.0F;
            lastFrameNanos = 0L;
            dryIdleSeconds = 0.0F;
            if (scratchTarget != null) {
                destroyScratchTarget();
            }
        }

        Camera camera = minecraft.gameRenderer.getMainCamera();
        boolean submerged = camera != null && camera.getFluidInCamera() == FogType.WATER;

        long nowNanos = System.nanoTime();
        float deltaSeconds = 0.0F;
        if (minecraft.isPaused()) {
            lastFrameNanos = nowNanos;
        } else {
            deltaSeconds = lastFrameNanos == 0L
                    ? (1.0F / 60.0F)
                    : (float) ((nowNanos - lastFrameNanos) * 1.0E-9D);
            lastFrameNanos = nowNanos;
            rawIntensity = UnderwaterBlurMath.stepIntensity(rawIntensity, submerged, deltaSeconds);
        }

        if (!UnderwaterBlurMath.isActive(rawIntensity)) {
            if (!submerged && scratchTarget != null && !minecraft.isPaused()) {
                dryIdleSeconds += Math.min(Math.max(deltaSeconds, 0.0F), UnderwaterBlurMath.MAX_FRAME_DELTA_SECONDS);
                if (dryIdleSeconds >= SCRATCH_IDLE_RELEASE_SECONDS) {
                    destroyScratchTarget();
                    dryIdleSeconds = 0.0F;
                }
            }
            return false;
        }
        dryIdleSeconds = 0.0F;

        ShaderInstance blurShader = shader;
        if (blurShader == null) {
            return false;
        }

        RenderTarget mainTarget = minecraft.getMainRenderTarget();
        if (mainTarget == null || mainTarget.width <= 0 || mainTarget.height <= 0) {
            return false;
        }

        int blitWidth = mainTarget.viewWidth > 0 ? mainTarget.viewWidth : mainTarget.width;
        int blitHeight = mainTarget.viewHeight > 0 ? mainTarget.viewHeight : mainTarget.height;
        if (blitWidth <= 0 || blitHeight <= 0) {
            return false;
        }

        float blurRadiusPx = applyBlur
                ? UnderwaterBlurMath.effectiveBlurRadiusPx(rawIntensity, blitHeight)
                : 0.0F;
        float fisheyeStrength = applyFisheye
                ? UnderwaterBlurMath.effectiveFisheyeStrength(rawIntensity)
                : 0.0F;
        if (blurRadiusPx <= UnderwaterBlurMath.ACTIVE_EPSILON
                && fisheyeStrength <= UnderwaterBlurMath.ACTIVE_EPSILON) {
            return false;
        }

        float gammaExponent = resolveGameplayGammaExponent(minecraft);

        RenderSystem.assertOnRenderThread();

        TextureTarget scratch = ensureScratchTarget(blitWidth, blitHeight);
        if (scratch == null) {
            return false;
        }

        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scratch.frameBufferId);
        GlStateManager._glBlitFrameBuffer(
                0, 0, blitWidth, blitHeight,
                0, 0, scratch.width, scratch.height,
                GL11.GL_COLOR_BUFFER_BIT,
                GL11.GL_NEAREST
        );
        mainTarget.bindWrite(true);

        GlStateManager._colorMask(true, true, true, false);
        GlStateManager._disableDepthTest();
        GlStateManager._depthMask(false);
        GlStateManager._disableBlend();

        if (lastSamplerTarget != scratch) {
            blurShader.setSampler("DiffuseSampler", scratch);
            lastSamplerTarget = scratch;
        }

        boolean sizeChanged = (blitWidth != lastUploadedWidth || blitHeight != lastUploadedHeight);
        if (sizeChanged && invScreenSizeUniform != null) {
            invScreenSizeUniform.set(1.0F / blitWidth, 1.0F / blitHeight);
        }
        if (blurRadiusUniform != null && blurRadiusPx != lastUploadedBlurRadius) {
            blurRadiusUniform.set(blurRadiusPx);
            lastUploadedBlurRadius = blurRadiusPx;
        }
        if (fisheyeParamsUniform != null && (sizeChanged || fisheyeStrength != lastUploadedFisheyeStrength)) {
            float aspect = (float) blitWidth / (float) blitHeight;
            float aspect2 = aspect * aspect;
            fisheyeParamsUniform.set(
                    aspect2,
                    1.0F / (aspect2 + 1.0F),
                    fisheyeStrength,
                    1.0F / (1.0F + fisheyeStrength)
            );
            lastUploadedFisheyeStrength = fisheyeStrength;
        }
        if (gammaExponentUniform != null && gammaExponent != lastUploadedGammaExponent) {
            gammaExponentUniform.set(gammaExponent);
            lastUploadedGammaExponent = gammaExponent;
        }
        if (sizeChanged) {
            lastUploadedWidth = blitWidth;
            lastUploadedHeight = blitHeight;
        }

        blurShader.apply();

        VertexBuffer triangle = ensureFullscreenTriangleBuffer();
        triangle.bind();
        triangle.draw();
        VertexBuffer.unbind();

        blurShader.clear();
        GlStateManager._depthMask(true);
        GlStateManager._colorMask(true, true, true, true);
        return true;
    }

    public static void close() {
        destroyScratchTarget();
        if (fullscreenTriangleBuffer != null) {
            fullscreenTriangleBuffer.close();
            fullscreenTriangleBuffer = null;
        }
        resetUniformCache();
        resetRenderThreadState();
        pendingStateReset = false;
        pendingScratchRelease = false;
    }

    private static float resolveGameplayGammaExponent(Minecraft minecraft) {
        if (minecraft.options instanceof EncantationGammaOptions gammaOptions) {
            int slider = gammaOptions.encantation$getDisplayGammaSlider();
            if (!GammaHelper.isNeutralSlider(slider)) {
                return GammaHelper.sliderToExponentFloat(slider);
            }
        }
        return 1.0F;
    }

    private static void resetRenderThreadState() {
        lastTrackedLevel = null;
        lastTrackedDimension = null;
        rawIntensity = 0.0F;
        lastFrameNanos = 0L;
        dryIdleSeconds = 0.0F;
    }

    private static void resetUniformCache() {
        lastSamplerTarget = null;
        lastUploadedWidth = -1;
        lastUploadedHeight = -1;
        lastUploadedBlurRadius = Float.NaN;
        lastUploadedFisheyeStrength = Float.NaN;
        lastUploadedGammaExponent = Float.NaN;
    }

    private static VertexBuffer ensureFullscreenTriangleBuffer() {
        if (fullscreenTriangleBuffer == null) {
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            BufferBuilder builder = RenderSystem.renderThreadTesselator()
                    .begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.BLIT_SCREEN);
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

    @Nullable
    private static TextureTarget ensureScratchTarget(int width, int height) {
        if (scratchTarget == null) {
            scratchTarget = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            configureScratchTexture(scratchTarget);
            lastSamplerTarget = null;
        } else if (scratchTarget.width != width || scratchTarget.height != height) {
            scratchTarget.resize(width, height, Minecraft.ON_OSX);
            configureScratchTexture(scratchTarget);
            lastSamplerTarget = null;
        }
        return scratchTarget;
    }

    private static void configureScratchTexture(TextureTarget target) {
        target.setFilterMode(GL11.GL_LINEAR);
        int texId = target.getColorTextureId();
        if (texId > 0) {
            GlStateManager._bindTexture(texId);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._bindTexture(0);
        }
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
