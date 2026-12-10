package com.encantation.client.render;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.compat.IrisCompat;
import com.encantation.config.EncantationConfig;
import com.encantation.fog.FogControlMath;
import com.encantation.fog.FogControlSettings;
import com.encantation.fog.FogEnvironment;
import com.encantation.fog.FogHorizonBlendMath;
import com.encantation.fog.FogShapeMode;
import com.encantation.fog.FogWeatherState;
import com.encantation.fog.ScreenSpaceHorizonFogMath;
import com.encantation.fog.WaterFogTransition;
import com.encantation.fog.WaterLightFogMath;
import com.encantation.weather.WeatherType;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Holds live client-side fog control settings for instant in-game previewing,
 * smooth weather-state damping, and authoritative fog override application.
 */
public final class FogControlManager {
    private static final double NON_PRECIP_BLEND_STEP_PER_TICK = 0.025D;

    private static volatile FogControlSettings liveSettings = FogControlSettings.DEFAULT;
    private static volatile boolean initializedFromConfig;

    @Nullable
    private static ClientLevel lastTrackedLevel;
    @Nullable
    private static ResourceKey<Level> lastTrackedDimension;

    private static double prevSunnyBlend;
    private static double sunnyBlend;
    private static double prevCloudyBlend;
    private static double cloudyBlend;
    private static boolean weatherBlendSeeded;

    // Render-thread scratch results to avoid per-frame allocations
    private static final FogControlMath.MutableFogResult SCRATCH_FOG_RESULT = new FogControlMath.MutableFogResult();
    private static final FogControlMath.MutableFogResult SCRATCH_TICK_WATER_RESULT = new FogControlMath.MutableFogResult();
    private static final WaterFogTransition WATER_FOG_TRANSITION = new WaterFogTransition();

    // Cached per-block underwater biome lookup (avoids per-frame Voronoi biome sampling)
    @Nullable
    private static Level lastWaterBiomeLevel;
    private static int lastWaterBiomeX = Integer.MIN_VALUE;
    private static int lastWaterBiomeY = Integer.MIN_VALUE;
    private static int lastWaterBiomeZ = Integer.MIN_VALUE;
    private static boolean lastCloserWaterFog;

    private static volatile boolean hasLastApplied;
    private static volatile float lastAppliedStart;
    private static volatile float lastAppliedEnd;
    private static volatile FogEnvironment lastAppliedEnvironment = FogEnvironment.TERRAIN;

    private static final MutableTerrainFogSnapshot TERRAIN_FOG_SNAPSHOT = new MutableTerrainFogSnapshot();
    private static final float[] SCRATCH_BASE_SKY_RGB = new float[3];

    /**
     * Zero-allocation per-frame snapshot of {@link FogControlManager}'s authoritative resolved
     * terrain fog parameters, consumed by {@link TwilightHorizonRenderer}, {@link HorizonDepthFogRenderer},
     * and {@link GradientCloudRenderer}.
     */
    public static final class MutableTerrainFogSnapshot {
        public boolean postPassActive;
        public boolean terrainFogSuppressed;
        public float fogStart;
        public float fogEnd;
        public FogShapeMode fogShape = FogShapeMode.SPHERE;
        public FogEnvironment environment = FogEnvironment.TERRAIN;
        public float farPlaneDistance;
        public int renderDistanceChunks;
        public double sunny;
        public double cloudy;
        public double rain;
        public double thunder;
        public double bloodMoon;
        public double timeOfDayTicks = -1.0D;
        public float baseFogR;
        public float baseFogG;
        public float baseFogB;
        public boolean hasBaseSkyColor;
        public float baseSkyR;
        public float baseSkyG;
        public float baseSkyB;
        public float horizonLift;
        public float voidScale = 1.0F;
        public float bossColorModifier;
        public float nightVisionScale;

        public void reset() {
            this.postPassActive = false;
            this.terrainFogSuppressed = false;
            this.fogStart = 0.0F;
            this.fogEnd = 0.0F;
            this.fogShape = FogShapeMode.SPHERE;
            this.environment = FogEnvironment.TERRAIN;
            this.farPlaneDistance = 0.0F;
            this.renderDistanceChunks = 0;
            this.sunny = 0.0D;
            this.cloudy = 0.0D;
            this.rain = 0.0D;
            this.thunder = 0.0D;
            this.bloodMoon = 0.0D;
            this.timeOfDayTicks = -1.0D;
            this.baseFogR = 0.0F;
            this.baseFogG = 0.0F;
            this.baseFogB = 0.0F;
            this.hasBaseSkyColor = false;
            this.baseSkyR = 0.0F;
            this.baseSkyG = 0.0F;
            this.baseSkyB = 0.0F;
            this.horizonLift = 0.0F;
            this.voidScale = 1.0F;
            this.bossColorModifier = 0.0F;
            this.nightVisionScale = 0.0F;
        }
    }

    private FogControlManager() {
    }

    public static void ensureLoadedFromConfig() {
        if (!initializedFromConfig && EncantationConfig.SPEC.isLoaded()) {
            reloadFromConfig();
        }
    }

    public static void reloadFromConfig() {
        liveSettings = EncantationConfig.getLocalFogControlSettings();
        initializedFromConfig = true;
    }

    public static FogControlSettings getSettings() {
        ensureLoadedFromConfig();
        return liveSettings;
    }

    public static void setLiveSettings(FogControlSettings settings) {
        ensureLoadedFromConfig();
        if (settings != null) {
            liveSettings = settings;
        }
    }

    public static void saveToConfig() {
        ensureLoadedFromConfig();
        EncantationConfig.saveFogControlConfig(liveSettings);
    }

    public static void resetToDefaults() {
        ensureLoadedFromConfig();
        liveSettings = FogControlSettings.DEFAULT;
    }

    public static void onClientTick(@Nullable ClientLevel level, @Nullable Camera camera, float farPlaneDistance) {
        if (level == null) {
            resetTransientState();
            return;
        }
        ResourceKey<Level> dimension = level.dimension();
        if (level != lastTrackedLevel || dimension != lastTrackedDimension) {
            resetTransientState();
            lastTrackedLevel = level;
            lastTrackedDimension = dimension;
        }

        WeatherType effectiveWeather = CloudNoiseManager.getEffectiveWeather(level);
        double targetSunny = effectiveWeather == WeatherType.SUNNY ? 1.0D : 0.0D;
        double targetCloudy = effectiveWeather == WeatherType.CLOUDY ? 1.0D : 0.0D;

        if (!weatherBlendSeeded) {
            prevSunnyBlend = targetSunny;
            sunnyBlend = targetSunny;
            prevCloudyBlend = targetCloudy;
            cloudyBlend = targetCloudy;
            weatherBlendSeeded = true;
        } else {
            prevSunnyBlend = sunnyBlend;
            prevCloudyBlend = cloudyBlend;
            sunnyBlend = FogControlMath.approach(sunnyBlend, targetSunny, NON_PRECIP_BLEND_STEP_PER_TICK);
            cloudyBlend = FogControlMath.approach(cloudyBlend, targetCloudy, NON_PRECIP_BLEND_STEP_PER_TICK);
        }

        updateWaterFogTransitionTick(level, camera, farPlaneDistance);
    }

    private static void updateWaterFogTransitionTick(@Nullable ClientLevel level, @Nullable Camera camera, float farPlaneDistance) {
        FogControlSettings settings = getSettings();
        if (!settings.enabled() || !settings.water().enabled()) {
            WATER_FOG_TRANSITION.reset();
            return;
        }
        if (camera == null || camera.getFluidInCamera() != FogType.WATER) {
            WATER_FOG_TRANSITION.onSurfaced();
            return;
        }
        Entity cameraEntity = camera.getEntity();
        if (cameraEntity instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) {
            WATER_FOG_TRANSITION.onSurfaced();
            return;
        }
        boolean closerWaterFogBiome = cameraEntity instanceof LocalPlayer localPlayer && isInCloserWaterFogBiome(localPlayer);
        double waterLightLevel = settings.isWaterLightActive()
                ? WaterLightFogTracker.sampleEffectiveLight(camera, level, 1.0F)
                : WaterLightFogMath.MAX_LIGHT_LEVEL;
        if (FogControlMath.computeInto(
                settings,
                FogEnvironment.WATER,
                farPlaneDistance,
                0.0D, 0.0D, 0.0D, 0.0D, 0.0D, -1.0D,
                closerWaterFogBiome,
                waterLightLevel,
                0.0D,
                SCRATCH_TICK_WATER_RESULT
        )) {
            WATER_FOG_TRANSITION.stepUnderwaterTick(
                    SCRATCH_TICK_WATER_RESULT.start,
                    SCRATCH_TICK_WATER_RESULT.end,
                    farPlaneDistance
            );
        }
    }

    public static void resetTransientState() {
        lastTrackedLevel = null;
        lastTrackedDimension = null;
        prevSunnyBlend = 0.0D;
        sunnyBlend = 0.0D;
        prevCloudyBlend = 0.0D;
        cloudyBlend = 0.0D;
        weatherBlendSeeded = false;
        WATER_FOG_TRANSITION.reset();
        lastWaterBiomeLevel = null;
        lastWaterBiomeX = Integer.MIN_VALUE;
        lastWaterBiomeY = Integer.MIN_VALUE;
        lastWaterBiomeZ = Integer.MIN_VALUE;
        lastCloserWaterFog = false;
        hasLastApplied = false;
        TERRAIN_FOG_SNAPSHOT.reset();
    }

    public static MutableTerrainFogSnapshot getTerrainFogSnapshot() {
        return TERRAIN_FOG_SNAPSHOT;
    }

    /**
     * Authoritative per-frame eligibility check shared across {@code FogRendererMixin},
     * {@link #applyHorizonColorBlend}, {@link #applyFogOverride}, and {@link HorizonDepthFogRenderer}.
     */
    public static boolean isScreenSpacePostPassEligibleForFrame(
            @Nullable Camera camera,
            @Nullable ClientLevel level,
            int renderDistanceChunks
    ) {
        if (camera == null || level == null) {
            return false;
        }
        boolean isOverworld = level.dimension() == Level.OVERWORLD
                && level.effects() instanceof DimensionSpecialEffects.OverworldEffects;
        FogType fogType = camera.getFluidInCamera();
        FogEnvironment env = fogType == FogType.NONE ? resolveEnvironment(fogType, level) : null;
        Entity cameraEntity = camera.getEntity();
        boolean obscured = cameraEntity instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
        return ScreenSpaceHorizonFogMath.isPostPassActive(
                isOverworld,
                env,
                getSettings(),
                obscured,
                Minecraft.useShaderTransparency(),
                IrisCompat.isShaderPackInUse(),
                renderDistanceChunks,
                HorizonDepthFogRenderer.isShaderReady()
        );
    }

    /**
     * Records the final omnidirectional {@code BaseFogColor}, live post-processed zenith
     * {@code BaseSkyColor}, shared {@code HorizonLift}, and frame post-processing scalars at the
     * end of {@link FogRenderer#setupColor} so {@link TwilightHorizonRenderer},
     * {@link HorizonDepthFogRenderer}, and {@link GradientCloudRenderer} consume identical values
     * even when {@code horizonBlendPercent == 0%}.
     */
    public static void recordBaseFogColorSnapshot(
            @Nullable Camera camera,
            float partialTicks,
            @Nullable ClientLevel level,
            int renderDistanceChunks,
            float bossColorModifier,
            float fogRed,
            float fogGreen,
            float fogBlue,
            boolean hasCapturedSkyColor,
            float capturedSkyR,
            float capturedSkyG,
            float capturedSkyB
    ) {
        TERRAIN_FOG_SNAPSHOT.postPassActive = false;
        TERRAIN_FOG_SNAPSHOT.terrainFogSuppressed = false;
        TERRAIN_FOG_SNAPSHOT.baseFogR = fogRed;
        TERRAIN_FOG_SNAPSHOT.baseFogG = fogGreen;
        TERRAIN_FOG_SNAPSHOT.baseFogB = fogBlue;
        TERRAIN_FOG_SNAPSHOT.renderDistanceChunks = renderDistanceChunks;
        TERRAIN_FOG_SNAPSHOT.bossColorModifier = bossColorModifier;

        float voidScale = 1.0F;
        float nightVisionScale = 0.0F;
        if (camera != null && level != null) {
            voidScale = ((float) camera.getPosition().y - (float) level.getMinBuildHeight())
                    * level.getLevelData().getClearColorScale();
            Entity entity = camera.getEntity();
            if (entity instanceof LivingEntity living
                    && living.hasEffect(MobEffects.NIGHT_VISION)
                    && !living.hasEffect(MobEffects.DARKNESS)) {
                nightVisionScale = GameRenderer.getNightVisionScale(living, partialTicks);
            }
        }
        TERRAIN_FOG_SNAPSHOT.voidScale = voidScale;
        TERRAIN_FOG_SNAPSHOT.nightVisionScale = nightVisionScale;

        boolean resolvedSky = false;
        float skyR = fogRed;
        float skyG = fogGreen;
        float skyB = fogBlue;
        if (hasCapturedSkyColor) {
            skyR = capturedSkyR;
            skyG = capturedSkyG;
            skyB = capturedSkyB;
            resolvedSky = true;
        } else if (camera != null && level != null && level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL) {
            Vec3 skyColor = level.getSkyColor(camera.getPosition(), partialTicks);
            skyR = (float) skyColor.x;
            skyG = (float) skyColor.y;
            skyB = (float) skyColor.z;
            resolvedSky = true;
        }

        if (resolvedSky) {
            FogHorizonBlendMath.computeHorizonTargetInto(
                    skyR,
                    skyG,
                    skyB,
                    0.0F,
                    0.0F,
                    0.0F,
                    0.0F,
                    voidScale,
                    bossColorModifier,
                    nightVisionScale,
                    SCRATCH_BASE_SKY_RGB
            );
            TERRAIN_FOG_SNAPSHOT.baseSkyR = SCRATCH_BASE_SKY_RGB[0];
            TERRAIN_FOG_SNAPSHOT.baseSkyG = SCRATCH_BASE_SKY_RGB[1];
            TERRAIN_FOG_SNAPSHOT.baseSkyB = SCRATCH_BASE_SKY_RGB[2];
            TERRAIN_FOG_SNAPSHOT.hasBaseSkyColor = true;
        } else {
            TERRAIN_FOG_SNAPSHOT.baseSkyR = fogRed;
            TERRAIN_FOG_SNAPSHOT.baseSkyG = fogGreen;
            TERRAIN_FOG_SNAPSHOT.baseSkyB = fogBlue;
            TERRAIN_FOG_SNAPSHOT.hasBaseSkyColor = false;
        }

        if (level != null && level.dimension() == Level.OVERWORLD) {
            float clampedPartial = Mth.clamp(partialTicks, 0.0F, 1.0F);
            float rain = level.getRainLevel(clampedPartial);
            float thunder = level.getThunderLevel(clampedPartial);
            double cloudCoverage = CloudNoiseManager.getEffectiveCoverage(level);
            float overcast = TwilightHorizonMath.overcastDamping(rain, thunder, cloudCoverage);
            float sunDirY = TwilightHorizonMath.sunDirY(level.getTimeOfDay(clampedPartial));
            float rawEnv = TwilightHorizonMath.twilightEnvelope(sunDirY);
            float drama = TwilightHorizonMath.sanitizeIntensity(TwilightHorizonRenderer.getIntensity());
            float dramaScale = drama <= 1.0F ? drama : 1.0F + (drama - 1.0F) * 0.14F;
            float twilightEnv = Mth.clamp(rawEnv * dramaScale * (1.0F - overcast * 0.28F), 0.0F, 1.0F);
            double timeOfDayTicks = resolveSmoothTimeOfDayTicks(level, clampedPartial);
            float morningMist = ScreenSpaceHorizonFogMath.morningMistDiffusion(
                    getSettings().timeOfDay(),
                    timeOfDayTicks,
                    twilightEnv,
                    rain
            );
            TERRAIN_FOG_SNAPSHOT.horizonLift = TwilightHorizonMath.computeHorizonLift(overcast, morningMist);
        } else {
            TERRAIN_FOG_SNAPSHOT.horizonLift = 0.0F;
        }
    }

    private static double resolveSmoothTimeOfDayTicks(ClientLevel level, float clampedPartial) {
        if (EncantationConfig.getLocalSmoothCelestialTimeEnabled()
                && level instanceof SmoothCelestialTimeAccess smoothTime) {
            return smoothTime.encantation$getSmoothTimeOfDayTicks(clampedPartial);
        }
        return (double) BloodMoonHelper.timeOfDay(level.getDayTime()) + clampedPartial;
    }

    /**
     * Restores the authoritative terrain fog distances &amp; shape after the screen-space post-pass
     * finishes so translucent particles, clouds, weather, and first-person hand receive normal fog.
     */
    public static void restoreSuppressedTerrainFog() {
        if (!TERRAIN_FOG_SNAPSHOT.terrainFogSuppressed) {
            return;
        }
        RenderSystem.setShaderFogStart(TERRAIN_FOG_SNAPSHOT.fogStart);
        RenderSystem.setShaderFogEnd(TERRAIN_FOG_SNAPSHOT.fogEnd);
        RenderSystem.setShaderFogShape(toBlaze3dShape(TERRAIN_FOG_SNAPSHOT.fogShape));
        TERRAIN_FOG_SNAPSHOT.terrainFogSuppressed = false;
    }

    public static FogWeatherState sampleWeatherState(@Nullable ClientLevel level, float partialTick) {
        if (level == null || !level.dimensionType().hasSkyLight()) {
            return FogWeatherState.CLEAR;
        }
        float clampedPartial = Mth.clamp(partialTick, 0.0F, 1.0F);
        double rain = level.getRainLevel(clampedPartial);
        double thunder = level.getThunderLevel(clampedPartial);
        double sunny = Mth.lerp(clampedPartial, prevSunnyBlend, sunnyBlend);
        double cloudy = Mth.lerp(clampedPartial, prevCloudyBlend, cloudyBlend);
        double bloodMoon = BloodMoonManager.getClientIntensity(level, clampedPartial);
        double timeOfDayTicks = (double) BloodMoonHelper.timeOfDay(level.getDayTime()) + clampedPartial;
        return new FogWeatherState(sunny, cloudy, rain, thunder, bloodMoon, timeOfDayTicks);
    }

    /**
     * Authoritatively applies Encantation's fog distance &amp; shape override after vanilla,
     * NeoForge {@code ViewportEvent.RenderFog} listeners, and other mods' mixins have run.
     */
    public static void applyFogOverride(
            Camera camera,
            FogRenderer.FogMode fogMode,
            float farPlaneDistance,
            float partialTick
    ) {
        if (fogMode != FogRenderer.FogMode.FOG_TERRAIN) {
            return;
        }

        TERRAIN_FOG_SNAPSHOT.postPassActive = false;
        TERRAIN_FOG_SNAPSHOT.terrainFogSuppressed = false;

        FogControlSettings settings = getSettings();
        if (!settings.enabled()) {
            WATER_FOG_TRANSITION.reset();
            hasLastApplied = false;
            return;
        }

        FogType fogType = camera.getFluidInCamera();
        if (fogType == FogType.LAVA || fogType == FogType.POWDER_SNOW) {
            WATER_FOG_TRANSITION.onSurfaced();
            return;
        }

        Entity cameraEntity = camera.getEntity();
        if (cameraEntity instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) {
            WATER_FOG_TRANSITION.onSurfaced();
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        FogEnvironment environment = resolveEnvironment(fogType, level);

        double sunny = 0.0D;
        double cloudy = 0.0D;
        double rain = 0.0D;
        double thunder = 0.0D;
        double bloodMoon = 0.0D;
        double timeOfDayTicks = -1.0D;
        if (environment == FogEnvironment.TERRAIN && level != null && level.dimensionType().hasSkyLight()) {
            float clampedPartial = Mth.clamp(partialTick, 0.0F, 1.0F);
            rain = level.getRainLevel(clampedPartial);
            thunder = level.getThunderLevel(clampedPartial);
            sunny = Mth.lerp(clampedPartial, prevSunnyBlend, sunnyBlend);
            cloudy = Mth.lerp(clampedPartial, prevCloudyBlend, cloudyBlend);
            bloodMoon = BloodMoonManager.getClientIntensity(level, clampedPartial);
            timeOfDayTicks = resolveSmoothTimeOfDayTicks(level, clampedPartial);
        }

        boolean closerWaterFogBiome = environment == FogEnvironment.WATER
                && cameraEntity instanceof LocalPlayer localPlayer
                && isInCloserWaterFogBiome(localPlayer);
        double waterLightLevel = environment == FogEnvironment.WATER && settings.isWaterLightActive()
                ? WaterLightFogTracker.sampleEffectiveLight(camera, level, partialTick)
                : WaterLightFogMath.MAX_LIGHT_LEVEL;
        double endDragonPresence = environment == FogEnvironment.END
                ? EndFlashManager.getDragonPresence(level, partialTick)
                : 0.0D;

        int renderDistanceChunks = TERRAIN_FOG_SNAPSHOT.renderDistanceChunks > 0
                ? TERRAIN_FOG_SNAPSHOT.renderDistanceChunks
                : minecraft.options.getEffectiveRenderDistance();

        if (!FogControlMath.computeInto(
                settings,
                environment,
                farPlaneDistance,
                sunny,
                cloudy,
                rain,
                thunder,
                bloodMoon,
                timeOfDayTicks,
                closerWaterFogBiome,
                waterLightLevel,
                endDragonPresence,
                SCRATCH_FOG_RESULT
        )) {
            float existingStart = RenderSystem.getShaderFogStart();
            float existingEnd = RenderSystem.getShaderFogEnd();
            FogShapeMode existingShape = fromBlaze3dShape(RenderSystem.getShaderFogShape());
            if (environment != FogEnvironment.WATER) {
                WATER_FOG_TRANSITION.recordNonWaterFog(existingStart, existingEnd);
            } else {
                WATER_FOG_TRANSITION.onSurfaced();
            }
            hasLastApplied = false;

            // Even if terrain distance overrides are disabled, still support the screen-space post-pass
            // using vanilla/modded terrain fog distances when eligible.
            if (environment == FogEnvironment.TERRAIN
                    && isScreenSpacePostPassEligibleForFrame(camera, level, renderDistanceChunks)) {
                populateTerrainFogSnapshot(
                        existingStart,
                        existingEnd,
                        existingShape,
                        environment,
                        farPlaneDistance,
                        renderDistanceChunks,
                        sunny,
                        cloudy,
                        rain,
                        thunder,
                        bloodMoon,
                        timeOfDayTicks
                );
                suppressVanillaTerrainFog(existingShape);
            }
            return;
        }

        float appliedStart = SCRATCH_FOG_RESULT.start;
        float appliedEnd = SCRATCH_FOG_RESULT.end;
        FogShapeMode appliedShape = SCRATCH_FOG_RESULT.shape;
        if (environment == FogEnvironment.WATER) {
            WATER_FOG_TRANSITION.ensureSubmergedForFrame(appliedStart, appliedEnd, farPlaneDistance);
            appliedStart = WATER_FOG_TRANSITION.sampleStart(partialTick);
            appliedEnd = Math.max(WATER_FOG_TRANSITION.sampleEnd(partialTick), appliedStart + FogControlMath.MIN_FOG_SPAN);
        } else {
            WATER_FOG_TRANSITION.recordNonWaterFog(appliedStart, appliedEnd);
        }

        lastAppliedStart = appliedStart;
        lastAppliedEnd = appliedEnd;
        lastAppliedEnvironment = environment;
        hasLastApplied = true;

        if (environment == FogEnvironment.TERRAIN
                && isScreenSpacePostPassEligibleForFrame(camera, level, renderDistanceChunks)) {
            populateTerrainFogSnapshot(
                    appliedStart,
                    appliedEnd,
                    appliedShape,
                    environment,
                    farPlaneDistance,
                    renderDistanceChunks,
                    sunny,
                    cloudy,
                    rain,
                    thunder,
                    bloodMoon,
                    timeOfDayTicks
            );
            suppressVanillaTerrainFog(appliedShape);
            return;
        }

        RenderSystem.setShaderFogStart(appliedStart);
        RenderSystem.setShaderFogEnd(appliedEnd);
        RenderSystem.setShaderFogShape(toBlaze3dShape(appliedShape));
    }

    private static void populateTerrainFogSnapshot(
            float start,
            float end,
            FogShapeMode shape,
            FogEnvironment environment,
            float farPlaneDistance,
            int renderDistanceChunks,
            double sunny,
            double cloudy,
            double rain,
            double thunder,
            double bloodMoon,
            double timeOfDayTicks
    ) {
        TERRAIN_FOG_SNAPSHOT.fogStart = start;
        TERRAIN_FOG_SNAPSHOT.fogEnd = end;
        TERRAIN_FOG_SNAPSHOT.fogShape = shape;
        TERRAIN_FOG_SNAPSHOT.environment = environment;
        TERRAIN_FOG_SNAPSHOT.farPlaneDistance = farPlaneDistance;
        TERRAIN_FOG_SNAPSHOT.renderDistanceChunks = renderDistanceChunks;
        TERRAIN_FOG_SNAPSHOT.sunny = sunny;
        TERRAIN_FOG_SNAPSHOT.cloudy = cloudy;
        TERRAIN_FOG_SNAPSHOT.rain = rain;
        TERRAIN_FOG_SNAPSHOT.thunder = thunder;
        TERRAIN_FOG_SNAPSHOT.bloodMoon = bloodMoon;
        TERRAIN_FOG_SNAPSHOT.timeOfDayTicks = timeOfDayTicks;
        TERRAIN_FOG_SNAPSHOT.postPassActive = true;
    }

    private static void suppressVanillaTerrainFog(FogShapeMode shape) {
        RenderSystem.setShaderFogStart(ScreenSpaceHorizonFogMath.SUPPRESSED_VANILLA_FOG_DISTANCE);
        RenderSystem.setShaderFogEnd(ScreenSpaceHorizonFogMath.SUPPRESSED_VANILLA_FOG_DISTANCE);
        RenderSystem.setShaderFogShape(toBlaze3dShape(shape));
        TERRAIN_FOG_SNAPSHOT.terrainFogSuppressed = true;
    }

    private static final float[] SCRATCH_HORIZON_TARGET_RGB = new float[3];
    private static final float[] SCRATCH_DIR_HORIZON_RGB = new float[3];
    private static final TwilightHorizonMath.MutableTwilightState SCRATCH_TWILIGHT_STATE =
            new TwilightHorizonMath.MutableTwilightState();

    /**
     * Blends the final post-hook terrain fog color (including custom biome fog colors from
     * biome JSONs and {@code ViewportEvent.ComputeFogColor} mods such as No Man's Land) toward
     * the effective horizon sky color.
     *
     * @return {@code true} if {@code outRgb} was written and should replace the fog/clear color
     */
    public static boolean applyHorizonColorBlend(
            @Nullable Camera camera,
            float partialTicks,
            @Nullable ClientLevel level,
            int renderDistanceChunks,
            float bossColorModifier,
            float fogRed,
            float fogGreen,
            float fogBlue,
            boolean hasCapturedSkyColor,
            float capturedSkyR,
            float capturedSkyG,
            float capturedSkyB,
            float[] outRgb
    ) {
        if (camera == null || level == null) {
            return false;
        }
        FogControlSettings settings = getSettings();
        if (!settings.isHorizonBlendActive()) {
            return false;
        }
        if (camera.getFluidInCamera() != FogType.NONE) {
            return false;
        }
        if (level.effects().skyType() != DimensionSpecialEffects.SkyType.NORMAL) {
            return false;
        }
        Entity entity = camera.getEntity();
        float nightVisionScale = 0.0F;
        if (entity instanceof LivingEntity living) {
            if (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS)) {
                return false;
            }
            if (living.hasEffect(MobEffects.NIGHT_VISION)) {
                nightVisionScale = GameRenderer.getNightVisionScale(living, partialTicks);
            }
        }

        float skyR;
        float skyG;
        float skyB;
        if (hasCapturedSkyColor) {
            skyR = capturedSkyR;
            skyG = capturedSkyG;
            skyB = capturedSkyB;
        } else {
            Vec3 skyColor = level.getSkyColor(camera.getPosition(), partialTicks);
            skyR = (float) skyColor.x;
            skyG = (float) skyColor.y;
            skyB = (float) skyColor.z;
        }

        float voidScale = ((float) camera.getPosition().y - (float) level.getMinBuildHeight())
                * level.getLevelData().getClearColorScale();

        // When the screen-space depth post-pass is eligible, keep BaseFogColor strictly omnidirectional
        // so both the sky dome clear color and per-pixel depth fog evaluate twilight identically with zero seam.
        boolean screenSpaceActive = isScreenSpacePostPassEligibleForFrame(camera, level, renderDistanceChunks);

        boolean usedDirectionalTwilight = false;
        if (!screenSpaceActive && renderDistanceChunks >= 4 && TwilightHorizonRenderer.isCloudFogTintEnabled()) {
            float bloodMoonIntensity = BloodMoonManager.getClientIntensity(level, partialTicks);
            if (TwilightHorizonRenderer.sampleTwilightState(level, partialTicks, bloodMoonIntensity, SCRATCH_TWILIGHT_STATE)) {
                TwilightHorizonMath.computeDirectionalHorizonRgb(
                        SCRATCH_TWILIGHT_STATE,
                        skyR,
                        skyG,
                        skyB,
                        camera.getLookVector().x(),
                        camera.getLookVector().z(),
                        SCRATCH_DIR_HORIZON_RGB
                );
                FogHorizonBlendMath.computeDirectionalHorizonTargetInto(
                        SCRATCH_DIR_HORIZON_RGB[0],
                        SCRATCH_DIR_HORIZON_RGB[1],
                        SCRATCH_DIR_HORIZON_RGB[2],
                        voidScale,
                        bossColorModifier,
                        nightVisionScale,
                        SCRATCH_HORIZON_TARGET_RGB
                );
                usedDirectionalTwilight = true;
            }
        }

        if (!usedDirectionalTwilight) {
            float sunriseR = 0.0F;
            float sunriseG = 0.0F;
            float sunriseB = 0.0F;
            float sunriseWeight = 0.0F;
            if (!screenSpaceActive
                    && renderDistanceChunks >= 4
                    && !(TwilightHorizonRenderer.isCloudFogTintEnabled()
                            && TwilightHorizonRenderer.isEligibleOverworld(level))) {
                float sunDirX = Mth.sin(level.getSunAngle(partialTicks)) > 0.0F ? -1.0F : 1.0F;
                float lookDot = camera.getLookVector().x() * sunDirX;
                if (lookDot > 0.0F) {
                    float[] sunrise = level.effects().getSunriseColor(level.getTimeOfDay(partialTicks), partialTicks);
                    if (sunrise != null) {
                        sunriseR = sunrise[0];
                        sunriseG = sunrise[1];
                        sunriseB = sunrise[2];
                        sunriseWeight = lookDot * sunrise[3];
                    }
                }
            }

            FogHorizonBlendMath.computeHorizonTargetInto(
                    skyR,
                    skyG,
                    skyB,
                    sunriseR,
                    sunriseG,
                    sunriseB,
                    sunriseWeight,
                    voidScale,
                    bossColorModifier,
                    nightVisionScale,
                    SCRATCH_HORIZON_TARGET_RGB
            );
        }

        float blendFactor = FogHorizonBlendMath.blendFactorFromPercent(settings.horizonBlendPercent());
        if (!usedDirectionalTwilight && level.dimension() == Level.OVERWORLD) {
            float clampedPartial = Mth.clamp(partialTicks, 0.0F, 1.0F);
            float rain = level.getRainLevel(clampedPartial);
            float thunder = level.getThunderLevel(clampedPartial);
            double cloudCoverage = CloudNoiseManager.getEffectiveCoverage(level);
            float overcast = TwilightHorizonMath.overcastDamping(rain, thunder, cloudCoverage);
            float sunDirY = TwilightHorizonMath.sunDirY(level.getTimeOfDay(clampedPartial));
            float rawEnv = TwilightHorizonMath.twilightEnvelope(sunDirY);
            float drama = TwilightHorizonMath.sanitizeIntensity(TwilightHorizonRenderer.getIntensity());
            float dramaScale = drama <= 1.0F ? drama : 1.0F + (drama - 1.0F) * 0.14F;
            float twilightEnv = Mth.clamp(rawEnv * dramaScale * (1.0F - overcast * 0.28F), 0.0F, 1.0F);
            double timeOfDayTicks = resolveSmoothTimeOfDayTicks(level, clampedPartial);
            float morningMist = ScreenSpaceHorizonFogMath.morningMistDiffusion(
                    settings.timeOfDay(),
                    timeOfDayTicks,
                    twilightEnv,
                    rain
            );
            blendFactor = FogHorizonBlendMath.computeClearAirHorizonBlendFactor(
                    blendFactor,
                    sunDirY,
                    overcast,
                    morningMist,
                    rain,
                    thunder
            );
        }
        FogHorizonBlendMath.blendFogIntoHorizon(
                fogRed,
                fogGreen,
                fogBlue,
                SCRATCH_HORIZON_TARGET_RGB[0],
                SCRATCH_HORIZON_TARGET_RGB[1],
                SCRATCH_HORIZON_TARGET_RGB[2],
                blendFactor,
                outRgb
        );
        return true;
    }

    private static boolean isInCloserWaterFogBiome(LocalPlayer localPlayer) {
        Level level = localPlayer.level();
        BlockPos pos = localPlayer.blockPosition();
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        if (level != lastWaterBiomeLevel || x != lastWaterBiomeX || y != lastWaterBiomeY || z != lastWaterBiomeZ) {
            Holder<Biome> biome = level.getBiome(pos);
            lastCloserWaterFog = biome.is(BiomeTags.HAS_CLOSER_WATER_FOG);
            lastWaterBiomeLevel = level;
            lastWaterBiomeX = x;
            lastWaterBiomeY = y;
            lastWaterBiomeZ = z;
        }
        return lastCloserWaterFog;
    }

    public static boolean hasLastApplied() {
        return hasLastApplied;
    }

    public static float getLastAppliedStart() {
        return lastAppliedStart;
    }

    public static float getLastAppliedEnd() {
        return lastAppliedEnd;
    }

    public static FogEnvironment getLastAppliedEnvironment() {
        return lastAppliedEnvironment;
    }

    private static FogEnvironment resolveEnvironment(FogType fogType, @Nullable ClientLevel level) {
        if (fogType == FogType.WATER) {
            return FogEnvironment.WATER;
        }
        if (level != null) {
            if (level.dimension() == Level.NETHER) {
                return FogEnvironment.NETHER;
            }
            if (level.dimension() == Level.END) {
                return FogEnvironment.END;
            }
        }
        return FogEnvironment.TERRAIN;
    }

    private static FogShape toBlaze3dShape(FogShapeMode shapeMode) {
        return shapeMode == FogShapeMode.SPHERE ? FogShape.SPHERE : FogShape.CYLINDER;
    }

    private static FogShapeMode fromBlaze3dShape(@Nullable FogShape shape) {
        return shape == FogShape.CYLINDER ? FogShapeMode.CYLINDER : FogShapeMode.SPHERE;
    }
}
