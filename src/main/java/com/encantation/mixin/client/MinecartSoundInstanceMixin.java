package com.encantation.mixin.client;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.SplineCartAccess;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.MinecartSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Silences minecart rolling audio immediately whenever the cart leaves tracks (airborne or
 * skidding on ground), drives on-track rolling audio from 3D track speed (including vertical wall
 * rails) without vanilla pitch reset/double-ramp artifacts, and scales volume by the configured
 * multiplier (default 50% of vanilla).
 */
@Mixin(MinecartSoundInstance.class)
public abstract class MinecartSoundInstanceMixin extends AbstractTickableSoundInstance {
    @Shadow
    @Final
    private AbstractMinecart minecart;

    @Shadow
    private float pitch;

    protected MinecartSoundInstanceMixin(SoundEvent soundEvent, SoundSource source, RandomSource random) {
        super(soundEvent, source, random);
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void encantation$tickUnifiedMinecartSound(CallbackInfo ci) {
        MinecartEngineState state = ((SplineCartAccess) this.minecart).encantation$getEngineState();
        if (!MinecartEngine.isEngineManagingCart(this.minecart, state)) {
            return;
        }
        ci.cancel();
        if (this.minecart.isRemoved()) {
            this.stop();
            return;
        }
        this.x = (float) this.minecart.getX();
        this.y = (float) this.minecart.getY();
        this.z = (float) this.minecart.getZ();

        if (state.mode() != MinecartEngineState.Mode.ON_TRACK) {
            this.pitch = 0.0F;
            this.volume = 0.0F;
            return;
        }
        float speed = (float) Math.abs(state.trackSpeed());
        if (speed >= 0.01F && this.minecart.level().tickRateManager().runsNormally()) {
            this.pitch = Mth.clamp(this.pitch + 0.0025F, 0.0F, 1.0F);
            float multiplier = (float) EncantationConfig.getLocalMinecartSoundVolumeMultiplier();
            this.volume = Mth.lerp(Mth.clamp(speed, 0.0F, 0.5F), 0.0F, 0.7F) * multiplier;
        } else {
            this.pitch = 0.0F;
            this.volume = 0.0F;
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void encantation$scaleFallbackVanillaSound(CallbackInfo ci) {
        if (this.minecart.isRemoved()) {
            return;
        }
        if (!MinecartEngine.isCartOnAnyRailClient(this.minecart)) {
            this.pitch = 0.0F;
            this.volume = 0.0F;
            return;
        }
        this.volume *= (float) EncantationConfig.getLocalMinecartSoundVolumeMultiplier();
    }
}
