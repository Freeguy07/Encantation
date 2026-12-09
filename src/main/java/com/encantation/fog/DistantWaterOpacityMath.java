package com.encantation.fog;

import com.encantation.client.render.TwilightHorizonMath;
import net.minecraft.util.Mth;

/**
 * Pure, allocation-free math helper for Encantation's distance-based water opacity in the
 * Overworld screen-space horizon depth fog post-pass ({@code encantation:horizon_depth_fog}).
 *
 * <p>Free of Minecraft client rendering static initialization so distance ramps, water-column
 * thickness attenuation, grazing-angle Fresnel weighting, and time-of-day/weather/Blood Moon
 * deep-water body color can be unit-tested directly with JUnit 5 and kept synchronized with
 * {@code horizon_depth_fog.fsh}.</p>
 */
public final class DistantWaterOpacityMath {
    public static final boolean DEFAULT_ENABLED = true;

    public static final double MIN_FRESNEL_STRENGTH = 0.0D;
    public static final double MAX_FRESNEL_STRENGTH = 1.0D;
    public static final double DEFAULT_FRESNEL_STRENGTH = 0.50D;

    /**
     * Upper bound on grazing-angle sky reflection weight at full Fresnel strength ({@code 1.0}),
     * keeping distant oceans softly atmospheric rather than mirror-like or glossy.
     */
    public static final float MAX_FRESNEL_REFLECTANCE = 0.45F;

    /**
     * Ray-path water-column thickness range (in blocks) at close-to-mid distance where opacity
     * transitions from clear shorelines/puddles ({@code <= 1.2}) to opaque deep water ({@code >= 5.0}).
     * Tightens smoothly with distance toward {@code [0.20, 1.50]} so tall kelp tips near the water
     * surface in far oceans hide cleanly ahead of chunk cutoffs while beaches stay clear.
     */
    public static final float MIN_WATER_THICKNESS_BLOCKS = 1.2F;
    public static final float MAX_WATER_THICKNESS_BLOCKS = 5.0F;
    public static final float FAR_MIN_WATER_THICKNESS_BLOCKS = 0.20F;
    public static final float FAR_MAX_WATER_THICKNESS_BLOCKS = 1.50F;

    /**
     * Distance bounds (in blocks) used to place the water-opacity transition well ahead of
     * render-distance chunk cutoffs without clouding nearby swimming or coastal builds.
     */
    public static final float BASE_START_MAX_BLOCKS = 28.0F;
    public static final float BASE_END_MAX_BLOCKS = 112.0F;
    public static final float MIN_RAMP_SPAN_BLOCKS = 24.0F;

    // Deep-water channel absorption relative to vanilla water biome tint so midday deep oceans
    // match vanilla translucent water over a dark ocean floor without bright or dark seams.
    private static final float DEEP_BODY_R_SCALE = 0.52F;
    private static final float DEEP_BODY_G_SCALE = 0.58F;
    private static final float DEEP_BODY_B_SCALE = 0.64F;

    private DistantWaterOpacityMath() {
    }

    public static double sanitizeFresnelStrength(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_FRESNEL_STRENGTH;
        }
        return Mth.clamp(value, MIN_FRESNEL_STRENGTH, MAX_FRESNEL_STRENGTH);
    }

    /**
     * Computes {@code [waterOpacityStart, waterOpacityEnd]} in blocks for the current resolved
     * terrain fog end distance and writes them into {@code outStartEnd[0..1]}.
     */
    public static void computeOpacityRange(float fogEnd, float[] outStartEnd) {
        if (!Float.isFinite(fogEnd) || fogEnd <= 1.0F) {
            outStartEnd[0] = 0.0F;
            outStartEnd[1] = 1.0F;
            return;
        }
        float start = Math.min(BASE_START_MAX_BLOCKS, fogEnd * 0.25F);
        float desiredEnd = Math.min(Math.max(start + MIN_RAMP_SPAN_BLOCKS, fogEnd * 0.60F), BASE_END_MAX_BLOCKS);
        float maxBeforeCutoff = Math.max(fogEnd * 0.90F, start + 1.0F);
        float end = Math.max(Math.min(desiredEnd, maxBeforeCutoff), start + 1.0F);
        outStartEnd[0] = start;
        outStartEnd[1] = end;
    }

    /**
     * Smooth distance opacity ramp in {@code [0, 1]} from {@code startDist} to {@code endDist}.
     */
    public static float distanceOpacityFactor(float surfaceDistance, float startDist, float endDist) {
        if (!Float.isFinite(surfaceDistance) || !Float.isFinite(startDist) || !Float.isFinite(endDist)) {
            return 0.0F;
        }
        if (endDist <= startDist + 1.0E-4F) {
            return surfaceDistance >= endDist ? 1.0F : 0.0F;
        }
        return TwilightHorizonMath.smoothstep(startDist, endDist, surfaceDistance);
    }

    /**
     * Smooth water-column ray-thickness attenuation in {@code [0, 1]} at near-to-mid distance
     * ({@code distRamp == 0}) so shallow shorelines, beaches, and 1-block puddles remain clear.
     */
    public static float waterColumnThicknessFactor(float rayThicknessBlocks) {
        return waterColumnThicknessFactor(rayThicknessBlocks, 0.0F);
    }

    /**
     * Distance-adaptive water-column ray-thickness attenuation in {@code [0, 1]} synchronized with
     * {@code horizon_depth_fog.fsh}. Keeps near-to-mid shorelines clear while ensuring tall kelp
     * tips near the water surface in distant oceans turn fully opaque before chunk cutoffs.
     */
    public static float waterColumnThicknessFactor(float rayThicknessBlocks, float distRamp) {
        if (!Float.isFinite(rayThicknessBlocks) || rayThicknessBlocks <= 0.0F) {
            return 0.0F;
        }
        float d = clamp01(distRamp);
        float minThickness = Mth.lerp(d, MIN_WATER_THICKNESS_BLOCKS, FAR_MIN_WATER_THICKNESS_BLOCKS);
        float maxThickness = Mth.lerp(d, MAX_WATER_THICKNESS_BLOCKS, FAR_MAX_WATER_THICKNESS_BLOCKS);
        return TwilightHorizonMath.smoothstep(minThickness, maxThickness, rayThicknessBlocks);
    }

    /**
     * Restrained Schlick-style grazing-angle Fresnel sky reflection weight in
     * {@code [0.0, MAX_FRESNEL_REFLECTANCE]}, scaled by user {@code fresnelStrength} in {@code [0, 1]}.
     * Returns strictly {@code 0.0} when {@code fresnelStrength == 0.0} for purely matte vanilla-style water.
     */
    public static float grazingFresnelFactor(float absViewDirY, float fresnelStrength) {
        float strength = clamp01(fresnelStrength);
        if (strength <= 1.0E-5F) {
            return 0.0F;
        }
        float oneMinusCos = 1.0F - clamp01(absViewDirY);
        float f2 = oneMinusCos * oneMinusCos;
        float f4 = f2 * f2;
        return clamp01(f4 * MAX_FRESNEL_REFLECTANCE * strength);
    }

    /**
     * Computes final water-surface opacity blend factor in {@code [0, 1]}, combining distance ramp,
     * distance-adaptive water-column depth attenuation, gentle grazing-angle boost, horizontal
     * surface mask, and cave sky exposure.
     */
    public static float computeWaterOpacity(
            float surfaceDistance,
            float startDist,
            float endDist,
            float rayThicknessBlocks,
            float absViewDirY,
            float horizontalMask,
            float skyExposure
    ) {
        float exposure = clamp01(skyExposure);
        float horiz = clamp01(horizontalMask);
        if (exposure <= 1.0E-4F || horiz <= 1.0E-4F) {
            return 0.0F;
        }
        float distRamp = distanceOpacityFactor(surfaceDistance, startDist, endDist);
        if (distRamp <= 1.0E-4F) {
            return 0.0F;
        }
        float thicknessRamp = waterColumnThicknessFactor(rayThicknessBlocks, distRamp);
        if (thicknessRamp <= 1.0E-4F) {
            return 0.0F;
        }
        float oneMinusCos = 1.0F - clamp01(absViewDirY);
        float grazingBoost = 1.0F + 0.25F * (oneMinusCos * oneMinusCos * oneMinusCos);
        return clamp01(distRamp * thicknessRamp * grazingBoost) * horiz * exposure;
    }

    /**
     * Convenience overload accepting a packed {@code 0xRRGGBB} biome/Blood Moon water color integer.
     */
    public static void computeDeepWaterBodyColorInto(
            int packedBiomeWaterRgb,
            float skyDarken,
            float nightLightScale,
            float rainLevel,
            float cloudyLevel,
            float bloodMoonIntensity,
            float nightVisionScale,
            float voidScale,
            float bossColorModifier,
            float[] outRgb
    ) {
        float biomeR = ((packedBiomeWaterRgb >> 16) & 0xFF) / 255.0F;
        float biomeG = ((packedBiomeWaterRgb >> 8) & 0xFF) / 255.0F;
        float biomeB = (packedBiomeWaterRgb & 0xFF) / 255.0F;
        computeDeepWaterBodyColorInto(
                biomeR, biomeG, biomeB,
                skyDarken, nightLightScale, rainLevel, cloudyLevel,
                bloodMoonIntensity, nightVisionScale, voidScale, bossColorModifier,
                outRgb
        );
    }

    /**
     * Computes the lit deep-water body RGB color in {@code [0, 1]} from biome/Blood Moon water tint,
     * Overworld sky darkness & lunar night brightness, weather overcast/rain, Night Vision, void,
     * and boss darkening.
     */
    public static void computeDeepWaterBodyColorInto(
            float biomeR,
            float biomeG,
            float biomeB,
            float skyDarken,
            float nightLightScale,
            float rainLevel,
            float cloudyLevel,
            float bloodMoonIntensity,
            float nightVisionScale,
            float voidScale,
            float bossColorModifier,
            float[] outRgb
    ) {
        float r = clamp01(biomeR) * DEEP_BODY_R_SCALE;
        float g = clamp01(biomeG) * DEEP_BODY_G_SCALE;
        float b = clamp01(biomeB) * DEEP_BODY_B_SCALE;

        float skyBright = clamp01(clamp01(skyDarken) * clamp01(nightLightScale));
        float lightScale = 0.03F + 0.97F * (float) Math.pow(skyBright, 0.95D);

        float nv = clamp01(nightVisionScale);
        if (nv > 0.0F) {
            lightScale = Mth.lerp(nv * 0.75F, lightScale, Math.max(lightScale, 0.65F));
        }

        float clampedVoid = clamp01(voidScale);
        float voidAtten = clampedVoid * clampedVoid;
        float bossAtten = clamp01(1.0F - clamp01(bossColorModifier) * 0.45F);
        float totalScale = clamp01(lightScale * voidAtten * bossAtten);

        r *= totalScale;
        g *= totalScale;
        b *= totalScale;

        float rain = clamp01(rainLevel);
        float cloudy = clamp01(cloudyLevel);
        float blood = clamp01(bloodMoonIntensity);
        float overcast = clamp01(rain * 0.85F + cloudy * 0.25F);
        float desatWeight = overcast * 0.28F * (1.0F - blood * 0.65F);
        float rainDim = 1.0F - rain * 0.12F;

        float luma = r * 0.299F + g * 0.587F + b * 0.114F;
        outRgb[0] = clamp01(Mth.lerp(desatWeight, r, luma) * rainDim);
        outRgb[1] = clamp01(Mth.lerp(desatWeight, g, luma) * rainDim);
        outRgb[2] = clamp01(Mth.lerp(desatWeight, b, luma) * rainDim);
    }

    /**
     * CPU mirror of {@code horizon_depth_fog.fsh}'s pre-fog water-opacity compositing step.
     */
    public static void evaluateWaterSurfaceCompositeInto(
            float sceneR,
            float sceneG,
            float sceneB,
            float bodyR,
            float bodyG,
            float bodyB,
            float reflectedSkyR,
            float reflectedSkyG,
            float reflectedSkyB,
            float waterOpacity,
            float fresnelWeight,
            float directionalWeight,
            float[] outRgb
    ) {
        float opacity = clamp01(waterOpacity);
        if (opacity <= 1.0E-4F) {
            outRgb[0] = clamp01(sceneR);
            outRgb[1] = clamp01(sceneG);
            outRgb[2] = clamp01(sceneB);
            return;
        }
        float effectiveFresnel = clamp01(fresnelWeight * clamp01(directionalWeight));
        float targetR = Mth.lerp(effectiveFresnel, clamp01(bodyR), clamp01(reflectedSkyR));
        float targetG = Mth.lerp(effectiveFresnel, clamp01(bodyG), clamp01(reflectedSkyG));
        float targetB = Mth.lerp(effectiveFresnel, clamp01(bodyB), clamp01(reflectedSkyB));

        outRgb[0] = clamp01(Mth.lerp(opacity, clamp01(sceneR), targetR));
        outRgb[1] = clamp01(Mth.lerp(opacity, clamp01(sceneG), targetG));
        outRgb[2] = clamp01(Mth.lerp(opacity, clamp01(sceneB), targetB));
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v) || v <= 0.0F) {
            return 0.0F;
        }
        return Math.min(v, 1.0F);
    }
}
