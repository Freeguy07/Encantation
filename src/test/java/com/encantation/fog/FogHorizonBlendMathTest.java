package com.encantation.fog;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FogHorizonBlendMathTest {
    private static final double DOUBLE_EPS = 1.0E-9D;
    private static final float FLOAT_EPS = 1.0E-5F;

    @Test
    void sanitizeBlendPercentClampsAndFallsBackToFiftyPercentDefault() {
        assertEquals(50.0D, FogHorizonBlendMath.DEFAULT_HORIZON_BLEND_PERCENT, DOUBLE_EPS);
        assertEquals(50.0D, FogHorizonBlendMath.sanitizeBlendPercent(Double.NaN), DOUBLE_EPS);
        assertEquals(50.0D, FogHorizonBlendMath.sanitizeBlendPercent(Double.POSITIVE_INFINITY), DOUBLE_EPS);
        assertEquals(50.0D, FogHorizonBlendMath.sanitizeBlendPercent(Double.NEGATIVE_INFINITY), DOUBLE_EPS);
        assertEquals(0.0D, FogHorizonBlendMath.sanitizeBlendPercent(-25.0D), DOUBLE_EPS);
        assertEquals(100.0D, FogHorizonBlendMath.sanitizeBlendPercent(150.0D), DOUBLE_EPS);
        assertEquals(37.5D, FogHorizonBlendMath.sanitizeBlendPercent(37.5D), DOUBLE_EPS);

        assertEquals(0.0F, FogHorizonBlendMath.blendFactorFromPercent(0.0D), FLOAT_EPS);
        assertEquals(0.5F, FogHorizonBlendMath.blendFactorFromPercent(50.0D), FLOAT_EPS);
        assertEquals(1.0F, FogHorizonBlendMath.blendFactorFromPercent(100.0D), FLOAT_EPS);
    }

    @Test
    void blendPreservesCustomModdedBiomeFogColorAtZeroAndBlendsAtFiftyAndHundred() {
        // Simulated custom biome fog (e.g. No Man's Land murky bog green) and daytime sky blue
        float modFogR = 0.28F;
        float modFogG = 0.46F;
        float modFogB = 0.24F;
        float skyR = 0.48F;
        float skyG = 0.66F;
        float skyB = 0.98F;
        float[] out = new float[3];

        // 0% leaves modded fog untouched
        FogHorizonBlendMath.blendFogIntoHorizon(modFogR, modFogG, modFogB, skyR, skyG, skyB, 0.0F, out);
        assertEquals(modFogR, out[0], FLOAT_EPS);
        assertEquals(modFogG, out[1], FLOAT_EPS);
        assertEquals(modFogB, out[2], FLOAT_EPS);

        // 50% (default) blends modded biome fog halfway into sky color
        FogHorizonBlendMath.blendFogIntoHorizon(modFogR, modFogG, modFogB, skyR, skyG, skyB, 0.5F, out);
        assertEquals(0.38F, out[0], FLOAT_EPS);
        assertEquals(0.56F, out[1], FLOAT_EPS);
        assertEquals(0.61F, out[2], FLOAT_EPS);

        // 100% matches horizon sky color exactly
        FogHorizonBlendMath.blendFogIntoHorizon(modFogR, modFogG, modFogB, skyR, skyG, skyB, 1.0F, out);
        assertEquals(skyR, out[0], FLOAT_EPS);
        assertEquals(skyG, out[1], FLOAT_EPS);
        assertEquals(skyB, out[2], FLOAT_EPS);
    }

    @Test
    void computeHorizonTargetAppliesSunriseGlow() {
        float[] out = new float[3];
        FogHorizonBlendMath.computeHorizonTargetInto(
                0.20F, 0.30F, 0.60F,
                1.00F, 0.50F, 0.20F, 0.50F,
                1.0F, 0.0F, 0.0F,
                out
        );
        assertEquals(0.60F, out[0], FLOAT_EPS);
        assertEquals(0.40F, out[1], FLOAT_EPS);
        assertEquals(0.40F, out[2], FLOAT_EPS);
    }

    @Test
    void computeHorizonTargetAppliesVoidDarknessSquaring() {
        float[] out = new float[3];
        // voidScale = 0.5 -> factor = 0.25
        FogHorizonBlendMath.computeHorizonTargetInto(
                0.40F, 0.60F, 0.80F,
                0.0F, 0.0F, 0.0F, 0.0F,
                0.5F, 0.0F, 0.0F,
                out
        );
        assertEquals(0.10F, out[0], FLOAT_EPS);
        assertEquals(0.15F, out[1], FLOAT_EPS);
        assertEquals(0.20F, out[2], FLOAT_EPS);

        // Negative voidScale clamps to pitch black
        FogHorizonBlendMath.computeHorizonTargetInto(
                0.40F, 0.60F, 0.80F,
                0.0F, 0.0F, 0.0F, 0.0F,
                -0.25F, 0.0F, 0.0F,
                out
        );
        assertEquals(0.0F, out[0], FLOAT_EPS);
        assertEquals(0.0F, out[1], FLOAT_EPS);
        assertEquals(0.0F, out[2], FLOAT_EPS);
    }

    @Test
    void computeHorizonTargetAppliesBossDarkeningAndNightVisionNormalization() {
        float[] bossOut = new float[3];
        FogHorizonBlendMath.computeHorizonTargetInto(
                0.50F, 0.50F, 1.00F,
                0.0F, 0.0F, 0.0F, 0.0F,
                1.0F, 1.0F, 0.0F,
                bossOut
        );
        assertEquals(0.35F, bossOut[0], FLOAT_EPS);
        assertEquals(0.30F, bossOut[1], FLOAT_EPS);
        assertEquals(0.60F, bossOut[2], FLOAT_EPS);

        // Night vision at 1.0 normalizes max channel to 1.0 (matches FogRenderer.setupColor)
        float[] nvOut = new float[3];
        FogHorizonBlendMath.computeHorizonTargetInto(
                0.10F, 0.20F, 0.40F,
                0.0F, 0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 1.0F,
                nvOut
        );
        assertEquals(0.25F, nvOut[0], FLOAT_EPS);
        assertEquals(0.50F, nvOut[1], FLOAT_EPS);
        assertEquals(1.00F, nvOut[2], FLOAT_EPS);
    }

    @Test
    void computeHorizonTargetHandlesZeroAndSubnormalNightVisionChannelsAndClampsOutput() {
        float[] zeroChannelOut = new float[3];
        FogHorizonBlendMath.computeHorizonTargetInto(
                0.0F, 0.25F, 0.50F,
                0.0F, 0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 1.0F,
                zeroChannelOut
        );
        assertEquals(0.0F, zeroChannelOut[0], FLOAT_EPS);
        assertEquals(0.50F, zeroChannelOut[1], FLOAT_EPS);
        assertEquals(1.00F, zeroChannelOut[2], FLOAT_EPS);

        float[] subnormalOut = new float[3];
        FogHorizonBlendMath.computeHorizonTargetInto(
                1.0E-9F, 0.0F, 0.0F,
                0.0F, 0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 1.0F,
                subnormalOut
        );
        assertEquals(1.0E-9F, subnormalOut[0], FLOAT_EPS);
        assertEquals(0.0F, subnormalOut[1], FLOAT_EPS);
        assertEquals(0.0F, subnormalOut[2], FLOAT_EPS);

        float[] clampedOut = new float[3];
        FogHorizonBlendMath.computeHorizonTargetInto(
                1.5F, -0.2F, 0.5F,
                0.0F, 0.0F, 0.0F, 0.0F,
                1.0F, 0.0F, 0.0F,
                clampedOut
        );
        assertEquals(1.0F, clampedOut[0], FLOAT_EPS);
        assertEquals(0.0F, clampedOut[1], FLOAT_EPS);
        assertEquals(0.5F, clampedOut[2], FLOAT_EPS);
    }

    @Test
    void directionalTwilightFogMatchesPostProcessingAndRespectsRenderDistanceAndEnvelope() {
        float[] target = new float[3];
        FogHorizonBlendMath.computeDirectionalHorizonTargetInto(
                0.90F, 0.45F, 0.20F,
                0.5F, // voidFactor = 0.25
                0.0F,
                0.0F,
                target
        );
        assertEquals(0.225F, target[0], FLOAT_EPS);
        assertEquals(0.1125F, target[1], FLOAT_EPS);
        assertEquals(0.05F, target[2], FLOAT_EPS);

        float[] out = new float[3];
        // Render distance < 4 or zero envelope is a no-op
        FogHorizonBlendMath.applyDirectionalTwilightFogInto(0.20F, 0.30F, 0.50F, 0.90F, 0.45F, 0.20F, 1.0F, 3, out);
        assertEquals(0.20F, out[0], FLOAT_EPS);
        assertEquals(0.30F, out[1], FLOAT_EPS);
        assertEquals(0.50F, out[2], FLOAT_EPS);

        FogHorizonBlendMath.applyDirectionalTwilightFogInto(0.20F, 0.30F, 0.50F, 0.90F, 0.45F, 0.20F, 0.0F, 12, out);
        assertEquals(0.20F, out[0], FLOAT_EPS);
        assertEquals(0.30F, out[1], FLOAT_EPS);
        assertEquals(0.50F, out[2], FLOAT_EPS);

        // Full twilight at normal render distance pulls terrain fog strongly toward directional horizon target
        FogHorizonBlendMath.applyDirectionalTwilightFogInto(0.20F, 0.30F, 0.50F, 0.90F, 0.45F, 0.20F, 1.0F, 12, out);
        assertEquals(0.20F + (0.90F - 0.20F) * 0.78F, out[0], FLOAT_EPS);
        assertEquals(0.30F + (0.45F - 0.30F) * 0.78F, out[1], FLOAT_EPS);
        assertEquals(0.50F + (0.20F - 0.50F) * 0.78F, out[2], FLOAT_EPS);
    }

    @Test
    void clearAirHorizonCohesionHarmonizesClearNightAndDayWithoutOverridingZeroOrWeather() {
        // 0% strictly untouched even on crystal-clear midnight or midday; 100% stays 1.0
        assertEquals(0.0F, FogHorizonBlendMath.computeClearAirHorizonBlendFactor(0.0F, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F), FLOAT_EPS);
        assertEquals(0.0F, FogHorizonBlendMath.computeClearAirHorizonBlendFactor(0.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F), FLOAT_EPS);
        assertEquals(1.0F, FogHorizonBlendMath.computeClearAirHorizonBlendFactor(1.0F, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F), FLOAT_EPS);

        float base = 0.50F;
        float clearMidnight = FogHorizonBlendMath.computeClearAirHorizonBlendFactor(base, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        float clearMidday = FogHorizonBlendMath.computeClearAirHorizonBlendFactor(base, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        float rainyNight = FogHorizonBlendMath.computeClearAirHorizonBlendFactor(base, -1.0F, 0.0F, 0.0F, 1.0F, 0.0F);
        float overcastDay = FogHorizonBlendMath.computeClearAirHorizonBlendFactor(base, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F);
        float mistyDawn = FogHorizonBlendMath.computeClearAirHorizonBlendFactor(base, 0.15F, 0.0F, 1.0F, 0.0F, 0.0F);

        // Clear night and clear day gently tighten horizon cohesion above base 50% without erasing biome fog
        org.junit.jupiter.api.Assertions.assertTrue(clearMidnight > base + 0.10F && clearMidnight < 0.70F,
                "Expected gentle clear-night cohesion boost, got " + clearMidnight);
        org.junit.jupiter.api.Assertions.assertTrue(clearMidday > base + 0.05F && clearMidday < clearMidnight,
                "Expected subtler clear-day cohesion boost, got " + clearMidday);

        // Rain, full overcast, and thick morning mist relax back cleanly to the configured base blend factor
        assertEquals(base, rainyNight, FLOAT_EPS);
        assertEquals(base, overcastDay, FLOAT_EPS);
        assertEquals(base, mistyDawn, FLOAT_EPS);
    }
}
