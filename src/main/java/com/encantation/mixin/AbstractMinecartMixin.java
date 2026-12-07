package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.MinecartMomentumPhysics;
import com.encantation.rail.SplineCartAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractMinecart.class)
public abstract class AbstractMinecartMixin extends Entity implements SplineCartAccess {
    @Shadow
    private int lerpSteps;

    @Shadow
    private boolean onRails;

    @Unique
    private final MinecartEngineState encantation$engineState = new MinecartEngineState();

    protected AbstractMinecartMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    @Override
    public MinecartEngineState encantation$getEngineState() {
        return this.encantation$engineState;
    }

    /**
     * Suppresses vanilla's 5-tick straight-line {@code lerpTo} chord interpolation whenever the
     * unified engine is managing this minecart so vanilla networking never fights engine physics.
     */
    @Inject(method = "lerpTo", at = @At("HEAD"), cancellable = true)
    private void encantation$suppressVanillaLerp(
            double x, double y, double z, float yRot, float xRot, int steps, CallbackInfo ci
    ) {
        if (!this.level().isClientSide) {
            return;
        }
        AbstractMinecart self = (AbstractMinecart) (Object) this;
        if (MinecartEngine.isEngineManagingCart(self, this.encantation$engineState)) {
            this.lerpSteps = 0;
            ci.cancel();
        }
    }

    @Inject(method = "lerpMotion", at = @At("HEAD"), cancellable = true)
    private void encantation$suppressVanillaLerpMotion(double x, double y, double z, CallbackInfo ci) {
        if (!this.level().isClientSide) {
            return;
        }
        AbstractMinecart self = (AbstractMinecart) (Object) this;
        if (MinecartEngine.isEngineManagingCart(self, this.encantation$engineState)) {
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void encantation$tickUnifiedEngine(CallbackInfo ci) {
        AbstractMinecart self = (AbstractMinecart) (Object) this;
        this.encantation$engineState.tickCooldowns();

        if (self.level().isClientSide) {
            this.encantation$engineState.tickExitTiltBlend();
            if (this.encantation$engineState.flushPendingClientSync(self, self.level())) {
                return;
            }
            if (MinecartEngine.isEngineManagingCart(self, this.encantation$engineState)) {
                encantation$decayHurtState(self);
                this.checkBelowWorld();
                this.handlePortal();
                if (this.isRemoved()) {
                    ci.cancel();
                    return;
                }
                this.lerpSteps = 0;
                MinecartEngine.tickClient(self, this.encantation$engineState);
                this.onRails = this.encantation$engineState.isOnTrack();
                this.updateInWaterStateAndDoFluidPushing();
                this.firstTick = false;
                ci.cancel();
            }
            return;
        }

        if (MinecartEngine.isEngineManagingCart(self, this.encantation$engineState)) {
            encantation$decayHurtState(self);
            this.checkBelowWorld();
            this.handlePortal();
            if (this.isRemoved()) {
                ci.cancel();
                return;
            }
            MinecartEngine.tickServer(self, this.encantation$engineState);
            this.onRails = this.encantation$engineState.isOnTrack();
            encantation$finishServerTick();
            ci.cancel();
            return;
        }

        if (MinecartEngine.tryEnterSplineFallbackServer(self, this.encantation$engineState)) {
            encantation$decayHurtState(self);
            this.checkBelowWorld();
            this.handlePortal();
            if (this.isRemoved()) {
                ci.cancel();
                return;
            }
            this.onRails = true;
            encantation$finishServerTick();
            ci.cancel();
        }
    }

    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void encantation$capPlayerBodyPush(Entity entity, CallbackInfo ci) {
        if (this.noPhysics || entity.noPhysics || this.hasPassenger(entity)) {
            return;
        }
        AbstractMinecart self = (AbstractMinecart) (Object) this;
        if (entity instanceof AbstractMinecart
                && MinecartEngine.isEngineManagingCart(self, this.encantation$engineState)) {
            // Swept cart-to-cart collision & pushing is handled directly by MinecartEngine.
            ci.cancel();
            return;
        }
        if (!this.level().isClientSide
                && entity instanceof Player player
                && EncantationConfig.isMinecartMomentumPhysicsEnabled(false)) {
            MinecartEngine.applyPlayerBodyPush(self, player);
            ci.cancel();
        }
    }

    @Inject(method = "getMaxSpeed", at = @At("HEAD"), cancellable = true)
    private void encantation$uncapMaxSpeed(CallbackInfoReturnable<Double> cir) {
        if (EncantationConfig.isMinecartMomentumPhysicsEnabled(this.level().isClientSide)) {
            cir.setReturnValue(MinecartMomentumPhysics.maxSafeSpeed(this.isInWater()));
        }
    }

    @Inject(method = "getMaxSpeedWithRail", at = @At("HEAD"), cancellable = true, remap = false)
    private void encantation$uncapMaxSpeedWithRail(CallbackInfoReturnable<Double> cir) {
        if (EncantationConfig.isMinecartMomentumPhysicsEnabled(this.level().isClientSide)) {
            cir.setReturnValue(MinecartMomentumPhysics.maxSafeSpeed(this.isInWater()));
        }
    }

    /**
     * Suppresses vanilla's grid-snapping {@code getPos} inside {@code MinecartRenderer} whenever
     * the unified engine manages this minecart so airborne and tracked carts never snap to rails below.
     */
    @Inject(method = "getPos", at = @At("HEAD"), cancellable = true)
    private void encantation$suppressVanillaRailSnap(double x, double y, double z, CallbackInfoReturnable<Vec3> cir) {
        AbstractMinecart self = (AbstractMinecart) (Object) this;
        if (MinecartEngine.isEngineManagingCart(self, this.encantation$engineState)) {
            cir.setReturnValue(null);
        }
    }

    @Unique
    private void encantation$decayHurtState(AbstractMinecart self) {
        if (self.getHurtTime() > 0) {
            self.setHurtTime(self.getHurtTime() - 1);
        }
        if (self.getDamage() > 0.0F) {
            self.setDamage(Math.max(0.0F, self.getDamage() - 1.0F));
        }
    }

    @Unique
    private void encantation$finishServerTick() {
        this.updateInWaterStateAndDoFluidPushing();
        if (this.isInLava()) {
            this.lavaHurt();
            this.fallDistance *= 0.5F;
        }
        this.checkInsideBlocks();
        this.firstTick = false;
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void encantation$saveEngineState(CompoundTag tag, CallbackInfo ci) {
        String dim = this.level() != null ? this.level().dimension().location().toString() : null;
        this.encantation$engineState.save(tag, dim);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void encantation$loadEngineState(CompoundTag tag, CallbackInfo ci) {
        String dim = this.level() != null ? this.level().dimension().location().toString() : null;
        this.encantation$engineState.load(tag, dim);
    }
}
