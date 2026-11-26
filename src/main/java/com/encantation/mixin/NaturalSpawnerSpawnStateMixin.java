package com.encantation.mixin;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NaturalSpawner.SpawnState.class)
public abstract class NaturalSpawnerSpawnStateMixin {
    @WrapOperation(
            method = "canSpawnForCategory",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/MobCategory;getMaxInstancesPerChunk()I"
            )
    )
    private int encantation$doubleGlobalMonsterCapOnBloodMoon(MobCategory category, Operation<Integer> original) {
        int max = original.call(category);
        if (BloodMoonManager.isSpawningUnderBloodMoon() && !category.isFriendly()) {
            return max * BloodMoonHelper.BLOOD_MOON_SPAWN_MULTIPLIER;
        }
        return max;
    }
}
