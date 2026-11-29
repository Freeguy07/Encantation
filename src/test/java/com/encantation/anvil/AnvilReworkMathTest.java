package com.encantation.anvil;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnvilReworkMathTest {
    @Test
    void anvilRepairRestoresFiftyPercentOfMaxDurabilityPerMaterial() {
        // Iron pickaxe (250 max durability) at 12% remaining durability (damage = 220):
        // +50% (+125) -> 62% remaining (damage = 95) -> +50% (+125) -> 100% (damage = 0).
        assertEquals(125, AnvilReworkMath.anvilRepairAmount(250));
        assertEquals(95, AnvilReworkMath.computeAnvilRepairedDamage(220, 250));
        assertEquals(0, AnvilReworkMath.computeAnvilRepairedDamage(95, 250));
    }

    @Test
    void anvilRepairRoundsUpForOddMaxDurabilitySoTwoMaterialsAlwaysReachFull() {
        // Leather helmet (55 max durability): ceil(27.5) = 28.
        // At 1 durability remaining (damage = 54): 54 - 28 = 26 -> 26 - 28 = 0.
        assertEquals(28, AnvilReworkMath.anvilRepairAmount(55));
        assertEquals(26, AnvilReworkMath.computeAnvilRepairedDamage(54, 55));
        assertEquals(0, AnvilReworkMath.computeAnvilRepairedDamage(26, 55));
    }

    @Test
    void anvilRepairHandlesUndamagedAndInvalidInputsSafely() {
        assertEquals(0, AnvilReworkMath.anvilRepairAmount(0));
        assertEquals(0, AnvilReworkMath.anvilRepairAmount(-10));
        assertEquals(1, AnvilReworkMath.anvilRepairAmount(1));

        assertEquals(0, AnvilReworkMath.computeAnvilRepairedDamage(0, 250));
        assertEquals(0, AnvilReworkMath.computeAnvilRepairedDamage(-5, 250));
        assertEquals(40, AnvilReworkMath.computeAnvilRepairedDamage(40, 0));
    }

    @Test
    void craftingRepairRestoresFivePercentPerMaterial() {
        // Diamond sword (1561 max durability) at ~10% remaining (damage = 1405):
        // 1 diamond -> round(78.05) = 78 restored (~15% remaining)
        // 2 diamonds -> round(156.1) = 156 restored (~20% remaining)
        // 3 diamonds -> round(234.15) = 234 restored (~25% remaining)
        assertEquals(78, AnvilReworkMath.craftingRepairAmount(1561, 1));
        assertEquals(156, AnvilReworkMath.craftingRepairAmount(1561, 2));
        assertEquals(234, AnvilReworkMath.craftingRepairAmount(1561, 3));

        assertEquals(1327, AnvilReworkMath.computeCraftingRepairedDamage(1405, 1561, 1));
        assertEquals(1249, AnvilReworkMath.computeCraftingRepairedDamage(1405, 1561, 2));
        assertEquals(1171, AnvilReworkMath.computeCraftingRepairedDamage(1405, 1561, 3));
    }

    @Test
    void craftingRepairScalesUpToEightMaterialsAndClampsAtZeroDamage() {
        // Iron tool (250 max): 5% = 12.5 per material; 8 materials in 3x3 grid = 40% = 100 durability.
        assertEquals(100, AnvilReworkMath.craftingRepairAmount(250, 8));
        assertEquals(20, AnvilReworkMath.computeCraftingRepairedDamage(120, 250, 8));
        assertEquals(0, AnvilReworkMath.computeCraftingRepairedDamage(60, 250, 8));
    }

    @Test
    void craftingRepairMinimumOnePointAndHandlesInvalidInputsSafely() {
        // Very small durability item still restores at least 1 durability per material.
        assertEquals(1, AnvilReworkMath.craftingRepairAmount(5, 1));
        assertEquals(3, AnvilReworkMath.computeCraftingRepairedDamage(4, 5, 1));

        assertEquals(0, AnvilReworkMath.craftingRepairAmount(0, 2));
        assertEquals(0, AnvilReworkMath.craftingRepairAmount(250, 0));
        assertEquals(0, AnvilReworkMath.craftingRepairAmount(250, -3));

        assertEquals(0, AnvilReworkMath.computeCraftingRepairedDamage(0, 250, 2));
        assertEquals(50, AnvilReworkMath.computeCraftingRepairedDamage(50, 250, 0));
        assertEquals(50, AnvilReworkMath.computeCraftingRepairedDamage(50, 0, 2));
    }

    @Test
    void craftingMaterialsNeededStopsConsumingOnceFullDurabilityIsReached() {
        // Iron pickaxe (250 max): 1 material = 13, 2 = 25, 3 = 38, 4 = 50, 8 = 100.
        assertEquals(0, AnvilReworkMath.craftingMaterialsNeeded(0, 250));
        assertEquals(0, AnvilReworkMath.craftingMaterialsNeeded(50, 0));
        assertEquals(1, AnvilReworkMath.craftingMaterialsNeeded(1, 250));
        assertEquals(1, AnvilReworkMath.craftingMaterialsNeeded(13, 250));
        assertEquals(2, AnvilReworkMath.craftingMaterialsNeeded(14, 250));
        assertEquals(2, AnvilReworkMath.craftingMaterialsNeeded(25, 250));
        assertEquals(4, AnvilReworkMath.craftingMaterialsNeeded(50, 250));
        assertEquals(5, AnvilReworkMath.craftingMaterialsNeeded(51, 250));

        // Very small durability item (5 max): 1 material restores 1 (min clamp), 10 materials restore round(2.5) = 3.
        assertEquals(1, AnvilReworkMath.craftingMaterialsNeeded(1, 5));
        assertEquals(10, AnvilReworkMath.craftingMaterialsNeeded(3, 5));
        assertEquals(2, AnvilReworkMath.craftingRepairAmount(5, 9));
        assertEquals(3, AnvilReworkMath.craftingRepairAmount(5, 10));

        // Large maxDamage + many materials never overflows int to negative.
        assertEquals(Integer.MAX_VALUE, AnvilReworkMath.craftingRepairAmount(Integer.MAX_VALUE, 100));
    }
}
