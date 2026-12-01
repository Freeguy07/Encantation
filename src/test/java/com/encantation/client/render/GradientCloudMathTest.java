package com.encantation.client.render;

import com.encantation.config.EncantationConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GradientCloudMathTest {
    private static final float EPS = 1.0e-5F;

    @Test
    void gradientCloudsDefaultsToEnabled() {
        assertTrue(EncantationConfig.getLocalGradientCloudsEnabled());
    }

    @Test
    void faceShadingIsSoftenedHalfwayTowardCloudColor() {
        assertEquals(1.0F, GradientCloudMath.SHADE_TOP, EPS);
        assertEquals(0.95F, GradientCloudMath.SHADE_WEST_EAST, EPS);
        assertEquals(0.9F, GradientCloudMath.SHADE_NORTH_SOUTH, EPS);
        assertEquals(0.85F, GradientCloudMath.SHADE_BOTTOM, EPS);
    }

    @Test
    void cloudThicknessIsThirtyFivePercentThinnerThanOriginalTwentyBlocks() {
        assertEquals(13.0F, GradientCloudMath.CLOUD_THICKNESS, EPS);
        assertEquals(4.0F, GradientCloudMath.VANILLA_CLOUD_THICKNESS, EPS);
    }

    @Test
    void verticalFadeWhenFarBelowCloudsFadesBottomOpaqueToTopTransparent() {
        float thickness = GradientCloudMath.CLOUD_THICKNESS;
        // Player far below clouds (playerRelY >= +40)
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(0.0F, 80.0F, thickness), EPS);
        assertEquals(0.5F, GradientCloudMath.verticalFadeAlpha(thickness * 0.5F, 80.0F, thickness), EPS);
        assertEquals(0.0F, GradientCloudMath.verticalFadeAlpha(thickness, 80.0F, thickness), EPS);
    }

    @Test
    void verticalFadeWhenFarAboveCloudsFadesTopOpaqueToBottomTransparent() {
        float thickness = GradientCloudMath.CLOUD_THICKNESS;
        // Player far above clouds (playerRelY <= -40)
        assertEquals(0.0F, GradientCloudMath.verticalFadeAlpha(0.0F, -80.0F, thickness), EPS);
        assertEquals(0.5F, GradientCloudMath.verticalFadeAlpha(thickness * 0.5F, -80.0F, thickness), EPS);
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(thickness, -80.0F, thickness), EPS);
    }

    @Test
    void verticalFadeSoftensTowardSolidWhenCameraIsInsideCloudDeck() {
        float thickness = GradientCloudMath.CLOUD_THICKNESS;
        // Right at camera level (playerRelY == 0), fadeIntensity == 0 -> full opacity
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(0.0F, 0.0F, thickness), EPS);
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(thickness, 0.0F, thickness), EPS);

        // Halfway through intensity ramp (playerRelY == 20 -> intensity = 0.5, direction = 1.0)
        assertEquals(0.5F, GradientCloudMath.verticalFadeAlpha(thickness, 20.0F, thickness), EPS);
    }

    @Test
    void distanceFadeStaysCrispNearbyAndDissolvesAtHorizon() {
        assertEquals(1.0F, GradientCloudMath.distanceFadeAlpha(0.0F, 192.0F, 576.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.distanceFadeAlpha(128.0F, 192.0F, 576.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.distanceFadeAlpha(192.0F, 192.0F, 576.0F), EPS);
        assertEquals(0.5F, GradientCloudMath.distanceFadeAlpha(384.0F, 192.0F, 576.0F), EPS);
        assertEquals(0.0F, GradientCloudMath.distanceFadeAlpha(576.0F, 192.0F, 576.0F), EPS);
        assertEquals(0.0F, GradientCloudMath.distanceFadeAlpha(700.0F, 192.0F, 576.0F), EPS);
    }

    @Test
    void cellCoordinateWrappingHandlesNegativeAndOverflowIndices() {
        assertEquals(0, GradientCloudMath.wrapCellCoord(0, 256));
        assertEquals(255, GradientCloudMath.wrapCellCoord(-1, 256));
        assertEquals(0, GradientCloudMath.wrapCellCoord(-256, 256));
        assertEquals(1, GradientCloudMath.wrapCellCoord(257, 256));
    }

    @Test
    void cloudRenderDistanceExtendsToFourTimesRenderDistanceAndFadesSmoothly() {
        // 8 chunks -> 128 blocks -> solid to 409.6 (3.2x), fades to 512 (4x)
        assertEquals(409.6F, GradientCloudMath.cloudFadeStartBlocks(8), EPS);
        assertEquals(512.0F, GradientCloudMath.cloudDistanceBlocks(8), EPS);
        assertEquals(43, GradientCloudMath.cloudGridRadiusForRenderDistance(8));

        // 12 chunks -> 192 blocks -> solid to 614.4 (3.2x), fades to 768 (4x)
        assertEquals(614.4F, GradientCloudMath.cloudFadeStartBlocks(12), EPS);
        assertEquals(768.0F, GradientCloudMath.cloudDistanceBlocks(12), EPS);
        assertEquals(64, GradientCloudMath.cloudGridRadiusForRenderDistance(12));

        // 32 chunks -> 512 blocks -> solid to 1638.4 (3.2x), fades to 2048 (4x)
        assertEquals(1638.4F, GradientCloudMath.cloudFadeStartBlocks(32), EPS);
        assertEquals(2048.0F, GradientCloudMath.cloudDistanceBlocks(32), EPS);
        assertEquals(171, GradientCloudMath.cloudGridRadiusForRenderDistance(32));

        // Client render distance higher than server effective render distance still stays bounded to 4x effective render distance
        assertEquals(640.0F, GradientCloudMath.cloudDistanceBlocks(20, 10), EPS);
        assertEquals(512.0F, GradientCloudMath.cloudFadeStartBlocks(20, 10), EPS);

        // Grid extent always covers or exceeds fadeEnd so clouds never hard-clip at mesh edges
        for (int rd = 2; rd <= 128; rd += 2) {
            float fadeEnd = GradientCloudMath.cloudDistanceBlocks(rd);
            float fadeStart = GradientCloudMath.cloudFadeStartBlocks(rd);
            int radius = GradientCloudMath.cloudGridRadiusForRenderDistance(rd);
            assertTrue(fadeStart < fadeEnd);
            assertTrue(radius * GradientCloudMath.CLOUD_CELL_SIZE >= fadeEnd - EPS);
        }
    }

    @Test
    void highCloudLayerMovesOnePointFiveTimesFasterThanPrimaryLayer() {
        assertEquals(1.5F, GradientCloudMath.HIGH_CLOUD_SPEED_MULTIPLIER, EPS);

        double primaryDrift = GradientCloudMath.cloudDriftBlocks(1000, 0.5F, 1.0F);
        double highDrift = GradientCloudMath.cloudDriftBlocks(1000, 0.5F, GradientCloudMath.HIGH_CLOUD_SPEED_MULTIPLIER);

        assertEquals(primaryDrift * 1.5D, highDrift, 1.0e-3D);
    }

    @Test
    void highCloudSeedIsDeterministicAndDistinctFromBaseSeed() {
        long baseSeed = -227485734L;
        long highSeed = GradientCloudMath.highCloudSeed(baseSeed);

        assertNotEquals(baseSeed, highSeed);
        assertEquals(highSeed, GradientCloudMath.highCloudSeed(baseSeed));
        assertNotEquals(0L, GradientCloudMath.highCloudSeed(0L));
    }

    @Test
    void shouldRenderHighLayerValidatesWorldHeightAbovePrimaryCloudHeight() {
        assertTrue(GradientCloudMath.shouldRenderHighLayer(192.0F, 320.0F));
        assertFalse(GradientCloudMath.shouldRenderHighLayer(Float.NaN, 320.0F));
        assertFalse(GradientCloudMath.shouldRenderHighLayer(192.0F, Float.NaN));
        assertFalse(GradientCloudMath.shouldRenderHighLayer(320.0F, 320.0F));
        assertFalse(GradientCloudMath.shouldRenderHighLayer(320.0F, 256.0F));
    }

    @Test
    void drawHighLayerFirstOrdersBackToFrontAroundLayerMidpoint() {
        // Primary at 192, high at 320 -> midpoint is 256
        assertTrue(GradientCloudMath.drawHighLayerFirst(64.0D, 192.0F, 320.0F));
        assertTrue(GradientCloudMath.drawHighLayerFirst(192.0D, 192.0F, 320.0F));
        assertTrue(GradientCloudMath.drawHighLayerFirst(255.9D, 192.0F, 320.0F));

        assertFalse(GradientCloudMath.drawHighLayerFirst(256.0D, 192.0F, 320.0F));
        assertFalse(GradientCloudMath.drawHighLayerFirst(320.0D, 192.0F, 320.0F));
        assertFalse(GradientCloudMath.drawHighLayerFirst(400.0D, 192.0F, 320.0F));
    }

    @Test
    void highLayerIsCulledBehindPrimaryOnlyWhenLookingUpWithBothLayersReady() {
        assertTrue(GradientCloudMath.shouldCullHighLayerBehindPrimary(true, true, true));
        assertFalse(GradientCloudMath.shouldCullHighLayerBehindPrimary(false, true, true));
        assertFalse(GradientCloudMath.shouldCullHighLayerBehindPrimary(true, false, true));
        assertFalse(GradientCloudMath.shouldCullHighLayerBehindPrimary(true, true, false));
        assertFalse(GradientCloudMath.shouldCullHighLayerBehindPrimary(false, false, false));
    }

    @Test
    void highCloudLayerIsLessOpaqueAndHasHalfBaseCoverage() {
        assertTrue(GradientCloudMath.HIGH_CLOUD_ALPHA_MULTIPLIER > 0.0F);
        assertTrue(GradientCloudMath.HIGH_CLOUD_ALPHA_MULTIPLIER < 1.0F);

        assertEquals(0.125D, GradientCloudMath.highCloudCoverage(0.25D), 1.0e-6D);
        assertEquals(0.25D, GradientCloudMath.highCloudCoverage(0.5D), 1.0e-6D);
        assertEquals(0.5D, GradientCloudMath.highCloudCoverage(1.0D), 1.0e-6D);
        assertEquals(1.0D, GradientCloudMath.highCloudCoverage(2.0D), 1.0e-6D);
        assertEquals(0.0D, GradientCloudMath.highCloudCoverage(0.0D), 1.0e-6D);
        assertEquals(0.0D, GradientCloudMath.highCloudCoverage(-0.5D), 1.0e-6D);
        assertEquals(0.0D, GradientCloudMath.highCloudCoverage(Double.NaN), 1.0e-6D);
    }

    @Test
    void sunDirectionMatchesMinecraftSkyCycle() {
        // Noon (timeOfDay == 0.0): sun straight overhead (+Y)
        assertEquals(0.0F, GradientCloudMath.sunDirX(0.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.sunDirY(0.0F), EPS);

        // Sunset (timeOfDay == 0.25): sun at West horizon (-X)
        assertEquals(-1.0F, GradientCloudMath.sunDirX(0.25F), EPS);
        assertEquals(0.0F, GradientCloudMath.sunDirY(0.25F), EPS);

        // Midnight (timeOfDay == 0.5): sun straight below (-Y), moon overhead (+Y)
        assertEquals(0.0F, GradientCloudMath.sunDirX(0.5F), EPS);
        assertEquals(-1.0F, GradientCloudMath.sunDirY(0.5F), EPS);

        // Sunrise (timeOfDay == 0.75): sun at East horizon (+X)
        assertEquals(1.0F, GradientCloudMath.sunDirX(0.75F), EPS);
        assertEquals(0.0F, GradientCloudMath.sunDirY(0.75F), EPS);
    }

    @Test
    void celestialHighlightStrengthRespectsSkyHorizonWeatherAndMoonPhase() {
        // Clear noon: full sun highlight, zero moon highlight
        assertEquals(1.0F, GradientCloudMath.sunHighlightStrength(0.0F, 0.0F, true), EPS);
        assertEquals(0.0F, GradientCloudMath.moonHighlightStrength(0.0F, 0.0F, 1.0F, true), EPS);

        // Clear midnight: zero sun highlight, full moon hits max strength, new moon is barely noticeable
        assertEquals(0.0F, GradientCloudMath.sunHighlightStrength(0.5F, 0.0F, true), EPS);
        float fullMoonStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 1.0F, true);
        float gibbousStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 0.75F, true);
        float quarterStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 0.50F, true);
        float crescentStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 0.25F, true);
        float newMoonStrength = GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 0.0F, true);

        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_MAX_STRENGTH, fullMoonStrength, EPS);
        assertEquals(
                GradientCloudMath.MOON_HIGHLIGHT_MIN_PHASE_FACTOR * GradientCloudMath.MOON_HIGHLIGHT_MAX_STRENGTH,
                newMoonStrength,
                EPS
        );
        assertTrue(newMoonStrength > 0.0F && newMoonStrength < 0.05F);
        assertTrue(newMoonStrength < crescentStrength);
        assertTrue(crescentStrength < quarterStrength);
        assertTrue(quarterStrength < gibbousStrength);
        assertTrue(gibbousStrength < fullMoonStrength);

        // Phase factor clamps out-of-range brightness inputs safely into [MOON_HIGHLIGHT_MIN_PHASE_FACTOR, 1.0]
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_MIN_PHASE_FACTOR, GradientCloudMath.moonHighlightPhaseFactor(-0.5F), EPS);
        assertEquals(1.0F, GradientCloudMath.moonHighlightPhaseFactor(1.5F), EPS);

        // Rain attenuates both sun and moon highlights smoothly to 0
        assertEquals(0.5F, GradientCloudMath.sunHighlightStrength(0.0F, 0.5F, true), EPS);
        assertEquals(0.0F, GradientCloudMath.sunHighlightStrength(0.0F, 1.0F, true), EPS);
        assertEquals(0.0F, GradientCloudMath.moonHighlightStrength(0.5F, 1.0F, 1.0F, true), EPS);

        // Non-normal skies (e.g., Nether/End) never highlight
        assertEquals(0.0F, GradientCloudMath.sunHighlightStrength(0.0F, 0.0F, false), EPS);
        assertEquals(0.0F, GradientCloudMath.moonHighlightStrength(0.5F, 0.0F, 1.0F, false), EPS);
    }

    @Test
    void celestialHighlightColorsAndAngularCurveMatchDesign() {
        // Sun highlight is a desaturated golden-yellow (R >= G > B), warming at horizon
        float[] noonSun = GradientCloudMath.sunHighlightColor(1.0F);
        float[] horizonSun = GradientCloudMath.sunHighlightColor(0.0F);
        assertTrue(noonSun[0] >= noonSun[1] && noonSun[1] > noonSun[2]);
        assertTrue(horizonSun[1] < noonSun[1] && horizonSun[2] < noonSun[2]);

        // Moon highlight is silver-blue (B > G > R)
        assertTrue(GradientCloudMath.MOON_HIGHLIGHT_B > GradientCloudMath.MOON_HIGHLIGHT_G);
        assertTrue(GradientCloudMath.MOON_HIGHLIGHT_G > GradientCloudMath.MOON_HIGHLIGHT_R);

        // Continuous scattering curve is 0 behind/perpendicular, strictly increasing across (0, 1], and peaks at 1.0
        assertEquals(0.0F, GradientCloudMath.celestialBacklightFactor(-1.0F), EPS);
        assertEquals(0.0F, GradientCloudMath.celestialBacklightFactor(0.0F), EPS);
        float farHalo = GradientCloudMath.celestialBacklightFactor(0.50F);
        float outerHalo = GradientCloudMath.celestialBacklightFactor(0.75F);
        float midHalo = GradientCloudMath.celestialBacklightFactor(0.90F);
        float inner = GradientCloudMath.celestialBacklightFactor(0.98F);
        float peak = GradientCloudMath.celestialBacklightFactor(1.0F);
        assertTrue(farHalo > 0.0F && farHalo < outerHalo);
        assertTrue(outerHalo < midHalo);
        assertTrue(midHalo < inner);
        assertTrue(inner < peak);
        assertEquals(1.0F, peak, EPS);
    }

    @Test
    void cloudDriftBlocksRetainsSubTickPrecisionAtLargeTickCounts() {
        int ticks = 10_000_000;
        double d0 = GradientCloudMath.cloudDriftBlocks(ticks, 0.0F, 1.0F);
        double dHalf = GradientCloudMath.cloudDriftBlocks(ticks, 0.5F, 1.0F);
        double dNext = GradientCloudMath.cloudDriftBlocks(ticks + 1, 0.0F, 1.0F);

        double expectedHalfStep = 0.5D * (double) GradientCloudMath.CLOUD_DRIFT_SPEED;
        assertEquals(expectedHalfStep, dHalf - d0, 1.0e-7D);
        assertEquals(expectedHalfStep, dNext - dHalf, 1.0e-7D);
    }

    @Test
    void sunHighlightColorScratchOverloadMatchesAllocatingOverload() {
        float[] scratch = new float[3];
        for (float sunDirY = -1.0F; sunDirY <= 1.0F; sunDirY += 0.25F) {
            float[] allocated = GradientCloudMath.sunHighlightColor(sunDirY);
            GradientCloudMath.sunHighlightColor(sunDirY, scratch);
            assertEquals(allocated[0], scratch[0], EPS);
            assertEquals(allocated[1], scratch[1], EPS);
            assertEquals(allocated[2], scratch[2], EPS);
        }
    }

    @Test
    void moonHighlightColorTransitionsToRedDuringBloodMoon() {
        float[] normal = GradientCloudMath.moonHighlightColor(0.0F);
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_R, normal[0], EPS);
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_G, normal[1], EPS);
        assertEquals(GradientCloudMath.MOON_HIGHLIGHT_B, normal[2], EPS);

        float[] blood = GradientCloudMath.moonHighlightColor(1.0F);
        assertEquals(GradientCloudMath.BLOOD_MOON_HIGHLIGHT_R, blood[0], EPS);
        assertEquals(GradientCloudMath.BLOOD_MOON_HIGHLIGHT_G, blood[1], EPS);
        assertEquals(GradientCloudMath.BLOOD_MOON_HIGHLIGHT_B, blood[2], EPS);
        assertTrue(blood[0] > blood[1] && blood[0] > blood[2]);

        float[] mid = GradientCloudMath.moonHighlightColor(0.5F);
        assertEquals((normal[0] + blood[0]) * 0.5F, mid[0], EPS);
        assertEquals((normal[1] + blood[1]) * 0.5F, mid[1], EPS);
        assertEquals((normal[2] + blood[2]) * 0.5F, mid[2], EPS);

        // Out-of-range intensities clamp safely to [0, 1]
        float[] under = GradientCloudMath.moonHighlightColor(-1.0F);
        float[] over = GradientCloudMath.moonHighlightColor(2.0F);
        assertEquals(normal[0], under[0], EPS);
        assertEquals(blood[0], over[0], EPS);

        float[] scratch = new float[3];
        GradientCloudMath.moonHighlightColor(0.75F, scratch);
        float[] allocated = GradientCloudMath.moonHighlightColor(0.75F);
        assertEquals(allocated[0], scratch[0], EPS);
        assertEquals(allocated[1], scratch[1], EPS);
        assertEquals(allocated[2], scratch[2], EPS);
    }
}
