package com.encantation.client.render;

import net.minecraft.util.Mth;

/**
 * Pure math helpers and constants for volumetric gradient clouds, matching
 * Lezzlebit's Gradient Clouds shader curves and face shading.
 */
public final class GradientCloudMath {
    public static final float CLOUD_CELL_SIZE = 12.0F;
    public static final float CLOUD_THICKNESS = 13.0F;
    public static final float VANILLA_CLOUD_THICKNESS = 4.0F;
    public static final int CLOUD_GRID_RADIUS = 48;
    public static final int MIN_CLOUD_GRID_RADIUS = 4;
    public static final int MAX_CLOUD_GRID_RADIUS = 172;
    public static final float CLOUD_FADE_START_MULTIPLIER = 3.2F;
    public static final float CLOUD_RENDER_DISTANCE_MULTIPLIER = 4.0F;
    public static final float CLOUD_FAR_CLIP_SAFE_MULTIPLIER = 4.0F;
    public static final float CLOUD_FACE_ALPHA = 0.95F;
    public static final float VANILLA_CLOUD_FACE_ALPHA = 0.8F;
    public static final float GRADIENT_FOG_BLEND = 0.5F;
    public static final float VANILLA_FOG_BLEND = 0.0F;
    public static final int CLOUD_OCCUPANCY_ALPHA_THRESHOLD = 26;

    // Vanilla directional shading
    public static final float VANILLA_SHADE_TOP = 1.0F;
    public static final float VANILLA_SHADE_WEST_EAST = 0.9F;
    public static final float VANILLA_SHADE_NORTH_SOUTH = 0.8F;
    public static final float VANILLA_SHADE_BOTTOM = 0.7F;

    // Softened directional shading: 0.5 * vanillaFaceShade + 0.5
    public static final float SHADE_TOP = softenFaceShade(VANILLA_SHADE_TOP);
    public static final float SHADE_WEST_EAST = softenFaceShade(VANILLA_SHADE_WEST_EAST);
    public static final float SHADE_NORTH_SOUTH = softenFaceShade(VANILLA_SHADE_NORTH_SOUTH);
    public static final float SHADE_BOTTOM = softenFaceShade(VANILLA_SHADE_BOTTOM);

    public static final float CLOUD_DRIFT_SPEED = 0.03F;
    public static final float HIGH_CLOUD_SPEED_MULTIPLIER = 1.5F;
    public static final float HIGH_CLOUD_ALPHA_MULTIPLIER = 0.55F;
    public static final double HIGH_CLOUD_COVERAGE_MULTIPLIER = 0.5D;
    public static final long HIGH_CLOUD_SEED_SALT = 0x5A3C9E1B7F2D4A85L;
    public static final int HIGH_CLOUD_TEXTURE_CELL_OFFSET = 64;

    // Celestial cloud backlight highlight colors and curves
    public static final float SUN_HIGHLIGHT_NOON_R = 1.0F;
    public static final float SUN_HIGHLIGHT_NOON_G = 0.95F;
    public static final float SUN_HIGHLIGHT_NOON_B = 0.78F;
    public static final float SUN_HIGHLIGHT_HORIZON_R = 1.0F;
    public static final float SUN_HIGHLIGHT_HORIZON_G = 0.85F;
    public static final float SUN_HIGHLIGHT_HORIZON_B = 0.62F;
    public static final float MOON_HIGHLIGHT_R = 0.66F;
    public static final float MOON_HIGHLIGHT_G = 0.82F;
    public static final float MOON_HIGHLIGHT_B = 1.0F;
    public static final float BLOOD_MOON_HIGHLIGHT_R = 1.0F;
    public static final float BLOOD_MOON_HIGHLIGHT_G = 0.18F;
    public static final float BLOOD_MOON_HIGHLIGHT_B = 0.14F;
    public static final float MOON_HIGHLIGHT_MAX_STRENGTH = 0.70F;
    public static final float MOON_HIGHLIGHT_MIN_PHASE_FACTOR = 0.05F;
    public static final float MOON_HIGHLIGHT_PHASE_EXPONENT = 1.35F;
    public static final float CELESTIAL_HORIZON_FADE_MIN_Y = -0.15F;
    public static final float CELESTIAL_HORIZON_FADE_MAX_Y = 0.10F;
    public static final float CELESTIAL_WIDE_FALLOFF_POWER = 5.0F;
    public static final float CELESTIAL_CORE_FALLOFF_POWER = 18.0F;

    private GradientCloudMath() {
    }

    public static float softenFaceShade(float vanillaShade) {
        return vanillaShade * 0.5F + 0.5F;
    }

    /**
     * Wraps a signed cloud grid coordinate into {@code [0, size)}.
     */
    public static int wrapCellCoord(int coord, int size) {
        return Math.floorMod(coord, size);
    }

    /**
     * Computes horizontal cloud drift in world blocks for a layer with the given speed multiplier.
     */
    public static double cloudDriftBlocks(int ticks, float partialTick, float speedMultiplier) {
        return ((double) ticks + (double) partialTick) * (double) CLOUD_DRIFT_SPEED * (double) speedMultiplier;
    }

    /**
     * Derives a deterministic distinct seed for the high-altitude cloud layer from the primary layer's seed.
     */
    public static long highCloudSeed(long baseSeed) {
        return baseSeed ^ HIGH_CLOUD_SEED_SALT;
    }

    /**
     * Computes the high-altitude cloud layer's coverage as half of the base cloud layer's coverage.
     */
    public static double highCloudCoverage(double baseCoverage) {
        if (!Double.isFinite(baseCoverage) || baseCoverage <= 0.0D) {
            return 0.0D;
        }
        return baseCoverage * HIGH_CLOUD_COVERAGE_MULTIPLIER;
    }

    /**
     * Returns whether the high-altitude cloud layer should be rendered above the primary cloud layer.
     */
    public static boolean shouldRenderHighLayer(float primaryCloudHeight, float highCloudHeight) {
        return !Float.isNaN(primaryCloudHeight)
                && !Float.isNaN(highCloudHeight)
                && highCloudHeight > primaryCloudHeight + 1.0F;
    }

    /**
     * Returns {@code true} when the high-altitude cloud layer is farther from the camera than the primary layer
     * and should therefore be drawn first for clean back-to-front translucent blending.
     */
    public static boolean drawHighLayerFirst(double camY, float primaryCloudHeight, float highCloudHeight) {
        double midpointY = ((double) primaryCloudHeight + (double) highCloudHeight) * 0.5D;
        return camY < midpointY;
    }

    /**
     * Returns {@code true} when the primary (bottom) cloud layer should pre-populate the depth
     * buffer ahead of the high-altitude layer so second-layer clouds are culled behind bottom-layer clouds.
     */
    public static boolean shouldCullHighLayerBehindPrimary(boolean drawHighFirst, boolean primaryReady, boolean highReady) {
        return drawHighFirst && primaryReady && highReady;
    }

    /**
     * Computes the world-space X component of the unit direction vector toward the sun,
     * matching Minecraft's sky rotation ({@code RY(-90°) * RX(timeOfDay * 360°)} applied to {@code (0, 1, 0)}).
     */
    public static float sunDirX(float timeOfDay) {
        return -Mth.sin(timeOfDay * Mth.TWO_PI);
    }

    /**
     * Computes the world-space Y component of the unit direction vector toward the sun.
     */
    public static float sunDirY(float timeOfDay) {
        return Mth.cos(timeOfDay * Mth.TWO_PI);
    }

    /**
     * Smooth Hermite interpolation matching GLSL {@code smoothstep(edge0, edge1, x)}.
     */
    public static float smoothstep(float edge0, float edge1, float x) {
        float denom = Math.max(edge1 - edge0, 1.0E-5F);
        float t = Mth.clamp((x - edge0) / denom, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    /**
     * Computes smooth horizon visibility in {@code [0, 1]} for a celestial body with vertical direction {@code dirY}.
     */
    public static float celestialHorizonVisibility(float dirY) {
        return smoothstep(CELESTIAL_HORIZON_FADE_MIN_Y, CELESTIAL_HORIZON_FADE_MAX_Y, dirY);
    }

    /**
     * Computes overall sun cloud-backlight strength in {@code [0, 1]}.
     */
    public static float sunHighlightStrength(float timeOfDay, float rainLevel, boolean hasNormalSky) {
        if (!hasNormalSky) {
            return 0.0F;
        }
        float horizon = celestialHorizonVisibility(sunDirY(timeOfDay));
        float weather = Mth.clamp(1.0F - rainLevel, 0.0F, 1.0F);
        return horizon * weather;
    }

    /**
     * Computes the moon-phase highlight multiplier in {@code [MOON_HIGHLIGHT_MIN_PHASE_FACTOR, 1.0]}
     * using a subtle opposition-weighted curve so Full Moon stays vivid while New Moon is barely noticeable.
     */
    public static float moonHighlightPhaseFactor(float moonBrightness) {
        float clamped = Mth.clamp(moonBrightness, 0.0F, 1.0F);
        float curved = (float) Math.pow(clamped, MOON_HIGHLIGHT_PHASE_EXPONENT);
        return MOON_HIGHLIGHT_MIN_PHASE_FACTOR + (1.0F - MOON_HIGHLIGHT_MIN_PHASE_FACTOR) * curved;
    }

    /**
     * Computes overall moon cloud-backlight strength in {@code [0, MOON_HIGHLIGHT_MAX_STRENGTH]},
     * scaled by moon phase via {@link #moonHighlightPhaseFactor(float)}.
     */
    public static float moonHighlightStrength(float timeOfDay, float rainLevel, float moonBrightness, boolean hasNormalSky) {
        if (!hasNormalSky) {
            return 0.0F;
        }
        float horizon = celestialHorizonVisibility(-sunDirY(timeOfDay));
        float weather = Mth.clamp(1.0F - rainLevel, 0.0F, 1.0F);
        float phaseFactor = moonHighlightPhaseFactor(moonBrightness);
        return horizon * weather * phaseFactor * MOON_HIGHLIGHT_MAX_STRENGTH;
    }

    /**
     * Computes the golden-yellow sun highlight RGB color into {@code outRgb} (length >= 3) without heap allocation,
     * warming slightly toward golden-amber near sunrise/sunset.
     */
    public static void sunHighlightColor(float sunDirY, float[] outRgb) {
        float elevation = smoothstep(0.0F, 0.45F, sunDirY);
        outRgb[0] = Mth.lerp(elevation, SUN_HIGHLIGHT_HORIZON_R, SUN_HIGHLIGHT_NOON_R);
        outRgb[1] = Mth.lerp(elevation, SUN_HIGHLIGHT_HORIZON_G, SUN_HIGHLIGHT_NOON_G);
        outRgb[2] = Mth.lerp(elevation, SUN_HIGHLIGHT_HORIZON_B, SUN_HIGHLIGHT_NOON_B);
    }

    /**
     * Computes the golden-yellow sun highlight RGB color, warming slightly toward golden-amber near sunrise/sunset.
     */
    public static float[] sunHighlightColor(float sunDirY) {
        float[] rgb = new float[3];
        sunHighlightColor(sunDirY, rgb);
        return rgb;
    }

    /**
     * Computes the moon highlight RGB color into {@code outRgb} (length >= 3) without heap allocation,
     * smoothly transitioning from silver-blue to crimson red as Blood Moon intensity increases.
     */
    public static void moonHighlightColor(float bloodMoonIntensity, float[] outRgb) {
        float t = Mth.clamp(bloodMoonIntensity, 0.0F, 1.0F);
        outRgb[0] = Mth.lerp(t, MOON_HIGHLIGHT_R, BLOOD_MOON_HIGHLIGHT_R);
        outRgb[1] = Mth.lerp(t, MOON_HIGHLIGHT_G, BLOOD_MOON_HIGHLIGHT_G);
        outRgb[2] = Mth.lerp(t, MOON_HIGHLIGHT_B, BLOOD_MOON_HIGHLIGHT_B);
    }

    /**
     * Computes the moon highlight RGB color, transitioning from silver-blue to crimson red during a Blood Moon.
     */
    public static float[] moonHighlightColor(float bloodMoonIntensity) {
        float[] rgb = new float[3];
        moonHighlightColor(bloodMoonIntensity, rgb);
        return rgb;
    }

    /**
     * CPU mirror of the angular backlight scattering factor in {@code gradient_clouds.fsh}
     * (keep powers {@code 5.0}, {@code 18.0} and weights {@code 0.60}, {@code 0.40} in sync with the fragment shader).
     */
    public static float celestialBacklightFactor(float alignmentDot) {
        if (alignmentDot <= 0.0F) {
            return 0.0F;
        }
        double aligned = Mth.clamp(alignmentDot, 0.0F, 1.0F);
        double wide = Math.pow(aligned, CELESTIAL_WIDE_FALLOFF_POWER);
        double core = Math.pow(aligned, CELESTIAL_CORE_FALLOFF_POWER);
        return Mth.clamp((float) (wide * 0.60D + core * 0.40D), 0.0F, 1.0F);
    }

    /**
     * CPU mirror of the camera-relative vertical alpha fade multiplier in {@code gradient_clouds.fsh}
     * (keep constants {@code 5.0}, {@code 10.0}, {@code 40.0} in sync with the fragment shader).
     */
    public static float verticalFadeAlpha(float cloudLocalY, float playerRelY, float cloudThickness) {
        float fadeDirection = Mth.clamp((playerRelY + 5.0F) / 10.0F, 0.0F, 1.0F);
        float fadeIntensity = Mth.clamp(Math.abs(playerRelY / 40.0F), 0.0F, 1.0F);

        float topFadeHeight = Mth.clamp(cloudLocalY / Math.max(cloudThickness, 0.001F), 0.0F, 1.0F);
        float bottomFadeHeight = 1.0F - topFadeHeight;
        float fadeHeight = Mth.lerp(fadeDirection, topFadeHeight, bottomFadeHeight);
        return Mth.lerp(fadeIntensity, 1.0F, fadeHeight);
    }

    /**
     * CPU mirror of the horizon distance fade multiplier in {@code gradient_clouds.fsh}.
     */
    public static float distanceFadeAlpha(float distance, float fadeStart, float fadeEnd) {
        float range = Math.max(fadeEnd - fadeStart, 1.0F);
        return 1.0F - Mth.clamp((distance - fadeStart) / range, 0.0F, 1.0F);
    }

    /**
     * Computes the maximum horizontal cloud render distance in blocks ({@code 4.0x} render distance,
     * keeping clouds solid to {@code 3.2x} and fading smoothly across the outer {@code 0.8x}).
     */
    public static float cloudDistanceBlocks(int renderDistanceChunks) {
        return cloudDistanceBlocks(renderDistanceChunks, renderDistanceChunks);
    }

    /**
     * Computes the maximum horizontal cloud render distance using the client's configured render distance,
     * bounded by {@code 4x} effective render distance and {@link #MAX_CLOUD_GRID_RADIUS}.
     */
    public static float cloudDistanceBlocks(int clientRenderDistanceChunks, int effectiveRenderDistanceChunks) {
        int clampedClient = Math.max(clientRenderDistanceChunks, 2);
        int clampedEffective = Math.max(effectiveRenderDistanceChunks, 2);
        float targetDistance = clampedClient * 16.0F * CLOUD_RENDER_DISTANCE_MULTIPLIER;
        float farClipSafeDistance = clampedEffective * 16.0F * CLOUD_FAR_CLIP_SAFE_MULTIPLIER;
        float maxMeshDistance = MAX_CLOUD_GRID_RADIUS * CLOUD_CELL_SIZE;
        return Math.min(Math.min(targetDistance, farClipSafeDistance), maxMeshDistance);
    }

    /**
     * Computes the distance in blocks where clouds begin smoothly fading toward the horizon
     * ({@code 3.2x} render distance, fading out smoothly to {@code 4.0x}).
     */
    public static float cloudFadeStartBlocks(int renderDistanceChunks) {
        return cloudFadeStartBlocks(renderDistanceChunks, renderDistanceChunks);
    }

    /**
     * Computes the fade-start distance using the client's configured render distance while always
     * preserving a smooth fade band before {@link #cloudDistanceBlocks(int, int)}.
     */
    public static float cloudFadeStartBlocks(int clientRenderDistanceChunks, int effectiveRenderDistanceChunks) {
        int clampedClient = Math.max(clientRenderDistanceChunks, 2);
        float targetFadeStart = clampedClient * 16.0F * CLOUD_FADE_START_MULTIPLIER;
        float fadeEnd = cloudDistanceBlocks(clientRenderDistanceChunks, effectiveRenderDistanceChunks);
        float maxFadeStart = fadeEnd * (CLOUD_FADE_START_MULTIPLIER / CLOUD_RENDER_DISTANCE_MULTIPLIER);
        return Math.min(targetFadeStart, maxFadeStart);
    }

    /**
     * Computes the cloud cell grid radius needed to cover {@link #cloudDistanceBlocks(int)} without edge clipping.
     */
    public static int cloudGridRadiusForRenderDistance(int renderDistanceChunks) {
        return cloudGridRadiusForRenderDistance(renderDistanceChunks, renderDistanceChunks);
    }

    /**
     * Computes the cloud cell grid radius needed to cover {@link #cloudDistanceBlocks(int, int)} without edge clipping.
     */
    public static int cloudGridRadiusForRenderDistance(int clientRenderDistanceChunks, int effectiveRenderDistanceChunks) {
        float maxDistance = cloudDistanceBlocks(clientRenderDistanceChunks, effectiveRenderDistanceChunks);
        int requiredRadius = Mth.ceil(maxDistance / CLOUD_CELL_SIZE);
        return Mth.clamp(requiredRadius, MIN_CLOUD_GRID_RADIUS, MAX_CLOUD_GRID_RADIUS);
    }
}
