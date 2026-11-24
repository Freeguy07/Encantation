package com.encantation.weather;

import com.encantation.config.EncantationConfig;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HighAltitudeWeatherHelperTest {
    private static final float CLOUD_HEIGHT = 192.0F;
    private static final float MAX_BUILD_HEIGHT = 320.0F;
    private static final float RAIN_FADE_HEIGHT = HighAltitudeWeatherHelper.RAIN_CLOUD_FADE_OUT_HEIGHT;
    private static final float SNOW_FADE_IN = HighAltitudeWeatherHelper.SNOW_CLOUD_FADE_IN_HEIGHT;
    private static final float SNOW_FADE_OUT = HighAltitudeWeatherHelper.SNOW_BUILD_LIMIT_FADE_OUT_HEIGHT;
    private static final float EPS = 1.0e-5F;

    @Test
    void defaultCutoutHeightsAreTwoBlocks() {
        assertTrue(EncantationConfig.getLocalSnowAboveCloudsEnabled());
        assertEquals(2.0F, HighAltitudeWeatherHelper.RAIN_CLOUD_FADE_OUT_HEIGHT, EPS);
        assertEquals(2.0F, HighAltitudeWeatherHelper.SNOW_CLOUD_FADE_IN_HEIGHT, EPS);
        assertEquals(2.0F, HighAltitudeWeatherHelper.SNOW_BUILD_LIMIT_FADE_OUT_HEIGHT, EPS);
    }

    @Test
    void rainFadeAlphaTransitionsSmoothlyToCloudHeight() {
        assertEquals(1.0F, HighAltitudeWeatherHelper.rainFadeAlpha(188.0F, CLOUD_HEIGHT, RAIN_FADE_HEIGHT), EPS);
        assertEquals(1.0F, HighAltitudeWeatherHelper.rainFadeAlpha(190.0F, CLOUD_HEIGHT, RAIN_FADE_HEIGHT), EPS);
        assertEquals(0.5F, HighAltitudeWeatherHelper.rainFadeAlpha(191.0F, CLOUD_HEIGHT, RAIN_FADE_HEIGHT), EPS);
        assertEquals(0.0F, HighAltitudeWeatherHelper.rainFadeAlpha(192.0F, CLOUD_HEIGHT, RAIN_FADE_HEIGHT), EPS);
        assertEquals(0.0F, HighAltitudeWeatherHelper.rainFadeAlpha(210.0F, CLOUD_HEIGHT, RAIN_FADE_HEIGHT), EPS);
    }

    @Test
    void rainFadeAlphaZeroFadeHeightUsesHardCutoff() {
        assertEquals(1.0F, HighAltitudeWeatherHelper.rainFadeAlpha(191.9F, CLOUD_HEIGHT, 0.0F), EPS);
        assertEquals(0.0F, HighAltitudeWeatherHelper.rainFadeAlpha(192.0F, CLOUD_HEIGHT, 0.0F), EPS);
    }

    @Test
    void snowFadeInAndFadeOutAlphasTransitionOverTwoBlocks() {
        assertEquals(0.0F, HighAltitudeWeatherHelper.snowFadeInAlpha(190.0F, CLOUD_HEIGHT, SNOW_FADE_IN), EPS);
        assertEquals(0.0F, HighAltitudeWeatherHelper.snowFadeInAlpha(192.0F, CLOUD_HEIGHT, SNOW_FADE_IN), EPS);
        assertEquals(0.5F, HighAltitudeWeatherHelper.snowFadeInAlpha(193.0F, CLOUD_HEIGHT, SNOW_FADE_IN), EPS);
        assertEquals(1.0F, HighAltitudeWeatherHelper.snowFadeInAlpha(194.0F, CLOUD_HEIGHT, SNOW_FADE_IN), EPS);
        assertEquals(1.0F, HighAltitudeWeatherHelper.snowFadeInAlpha(192.1F, CLOUD_HEIGHT, 0.0F), EPS);

        assertEquals(1.0F, HighAltitudeWeatherHelper.snowFadeOutAlpha(318.0F, MAX_BUILD_HEIGHT, SNOW_FADE_OUT), EPS);
        assertEquals(0.5F, HighAltitudeWeatherHelper.snowFadeOutAlpha(319.0F, MAX_BUILD_HEIGHT, SNOW_FADE_OUT), EPS);
        assertEquals(0.0F, HighAltitudeWeatherHelper.snowFadeOutAlpha(320.0F, MAX_BUILD_HEIGHT, SNOW_FADE_OUT), EPS);
    }

    @Test
    void rainSegmentsFullyBelowFadeBand() {
        HighAltitudeWeatherHelper.RainSegments segments =
                HighAltitudeWeatherHelper.computeRainSegments(100.0F, 120.0F, CLOUD_HEIGHT, RAIN_FADE_HEIGHT);
        assertNotNull(segments.solid());
        assertNull(segments.fade());
        assertEquals(100.0F, segments.solid().bottomY(), EPS);
        assertEquals(120.0F, segments.solid().topY(), EPS);
        assertEquals(1.0F, segments.solid().bottomAlphaFactor(), EPS);
        assertEquals(1.0F, segments.solid().topAlphaFactor(), EPS);
    }

    @Test
    void rainSegmentsSpanningFadeBandSplitAndClampAtCloudHeight() {
        HighAltitudeWeatherHelper.RainSegments segments =
                HighAltitudeWeatherHelper.computeRainSegments(180.0F, 205.0F, CLOUD_HEIGHT, RAIN_FADE_HEIGHT);
        assertNotNull(segments.solid());
        assertNotNull(segments.fade());

        assertEquals(180.0F, segments.solid().bottomY(), EPS);
        assertEquals(190.0F, segments.solid().topY(), EPS);
        assertEquals(1.0F, segments.solid().bottomAlphaFactor(), EPS);
        assertEquals(1.0F, segments.solid().topAlphaFactor(), EPS);

        assertEquals(190.0F, segments.fade().bottomY(), EPS);
        assertEquals(192.0F, segments.fade().topY(), EPS);
        assertEquals(1.0F, segments.fade().bottomAlphaFactor(), EPS);
        assertEquals(0.0F, segments.fade().topAlphaFactor(), EPS);
    }

    @Test
    void rainSegmentsFullyInsideFadeBand() {
        HighAltitudeWeatherHelper.RainSegments segments =
                HighAltitudeWeatherHelper.computeRainSegments(190.5F, 191.5F, CLOUD_HEIGHT, RAIN_FADE_HEIGHT);
        assertNull(segments.solid());
        assertNotNull(segments.fade());
        assertEquals(190.5F, segments.fade().bottomY(), EPS);
        assertEquals(191.5F, segments.fade().topY(), EPS);
        assertEquals(0.75F, segments.fade().bottomAlphaFactor(), EPS);
        assertEquals(0.25F, segments.fade().topAlphaFactor(), EPS);
    }

    @Test
    void rainSegmentsAboveCloudsAreEmpty() {
        HighAltitudeWeatherHelper.RainSegments segments =
                HighAltitudeWeatherHelper.computeRainSegments(192.0F, 212.0F, CLOUD_HEIGHT, RAIN_FADE_HEIGHT);
        assertTrue(segments.isEmpty());
    }

    @Test
    void rainSegmentsWithZeroFadeHeightCutOffSharplyAtCloudHeight() {
        HighAltitudeWeatherHelper.RainSegments segments =
                HighAltitudeWeatherHelper.computeRainSegments(180.0F, 200.0F, CLOUD_HEIGHT, 0.0F);
        assertNotNull(segments.solid());
        assertNull(segments.fade());
        assertEquals(180.0F, segments.solid().bottomY(), EPS);
        assertEquals(192.0F, segments.solid().topY(), EPS);
    }

    @Test
    void snowSegmentsReplacingRainStraddlingCloudLayer() {
        HighAltitudeWeatherHelper.SnowSegments segments = HighAltitudeWeatherHelper.computeSnowSegments(
                182.0F, 202.0F, CLOUD_HEIGHT, MAX_BUILD_HEIGHT, true, SNOW_FADE_IN, SNOW_FADE_OUT
        );
        assertNotNull(segments.fadeIn());
        assertNotNull(segments.solid());
        assertNull(segments.fadeOut());

        assertEquals(192.0F, segments.fadeIn().bottomY(), EPS);
        assertEquals(194.0F, segments.fadeIn().topY(), EPS);
        assertEquals(0.0F, segments.fadeIn().bottomAlphaFactor(), EPS);
        assertEquals(1.0F, segments.fadeIn().topAlphaFactor(), EPS);

        assertEquals(194.0F, segments.solid().bottomY(), EPS);
        assertEquals(202.0F, segments.solid().topY(), EPS);
        assertEquals(1.0F, segments.solid().bottomAlphaFactor(), EPS);
        assertEquals(1.0F, segments.solid().topAlphaFactor(), EPS);
    }

    @Test
    void snowSegmentsReplacingRainBelowCloudsAreEmpty() {
        HighAltitudeWeatherHelper.SnowSegments segments = HighAltitudeWeatherHelper.computeSnowSegments(
                170.0F, 192.0F, CLOUD_HEIGHT, MAX_BUILD_HEIGHT, true, SNOW_FADE_IN, SNOW_FADE_OUT
        );
        assertTrue(segments.isEmpty());
    }

    @Test
    void snowSegmentsFadeOutAndClampAtWorldBuildHeightLimit() {
        HighAltitudeWeatherHelper.SnowSegments replacing = HighAltitudeWeatherHelper.computeSnowSegments(
                310.0F, 330.0F, CLOUD_HEIGHT, MAX_BUILD_HEIGHT, true, SNOW_FADE_IN, SNOW_FADE_OUT
        );
        assertNull(replacing.fadeIn());
        assertNotNull(replacing.solid());
        assertNotNull(replacing.fadeOut());
        assertEquals(310.0F, replacing.solid().bottomY(), EPS);
        assertEquals(318.0F, replacing.solid().topY(), EPS);
        assertEquals(318.0F, replacing.fadeOut().bottomY(), EPS);
        assertEquals(320.0F, replacing.fadeOut().topY(), EPS);
        assertEquals(1.0F, replacing.fadeOut().bottomAlphaFactor(), EPS);
        assertEquals(0.0F, replacing.fadeOut().topAlphaFactor(), EPS);

        HighAltitudeWeatherHelper.SnowSegments natural = HighAltitudeWeatherHelper.computeSnowSegments(
                180.0F, 340.0F, CLOUD_HEIGHT, MAX_BUILD_HEIGHT, false, SNOW_FADE_IN, SNOW_FADE_OUT
        );
        assertNull(natural.fadeIn());
        assertNotNull(natural.solid());
        assertNotNull(natural.fadeOut());
        assertEquals(180.0F, natural.solid().bottomY(), EPS);
        assertEquals(318.0F, natural.solid().topY(), EPS);
        assertEquals(318.0F, natural.fadeOut().bottomY(), EPS);
        assertEquals(320.0F, natural.fadeOut().topY(), EPS);
        assertEquals(1.0F, natural.fadeOut().bottomAlphaFactor(), EPS);
        assertEquals(0.0F, natural.fadeOut().topAlphaFactor(), EPS);

        HighAltitudeWeatherHelper.SnowSegments aboveBuildLimit = HighAltitudeWeatherHelper.computeSnowSegments(
                320.0F, 340.0F, CLOUD_HEIGHT, MAX_BUILD_HEIGHT, false, SNOW_FADE_IN, SNOW_FADE_OUT
        );
        assertTrue(aboveBuildLimit.isEmpty());
    }

    @Test
    void snowSegmentsHandleOverlappingFadeInAndFadeOutBands() {
        HighAltitudeWeatherHelper.SnowSegments segments = HighAltitudeWeatherHelper.computeSnowSegments(
                315.0F, 325.0F, 318.0F, 320.0F, true, SNOW_FADE_IN, SNOW_FADE_OUT
        );
        assertNotNull(segments.fadeIn());
        assertNull(segments.solid());
        assertNotNull(segments.fadeOut());
        assertEquals(318.0F, segments.fadeIn().bottomY(), EPS);
        assertEquals(319.0F, segments.fadeIn().topY(), EPS);
        assertEquals(0.0F, segments.fadeIn().bottomAlphaFactor(), EPS);
        assertEquals(0.25F, segments.fadeIn().topAlphaFactor(), EPS);
        assertEquals(319.0F, segments.fadeOut().bottomY(), EPS);
        assertEquals(320.0F, segments.fadeOut().topY(), EPS);
        assertEquals(0.25F, segments.fadeOut().bottomAlphaFactor(), EPS);
        assertEquals(0.0F, segments.fadeOut().topAlphaFactor(), EPS);
    }

    @Test
    void resolvePrecipitationSwitchesRainToSnowAboveCloudsAndCutsOffAtBuildLimit() {
        assertEquals(
                Biome.Precipitation.RAIN,
                HighAltitudeWeatherHelper.resolvePrecipitation(191, CLOUD_HEIGHT, (int) MAX_BUILD_HEIGHT, Biome.Precipitation.RAIN)
        );
        assertEquals(
                Biome.Precipitation.SNOW,
                HighAltitudeWeatherHelper.resolvePrecipitation(192, CLOUD_HEIGHT, (int) MAX_BUILD_HEIGHT, Biome.Precipitation.RAIN)
        );
        assertEquals(
                Biome.Precipitation.SNOW,
                HighAltitudeWeatherHelper.resolvePrecipitation(319, CLOUD_HEIGHT, (int) MAX_BUILD_HEIGHT, Biome.Precipitation.RAIN)
        );
        assertEquals(
                Biome.Precipitation.NONE,
                HighAltitudeWeatherHelper.resolvePrecipitation(320, CLOUD_HEIGHT, (int) MAX_BUILD_HEIGHT, Biome.Precipitation.RAIN)
        );
        assertEquals(
                Biome.Precipitation.NONE,
                HighAltitudeWeatherHelper.resolvePrecipitation(320, CLOUD_HEIGHT, (int) MAX_BUILD_HEIGHT, Biome.Precipitation.SNOW)
        );
        assertEquals(
                Biome.Precipitation.NONE,
                HighAltitudeWeatherHelper.resolvePrecipitation(200, CLOUD_HEIGHT, (int) MAX_BUILD_HEIGHT, Biome.Precipitation.NONE)
        );
        assertEquals(
                Biome.Precipitation.RAIN,
                HighAltitudeWeatherHelper.resolvePrecipitation(250, Float.NaN, (int) MAX_BUILD_HEIGHT, Biome.Precipitation.RAIN)
        );
    }
}
