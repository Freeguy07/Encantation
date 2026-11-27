package com.encantation.client.render;

import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.fog.FogControlSettings;
import com.encantation.fog.WaterLightFogMath;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Tracks the smoothed effective light level at the camera while submerged in water.
 *
 * <p>Uses an allocation-free 2x2x2 trilinear light probe around the camera that skips fully opaque
 * light-blocking blocks (preventing artificial darkening near walls or the seafloor), combined with
 * tick-rate exponential smoothing, continuous sky darkening (time of day, weather, moon phase),
 * block light, and Night Vision scaling.
 */
public final class WaterLightFogTracker {
    private static final double LIGHT_SMOOTH_ALPHA = 0.25D;

    private static final BlockPos.MutableBlockPos SAMPLE_POS = new BlockPos.MutableBlockPos();

    @Nullable
    private static ClientLevel lastTrackedLevel;
    @Nullable
    private static ResourceKey<Level> lastTrackedDimension;

    private static boolean hasTrackedLight;
    private static double prevRawSkyLight;
    private static double trackedRawSkyLight;
    private static double prevRawBlockLight;
    private static double trackedRawBlockLight;

    private static boolean hasFrameCache;
    @Nullable
    private static ClientLevel cachedFrameLevel;
    private static long cachedFrameGameTime = Long.MIN_VALUE;
    private static int cachedFramePartialBits;
    @Nullable
    private static Entity cachedFrameEntity;
    private static double cachedFrameEffectiveLight;

    private WaterLightFogTracker() {
    }

    public static void reset() {
        lastTrackedLevel = null;
        lastTrackedDimension = null;
        hasTrackedLight = false;
        prevRawSkyLight = WaterLightFogMath.MAX_LIGHT_LEVEL;
        trackedRawSkyLight = WaterLightFogMath.MAX_LIGHT_LEVEL;
        prevRawBlockLight = 0.0D;
        trackedRawBlockLight = 0.0D;
        invalidateFrameCache();
    }

    private static void invalidateFrameCache() {
        hasFrameCache = false;
        cachedFrameLevel = null;
        cachedFrameGameTime = Long.MIN_VALUE;
        cachedFramePartialBits = 0;
        cachedFrameEntity = null;
        cachedFrameEffectiveLight = WaterLightFogMath.MAX_LIGHT_LEVEL;
    }

    public static void onClientTick(@Nullable ClientLevel level, @Nullable Camera camera) {
        invalidateFrameCache();
        FogControlSettings settings = FogControlManager.getSettings();
        if (!settings.isWaterLightActive() || level == null || camera == null || camera.getFluidInCamera() != FogType.WATER) {
            reset();
            return;
        }
        resetIfDimensionChanged(level);
        updateTrackedLight(level, camera.getPosition(), false);
    }

    /**
     * Returns the smoothed effective light level in {@code [0.0, 15.0]} at the camera while underwater.
     * Seeds immediately on the first underwater frame so there is never a 1-frame flash, and caches
     * the computed result within the same render frame across fog color and fog distance hooks.
     */
    public static double sampleEffectiveLight(@Nullable Camera camera, @Nullable ClientLevel level, float partialTick) {
        if (camera == null || level == null || camera.getFluidInCamera() != FogType.WATER) {
            return WaterLightFogMath.MAX_LIGHT_LEVEL;
        }
        resetIfDimensionChanged(level);
        if (!hasTrackedLight) {
            updateTrackedLight(level, camera.getPosition(), true);
        }
        float clampedPartial = Mth.clamp(partialTick, 0.0F, 1.0F);
        long gameTime = level.getGameTime();
        int partialBits = Float.floatToRawIntBits(clampedPartial);
        Entity entity = camera.getEntity();
        if (hasFrameCache
                && cachedFrameLevel == level
                && cachedFrameGameTime == gameTime
                && cachedFramePartialBits == partialBits
                && cachedFrameEntity == entity) {
            return cachedFrameEffectiveLight;
        }

        double skyLight = Mth.lerp(clampedPartial, prevRawSkyLight, trackedRawSkyLight);
        double blockLight = Mth.lerp(clampedPartial, prevRawBlockLight, trackedRawBlockLight);

        double skyBrightness = 0.0D;
        if (level.dimensionType().hasSkyLight()) {
            float bloodMoonIntensity = BloodMoonManager.getClientIntensity(level, clampedPartial);
            float nightScale = MoonPhaseLightHelper.getClientNightScale(level, clampedPartial, bloodMoonIntensity);
            skyBrightness = level.getSkyDarken(clampedPartial) * nightScale;
        }

        double nightVision = 0.0D;
        if (entity instanceof LivingEntity living
                && living.hasEffect(MobEffects.NIGHT_VISION)
                && !living.hasEffect(MobEffects.DARKNESS)) {
            nightVision = GameRenderer.getNightVisionScale(living, clampedPartial);
        }

        double result = WaterLightFogMath.combineLightLevel(skyLight, skyBrightness, blockLight, nightVision);
        hasFrameCache = true;
        cachedFrameLevel = level;
        cachedFrameGameTime = gameTime;
        cachedFramePartialBits = partialBits;
        cachedFrameEntity = entity;
        cachedFrameEffectiveLight = result;
        return result;
    }

    private static void resetIfDimensionChanged(ClientLevel level) {
        ResourceKey<Level> dimension = level.dimension();
        if (level != lastTrackedLevel || dimension != lastTrackedDimension) {
            reset();
            lastTrackedLevel = level;
            lastTrackedDimension = dimension;
        }
    }

    private static void updateTrackedLight(ClientLevel level, Vec3 camPos, boolean immediateSeed) {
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
        double blockSum = 0.0D;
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
                    blockSum += w * level.getBrightness(LightLayer.BLOCK, SAMPLE_POS);
                    weightSum += w;
                }
            }
        }

        double rawSky;
        double rawBlock;
        if (weightSum > 1.0E-6D) {
            rawSky = skySum / weightSum;
            rawBlock = blockSum / weightSum;
        } else {
            SAMPLE_POS.set(Mth.floor(camPos.x), Mth.floor(camPos.y), Mth.floor(camPos.z));
            rawSky = level.getBrightness(LightLayer.SKY, SAMPLE_POS);
            rawBlock = level.getBrightness(LightLayer.BLOCK, SAMPLE_POS);
        }

        if (!hasTrackedLight || immediateSeed) {
            prevRawSkyLight = rawSky;
            trackedRawSkyLight = rawSky;
            prevRawBlockLight = rawBlock;
            trackedRawBlockLight = rawBlock;
            hasTrackedLight = true;
        } else {
            prevRawSkyLight = trackedRawSkyLight;
            trackedRawSkyLight = trackedRawSkyLight + (rawSky - trackedRawSkyLight) * LIGHT_SMOOTH_ALPHA;
            prevRawBlockLight = trackedRawBlockLight;
            trackedRawBlockLight = trackedRawBlockLight + (rawBlock - trackedRawBlockLight) * LIGHT_SMOOTH_ALPHA;
        }
    }
}
