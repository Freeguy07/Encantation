package com.encantation.client.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GammaHelperTest {
    @Test
    void defaultVanillaBrightnessIsLockedToMoody() {
        assertEquals(0.0D, GammaHelper.DEFAULT_VANILLA_BRIGHTNESS, 1e-9);
    }

    @Test
    void sliderBoundsAndDefaultMatchConsoleEditionScale() {
        assertEquals(0, GammaHelper.MIN_SLIDER);
        assertEquals(50, GammaHelper.DEFAULT_SLIDER);
        assertEquals(100, GammaHelper.MAX_SLIDER);

        assertEquals(0, GammaHelper.clampSlider(-25));
        assertEquals(0, GammaHelper.clampSlider(0));
        assertEquals(50, GammaHelper.clampSlider(50));
        assertEquals(100, GammaHelper.clampSlider(100));
        assertEquals(100, GammaHelper.clampSlider(250));
    }

    @Test
    void consoleGammaRangeMatchesNeutralMidpointCurve() {
        assertEquals(0.5D, GammaHelper.sliderToConsoleGamma(0), 1e-9);
        assertEquals(1.0D, GammaHelper.sliderToConsoleGamma(50), 1e-9);
        assertEquals(2.0D, GammaHelper.sliderToConsoleGamma(100), 1e-9);

        assertEquals(2.0F, GammaHelper.sliderToExponentFloat(0), 1e-6F);
        assertEquals(1.0F, GammaHelper.sliderToExponentFloat(50), 1e-6F);
        assertEquals(0.5F, GammaHelper.sliderToExponentFloat(100), 1e-6F);

        assertTrue(GammaHelper.isNeutralExponent(1.0F));
        assertTrue(GammaHelper.isNeutralExponent(GammaHelper.sliderToExponentFloat(50)));
        assertFalse(GammaHelper.isNeutralExponent(GammaHelper.sliderToExponentFloat(75)));
    }

    @Test
    void pureBlackAndPureWhiteAreAlwaysPreservedByExponentCurve() {
        int[] sliders = {0, 15, 35, 50, 75, 100};
        for (int slider : sliders) {
            float exponent = GammaHelper.sliderToExponentFloat(slider);
            assertEquals(0.0F, (float) Math.pow(0.0D, exponent), 1e-6F, "Pure black must stay black at slider=" + slider);
            assertEquals(1.0F, (float) Math.pow(1.0D, exponent), 1e-6F, "Pure white must stay white at slider=" + slider);
        }
    }

    @Test
    void consoleGammaScalesMonotonicallyAcrossFullRange() {
        float prevMidtone = -1.0F;
        for (int slider = 0; slider <= 100; slider += 5) {
            float midtone = (float) Math.pow(0.5D, GammaHelper.sliderToExponentFloat(slider));
            assertTrue(midtone > prevMidtone, "Midtone should increase strictly with slider=" + slider);
            prevMidtone = midtone;
        }

        // Slider 0 darkens strongly (exp 2.0); slider 50 is neutral (exp 1.0); slider 100 lifts strongly (exp 0.5).
        assertTrue(GammaHelper.sliderToExponentFloat(0) > 1.0F);
        assertEquals(1.0F, GammaHelper.sliderToExponentFloat(50), 1e-6F);
        assertTrue(GammaHelper.sliderToExponentFloat(100) < GammaHelper.sliderToExponentFloat(50));
    }

    @Test
    void eyeAdaptationGammaBoostLiftsEffectiveGammaAndLowersExponent() {
        assertEquals(1.00F, GammaHelper.computeEffectiveGamma(50, 0.0F), 1e-6F);
        assertEquals(1.20F, GammaHelper.computeEffectiveGamma(50, 0.20F), 1e-6F);
        assertEquals(1.00F, GammaHelper.computeEffectiveGamma(50, -0.50F), 1e-6F);

        float unadaptedExp = GammaHelper.computeEffectiveExponent(50, 0.0F);
        float adaptedExp = GammaHelper.computeEffectiveExponent(50, 0.20F);
        assertEquals(1.0F, unadaptedExp, 1e-6F);
        assertEquals(1.0F / 1.20F, adaptedExp, 1e-6F);
        assertTrue(adaptedExp < unadaptedExp, "Eye adaptation boost should lower exponent to brighten dark tones");
    }

    @Test
    void formatSliderValueClampsAndFormatsAsInteger() {
        assertEquals("0", GammaHelper.formatSliderValue(-10));
        assertEquals("50", GammaHelper.formatSliderValue(50));
        assertEquals("100", GammaHelper.formatSliderValue(150));
    }

    @Test
    void sliderToExponentFloatMatchesDoubleFormulaAcrossRange() {
        for (int slider = -10; slider <= 110; slider++) {
            float expected = (float) (1.0D / GammaHelper.sliderToConsoleGamma(slider));
            assertEquals(
                    expected,
                    GammaHelper.sliderToExponentFloat(slider),
                    0.0F,
                    "Exponent LUT mismatch at slider=" + slider
            );
        }
    }
}
