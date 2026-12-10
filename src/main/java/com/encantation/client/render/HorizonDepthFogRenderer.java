package com.encantation.client.render;

import com.encantation.Encantation;
import com.encantation.fog.DistantWaterOpacityMath;
import com.encantation.fog.FogControlSettings;
import com.encantation.fog.FogShapeMode;
import com.encantation.fog.ScreenSpaceHorizonFogMath;
import com.encantation.weather.HighAltitudeWeatherHelper;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import javax.annotation.Nullable;
import java.nio.ByteBuffer;

/**
 * Renders Encantation's Overworld open-air screen-space depth horizon fog post-pass
 * ({@code encantation:horizon_depth_fog}) at {@link RenderLevelStageEvent.Stage#AFTER_TRANSLUCENT_BLOCKS},
 * capturing a pre-translucent opaque depth snapshot at {@link RenderLevelStageEvent.Stage#AFTER_BLOCK_ENTITIES}
 * when distance-based water opacity is active.
 *
 * <p>Consumes {@link FogControlManager}'s per-frame resolved terrain fog snapshot and
 * {@link TwilightHorizonRenderer}'s shared twilight sky parameters as single sources of truth,
 * and always restores suppressed vanilla terrain fog distances in a {@code finally} block so
 * downstream translucent particles, clouds, and weather receive authoritative fog distances.</p>
 */
public final class HorizonDepthFogRenderer {
    public static final ResourceLocation SHADER_LOCATION =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "horizon_depth_fog");

    private static final double SKY_LIGHT_SMOOTH_ALPHA = 0.28D;
    private static final double WATER_TINT_SMOOTH_ALPHA = 0.18D;

    @Nullable
    private static ShaderInstance shaderInstance;
    @Nullable
    private static ShaderUniforms shaderUniforms;
    @Nullable
    private static VertexBuffer fullscreenVbo;
    @Nullable
    private static TextureTarget scratchTarget;

    // Dedicated depth-only FBO + texture for pre-translucent opaque depth snapshot
    private static int opaqueDepthFbo;
    private static int opaqueDepthTexId;
    private static int opaqueDepthWidth;
    private static int opaqueDepthHeight;
    private static int opaqueDepthInternalFormat;
    private static boolean opaqueDepthCapturedThisFrame;

    // Allocation-free tick-smoothed 2x2x2 LightLayer.SKY probe for cave attenuation
    private static final BlockPos.MutableBlockPos SAMPLE_POS = new BlockPos.MutableBlockPos();
    @Nullable
    private static ClientLevel lastTrackedLevel;
    @Nullable
    private static ResourceKey<Level> lastTrackedDimension;
    private static boolean hasTrackedSkyLight;
    private static double prevSkyLight = ScreenSpaceHorizonFogMath.MAX_SKY_LIGHT;
    private static double trackedSkyLight = ScreenSpaceHorizonFogMath.MAX_SKY_LIGHT;

    // Allocation-free tick-smoothed live biome + Blood Moon water tint
    private static boolean hasTrackedWaterTint;
    private static float prevWaterTintR = 0.247F;
    private static float prevWaterTintG = 0.463F;
    private static float prevWaterTintB = 0.894F;
    private static float trackedWaterTintR = 0.247F;
    private static float trackedWaterTintG = 0.463F;
    private static float trackedWaterTintB = 0.894F;

    // Allocation-free render-thread scratch objects
    private static final Matrix4f INV_PROJ_SCRATCH = new Matrix4f();
    private static final Matrix4f INV_VIEW_ROT_SCRATCH = new Matrix4f();
    private static final TwilightHorizonMath.MutableTwilightState TWILIGHT_SCRATCH =
            new TwilightHorizonMath.MutableTwilightState();
    private static final ScreenSpaceHorizonFogMath.MutablePostPassParams PARAMS_SCRATCH =
            new ScreenSpaceHorizonFogMath.MutablePostPassParams();
    private static final float[] POST_PASS_FOG_RANGE_SCRATCH = new float[2];
    private static final float[] WATER_BODY_RGB_SCRATCH = new float[3];

    private HorizonDepthFogRenderer() {
    }

    public static void setShader(@Nullable ShaderInstance shader) {
        shaderInstance = shader;
        shaderUniforms = shader != null ? new ShaderUniforms(shader) : null;
    }

    public static boolean isShaderReady() {
        return shaderInstance != null && shaderUniforms != null;
    }

    public static void reset() {
        lastTrackedLevel = null;
        lastTrackedDimension = null;
        hasTrackedSkyLight = false;
        prevSkyLight = ScreenSpaceHorizonFogMath.MAX_SKY_LIGHT;
        trackedSkyLight = ScreenSpaceHorizonFogMath.MAX_SKY_LIGHT;
        hasTrackedWaterTint = false;
        prevWaterTintR = 0.247F;
        prevWaterTintG = 0.463F;
        prevWaterTintB = 0.894F;
        trackedWaterTintR = 0.247F;
        trackedWaterTintG = 0.463F;
        trackedWaterTintB = 0.894F;
        opaqueDepthCapturedThisFrame = false;
    }

    public static void onClientTick(@Nullable ClientLevel level, @Nullable Camera camera) {
        if (level == null || camera == null || level.dimension() != Level.OVERWORLD) {
            reset();
            return;
        }
        resetIfDimensionChanged(level);
        Vec3 camPos = camera.getPosition();
        updateTrackedSkyLight(level, camPos, false);
        updateTrackedWaterTint(level, camPos, false);
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            captureOpaqueDepthSnapshot(event);
            return;
        }
        if (stage != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }

        try {
            FogControlManager.MutableTerrainFogSnapshot snapshot = FogControlManager.getTerrainFogSnapshot();
            if (!snapshot.postPassActive || !snapshot.terrainFogSuppressed) {
                return;
            }

            ShaderInstance shader = shaderInstance;
            ShaderUniforms uniforms = shaderUniforms;
            if (shader == null || uniforms == null) {
                return;
            }

            Minecraft minecraft = Minecraft.getInstance();
            ClientLevel level = minecraft.level;
            if (level == null || level.dimension() != Level.OVERWORLD) {
                return;
            }

            RenderTarget mainTarget = minecraft.getMainRenderTarget();
            int colorTexId = mainTarget.getColorTextureId();
            int depthTexId = mainTarget.getDepthTextureId();
            int width = mainTarget.width;
            int height = mainTarget.height;
            if (colorTexId <= 0 || depthTexId <= 0 || width <= 0 || height <= 0) {
                return;
            }

            VertexBuffer vbo = ensureFullscreenVbo();
            if (vbo == null) {
                return;
            }
            TextureTarget target = ensureScratchTarget(width, height);

            INV_PROJ_SCRATCH.set(event.getProjectionMatrix()).invert();
            INV_VIEW_ROT_SCRATCH.set(event.getModelViewMatrix()).invert();
            if (!isFiniteMatrix(INV_PROJ_SCRATCH) || !isFiniteMatrix(INV_VIEW_ROT_SCRATCH)) {
                return;
            }

            Camera camera = event.getCamera();
            float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            float bloodMoonIntensity = (float) snapshot.bloodMoon;

            boolean skyAtmosphereActive = TwilightHorizonRenderer.sampleAtmosphericState(
                    level,
                    partialTick,
                    bloodMoonIntensity,
                    TWILIGHT_SCRATCH
            );
            if (!skyAtmosphereActive) {
                TWILIGHT_SCRATCH.envelope = 0.0F;
            }

            float smoothedSkyLight = sampleSmoothedSkyLight(camera, level, partialTick);
            FogControlSettings settings = FogControlManager.getSettings();
            ScreenSpaceHorizonFogMath.computePostPassParamsInto(
                    settings.timeOfDay(),
                    snapshot.timeOfDayTicks,
                    TWILIGHT_SCRATCH.envelope,
                    TwilightHorizonRenderer.isCloudFogTintEnabled(),
                    (float) snapshot.rain,
                    (float) snapshot.thunder,
                    HighAltitudeWeatherHelper.isEnabled(level),
                    (float) camera.getPosition().y,
                    HighAltitudeWeatherHelper.getCloudHeight(level),
                    level.getMaxBuildHeight(),
                    smoothedSkyLight,
                    snapshot.voidScale,
                    snapshot.bossColorModifier,
                    PARAMS_SCRATCH
            );

            boolean waterOpacityActive = opaqueDepthCapturedThisFrame
                    && opaqueDepthTexId > 0
                    && opaqueDepthWidth == width
                    && opaqueDepthHeight == height
                    && settings.isDistantWaterOpacityActive()
                    && PARAMS_SCRATCH.caveExposure > 0.001F;

            if (waterOpacityActive) {
                computeDeepWaterBodyColor(camera, level, partialTick, snapshot, WATER_BODY_RGB_SCRATCH);
            } else {
                WATER_BODY_RGB_SCRATCH[0] = 0.13F;
                WATER_BODY_RGB_SCRATCH[1] = 0.25F;
                WATER_BODY_RGB_SCRATCH[2] = 0.52F;
            }

            int effectiveRenderDistanceChunks = snapshot.renderDistanceChunks > 0
                    ? snapshot.renderDistanceChunks
                    : minecraft.options.getEffectiveRenderDistance();
            ScreenSpaceHorizonFogMath.resolvePostPassFogRange(
                    snapshot.fogStart,
                    snapshot.fogEnd,
                    effectiveRenderDistanceChunks,
                    POST_PASS_FOG_RANGE_SCRATCH
            );

            uploadUniforms(
                    uniforms,
                    snapshot,
                    TWILIGHT_SCRATCH,
                    PARAMS_SCRATCH,
                    skyAtmosphereActive,
                    settings,
                    waterOpacityActive
            );
            shader.setSampler("DiffuseSampler", colorTexId);
            shader.setSampler("DepthSampler", depthTexId);
            shader.setSampler("OpaqueDepthSampler", waterOpacityActive ? opaqueDepthTexId : depthTexId);

            // Render fullscreen fog composite into color-only scratch target (avoids feedback loop on mainTarget)
            target.bindWrite(true);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.colorMask(true, true, true, true);

            try {
                vbo.bind();
                shader.apply();
                try {
                    vbo.draw();
                } finally {
                    shader.clear();
                    VertexBuffer.unbind();
                }

                // Blit fogged color buffer back to mainTarget with GL_SCISSOR_TEST safely guarded
                boolean scissorWasEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
                if (scissorWasEnabled) {
                    GL11.glDisable(GL11.GL_SCISSOR_TEST);
                }
                try {
                    GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, mainTarget.frameBufferId);
                    GlStateManager._glBlitFrameBuffer(
                            0, 0, width, height,
                            0, 0, width, height,
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_NEAREST
                    );
                } finally {
                    if (scissorWasEnabled) {
                        GL11.glEnable(GL11.GL_SCISSOR_TEST);
                    }
                }
            } finally {
                mainTarget.bindWrite(false);
                RenderSystem.activeTexture(GL13.GL_TEXTURE0);
                RenderSystem.colorMask(true, true, true, true);
                RenderSystem.depthMask(true);
                RenderSystem.enableDepthTest();
                RenderSystem.enableCull();
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
        } finally {
            opaqueDepthCapturedThisFrame = false;
            // Always restore real terrain fog distances for translucent particles, clouds, weather, and hand
            FogControlManager.restoreSuppressedTerrainFog();
        }
    }

    private static void captureOpaqueDepthSnapshot(RenderLevelStageEvent event) {
        opaqueDepthCapturedThisFrame = false;

        FogControlManager.MutableTerrainFogSnapshot snapshot = FogControlManager.getTerrainFogSnapshot();
        if (!snapshot.postPassActive || !snapshot.terrainFogSuppressed || !isShaderReady()) {
            return;
        }
        FogControlSettings settings = FogControlManager.getSettings();
        if (!settings.isDistantWaterOpacityActive()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || level.dimension() != Level.OVERWORLD) {
            return;
        }

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float smoothedSkyLight = sampleSmoothedSkyLight(event.getCamera(), level, partialTick);
        if (ScreenSpaceHorizonFogMath.caveSkyExposure(smoothedSkyLight) <= 0.001F) {
            return;
        }

        RenderTarget mainTarget = minecraft.getMainRenderTarget();
        int depthTexId = mainTarget.getDepthTextureId();
        int width = mainTarget.width;
        int height = mainTarget.height;
        if (depthTexId <= 0 || width <= 0 || height <= 0) {
            return;
        }

        if (!ensureOpaqueDepthTarget(mainTarget, depthTexId, width, height)) {
            return;
        }

        boolean scissorWasEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (scissorWasEnabled) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, opaqueDepthFbo);
            GlStateManager._glBlitFrameBuffer(
                    0, 0, width, height,
                    0, 0, width, height,
                    GL11.GL_DEPTH_BUFFER_BIT,
                    GL11.GL_NEAREST
            );
            opaqueDepthCapturedThisFrame = true;
        } finally {
            if (scissorWasEnabled) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            }
            mainTarget.bindWrite(false);
        }
    }

    private static boolean loggedOpaqueDepthFailure;

    private static boolean ensureOpaqueDepthTarget(RenderTarget mainTarget, int mainDepthTexId, int width, int height) {
        int targetInternalFormat = queryDepthInternalFormat(mainTarget, mainDepthTexId);
        if (opaqueDepthFbo > 0
                && opaqueDepthTexId > 0
                && opaqueDepthWidth == width
                && opaqueDepthHeight == height
                && opaqueDepthInternalFormat == targetInternalFormat) {
            return true;
        }

        destroyOpaqueDepthTarget();

        int format;
        int type;
        int attachment;
        if (targetInternalFormat == GL30.GL_DEPTH24_STENCIL8) {
            format = GL30.GL_DEPTH_STENCIL;
            type = GL30.GL_UNSIGNED_INT_24_8;
            attachment = GL30.GL_DEPTH_STENCIL_ATTACHMENT;
        } else if (targetInternalFormat == GL30.GL_DEPTH32F_STENCIL8) {
            format = GL30.GL_DEPTH_STENCIL;
            type = GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV;
            attachment = GL30.GL_DEPTH_STENCIL_ATTACHMENT;
        } else if (targetInternalFormat == GL30.GL_DEPTH_COMPONENT32F) {
            format = GL11.GL_DEPTH_COMPONENT;
            type = GL11.GL_FLOAT;
            attachment = GL30.GL_DEPTH_ATTACHMENT;
        } else if (targetInternalFormat == GL14.GL_DEPTH_COMPONENT16) {
            format = GL11.GL_DEPTH_COMPONENT;
            type = GL11.GL_UNSIGNED_SHORT;
            attachment = GL30.GL_DEPTH_ATTACHMENT;
        } else {
            format = GL11.GL_DEPTH_COMPONENT;
            type = GL11.GL_UNSIGNED_INT;
            attachment = GL30.GL_DEPTH_ATTACHMENT;
        }

        int texId = GlStateManager._genTexture();
        int fbo = GlStateManager.glGenFramebuffers();
        if (texId <= 0 || fbo <= 0) {
            if (texId > 0) {
                GlStateManager._deleteTexture(texId);
            }
            if (fbo > 0) {
                GlStateManager._glDeleteFramebuffers(fbo);
            }
            return false;
        }

        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, targetInternalFormat, width, height, 0, format, type, (ByteBuffer) null);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);

        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, attachment, GL11.GL_TEXTURE_2D, texId, 0);
        GL11.glDrawBuffer(GL11.GL_NONE);
        GL11.glReadBuffer(GL11.GL_NONE);
        int status = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        mainTarget.bindWrite(false);

        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            if (!loggedOpaqueDepthFailure) {
                loggedOpaqueDepthFailure = true;
                Encantation.LOGGER.warn(
                        "Failed to create distant-water opaque depth FBO (status=0x{}, format=0x{}, {}x{})",
                        Integer.toHexString(status),
                        Integer.toHexString(targetInternalFormat),
                        width,
                        height
                );
            }
            GlStateManager._glDeleteFramebuffers(fbo);
            GlStateManager._deleteTexture(texId);
            return false;
        }

        opaqueDepthFbo = fbo;
        opaqueDepthTexId = texId;
        opaqueDepthWidth = width;
        opaqueDepthHeight = height;
        opaqueDepthInternalFormat = targetInternalFormat;
        return true;
    }

    private static int queryDepthInternalFormat(RenderTarget mainTarget, int mainDepthTexId) {
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainDepthTexId);
        int queried = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);

        if (queried == GL30.GL_DEPTH24_STENCIL8
                || queried == GL30.GL_DEPTH32F_STENCIL8
                || queried == GL30.GL_DEPTH_COMPONENT32F
                || queried == GL14.GL_DEPTH_COMPONENT32
                || queried == GL14.GL_DEPTH_COMPONENT24
                || queried == GL14.GL_DEPTH_COMPONENT16
                || queried == GL11.GL_DEPTH_COMPONENT) {
            return queried;
        }
        return mainTarget.isStencilEnabled() ? GL30.GL_DEPTH24_STENCIL8 : GL14.GL_DEPTH_COMPONENT24;
    }

    private static void destroyOpaqueDepthTarget() {
        if (opaqueDepthFbo > 0) {
            GlStateManager._glDeleteFramebuffers(opaqueDepthFbo);
            opaqueDepthFbo = 0;
        }
        if (opaqueDepthTexId > 0) {
            GlStateManager._deleteTexture(opaqueDepthTexId);
            opaqueDepthTexId = 0;
        }
        opaqueDepthWidth = 0;
        opaqueDepthHeight = 0;
        opaqueDepthInternalFormat = 0;
        opaqueDepthCapturedThisFrame = false;
    }

    private static void computeDeepWaterBodyColor(
            Camera camera,
            ClientLevel level,
            float partialTick,
            FogControlManager.MutableTerrainFogSnapshot snapshot,
            float[] outRgb
    ) {
        resetIfDimensionChanged(level);
        if (!hasTrackedWaterTint) {
            updateTrackedWaterTint(level, camera.getPosition(), true);
        }
        float clampedPartial = Mth.clamp(partialTick, 0.0F, 1.0F);
        float biomeR = Mth.lerp(clampedPartial, prevWaterTintR, trackedWaterTintR);
        float biomeG = Mth.lerp(clampedPartial, prevWaterTintG, trackedWaterTintG);
        float biomeB = Mth.lerp(clampedPartial, prevWaterTintB, trackedWaterTintB);

        float bloodMoonIntensity = (float) snapshot.bloodMoon;
        float skyDarken = level.getSkyDarken(clampedPartial);
        float nightScale = MoonPhaseLightHelper.getClientNightScale(level, clampedPartial, bloodMoonIntensity);

        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                biomeR,
                biomeG,
                biomeB,
                skyDarken,
                nightScale,
                (float) snapshot.rain,
                (float) snapshot.cloudy,
                bloodMoonIntensity,
                snapshot.nightVisionScale,
                snapshot.voidScale,
                snapshot.bossColorModifier,
                outRgb
        );
    }

    private static void uploadUniforms(
            ShaderUniforms u,
            FogControlManager.MutableTerrainFogSnapshot snap,
            TwilightHorizonMath.MutableTwilightState tw,
            ScreenSpaceHorizonFogMath.MutablePostPassParams params,
            boolean skyAtmosphereActive,
            FogControlSettings settings,
            boolean waterOpacityActive
    ) {
        if (u.invProjMat != null) {
            u.invProjMat.set(INV_PROJ_SCRATCH);
        }
        if (u.invViewRotMat != null) {
            u.invViewRotMat.set(INV_VIEW_ROT_SCRATCH);
        }
        if (u.horizonFogStart != null) {
            u.horizonFogStart.set(POST_PASS_FOG_RANGE_SCRATCH[0]);
        }
        if (u.horizonFogEnd != null) {
            u.horizonFogEnd.set(POST_PASS_FOG_RANGE_SCRATCH[1]);
        }
        if (u.horizonFogShape != null) {
            u.horizonFogShape.set(snap.fogShape == FogShapeMode.CYLINDER ? 1 : 0);
        }
        if (u.baseFogColor != null) {
            u.baseFogColor.set(snap.baseFogR, snap.baseFogG, snap.baseFogB);
        }
        if (u.baseSkyColor != null) {
            if (skyAtmosphereActive && snap.hasBaseSkyColor) {
                u.baseSkyColor.set(snap.baseSkyR, snap.baseSkyG, snap.baseSkyB);
            } else {
                u.baseSkyColor.set(snap.baseFogR, snap.baseFogG, snap.baseFogB);
            }
        }
        if (u.horizonLift != null) {
            u.horizonLift.set(skyAtmosphereActive ? snap.horizonLift : 0.0F);
        }
        if (u.directionalWeight != null) {
            u.directionalWeight.set(params.directionalWeight);
        }
        if (u.morningMistParams != null) {
            u.morningMistParams.set(params.morningMistDiffusion, params.stormHazeDiffusion, 0.0F, 0.0F);
        }
        if (u.sunDir != null) {
            u.sunDir.set(tw.sunDirX, tw.sunDirY, tw.sunDirZ);
        }
        if (u.horizonColor != null) {
            u.horizonColor.set(tw.horizonR, tw.horizonG, tw.horizonB);
        }
        if (u.midSkyColor != null) {
            u.midSkyColor.set(tw.midSkyR, tw.midSkyG, tw.midSkyB);
        }
        if (u.zenithColor != null) {
            u.zenithColor.set(tw.zenithR, tw.zenithG, tw.zenithB);
        }
        if (u.antiSolarShadowColor != null) {
            u.antiSolarShadowColor.set(tw.antiSolarShadowR, tw.antiSolarShadowG, tw.antiSolarShadowB);
        }
        if (u.antiSolarBeltColor != null) {
            u.antiSolarBeltColor.set(tw.antiSolarBeltR, tw.antiSolarBeltG, tw.antiSolarBeltB);
        }
        if (u.mieHaloColor != null) {
            u.mieHaloColor.set(tw.mieHaloR, tw.mieHaloG, tw.mieHaloB);
        }
        if (u.twilightWeights != null) {
            u.twilightWeights.set(tw.envelope, tw.solarGlow, tw.afterglowWeight, tw.antiSolarStrength);
        }
        if (u.scatteringParams != null) {
            u.scatteringParams.set(tw.mieStrength, tw.mieTightness, tw.overcastDamping, tw.dramaIntensity);
        }
        if (u.sunVisibility != null) {
            u.sunVisibility.set(tw.sunVisibility);
        }
        if (u.waterOpacityParams != null) {
            u.waterOpacityParams.set(
                    (float) settings.distantWaterFresnelStrength(),
                    waterOpacityActive ? params.caveExposure : 0.0F
            );
        }
        if (u.deepWaterBodyColor != null) {
            u.deepWaterBodyColor.set(
                    WATER_BODY_RGB_SCRATCH[0],
                    WATER_BODY_RGB_SCRATCH[1],
                    WATER_BODY_RGB_SCRATCH[2]
            );
        }
    }

    private static float sampleSmoothedSkyLight(Camera camera, ClientLevel level, float partialTick) {
        resetIfDimensionChanged(level);
        if (!hasTrackedSkyLight) {
            updateTrackedSkyLight(level, camera.getPosition(), true);
        }
        float clampedPartial = Mth.clamp(partialTick, 0.0F, 1.0F);
        return (float) Mth.lerp(clampedPartial, prevSkyLight, trackedSkyLight);
    }

    private static void resetIfDimensionChanged(ClientLevel level) {
        ResourceKey<Level> dimension = level.dimension();
        if (level != lastTrackedLevel || dimension != lastTrackedDimension) {
            reset();
            lastTrackedLevel = level;
            lastTrackedDimension = dimension;
        }
    }

    private static void updateTrackedWaterTint(ClientLevel level, Vec3 camPos, boolean immediateSeed) {
        SAMPLE_POS.set(Mth.floor(camPos.x), level.getSeaLevel(), Mth.floor(camPos.z));
        int packedRgb = level.getBlockTint(SAMPLE_POS, BiomeColors.WATER_COLOR_RESOLVER);
        float rawR = ((packedRgb >> 16) & 0xFF) / 255.0F;
        float rawG = ((packedRgb >> 8) & 0xFF) / 255.0F;
        float rawB = (packedRgb & 0xFF) / 255.0F;

        if (!hasTrackedWaterTint || immediateSeed) {
            prevWaterTintR = rawR;
            prevWaterTintG = rawG;
            prevWaterTintB = rawB;
            trackedWaterTintR = rawR;
            trackedWaterTintG = rawG;
            trackedWaterTintB = rawB;
            hasTrackedWaterTint = true;
        } else {
            prevWaterTintR = trackedWaterTintR;
            prevWaterTintG = trackedWaterTintG;
            prevWaterTintB = trackedWaterTintB;
            trackedWaterTintR += (float) ((rawR - trackedWaterTintR) * WATER_TINT_SMOOTH_ALPHA);
            trackedWaterTintG += (float) ((rawG - trackedWaterTintG) * WATER_TINT_SMOOTH_ALPHA);
            trackedWaterTintB += (float) ((rawB - trackedWaterTintB) * WATER_TINT_SMOOTH_ALPHA);
        }
    }

    private static void updateTrackedSkyLight(ClientLevel level, Vec3 camPos, boolean immediateSeed) {
        double sx = camPos.x - 0.5D;
        double sy = camPos.y - 0.5D;
        double sz = camPos.z - 0.5D;

        int x0 = Mth.floor(sx);
        int y0 = Mth.floor(sy);
        int z0 = Mth.floor(sz);

        double fx = sx - x0;
        double fy = sy - y0;
        double fz = sz - z0;

        int maxLight = level.getMaxLightLevel();
        double skySum = 0.0D;
        double weightSum = 0.0D;

        for (int dx = 0; dx <= 1; dx++) {
            double wx = dx == 0 ? (1.0D - fx) : fx;
            int px = x0 + dx;
            for (int dy = 0; dy <= 1; dy++) {
                double wxy = wx * (dy == 0 ? (1.0D - fy) : fy);
                int py = y0 + dy;
                for (int dz = 0; dz <= 1; dz++) {
                    double w = wxy * (dz == 0 ? (1.0D - fz) : fz);
                    if (w <= 0.0D) {
                        continue;
                    }
                    SAMPLE_POS.set(px, py, z0 + dz);
                    BlockState state = level.getBlockState(SAMPLE_POS);
                    if (state.getLightBlock(level, SAMPLE_POS) >= maxLight) {
                        continue;
                    }
                    skySum += w * level.getBrightness(LightLayer.SKY, SAMPLE_POS);
                    weightSum += w;
                }
            }
        }

        double rawSky;
        if (weightSum > 1.0E-6D) {
            rawSky = skySum / weightSum;
        } else {
            SAMPLE_POS.set(Mth.floor(camPos.x), Mth.floor(camPos.y), Mth.floor(camPos.z));
            rawSky = level.getBrightness(LightLayer.SKY, SAMPLE_POS);
        }

        if (!hasTrackedSkyLight || immediateSeed) {
            prevSkyLight = rawSky;
            trackedSkyLight = rawSky;
            hasTrackedSkyLight = true;
        } else {
            prevSkyLight = trackedSkyLight;
            trackedSkyLight = trackedSkyLight + (rawSky - trackedSkyLight) * SKY_LIGHT_SMOOTH_ALPHA;
        }
    }

    private static TextureTarget ensureScratchTarget(int width, int height) {
        if (scratchTarget == null) {
            scratchTarget = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        } else if (scratchTarget.width != width || scratchTarget.height != height) {
            scratchTarget.resize(width, height, Minecraft.ON_OSX);
        }
        return scratchTarget;
    }

    @Nullable
    private static VertexBuffer ensureFullscreenVbo() {
        if (fullscreenVbo != null) {
            return fullscreenVbo;
        }
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        builder.addVertex(-1.0F, -1.0F, 0.0F);
        builder.addVertex(3.0F, -1.0F, 0.0F);
        builder.addVertex(-1.0F, 3.0F, 0.0F);
        MeshData mesh = builder.build();
        if (mesh == null) {
            return null;
        }
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        fullscreenVbo = buffer;
        return buffer;
    }

    private static boolean isFiniteMatrix(Matrix4f m) {
        return Float.isFinite(m.m00()) && Float.isFinite(m.m11())
                && Float.isFinite(m.m22()) && Float.isFinite(m.m33())
                && Float.isFinite(m.m32()) && Float.isFinite(m.m23());
    }

    public static void closeResources() {
        destroyOpaqueDepthTarget();
        if (scratchTarget != null) {
            scratchTarget.destroyBuffers();
            scratchTarget = null;
        }
        if (fullscreenVbo != null) {
            fullscreenVbo.close();
            fullscreenVbo = null;
        }
        reset();
    }

    private static final class ShaderUniforms {
        @Nullable final Uniform invProjMat;
        @Nullable final Uniform invViewRotMat;
        @Nullable final Uniform horizonFogStart;
        @Nullable final Uniform horizonFogEnd;
        @Nullable final Uniform horizonFogShape;
        @Nullable final Uniform baseFogColor;
        @Nullable final Uniform baseSkyColor;
        @Nullable final Uniform horizonLift;
        @Nullable final Uniform directionalWeight;
        @Nullable final Uniform morningMistParams;
        @Nullable final Uniform sunDir;
        @Nullable final Uniform horizonColor;
        @Nullable final Uniform midSkyColor;
        @Nullable final Uniform zenithColor;
        @Nullable final Uniform antiSolarShadowColor;
        @Nullable final Uniform antiSolarBeltColor;
        @Nullable final Uniform mieHaloColor;
        @Nullable final Uniform twilightWeights;
        @Nullable final Uniform scatteringParams;
        @Nullable final Uniform sunVisibility;
        @Nullable final Uniform waterOpacityParams;
        @Nullable final Uniform deepWaterBodyColor;

        private ShaderUniforms(ShaderInstance shader) {
            this.invProjMat = shader.getUniform("InvProjMat");
            this.invViewRotMat = shader.getUniform("InvViewRotMat");
            this.horizonFogStart = shader.getUniform("HorizonFogStart");
            this.horizonFogEnd = shader.getUniform("HorizonFogEnd");
            this.horizonFogShape = shader.getUniform("HorizonFogShape");
            this.baseFogColor = shader.getUniform("BaseFogColor");
            this.baseSkyColor = shader.getUniform("BaseSkyColor");
            this.horizonLift = shader.getUniform("HorizonLift");
            this.directionalWeight = shader.getUniform("DirectionalWeight");
            this.morningMistParams = shader.getUniform("MorningMistParams");
            this.sunDir = shader.getUniform("SunDir");
            this.horizonColor = shader.getUniform("HorizonColor");
            this.midSkyColor = shader.getUniform("MidSkyColor");
            this.zenithColor = shader.getUniform("ZenithColor");
            this.antiSolarShadowColor = shader.getUniform("AntiSolarShadowColor");
            this.antiSolarBeltColor = shader.getUniform("AntiSolarBeltColor");
            this.mieHaloColor = shader.getUniform("MieHaloColor");
            this.twilightWeights = shader.getUniform("TwilightWeights");
            this.scatteringParams = shader.getUniform("ScatteringParams");
            this.sunVisibility = shader.getUniform("SunVisibility");
            this.waterOpacityParams = shader.getUniform("WaterOpacityParams");
            this.deepWaterBodyColor = shader.getUniform("DeepWaterBodyColor");
        }
    }
}
