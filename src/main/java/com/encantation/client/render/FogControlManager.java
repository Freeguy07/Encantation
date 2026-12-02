package com.encantation.client.render;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.config.EncantationConfig;
import com.encantation.fog.FogControlMath;
import com.encantation.fog.FogControlSettings;
import com.encantation.fog.FogEnvironment;
import com.encantation.fog.FogHorizonBlendMath;
import com.encantation.fog.FogShapeMode;
import com.encantation.fog.FogWeatherState;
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

        ClientLevel level = Minecraft.getInstance().level;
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
            timeOfDayTicks = (double) BloodMoonHelper.timeOfDay(level.getDayTime()) + clampedPartial;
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
            if (environment != FogEnvironment.WATER) {
                WATER_FOG_TRANSITION.recordNonWaterFog(RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd());
            } else {
                WATER_FOG_TRANSITION.onSurfaced();
            }
            hasLastApplied = false;
            return;
        }

        float appliedStart = SCRATCH_FOG_RESULT.start;
        float appliedEnd = SCRATCH_FOG_RESULT.end;
        if (environment == FogEnvironment.WATER) {
            WATER_FOG_TRANSITION.ensureSubmergedForFrame(appliedStart, appliedEnd, farPlaneDistance);
            appliedStart = WATER_FOG_TRANSITION.sampleStart(partialTick);
            appliedEnd = Math.max(WATER_FOG_TRANSITION.sampleEnd(partialTick), appliedStart + FogControlMath.MIN_FOG_SPAN);
        } else {
            WATER_FOG_TRANSITION.recordNonWaterFog(appliedStart, appliedEnd);
        }

        RenderSystem.setShaderFogStart(appliedStart);
        RenderSystem.setShaderFogEnd(appliedEnd);
        RenderSystem.setShaderFogShape(toBlaze3dShape(SCRATCH_FOG_RESULT.shape));

        lastAppliedStart = appliedStart;
        lastAppliedEnd = appliedEnd;
        lastAppliedEnvironment = environment;
        hasLastApplied = true;
    }

    private static final float[] SCRATCH_HORIZON_TARGET_RGB = new float[3];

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

        float sunriseR = 0.0F;
        float sunriseG = 0.0F;
        float sunriseB = 0.0F;
        float sunriseWeight = 0.0F;
        if (renderDistanceChunks >= 4) {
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

        float voidScale = ((float) camera.getPosition().y - (float) level.getMinBuildHeight())
                * level.getLevelData().getClearColorScale();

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

        float blendFactor = FogHorizonBlendMath.blendFactorFromPercent(settings.horizonBlendPercent());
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
}
