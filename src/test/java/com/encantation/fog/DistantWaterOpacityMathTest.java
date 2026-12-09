package com.encantation.fog;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DistantWaterOpacityMathTest {

    private static final int VANILLA_OCEAN_TINT = 0x3F76E4;
    private static final int WARM_OCEAN_TINT = 0x43D5EE;
    private static final int BLOOD_MOON_WATER_TINT = 0x5A0D10;

    @Test
    void opacityRangePlacesTransitionWellAheadOfChunkCutoffAcrossRenderDistances() {
        float[] range = new float[2];

        // 12-chunk render distance (192 blocks)
        DistantWaterOpacityMath.computeOpacityRange(192.0F, range);
        assertEquals(28.0F, range[0], 1.0E-4F);
        assertEquals(112.0F, range[1], 1.0E-4F);
        assertTrue(range[1] < 192.0F);

        // 32-chunk render distance (512 blocks) stays capped at 28..112
        DistantWaterOpacityMath.computeOpacityRange(512.0F, range);
        assertEquals(28.0F, range[0], 1.0E-4F);
        assertEquals(112.0F, range[1], 1.0E-4F);

        // 8-chunk render distance (128 blocks)
        DistantWaterOpacityMath.computeOpacityRange(128.0F, range);
        assertEquals(28.0F, range[0], 1.0E-4F);
        assertEquals(76.8F, range[1], 1.0E-3F);

        // 4-chunk render distance (64 blocks)
        DistantWaterOpacityMath.computeOpacityRange(64.0F, range);
        assertEquals(16.0F, range[0], 1.0E-4F);
        assertEquals(40.0F, range[1], 1.0E-4F);
        assertTrue(range[1] < 64.0F);

        // Very short stormy fog (32 blocks) still completes before fogEnd
        DistantWaterOpacityMath.computeOpacityRange(32.0F, range);
        assertEquals(8.0F, range[0], 1.0E-4F);
        assertTrue(range[1] > range[0] && range[1] <= 32.0F * 0.90F + 1.0E-3F);

        // Degenerate / non-finite fogEnd stays safe
        DistantWaterOpacityMath.computeOpacityRange(Float.NaN, range);
        assertTrue(Float.isFinite(range[0]) && Float.isFinite(range[1]) && range[1] > range[0]);
    }

    @Test
    void distanceOpacityRampIsSmoothAndMonotonic() {
        assertEquals(0.0F, DistantWaterOpacityMath.distanceOpacityFactor(0.0F, 28.0F, 112.0F), 1.0E-5F);
        assertEquals(0.0F, DistantWaterOpacityMath.distanceOpacityFactor(28.0F, 28.0F, 112.0F), 1.0E-5F);
        assertEquals(1.0F, DistantWaterOpacityMath.distanceOpacityFactor(112.0F, 28.0F, 112.0F), 1.0E-5F);
        assertEquals(1.0F, DistantWaterOpacityMath.distanceOpacityFactor(180.0F, 28.0F, 112.0F), 1.0E-5F);

        float prev = 0.0F;
        for (float d = 30.0F; d <= 112.0F; d += 4.0F) {
            float cur = DistantWaterOpacityMath.distanceOpacityFactor(d, 28.0F, 112.0F);
            assertTrue(cur >= prev - 1.0E-6F, "Expected monotonic ramp at d=" + d);
            prev = cur;
        }
        assertEquals(0.5F, DistantWaterOpacityMath.distanceOpacityFactor(70.0F, 28.0F, 112.0F), 1.0E-4F);
        assertEquals(0.0F, DistantWaterOpacityMath.distanceOpacityFactor(Float.NaN, 28.0F, 112.0F), 1.0E-5F);
    }

    @Test
    void waterColumnThicknessKeepsShorelinesClearAndHidesDistantTallKelp() {
        // Near-to-mid distance (distRamp = 0): shallow 1-block beaches and puddles stay clear
        assertEquals(0.0F, DistantWaterOpacityMath.waterColumnThicknessFactor(0.0F), 1.0E-5F);
        assertEquals(0.0F, DistantWaterOpacityMath.waterColumnThicknessFactor(1.0F), 1.0E-5F);
        assertEquals(0.0F, DistantWaterOpacityMath.waterColumnThicknessFactor(1.2F), 1.0E-5F);

        float mid = DistantWaterOpacityMath.waterColumnThicknessFactor(3.1F);
        assertEquals(0.5F, mid, 1.0E-4F);

        assertEquals(1.0F, DistantWaterOpacityMath.waterColumnThicknessFactor(5.0F), 1.0E-5F);
        assertEquals(1.0F, DistantWaterOpacityMath.waterColumnThicknessFactor(24.0F), 1.0E-5F);
        assertEquals(0.0F, DistantWaterOpacityMath.waterColumnThicknessFactor(-2.0F), 1.0E-5F);

        // Far ocean (distRamp = 1.0): tall kelp tips 1.5+ blocks along the view ray hide completely
        assertEquals(0.0F, DistantWaterOpacityMath.waterColumnThicknessFactor(0.15F, 1.0F), 1.0E-5F);
        assertEquals(1.0F, DistantWaterOpacityMath.waterColumnThicknessFactor(1.5F, 1.0F), 1.0E-5F);
        assertEquals(1.0F, DistantWaterOpacityMath.waterColumnThicknessFactor(2.5F, 1.0F), 1.0E-5F);
    }

    @Test
    void grazingFresnelIsRestrainedAndZeroInMatteMode() {
        // Matte vanilla mode (fresnelStrength == 0)
        assertEquals(0.0F, DistantWaterOpacityMath.grazingFresnelFactor(0.0F, 0.0F), 1.0E-6F);
        assertEquals(0.0F, DistantWaterOpacityMath.grazingFresnelFactor(0.1F, 0.0F), 1.0E-6F);

        // Straight down (absViewDirY == 1.0) has zero Fresnel
        assertEquals(0.0F, DistantWaterOpacityMath.grazingFresnelFactor(1.0F, 1.0F), 1.0E-6F);

        // Grazing angle bounded at MAX_FRESNEL_REFLECTANCE (0.45) at full strength
        float maxGrazing = DistantWaterOpacityMath.grazingFresnelFactor(0.0F, 1.0F);
        assertEquals(DistantWaterOpacityMath.MAX_FRESNEL_REFLECTANCE, maxGrazing, 1.0E-5F);

        // Default strength (0.50) produces subtle half-max grazing tint
        float defaultGrazing = DistantWaterOpacityMath.grazingFresnelFactor(0.05F, (float) DistantWaterOpacityMath.DEFAULT_FRESNEL_STRENGTH);
        assertTrue(defaultGrazing > 0.10F && defaultGrazing < 0.25F);

        // Monotonically increases as viewing angle becomes shallower
        float steep = DistantWaterOpacityMath.grazingFresnelFactor(0.75F, 1.0F);
        float medium = DistantWaterOpacityMath.grazingFresnelFactor(0.35F, 1.0F);
        float shallow = DistantWaterOpacityMath.grazingFresnelFactor(0.08F, 1.0F);
        assertTrue(steep < medium && medium < shallow && shallow <= DistantWaterOpacityMath.MAX_FRESNEL_REFLECTANCE);
    }

    @Test
    void waterOpacityRespectsDistanceThicknessHorizonMaskCaveExposureAndGrazingBoost() {
        // Nearby water (< 28m) stays crystal clear even in deep ocean at grazing angle
        assertEquals(0.0F, DistantWaterOpacityMath.computeWaterOpacity(20.0F, 28.0F, 112.0F, 15.0F, 0.05F, 1.0F, 1.0F), 1.0E-5F);

        // Shallow shoreline edge stays clear even at mid distance
        assertEquals(0.0F, DistantWaterOpacityMath.computeWaterOpacity(45.0F, 28.0F, 112.0F, 0.9F, 0.25F, 1.0F, 1.0F), 1.0E-5F);

        // Distant tall kelp tip (2.0 blocks ray thickness at 120m) turns fully opaque
        assertEquals(1.0F, DistantWaterOpacityMath.computeWaterOpacity(120.0F, 28.0F, 112.0F, 2.0F, 0.30F, 1.0F, 1.0F), 1.0E-5F);

        // Vertical glass pane (horizontalMask == 0) is untouched
        assertEquals(0.0F, DistantWaterOpacityMath.computeWaterOpacity(90.0F, 28.0F, 112.0F, 12.0F, 0.10F, 0.0F, 1.0F), 1.0E-5F);

        // Deep underground cave (skyExposure == 0) is untouched
        assertEquals(0.0F, DistantWaterOpacityMath.computeWaterOpacity(90.0F, 28.0F, 112.0F, 12.0F, 0.10F, 1.0F, 0.0F), 1.0E-5F);

        // Deep distant ocean reaches full opacity
        assertEquals(1.0F, DistantWaterOpacityMath.computeWaterOpacity(112.0F, 28.0F, 112.0F, 10.0F, 0.20F, 1.0F, 1.0F), 1.0E-5F);

        // Grazing angle gently boosts mid-range opacity relative to steep angle
        float steepMid = DistantWaterOpacityMath.computeWaterOpacity(65.0F, 28.0F, 112.0F, 10.0F, 0.80F, 1.0F, 1.0F);
        float shallowMid = DistantWaterOpacityMath.computeWaterOpacity(65.0F, 28.0F, 112.0F, 10.0F, 0.08F, 1.0F, 1.0F);
        assertTrue(shallowMid > steepMid && shallowMid <= 1.0F);
    }

    @Test
    void deepWaterBodyColorTracksTimeOfDayMoonPhaseWeatherBloodMoonAndNightVision() {
        float[] midday = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, midday
        );
        // Deep blue vanilla ocean tone (B > G > R)
        assertTrue(midday[2] > midday[1] && midday[1] > midday[0]);
        assertTrue(midday[2] > 0.45F && midday[2] < 0.65F);

        // Warm ocean preserves turquoise brightness
        float[] warm = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                WARM_OCEAN_TINT, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, warm
        );
        assertTrue(warm[1] > midday[1] * 1.4F && warm[2] > warm[0] * 2.0F);

        // Midnight full moon is deep dark navy
        float[] fullMoonNight = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 0.20F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, fullMoonNight
        );
        assertTrue(fullMoonNight[2] < midday[2] * 0.30F);
        assertTrue(fullMoonNight[2] > fullMoonNight[0]);

        // Midnight new moon is near-black charcoal-navy (never glowing blue)
        float[] newMoonNight = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 0.20F, 0.15F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, newMoonNight
        );
        assertTrue(newMoonNight[2] < fullMoonNight[2] * 0.40F);
        assertTrue(newMoonNight[2] < 0.05F);

        // Night Vision lifts pitch-dark new moon ocean gently
        float[] nightVision = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 0.20F, 0.15F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, nightVision
        );
        assertTrue(nightVision[2] > newMoonNight[2] * 4.0F);

        // Blood Moon preserves deep crimson water tint without adding blue
        float[] bloodMoon = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                BLOOD_MOON_WATER_TINT, 0.35F, 0.85F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F, bloodMoon
        );
        assertTrue(bloodMoon[0] > bloodMoon[1] * 2.5F && bloodMoon[0] > bloodMoon[2] * 2.0F);

        // Heavy rain subtly desaturates and dims clear ocean color
        float[] storm = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F, storm
        );
        float middaySpread = midday[2] - midday[0];
        float stormSpread = storm[2] - storm[0];
        assertTrue(stormSpread < middaySpread * 0.75F);
        assertTrue(storm[2] < midday[2]);

        // Void scale 0 produces black
        float[] voidRgb = new float[3];
        DistantWaterOpacityMath.computeDeepWaterBodyColorInto(
                VANILLA_OCEAN_TINT, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, voidRgb
        );
        assertEquals(0.0F, voidRgb[0], 1.0E-6F);
        assertEquals(0.0F, voidRgb[1], 1.0E-6F);
        assertEquals(0.0F, voidRgb[2], 1.0E-6F);
    }

    @Test
    void compositeMirrorBlendsBodyAndSkyReflectionCleanly() {
        float[] out = new float[3];

        // Zero opacity leaves scene untouched
        DistantWaterOpacityMath.evaluateWaterSurfaceCompositeInto(
                0.20F, 0.60F, 0.30F,
                0.13F, 0.25F, 0.52F,
                0.95F, 0.50F, 0.25F,
                0.0F, 0.25F, 1.0F,
                out
        );
        assertEquals(0.20F, out[0], 1.0E-5F);
        assertEquals(0.60F, out[1], 1.0E-5F);
        assertEquals(0.30F, out[2], 1.0E-5F);

        // Full opacity with matte fresnel=0 matches body color exactly
        DistantWaterOpacityMath.evaluateWaterSurfaceCompositeInto(
                0.20F, 0.60F, 0.30F,
                0.13F, 0.25F, 0.52F,
                0.95F, 0.50F, 0.25F,
                1.0F, 0.0F, 1.0F,
                out
        );
        assertEquals(0.13F, out[0], 1.0E-5F);
        assertEquals(0.25F, out[1], 1.0E-5F);
        assertEquals(0.52F, out[2], 1.0E-5F);

        // Grazing twilight sky reflection softly warms the water surface
        float[] reflected = new float[3];
        DistantWaterOpacityMath.evaluateWaterSurfaceCompositeInto(
                0.20F, 0.60F, 0.30F,
                0.13F, 0.25F, 0.52F,
                0.95F, 0.50F, 0.25F,
                1.0F, 0.22F, 1.0F,
                reflected
        );
        assertTrue(reflected[0] > out[0] + 0.15F && reflected[0] < 0.45F);
        assertTrue(reflected[2] < out[2]);

        // directionalWeight=0 suppresses sky reflection
        float[] mutedDir = new float[3];
        DistantWaterOpacityMath.evaluateWaterSurfaceCompositeInto(
                0.20F, 0.60F, 0.30F,
                0.13F, 0.25F, 0.52F,
                0.95F, 0.50F, 0.25F,
                1.0F, 0.22F, 0.0F,
                mutedDir
        );
        assertEquals(0.13F, mutedDir[0], 1.0E-5F);
        assertEquals(0.25F, mutedDir[1], 1.0E-5F);
        assertEquals(0.52F, mutedDir[2], 1.0E-5F);
    }

    @Test
    void fogControlSettingsGatesDistantWaterOpacityAndClampsFresnel() {
        FogControlSettings defaults = FogControlSettings.DEFAULT;
        assertTrue(defaults.isDistantWaterOpacityActive());
        assertEquals(DistantWaterOpacityMath.DEFAULT_FRESNEL_STRENGTH, defaults.distantWaterFresnelStrength(), 1.0E-6D);

        assertFalse(defaults.withDistantWaterOpacityEnabled(false).isDistantWaterOpacityActive());
        assertFalse(defaults.withScreenSpaceHorizonFogEnabled(false).isDistantWaterOpacityActive());
        assertFalse(defaults.withEnabled(false).isDistantWaterOpacityActive());

        assertEquals(0.0D, defaults.withDistantWaterFresnelStrength(-0.5D).distantWaterFresnelStrength(), 1.0E-6D);
        assertEquals(1.0D, defaults.withDistantWaterFresnelStrength(2.5D).distantWaterFresnelStrength(), 1.0E-6D);
        assertEquals(
                DistantWaterOpacityMath.DEFAULT_FRESNEL_STRENGTH,
                defaults.withDistantWaterFresnelStrength(Double.NaN).distantWaterFresnelStrength(),
                1.0E-6D
        );
    }
}
