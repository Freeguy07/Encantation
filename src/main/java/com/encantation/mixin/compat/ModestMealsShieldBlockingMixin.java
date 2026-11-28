package com.encantation.mixin.compat;

import com.encantation.combat.SwordBlockingHelper;
import com.encantation.config.EncantationConfig;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.evandev.modest_meals.stamina.ShieldBlocking", remap = false)
public abstract class ModestMealsShieldBlockingMixin {
    @Inject(
            method = "isBlocking(Lnet/minecraft/world/entity/player/Player;)Z",
            at = @At("RETURN"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private static void encantation$disableForSwordBlocking(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()
                || player == null
                || EncantationConfig.isModestMealsSwordBlockingStaminaEnabled(player.level().isClientSide())) {
            return;
        }
        if (player.isUsingItem() && SwordBlockingHelper.canSwordBlock(player.getUseItem())) {
            cir.setReturnValue(false);
        }
    }
}
