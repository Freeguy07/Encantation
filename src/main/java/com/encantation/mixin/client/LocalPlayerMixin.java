package com.encantation.mixin.client;

import com.encantation.client.VehicleJumpClientController;
import com.encantation.combat.SwordBlockingHelper;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.SplineCartAccess;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Shadow
    protected int sprintTriggerTime;

    @Inject(method = "getViewYRot", at = @At("HEAD"), cancellable = true)
    private void encantation$useImmediateYawOnManagedMinecart(float partialTick, CallbackInfoReturnable<Float> cir) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (self.getVehicle() instanceof AbstractMinecart cart) {
            MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
            if (MinecartEngine.isEngineManagingCart(cart, state)) {
                cir.setReturnValue(self.getYRot());
            }
        }
    }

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

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void encantation$tickVehicleJumpCharge(CallbackInfo ci) {
        VehicleJumpClientController.tick((LocalPlayer) (Object) this);
    }
}
