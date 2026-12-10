package com.encantation.fog;

import net.minecraft.util.Mth;

import javax.annotation.Nullable;

/**
 * Pure, allocation-free math helper for Encantation's distance-based water opacity in the
 * Overworld screen-space horizon depth fog post-pass ({@code encantation:horizon_depth_fog}).
 *
 * <p>Syncs water opacity directly to {@link com.encantation.client.render.FogControlManager}'s
 * live {@code FogStart}, {@code FogEnd}, and {@code FogShape} by evaluating the exact terrain fog
 * curve from {@link ScreenSpaceHorizonFogMath} at the reconstructed underwater seabed position
 * ({@code seabedOffset}). Free of Minecraft client rendering static initialization so it can be
 * unit-tested directly with JUnit 5 and kept synchronized with {@code horizon_depth_fog.fsh}.</p>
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
     * Linear world-distance separation (in blocks) required between the water surface and the
     * reconstructed opaque seabed to filter coplanar depth jitter while preserving translucent
     * detection at 100-250+ blocks.
     */
    public static final float MIN_LINEAR_WATER_DEPTH_DIFF = 0.08F;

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
     * Computes fog-matched water opacity in {@code [0, 1]} at the reconstructed underwater seabed
     * position {@code (seabedDx, seabedDy, seabedDz)} using the exact live terrain fog curve
     * ({@code fogStart}, {@code fogEnd}, {@code fogShape}).
     *
     * <p>When {@code isOpaqueSkyVoid} is {@code true} ({@code opaqueDepth >= 0.99999}, ray exiting
     * loaded chunks behind water), evaluates the seabed fog factor to {@code 1.0}.</p>
     */
    public static float computeSeabedWaterOpacity(
            float seabedDx,
            float seabedDy,
            float seabedDz,
            float fogStart,
            float fogEnd,
            @Nullable FogShapeMode fogShape,
            boolean isOpaqueSkyVoid,
            float horizontalMask,
            float skyExposure
    ) {
        float exposure = clamp01(skyExposure);
        float horiz = clamp01(horizontalMask);
        if (exposure <= 1.0E-4F || horiz <= 1.0E-4F) {
            return 0.0F;
        }
        if (isOpaqueSkyVoid) {
            return horiz * exposure;
        }
        float seabedFogDist = ScreenSpaceHorizonFogMath.computeFogDistance(seabedDx, seabedDy, seabedDz, fogShape);
        return computeSeabedWaterOpacity(seabedFogDist, fogStart, fogEnd, false, horiz, exposure);
    }

    /**
     * Computes fog-matched water opacity in {@code [0, 1]} from a precomputed {@code seabedFogDist}
     * (matching the active {@link FogShapeMode}), synchronized with {@code horizon_depth_fog.fsh}.
     */
    public static float computeSeabedWaterOpacity(
            float seabedFogDist,
            float fogStart,
            float fogEnd,
            boolean isOpaqueSkyVoid,
            float horizontalMask,
            float skyExposure
    ) {
        float exposure = clamp01(skyExposure);
        float horiz = clamp01(horizontalMask);
        if (exposure <= 1.0E-4F || horiz <= 1.0E-4F) {
            return 0.0F;
        }
        float seabedFogFactor = isOpaqueSkyVoid
                ? 1.0F
                : ScreenSpaceHorizonFogMath.computeFogFactor(seabedFogDist, fogStart, fogEnd);
        return clamp01(seabedFogFactor) * horiz * exposure;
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
