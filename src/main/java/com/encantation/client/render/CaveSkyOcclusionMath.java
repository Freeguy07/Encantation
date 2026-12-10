package com.encantation.client.render;

import net.minecraft.util.Mth;

/**
 * Pure, unit-testable math for crevasse-safe Overworld underground sky occlusion.
 *
 * <p>Generates a deterministic 9-ray probe pattern (straight up, 6-ray upward cone at 48°
 * elevation, camera forward look, and +14° upward-biased look), evaluates per-ray open-sky
 * rules (surface heightmap escape and loaded-segment sky light) without relying on unloaded
 * chunks, and applies asymmetric frame-rate-independent exponential smoothing (fast reveal,
 * gentle hide) to drive smooth sky/cloud fading and full render suppression underground.</p>
 */
public final class CaveSkyOcclusionMath {
    public static final boolean DEFAULT_ENABLED = true;

    public static final int UPWARD_CONE_RAY_COUNT = 6;
    public static final int UPWARD_PROBE_COUNT = 1 + UPWARD_CONE_RAY_COUNT;
    public static final int LOOK_PROBE_COUNT = 2;
    public static final int PROBE_RAY_COUNT = UPWARD_PROBE_COUNT + LOOK_PROBE_COUNT;

    /** Minimum sky light at camera / 1 block above for zero-raycast surface fast path. */
    public static final int SURFACE_FAST_PATH_SKY_LIGHT_THRESHOLD = 12;
    /** Minimum sky light along a ray's unobstructed loaded segment (tolerates thick forest canopies). */
    public static final int RAY_SAMPLE_SKY_LIGHT_THRESHOLD = 9;
    /** Vertical margin below {@code MOTION_BLOCKING_NO_LEAVES} still treated as open surface under dense trees. */
    public static final int SURFACE_HEIGHTMAP_FAST_PATH_MARGIN = 2;

    public static final double MIN_PROBE_DISTANCE = 16.0D;
    public static final double MAX_PROBE_DISTANCE = 96.0D;

    /** Elevation angle of the 6-ray overhead cone (48° above horizontal). */
    public static final double UPWARD_CONE_ELEVATION_RAD = Math.toRadians(48.0D);
    /** Upward pitch bias added to the secondary look-direction probe (+14°). */
    public static final double UPWARD_LOOK_PITCH_BIAS_RAD = Math.toRadians(14.0D);
    private static final double MAX_LOOK_PITCH_RAD = Math.toRadians(85.0D);

    /** Fast reveal time constant (~0.14s) when approaching a cave mouth, window, or skylight. */
    public static final float REVEAL_TIME_CONSTANT_SECONDS = 0.14F;
    /** Gentle hide time constant (~0.55s) when stepping deeper into an enclosed cave. */
    public static final float HIDE_TIME_CONSTANT_SECONDS = 0.55F;

    public static final float FULLY_HIDDEN_THRESHOLD = 0.001F;
    public static final float FULLY_VISIBLE_THRESHOLD = 0.999F;
    private static final float SNAP_EPSILON = 0.0005F;

    private static final float CONE_SIN_ELEV = (float) Math.sin(UPWARD_CONE_ELEVATION_RAD);
    private static final float CONE_COS_ELEV = (float) Math.cos(UPWARD_CONE_ELEVATION_RAD);
    private static final float[] CONE_COS_AZIMUTH = new float[UPWARD_CONE_RAY_COUNT];
    private static final float[] CONE_SIN_AZIMUTH = new float[UPWARD_CONE_RAY_COUNT];

    static {
        for (int i = 0; i < UPWARD_CONE_RAY_COUNT; i++) {
            double angle = (Math.PI * 2.0D * i) / UPWARD_CONE_RAY_COUNT;
            CONE_COS_AZIMUTH[i] = (float) Math.cos(angle);
            CONE_SIN_AZIMUTH[i] = (float) Math.sin(angle);
        }
    }

    private CaveSkyOcclusionMath() {
    }

    /**
     * Populates {@code outDirs} (length {@code >= PROBE_RAY_COUNT * 3}) with 9 normalized unit
     * probe vectors:
     * <ul>
     *   <li>Index {@code 0}: straight up {@code (0, 1, 0)}</li>
     *   <li>Indices {@code 1..6}: 6-ray upward cone at 48° elevation spaced 60° apart</li>
     *   <li>Index {@code 7}: normalized camera forward look direction</li>
     *   <li>Index {@code 8}: forward look direction pitched upward by +14°</li>
     * </ul>
     */
    public static void buildProbeDirections(float lookX, float lookY, float lookZ, float[] outDirs) {
        // 0: Straight up
        outDirs[0] = 0.0F;
        outDirs[1] = 1.0F;
        outDirs[2] = 0.0F;

        // 1..6: Tilted upward cone at 48 deg elevation
        for (int i = 0; i < UPWARD_CONE_RAY_COUNT; i++) {
            int base = (1 + i) * 3;
            outDirs[base] = CONE_COS_ELEV * CONE_COS_AZIMUTH[i];
            outDirs[base + 1] = CONE_SIN_ELEV;
            outDirs[base + 2] = CONE_COS_ELEV * CONE_SIN_AZIMUTH[i];
        }

        // 7: Camera forward look direction
        double lx = Float.isFinite(lookX) ? lookX : 0.0D;
        double ly = Float.isFinite(lookY) ? lookY : 0.0D;
        double lz = Float.isFinite(lookZ) ? lookZ : -1.0D;
        double lenSq = lx * lx + ly * ly + lz * lz;
        if (lenSq < 1.0E-8D) {
            lx = 0.0D;
            ly = 0.0D;
            lz = -1.0D;
        } else {
            double invLen = 1.0D / Math.sqrt(lenSq);
            lx *= invLen;
            ly *= invLen;
            lz *= invLen;
        }
        int lookBase = UPWARD_PROBE_COUNT * 3;
        outDirs[lookBase] = (float) lx;
        outDirs[lookBase + 1] = (float) ly;
        outDirs[lookBase + 2] = (float) lz;

        // 8: Upward-biased look direction (+14 deg pitch)
        double horizLen = Math.hypot(lx, lz);
        double pitch = Math.asin(Mth.clamp(ly, -1.0D, 1.0D));
        double biasedPitch = Math.min(pitch + UPWARD_LOOK_PITCH_BIAS_RAD, MAX_LOOK_PITCH_RAD);
        double hx;
        double hz;
        if (horizLen > 1.0E-5D) {
            hx = lx / horizLen;
            hz = lz / horizLen;
        } else {
            hx = 0.0D;
            hz = -1.0D;
            biasedPitch = MAX_LOOK_PITCH_RAD;
        }
        double cosBiased = Math.cos(biasedPitch);
        double sinBiased = Math.sin(biasedPitch);
        int biasedBase = (UPWARD_PROBE_COUNT + 1) * 3;
        outDirs[biasedBase] = (float) (hx * cosBiased);
        outDirs[biasedBase + 1] = (float) sinBiased;
        outDirs[biasedBase + 2] = (float) (hz * cosBiased);
    }

    /**
     * Evaluates the zero-raycast surface fast path on the camera's own loaded column.
     *
     * <p>Treats the camera as immediately on the open surface if sky light is high ({@code >= 12}),
     * the column sees sky directly, or the camera stands at/near the column's
     * {@code MOTION_BLOCKING_NO_LEAVES} heightmap ({@code >= surfaceHeight - 2}), avoiding false
     * cave occlusion under dense Dark Oak, Jungle, or modded forest canopies.</p>
     */
    public static boolean isSurfaceFastPathOpen(
            double cameraY,
            int surfaceHeightAtCamera,
            int cameraSkyLight,
            int aboveSkyLight,
            boolean canSeeSkyAtCamera,
            boolean canSeeSkyAbove
    ) {
        if (canSeeSkyAtCamera || canSeeSkyAbove) {
            return true;
        }
        if (cameraSkyLight >= SURFACE_FAST_PATH_SKY_LIGHT_THRESHOLD
                || aboveSkyLight >= SURFACE_FAST_PATH_SKY_LIGHT_THRESHOLD) {
            return true;
        }
        return Double.isFinite(cameraY)
                && cameraY >= (double) (surfaceHeightAtCamera - SURFACE_HEIGHTMAP_FAST_PATH_MARGIN);
    }

    /**
     * Pure per-ray open-sky evaluator combining surface-heightmap escape and loaded-segment sky light.
     *
     * @param hitBlock                   whether the visual raycast struck an opaque block
     * @param lastLoadedY                world Y coordinate of the last verified loaded point along the ray
     * @param surfaceHeightAtLastLoaded  {@code MOTION_BLOCKING_NO_LEAVES} height at that verified loaded column
     * @param maxBuildHeight             level's maximum build height
     * @param maxSampledSkyLight         highest {@code LightLayer.SKY} value sampled along the unobstructed loaded segment
     * @param canSeeSkyAtSample          whether any loaded sample along the unobstructed segment can see sky directly
     */
    public static boolean isRayOpenToSky(
            boolean hitBlock,
            double lastLoadedY,
            int surfaceHeightAtLastLoaded,
            int maxBuildHeight,
            int maxSampledSkyLight,
            boolean canSeeSkyAtSample
    ) {
        if (!hitBlock
                && Double.isFinite(lastLoadedY)
                && (lastLoadedY >= (double) maxBuildHeight || lastLoadedY >= (double) surfaceHeightAtLastLoaded)) {
            return true;
        }
        return canSeeSkyAtSample || maxSampledSkyLight >= RAY_SAMPLE_SKY_LIGHT_THRESHOLD;
    }

    /**
     * Maps open-ray counts to target sky visibility. Any genuine open ray (upward or look-direction)
     * keeps full {@code 1.0F} target visibility so narrow ravines and skylights never dim abruptly
     * when shifting camera pitch; zero open rays drive {@code 0.0F}.
     */
    public static float computeTargetSkyVisibility(int openUpwardRays, int openLookRays) {
        return (openLookRays > 0 || openUpwardRays > 0) ? 1.0F : 0.0F;
    }

    /**
     * Resolves the clamped probe raycast distance in blocks from the client's render distance.
     */
    public static double resolveProbeDistance(float renderDistanceBlocks) {
        double safe = Float.isFinite(renderDistanceBlocks) ? renderDistanceBlocks : MAX_PROBE_DISTANCE;
        return Mth.clamp(safe, MIN_PROBE_DISTANCE, MAX_PROBE_DISTANCE);
    }

    /**
     * Frame-rate-independent asymmetric exponential smoother for {@code skyVisibility in [0, 1]}:
     * reveals promptly ({@link #REVEAL_TIME_CONSTANT_SECONDS}) and hides gently
     * ({@link #HIDE_TIME_CONSTANT_SECONDS}).
     */
    public static float smoothSkyVisibility(float current, float target, float dtSeconds) {
        float clampedCurrent = clamp01(current);
        float clampedTarget = clamp01(target);
        if (!Float.isFinite(dtSeconds) || dtSeconds <= 0.0F) {
            return clampedCurrent;
        }
        float delta = clampedTarget - clampedCurrent;
        if (Math.abs(delta) <= SNAP_EPSILON) {
            return clampedTarget;
        }
        float tau = delta > 0.0F ? REVEAL_TIME_CONSTANT_SECONDS : HIDE_TIME_CONSTANT_SECONDS;
        float alpha = (float) (1.0D - Math.exp(-(double) dtSeconds / (double) tau));
        float next = clampedCurrent + delta * Mth.clamp(alpha, 0.0F, 1.0F);
        if (Math.abs(clampedTarget - next) <= SNAP_EPSILON) {
            return clampedTarget;
        }
        return clamp01(next);
    }

    /**
     * Returns {@code true} when sky, celestial bodies, and clouds have faded completely out and
     * their draw passes can be skipped entirely.
     */
    public static boolean isSkyFullyHidden(float skyVisibility) {
        return !Float.isFinite(skyVisibility) || skyVisibility <= FULLY_HIDDEN_THRESHOLD;
    }

    /**
     * Returns {@code true} when sky visibility is effectively full ({@code >= 0.999F}).
     */
    public static boolean isSkyFullyVisible(float skyVisibility) {
        return Float.isFinite(skyVisibility) && skyVisibility >= FULLY_VISIBLE_THRESHOLD;
    }

    /**
     * Returns normalized cave enclosure {@code 1.0F - skyVisibility} in {@code [0.0F, 1.0F]}
     * for reuse by future cave fog color and bedrock void fog passes.
     */
    public static float caveEnclosure(float skyVisibility) {
        return 1.0F - clamp01(skyVisibility);
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value)) {
            return 1.0F;
        }
        return Mth.clamp(value, 0.0F, 1.0F);
    }
}
