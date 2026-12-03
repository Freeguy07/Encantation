package com.encantation.mixin.client;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.SplineCartAccess;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.RidingMinecartSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Silences riding-inside minecart audio immediately when off-track, drives on-track volume from
 * 3D track speed (including vertical wall rails), and scales by the configured volume multiplier.
 */
@Mixin(RidingMinecartSoundInstance.class)
public abstract class RidingMinecartSoundInstanceMixin extends AbstractTickableSoundInstance {
    @Shadow
    @Final
    private Player player;

    @Shadow
    @Final
    private AbstractMinecart minecart;

    @Shadow
    @Final
    private boolean underwaterSound;

    protected RidingMinecartSoundInstanceMixin(SoundEvent soundEvent, SoundSource source, RandomSource random) {
        super(soundEvent, source, random);
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void encantation$tickUnifiedRidingSound(CallbackInfo ci) {
        MinecartEngineState state = ((SplineCartAccess) this.minecart).encantation$getEngineState();
        if (!MinecartEngine.isEngineManagingCart(this.minecart, state)) {
            return;
        }
        ci.cancel();
        if (this.minecart.isRemoved() || !this.player.isPassenger() || this.player.getVehicle() != this.minecart) {
            this.stop();
            return;
        }
        if (this.underwaterSound != this.player.isUnderWater()
                || state.mode() != MinecartEngineState.Mode.ON_TRACK) {
            this.volume = 0.0F;
            return;
        }
        float speed = (float) Math.abs(state.trackSpeed());
        float multiplier = (float) EncantationConfig.getLocalMinecartSoundVolumeMultiplier();
        this.volume = speed >= 0.01F
                ? Mth.clampedLerp(0.0F, 0.75F, speed) * multiplier
                : 0.0F;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void encantation$scaleFallbackVanillaRidingSound(CallbackInfo ci) {
        if (this.minecart.isRemoved() || !this.player.isPassenger() || this.player.getVehicle() != this.minecart) {
            return;
        }
        if (!MinecartEngine.isCartOnAnyRailClient(this.minecart)) {
            this.volume = 0.0F;
            return;
        }
        this.volume *= (float) EncantationConfig.getLocalMinecartSoundVolumeMultiplier();
    }
}
