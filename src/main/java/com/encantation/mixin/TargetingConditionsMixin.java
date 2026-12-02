package com.encantation.mixin;

import com.encantation.stealth.StealthHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.sensing.Sensing;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import javax.annotation.Nullable;

@Mixin(TargetingConditions.class)
public abstract class TargetingConditionsMixin {
    @Shadow
    private boolean testInvisible;

    @WrapOperation(
            method = "test",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/ai/sensing/Sensing;hasLineOfSight(Lnet/minecraft/world/entity/Entity;)Z"
            )
    )
    private boolean encantation$gateLineOfSightByStealthFov(
            Sensing sensing,
            Entity target,
            Operation<Boolean> original,
            @Local(argsOnly = true, ordinal = 0) @Nullable LivingEntity attacker
    ) {
        if (this.testInvisible
                && attacker instanceof Mob mob
                && target instanceof Player player
                && StealthHelper.shouldHideDiscretePlayer(mob, player)) {
            return false;
        }
        return original.call(sensing, target);
    }
}
