package com.encantation.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import javax.annotation.Nullable;

/**
 * Exposes {@link Mob#getAmbientSound()} so Encantation can play a mob's own ambient sound when
 * it first notices a player.
 */
@Mixin(Mob.class)
public interface MobSoundAccessor {
    @Invoker("getAmbientSound")
    @Nullable
    SoundEvent encantation$getAmbientSound();
}
