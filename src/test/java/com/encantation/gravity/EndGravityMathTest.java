package com.encantation.gravity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EndGravityMathTest {
    private static final double EPS = 1.0E-9D;

    @Test
    void defaultMultiplierProducesExpectedLunarGravityAndFallScaling() {
        double k = EndGravityMath.DEFAULT_GRAVITY_MULTIPLIER;
        assertEquals(0.30D, k, EPS);
        assertTrue(EndGravityMath.isReducedGravity(k));

        // Base LivingEntity gravity (0.08) * (1 + modifier) = 0.024
        double gravityMod = EndGravityMath.gravityAttributeModifierAmount(k);
        assertEquals(-0.70D, gravityMod, EPS);
        assertEquals(0.024D, 0.08D * (1.0D + gravityMod), EPS);

        // Base safe fall distance (3.0) * (1 + modifier) = 10.0 blocks
        double safeFallMod = EndGravityMath.safeFallDistanceModifierAmount(k);
        assertEquals(10.0D, 3.0D * (1.0D + safeFallMod), EPS);

        // Base fall damage multiplier (1.0) * (1 + modifier) = 0.30
        double fallDamageMod = EndGravityMath.fallDamageMultiplierModifierAmount(k);
        assertEquals(-0.70D, fallDamageMod, EPS);
        assertEquals(0.30D, 1.0D * (1.0D + fallDamageMod), EPS);
    }

    @Test
    void unityMultiplierProducesZeroModifiersAndDisabledReductionFlag() {
        assertFalse(EndGravityMath.isReducedGravity(1.0D));
        assertEquals(0.0D, EndGravityMath.gravityAttributeModifierAmount(1.0D), EPS);
        assertEquals(0.0D, EndGravityMath.safeFallDistanceModifierAmount(1.0D), EPS);
        assertEquals(0.0D, EndGravityMath.fallDamageMultiplierModifierAmount(1.0D), EPS);
        assertEquals(0.05D, EndGravityMath.scaleGravity(0.05D, 1.0D), EPS);
    }

    @Test
    void sanitizationClampsOutOfRangeAndNonFiniteValues() {
        assertEquals(EndGravityMath.MIN_GRAVITY_MULTIPLIER, EndGravityMath.sanitizeMultiplier(0.0D), EPS);
        assertEquals(EndGravityMath.MIN_GRAVITY_MULTIPLIER, EndGravityMath.sanitizeMultiplier(-5.0D), EPS);
        assertEquals(EndGravityMath.MAX_GRAVITY_MULTIPLIER, EndGravityMath.sanitizeMultiplier(2.5D), EPS);
        assertEquals(EndGravityMath.DEFAULT_GRAVITY_MULTIPLIER, EndGravityMath.sanitizeMultiplier(Double.NaN), EPS);
        assertEquals(EndGravityMath.DEFAULT_GRAVITY_MULTIPLIER, EndGravityMath.sanitizeMultiplier(Double.POSITIVE_INFINITY), EPS);
    }

    @Test
    void scaleGravityHandlesProjectilesItemsParticlesAndZeroSafely() {
        // Arrow gravity 0.05 * 0.30 = 0.015
        assertEquals(0.015D, EndGravityMath.scaleGravity(0.05D, 0.30D), EPS);
        // Item / falling block gravity 0.04 * 0.30 = 0.012
        assertEquals(0.012D, EndGravityMath.scaleGravity(0.04D, 0.30D), EPS);
        // Ender pearl gravity 0.03 * 0.30 = 0.009
        assertEquals(0.009D, EndGravityMath.scaleGravity(0.03D, 0.30D), EPS);
        // Zero and non-finite gravity stay zero
        assertEquals(0.0D, EndGravityMath.scaleGravity(0.0D, 0.30D), EPS);
        assertEquals(0.0D, EndGravityMath.scaleGravity(Double.NaN, 0.30D), EPS);
    }

    @Test
    void nullLevelIsNeverEndDimension() {
        assertFalse(EndGravityMath.isEndDimension(null));
    }
}
