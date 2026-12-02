package com.encantation.fog;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaterLightFogMathTest {
    private static final float EPS = 1.0E-4F;
    private static final double EPS_D = 1.0E-6D;

    @Test
    void darknessFactorIsMonotonicAndClampedAtThresholds() {
        double bright = WaterLightFogMath.DEFAULT_BRIGHT_LIGHT_LEVEL;
        double dark = WaterLightFogMath.DEFAULT_DARK_LIGHT_LEVEL;

        assertEquals(0.0D, WaterLightFogMath.darknessFactor(15.0D, bright, dark), EPS_D);
        assertEquals(0.0D, WaterLightFogMath.darknessFactor(bright, bright, dark), EPS_D);
        assertEquals(1.0D, WaterLightFogMath.darknessFactor(dark, bright, dark), EPS_D);
        assertEquals(1.0D, WaterLightFogMath.darknessFactor(dark - 5.0D, bright, dark), EPS_D);
        assertEquals(0.5D, WaterLightFogMath.darknessFactor((bright + dark) * 0.5D, bright, dark), EPS_D);

        double prev = 0.0D;
        for (double light = bright - 0.5D; light >= dark; light -= 0.5D) {
            double current = WaterLightFogMath.darknessFactor(light, bright, dark);
            assertTrue(current >= prev, "Darkness factor should increase as light drops at light=" + light);
            prev = current;
        }
    }

    @Test
    void combineLightLevelHandlesSkyDarkeningBlockLightAndNightVision() {
        // Clear midday at water surface (sky=14, skyBrightness=1.0, block=0)
        assertEquals(14.0D, WaterLightFogMath.combineLightLevel(14.0D, 1.0D, 0.0D, 0.0D), EPS_D);

        // Midnight new moon at surface (sky=14, skyBrightness=0.0, block=0) -> pitch dark
        assertEquals(0.0D, WaterLightFogMath.combineLightLevel(14.0D, 0.0D, 0.0D, 0.0D), EPS_D);

        // Deep ocean or midnight near sea lantern (sky=0, block=13.5) -> block light dominates
        assertEquals(13.5D, WaterLightFogMath.combineLightLevel(0.0D, 1.0D, 13.5D, 0.0D), EPS_D);

        // Rain at surface (sky=14, skyBrightness=0.75) -> 10.5
        assertEquals(10.5D, WaterLightFogMath.combineLightLevel(14.0D, 0.75D, 0.0D, 0.0D), EPS_D);

        // Night Vision restores full light in darkness
        assertEquals(15.0D, WaterLightFogMath.combineLightLevel(0.0D, 0.0D, 0.0D, 1.0D), EPS_D);
        assertEquals(7.5D, WaterLightFogMath.combineLightLevel(0.0D, 0.0D, 0.0D, 0.5D), EPS_D);
    }

    @Test
    void lowLightGraduallyDesaturatesAndDarkensWaterFog() {
        WaterLightFogSettings settings = WaterLightFogSettings.DEFAULT;
        // Typical warm ocean teal-blue after waterVision normalization
        float r = 0.12F;
        float g = 0.62F;
        float b = 1.00F;

        float[] bright = applyTint(r, g, b, 14.0D, settings);
        assertEquals(r, bright[0], EPS);
        assertEquals(g, bright[1], EPS);
        assertEquals(b, bright[2], EPS);

        float[] dim = applyTint(r, g, b, 7.0D, settings);
        float[] dark = applyTint(r, g, b, 0.0D, settings);

        // Brightness strictly decreases as light drops
        assertTrue(luminance(dim) < luminance(bright));
        assertTrue(luminance(dark) < luminance(dim));
        assertEquals(luminance(bright) * settings.minBrightness(), luminance(dark), 1.0E-3D);

        // Saturation (normalized channel spread) strictly decreases as light drops,
        // while staying subtle enough to preserve most biome water color even in full depth/darkness
        double brightSpread = relativeSpread(bright);
        double dimSpread = relativeSpread(dim);
        double darkSpread = relativeSpread(dark);
        assertEquals(0.25D, WaterLightFogMath.DEFAULT_MAX_DESATURATION, EPS_D);
        assertTrue(dimSpread < brightSpread);
        assertTrue(darkSpread < dimSpread);
        assertTrue(darkSpread > brightSpread * 0.65D,
                "Expected subtle depth desaturation preserving >65% of relative chroma, got darkSpread="
                        + darkSpread + " vs brightSpread=" + brightSpread);

        // Hue ordering (b > g > r) is preserved rather than collapsing to an unrelated tint
        assertTrue(dark[2] > dark[1] && dark[1] > dark[0]);
    }

    @Test
    void disabledSettingsLeaveFogColorUntouched() {
        WaterLightFogSettings disabled = WaterLightFogSettings.DEFAULT.withEnabled(false);
        float[] result = applyTint(0.2F, 0.6F, 0.9F, 0.0D, disabled);
        assertEquals(0.2F, result[0], EPS);
        assertEquals(0.6F, result[1], EPS);
        assertEquals(0.9F, result[2], EPS);
    }

    @Test
    void bloodMoonRedWaterDarkensCleanlyWithoutHueInversion() {
        WaterLightFogSettings settings = WaterLightFogSettings.DEFAULT;
        float[] darkCrimson = applyTint(0.85F, 0.10F, 0.12F, 0.0D, settings);
        assertTrue(darkCrimson[0] > darkCrimson[2] && darkCrimson[0] > darkCrimson[1]);
        assertTrue(luminance(darkCrimson) < 0.15D);
    }

    @Test
    void distanceScaleScalesWaterFogCloserAsLightDrops() {
        WaterLightFogSettings settings = WaterLightFogSettings.DEFAULT;
        assertEquals(1.0D, WaterLightFogMath.distanceScale(15.0D, settings), EPS_D);
        assertEquals(1.0D, WaterLightFogMath.distanceScale(settings.brightLightLevel(), settings), EPS_D);
        assertEquals(0.70D, WaterLightFogMath.distanceScale(7.0D, settings), EPS_D);
        assertEquals(settings.minDistanceScale(), WaterLightFogMath.distanceScale(0.0D, settings), EPS_D);
        assertEquals(1.0D, WaterLightFogMath.distanceScale(0.0D, settings.withEnabled(false)), EPS_D);

        double prev = 1.0D;
        for (double light = settings.brightLightLevel(); light >= settings.darkLightLevel(); light -= 0.5D) {
            double current = WaterLightFogMath.distanceScale(light, settings);
            assertTrue(current <= prev + 1.0E-9D, "Distance scale should not increase as light drops at light=" + light);
            prev = current;
        }
    }

    @Test
    void settingsSanitizeInvalidRangesAndKeepDarkBelowBright() {
        WaterLightFogSettings sanitized = new WaterLightFogSettings(true, 4.0D, 10.0D, 2.0D, -1.0D, 0.01D);
        assertEquals(4.0D, sanitized.brightLightLevel(), EPS_D);
        assertEquals(3.5D, sanitized.darkLightLevel(), EPS_D);
        assertEquals(1.0D, sanitized.maxDesaturation(), EPS_D);
        assertEquals(0.0D, sanitized.minBrightness(), EPS_D);
        assertEquals(WaterLightFogMath.MIN_DISTANCE_SCALE, sanitized.minDistanceScale(), EPS_D);

        WaterLightFogSettings updated = WaterLightFogSettings.DEFAULT
                .withBrightLightLevel(12.0D)
                .withDarkLightLevel(2.0D)
                .withMaxDesaturation(0.5D)
                .withMinBrightness(0.25D)
                .withMinDistanceScale(0.55D);
        assertEquals(12.0D, updated.brightLightLevel(), EPS_D);
        assertEquals(2.0D, updated.darkLightLevel(), EPS_D);
        assertEquals(0.5D, updated.maxDesaturation(), EPS_D);
        assertEquals(0.25D, updated.minBrightness(), EPS_D);
        assertEquals(0.55D, updated.minDistanceScale(), EPS_D);
    }

    private static float[] applyTint(float r, float g, float b, double light, WaterLightFogSettings settings) {
        float[] out = new float[3];
        WaterLightFogMath.applyLightTintInto(r, g, b, light, settings, out);
        return out;
    }

    private static double luminance(float[] rgb) {
        return 0.299D * rgb[0] + 0.587D * rgb[1] + 0.114D * rgb[2];
    }

    private static double relativeSpread(float[] rgb) {
        double max = Math.max(rgb[0], Math.max(rgb[1], rgb[2]));
        double min = Math.min(rgb[0], Math.min(rgb[1], rgb[2]));
        return max > 1.0E-6D ? (max - min) / max : 0.0D;
    }
}
