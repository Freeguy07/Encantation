package com.encantation.anvil;

import com.encantation.config.EncantationConfig;
import com.encantation.registry.ModRecipeSerializers;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.util.thread.EffectiveSide;

/**
 * Custom crafting-grid repair recipe (works in both the 2x2 player inventory grid and 3x3 crafting table):
 * combines exactly one damaged repairable item with one or more valid repair materials, preserving all
 * data components (enchantments, custom name, armor trims, lore) and restoring 5% max durability per material.
 * Any extra repair materials beyond what is needed to reach 100% durability remain unconsumed in the grid.
 */
public class MaterialRepairRecipe extends CustomRecipe {
    public MaterialRepairRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        if (input.ingredientCount() < 2
                || !EncantationConfig.isAnvilReworkEnabled(level != null && level.isClientSide)) {
            return false;
        }
        return findTargetSlot(input) >= 0;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        if (input.ingredientCount() < 2
                || !EncantationConfig.isAnvilReworkEnabled(EffectiveSide.get().isClient())) {
            return ItemStack.EMPTY;
        }
        int targetSlot = findTargetSlot(input);
        if (targetSlot < 0) {
            return ItemStack.EMPTY;
        }
        ItemStack target = input.getItem(targetSlot);
        int materialCount = input.ingredientCount() - 1;
        int needed = AnvilReworkMath.craftingMaterialsNeeded(target.getDamageValue(), target.getMaxDamage());
        int usedMaterials = Math.min(materialCount, needed);
        ItemStack result = target.copyWithCount(1);
        int newDamage = AnvilReworkMath.computeCraftingRepairedDamage(
                result.getDamageValue(),
                result.getMaxDamage(),
                usedMaterials
        );
        result.setDamageValue(newDamage);
        return result;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        int targetSlot = input.ingredientCount() >= 2 ? findTargetSlot(input) : -1;
        if (targetSlot < 0) {
            return super.getRemainingItems(input);
        }

        ItemStack target = input.getItem(targetSlot);
        int needed = AnvilReworkMath.craftingMaterialsNeeded(target.getDamageValue(), target.getMaxDamage());
        int consumed = 0;

        for (int i = 0; i < input.size(); i++) {
            if (i == targetSlot) {
                continue;
            }
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (consumed < needed) {
                consumed++;
                if (stack.hasCraftingRemainingItem()) {
                    remaining.set(i, stack.getCraftingRemainingItem());
                }
            } else {
                // Excess repair material beyond 100% durability remains in the crafting field.
                remaining.set(i, stack.copyWithCount(1));
            }
        }
        return remaining;
    }

    /**
     * Validates that {@code input} contains exactly one damaged repairable item and that every other
     * non-empty slot holds a valid repair material for it, returning the target slot index or {@code -1}.
     * Zero heap allocations on the crafting/Crafter hot path.
     */
    private static int findTargetSlot(CraftingInput input) {
        ItemStack target = ItemStack.EMPTY;
        int targetSlot = -1;
        int size = input.size();

        for (int i = 0; i < size; i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.isDamageableItem() && stack.isDamaged() && stack.isRepairable()) {
                if (!target.isEmpty()) {
                    // Reject two or more damaged items (item combining is suppressed)
                    return -1;
                }
                target = stack;
                targetSlot = i;
            }
        }

        if (targetSlot < 0) {
            return -1;
        }

        int materialCount = 0;
        for (int i = 0; i < size; i++) {
            if (i == targetSlot) {
                continue;
            }
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (!target.getItem().isValidRepairItem(target, stack)) {
                return -1;
            }
            materialCount++;
        }

        return materialCount > 0 ? targetSlot : -1;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeSerializers.MATERIAL_REPAIR.get();
    }
}
