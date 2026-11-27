package com.encantation.lighting;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EndFlashMathTest {
    private static final float EPS = 1.0E-4F;

    @Test
    void combineFlashIntensitiesUsesBoundedScreenBlending() {
        assertEquals(0.0F, EndFlashMath.combineFlashIntensities(null, 2), EPS);
        assertEquals(0.0F, EndFlashMath.combineFlashIntensities(new float[]{0.5F}, 0), EPS);
        assertEquals(0.6F, EndFlashMath.combineFlashIntensities(new float[]{0.6F}, 1), EPS);

        // Screen blend of 0.5 and 0.5 is 1 - (0.5 * 0.5) = 0.75
        assertEquals(0.75F, EndFlashMath.combineFlashIntensities(new float[]{0.5F, 0.5F}, 2), EPS);

        // Non-finite and out-of-range inputs are safely clamped
        assertEquals(1.0F, EndFlashMath.combineFlashIntensities(new float[]{Float.NaN, 2.0F, -1.0F}, 3), EPS);
    }

    @Test
    void applyLavenderFlashLightingAddsExactLavenderTintAndClampsToOne() {
        Vector3f base = new Vector3f(0.1F, 0.1F, 0.1F);
        EndFlashMath.applyLavenderFlashLighting(base, 0.0F);
        assertEquals(0.1F, base.x, EPS);
        assertEquals(0.1F, base.y, EPS);
        assertEquals(0.1F, base.z, EPS);

        EndFlashMath.applyLavenderFlashLighting(base, 1.0F);
        assertEquals(0.1F + EndFlashMath.LAVENDER_LIGHT_R * EndFlashMath.MAX_WORLD_LIGHT_STRENGTH, base.x, EPS);
        assertEquals(0.1F + EndFlashMath.LAVENDER_LIGHT_G * EndFlashMath.MAX_WORLD_LIGHT_STRENGTH, base.y, EPS);
        assertEquals(0.1F + EndFlashMath.LAVENDER_LIGHT_B * EndFlashMath.MAX_WORLD_LIGHT_STRENGTH, base.z, EPS);
        assertTrue(base.z > base.x && base.x > base.y, "Lavender flash light should satisfy B > R > G");

        Vector3f bright = new Vector3f(0.95F, 0.95F, 0.95F);
        EndFlashMath.applyLavenderFlashLighting(bright, 1.0F);
        assertEquals(1.0F, bright.x, EPS);
        assertEquals(1.0F, bright.y, EPS);
        assertEquals(1.0F, bright.z, EPS);
    }

    @Test
    void deadStarReappearVisibilityStaysZeroDuringDarkWindowThenSmoothlyRamps() {
        EndFlashState.DeadStar dead = new EndFlashState.DeadStar(0, 0.0F, 1.0F, 0.0F, 100L, 100, 50);
        assertEquals(1.0F, dead.visibilityAt(95L, 0.0F), EPS);
        assertEquals(0.0F, dead.visibilityAt(100L, 0.0F), EPS);
        assertEquals(0.0F, dead.visibilityAt(199L, 0.0F), EPS);
        assertEquals(0.0F, dead.visibilityAt(200L, 0.0F), EPS);

        float mid = dead.visibilityAt(225L, 0.0F);
        assertEquals(0.5F, mid, EPS);
        assertEquals(1.0F, dead.visibilityAt(250L, 0.0F), EPS);

        EndFlashState.DeadStar instantFade = new EndFlashState.DeadStar(0, 0.0F, 1.0F, 0.0F, 100L, 100, 0);
        assertEquals(1.0F, instantFade.visibilityAt(200L, 0.0F), EPS);
    }

    @Test
    void buildCameraBillboardAxesHandlesDegenerateOriginSafely() {
        Vector3f right = new Vector3f();
        Vector3f up = new Vector3f();
        EndFlashMath.buildCameraBillboardAxes(0.0F, 0.0F, 0.0F, right, up);
        assertEquals(1.0F, right.x, EPS);
        assertEquals(0.0F, right.y, EPS);
        assertEquals(0.0F, right.z, EPS);
        assertEquals(0.0F, up.x, EPS);
        assertEquals(1.0F, up.y, EPS);
        assertEquals(0.0F, up.z, EPS);
    }

    @Test
    void computeIntensityHandlesInvalidDurationsAndBoundaryTicks() {
        assertEquals(0.0F, EndFlashMath.computeIntensity(0L, 0), EPS);
        assertEquals(0.0F, EndFlashMath.computeIntensity(10L, -5), EPS);
        assertEquals(0.0F, EndFlashMath.computeIntensity(-1L, 100), EPS);
        assertEquals(0.0F, EndFlashMath.computeIntensity(100L, 100), EPS);
        assertEquals(1.0F, EndFlashMath.computeIntensity(25L, 100), EPS);
    }
}
