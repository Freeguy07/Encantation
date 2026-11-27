package com.encantation.client.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnderwaterBlurMathTest {
    @Test
    void submergingFadesInSmoothlyAndClampsAtOne() {
        float halfFade = UnderwaterBlurMath.stepIntensity(0.0F, true, UnderwaterBlurMath.FADE_IN_SECONDS * 0.5F);
        assertEquals(0.5F, halfFade, 1.0E-5F);

        float clamped = UnderwaterBlurMath.stepIntensity(0.9F, true, UnderwaterBlurMath.FADE_IN_SECONDS);
        assertEquals(1.0F, clamped, 1.0E-6F);
    }

    @Test
    void emergingFadesOutSmoothlyAndClampsAtZero() {
        float afterStep = UnderwaterBlurMath.stepIntensity(1.0F, false, 0.05F);
        assertEquals(1.0F - (0.05F / UnderwaterBlurMath.FADE_OUT_SECONDS), afterStep, 1.0E-5F);

        float clamped = UnderwaterBlurMath.stepIntensity(0.05F, false, UnderwaterBlurMath.FADE_OUT_SECONDS);
        assertEquals(0.0F, clamped, 1.0E-6F);
    }

    @Test
    void frameLagSpikeDeltaIsCapped() {
        float afterHugeDelta = UnderwaterBlurMath.stepIntensity(0.0F, true, 5.0F);
        float expected = UnderwaterBlurMath.MAX_FRAME_DELTA_SECONDS / UnderwaterBlurMath.FADE_IN_SECONDS;
        assertEquals(expected, afterHugeDelta, 1.0E-5F);
    }

    @Test
    void nonPositiveOrNonFiniteDeltaLeavesIntensityUnchanged() {
        assertEquals(0.4F, UnderwaterBlurMath.stepIntensity(0.4F, true, 0.0F), 1.0E-6F);
        assertEquals(0.4F, UnderwaterBlurMath.stepIntensity(0.4F, false, -0.5F), 1.0E-6F);
        assertEquals(0.4F, UnderwaterBlurMath.stepIntensity(0.4F, true, Float.NaN), 1.0E-6F);
    }

    @Test
    void smoothstepPreservesEndpointsAndMidpoint() {
        assertEquals(0.0F, UnderwaterBlurMath.smoothIntensity(0.0F), 1.0E-6F);
        assertEquals(0.5F, UnderwaterBlurMath.smoothIntensity(0.5F), 1.0E-6F);
        assertEquals(1.0F, UnderwaterBlurMath.smoothIntensity(1.0F), 1.0E-6F);
        assertTrue(UnderwaterBlurMath.smoothIntensity(0.25F) < 0.25F);
        assertTrue(UnderwaterBlurMath.smoothIntensity(0.75F) > 0.75F);
    }

    @Test
    void resolutionScaleNormalizesTo1080pAndClampsExtremes() {
        assertEquals(1.0F, UnderwaterBlurMath.resolutionScale(1080), 1.0E-5F);
        assertEquals(720.0F / 1080.0F, UnderwaterBlurMath.resolutionScale(720), 1.0E-5F);
        assertEquals(1440.0F / 1080.0F, UnderwaterBlurMath.resolutionScale(1440), 1.0E-5F);
        assertEquals(2.0F, UnderwaterBlurMath.resolutionScale(2160), 1.0E-5F);
        assertEquals(UnderwaterBlurMath.MIN_RESOLUTION_SCALE, UnderwaterBlurMath.resolutionScale(240), 1.0E-5F);
        assertEquals(UnderwaterBlurMath.MAX_RESOLUTION_SCALE, UnderwaterBlurMath.resolutionScale(8640), 1.0E-5F);
        assertEquals(1.0F, UnderwaterBlurMath.resolutionScale(0), 1.0E-5F);
    }

    @Test
    void effectiveBlurRadiusReturnsZeroBelowEpsilonAndScalesWithHeight() {
        assertFalse(UnderwaterBlurMath.isActive(0.0F));
        assertFalse(UnderwaterBlurMath.isActive(UnderwaterBlurMath.ACTIVE_EPSILON));
        assertEquals(0.0F, UnderwaterBlurMath.effectiveBlurRadiusPx(0.0F, 1080), 1.0E-6F);
        assertEquals(0.0F, UnderwaterBlurMath.effectiveBlurRadiusPx(UnderwaterBlurMath.ACTIVE_EPSILON, 1080), 1.0E-6F);

        assertTrue(UnderwaterBlurMath.isActive(1.0F));
        assertEquals(UnderwaterBlurMath.BASE_BLUR_RADIUS_PX, UnderwaterBlurMath.effectiveBlurRadiusPx(1.0F, 1080), 1.0E-5F);
        assertEquals(UnderwaterBlurMath.BASE_BLUR_RADIUS_PX * 2.0F, UnderwaterBlurMath.effectiveBlurRadiusPx(1.0F, 2160), 1.0E-5F);
    }

    @Test
    void fisheyeStrengthFadesFromZeroToBaseStrength() {
        assertEquals(0.0F, UnderwaterBlurMath.effectiveFisheyeStrength(0.0F), 1.0E-6F);
        assertEquals(0.0F, UnderwaterBlurMath.effectiveFisheyeStrength(UnderwaterBlurMath.ACTIVE_EPSILON), 1.0E-6F);
        assertEquals(UnderwaterBlurMath.BASE_FISHEYE_STRENGTH * 0.5F, UnderwaterBlurMath.effectiveFisheyeStrength(0.5F), 1.0E-5F);
        assertEquals(UnderwaterBlurMath.BASE_FISHEYE_STRENGTH, UnderwaterBlurMath.effectiveFisheyeStrength(1.0F), 1.0E-5F);
    }

    @Test
    void fisheyeWarpMagnifiesCenterFitsCornersAndStaysInBoundsAcrossAspects() {
        double k = UnderwaterBlurMath.BASE_FISHEYE_STRENGTH;
        double[] aspects = {4.0D / 3.0D, 16.0D / 9.0D, 21.0D / 9.0D};
        for (double aspect : aspects) {
            double centerScale = UnderwaterBlurMath.fisheyeWarpScale(0.0D, 0.0D, aspect, k);
            assertEquals(1.0D / (1.0D + k), centerScale, 1.0E-9D);

            double cornerScale = UnderwaterBlurMath.fisheyeWarpScale(1.0D, 1.0D, aspect, k);
            assertEquals(1.0D, cornerScale, 1.0E-9D);

            double topMidScale = UnderwaterBlurMath.fisheyeWarpScale(0.0D, 1.0D, aspect, k);
            assertTrue(topMidScale > centerScale && topMidScale < 1.0D);

            double sideMidScale = UnderwaterBlurMath.fisheyeWarpScale(1.0D, 0.0D, aspect, k);
            assertTrue(sideMidScale > centerScale && sideMidScale < 1.0D);
        }

        assertEquals(1.0D, UnderwaterBlurMath.fisheyeWarpScale(0.5D, 0.5D, 16.0D / 9.0D, 0.0D), 1.0E-9D);
    }
}
