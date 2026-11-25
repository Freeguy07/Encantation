package com.encantation.client.render;

import com.encantation.Encantation;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * Renders blocky 12x12-cell clouds from either infinite procedural 3D noise or {@code clouds.png},
 * supporting both 20-block volumetric gradient clouds and 4-block vanilla-style blocky clouds,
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

    private volatile boolean patternDirty = true;
    @Nullable
    private CloudPattern pattern;

    private long lastFrameNanos;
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
    }

    @Nullable
    public static ShaderInstance getShader() {
        return shaderInstance;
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
        if (shader == null) {
            return false;
        }

        float cloudHeight = level.effects().getCloudHeight();
        if (Float.isNaN(cloudHeight)) {
            return true;
        }

        Minecraft minecraft = Minecraft.getInstance();
        CloudStatus cloudsType = minecraft.options.getCloudsType();
        if (cloudsType == CloudStatus.OFF) {
            this.lastFrameNanos = 0L;
            this.primaryLayer.resetAnimation();
            this.highLayer.resetAnimation();
            return true;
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

        Vec3 cloudColor = level.getCloudColor(partialTick);
        ResourceKey<Level> dimension = level.dimension();
        boolean fancy = cloudsType == CloudStatus.FANCY;

        this.primaryLayer.update(
                dimension,
                cloudsType,
                cloudColor,
                fancy,
                useGradientStyle,
                useNoiseClouds,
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

        float highCloudHeight = (float) level.getMaxBuildHeight();
        boolean renderHighLayer = GradientCloudMath.shouldRenderHighLayer(cloudHeight, highCloudHeight);
        if (renderHighLayer) {
            this.highLayer.update(
                    dimension,
                    cloudsType,
                    cloudColor,
                    fancy,
                    useGradientStyle,
                    useNoiseClouds,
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
        } else {
            this.highLayer.resetAnimation();
        }

        boolean primaryReady = this.primaryLayer.hasGeometry();
        boolean highReady = renderHighLayer && this.highLayer.hasGeometry();
        if (!primaryReady && !highReady) {
            return true;
        }

        float thickness = useGradientStyle ? GradientCloudMath.CLOUD_THICKNESS : GradientCloudMath.VANILLA_CLOUD_THICKNESS;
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
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        try {
            Uniform offsetXZUniform = shader.getUniform("CloudOffsetXZ");
            Uniform relYUniform = shader.getUniform("CloudRelativeY");
            Uniform thicknessUniform = shader.getUniform("CloudThickness");
            if (thicknessUniform != null) {
                thicknessUniform.set(thickness);
            }
            Uniform fadeStartUniform = shader.getUniform("CloudFadeStart");
            if (fadeStartUniform != null) {
                fadeStartUniform.set(cloudFadeStart);
            }
            Uniform fadeEndUniform = shader.getUniform("CloudFadeEnd");
            if (fadeEndUniform != null) {
                fadeEndUniform.set(cloudMaxDistance);
            }
            Uniform vertGradUniform = shader.getUniform("VerticalGradientEnabled");
            if (vertGradUniform != null) {
                vertGradUniform.set(useGradientStyle && fancy ? 1.0F : 0.0F);
            }
            Uniform fogBlendUniform = shader.getUniform("FogBlendAmount");
            if (fogBlendUniform != null) {
                fogBlendUniform.set(fogBlend);
            }

            float timeOfDay = level.getTimeOfDay(partialTick);
            float rainLevel = level.getRainLevel(partialTick);
            boolean hasNormalSky = level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL;
            float sunDirX = GradientCloudMath.sunDirX(timeOfDay);
            float sunDirY = GradientCloudMath.sunDirY(timeOfDay);
            float sunHighlightStrength = GradientCloudMath.sunHighlightStrength(timeOfDay, rainLevel, hasNormalSky);
            float moonHighlightStrength = GradientCloudMath.moonHighlightStrength(
                    timeOfDay,
                    rainLevel,
                    level.getMoonBrightness(),
                    hasNormalSky
            );
            float[] sunColor = GradientCloudMath.sunHighlightColor(sunDirY);

            Uniform sunDirUniform = shader.getUniform("SunDirection");
            if (sunDirUniform != null) {
                sunDirUniform.set(sunDirX, sunDirY, 0.0F);
            }
            Uniform sunStrengthUniform = shader.getUniform("SunHighlightStrength");
            if (sunStrengthUniform != null) {
                sunStrengthUniform.set(sunHighlightStrength);
            }
            Uniform moonStrengthUniform = shader.getUniform("MoonHighlightStrength");
            if (moonStrengthUniform != null) {
                moonStrengthUniform.set(moonHighlightStrength);
            }
            Uniform sunColorUniform = shader.getUniform("SunHighlightColor");
            if (sunColorUniform != null) {
                sunColorUniform.set(sunColor[0], sunColor[1], sunColor[2]);
            }
            Uniform moonColorUniform = shader.getUniform("MoonHighlightColor");
            if (moonColorUniform != null) {
                moonColorUniform.set(
                        GradientCloudMath.MOON_HIGHLIGHT_R,
                        GradientCloudMath.MOON_HIGHLIGHT_G,
                        GradientCloudMath.MOON_HIGHLIGHT_B
                );
            }

            boolean drawHighFirst = GradientCloudMath.drawHighLayerFirst(camY, cloudHeight, highCloudHeight);
            if (drawHighFirst) {
                if (highReady) {
                    this.highLayer.draw(poseStack, projectionMatrix, shader, offsetXZUniform, relYUniform, fancy);
                }
                if (primaryReady) {
                    this.primaryLayer.draw(poseStack, projectionMatrix, shader, offsetXZUniform, relYUniform, fancy);
                }
            } else {
                if (primaryReady) {
                    this.primaryLayer.draw(poseStack, projectionMatrix, shader, offsetXZUniform, relYUniform, fancy);
                }
                if (highReady) {
                    this.highLayer.draw(poseStack, projectionMatrix, shader, offsetXZUniform, relYUniform, fancy);
                }
            }
        } finally {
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
        private CloudCellAnimator cellAnimator = new CloudCellAnimator(this.activeGridRadius);

        @Nullable
        private VertexBuffer cloudBuffer;
        private boolean hasSteadyMesh;
        @Nullable
        private VertexBuffer animatingCloudBuffer;
        private boolean hasAnimatingMesh;

        @Nullable
        private ResourceKey<Level> prevDimension;
        private int prevCellX = Integer.MIN_VALUE;
        private int prevCellZ = Integer.MIN_VALUE;
        @Nullable
        private CloudStatus prevCloudsType;
        private Vec3 prevCloudColor = Vec3.ZERO;
        private boolean prevGradientStyle;
        private boolean prevNoiseMode;
        private long prevNoiseVersion = Long.MIN_VALUE;
        private long prevMorphStep = Long.MIN_VALUE;
        private double prevEffectiveCoverage = Double.NaN;
        private volatile boolean meshDirty = true;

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

        private void markMeshDirty() {
            this.meshDirty = true;
        }

        private void onReload() {
            this.meshDirty = true;
            this.cellAnimator.reset();
        }

        private void resetAnimation() {
            this.cellAnimator.reset();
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
            this.prevDimension = null;
            this.prevEffectiveCoverage = Double.NaN;
            this.cellAnimator.reset();
            this.meshDirty = true;
        }

        private void update(
                ResourceKey<Level> dimension,
                CloudStatus cloudsType,
                Vec3 cloudColor,
                boolean fancy,
                boolean useGradientStyle,
                boolean useNoiseClouds,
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
                    || (useNoiseClouds && (noiseVersion != this.prevNoiseVersion || morphStep != this.prevMorphStep || coverageChanged));
            boolean targetNeedsSample = this.meshDirty || dimensionChanged || radiusChanged || cellChanged || patternSourceChanged;
            boolean styleOrColorChanged = this.meshDirty
                    || dimensionChanged
                    || radiusChanged
                    || cloudsType != this.prevCloudsType
                    || useGradientStyle != this.prevGradientStyle
                    || this.prevCloudColor.distanceToSqr(cloudColor) > 2.0E-4D;

            int textureCenterX = cellX + this.textureCellOffsetX;
            int textureCenterZ = cellZ + this.textureCellOffsetZ;

            if (targetNeedsSample) {
                if (useNoiseClouds && noiseSettings != null) {
                    CloudNoiseSettings layerSettings = this.highLayer
                            ? noiseSettings
                                    .withSeed(GradientCloudMath.highCloudSeed(noiseSettings.seed()))
                                    .withCoverage(effectiveCoverage)
                            : noiseSettings;
                    CloudNoiseGenerator.fillOccupancyGrid(
                            layerSettings,
                            cellX,
                            cellZ,
                            this.activeGridRadius,
                            timeSlice,
                            this.targetOccupancy
                    );
                } else if (textureGrid != null) {
                    fillTextureOccupancyGrid(
                            textureGrid,
                            textureCenterX,
                            textureCenterZ,
                            this.activeGridRadius,
                            this.activeOccupancySpan,
                            this.targetOccupancy
                    );
                }
                this.cellAnimator.syncTarget(cellX, cellZ, this.targetOccupancy, dimensionChanged || radiusChanged);
            }

            boolean animationStepped = this.cellAnimator.step(dtSeconds);
            boolean steadyChanged = this.cellAnimator.consumeSteadySetChanged();

            if (styleOrColorChanged || steadyChanged) {
                rebuildSteadyMesh(
                        useNoiseClouds ? null : textureGrid,
                        this.cellAnimator.getSteadyGrid(),
                        textureCenterX,
                        textureCenterZ,
                        cloudColor,
                        fancy,
                        useGradientStyle
                );
            }

            boolean needAnimatingRebuild = this.cellAnimator.hasAnimatingCells()
                    || (this.hasAnimatingMesh && (animationStepped || targetNeedsSample || styleOrColorChanged));
            if (needAnimatingRebuild) {
                rebuildAnimatingMesh(
                        useNoiseClouds ? null : textureGrid,
                        textureCenterX,
                        textureCenterZ,
                        cloudColor,
                        fancy,
                        useGradientStyle
                );
            }

            if (targetNeedsSample || styleOrColorChanged) {
                this.prevDimension = dimension;
                this.prevCellX = cellX;
                this.prevCellZ = cellZ;
                this.prevCloudsType = cloudsType;
                this.prevCloudColor = cloudColor;
                this.prevGradientStyle = useGradientStyle;
                this.prevNoiseMode = useNoiseClouds;
                this.prevNoiseVersion = noiseVersion;
                this.prevMorphStep = morphStep;
                this.prevEffectiveCoverage = effectiveCoverage;
                this.meshDirty = false;
            }
        }

        private void draw(
                PoseStack poseStack,
                Matrix4f projectionMatrix,
                ShaderInstance shader,
                @Nullable Uniform offsetXZUniform,
                @Nullable Uniform relYUniform,
                boolean fancy
        ) {
            if (!hasGeometry()) {
                return;
            }

            poseStack.pushPose();
            try {
                poseStack.translate(this.offsetX, this.cloudRelativeY, this.offsetZ);
                if (offsetXZUniform != null) {
                    offsetXZUniform.set(this.offsetX, this.offsetZ);
                }
                if (relYUniform != null) {
                    relYUniform.set(this.cloudRelativeY);
                }

                Matrix4f modelViewMatrix = poseStack.last().pose();
                if (this.hasSteadyMesh && this.cloudBuffer != null) {
                    RenderSystem.depthMask(true);
                    RenderSystem.disableCull();
                    this.cloudBuffer.bind();
                    if (fancy) {
                        // Pass 0: Depth-only pre-pass occludes background clouds behind the front cloud's gradient
                        RenderSystem.colorMask(false, false, false, false);
                        this.cloudBuffer.drawWithShader(modelViewMatrix, projectionMatrix, shader);
                    }
                    // Pass 1: Color pass renders only the nearest cloud surface
                    RenderSystem.colorMask(true, true, true, true);
                    this.cloudBuffer.drawWithShader(modelViewMatrix, projectionMatrix, shader);
                    VertexBuffer.unbind();
                }

                if (this.hasAnimatingMesh && this.animatingCloudBuffer != null) {
                    // Depth-tested against steady clouds without depth writes so fading blocks never punch
                    // transparent cutouts into clouds behind them; back-face culled in Fancy mode to prevent self-overlap.
                    RenderSystem.colorMask(true, true, true, true);
                    RenderSystem.depthMask(false);
                    if (fancy) {
                        RenderSystem.enableCull();
                    } else {
                        RenderSystem.disableCull();
                    }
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
            this.targetOccupancy = new boolean[this.activeOccupancySpan * this.activeOccupancySpan];
            this.cellAnimator = new CloudCellAnimator(desiredGridRadius);
            this.hasAnimatingMesh = false;
            return true;
        }

        private void rebuildSteadyMesh(
                @Nullable CloudPattern textureGrid,
                boolean[] steadyGrid,
                int centerCellX,
                int centerCellZ,
                Vec3 cloudColor,
                boolean fancy,
                boolean useGradientStyle
        ) {
            float baseR = (float) cloudColor.x;
            float baseG = (float) cloudColor.y;
            float baseB = (float) cloudColor.z;
            float cellSize = GradientCloudMath.CLOUD_CELL_SIZE;
            float thickness = useGradientStyle ? GradientCloudMath.CLOUD_THICKNESS : GradientCloudMath.VANILLA_CLOUD_THICKNESS;
            float alpha = (useGradientStyle ? GradientCloudMath.CLOUD_FACE_ALPHA : GradientCloudMath.VANILLA_CLOUD_FACE_ALPHA)
                    * this.alphaMultiplier;
            float shadeTop = useGradientStyle ? GradientCloudMath.SHADE_TOP : GradientCloudMath.VANILLA_SHADE_TOP;
            float shadeBottom = useGradientStyle ? GradientCloudMath.SHADE_BOTTOM : GradientCloudMath.VANILLA_SHADE_BOTTOM;
            float shadeNorthSouth = useGradientStyle ? GradientCloudMath.SHADE_NORTH_SOUTH : GradientCloudMath.VANILLA_SHADE_NORTH_SOUTH;
            float shadeWestEast = useGradientStyle ? GradientCloudMath.SHADE_WEST_EAST : GradientCloudMath.VANILLA_SHADE_WEST_EAST;
            int radius = this.activeGridRadius;
            int span = this.activeOccupancySpan;
            int offset = radius + 1;

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder buffer = null;

            // Emit cells in descending Manhattan distance (back-to-front) for clean translucent layering
            for (int dist = radius * 2; dist >= 0; dist--) {
                int maxDx = Math.min(radius, dist);
                for (int dx = -maxDx; dx <= maxDx; dx++) {
                    int absDx = Math.abs(dx);
                    int absDz = dist - absDx;
                    if (absDz > radius) {
                        continue;
                    }
                    int dzCount = absDz == 0 ? 1 : 2;
                    for (int s = 0; s < dzCount; s++) {
                        int dz = s == 0 ? absDz : -absDz;
                        int lx = dx + offset;
                        int lz = dz + offset;
                        int idx = lz * span + lx;
                        if (!steadyGrid[idx]) {
                            continue;
                        }

                        boolean northOccupied = steadyGrid[idx - span];
                        boolean southOccupied = steadyGrid[idx + span];
                        boolean westOccupied = steadyGrid[idx - 1];
                        boolean eastOccupied = steadyGrid[idx + 1];

                        int gx = centerCellX + dx;
                        int gz = centerCellZ + dz;
                        int texRgb = (textureGrid != null && textureGrid.isOccupied(gx, gz))
                                ? textureGrid.getRgb(gx, gz)
                                : WHITE_ARGB;

                        if (buffer == null) {
                            buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                        }

                        float cellR = baseR * (FastColor.ARGB32.red(texRgb) / 255.0F);
                        float cellG = baseG * (FastColor.ARGB32.green(texRgb) / 255.0F);
                        float cellB = baseB * (FastColor.ARGB32.blue(texRgb) / 255.0F);

                        float x0 = dx * cellSize;
                        float x1 = x0 + cellSize;
                        float z0 = dz * cellSize;
                        float z1 = z0 + cellSize;

                        if (!fancy) {
                            emitQuad(buffer,
                                    x0, 0.0F, z0,
                                    x1, 0.0F, z0,
                                    x1, 0.0F, z1,
                                    x0, 0.0F, z1,
                                    cellR * shadeTop,
                                    cellG * shadeTop,
                                    cellB * shadeTop,
                                    alpha);
                            continue;
                        }

                        emitBoxFaces(buffer,
                                x0, 0.0F, z0,
                                x1, thickness, z1,
                                !northOccupied, !southOccupied, !westOccupied, !eastOccupied,
                                cellR, cellG, cellB, alpha,
                                shadeTop, shadeBottom, shadeNorthSouth, shadeWestEast);
                    }
                }
            }

            if (buffer == null) {
                this.hasSteadyMesh = false;
                return;
            }

            MeshData mesh = buffer.build();
            if (mesh == null) {
                this.hasSteadyMesh = false;
                return;
            }

            if (this.cloudBuffer == null) {
                this.cloudBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            }
            this.cloudBuffer.bind();
            this.cloudBuffer.upload(mesh);
            VertexBuffer.unbind();
            this.hasSteadyMesh = true;
        }

        private void rebuildAnimatingMesh(
                @Nullable CloudPattern textureGrid,
                int centerCellX,
                int centerCellZ,
                Vec3 cloudColor,
                boolean fancy,
                boolean useGradientStyle
        ) {
            float baseR = (float) cloudColor.x;
            float baseG = (float) cloudColor.y;
            float baseB = (float) cloudColor.z;
            float cellSize = GradientCloudMath.CLOUD_CELL_SIZE;
            float thickness = useGradientStyle ? GradientCloudMath.CLOUD_THICKNESS : GradientCloudMath.VANILLA_CLOUD_THICKNESS;
            float baseAlpha = (useGradientStyle ? GradientCloudMath.CLOUD_FACE_ALPHA : GradientCloudMath.VANILLA_CLOUD_FACE_ALPHA)
                    * this.alphaMultiplier;
            float shadeTop = useGradientStyle ? GradientCloudMath.SHADE_TOP : GradientCloudMath.VANILLA_SHADE_TOP;
            float shadeBottom = useGradientStyle ? GradientCloudMath.SHADE_BOTTOM : GradientCloudMath.VANILLA_SHADE_BOTTOM;
            float shadeNorthSouth = useGradientStyle ? GradientCloudMath.SHADE_NORTH_SOUTH : GradientCloudMath.VANILLA_SHADE_NORTH_SOUTH;
            float shadeWestEast = useGradientStyle ? GradientCloudMath.SHADE_WEST_EAST : GradientCloudMath.VANILLA_SHADE_WEST_EAST;
            int radius = this.activeGridRadius;
            int span = this.activeOccupancySpan;
            int offset = radius + 1;

            Tesselator tesselator = Tesselator.getInstance();
            BufferBuilder buffer = null;

            for (int dist = radius * 2; dist >= 0; dist--) {
                int maxDx = Math.min(radius, dist);
                for (int dx = -maxDx; dx <= maxDx; dx++) {
                    int absDx = Math.abs(dx);
                    int absDz = dist - absDx;
                    if (absDz > radius) {
                        continue;
                    }
                    int dzCount = absDz == 0 ? 1 : 2;
                    for (int s = 0; s < dzCount; s++) {
                        int dz = s == 0 ? absDz : -absDz;
                        int lx = dx + offset;
                        int lz = dz + offset;
                        int idx = lz * span + lx;
                        if (this.cellAnimator.isSteady(idx)) {
                            continue;
                        }
                        float progress = this.cellAnimator.getProgress(idx);
                        if (progress <= 1.0E-4F) {
                            continue;
                        }

                        int gx = centerCellX + dx;
                        int gz = centerCellZ + dz;
                        int texRgb = (textureGrid != null && textureGrid.isOccupied(gx, gz))
                                ? textureGrid.getRgb(gx, gz)
                                : WHITE_ARGB;

                        if (buffer == null) {
                            buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                        }

                        float cellR = baseR * (FastColor.ARGB32.red(texRgb) / 255.0F);
                        float cellG = baseG * (FastColor.ARGB32.green(texRgb) / 255.0F);
                        float cellB = baseB * (FastColor.ARGB32.blue(texRgb) / 255.0F);
                        float cellAlpha = baseAlpha * CloudCellAnimator.fadeAlpha(progress);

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
                                    cellR * shadeTop,
                                    cellG * shadeTop,
                                    cellB * shadeTop,
                                    cellAlpha);
                            continue;
                        }

                        float scaleY = CloudCellAnimator.verticalScale(progress);
                        float cy = thickness * 0.5F;
                        float halfY = cy * scaleY;
                        float y0 = cy - halfY;
                        float y1 = cy + halfY;

                        emitBoxFaces(buffer,
                                x0, y0, z0,
                                x1, y1, z1,
                                true, true, true, true,
                                cellR, cellG, cellB, cellAlpha,
                                shadeTop, shadeBottom, shadeNorthSouth, shadeWestEast);
                    }
                }
            }

            if (buffer == null) {
                this.hasAnimatingMesh = false;
                return;
            }

            MeshData mesh = buffer.build();
            if (mesh == null) {
                this.hasAnimatingMesh = false;
                return;
            }

            if (this.animatingCloudBuffer == null) {
                this.animatingCloudBuffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.animatingCloudBuffer.bind();
            this.animatingCloudBuffer.upload(mesh);
            VertexBuffer.unbind();
            this.hasAnimatingMesh = true;
        }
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

        private int getRgb(int gx, int gz) {
            int wx = GradientCloudMath.wrapCellCoord(gx, this.width);
            int wz = GradientCloudMath.wrapCellCoord(gz, this.height);
            return this.rgb[wz * this.width + wx];
        }
    }
}
