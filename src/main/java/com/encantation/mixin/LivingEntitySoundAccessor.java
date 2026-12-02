package com.encantation.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import javax.annotation.Nullable;

/**
 * Exposes {@link LivingEntity}'s protected vocal sound getters and sound volume for ambient-silent
 * mobs (such as Creepers and Slimes) when playing a notice alert sound.
 */
@Mixin(LivingEntity.class)
public interface LivingEntitySoundAccessor {
    @Invoker("getHurtSound")
    @Nullable
    SoundEvent encantation$getHurtSound(DamageSource damageSource);

    @Invoker("getDeathSound")
    @Nullable
    SoundEvent encantation$getDeathSound();

    @Invoker("getSoundVolume")
    float encantation$getSoundVolume();
}
