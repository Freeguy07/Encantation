package com.encantation.mixin;

import com.encantation.equipment.BrokenItemHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.extensions.IItemStackExtension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(IItemStackExtension.class)
public interface IItemStackExtensionMixin {
    @Inject(method = "canPerformAction", at = @At("HEAD"), cancellable = true)
    private void encantation$disableBrokenItemAbilities(ItemAbility itemAbility, CallbackInfoReturnable<Boolean> cir) {
        if (BrokenItemHelper.isBroken((ItemStack) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
