package com.encantation.client.render;

import java.util.Locale;

/**
 * Pure math and calibration helpers for gameplay gamma correction.
 *
 * <p>Slider scale and behavior are modeled after The Outlast Trials' Brightness Calibration
 * slider: integer range {@code 0..100} with {@code 50} as the neutral baseline ({@code DisplayGamma = 2.2}),
 * mapping linearly across {@code [1.6, 2.8]} and applying a true power curve
 * {@code pow(rgb, 2.2 / displayGamma)} so pure black ({@code 0.0}) always remains pitch black.</p>
 */
public final class GammaHelper {
    public static final double DEFAULT_VANILLA_BRIGHTNESS = 0.25D;

    public static final int MIN_SLIDER = 0;
    public static final int DEFAULT_SLIDER = 50;
    public static final int MAX_SLIDER = 100;

    public static final double MIN_DISPLAY_GAMMA = 1.6D;
    public static final double BASELINE_DISPLAY_GAMMA = 2.2D;
    public static final double MAX_DISPLAY_GAMMA = 2.8D;

    private static final float[] EXPONENT_LUT = buildExponentLut();

    private GammaHelper() {
    }

    private static float[] buildExponentLut() {
        float[] lut = new float[MAX_SLIDER - MIN_SLIDER + 1];
        for (int slider = MIN_SLIDER; slider <= MAX_SLIDER; slider++) {
            lut[slider - MIN_SLIDER] = (float) (BASELINE_DISPLAY_GAMMA / sliderToDisplayGamma(slider));
        }
        return lut;
    }

    public static int clampSlider(int slider) {
        if (slider < MIN_SLIDER) {
            return MIN_SLIDER;
        }
        if (slider > MAX_SLIDER) {
            return MAX_SLIDER;
        }
        return slider;
    }

    public static boolean isNeutralSlider(int slider) {
        return clampSlider(slider) == DEFAULT_SLIDER;
    }

    /**
     * Maps slider value {@code [0..100]} linearly onto UE-style display gamma {@code [1.6..2.8]},
     * with {@code 50 -> 2.2}.
     */
    public static double sliderToDisplayGamma(int slider) {
        int clamped = clampSlider(slider);
        double t = (double) (clamped - MIN_SLIDER) / (double) (MAX_SLIDER - MIN_SLIDER);
        return MIN_DISPLAY_GAMMA + t * (MAX_DISPLAY_GAMMA - MIN_DISPLAY_GAMMA);
    }

    /**
     * Returns the precomputed {@code float} shader power exponent {@code 2.2 / displayGamma}
     * from a static lookup table without runtime division.
     */
    public static float sliderToExponentFloat(int slider) {
        return EXPONENT_LUT[clampSlider(slider) - MIN_SLIDER];
    }

    public static String formatSliderValue(int slider) {
        return String.format(Locale.ROOT, "%d", clampSlider(slider));
    }
}
