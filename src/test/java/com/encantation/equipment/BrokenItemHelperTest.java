package com.encantation.equipment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BrokenItemHelperTest {

    @Test
    void eligibilityRequiresEnabledDamageableMaxDamageAboveOneAndNotBlacklisted() {
        assertTrue(BrokenItemHelper.isEligible(true, true, 2, false));
        assertTrue(BrokenItemHelper.isEligible(true, true, 1561, false));

        assertFalse(BrokenItemHelper.isEligible(false, true, 1561, false));
        assertFalse(BrokenItemHelper.isEligible(true, false, 1561, false));
        assertFalse(BrokenItemHelper.isEligible(true, true, 1, false));
        assertFalse(BrokenItemHelper.isEligible(true, true, 0, false));
        assertFalse(BrokenItemHelper.isEligible(true, true, -5, false));
        assertFalse(BrokenItemHelper.isEligible(true, true, 1561, true));
    }

    @Test
    void brokenDamageTriggersAtOneRemainingDurabilityAndClearsOnceRepaired() {
        assertFalse(BrokenItemHelper.isBrokenDamage(0, 100));
        assertFalse(BrokenItemHelper.isBrokenDamage(98, 100));
        assertTrue(BrokenItemHelper.isBrokenDamage(99, 100));
        assertTrue(BrokenItemHelper.isBrokenDamage(100, 100));

        // Minimum eligible maxDamage == 2: damage 0 is usable, damage 1 is broken.
        assertFalse(BrokenItemHelper.isBrokenDamage(0, 2));
        assertTrue(BrokenItemHelper.isBrokenDamage(1, 2));

        // maxDamage <= 1 is never broken.
        assertFalse(BrokenItemHelper.isBrokenDamage(0, 1));
        assertFalse(BrokenItemHelper.isBrokenDamage(1, 1));
    }

    @Test
    void durabilityDamageTransitionsToBrokenOnceAndClampsToOneDurabilityLeft() {
        // Normal wear before broken threshold
        BrokenItemHelper.DamageResolution normal = BrokenItemHelper.resolveDurabilityDamage(97, 1, 100);
        assertEquals(98, normal.clampedDamage());
        assertFalse(normal.alreadyBroken());
        assertFalse(normal.transitionedToBroken());

        // Single-point hit landing directly on maxDamage - 1 enters broken state once
        BrokenItemHelper.DamageResolution exactEdge = BrokenItemHelper.resolveDurabilityDamage(98, 1, 100);
        assertEquals(99, exactEdge.clampedDamage());
        assertFalse(exactEdge.alreadyBroken());
        assertTrue(exactEdge.transitionedToBroken());

        // Multi-point hit that would exceed maxDamage clamps to maxDamage - 1 and transitions once
        BrokenItemHelper.DamageResolution overshoot = BrokenItemHelper.resolveDurabilityDamage(95, 25, 100);
        assertEquals(99, overshoot.clampedDamage());
        assertFalse(overshoot.alreadyBroken());
        assertTrue(overshoot.transitionedToBroken());

        // Integer overflow delta still clamps cleanly to maxDamage - 1
        BrokenItemHelper.DamageResolution overflow = BrokenItemHelper.resolveDurabilityDamage(50, Integer.MAX_VALUE, 100);
        assertEquals(99, overflow.clampedDamage());
        assertFalse(overflow.alreadyBroken());
        assertTrue(overflow.transitionedToBroken());
    }

    @Test
    void alreadyBrokenItemRejectsFurtherDurabilityLossWithoutRetriggeringFeedback() {
        BrokenItemHelper.DamageResolution repeat = BrokenItemHelper.resolveDurabilityDamage(99, 1, 100);
        assertEquals(99, repeat.clampedDamage());
        assertTrue(repeat.alreadyBroken());
        assertFalse(repeat.transitionedToBroken());

        BrokenItemHelper.DamageResolution bigRepeat = BrokenItemHelper.resolveDurabilityDamage(99, 50, 100);
        assertEquals(99, bigRepeat.clampedDamage());
        assertTrue(bigRepeat.alreadyBroken());
        assertFalse(bigRepeat.transitionedToBroken());

        // Already above maxDamage - 1 (e.g. from external command) also stays clamped without feedback
        BrokenItemHelper.DamageResolution overDamaged = BrokenItemHelper.resolveDurabilityDamage(100, 1, 100);
        assertEquals(99, overDamaged.clampedDamage());
        assertTrue(overDamaged.alreadyBroken());
        assertFalse(overDamaged.transitionedToBroken());
    }

    @Test
    void nonPositiveDamageAndIneligibleMaxDamagePassThroughUntouched() {
        BrokenItemHelper.DamageResolution repairDelta = BrokenItemHelper.resolveDurabilityDamage(99, -10, 100);
        assertEquals(89, repairDelta.clampedDamage());
        assertFalse(repairDelta.alreadyBroken());
        assertFalse(repairDelta.transitionedToBroken());

        BrokenItemHelper.DamageResolution zeroDelta = BrokenItemHelper.resolveDurabilityDamage(99, 0, 100);
        assertEquals(99, zeroDelta.clampedDamage());
        assertFalse(zeroDelta.alreadyBroken());
        assertFalse(zeroDelta.transitionedToBroken());

        BrokenItemHelper.DamageResolution singleUse = BrokenItemHelper.resolveDurabilityDamage(0, 1, 1);
        assertEquals(1, singleUse.clampedDamage());
        assertFalse(singleUse.alreadyBroken());
        assertFalse(singleUse.transitionedToBroken());
    }
}
