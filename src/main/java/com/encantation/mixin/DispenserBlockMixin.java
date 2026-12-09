package com.encantation.mixin;

import com.encantation.equipment.BrokenItemHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DispenserBlock.class)
public abstract class DispenserBlockMixin {
    @Shadow
    @Final
    private static DefaultDispenseItemBehavior DEFAULT_BEHAVIOR;

    @WrapOperation(
            method = "dispenseFrom",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/dispenser/DispenseItemBehavior;dispense(Lnet/minecraft/core/dispenser/BlockSource;Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;"
            )
    )
    private ItemStack encantation$preventBrokenToolDispense(
            DispenseItemBehavior behavior,
            BlockSource source,
            ItemStack stack,
            Operation<ItemStack> original
    ) {
        if (behavior != DEFAULT_BEHAVIOR
                && BrokenItemHelper.isBroken(stack, false)
                && !BrokenItemHelper.isArmorEquipable(stack)) {
            source.level().levelEvent(1001, source.pos(), 0);
            return stack;
        }
        return original.call(behavior, source, stack);
    }
}
