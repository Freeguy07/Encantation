package com.encantation.oxygen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OxygenMechanicsHelperTest {
    @Test
    void bubblesToAirTicksUsesThirtyTicksPerBubbleEvenWithDoubledMaxAir() {
        assertEquals(60, OxygenMechanicsHelper.bubblesToAirTicks(300, OxygenMechanicsHelper.DAMAGE_LOSS_BUBBLES));
        assertEquals(90, OxygenMechanicsHelper.bubblesToAirTicks(300, OxygenMechanicsHelper.BOTTLE_RESTORE_BUBBLES));
        // Turtle Shell doubles maxAir to 600 (20 bubbles); 1 bubble stays 30 ticks so bottle still restores 3 bubbles (90 ticks).
        assertEquals(60, OxygenMechanicsHelper.bubblesToAirTicks(600, 2));
        assertEquals(90, OxygenMechanicsHelper.bubblesToAirTicks(600, 3));
        assertEquals(50, OxygenMechanicsHelper.bubblesToAirTicks(50, 3));
        assertEquals(0, OxygenMechanicsHelper.bubblesToAirTicks(300, 0));
        assertEquals(0, OxygenMechanicsHelper.bubblesToAirTicks(0, 2));
    }

    @Test
    void damageAirLossSubtractsTwoBubblesAndClampsWithoutInterruptingDrowningCountdown() {
        assertEquals(240, OxygenMechanicsHelper.applyDamageAirLoss(300, 300, OxygenMechanicsHelper.DAMAGE_LOSS_BUBBLES));
        assertEquals(90, OxygenMechanicsHelper.applyDamageAirLoss(150, 300, OxygenMechanicsHelper.DAMAGE_LOSS_BUBBLES));
        assertEquals(0, OxygenMechanicsHelper.applyDamageAirLoss(40, 300, OxygenMechanicsHelper.DAMAGE_LOSS_BUBBLES));
        assertEquals(0, OxygenMechanicsHelper.applyDamageAirLoss(0, 300, OxygenMechanicsHelper.DAMAGE_LOSS_BUBBLES));
        assertEquals(-12, OxygenMechanicsHelper.applyDamageAirLoss(-12, 300, OxygenMechanicsHelper.DAMAGE_LOSS_BUBBLES));
    }

    @Test
    void bottleAirRestoreAddsThreeBubblesFromZeroFloorAndClampsToMax() {
        assertEquals(210, OxygenMechanicsHelper.applyBottleAirRestore(120, 300, OxygenMechanicsHelper.BOTTLE_RESTORE_BUBBLES));
        assertEquals(300, OxygenMechanicsHelper.applyBottleAirRestore(260, 300, OxygenMechanicsHelper.BOTTLE_RESTORE_BUBBLES));
        assertEquals(90, OxygenMechanicsHelper.applyBottleAirRestore(0, 300, OxygenMechanicsHelper.BOTTLE_RESTORE_BUBBLES));
        assertEquals(90, OxygenMechanicsHelper.applyBottleAirRestore(-15, 300, OxygenMechanicsHelper.BOTTLE_RESTORE_BUBBLES));
        assertEquals(300, OxygenMechanicsHelper.applyBottleAirRestore(300, 300, OxygenMechanicsHelper.BOTTLE_RESTORE_BUBBLES));
        assertEquals(490, OxygenMechanicsHelper.applyBottleAirRestore(400, 600, OxygenMechanicsHelper.BOTTLE_RESTORE_BUBBLES));
        assertEquals(600, OxygenMechanicsHelper.applyBottleAirRestore(550, 600, OxygenMechanicsHelper.BOTTLE_RESTORE_BUBBLES));
    }
}
