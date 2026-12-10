package com.encantation.client.render;

import com.encantation.config.EncantationConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaveSkyOcclusionMathTest {

    @Test
    void configDefaultsToEnabled() {
        assertTrue(CaveSkyOcclusionMath.DEFAULT_ENABLED);
        assertTrue(EncantationConfig.getLocalHideSkyInCavesEnabled());
    }

    @Test
    void probeDirectionsAreNormalizedAndCoverUpwardConeAndBiasedLook() {
        float[] dirs = new float[CaveSkyOcclusionMath.PROBE_RAY_COUNT * 3];
        CaveSkyOcclusionMath.buildProbeDirections(0.0F, 0.0F, -1.0F, dirs);

        // Index 0: straight up
        assertEquals(0.0F, dirs[0], 1.0E-5F);
        assertEquals(1.0F, dirs[1], 1.0E-5F);
        assertEquals(0.0F, dirs[2], 1.0E-5F);

        // All 9 rays must have unit length
        float expectedConeY = (float) Math.sin(CaveSkyOcclusionMath.UPWARD_CONE_ELEVATION_RAD);
        for (int i = 0; i < CaveSkyOcclusionMath.PROBE_RAY_COUNT; i++) {
            float x = dirs[i * 3];
            float y = dirs[i * 3 + 1];
            float z = dirs[i * 3 + 2];
            double len = Math.sqrt(x * x + y * y + z * z);
            assertEquals(1.0D, len, 1.0E-4D, "Ray " + i + " should be unit length");
            if (i >= 1 && i < CaveSkyOcclusionMath.UPWARD_PROBE_COUNT) {
                assertEquals(expectedConeY, y, 1.0E-4F, "Upward cone ray " + i + " should match 48 deg elevation");
            }
        }

        // Index 7: forward look (0, 0, -1)
        int lookIdx = CaveSkyOcclusionMath.UPWARD_PROBE_COUNT * 3;
        assertEquals(0.0F, dirs[lookIdx], 1.0E-5F);
        assertEquals(0.0F, dirs[lookIdx + 1], 1.0E-5F);
        assertEquals(-1.0F, dirs[lookIdx + 2], 1.0E-5F);

        // Index 8: +14 deg upward-biased look
        int biasedIdx = (CaveSkyOcclusionMath.UPWARD_PROBE_COUNT + 1) * 3;
        float expectedBiasedY = (float) Math.sin(CaveSkyOcclusionMath.UPWARD_LOOK_PITCH_BIAS_RAD);
        float expectedBiasedZ = (float) -Math.cos(CaveSkyOcclusionMath.UPWARD_LOOK_PITCH_BIAS_RAD);
        assertEquals(0.0F, dirs[biasedIdx], 1.0E-5F);
        assertEquals(expectedBiasedY, dirs[biasedIdx + 1], 1.0E-4F);
        assertEquals(expectedBiasedZ, dirs[biasedIdx + 2], 1.0E-4F);
    }

    @Test
    void probeDirectionsHandleDegenerateAndVerticalLookVectorsSafely() {
        float[] dirs = new float[CaveSkyOcclusionMath.PROBE_RAY_COUNT * 3];

        // Vertical look up (0, 1, 0)
        CaveSkyOcclusionMath.buildProbeDirections(0.0F, 1.0F, 0.0F, dirs);
        for (int i = 0; i < CaveSkyOcclusionMath.PROBE_RAY_COUNT; i++) {
            float x = dirs[i * 3];
            float y = dirs[i * 3 + 1];
            float z = dirs[i * 3 + 2];
            assertTrue(Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z));
            assertEquals(1.0D, Math.sqrt(x * x + y * y + z * z), 1.0E-4D);
        }

        // Zero / NaN look vector falls back cleanly
        CaveSkyOcclusionMath.buildProbeDirections(Float.NaN, 0.0F, 0.0F, dirs);
        int lookIdx = CaveSkyOcclusionMath.UPWARD_PROBE_COUNT * 3;
        assertEquals(1.0D, Math.sqrt(
                dirs[lookIdx] * dirs[lookIdx]
                        + dirs[lookIdx + 1] * dirs[lookIdx + 1]
                        + dirs[lookIdx + 2] * dirs[lookIdx + 2]
        ), 1.0E-4D);
    }

    @Test
    void surfaceFastPathProtectsDenseForestCanopiesWithoutBreakingDeepCaves() {
        // Dense Dark Oak / Jungle canopy: low sky light (6) under thick leaves, but camera is at/near
        // MOTION_BLOCKING_NO_LEAVES surface height (y = 70 vs surfaceHeight = 72) -> stays open surface.
        assertTrue(CaveSkyOcclusionMath.isSurfaceFastPathOpen(70.0D, 72, 6, 6, false, false));
        assertTrue(CaveSkyOcclusionMath.isSurfaceFastPathOpen(72.0D, 72, 4, 5, false, false));

        // High local sky light (>= 12) or direct canSeeSky -> immediate open surface.
        assertTrue(CaveSkyOcclusionMath.isSurfaceFastPathOpen(40.0D, 72, 12, 10, false, false));
        assertTrue(CaveSkyOcclusionMath.isSurfaceFastPathOpen(40.0D, 72, 0, 12, false, false));
        assertTrue(CaveSkyOcclusionMath.isSurfaceFastPathOpen(40.0D, 72, 0, 0, true, false));
        assertTrue(CaveSkyOcclusionMath.isSurfaceFastPathOpen(40.0D, 72, 0, 0, false, true));

        // Deep underground cave (y = 40, surfaceHeight = 72, low sky light) -> must NOT trigger fast path.
        assertFalse(CaveSkyOcclusionMath.isSurfaceFastPathOpen(40.0D, 72, 0, 0, false, false));
        assertFalse(CaveSkyOcclusionMath.isSurfaceFastPathOpen(69.5D, 72, 11, 11, false, false));
    }

    @Test
    void sidewaysMissIntoUnloadedChunksStaysEnclosedUnderSurfaceHeightmap() {
        // Huge deep cavern where a ray runs sideways into unloaded chunks (hitBlock = false),
        // clamped at lastLoadedY = 10 while the loaded column's surface is at Y = 72, skyLight = 0.
        assertFalse(CaveSkyOcclusionMath.isRayOpenToSky(
                false,
                10.0D,
                72,
                320,
                0,
                false
        ));
    }

    @Test
    void surfaceEscapeMaxHeightEscapeAndSunlitRavineOrWindowKeepSkyOpen() {
        // Ray exits above the loaded column's MOTION_BLOCKING_NO_LEAVES surface heightmap
        assertTrue(CaveSkyOcclusionMath.isRayOpenToSky(false, 74.0D, 72, 320, 0, false));

        // Ray exits above maxBuildHeight
        assertTrue(CaveSkyOcclusionMath.isRayOpenToSky(false, 320.0D, 350, 320, 0, false));

        // Narrow ravine / diagonal crevasse or thick forest canopy: ray hits cliff/tree wall,
        // but sampled sky light along unobstructed loaded segment reaches threshold (>= 9)
        assertTrue(CaveSkyOcclusionMath.isRayOpenToSky(true, 45.0D, 72, 320, 9, false));

        // Indoor room looking through glass window at exterior sunlit block: canSeeSky sample is true
        assertTrue(CaveSkyOcclusionMath.isRayOpenToSky(true, 64.0D, 72, 320, 0, true));

        // Sealed underground cave hitting solid rock with dark segment (sky light = 8 < 9)
        assertFalse(CaveSkyOcclusionMath.isRayOpenToSky(true, 45.0D, 72, 320, 8, false));
    }

    @Test
    void targetSkyVisibilityIsFullForAnyOpenRayAndZeroForFullyEnclosed() {
        assertEquals(0.0F, CaveSkyOcclusionMath.computeTargetSkyVisibility(0, 0), 1.0E-6F);
        assertEquals(1.0F, CaveSkyOcclusionMath.computeTargetSkyVisibility(1, 0), 1.0E-6F);
        assertEquals(1.0F, CaveSkyOcclusionMath.computeTargetSkyVisibility(0, 1), 1.0E-6F);
        assertEquals(1.0F, CaveSkyOcclusionMath.computeTargetSkyVisibility(7, 2), 1.0E-6F);
    }

    @Test
    void probeDistanceIsClampedToValidRange() {
        assertEquals(CaveSkyOcclusionMath.MIN_PROBE_DISTANCE, CaveSkyOcclusionMath.resolveProbeDistance(4.0F), 1.0E-6D);
        assertEquals(64.0D, CaveSkyOcclusionMath.resolveProbeDistance(64.0F), 1.0E-6D);
        assertEquals(CaveSkyOcclusionMath.MAX_PROBE_DISTANCE, CaveSkyOcclusionMath.resolveProbeDistance(256.0F), 1.0E-6D);
        assertEquals(CaveSkyOcclusionMath.MAX_PROBE_DISTANCE, CaveSkyOcclusionMath.resolveProbeDistance(Float.NaN), 1.0E-6D);
    }

    @Test
    void asymmetricSmoothingRevealsFasterThanItHidesAndStaysClamped() {
        float dt = 0.20F;
        float revealed = CaveSkyOcclusionMath.smoothSkyVisibility(0.0F, 1.0F, dt);
        float hidden = CaveSkyOcclusionMath.smoothSkyVisibility(1.0F, 0.0F, dt);

        float revealProgress = revealed;
        float hideProgress = 1.0F - hidden;
        assertTrue(revealProgress > hideProgress,
                "Reveal progress (" + revealProgress + ") should exceed hide progress (" + hideProgress + ")");
        assertTrue(revealed > 0.5F && revealed < 1.0F);
        assertTrue(hidden > 0.5F && hidden < 1.0F);

        // Repeated steps converge cleanly to targets and trigger thresholds
        float vis = 1.0F;
        for (int i = 0; i < 100; i++) {
            vis = CaveSkyOcclusionMath.smoothSkyVisibility(vis, 0.0F, 0.05F);
        }
        assertEquals(0.0F, vis, 1.0E-6F);
        assertTrue(CaveSkyOcclusionMath.isSkyFullyHidden(vis));
        assertFalse(CaveSkyOcclusionMath.isSkyFullyVisible(vis));
        assertEquals(1.0F, CaveSkyOcclusionMath.caveEnclosure(vis), 1.0E-6F);

        for (int i = 0; i < 60; i++) {
            vis = CaveSkyOcclusionMath.smoothSkyVisibility(vis, 1.0F, 0.05F);
        }
        assertEquals(1.0F, vis, 1.0E-6F);
        assertFalse(CaveSkyOcclusionMath.isSkyFullyHidden(vis));
        assertTrue(CaveSkyOcclusionMath.isSkyFullyVisible(vis));
        assertEquals(0.0F, CaveSkyOcclusionMath.caveEnclosure(vis), 1.0E-6F);

        // Non-positive or NaN dt keeps current clamped value
        assertEquals(0.42F, CaveSkyOcclusionMath.smoothSkyVisibility(0.42F, 0.0F, 0.0F), 1.0E-6F);
        assertEquals(0.42F, CaveSkyOcclusionMath.smoothSkyVisibility(0.42F, 0.0F, Float.NaN), 1.0E-6F);
    }
}
