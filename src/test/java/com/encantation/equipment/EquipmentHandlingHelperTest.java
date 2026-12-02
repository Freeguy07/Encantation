package com.encantation.equipment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EquipmentHandlingHelperTest {

    @Test
    void enemyHitDurabilitySuppressionOnlyReducesVanillaTwoPointPenalty() {
        assertEquals(1, EquipmentHandlingHelper.resolveEnemyHitDurabilityDamage(2, true));
        assertEquals(1, EquipmentHandlingHelper.resolveEnemyHitDurabilityDamage(1, true));
        assertEquals(0, EquipmentHandlingHelper.resolveEnemyHitDurabilityDamage(0, true));
        assertEquals(3, EquipmentHandlingHelper.resolveEnemyHitDurabilityDamage(3, true));
        assertEquals(2, EquipmentHandlingHelper.resolveEnemyHitDurabilityDamage(2, false));
    }

    @Test
    void shovelKnockbackMultiplierScalesBaseSprintAndEnchantStrengthByOnePointFive() {
        // Base hit knockback (0.4 -> 0.6)
        assertEquals(0.6D, EquipmentHandlingHelper.scaleShovelKnockback(0.4D, true), 1.0E-9D);
        // Sprint or Knockback I extra knockback (0.5 -> 0.75)
        assertEquals(0.75D, EquipmentHandlingHelper.scaleShovelKnockback(0.5D, true), 1.0E-9D);
        // Knockback II extra knockback (1.0 -> 1.5)
        assertEquals(1.5D, EquipmentHandlingHelper.scaleShovelKnockback(1.0D, true), 1.0E-9D);
        // Disabled or non-positive unchanged
        assertEquals(0.4D, EquipmentHandlingHelper.scaleShovelKnockback(0.4D, false), 1.0E-9D);
        assertEquals(0.0D, EquipmentHandlingHelper.scaleShovelKnockback(0.0D, true), 1.0E-9D);
        assertEquals(-0.2D, EquipmentHandlingHelper.scaleShovelKnockback(-0.2D, true), 1.0E-9D);
    }

    @Test
    void hoeAdditionalReachSanitizesAndFormatsCleanly() {
        assertEquals(3.0D, EquipmentHandlingHelper.sanitizeHoeAdditionalReach(3.0D), 1.0E-9D);
        assertEquals(0.0D, EquipmentHandlingHelper.sanitizeHoeAdditionalReach(-2.0D), 1.0E-9D);
        assertEquals(16.0D, EquipmentHandlingHelper.sanitizeHoeAdditionalReach(50.0D), 1.0E-9D);
        assertEquals(3.0D, EquipmentHandlingHelper.sanitizeHoeAdditionalReach(Double.NaN), 1.0E-9D);
        assertEquals(3.0D, EquipmentHandlingHelper.sanitizeHoeAdditionalReach(Double.POSITIVE_INFINITY), 1.0E-9D);

        assertEquals("3", EquipmentHandlingHelper.formatReachValue(3.0D));
        assertEquals("3.5", EquipmentHandlingHelper.formatReachValue(3.5D));
        assertEquals("2.25", EquipmentHandlingHelper.formatReachValue(2.25D));
        assertEquals("0", EquipmentHandlingHelper.formatReachValue(0.0D));
    }

    @Test
    void enemyHitNestingTracksDepthSafely() {
        assertFalse(EquipmentHandlingHelper.isInEnemyHit());
        EquipmentHandlingHelper.enterEnemyHit();
        assertTrue(EquipmentHandlingHelper.isInEnemyHit());
        EquipmentHandlingHelper.enterEnemyHit();
        assertTrue(EquipmentHandlingHelper.isInEnemyHit());
        EquipmentHandlingHelper.exitEnemyHit();
        assertTrue(EquipmentHandlingHelper.isInEnemyHit());
        EquipmentHandlingHelper.exitEnemyHit();
        assertFalse(EquipmentHandlingHelper.isInEnemyHit());
        // Extra exit never goes negative
        EquipmentHandlingHelper.exitEnemyHit();
        assertFalse(EquipmentHandlingHelper.isInEnemyHit());
    }
}
