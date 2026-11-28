package com.encantation.mixin.compat;

import com.encantation.compat.ModestMealsCompat;
import com.encantation.config.EncantationConfig;
import com.encantation.milk.MilkMechanicsHelper;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(targets = "com.evandev.modest_meals.food.FoodValues", remap = false)
public abstract class ModestMealsFoodValuesMixin {
    @Inject(
            method = "isFood(Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("RETURN"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private static void encantation$treatMilkBucketAsFood(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()
                && MilkMechanicsHelper.isMilkBucket(stack)
                && EncantationConfig.isMilkNutritionalValueEnabled(MilkMechanicsHelper.isLogicalClient())) {
            cir.setReturnValue(true);
        }
    }

    @SuppressWarnings("rawtypes")
    @Inject(
            method = "effectiveTraits(Lnet/minecraft/world/item/ItemStack;I)Ljava/util/List;",
            at = @At("RETURN"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private static void encantation$augmentMilkBucketTraits(
            ItemStack stack,
            int nutrition,
            CallbackInfoReturnable<List> cir
    ) {
        ModestMealsCompat.markFoodValuesTraitHookActive();
        if (!MilkMechanicsHelper.isMilkBucket(stack)
                || !EncantationConfig.isMilkNutritionalValueEnabled(MilkMechanicsHelper.isLogicalClient())) {
            return;
        }
        List original = cir.getReturnValue();
        List augmented = ModestMealsCompat.augmentMilkTraits(stack, original);
        if (augmented != original) {
            cir.setReturnValue(augmented);
        }
    }
}
