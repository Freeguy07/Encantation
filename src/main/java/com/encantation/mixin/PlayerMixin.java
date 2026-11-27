package com.encantation.mixin;

import com.encantation.turtle.TurtleUpgradeHelper;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @Inject(method = "turtleHelmetTick", at = @At("HEAD"), cancellable = true)
    private void encantation$replaceTurtleHelmetWaterBreathing(CallbackInfo ci) {
        if (TurtleUpgradeHelper.shouldReplaceVanillaWaterBreathing((Player) (Object) this)) {
            ci.cancel();
        }
    }
}
