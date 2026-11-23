package com.encantation.mixin.client;

import com.encantation.client.render.WetTintBufferSource;
import com.encantation.wetness.WetnessHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.BreezeEyesLayer;
import net.minecraft.client.renderer.entity.layers.EnergySwirlLayer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.layers.SpinAttackEffectLayer;
import net.minecraft.client.renderer.entity.layers.WardenEmissiveLayer;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, M extends EntityModel<T>> {
    @WrapOperation(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"
            )
    )
    private void encantation$darkenWetEntityModel(
            EntityModel<T> model,
            PoseStack poseStack,
            VertexConsumer buffer,
            int packedLight,
            int packedOverlay,
            int color,
            Operation<Void> original,
            T entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStackParam,
            MultiBufferSource multiBufferSource,
            int packedLightParam
    ) {
        if (WetnessHelper.shouldDarkenModel(entity)) {
            color = FastColor.ARGB32.multiply(color, WetnessHelper.WET_MODEL_TINT);
        }
        original.call(model, poseStack, buffer, packedLight, packedOverlay, color);
    }

    @WrapOperation(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"
            )
    )
    private void encantation$darkenWetRenderLayers(
            RenderLayer<T, M> layer,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            Entity layerEntity,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            Operation<Void> original
    ) {
        MultiBufferSource effectiveBuffer = !encantation$isEmissiveLayer(layer)
                && layerEntity instanceof LivingEntity living
                && WetnessHelper.shouldDarkenModel(living)
                ? new WetTintBufferSource(bufferSource, WetnessHelper.WET_MODEL_SHADE)
                : bufferSource;
        original.call(
                layer,
                poseStack,
                effectiveBuffer,
                packedLight,
                layerEntity,
                limbSwing,
                limbSwingAmount,
                partialTicks,
                ageInTicks,
                netHeadYaw,
                headPitch
        );
    }

    @Unique
    private static boolean encantation$isEmissiveLayer(RenderLayer<?, ?> layer) {
        return layer instanceof EyesLayer<?, ?>
                || layer instanceof WardenEmissiveLayer<?, ?>
                || layer instanceof BreezeEyesLayer
                || layer instanceof EnergySwirlLayer<?, ?>
                || layer instanceof SpinAttackEffectLayer<?>;
    }
}
