package com.encantation.mixin;

import com.encantation.milk.MilkMechanicsHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MilkBucketItem.class)
public abstract class MilkBucketItemMixin {
    @Inject(method = "finishUsingItem", at = @At("HEAD"))
    private void encantation$applyMilkNutrition(
            ItemStack stack,
            Level level,
            LivingEntity entityLiving,
            CallbackInfoReturnable<ItemStack> cir
    ) {
        if (!level.isClientSide) {
            MilkMechanicsHelper.applyMilkNutrition(entityLiving);
        }
    }
}
