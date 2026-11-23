package com.encantation.mixin.client;

import com.encantation.client.render.WetTintBufferSource;
import com.encantation.wetness.WetnessHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = PlayerRenderer.class, priority = 500)
public abstract class PlayerRendererMixin {
    @WrapOperation(
            method = "renderHand",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/geom/ModelPart;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"
            )
    )
    private void encantation$darkenWetFirstPersonHand(
            ModelPart part,
            PoseStack poseStack,
            VertexConsumer buffer,
            int packedLight,
            int packedOverlay,
            Operation<Void> original,
            PoseStack poseStackParam,
            MultiBufferSource multiBufferSource,
            int combinedLightParam,
            AbstractClientPlayer player,
            ModelPart rendererArm,
            ModelPart rendererArmwear
    ) {
        VertexConsumer effectiveBuffer = WetnessHelper.shouldDarkenModel(player)
                ? WetTintBufferSource.wrap(buffer, WetnessHelper.WET_MODEL_SHADE)
                : buffer;
        original.call(part, poseStack, effectiveBuffer, packedLight, packedOverlay);
    }
}
