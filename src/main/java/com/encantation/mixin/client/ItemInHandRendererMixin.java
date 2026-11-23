package com.encantation.mixin.client;

import com.encantation.combat.SwordBlockingHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    protected abstract void applyItemArmAttackTransform(PoseStack poseStack, HumanoidArm hand, float swingProgress);

    @Inject(method = "itemUsed", at = @At("HEAD"), cancellable = true)
    private void encantation$suppressSwordBlockEquipDip(InteractionHand hand, CallbackInfo ci) {
        if (this.minecraft.player != null
                && SwordBlockingHelper.isSwordBlocking(this.minecraft.player)
                && this.minecraft.player.getUsedItemHand() == hand) {
            ci.cancel();
        }
    }

    @WrapOperation(
            method = "renderArmWithItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;applyItemArmTransform(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V",
                    ordinal = 4
            )
    )
    private void encantation$applyClassicFirstPersonSwordBlock(
            ItemInHandRenderer instance,
            PoseStack poseStack,
            HumanoidArm arm,
            float equippedProgress,
            Operation<Void> original,
            AbstractClientPlayer player,
            float partialTicks,
            float pitch,
            InteractionHand hand,
            float swingProgress,
            ItemStack stack,
            float equippedProgParam,
            PoseStack poseStackParam,
            MultiBufferSource buffer,
            int combinedLight
    ) {
        if (SwordBlockingHelper.isSwordBlocking(player) && player.getUsedItemHand() == hand) {
            // Classic 1.8.9 order: arm transform (without 1.9 attack-cooldown dip) -> swing transform -> doBlockTransformations
            original.call(instance, poseStack, arm, 0.0F);
            this.applyItemArmAttackTransform(poseStack, arm, swingProgress);
            int side = arm == HumanoidArm.RIGHT ? 1 : -1;
            poseStack.translate((float) side * -0.14142136F, 0.08F, 0.14142136F);
            poseStack.mulPose(Axis.XP.rotationDegrees(-102.25F));
            poseStack.mulPose(Axis.YP.rotationDegrees((float) side * 13.365F));
            poseStack.mulPose(Axis.ZP.rotationDegrees((float) side * 78.05F));
        } else {
            original.call(instance, poseStack, arm, equippedProgress);
        }
    }
}
