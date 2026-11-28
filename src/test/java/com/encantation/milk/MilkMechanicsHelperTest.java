package com.encantation.milk;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MilkMechanicsHelperTest {
    @Test
    void cooldownDurationIsThreeMinutes() {
        assertEquals(3_600L, MilkMechanicsHelper.MILK_COOLDOWN_TICKS);
        assertEquals(3_600L, MilkMechanicsHelper.computeCooldownUntil(0L));
        assertEquals(13_600L, MilkMechanicsHelper.computeCooldownUntil(10_000L));
        assertEquals(3_600L, MilkMechanicsHelper.computeCooldownUntil(-50L));
    }

    @Test
    void cooldownBoundaryAndRemainingTicksBehavePredictably() {
        assertFalse(MilkMechanicsHelper.isOnMilkCooldown(0L, 0L));
        assertFalse(MilkMechanicsHelper.isOnMilkCooldown(500L, 0L));
        assertFalse(MilkMechanicsHelper.isOnMilkCooldown(500L, -10L));

        long cooldownUntil = MilkMechanicsHelper.computeCooldownUntil(1_000L);
        assertEquals(4_600L, cooldownUntil);

        assertTrue(MilkMechanicsHelper.isOnMilkCooldown(1_000L, cooldownUntil));
        assertEquals(3_600L, MilkMechanicsHelper.remainingCooldownTicks(1_000L, cooldownUntil));

        assertTrue(MilkMechanicsHelper.isOnMilkCooldown(4_599L, cooldownUntil));
        assertEquals(1L, MilkMechanicsHelper.remainingCooldownTicks(4_599L, cooldownUntil));

        assertFalse(MilkMechanicsHelper.isOnMilkCooldown(4_600L, cooldownUntil));
        assertEquals(0L, MilkMechanicsHelper.remainingCooldownTicks(4_600L, cooldownUntil));

        assertFalse(MilkMechanicsHelper.isOnMilkCooldown(9_999L, cooldownUntil));
        assertEquals(0L, MilkMechanicsHelper.remainingCooldownTicks(9_999L, cooldownUntil));
    }

    @Test
    void milkNutritionalConstantsMatchSteakAndTwoStaminaBolts() {
        // Steak (Foods.COOKED_BEEF): 8 nutrition (4 shanks), 0.8F saturation modifier (12.8 saturation)
        assertEquals(8, MilkMechanicsHelper.MILK_NUTRITION);
        assertEquals(0.8F, MilkMechanicsHelper.MILK_SATURATION_MODIFIER, 1.0E-6F);

        // Steak in Modest Meals (#c:foods/cooked_meat): 8.0 health (4 full hearts) over 240 ticks (12s)
        assertEquals(8.0F, MilkMechanicsHelper.MODEST_MEALS_MILK_HEALTH, 1.0E-6F);
        assertEquals(240, MilkMechanicsHelper.MODEST_MEALS_MILK_DIGEST_TICKS);
        // 2 full stamina bolts = 4.0 half-bolts out of 20
        assertEquals(4.0F, MilkMechanicsHelper.MODEST_MEALS_MILK_STAMINA, 1.0E-6F);
    }
}
