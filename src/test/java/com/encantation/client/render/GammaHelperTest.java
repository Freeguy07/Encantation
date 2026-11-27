package com.encantation.client.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GammaHelperTest {
    @Test
    void defaultVanillaBrightnessIs25Percent() {
        assertEquals(0.25D, GammaHelper.DEFAULT_VANILLA_BRIGHTNESS, 1e-9);
    }

    @Test
    void sliderBoundsAndDefaultMatchOutlastTrialsCalibrationScale() {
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
    void neutralSliderIsExactIdentity() {
        assertTrue(GammaHelper.isNeutralSlider(50));
        assertFalse(GammaHelper.isNeutralSlider(49));
        assertFalse(GammaHelper.isNeutralSlider(51));

        assertEquals(2.2D, GammaHelper.sliderToDisplayGamma(50), 1e-9);
        assertEquals(1.0F, GammaHelper.sliderToExponentFloat(50), 0.0F);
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
    void displayGammaScalesMonotonicallyAcrossOutlastRange() {
        assertEquals(1.6D, GammaHelper.sliderToDisplayGamma(0), 1e-9);
        assertEquals(2.2D, GammaHelper.sliderToDisplayGamma(50), 1e-9);
        assertEquals(2.8D, GammaHelper.sliderToDisplayGamma(100), 1e-9);

        float prevMidtone = -1.0F;
        for (int slider = 0; slider <= 100; slider += 5) {
            float midtone = (float) Math.pow(0.5D, GammaHelper.sliderToExponentFloat(slider));
            assertTrue(midtone > prevMidtone, "Midtone should increase strictly with slider=" + slider);
            prevMidtone = midtone;
        }

        // Below 50 darkens midtones (exponent > 1); above 50 brightens midtones (exponent < 1).
        assertTrue(GammaHelper.sliderToExponentFloat(0) > 1.0F);
        assertTrue(GammaHelper.sliderToExponentFloat(100) < 1.0F);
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
            float expected = GammaHelper.isNeutralSlider(slider)
                    ? 1.0F
                    : (float) (GammaHelper.BASELINE_DISPLAY_GAMMA / GammaHelper.sliderToDisplayGamma(slider));
            assertEquals(
                    expected,
                    GammaHelper.sliderToExponentFloat(slider),
                    0.0F,
                    "Exponent LUT mismatch at slider=" + slider
            );
        }
        assertEquals(1.0F, GammaHelper.sliderToExponentFloat(50), 0.0F);
    }
}
