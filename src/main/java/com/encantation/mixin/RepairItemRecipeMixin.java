package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import net.minecraft.world.level.Level;
import net.neoforged.fml.util.thread.EffectiveSide;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Suppresses vanilla two-item durability combining in 2x2 player inventory crafting,
 * 3x3 Crafting Tables, and Crafters when the Anvil Rework is enabled.
 */
@Mixin(RepairItemRecipe.class)
public abstract class RepairItemRecipeMixin {
    @Inject(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z", at = @At("HEAD"), cancellable = true)
    private void encantation$suppressItemCombiningMatches(CraftingInput input, Level level, CallbackInfoReturnable<Boolean> cir) {
        if (EncantationConfig.isAnvilReworkEnabled(level != null && level.isClientSide)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "assemble(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
    private void encantation$suppressItemCombiningAssemble(CraftingInput input, HolderLookup.Provider registries, CallbackInfoReturnable<ItemStack> cir) {
        if (EncantationConfig.isAnvilReworkEnabled(EffectiveSide.get().isClient())) {
            cir.setReturnValue(ItemStack.EMPTY);
        }
    }
}
