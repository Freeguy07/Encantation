package com.encantation.mixin.client;

import com.encantation.combat.SwordBlockingHelper;
import net.minecraft.client.player.LocalPlayer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Shadow
    protected int sprintTriggerTime;

    @ModifyConstant(
            method = "aiStep",
            constant = @Constant(floatValue = 0.2F),
            slice = @Slice(
                    from = @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/tutorial/Tutorial;onInput(Lnet/minecraft/client/player/Input;)V"
                    ),
                    to = @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/player/Input;forwardImpulse:F",
                            opcode = Opcodes.PUTFIELD
                    )
            )
    )
    private float encantation$applySwordBlockingSlowdown(float original) {
        if (SwordBlockingHelper.isSwordBlocking((LocalPlayer) (Object) this)) {
            return SwordBlockingHelper.SWORD_BLOCK_IMPULSE_MULTIPLIER;
        }
        return original;
    }

    @Inject(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;canStartSprinting()Z"
            )
    )
    private void encantation$stopSprintWhileBlocking(CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (SwordBlockingHelper.isBlocking(self)) {
            this.sprintTriggerTime = 0;
            if (self.isSprinting()) {
                self.setSprinting(false);
            }
        }
    }
}
