package com.encantation.client.render;

/**
 * Pure math helpers for the subtle underwater blur post-processing overlay.
 */
public final class UnderwaterBlurMath {
    public static final float REFERENCE_HEIGHT = 1080.0F;
    public static final float MIN_RESOLUTION_SCALE = 0.5F;
    public static final float MAX_RESOLUTION_SCALE = 4.0F;

    /** Subtle blur radius in framebuffer pixels at 1080p when fully submerged. */
    public static final float BASE_BLUR_RADIUS_PX = 2.0F;

    /** Corner-fit barrel fisheye distortion coefficient when fully submerged. */
    public static final float BASE_FISHEYE_STRENGTH = 0.28F;

    /** Seconds to smoothly fade in when submerging under water. */
    public static final float FADE_IN_SECONDS = 0.18F;

    /** Seconds to smoothly fade out when surfacing from water. */
    public static final float FADE_OUT_SECONDS = 0.25F;

    /** Maximum per-frame delta clamp so frame stalls or pauses do not cause abrupt jumps. */
    public static final float MAX_FRAME_DELTA_SECONDS = 0.1F;

    /** Threshold below which the blur pass is skipped with zero GPU cost. */
    public static final float ACTIVE_EPSILON = 0.001F;

    private UnderwaterBlurMath() {
    }

    public static float clamp01(float value) {
        if (!Float.isFinite(value) || value <= 0.0F) {
            return 0.0F;
        }
        return Math.min(value, 1.0F);
    }

    /**
     * Advances the raw submersion intensity in {@code [0, 1]} smoothly toward {@code 1} when
     * submerged or {@code 0} when above water.
     */
    public static float stepIntensity(float currentIntensity, boolean submerged, float deltaSeconds) {
        float clampedCurrent = clamp01(currentIntensity);
        if (!Float.isFinite(deltaSeconds) || deltaSeconds <= 0.0F) {
            return clampedCurrent;
        }
        float dt = Math.min(deltaSeconds, MAX_FRAME_DELTA_SECONDS);
        if (submerged) {
            return clamp01(clampedCurrent + dt / FADE_IN_SECONDS);
        }
        return clamp01(clampedCurrent - dt / FADE_OUT_SECONDS);
    }

    /**
     * Smoothstep easing applied to the linear fade intensity so entering and leaving water
     * starts and finishes without sharp transitions.
     */
    public static float smoothIntensity(float rawIntensity) {
        float t = clamp01(rawIntensity);
        return t * t * (3.0F - 2.0F * t);
    }

    /**
     * Resolution normalization factor relative to 1080p so the underwater blur looks identically
     * subtle across 720p, 1080p, 1440p, and 4K displays.
     */
    public static float resolutionScale(int framebufferHeight) {
        if (framebufferHeight <= 0) {
            return 1.0F;
        }
        float scale = framebufferHeight / REFERENCE_HEIGHT;
        if (scale < MIN_RESOLUTION_SCALE) {
            return MIN_RESOLUTION_SCALE;
        }
        return Math.min(scale, MAX_RESOLUTION_SCALE);
    }

    public static boolean isActive(float rawIntensity) {
        return Float.isFinite(rawIntensity) && rawIntensity > ACTIVE_EPSILON;
    }

    /**
     * Computes the final blur kernel radius in framebuffer pixels for the current frame.
     */
    public static float effectiveBlurRadiusPx(float rawIntensity, int framebufferHeight) {
        if (!isActive(rawIntensity)) {
            return 0.0F;
        }
        return BASE_BLUR_RADIUS_PX * smoothIntensity(rawIntensity) * resolutionScale(framebufferHeight);
    }

    /**
     * Computes the active barrel fisheye strength for the current submersion intensity.
     */
    public static float effectiveFisheyeStrength(float rawIntensity) {
        if (!isActive(rawIntensity)) {
            return 0.0F;
        }
        return BASE_FISHEYE_STRENGTH * smoothIntensity(rawIntensity);
    }

    /**
     * CPU mirror of the shader's corner-fit aspect-correct barrel fisheye radial scale factor
     * for NDC coordinates {@code (ndcX, ndcY)} in {@code [-1, 1]^2}.
     */
    public static double fisheyeWarpScale(double ndcX, double ndcY, double aspectRatio, double strength) {
        if (!Double.isFinite(strength) || strength <= 0.0D) {
            return 1.0D;
        }
        double safeAspect = Double.isFinite(aspectRatio) && aspectRatio > 0.0D ? aspectRatio : 1.0D;
        double aspect2 = safeAspect * safeAspect;
        double r2Norm = (ndcX * ndcX * aspect2 + ndcY * ndcY) / (aspect2 + 1.0D);
        return (1.0D + strength * r2Norm) / (1.0D + strength);
    }
}
