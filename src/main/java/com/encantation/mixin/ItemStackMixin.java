package com.encantation.mixin;

import com.encantation.combat.SwordBlockingHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @Inject(method = "getUseAnimation", at = @At("RETURN"), cancellable = true)
    private void encantation$getSwordBlockUseAnimation(CallbackInfoReturnable<UseAnim> cir) {
        if (cir.getReturnValue() == UseAnim.NONE
                && SwordBlockingHelper.canSwordBlock((ItemStack) (Object) this)) {
            cir.setReturnValue(UseAnim.BLOCK);
        }
    }

    @Inject(method = "getUseDuration", at = @At("RETURN"), cancellable = true)
    private void encantation$getSwordBlockUseDuration(LivingEntity entity, CallbackInfoReturnable<Integer> cir) {
        if (cir.getReturnValueI() <= 0
                && SwordBlockingHelper.canSwordBlock((ItemStack) (Object) this)) {
            cir.setReturnValue(SwordBlockingHelper.SWORD_BLOCK_DURATION);
        }
    }
}
