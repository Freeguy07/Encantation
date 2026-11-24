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
    void verticalFadeWhenFarBelowCloudsFadesBottomOpaqueToTopTransparent() {
        // Player far below clouds (playerRelY >= +40)
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(0.0F, 80.0F, 20.0F), EPS);
        assertEquals(0.5F, GradientCloudMath.verticalFadeAlpha(10.0F, 80.0F, 20.0F), EPS);
        assertEquals(0.0F, GradientCloudMath.verticalFadeAlpha(20.0F, 80.0F, 20.0F), EPS);
    }

    @Test
    void verticalFadeWhenFarAboveCloudsFadesTopOpaqueToBottomTransparent() {
        // Player far above clouds (playerRelY <= -40)
        assertEquals(0.0F, GradientCloudMath.verticalFadeAlpha(0.0F, -80.0F, 20.0F), EPS);
        assertEquals(0.5F, GradientCloudMath.verticalFadeAlpha(10.0F, -80.0F, 20.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(20.0F, -80.0F, 20.0F), EPS);
    }

    @Test
    void verticalFadeSoftensTowardSolidWhenCameraIsInsideCloudDeck() {
        // Right at camera level (playerRelY == 0), fadeIntensity == 0 -> full opacity
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(0.0F, 0.0F, 20.0F), EPS);
        assertEquals(1.0F, GradientCloudMath.verticalFadeAlpha(20.0F, 0.0F, 20.0F), EPS);

        // Halfway through intensity ramp (playerRelY == 20 -> intensity = 0.5, direction = 1.0)
        assertEquals(0.5F, GradientCloudMath.verticalFadeAlpha(20.0F, 20.0F, 20.0F), EPS);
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
    void cloudRenderDistanceStaysSolidToTwiceRenderDistanceAndFadesBeyond() {
        // 8 chunks -> 128 blocks -> solid to 256 (2x), fades to 320 (2.5x)
        assertEquals(256.0F, GradientCloudMath.cloudFadeStartBlocks(8), EPS);
        assertEquals(320.0F, GradientCloudMath.cloudDistanceBlocks(8), EPS);
        assertEquals(27, GradientCloudMath.cloudGridRadiusForRenderDistance(8));

        // 12 chunks -> 192 blocks -> solid to 384 (2x), fades to 480 (2.5x)
        assertEquals(384.0F, GradientCloudMath.cloudFadeStartBlocks(12), EPS);
        assertEquals(480.0F, GradientCloudMath.cloudDistanceBlocks(12), EPS);
        assertEquals(40, GradientCloudMath.cloudGridRadiusForRenderDistance(12));

        // 32 chunks -> 512 blocks -> solid to 1024 (2x), fades to 1280 (2.5x)
        assertEquals(1024.0F, GradientCloudMath.cloudFadeStartBlocks(32), EPS);
        assertEquals(1280.0F, GradientCloudMath.cloudDistanceBlocks(32), EPS);
        assertEquals(107, GradientCloudMath.cloudGridRadiusForRenderDistance(32));

        // Client render distance higher than server effective render distance still stays safely inside 4x far clip
        assertEquals(560.0F, GradientCloudMath.cloudDistanceBlocks(20, 10), EPS);
        assertEquals(448.0F, GradientCloudMath.cloudFadeStartBlocks(20, 10), EPS);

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
}
