package com.encantation.mixin.client;

import com.encantation.combat.SwordBlockingHelper;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin<T extends LivingEntity> {
    @Shadow
    @Final
    public ModelPart rightArm;

    @Shadow
    @Final
    public ModelPart leftArm;

    @Shadow
    public HumanoidModel.ArmPose rightArmPose;

    @Shadow
    public HumanoidModel.ArmPose leftArmPose;

    @Inject(method = "poseRightArm", at = @At("HEAD"), cancellable = true)
    private void encantation$poseClassicSwordBlockRightArm(T livingEntity, CallbackInfo ci) {
        if (this.rightArmPose == HumanoidModel.ArmPose.BLOCK
                && SwordBlockingHelper.isBlockingArm(livingEntity, HumanoidArm.RIGHT)) {
            this.rightArm.xRot = this.rightArm.xRot * 0.5F - 0.9424779F;
            this.rightArm.yRot = -0.5235988F;
            ci.cancel();
        }
    }

    @Inject(method = "poseLeftArm", at = @At("HEAD"), cancellable = true)
    private void encantation$poseClassicSwordBlockLeftArm(T livingEntity, CallbackInfo ci) {
        if (this.leftArmPose == HumanoidModel.ArmPose.BLOCK
                && SwordBlockingHelper.isBlockingArm(livingEntity, HumanoidArm.LEFT)) {
            this.leftArm.xRot = this.leftArm.xRot * 0.5F - 0.9424779F;
            this.leftArm.yRot = 0.5235988F;
            ci.cancel();
        }
    }
}
