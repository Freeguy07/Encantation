package com.encantation.lighting;

/**
 * Pure math for Encantation's eye-adapted darkness color range and saturation suppression
 * (scotopic Purkinje vision + tonal/chroma compression), inspired by More Darkness.
 *
 * <p>Kept completely free of Minecraft registry/client static initialization so unit tests run
 * without full game bootstrap.</p>
 */
public final class DarknessVisionMath {
    /** Minimum effective luminance clamped before log2 EV conversion (~EV -7.97). */
    public static final float MIN_LUMINANCE = 0.004F;

    /** EV threshold where mesopic/scotopic rod engagement begins (log2(0.15) ≈ -2.74). */
    public static final float DARK_START_EV = -2.74F;

    /** EV threshold where scotopic rod engagement reaches 100% (log2(~0.03125) = -5.0). */
    public static final float DARK_FULL_EV = -5.0F;

    /** Delay in seconds before dark adaptation begins after entering darkness (rod-cone onset). */
    public static final float DARK_ONSET_DELAY_SECONDS = 3.0F;

    /** Exponential time constant in seconds for slow dark adaptation. */
    public static final float DARK_ADAPTATION_SECONDS = 12.0F;

    /** Exponential time constant in seconds for fast light adaptation recovery. */
    public static final float LIGHT_ADAPTATION_SECONDS = 1.2F;

    /** Maximum frame delta accepted per step to prevent spikes during hitches/loading. */
    public static final float MAX_FRAME_DELTA_SECONDS = 0.1F;

    /** Below this suppression strength, the post-process shader skips darkness work entirely. */
    public static final float ACTIVE_EPSILON = 0.001F;

    /** Subtle eye-adaptation gamma boost added at full scotopic dark adaptation (+0.20 gamma). */
    public static final float EYE_ADAPTATION_MAX_GAMMA_BOOST = 0.20F;

    /** Maximum vanilla lightmap brightness boost added at full dark adaptation (+0.05 = 5%). */
    public static final float EYE_ADAPTATION_MAX_BRIGHTNESS_BOOST = 0.05F;

    /** Perceived linear ambient luminance for dark maroon Nether (Rec.709 luma of NETHER_MAROON_AMBIENT). */
    public static final float DARK_NETHER_AMBIENT_LUMA =
            0.2126F * DimensionLightingMath.NETHER_MAROON_AMBIENT_R
                    + 0.7152F * DimensionLightingMath.NETHER_MAROON_AMBIENT_G
                    + 0.0722F * DimensionLightingMath.NETHER_MAROON_AMBIENT_B;

    /** Perceived linear ambient luminance for dark purple End (#34244F post-gamma ≈ 0.026 linear luma). */
    public static final float DARK_END_AMBIENT_LUMA = 0.026F;

    /** Vanilla Nether ambient light floor. */
    public static final float VANILLA_NETHER_AMBIENT_LUMA = 0.10F;

    /** Vanilla bright End lightmap luminance (well above DARK_START_EV). */
    public static final float VANILLA_END_AMBIENT_LUMA = 0.25F;

    /** Effective luminance floor restored by full Night Vision or underwater Conduit Power. */
    public static final float NIGHT_VISION_MIN_LUMA = 0.45F;

    /** Additional scene luminance surge contributed by an End flash at peak intensity. */
    public static final float END_FLASH_LUMA_CONTRIBUTION = 0.45F;

    /** Maximum effective light level in Minecraft. */
    public static final float MAX_LIGHT_LEVEL = 15.0F;

    private static final float INV_LN2 = (float) (1.0D / Math.log(2.0D));

    private DarknessVisionMath() {
    }

    /**
     * Mutable eye adaptation state advanced once per rendered frame.
     */
    public static final class AdaptationState {
        private float adaptationEv;
        private float darkTimerSeconds;

        public AdaptationState() {
            reset();
        }

        public void reset() {
            this.adaptationEv = 0.0F;
            this.darkTimerSeconds = 0.0F;
        }

        public float getAdaptationEv() {
            return this.adaptationEv;
        }

        public float getDarkTimerSeconds() {
            return this.darkTimerSeconds;
        }

        public float getRodEngagement() {
            return rodEngagementFromEv(this.adaptationEv);
        }
    }

    /**
     * Converts linear scene luminance to exposure value stops ({@code log2(max(luminance, MIN_LUMINANCE))}).
     */
    public static float luminanceToEv(float luminance) {
        float safe = Float.isFinite(luminance) ? Math.max(luminance, MIN_LUMINANCE) : MIN_LUMINANCE;
        return (float) Math.log(safe) * INV_LN2;
    }

    /**
     * Maps adapted exposure value to scotopic rod engagement in {@code [0, 1]} using a squared
     * rod-cone break curve.
     */
    public static float rodEngagementFromEv(float adaptationEv) {
        if (!Float.isFinite(adaptationEv) || adaptationEv >= DARK_START_EV) {
            return 0.0F;
        }
        if (adaptationEv <= DARK_FULL_EV) {
            return 1.0F;
        }
        float t = (DARK_START_EV - adaptationEv) / (DARK_START_EV - DARK_FULL_EV);
        t = clamp01(t);
        return t * t;
    }

    /**
     * Returns {@code true} when suppression is strong enough to warrant running the post-process shader.
     */
    public static boolean isActive(float suppression) {
        return Float.isFinite(suppression) && suppression > ACTIVE_EPSILON;
    }

    /**
     * Computes the subtle eye-adaptation gamma lift ({@code 0.0 .. +0.20}) for the given
     * scotopic rod engagement strength.
     */
    public static float gammaBoostFromSuppression(float suppression) {
        if (!isActive(suppression)) {
            return 0.0F;
        }
        return EYE_ADAPTATION_MAX_GAMMA_BOOST * clamp01(suppression);
    }

    /**
     * Computes the subtle eye-adaptation lightmap brightness lift ({@code 0.0 .. +0.05}, i.e. up to 5%)
     * for the given scotopic rod engagement strength.
     */
    public static float brightnessBoostFromSuppression(float suppression) {
        if (!isActive(suppression)) {
            return 0.0F;
        }
        return EYE_ADAPTATION_MAX_BRIGHTNESS_BOOST * clamp01(suppression);
    }

    /**
     * Advances human eye adaptation toward {@code sceneLuminance} over {@code deltaSeconds} and
     * returns the updated scotopic rod engagement in {@code [0, 1]}.
     */
    public static float stepAdaptation(AdaptationState state, float sceneLuminance, float deltaSeconds) {
        if (state == null) {
            return 0.0F;
        }
        float clampedDt = Float.isFinite(deltaSeconds)
                ? Math.max(0.0F, Math.min(MAX_FRAME_DELTA_SECONDS, deltaSeconds))
                : 0.0F;
        if (clampedDt <= 0.0F) {
            return state.getRodEngagement();
        }

        float screenEv = luminanceToEv(sceneLuminance);
        if (screenEv < state.adaptationEv) {
            // Entering a darker environment: wait out the initial rod-cone onset delay.
            if (state.darkTimerSeconds < DARK_ONSET_DELAY_SECONDS) {
                state.darkTimerSeconds += clampedDt;
                if (state.darkTimerSeconds > DARK_ONSET_DELAY_SECONDS) {
                    float overflow = state.darkTimerSeconds - DARK_ONSET_DELAY_SECONDS;
                    state.darkTimerSeconds = DARK_ONSET_DELAY_SECONDS;
                    float alpha = 1.0F - (float) Math.exp(-overflow / DARK_ADAPTATION_SECONDS);
                    state.adaptationEv += (screenEv - state.adaptationEv) * alpha;
                }
            } else {
                float alpha = 1.0F - (float) Math.exp(-clampedDt / DARK_ADAPTATION_SECONDS);
                state.adaptationEv += (screenEv - state.adaptationEv) * alpha;
            }
        } else {
            // Entering brighter light: recover rapidly.
            float alpha = 1.0F - (float) Math.exp(-clampedDt / LIGHT_ADAPTATION_SECONDS);
            state.adaptationEv += (screenEv - state.adaptationEv) * alpha;
            if (screenEv >= DARK_START_EV) {
                state.darkTimerSeconds = 0.0F;
            } else {
                state.darkTimerSeconds = Math.max(0.0F, state.darkTimerSeconds - clampedDt);
            }
        }

        return state.getRodEngagement();
    }

    /**
     * Continuous zero-ambient light curve {@code f / (4 - 3f)} for {@code lightLevel} in {@code [0, 15]}.
     */
    public static float continuousZeroAmbientBrightness(float lightLevel) {
        if (!Float.isFinite(lightLevel) || lightLevel <= 0.0F) {
            return 0.0F;
        }
        float f = Math.min(lightLevel, MAX_LIGHT_LEVEL) / MAX_LIGHT_LEVEL;
        return f / (4.0F - 3.0F * f);
    }

    /**
     * Computes effective linear scene luminance in {@code [MIN_LUMINANCE, 1.0]} from probed sky/block
     * light, dimension lighting state, weather/End flashes, Night Vision, and Warden Darkness.
     */
    public static float computeSceneLuminance(
            float skyLight,
            float skyBrightness,
            boolean hasSkyLight,
            float blockLight,
            float dimensionAmbientLuma,
            float endFlashWorldIntensity,
            float nightVisionScale,
            float darkenWorldAmount
    ) {
        float skyContrib = hasSkyLight
                ? continuousZeroAmbientBrightness(skyLight) * clamp01(skyBrightness)
                : 0.0F;
        float blockContrib = continuousZeroAmbientBrightness(blockLight);
        float ambientFloor = Float.isFinite(dimensionAmbientLuma) ? Math.max(0.0F, dimensionAmbientLuma) : 0.0F;
        float flashContrib = clamp01(endFlashWorldIntensity) * END_FLASH_LUMA_CONTRIBUTION;

        float baseLuma = Math.max(Math.max(skyContrib, blockContrib), ambientFloor) + flashContrib;

        float darken = clamp01(darkenWorldAmount);
        if (darken > 0.0F) {
            baseLuma *= (1.0F - 0.85F * darken);
        }

        float nv = clamp01(nightVisionScale);
        if (nv > 0.0F) {
            float targetLuma = Math.max(baseLuma, NIGHT_VISION_MIN_LUMA);
            baseLuma = baseLuma + (targetLuma - baseLuma) * nv;
        }

        return Math.max(MIN_LUMINANCE, Math.min(1.0F, baseLuma));
    }

    /**
     * Resolves the perceived linear ambient luminance floor for a dimension's dark baseline.
     */
    public static float resolveDimensionAmbientLuma(
            boolean isOverworld,
            boolean isNether,
            boolean isEnd,
            boolean pitchBlackCaves,
            boolean darkMaroonNether,
            boolean pitchBlackEnd,
            float vanillaDimensionAmbientLight
    ) {
        if (isOverworld) {
            return pitchBlackCaves
                    ? DimensionLightingMath.CAVE_AMBIENT_FLOOR
                    : DimensionLightingMath.VANILLA_AMBIENT_FLOOR;
        }
        if (isNether) {
            return darkMaroonNether ? DARK_NETHER_AMBIENT_LUMA : VANILLA_NETHER_AMBIENT_LUMA;
        }
        if (isEnd) {
            return pitchBlackEnd ? DARK_END_AMBIENT_LUMA : VANILLA_END_AMBIENT_LUMA;
        }
        float safeAmbient = Float.isFinite(vanillaDimensionAmbientLight)
                ? Math.max(0.0F, vanillaDimensionAmbientLight)
                : 0.0F;
        return Math.max(DimensionLightingMath.VANILLA_AMBIENT_FLOOR, safeAmbient);
    }

    /**
     * Computes how much Overworld cave lightmap shadow headroom ({@code [0, 1]}) should be enabled
     * so unlit cave surfaces retain non-zero texture detail in the 8-bit framebuffer for smooth
     * per-frame eye-adaptation brightness ramping.
     */
    public static float computeCaveShadowHeadroom(
            boolean isOverworld,
            boolean pitchBlackCaves,
            boolean darknessSuppressionEnabled,
            float nightVisionScale
    ) {
        if (!isOverworld || !pitchBlackCaves || !darknessSuppressionEnabled) {
            return 0.0F;
        }
        return 1.0F - clamp01(nightVisionScale);
    }

    /**
     * CPU mirror of the GLSL {@code applyEyeAdaptedBrightness} vanilla {@code notGamma} brightness
     * lift ({@code 0%..5%}) for a single channel with no cave shadow headroom.
     */
    public static float applyEyeAdaptedBrightnessChannelCpu(float channel, float suppression) {
        float c = clamp01(channel);
        float s = clamp01(suppression);
        if (s <= 0.0001F) {
            return c;
        }
        float brightness = EYE_ADAPTATION_MAX_BRIGHTNESS_BOOST * s;
        float inv = 1.0F - c;
        float inv2 = inv * inv;
        float notGamma = 1.0F - inv2 * inv2;
        return lerp(c, notGamma, brightness);
    }

    /**
     * CPU mirror of the GLSL {@code applyEyeAdaptedBrightness(rgb, suppression, shadowHeadroom)}
     * function: smoothly maps precision-preserving cave headroom from pitch black ({@code s=0}) to
     * faint adapted visibility ({@code s=1}) and applies the {@code 0%..5%} vanilla {@code notGamma}
     * brightness lift in 32-bit float before Console gamma.
     */
    public static void applyEyeAdaptedBrightnessCpu(
            float r,
            float g,
            float b,
            float suppression,
            float shadowHeadroom,
            float[] outRgb
    ) {
        float cr = clamp01(r);
        float cg = clamp01(g);
        float cb = clamp01(b);
        float s = clamp01(suppression);
        float h = clamp01(shadowHeadroom);

        if (h > 0.0001F) {
            float luma = 0.2126F * cr + 0.7152F * cg + 0.0722F * cb;
            float toe = smoothstep(0.007F, 0.024F, luma);
            float unadaptedScale = 0.04F + 0.96F * toe;
            float adaptedScale = 0.65F + 0.35F * toe;
            float headroomScale = lerp(1.0F, lerp(unadaptedScale, adaptedScale, s), h);
            cr *= headroomScale;
            cg *= headroomScale;
            cb *= headroomScale;
        }

        outRgb[0] = applyEyeAdaptedBrightnessChannelCpu(cr, s);
        outRgb[1] = applyEyeAdaptedBrightnessChannelCpu(cg, s);
        outRgb[2] = applyEyeAdaptedBrightnessChannelCpu(cb, s);
    }

    /**
     * CPU mirror of the GLSL {@code applyDarknessVision} shader function (without screen-space
     * dithering) for deterministic unit testing. Runs after the combined Console + eye-adaptation
     * gamma curve, suppressing dim saturation and chroma range toward luminance-preserving cool
     * Purkinje rod vision without fighting the eye-adaptation brightness/gamma lift.
     */
    public static void applyDarknessVisionCpu(
            float r,
            float g,
            float b,
            float suppression,
            float[] outRgb
    ) {
        float cr = clamp01(r);
        float cg = clamp01(g);
        float cb = clamp01(b);
        float s = clamp01(suppression);
        if (s <= 0.0001F) {
            outRgb[0] = cr;
            outRgb[1] = cg;
            outRgb[2] = cb;
            return;
        }

        float luma = 0.2126F * cr + 0.7152F * cg + 0.0722F * cb;
        float dim = 1.0F - smoothstep(0.02F, 0.26F, luma);
        float scotopic = dim * s;

        float rodLuma = 0.08F * cr + 0.62F * cg + 0.30F * cb;
        float effectiveLuma = lerp(luma, rodLuma, 0.55F * scotopic);
        // Luminance-normalized Purkinje rod tint (Rec.709 dot = 1.000) so cool shift never darkens gray.
        float nightR = effectiveLuma * 0.903F;
        float nightG = effectiveLuma * 1.010F;
        float nightB = effectiveLuma * 1.190F;

        float midDim = (1.0F - smoothstep(0.08F, 0.42F, luma)) * s;
        float midFactor = midDim * 0.28F;
        float midR = lerp(cr, luma, midFactor);
        float midG = lerp(cg, luma, midFactor);
        float midB = lerp(cb, luma, midFactor);

        float mixFactor = scotopic * 0.92F;
        outRgb[0] = clamp01(lerp(midR, nightR, mixFactor));
        outRgb[1] = clamp01(lerp(midG, nightG, mixFactor));
        outRgb[2] = clamp01(lerp(midB, nightB, mixFactor));
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0F - 2.0F * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value)) {
            return 0.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, value));
    }
}
