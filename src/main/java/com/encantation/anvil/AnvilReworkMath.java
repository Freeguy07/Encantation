package com.encantation.anvil;

/**
 * Pure, stateless durability repair formulas for Encantation's Anvil Rework:
 * <ul>
 *     <li>Anvil repair: restores 50% of max durability per single repair material (consuming strictly 1 material).</li>
 *     <li>Crafting-grid repair: restores 5% of max durability per valid repair material placed in the grid.</li>
 * </ul>
 */
public final class AnvilReworkMath {
    public static final double ANVIL_REPAIR_FRACTION = 0.50D;
    public static final double CRAFTING_REPAIR_FRACTION_PER_MATERIAL = 0.05D;

    private AnvilReworkMath() {
    }

    /**
     * Computes the durability points restored by a single repair material on an Anvil (50% of max durability,
     * rounded up so odd-durability items still reach 100% in at most two repairs).
     */
    public static int anvilRepairAmount(int maxDamage) {
        if (maxDamage <= 0) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil((double) maxDamage * ANVIL_REPAIR_FRACTION));
    }

    /**
     * Computes the resulting item damage after applying one repair material on an Anvil.
     * Returns {@code currentDamage} unchanged if the item is not damaged or {@code maxDamage <= 0}.
     */
    public static int computeAnvilRepairedDamage(int currentDamage, int maxDamage) {
        if (currentDamage <= 0 || maxDamage <= 0) {
            return Math.max(0, currentDamage);
        }
        int restored = anvilRepairAmount(maxDamage);
        return Math.max(0, currentDamage - restored);
    }

    /**
     * Computes the durability points restored in a crafting grid by {@code materialCount} valid repair materials
     * (5% of max durability per material, linearly scaled without compounding per-item rounding drift).
     */
    public static int craftingRepairAmount(int maxDamage, int materialCount) {
        if (maxDamage <= 0 || materialCount <= 0) {
            return 0;
        }
        long rounded = Math.round((double) maxDamage * CRAFTING_REPAIR_FRACTION_PER_MATERIAL * (double) materialCount);
        return (int) Math.min(maxDamage, Math.max(1L, rounded));
    }

    /**
     * Computes the minimum number of repair materials required in a crafting grid to fully restore
     * an item with {@code currentDamage} out of {@code maxDamage}. Returns {@code 0} when undamaged
     * or invalid.
     */
    public static int craftingMaterialsNeeded(int currentDamage, int maxDamage) {
        if (currentDamage <= 0 || maxDamage <= 0) {
            return 0;
        }
        int clampedDamage = Math.min(currentDamage, maxDamage);
        int maxCount = (int) Math.ceil(1.0D / CRAFTING_REPAIR_FRACTION_PER_MATERIAL);
        int estimate = Math.max(1, Math.min(maxCount, (int) Math.ceil(
                (double) clampedDamage / ((double) maxDamage * CRAFTING_REPAIR_FRACTION_PER_MATERIAL)
        )));
        while (estimate > 1 && craftingRepairAmount(maxDamage, estimate - 1) >= clampedDamage) {
            estimate--;
        }
        while (estimate < maxCount && craftingRepairAmount(maxDamage, estimate) < clampedDamage) {
            estimate++;
        }
        return estimate;
    }

    /**
     * Computes the resulting item damage after repairing with {@code materialCount} materials in a crafting grid.
     * Returns {@code currentDamage} unchanged if the item is not damaged or inputs are non-positive.
     */
    public static int computeCraftingRepairedDamage(int currentDamage, int maxDamage, int materialCount) {
        if (currentDamage <= 0 || maxDamage <= 0 || materialCount <= 0) {
            return Math.max(0, currentDamage);
        }
        int restored = craftingRepairAmount(maxDamage, materialCount);
        return Math.max(0, currentDamage - restored);
    }
}
