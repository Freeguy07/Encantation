package com.encantation.turtle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TurtleUpgradeHelperTest {
    @Test
    void scuteDropThresholdsMatchConfiguredProbabilities() {
        // Adult kill: 1%
        assertTrue(TurtleUpgradeHelper.shouldDropScuteOnKill(false, 0.009F));
        assertFalse(TurtleUpgradeHelper.shouldDropScuteOnKill(false, 0.01F));
        assertFalse(TurtleUpgradeHelper.shouldDropScuteOnKill(false, 0.50F));

        // Baby kill: 50%
        assertTrue(TurtleUpgradeHelper.shouldDropScuteOnKill(true, 0.0F));
        assertTrue(TurtleUpgradeHelper.shouldDropScuteOnKill(true, 0.499F));
        assertFalse(TurtleUpgradeHelper.shouldDropScuteOnKill(true, 0.50F));

        // Brushing: 10% for adults, never for babies (like armadillos)
        assertTrue(TurtleUpgradeHelper.shouldDropScuteOnBrush(false, 0.099F));
        assertFalse(TurtleUpgradeHelper.shouldDropScuteOnBrush(false, 0.10F));
        assertFalse(TurtleUpgradeHelper.shouldDropScuteOnBrush(true, 0.0F));
        assertFalse(TurtleUpgradeHelper.shouldDropScuteOnBrush(false, Float.NaN));
    }

    @Test
    void turtleShellDoublesMaxAirOnlyWhenEquippedAndEnabled() {
        assertEquals(600, TurtleUpgradeHelper.computeMaxAirSupply(300, true, true));
        assertEquals(300, TurtleUpgradeHelper.computeMaxAirSupply(300, false, true));
        assertEquals(300, TurtleUpgradeHelper.computeMaxAirSupply(300, true, false));
        assertEquals(0, TurtleUpgradeHelper.computeMaxAirSupply(0, true, true));
    }

    @Test
    void equipmentChangeTopsOffDryLandClampsUnequipAndPreventsUnderwaterFreeAir() {
        // Equipping on dry land at full normal air seamlessly tops off to 600
        assertEquals(600, TurtleUpgradeHelper.computeAirOnEquipmentChange(300, 300, 600, false));
        // Equipping while still recovering air on land does not jump instantly
        assertEquals(200, TurtleUpgradeHelper.computeAirOnEquipmentChange(200, 300, 600, false));
        // Equipping underwater never grants free instant air
        assertEquals(300, TurtleUpgradeHelper.computeAirOnEquipmentChange(300, 300, 600, true));
        assertEquals(180, TurtleUpgradeHelper.computeAirOnEquipmentChange(180, 300, 600, true));
        // Unequipping clamps excess air back to 300
        assertEquals(300, TurtleUpgradeHelper.computeAirOnEquipmentChange(540, 600, 300, true));
        assertEquals(300, TurtleUpgradeHelper.computeAirOnEquipmentChange(600, 600, 300, false));
        assertEquals(180, TurtleUpgradeHelper.computeAirOnEquipmentChange(180, 600, 300, true));
    }

    @Test
    void hudBubbleLayoutRendersTwoRowsOfTenForTurtleShell() {
        TurtleUpgradeHelper.HudBubbleLayout fullDouble = TurtleUpgradeHelper.computeHudBubbleLayout(600, 600);
        assertEquals(20, fullDouble.fullBubbles());
        assertEquals(0, fullDouble.burstingBubbles());
        assertEquals(2, fullDouble.visibleRows());

        // Top-left bubble of row 2 begins popping at 572 air ticks (570 < 572 <= 572 -> 19 full, 1 bursting)
        TurtleUpgradeHelper.HudBubbleLayout poppingTopRow = TurtleUpgradeHelper.computeHudBubbleLayout(572, 600);
        assertEquals(19, poppingTopRow.fullBubbles());
        assertEquals(1, poppingTopRow.burstingBubbles());
        assertEquals(2, poppingTopRow.visibleRows());

        // At 300 air ticks, only the bottom row of 10 remains
        TurtleUpgradeHelper.HudBubbleLayout bottomRowOnly = TurtleUpgradeHelper.computeHudBubbleLayout(300, 600);
        assertEquals(10, bottomRowOnly.fullBubbles());
        assertEquals(0, bottomRowOnly.burstingBubbles());
        assertEquals(1, bottomRowOnly.visibleRows());

        // At 0 air ticks, no bubbles visible, 1 row height baseline
        TurtleUpgradeHelper.HudBubbleLayout empty = TurtleUpgradeHelper.computeHudBubbleLayout(0, 600);
        assertEquals(0, empty.fullBubbles());
        assertEquals(0, empty.burstingBubbles());
        assertEquals(1, empty.visibleRows());
    }
}
