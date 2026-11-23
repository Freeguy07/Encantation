package com.encantation.mixin.client;

import com.encantation.combat.SwordBlockingHelper;
import net.minecraft.client.player.LocalPlayer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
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
    private float encantation$bypassVanillaItemUseSlowdown(float original) {
        if (SwordBlockingHelper.isSwordBlocking((LocalPlayer) (Object) this)) {
            return 1.0F;
        }
        return original;
    }
}
