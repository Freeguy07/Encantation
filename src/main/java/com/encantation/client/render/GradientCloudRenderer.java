package com.encantation.client.render;

import com.encantation.Encantation;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.weather.CloudNoiseGenerator;
import com.encantation.weather.CloudNoiseSettings;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * Renders blocky 12x12-cell clouds from either infinite procedural 3D noise or {@code clouds.png},
 * supporting both 13-block volumetric gradient clouds and 4-block vanilla-style blocky clouds,
 * with smooth per-cell shrink/inflate and fade transitions when cloud occupancy changes.
 */
public final class GradientCloudRenderer implements ResourceManagerReloadListener {
    public static final GradientCloudRenderer INSTANCE = new GradientCloudRenderer();
    public static final ResourceLocation SHADER_LOCATION =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "gradient_clouds");
    private static final ResourceLocation CLOUDS_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/environment/clouds.png");
    private static final int WHITE_ARGB = FastColor.ARGB32.color(255, 255, 255, 255);
    private static final float MAX_ANIMATION_DT_SECONDS = 0.05F;

    @Nullable
    private static ShaderInstance shaderInstance;
    @Nullable
    private static ShaderUniforms shaderUniforms;

    private volatile boolean patternDirty = true;
    @Nullable
    private CloudPattern pattern;

    private long lastFrameNanos;
    private final float[] sunColorScratch = new float[3];
    private final float[] moonColorScratch = new float[3];
    private final TwilightHorizonMath.MutableTwilightState twilightStateScratch =
            new TwilightHorizonMath.MutableTwilightState();
    private final CloudLayer primaryLayer = new CloudLayer(1.0F, 1.0F, false, 0, 0);
    private final CloudLayer highLayer = new CloudLayer(
            GradientCloudMath.HIGH_CLOUD_SPEED_MULTIPLIER,
            GradientCloudMath.HIGH_CLOUD_ALPHA_MULTIPLIER,
            true,
            GradientCloudMath.HIGH_CLOUD_TEXTURE_CELL_OFFSET,
            GradientCloudMath.HIGH_CLOUD_TEXTURE_CELL_OFFSET
    );

    private GradientCloudRenderer() {
    }

    public static void setShader(@Nullable ShaderInstance shader) {
        shaderInstance = shader;
        shaderUniforms = shader != null ? new ShaderUniforms(shader) : null;
    }

    public static void markMeshDirty() {
        INSTANCE.primaryLayer.markMeshDirty();
        INSTANCE.highLayer.markMeshDirty();
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        this.patternDirty = true;
        this.primaryLayer.onReload();
        this.highLayer.onReload();
    }

    public static void closeBuffer() {
        INSTANCE.releaseBuffer();
    }

    private void releaseBuffer() {
        this.lastFrameNanos = 0L;
        this.primaryLayer.releaseBuffers();
        this.highLayer.releaseBuffers();
    }

    /**
     * Renders blocky gradient and/or noise clouds (primary layer plus high-altitude layer at world height limit)
     * if the shader and cloud source are available.
     *
     * @return {@code true} if clouds were handled (including skipped when cloudless), {@code false} to fall back to vanilla.
     */
    public static boolean render(
            ClientLevel level,
            PoseStack poseStack,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            int ticks,
            float partialTick,
            double camX,
            double camY,
            double camZ,
            boolean useGradientStyle,
            boolean useNoiseClouds
    ) {
        return INSTANCE.renderInternal(
                level,
                poseStack,
                frustumMatrix,
                projectionMatrix,
                ticks,
                partialTick,
                camX,
                camY,
                camZ,
                useGradientStyle,
                useNoiseClouds
        );
    }

    private boolean renderInternal(
            ClientLevel level,
            PoseStack poseStack,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            int ticks,
            float partialTick,
            double camX,
            double camY,
            double camZ,
            boolean useGradientStyle,
            boolean useNoiseClouds
    ) {
        ShaderInstance shader = shaderInstance;
        ShaderUniforms uniforms = shaderUniforms;
        if (shader == null || uniforms == null) {
            return false;
        }

        float cloudHeight = level.effects().getCloudHeight();
        if (Float.isNaN(cloudHeight)) {
            return true;
        }

        float caveSkyVisibility = Mth.clamp(CaveSkyOcclusionTracker.sampleSkyVisibility(level, partialTick), 0.0F, 1.0F);
        if (CaveSkyOcclusionMath.isSkyFullyHidden(caveSkyVisibility)) {
            return true;
        }

        Minecraft minecraft = Minecraft.getInstance();
        CloudStatus cloudsType = minecraft.options.getCloudsType();
        if (cloudsType == CloudStatus.OFF) {
            this.lastFrameNanos = 0L;
            this.primaryLayer.onHidden();
            this.highLayer.onHidden();
            return true;
        }

        boolean fancy = cloudsType == CloudStatus.FANCY;
        float thickness = useGradientStyle ? GradientCloudMath.CLOUD_THICKNESS : GradientCloudMath.VANILLA_CLOUD_THICKNESS;
        float highCloudHeight = (float) level.getMaxBuildHeight();
        boolean renderHighLayer = GradientCloudMath.shouldRenderHighLayer(cloudHeight, highCloudHeight);

        Camera camera = minecraft.gameRenderer.getMainCamera();
        FogType fluidInCamera = camera != null ? camera.getFluidInCamera() : FogType.NONE;
        boolean opaqueMedium = fluidInCamera == FogType.LAVA || fluidInCamera == FogType.POWDER_SNOW;
        boolean mediumFogActive = fluidInCamera != FogType.NONE || hasObscuringFogEffect(camera);
        float mediumFogStart = 0.0F;
        float mediumFogEnd = 1.0F;
        float mediumFogShape = 0.0F;
        boolean renderPrimaryLayer = true;

        if (mediumFogActive) {
            mediumFogStart = RenderSystem.getShaderFogStart();
            mediumFogEnd = RenderSystem.getShaderFogEnd();
            mediumFogShape = (float) RenderSystem.getShaderFogShape().getIndex();
            double layerTopOffset = (fancy ? (double) thickness : 0.0D) + 0.33D;
            if (GradientCloudMath.shouldCullCloudLayerInMediumFog(
                    camY, cloudHeight, (double) cloudHeight + layerTopOffset, mediumFogEnd, opaqueMedium)) {
                renderPrimaryLayer = false;
            }
            if (renderHighLayer && GradientCloudMath.shouldCullCloudLayerInMediumFog(
                    camY, highCloudHeight, (double) highCloudHeight + layerTopOffset, mediumFogEnd, opaqueMedium)) {
                renderHighLayer = false;
            }
            if (!renderPrimaryLayer && !renderHighLayer) {
                return true;
            }
        }

        CloudPattern textureGrid = null;
        CloudNoiseSettings noiseSettings = null;
        long noiseVersion = 0L;
        long morphStep = 0L;
        double timeSlice = 0.0D;

        if (useNoiseClouds) {
            noiseSettings = CloudNoiseManager.getEffectiveSettings(level);
            noiseVersion = CloudNoiseManager.getVersion();
            if (noiseSettings.morphSpeed() > 1.0E-5D) {
                morphStep = Math.floorDiv((long) ticks, 2L);
                timeSlice = (double) morphStep * 0.004D * noiseSettings.morphSpeed();
            }
        } else {
            textureGrid = ensurePatternLoaded(minecraft.getResourceManager());
            if (textureGrid == null) {
                return false;
            }
        }

        long nowNanos = System.nanoTime();
        float dtSeconds = 0.0F;
        if (this.lastFrameNanos != 0L && !minecraft.isPaused()) {
            dtSeconds = Math.min((nowNanos - this.lastFrameNanos) * 1.0E-9F, MAX_ANIMATION_DT_SECONDS);
        }
        this.lastFrameNanos = nowNanos;

        int clientRenderDistanceChunks = minecraft.options.renderDistance().get();
        int effectiveRenderDistanceChunks = minecraft.options.getEffectiveRenderDistance();
        float cloudMaxDistance = GradientCloudMath.cloudDistanceBlocks(clientRenderDistanceChunks, effectiveRenderDistanceChunks);
        float cloudFadeStart = GradientCloudMath.cloudFadeStartBlocks(clientRenderDistanceChunks, effectiveRenderDistanceChunks);
        int desiredGridRadius = GradientCloudMath.cloudGridRadiusForRenderDistance(clientRenderDistanceChunks, effectiveRenderDistanceChunks);

        ResourceKey<Level> dimension = level.dimension();
        boolean weatherCloudless = !useNoiseClouds
                && CloudNoiseManager.isWeatherCoverageEnabled()
                && CloudNoiseManager.getEffectiveCoverage(level) <= CloudNoiseSettings.MIN_COVERAGE;

        if (renderPrimaryLayer) {
            this.primaryLayer.update(
                    dimension,
                    cloudsType,
                    fancy,
                    useGradientStyle,
                    useNoiseClouds,
                    weatherCloudless,
                    textureGrid,
                    noiseSettings,
                    noiseVersion,
                    morphStep,
                    timeSlice,
                    ticks,
                    partialTick,
                    camX,
                    camY,
                    camZ,
                    cloudHeight,
                    desiredGridRadius,
                    dtSeconds
            );
        }

        if (renderHighLayer) {
            this.highLayer.update(
                    dimension,
                    cloudsType,
                    fancy,
                    useGradientStyle,
                    useNoiseClouds,
                    weatherCloudless,
                    textureGrid,
                    noiseSettings,
                    noiseVersion,
                    morphStep,
                    timeSlice,
                    ticks,
                    partialTick,
                    camX,
                    camY,
                    camZ,
                    highCloudHeight,
                    desiredGridRadius,
                    dtSeconds
            );
        } else if (!mediumFogActive) {
            this.highLayer.onHidden();
        }

        boolean primaryReady = renderPrimaryLayer && this.primaryLayer.hasGeometry();
        boolean highReady = renderHighLayer && this.highLayer.hasGeometry();
        if (!primaryReady && !highReady) {
            return true;
        }

        Vec3 cloudColor = level.getCloudColor(partialTick);
        float fogBlend = useGradientStyle ? GradientCloudMath.GRADIENT_FOG_BLEND : GradientCloudMath.VANILLA_FOG_BLEND;

        FogRenderer.levelFogColor();

        RenderTarget cloudsTarget = Minecraft.useShaderTransparency()
                ? minecraft.levelRenderer.getCloudsTarget()
                : null;

        poseStack.pushPose();
        poseStack.mulPose(frustumMatrix);

        if (cloudsTarget != null) {
            cloudsTarget.bindWrite(false);
        }

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
        );
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL32.GL_DEPTH_CLAMP);
        float existingAlpha = Mth.clamp(RenderSystem.getShaderColor()[3], 0.0F, 1.0F);
        float cloudAlpha = existingAlpha * caveSkyVisibility;
        RenderSystem.setShaderColor((float) cloudColor.x, (float) cloudColor.y, (float) cloudColor.z, cloudAlpha);

        try {
            if (uniforms.thickness != null) {
                uniforms.thickness.set(thickness);
            }
            if (uniforms.fadeStart != null) {
                uniforms.fadeStart.set(cloudFadeStart);
            }
            if (uniforms.fadeEnd != null) {
                uniforms.fadeEnd.set(cloudMaxDistance);
            }
            if (uniforms.verticalGradientEnabled != null) {
                uniforms.verticalGradientEnabled.set(useGradientStyle && fancy ? 1.0F : 0.0F);
            }
            if (uniforms.fogBlendAmount != null) {
                uniforms.fogBlendAmount.set(fogBlend);
            }

            float timeOfDay = level.getTimeOfDay(partialTick);
            float rainLevel = level.getRainLevel(partialTick);
            boolean hasNormalSky = level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL;
            float bloodMoonIntensity = BloodMoonManager.getClientIntensity(level, partialTick);
            float effectiveMoonBrightness = Mth.lerp(bloodMoonIntensity, level.getMoonBrightness(), 1.0F);
            float sunDirX = GradientCloudMath.sunDirX(timeOfDay);
            float sunDirY = GradientCloudMath.sunDirY(timeOfDay);
            float sunHighlightStrength = GradientCloudMath.sunHighlightStrength(timeOfDay, rainLevel, hasNormalSky);
            float moonHighlightStrength = GradientCloudMath.moonHighlightStrength(
                    timeOfDay,
                    rainLevel,
                    effectiveMoonBrightness,
                    hasNormalSky
            );
            GradientCloudMath.sunHighlightColor(sunDirY, this.sunColorScratch);
            GradientCloudMath.moonHighlightColor(bloodMoonIntensity, this.moonColorScratch);

            boolean twilightActive = TwilightHorizonRenderer.isCloudFogTintEnabled()
                    && TwilightHorizonRenderer.sampleTwilightState(level, partialTick, bloodMoonIntensity, this.twilightStateScratch);
            if (twilightActive) {
                float haloMix = this.twilightStateScratch.envelope * 0.78F;
                this.sunColorScratch[0] = Mth.lerp(haloMix, this.sunColorScratch[0], this.twilightStateScratch.mieHaloR);
                this.sunColorScratch[1] = Mth.lerp(haloMix, this.sunColorScratch[1], this.twilightStateScratch.mieHaloG);
                this.sunColorScratch[2] = Mth.lerp(haloMix, this.sunColorScratch[2], this.twilightStateScratch.mieHaloB);
            }

            if (uniforms.sunDirection != null) {
                uniforms.sunDirection.set(sunDirX, sunDirY, 0.0F);
            }
            if (uniforms.sunHighlightStrength != null) {
                uniforms.sunHighlightStrength.set(sunHighlightStrength);
            }
            if (uniforms.moonHighlightStrength != null) {
                uniforms.moonHighlightStrength.set(moonHighlightStrength);
            }
            if (uniforms.sunHighlightColor != null) {
                uniforms.sunHighlightColor.set(this.sunColorScratch[0], this.sunColorScratch[1], this.sunColorScratch[2]);
            }
            if (uniforms.moonHighlightColor != null) {
                uniforms.moonHighlightColor.set(this.moonColorScratch[0], this.moonColorScratch[1], this.moonColorScratch[2]);
            }
            if (uniforms.twilightStrength != null) {
                uniforms.twilightStrength.set(twilightActive ? this.twilightStateScratch.cloudTwilightStrength : 0.0F);
            }
            if (uniforms.twilightWarmColor != null) {
                uniforms.twilightWarmColor.set(
                        this.twilightStateScratch.cloudWarmR,
                        this.twilightStateScratch.cloudWarmG,
                        this.twilightStateScratch.cloudWarmB
                );
            }
            if (uniforms.twilightCoolColor != null) {
                uniforms.twilightCoolColor.set(
                        this.twilightStateScratch.cloudCoolR,
                        this.twilightStateScratch.cloudCoolG,
                        this.twilightStateScratch.cloudCoolB
                );
            }
            if (uniforms.twilightAmbientColor != null) {
                uniforms.twilightAmbientColor.set(
                        this.twilightStateScratch.cloudAmbientR,
                        this.twilightStateScratch.cloudAmbientG,
                        this.twilightStateScratch.cloudAmbientB
                );
            }
            if (uniforms.twilightBounceColor != null) {
                uniforms.twilightBounceColor.set(
                        this.twilightStateScratch.cloudBounceR,
                        this.twilightStateScratch.cloudBounceG,
                        this.twilightStateScratch.cloudBounceB
                );
            }
            if (uniforms.horizonColor != null) {
                uniforms.horizonColor.set(
                        this.twilightStateScratch.horizonR,
                        this.twilightStateScratch.horizonG,
                        this.twilightStateScratch.horizonB
                );
            }
            if (uniforms.midSkyColor != null) {
                uniforms.midSkyColor.set(
                        this.twilightStateScratch.midSkyR,
                        this.twilightStateScratch.midSkyG,
                        this.twilightStateScratch.midSkyB
                );
            }
            if (uniforms.zenithColor != null) {
                uniforms.zenithColor.set(
                        this.twilightStateScratch.zenithR,
                        this.twilightStateScratch.zenithG,
                        this.twilightStateScratch.zenithB
                );
            }
            if (uniforms.antiSolarShadowColor != null) {
                uniforms.antiSolarShadowColor.set(
                        this.twilightStateScratch.antiSolarShadowR,
                        this.twilightStateScratch.antiSolarShadowG,
                        this.twilightStateScratch.antiSolarShadowB
                );
            }
            if (uniforms.antiSolarBeltColor != null) {
                uniforms.antiSolarBeltColor.set(
                        this.twilightStateScratch.antiSolarBeltR,
                        this.twilightStateScratch.antiSolarBeltG,
                        this.twilightStateScratch.antiSolarBeltB
                );
            }
            if (uniforms.mieHaloColor != null) {
                uniforms.mieHaloColor.set(
                        this.twilightStateScratch.mieHaloR,
                        this.twilightStateScratch.mieHaloG,
                        this.twilightStateScratch.mieHaloB
                );
            }
            if (uniforms.twilightWeights != null) {
                if (twilightActive) {
                    uniforms.twilightWeights.set(
                            this.twilightStateScratch.envelope,
                            this.twilightStateScratch.solarGlow,
                            this.twilightStateScratch.afterglowWeight,
                            this.twilightStateScratch.antiSolarStrength
                    );
                } else {
                    uniforms.twilightWeights.set(0.0F, 0.0F, 0.0F, 0.0F);
                }
            }
            if (uniforms.scatteringParams != null) {
                if (twilightActive) {
                    uniforms.scatteringParams.set(
                            this.twilightStateScratch.mieStrength,
                            this.twilightStateScratch.mieTightness,
                            this.twilightStateScratch.overcastDamping,
                            this.twilightStateScratch.dramaIntensity
                    );
                } else {
                    uniforms.scatteringParams.set(0.0F, 16.0F, 0.0F, 1.0F);
                }
            }
            if (uniforms.sunVisibility != null) {
                uniforms.sunVisibility.set(twilightActive ? this.twilightStateScratch.sunVisibility : 1.0F);
            }
            FogControlManager.MutableTerrainFogSnapshot fogSnapshot = FogControlManager.getTerrainFogSnapshot();
            boolean atmosphereActive = TwilightHorizonRenderer.isEnabled()
                    && TwilightHorizonRenderer.isEligibleOverworld(level)
                    && fogSnapshot.hasBaseSkyColor;
            if (uniforms.baseSkyColor != null) {
                if (atmosphereActive) {
                    uniforms.baseSkyColor.set(fogSnapshot.baseSkyR, fogSnapshot.baseSkyG, fogSnapshot.baseSkyB);
                } else {
                    float[] fogRgb = RenderSystem.getShaderFogColor();
                    uniforms.baseSkyColor.set(fogRgb[0], fogRgb[1], fogRgb[2]);
                }
            }
            if (uniforms.horizonLift != null) {
                uniforms.horizonLift.set(atmosphereActive ? fogSnapshot.horizonLift : 0.0F);
            }
            if (uniforms.atmosphereActive != null) {
                uniforms.atmosphereActive.set(atmosphereActive ? 1.0F : 0.0F);
            }
            if (uniforms.mediumFogParams != null) {
                if (mediumFogActive) {
                    uniforms.mediumFogParams.set(1.0F, mediumFogStart, mediumFogEnd, mediumFogShape);
                } else {
                    uniforms.mediumFogParams.set(0.0F, 0.0F, 1.0F, 0.0F);
                }
            }

            boolean drawHighFirst = GradientCloudMath.drawHighLayerFirst(camY, cloudHeight, highCloudHeight);
            if (drawHighFirst) {
                if (highReady) {
                    this.highLayer.draw(poseStack, projectionMatrix, shader, uniforms.offsetXZ, uniforms.relativeY, fancy, camY, highCloudHeight, thickness);
                }
                if (primaryReady) {
                    this.primaryLayer.draw(poseStack, projectionMatrix, shader, uniforms.offsetXZ, uniforms.relativeY, fancy, camY, cloudHeight, thickness);
                }
            } else {
                if (primaryReady) {
                    this.primaryLayer.draw(poseStack, projectionMatrix, shader, uniforms.offsetXZ, uniforms.relativeY, fancy, camY, cloudHeight, thickness);
                }
                if (highReady) {
                    this.highLayer.draw(poseStack, projectionMatrix, shader, uniforms.offsetXZ, uniforms.relativeY, fancy, camY, highCloudHeight, thickness);
                }
            }
        } finally {
            org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL32.GL_DEPTH_CLAMP);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            if (cloudsTarget != null) {
                minecraft.getMainRenderTarget().bindWrite(false);
            }
            poseStack.popPose();
        }

        return true;
    }

    private static boolean hasObscuringFogEffect(@Nullable Camera camera) {
        if (camera == null) {
            return false;
        }
        Entity entity = camera.getEntity();
        return entity instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
    }

    private static void fillTextureOccupancyGrid(
            CloudPattern textureGrid,
            int centerCellX,
            int centerCellZ,
            int radius,
            int span,
            boolean[] out
    ) {
        int offset = radius + 1;
        for (int lz = 0; lz < span; lz++) {
            int gz = centerCellZ + (lz - offset);
            int rowStart = lz * span;
            for (int lx = 0; lx < span; lx++) {
                int gx = centerCellX + (lx - offset);
                out[rowStart + lx] = textureGrid.isOccupied(gx, gz);
            }
        }
    }

    private static boolean[] shiftTextureOccupancyGrid(
            CloudPattern textureGrid,
            int prevCenterCellX,
            int prevCenterCellZ,
            int centerCellX,
            int centerCellZ,
            int radius,
            int span,
            boolean[] prevGrid,
            boolean[] scratchGrid
    ) {
        int deltaX = centerCellX - prevCenterCellX;
        int deltaZ = centerCellZ - prevCenterCellZ;
        if (deltaX == 0 && deltaZ == 0) {
            return prevGrid;
        }
        if (Math.abs(deltaX) >= span || Math.abs(deltaZ) >= span) {
            fillTextureOccupancyGrid(textureGrid, centerCellX, centerCellZ, radius, span, scratchGrid);
            return scratchGrid;
        }

        int offset = radius + 1;
        int copyWidth = span - Math.abs(deltaX);
        int srcStartX = Math.max(0, deltaX);
        int dstStartX = Math.max(0, -deltaX);

        for (int lz = 0; lz < span; lz++) {
            int srcZ = lz + deltaZ;
            int dstRow = lz * span;
            int gz = centerCellZ + (lz - offset);
            if (srcZ >= 0 && srcZ < span) {
                System.arraycopy(prevGrid, srcZ * span + srcStartX, scratchGrid, dstRow + dstStartX, copyWidth);
                for (int lx = 0; lx < dstStartX; lx++) {
                    scratchGrid[dstRow + lx] = textureGrid.isOccupied(centerCellX + (lx - offset), gz);
                }
                for (int lx = dstStartX + copyWidth; lx < span; lx++) {
                    scratchGrid[dstRow + lx] = textureGrid.isOccupied(centerCellX + (lx - offset), gz);
                }
            } else {
                for (int lx = 0; lx < span; lx++) {
                    scratchGrid[dstRow + lx] = textureGrid.isOccupied(centerCellX + (lx - offset), gz);
                }
            }
        }
        return scratchGrid;
    }

    private static final class ShaderUniforms {
        @Nullable final Uniform offsetXZ;
        @Nullable final Uniform relativeY;
        @Nullable final Uniform thickness;
        @Nullable final Uniform fadeStart;
        @Nullable final Uniform fadeEnd;
        @Nullable final Uniform verticalGradientEnabled;
        @Nullable final Uniform fogBlendAmount;
        @Nullable final Uniform sunDirection;
        @Nullable final Uniform sunHighlightStrength;
        @Nullable final Uniform moonHighlightStrength;
        @Nullable final Uniform sunHighlightColor;
        @Nullable final Uniform moonHighlightColor;
        @Nullable final Uniform twilightStrength;
        @Nullable final Uniform twilightWarmColor;
        @Nullable final Uniform twilightCoolColor;
        @Nullable final Uniform twilightAmbientColor;
        @Nullable final Uniform twilightBounceColor;
        @Nullable final Uniform horizonColor;
        @Nullable final Uniform midSkyColor;
        @Nullable final Uniform zenithColor;
        @Nullable final Uniform antiSolarShadowColor;
        @Nullable final Uniform antiSolarBeltColor;
        @Nullable final Uniform mieHaloColor;
        @Nullable final Uniform twilightWeights;
        @Nullable final Uniform scatteringParams;
        @Nullable final Uniform sunVisibility;
        @Nullable final Uniform baseSkyColor;
        @Nullable final Uniform horizonLift;
        @Nullable final Uniform atmosphereActive;
        @Nullable final Uniform mediumFogParams;

        private ShaderUniforms(ShaderInstance shader) {
            this.offsetXZ = shader.getUniform("CloudOffsetXZ");
            this.relativeY = shader.getUniform("CloudRelativeY");
            this.thickness = shader.getUniform("CloudThickness");
            this.fadeStart = shader.getUniform("CloudFadeStart");
            this.fadeEnd = shader.getUniform("CloudFadeEnd");
            this.verticalGradientEnabled = shader.getUniform("VerticalGradientEnabled");
            this.fogBlendAmount = shader.getUniform("FogBlendAmount");
            this.sunDirection = shader.getUniform("SunDirection");
            this.sunHighlightStrength = shader.getUniform("SunHighlightStrength");
            this.moonHighlightStrength = shader.getUniform("MoonHighlightStrength");
            this.sunHighlightColor = shader.getUniform("SunHighlightColor");
            this.moonHighlightColor = shader.getUniform("MoonHighlightColor");
            this.twilightStrength = shader.getUniform("TwilightStrength");
            this.twilightWarmColor = shader.getUniform("TwilightWarmColor");
            this.twilightCoolColor = shader.getUniform("TwilightCoolColor");
            this.twilightAmbientColor = shader.getUniform("TwilightAmbientColor");
            this.twilightBounceColor = shader.getUniform("TwilightBounceColor");
            this.horizonColor = shader.getUniform("HorizonColor");
            this.midSkyColor = shader.getUniform("MidSkyColor");
            this.zenithColor = shader.getUniform("ZenithColor");
            this.antiSolarShadowColor = shader.getUniform("AntiSolarShadowColor");
            this.antiSolarBeltColor = shader.getUniform("AntiSolarBeltColor");
            this.mieHaloColor = shader.getUniform("MieHaloColor");
            this.twilightWeights = shader.getUniform("TwilightWeights");
            this.scatteringParams = shader.getUniform("ScatteringParams");
            this.sunVisibility = shader.getUniform("SunVisibility");
            this.baseSkyColor = shader.getUniform("BaseSkyColor");
            this.horizonLift = shader.getUniform("HorizonLift");
            this.atmosphereActive = shader.getUniform("AtmosphereActive");
            this.mediumFogParams = shader.getUniform("MediumFogParams");
        }
    }

    @Nullable
    private CloudPattern ensurePatternLoaded(ResourceManager resourceManager) {
        if (!this.patternDirty && this.pattern != null) {
            return this.pattern;
        }
        this.patternDirty = false;
        this.pattern = loadCloudPattern(resourceManager);
        return this.pattern;
    }

    @Nullable
    private static CloudPattern loadCloudPattern(ResourceManager resourceManager) {
        Optional<Resource> resourceOpt = resourceManager.getResource(CLOUDS_TEXTURE);
        if (resourceOpt.isEmpty()) {
            Encantation.LOGGER.warn("Could not find {} for gradient clouds; falling back to vanilla.", CLOUDS_TEXTURE);
            return null;
        }

        try (InputStream stream = resourceOpt.get().open(); NativeImage image = NativeImage.read(stream)) {
            int width = image.getWidth();
            int height = image.getHeight();
            boolean[] occupied = new boolean[width * height];
            int[] rgb = new int[width * height];

            for (int z = 0; z < height; z++) {
                for (int x = 0; x < width; x++) {
                    int abgr = image.getPixelRGBA(x, z);
                    int alpha = FastColor.ABGR32.alpha(abgr);
                    if (alpha >= GradientCloudMath.CLOUD_OCCUPANCY_ALPHA_THRESHOLD) {
                        int idx = z * width + x;
                        occupied[idx] = true;
                        int r = FastColor.ABGR32.red(abgr);
                        int g = FastColor.ABGR32.green(abgr);
                        int b = FastColor.ABGR32.blue(abgr);
                        rgb[idx] = FastColor.ARGB32.color(255, r, g, b);
                    }
                }
            }

            return new CloudPattern(width, height, occupied, rgb);
        } catch (IOException | RuntimeException ex) {
            Encantation.LOGGER.warn("Failed to load {} for gradient clouds; falling back to vanilla.", CLOUDS_TEXTURE, ex);
            return null;
        }
    }

    private static final class CloudLayer {
        private final float speedMultiplier;
        private final float alphaMultiplier;
        private final boolean highLayer;
        private final int textureCellOffsetX;
        private final int textureCellOffsetZ;

        private int activeGridRadius = GradientCloudMath.CLOUD_GRID_RADIUS;
        private int activeOccupancySpan = GradientCloudMath.CLOUD_GRID_RADIUS * 2 + 3;
        private boolean[] targetOccupancy = new boolean[this.activeOccupancySpan * this.activeOccupancySpan];
        private boolean[] scratchOccupancy = new boolean[this.activeOccupancySpan * this.activeOccupancySpan];
        private boolean hasValidOccupancy;
        private CloudCellAnimator cellAnimator = new CloudCellAnimator(this.activeGridRadius);

        @Nullable
        private VertexBuffer cloudBuffer;
        private boolean hasSteadyMesh;
        @Nullable
        private VertexBuffer animatingCloudBuffer;
        private boolean hasAnimatingMesh;
        private int[] animatingOrderScratch = new int[0];

        @Nullable
        private ResourceKey<Level> prevDimension;
        private int prevCellX = Integer.MIN_VALUE;
        private int prevCellZ = Integer.MIN_VALUE;
        @Nullable
        private CloudStatus prevCloudsType;
        private boolean prevGradientStyle;
        private boolean prevNoiseMode;
        private boolean prevWeatherCloudless;
        private long prevNoiseVersion = Long.MIN_VALUE;
        private long prevMorphStep = Long.MIN_VALUE;
        private double prevEffectiveCoverage = Double.NaN;
        private volatile boolean meshDirty = true;

        @Nullable
        private CloudNoiseSettings cachedHighSourceSettings;
        private double cachedHighCoverage = Double.NaN;
        @Nullable
        private CloudNoiseSettings cachedHighLayerSettings;

        private float offsetX;
        private float offsetZ;
        private float cloudRelativeY;

        private CloudLayer(
                float speedMultiplier,
                float alphaMultiplier,
                boolean highLayer,
                int textureCellOffsetX,
                int textureCellOffsetZ
        ) {
            this.speedMultiplier = speedMultiplier;
            this.alphaMultiplier = alphaMultiplier;
            this.highLayer = highLayer;
            this.textureCellOffsetX = textureCellOffsetX;
            this.textureCellOffsetZ = textureCellOffsetZ;
        }

        private CloudNoiseSettings resolveLayerNoiseSettings(CloudNoiseSettings baseSettings, double effectiveCoverage) {
            if (!this.highLayer) {
                return baseSettings;
            }
            if (this.cachedHighLayerSettings != null
                    && this.cachedHighSourceSettings == baseSettings
                    && Math.abs(this.cachedHighCoverage - effectiveCoverage) <= 1.0E-6D) {
                return this.cachedHighLayerSettings;
            }
            CloudNoiseSettings derived = baseSettings
                    .withSeed(GradientCloudMath.highCloudSeed(baseSettings.seed()))
                    .withCoverage(effectiveCoverage);
            this.cachedHighSourceSettings = baseSettings;
            this.cachedHighCoverage = effectiveCoverage;
            this.cachedHighLayerSettings = derived;
            return derived;
        }

        private void markMeshDirty() {
            this.meshDirty = true;
        }

        private void onReload() {
            this.meshDirty = true;
            this.hasValidOccupancy = false;
            this.cellAnimator.reset();
        }

        private void onHidden() {
            if (!this.hasValidOccupancy && !this.hasSteadyMesh && !this.hasAnimatingMesh && this.meshDirty) {
                return;
            }
            this.cellAnimator.reset();
            this.hasSteadyMesh = false;
            this.hasAnimatingMesh = false;
            this.hasValidOccupancy = false;
            this.meshDirty = true;
        }

        private boolean hasGeometry() {
            return this.hasSteadyMesh || this.hasAnimatingMesh;
        }

        private void releaseBuffers() {
            if (this.cloudBuffer != null) {
                this.cloudBuffer.close();
                this.cloudBuffer = null;
            }
            this.hasSteadyMesh = false;
            if (this.animatingCloudBuffer != null) {
                this.animatingCloudBuffer.close();
                this.animatingCloudBuffer = null;
            }
            this.hasAnimatingMesh = false;
            this.hasValidOccupancy = false;
            this.prevDimension = null;
            this.prevEffectiveCoverage = Double.NaN;
            this.prevWeatherCloudless = false;
            this.cachedHighSourceSettings = null;
            this.cachedHighCoverage = Double.NaN;
            this.cachedHighLayerSettings = null;
            this.cellAnimator.reset();
            this.meshDirty = true;
        }

        private void update(
                ResourceKey<Level> dimension,
                CloudStatus cloudsType,
                boolean fancy,
                boolean useGradientStyle,
                boolean useNoiseClouds,
                boolean weatherCloudless,
                @Nullable CloudPattern textureGrid,
                @Nullable CloudNoiseSettings noiseSettings,
                long noiseVersion,
                long morphStep,
                double timeSlice,
                int ticks,
                float partialTick,
                double camX,
                double camY,
                double camZ,
                float layerHeight,
                int desiredGridRadius,
                float dtSeconds
        ) {
            double drift = GradientCloudMath.cloudDriftBlocks(ticks, partialTick, this.speedMultiplier);
            double cloudX = (camX + drift) / (double) GradientCloudMath.CLOUD_CELL_SIZE;
            double cloudZ = camZ / (double) GradientCloudMath.CLOUD_CELL_SIZE + 0.33D;
            if (!useNoiseClouds) {
                cloudX -= (double) (Mth.floor(cloudX / 2048.0D) * 2048);
                cloudZ -= (double) (Mth.floor(cloudZ / 2048.0D) * 2048);
            }

            int cellX = Mth.floor(cloudX);
            int cellZ = Mth.floor(cloudZ);
            float fracX = (float) (cloudX - (double) cellX);
            float fracZ = (float) (cloudZ - (double) cellZ);

            this.offsetX = -fracX * GradientCloudMath.CLOUD_CELL_SIZE;
            this.offsetZ = -fracZ * GradientCloudMath.CLOUD_CELL_SIZE;
            this.cloudRelativeY = (float) ((double) layerHeight - camY + 0.33D);

            boolean radiusChanged = ensureGridRadius(desiredGridRadius);
            boolean dimensionChanged = dimension != this.prevDimension;
            boolean cellChanged = cellX != this.prevCellX || cellZ != this.prevCellZ;
            double effectiveCoverage = useNoiseClouds && noiseSettings != null
                    ? (this.highLayer ? GradientCloudMath.highCloudCoverage(noiseSettings.coverage()) : noiseSettings.coverage())
                    : Double.NaN;
            boolean coverageChanged = useNoiseClouds
                    && (Double.isNaN(this.prevEffectiveCoverage)
                    || Math.abs(effectiveCoverage - this.prevEffectiveCoverage) > 1.0E-5D);
            boolean patternSourceChanged = useNoiseClouds != this.prevNoiseMode
                    || weatherCloudless != this.prevWeatherCloudless
                    || (useNoiseClouds && (noiseVersion != this.prevNoiseVersion || morphStep != this.prevMorphStep || coverageChanged));
            boolean targetNeedsSample = this.meshDirty || dimensionChanged || radiusChanged || cellChanged || patternSourceChanged;
            boolean styleChanged = this.meshDirty
                    || dimensionChanged
                    || radiusChanged
                    || cloudsType != this.prevCloudsType
                    || useGradientStyle != this.prevGradientStyle;

            int textureCenterX = cellX + this.textureCellOffsetX;
            int textureCenterZ = cellZ + this.textureCellOffsetZ;

            if (targetNeedsSample) {
                boolean canShiftIncrementally = this.hasValidOccupancy
                        && !this.meshDirty
                        && !dimensionChanged
                        && !radiusChanged
                        && !patternSourceChanged
                        && cellChanged;
                if (useNoiseClouds && noiseSettings != null) {
                    CloudNoiseSettings layerSettings = resolveLayerNoiseSettings(noiseSettings, effectiveCoverage);
                    if (canShiftIncrementally) {
                        boolean[] next = CloudNoiseGenerator.shiftOccupancyGrid(
                                layerSettings,
                                this.prevCellX,
                                this.prevCellZ,
                                cellX,
                                cellZ,
                                this.activeGridRadius,
                                timeSlice,
                                this.targetOccupancy,
                                this.scratchOccupancy
                        );
                        if (next != this.targetOccupancy) {
                            this.scratchOccupancy = this.targetOccupancy;
                            this.targetOccupancy = next;
                        }
                    } else {
                        CloudNoiseGenerator.fillOccupancyGrid(
                                layerSettings,
                                cellX,
                                cellZ,
                                this.activeGridRadius,
                                timeSlice,
                                this.targetOccupancy
                        );
                    }
                    this.hasValidOccupancy = true;
                } else if (weatherCloudless) {
                    java.util.Arrays.fill(this.targetOccupancy, 0, this.activeOccupancySpan * this.activeOccupancySpan, false);
                    this.hasValidOccupancy = true;
                } else if (textureGrid != null) {
                    if (canShiftIncrementally) {
                        boolean[] next = shiftTextureOccupancyGrid(
                                textureGrid,
                                this.prevCellX + this.textureCellOffsetX,
                                this.prevCellZ + this.textureCellOffsetZ,
                                textureCenterX,
                                textureCenterZ,
                                this.activeGridRadius,
                                this.activeOccupancySpan,
                                this.targetOccupancy,
                                this.scratchOccupancy
                        );
                        if (next != this.targetOccupancy) {
                            this.scratchOccupancy = this.targetOccupancy;
                            this.targetOccupancy = next;
                        }
                    } else {
                        fillTextureOccupancyGrid(
                                textureGrid,
                                textureCenterX,
                                textureCenterZ,
                                this.activeGridRadius,
                                this.activeOccupancySpan,
                                this.targetOccupancy
                        );
                    }
                    this.hasValidOccupancy = true;
                }
                this.cellAnimator.syncTarget(cellX, cellZ, this.targetOccupancy, dimensionChanged || radiusChanged);
            }

            boolean animationStepped = this.cellAnimator.step(dtSeconds);
            boolean steadyChanged = this.cellAnimator.consumeSteadySetChanged();

            if (styleChanged || steadyChanged) {
                rebuildSteadyMesh(
                        useNoiseClouds ? null : textureGrid,
                        this.cellAnimator.getSteadyGrid(),
                        textureCenterX,
                        textureCenterZ,
                        fancy,
                        useGradientStyle
                );
            }

            boolean hasRenderableAnimating = this.cellAnimator.hasRenderableAnimatingCells();
            boolean needAnimatingRebuild = hasRenderableAnimating
                    ? (animationStepped || targetNeedsSample || styleChanged)
                    : this.hasAnimatingMesh;
            if (needAnimatingRebuild) {
                rebuildAnimatingMesh(
                        useNoiseClouds ? null : textureGrid,
                        textureCenterX,
                        textureCenterZ,
                        fancy,
                        useGradientStyle
                );
            }

            if (targetNeedsSample || styleChanged) {
                this.prevDimension = dimension;
                this.prevCellX = cellX;
                this.prevCellZ = cellZ;
                this.prevCloudsType = cloudsType;
                this.prevGradientStyle = useGradientStyle;
                this.prevNoiseMode = useNoiseClouds;
                this.prevWeatherCloudless = weatherCloudless;
                this.prevNoiseVersion = noiseVersion;
                this.prevMorphStep = morphStep;
                this.prevEffectiveCoverage = effectiveCoverage;
                this.meshDirty = false;
            }
        }

        private boolean isCenterCellOccupied() {
            int offset = this.activeGridRadius + 1;
            int centerIdx = offset * this.activeOccupancySpan + offset;
            boolean[] steadyGrid = this.cellAnimator.getSteadyGrid();
            if (centerIdx >= 0 && centerIdx < steadyGrid.length && steadyGrid[centerIdx]) {
                return true;
            }
            return centerIdx >= 0
                    && centerIdx < steadyGrid.length
                    && this.cellAnimator.getProgress(centerIdx) > 1.0E-4F;
        }

        private void draw(
                PoseStack poseStack,
                Matrix4f projectionMatrix,
                ShaderInstance shader,
                @Nullable Uniform offsetXZUniform,
                @Nullable Uniform relYUniform,
                boolean fancy,
                double camY,
                float layerHeight,
                float thickness
        ) {
            if (!hasGeometry()) {
                return;
            }

            boolean cullBackFaces = GradientCloudMath.shouldEnableBackFaceCulling(
                    fancy,
                    camY,
                    layerHeight,
                    thickness,
                    isCenterCellOccupied()
            );

            poseStack.pushPose();
            try {
                poseStack.translate(this.offsetX, this.cloudRelativeY, this.offsetZ);
                if (offsetXZUniform != null) {
                    offsetXZUniform.set(this.offsetX, this.offsetZ);
                }
                if (relYUniform != null) {
                    relYUniform.set(this.cloudRelativeY);
                }

                // Depth-tested against terrain with depth writes disabled so soft gradient cloud tops
                // blend smoothly over background clouds without carving sharp rectangular cutouts.
                RenderSystem.colorMask(true, true, true, true);
                RenderSystem.depthMask(false);
                if (cullBackFaces) {
                    RenderSystem.enableCull();
                } else {
                    RenderSystem.disableCull();
                }

                Matrix4f modelViewMatrix = poseStack.last().pose();
                if (this.hasSteadyMesh && this.cloudBuffer != null) {
                    this.cloudBuffer.bind();
                    this.cloudBuffer.drawWithShader(modelViewMatrix, projectionMatrix, shader);
                    VertexBuffer.unbind();
                }

                if (this.hasAnimatingMesh && this.animatingCloudBuffer != null) {
                    this.animatingCloudBuffer.bind();
                    this.animatingCloudBuffer.drawWithShader(modelViewMatrix, projectionMatrix, shader);
                    VertexBuffer.unbind();
                }
            } finally {
                poseStack.popPose();
            }
        }

        private boolean ensureGridRadius(int desiredGridRadius) {
            if (desiredGridRadius == this.activeGridRadius) {
                return false;
            }
            this.activeGridRadius = desiredGridRadius;
            this.activeOccupancySpan = desiredGridRadius * 2 + 3;
            int size = this.activeOccupancySpan * this.activeOccupancySpan;
            this.targetOccupancy = new boolean[size];
            this.scratchOccupancy = new boolean[size];
            this.hasValidOccupancy = false;
            this.cellAnimator = new CloudCellAnimator(desiredGridRadius);
            this.hasAnimatingMesh = false;
            return true;
        }

        private void rebuildSteadyMesh(
                @Nullable CloudPattern textureGrid,
                boolean[] steadyGrid,
                int centerCellX,
                int centerCellZ,
                boolean fancy,
                boolean useGradientStyle
        ) {
            if (!this.cellAnimator.hasSteadyCells()) {
                this.hasSteadyMesh = false;
                return;
            }

            MeshStyle style = MeshStyle.of(useGradientStyle, this.alphaMultiplier);
            float cellSize = GradientCloudMath.CLOUD_CELL_SIZE;
            int radius = this.activeGridRadius;
            int span = this.activeOccupancySpan;
            int offset = radius + 1;
            int maxDistSq = (radius + 2) * (radius + 2);

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            boolean[] emittedAny = new boolean[]{false};

            // Emit cells strictly back-to-front by descending Manhattan ring around camera cell (0, 0)
            // so translucent cloud gradients composite accurately without cross-cloud depth writes.
            GradientCloudMath.visitGridBackToFront(radius, (dx, dz) -> {
                if (dx * dx + dz * dz > maxDistSq) {
                    return;
                }
                int idx = (dz + offset) * span + (dx + offset);
                if (!steadyGrid[idx]) {
                    return;
                }

                int texRgb = sampleTextureRgb(textureGrid, centerCellX + dx, centerCellZ + dz);
                float cellR = FastColor.ARGB32.red(texRgb) / 255.0F;
                float cellG = FastColor.ARGB32.green(texRgb) / 255.0F;
                float cellB = FastColor.ARGB32.blue(texRgb) / 255.0F;

                float x0 = dx * cellSize;
                float x1 = x0 + cellSize;
                float z0 = dz * cellSize;
                float z1 = z0 + cellSize;
                emittedAny[0] = true;

                if (!fancy) {
                    emitQuad(buffer,
                            x0, 0.0F, z0,
                            x1, 0.0F, z0,
                            x1, 0.0F, z1,
                            x0, 0.0F, z1,
                            cellR * style.shadeTop(),
                            cellG * style.shadeTop(),
                            cellB * style.shadeTop(),
                            style.alpha());
                    return;
                }

                // Omit shared internal walls between adjacent occupied cells so multi-cell clouds
                // never double-blend interior faces with depth writes disabled.
                int faceMask = GradientCloudMath.exposedSideFaceMask(steadyGrid, span, idx);
                emitBoxFaces(buffer,
                        x0, 0.0F, z0,
                        x1, style.thickness(), z1,
                        (faceMask & GradientCloudMath.FACE_NORTH) != 0,
                        (faceMask & GradientCloudMath.FACE_SOUTH) != 0,
                        (faceMask & GradientCloudMath.FACE_WEST) != 0,
                        (faceMask & GradientCloudMath.FACE_EAST) != 0,
                        cellR, cellG, cellB, style.alpha(),
                        style.shadeTop(), style.shadeBottom(), style.shadeNorthSouth(), style.shadeWestEast());
            });

            if (!emittedAny[0]) {
                buffer.build();
                this.hasSteadyMesh = false;
                return;
            }
            if (this.cloudBuffer == null) {
                this.cloudBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            }
            this.hasSteadyMesh = uploadMesh(buffer, this.cloudBuffer);
        }

        private void rebuildAnimatingMesh(
                @Nullable CloudPattern textureGrid,
                int centerCellX,
                int centerCellZ,
                boolean fancy,
                boolean useGradientStyle
        ) {
            if (!this.cellAnimator.hasRenderableAnimatingCells()) {
                this.hasAnimatingMesh = false;
                return;
            }

            MeshStyle style = MeshStyle.of(useGradientStyle, this.alphaMultiplier);
            float cellSize = GradientCloudMath.CLOUD_CELL_SIZE;
            int radius = this.activeGridRadius;
            int span = this.activeOccupancySpan;
            int offset = radius + 1;
            int maxDistSq = (radius + 2) * (radius + 2);
            int activeCount = this.cellAnimator.getActiveCount();

            if (this.animatingOrderScratch.length < activeCount) {
                this.animatingOrderScratch = new int[activeCount];
            }

            int renderCount = 0;
            for (int i = 0; i < activeCount; i++) {
                int idx = this.cellAnimator.getActiveIndex(i);
                if (this.cellAnimator.isSteady(idx)) {
                    continue;
                }
                if (this.cellAnimator.getProgress(idx) <= 1.0E-4F) {
                    continue;
                }
                int lz = idx / span;
                int lx = idx - lz * span;
                int dx = lx - offset;
                int dz = lz - offset;
                if (dx < -radius || dx > radius || dz < -radius || dz > radius || dx * dx + dz * dz > maxDistSq) {
                    continue;
                }
                this.animatingOrderScratch[renderCount++] = idx;
            }

            if (renderCount == 0) {
                this.hasAnimatingMesh = false;
                return;
            }

            GradientCloudMath.sortCellIndicesBackToFront(this.animatingOrderScratch, renderCount, span, offset);

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

            for (int i = 0; i < renderCount; i++) {
                int idx = this.animatingOrderScratch[i];
                float progress = this.cellAnimator.getProgress(idx);
                int lz = idx / span;
                int lx = idx - lz * span;
                int dx = lx - offset;
                int dz = lz - offset;

                int texRgb = sampleTextureRgb(textureGrid, centerCellX + dx, centerCellZ + dz);
                float cellR = FastColor.ARGB32.red(texRgb) / 255.0F;
                float cellG = FastColor.ARGB32.green(texRgb) / 255.0F;
                float cellB = FastColor.ARGB32.blue(texRgb) / 255.0F;
                float cellAlpha = style.alpha() * CloudCellAnimator.fadeAlpha(progress);

                float scaleXZ = CloudCellAnimator.horizontalScale(progress);
                float halfXZ = cellSize * 0.5F * scaleXZ;
                float cx = dx * cellSize + cellSize * 0.5F;
                float cz = dz * cellSize + cellSize * 0.5F;
                float x0 = cx - halfXZ;
                float x1 = cx + halfXZ;
                float z0 = cz - halfXZ;
                float z1 = cz + halfXZ;

                if (!fancy) {
                    emitQuad(buffer,
                            x0, 0.0F, z0,
                            x1, 0.0F, z0,
                            x1, 0.0F, z1,
                            x0, 0.0F, z1,
                            cellR * style.shadeTop(),
                            cellG * style.shadeTop(),
                            cellB * style.shadeTop(),
                            cellAlpha);
                    continue;
                }

                float scaleY = CloudCellAnimator.verticalScale(progress);
                float cy = style.thickness() * 0.5F;
                float halfY = cy * scaleY;
                float y0 = cy - halfY;
                float y1 = cy + halfY;

                emitBoxFaces(buffer,
                        x0, y0, z0,
                        x1, y1, z1,
                        true, true, true, true,
                        cellR, cellG, cellB, cellAlpha,
                        style.shadeTop(), style.shadeBottom(), style.shadeNorthSouth(), style.shadeWestEast());
            }

            if (this.animatingCloudBuffer == null) {
                this.animatingCloudBuffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.hasAnimatingMesh = uploadMesh(buffer, this.animatingCloudBuffer);
        }
    }

    private record MeshStyle(
            float thickness,
            float alpha,
            float shadeTop,
            float shadeBottom,
            float shadeNorthSouth,
            float shadeWestEast
    ) {
        private static MeshStyle of(boolean useGradientStyle, float alphaMultiplier) {
            return new MeshStyle(
                    useGradientStyle ? GradientCloudMath.CLOUD_THICKNESS : GradientCloudMath.VANILLA_CLOUD_THICKNESS,
                    (useGradientStyle ? GradientCloudMath.CLOUD_FACE_ALPHA : GradientCloudMath.VANILLA_CLOUD_FACE_ALPHA)
                            * alphaMultiplier,
                    useGradientStyle ? GradientCloudMath.SHADE_TOP : GradientCloudMath.VANILLA_SHADE_TOP,
                    useGradientStyle ? GradientCloudMath.SHADE_BOTTOM : GradientCloudMath.VANILLA_SHADE_BOTTOM,
                    useGradientStyle ? GradientCloudMath.SHADE_NORTH_SOUTH : GradientCloudMath.VANILLA_SHADE_NORTH_SOUTH,
                    useGradientStyle ? GradientCloudMath.SHADE_WEST_EAST : GradientCloudMath.VANILLA_SHADE_WEST_EAST
            );
        }
    }

    private static int sampleTextureRgb(@Nullable CloudPattern textureGrid, int gx, int gz) {
        return textureGrid != null ? textureGrid.getRgbOrWhite(gx, gz) : WHITE_ARGB;
    }

    private static boolean uploadMesh(BufferBuilder buffer, VertexBuffer target) {
        MeshData mesh = buffer.build();
        if (mesh == null) {
            return false;
        }
        target.bind();
        target.upload(mesh);
        VertexBuffer.unbind();
        return true;
    }

    private static void emitBoxFaces(
            BufferBuilder buffer,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            boolean emitNorth, boolean emitSouth, boolean emitWest, boolean emitEast,
            float r, float g, float b, float a,
            float shadeTop, float shadeBottom, float shadeNorthSouth, float shadeWestEast
    ) {
        // Bottom face (outward normal -Y)
        emitQuad(buffer,
                x0, y0, z0,
                x1, y0, z0,
                x1, y0, z1,
                x0, y0, z1,
                r * shadeBottom,
                g * shadeBottom,
                b * shadeBottom,
                a);

        // Top face (outward normal +Y)
        emitQuad(buffer,
                x0, y1, z1,
                x1, y1, z1,
                x1, y1, z0,
                x0, y1, z0,
                r * shadeTop,
                g * shadeTop,
                b * shadeTop,
                a);

        // North face (-Z)
        if (emitNorth) {
            emitQuad(buffer,
                    x1, y0, z0,
                    x0, y0, z0,
                    x0, y1, z0,
                    x1, y1, z0,
                    r * shadeNorthSouth,
                    g * shadeNorthSouth,
                    b * shadeNorthSouth,
                    a);
        }

        // South face (+Z)
        if (emitSouth) {
            emitQuad(buffer,
                    x0, y0, z1,
                    x1, y0, z1,
                    x1, y1, z1,
                    x0, y1, z1,
                    r * shadeNorthSouth,
                    g * shadeNorthSouth,
                    b * shadeNorthSouth,
                    a);
        }

        // West face (-X)
        if (emitWest) {
            emitQuad(buffer,
                    x0, y0, z0,
                    x0, y0, z1,
                    x0, y1, z1,
                    x0, y1, z0,
                    r * shadeWestEast,
                    g * shadeWestEast,
                    b * shadeWestEast,
                    a);
        }

        // East face (+X)
        if (emitEast) {
            emitQuad(buffer,
                    x1, y0, z1,
                    x1, y0, z0,
                    x1, y1, z0,
                    x1, y1, z1,
                    r * shadeWestEast,
                    g * shadeWestEast,
                    b * shadeWestEast,
                    a);
        }
    }

    private static void emitQuad(
            BufferBuilder buffer,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float r, float g, float b, float a
    ) {
        buffer.addVertex(x0, y0, z0).setColor(r, g, b, a);
        buffer.addVertex(x1, y1, z1).setColor(r, g, b, a);
        buffer.addVertex(x2, y2, z2).setColor(r, g, b, a);
        buffer.addVertex(x3, y3, z3).setColor(r, g, b, a);
    }

    private static final class CloudPattern {
        private final int width;
        private final int height;
        private final boolean[] occupied;
        private final int[] rgb;

        private CloudPattern(int width, int height, boolean[] occupied, int[] rgb) {
            this.width = width;
            this.height = height;
            this.occupied = occupied;
            this.rgb = rgb;
        }

        private boolean isOccupied(int gx, int gz) {
            int wx = GradientCloudMath.wrapCellCoord(gx, this.width);
            int wz = GradientCloudMath.wrapCellCoord(gz, this.height);
            return this.occupied[wz * this.width + wx];
        }

        private int getRgbOrWhite(int gx, int gz) {
            int wx = GradientCloudMath.wrapCellCoord(gx, this.width);
            int wz = GradientCloudMath.wrapCellCoord(gz, this.height);
            int idx = wz * this.width + wx;
            return this.occupied[idx] ? this.rgb[idx] : WHITE_ARGB;
        }
    }
}
