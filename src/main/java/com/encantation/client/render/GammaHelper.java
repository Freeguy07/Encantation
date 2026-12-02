package com.encantation.client.render;

import java.util.Locale;

/**
 * Pure math and calibration helpers for Encantation's locked Moody vanilla lightmap brightness
 * and Legacy Console Edition-style gameplay gamma correction.
 *
 * <p>Vanilla lightmap brightness ({@code options.gamma}) is locked to {@code 0.0} (Moody),
 * while the {@code 0..100} Gamma slider (default {@code 50}) maps smoothly onto
 * {@code [0.5, 2.0]} ({@code 2^((slider - 50) / 50)}, with {@code 0 -> 0.5},
 * {@code 50 -> 1.0} neutral, and {@code 100 -> 2.0}), applying
 * {@code pow(rgb, 1.0 / effectiveGamma)} to the 3D world so pure black ({@code 0.0})
 * stays pitch black and HUD/menus remain untouched.</p>
 */
public final class GammaHelper {
    /** Fixed vanilla lightmap brightness locked to Moody (0.0). */
    public static final double DEFAULT_VANILLA_BRIGHTNESS = 0.0D;

    public static final int MIN_SLIDER = 0;
    public static final int DEFAULT_SLIDER = 50;
    public static final int MAX_SLIDER = 100;

    /** Gameplay gamma range: 0 -> 0.5, 50 (default) -> 1.0 (neutral), 100 -> 2.0. */
    public static final double MIN_CONSOLE_GAMMA = 0.5D;
    public static final double DEFAULT_CONSOLE_GAMMA = 1.0D;
    public static final double MAX_CONSOLE_GAMMA = 2.0D;

    private static final float NEUTRAL_EXPONENT_EPSILON = 1.0E-4F;

    private static final float[] EXPONENT_LUT = buildExponentLut();

    private GammaHelper() {
    }

    private static float[] buildExponentLut() {
        float[] lut = new float[MAX_SLIDER - MIN_SLIDER + 1];
        for (int slider = MIN_SLIDER; slider <= MAX_SLIDER; slider++) {
            lut[slider - MIN_SLIDER] = (float) (1.0D / sliderToConsoleGamma(slider));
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

    public static boolean isNeutralExponent(float exponent) {
        return !Float.isFinite(exponent) || Math.abs(exponent - 1.0F) <= NEUTRAL_EXPONENT_EPSILON;
    }

    /**
     * Maps slider value {@code [0..100]} smoothly onto gamma {@code [0.5..2.0]} via
     * {@code 2^((slider - 50) / 50)}, with {@code 0 -> 0.5}, {@code 50 -> 1.0} (neutral),
     * and {@code 100 -> 2.0}.
     */
    public static double sliderToConsoleGamma(int slider) {
        int clamped = clampSlider(slider);
        if (clamped == DEFAULT_SLIDER) {
            return DEFAULT_CONSOLE_GAMMA;
        }
        double normalized = (double) (clamped - DEFAULT_SLIDER) / (double) (MAX_SLIDER - DEFAULT_SLIDER);
        return Math.pow(2.0D, normalized);
    }

    /**
     * Returns the precomputed {@code float} shader power exponent {@code 1.0 / consoleGamma}
     * from a static lookup table without runtime division.
     */
    public static float sliderToExponentFloat(int slider) {
        return EXPONENT_LUT[clampSlider(slider) - MIN_SLIDER];
    }

    /**
     * Combines the player's Console-style base gamma with a non-negative eye-adaptation gamma boost.
     */
    public static float computeEffectiveGamma(int slider, float eyeAdaptationGammaBoost) {
        float baseGamma = (float) sliderToConsoleGamma(slider);
        float safeBoost = Float.isFinite(eyeAdaptationGammaBoost)
                ? Math.max(0.0F, eyeAdaptationGammaBoost)
                : 0.0F;
        return baseGamma + safeBoost;
    }

    /**
     * Computes the shader power exponent {@code 1.0 / (consoleGamma + eyeAdaptationGammaBoost)}.
     */
    public static float computeEffectiveExponent(int slider, float eyeAdaptationGammaBoost) {
        float safeBoost = Float.isFinite(eyeAdaptationGammaBoost)
                ? Math.max(0.0F, eyeAdaptationGammaBoost)
                : 0.0F;
        if (safeBoost <= 0.0F) {
            return sliderToExponentFloat(slider);
        }
        float exponent = 1.0F / ((float) sliderToConsoleGamma(slider) + safeBoost);
        return isNeutralExponent(exponent) ? 1.0F : exponent;
    }

    public static String formatSliderValue(int slider) {
        return String.format(Locale.ROOT, "%d", clampSlider(slider));
    }
}
