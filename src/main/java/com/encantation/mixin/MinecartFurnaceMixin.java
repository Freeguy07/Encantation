package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.rail.FurnaceCartAccess;
import com.encantation.rail.MinecartMomentumPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.MinecartFurnace;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecartFurnace.class)
public abstract class MinecartFurnaceMixin extends AbstractMinecart implements FurnaceCartAccess {
    @Unique
    private static final EntityDataAccessor<Float> ENCANTATION_FUEL_MAX_SPEED =
            SynchedEntityData.defineId(MinecartFurnace.class, EntityDataSerializers.FLOAT);

    @Shadow
    private int fuel;

    @Shadow
    public double xPush;

    @Shadow
    public double zPush;

    @Shadow
    protected abstract boolean hasFuel();

    @Unique
    private int encantation$lavaFuel;

    @Unique
    private int encantation$coalFuel;

    @Unique
    private int encantation$otherFuel;

    @Unique
    private double encantation$yPush;

    protected MinecartFurnaceMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void encantation$defineFuelSpeedData(SynchedEntityData.Builder builder, CallbackInfo ci) {
        builder.define(ENCANTATION_FUEL_MAX_SPEED, 0.0F);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void encantation$syncFuelTierOnTick(CallbackInfo ci) {
        if (this.level().isClientSide()) {
            return;
        }
        if (this.fuel > MinecartMomentumPhysics.FURNACE_MAX_FUEL_TICKS) {
            this.fuel = MinecartMomentumPhysics.FURNACE_MAX_FUEL_TICKS;
        }
        if (this.fuel <= 0) {
            this.encantation$lavaFuel = 0;
            this.encantation$coalFuel = 0;
            this.encantation$otherFuel = 0;
            this.encantation$yPush = 0.0D;
        } else {
            int tracked = this.encantation$lavaFuel + this.encantation$coalFuel + this.encantation$otherFuel;
            if (tracked == 0) {
                // Legacy / command-fueled furnace cart defaults to coal tier.
                this.encantation$coalFuel = this.fuel;
            } else if (tracked > this.fuel) {
                int toConsume = tracked - this.fuel;
                int fromLava = Math.min(this.encantation$lavaFuel, toConsume);
                this.encantation$lavaFuel -= fromLava;
                toConsume -= fromLava;
                int fromCoal = Math.min(this.encantation$coalFuel, toConsume);
                this.encantation$coalFuel -= fromCoal;
                toConsume -= fromCoal;
                this.encantation$otherFuel = Math.max(0, this.encantation$otherFuel - toConsume);
            }
        }
        encantation$syncActiveTierSpeed();
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void encantation$handleTieredFuelInteract(
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        if (!EncantationConfig.isMinecartMomentumPhysicsEnabled(this.level().isClientSide)) {
            return;
        }
        InteractionResult superResult = super.interact(player, hand);
        if (superResult.consumesAction()) {
            cir.setReturnValue(superResult);
            return;
        }

        boolean canAcceptFuel = MinecartMomentumPhysics.canAcceptFurnaceFuel(
                this.level().isClientSide ? 0 : this.fuel,
                this.encantation$hasFuel()
        );
        ItemStack stack = player.getItemInHand(hand);
        MinecartMomentumPhysics.FurnaceFuelSpec fuelSpec = canAcceptFuel
                ? MinecartMomentumPhysics.resolveFurnaceFuel(stack)
                : null;
        if (fuelSpec != null) {
            if (!this.level().isClientSide) {
                if (!player.hasInfiniteMaterials()) {
                    if (!fuelSpec.remainder().isEmpty()) {
                        ItemStack replaced = ItemUtils.createFilledResult(stack, player, fuelSpec.remainder().copy());
                        player.setItemInHand(hand, replaced);
                    } else {
                        stack.shrink(1);
                    }
                }
                int added = fuelSpec.fuelTicks();
                this.fuel = added;
                this.encantation$lavaFuel = 0;
                this.encantation$coalFuel = 0;
                this.encantation$otherFuel = 0;
                if (fuelSpec.maxSpeedBpt() >= MinecartMomentumPhysics.FURNACE_SPEED_LAVA - 1.0E-4D) {
                    this.encantation$lavaFuel = added;
                } else if (fuelSpec.maxSpeedBpt() >= MinecartMomentumPhysics.FURNACE_SPEED_COAL - 1.0E-4D) {
                    this.encantation$coalFuel = added;
                } else {
                    this.encantation$otherFuel = added;
                }
                encantation$syncActiveTierSpeed();
            }
            this.xPush = this.getX() - player.getX();
            this.encantation$yPush = (this.getY() + 0.35D) - player.getEyeY();
            this.zPush = this.getZ() - player.getZ();
            cir.setReturnValue(InteractionResult.sidedSuccess(this.level().isClientSide));
            return;
        }

        if (this.encantation$hasFuel()) {
            this.xPush = this.getX() - player.getX();
            this.encantation$yPush = (this.getY() + 0.35D) - player.getEyeY();
            this.zPush = this.getZ() - player.getZ();
        }
        cir.setReturnValue(InteractionResult.sidedSuccess(this.level().isClientSide));
    }

    @Inject(method = "getMaxSpeed", at = @At("HEAD"), cancellable = true)
    private void encantation$uncapFurnaceMaxSpeed(CallbackInfoReturnable<Double> cir) {
        if (EncantationConfig.isMinecartMomentumPhysicsEnabled(this.level().isClientSide)) {
            cir.setReturnValue(MinecartMomentumPhysics.maxSafeSpeed(this.isInWater()));
        }
    }

    @Inject(method = "getMaxCartSpeedOnRail", at = @At("HEAD"), cancellable = true, remap = false)
    private void encantation$uncapFurnaceRailCap(CallbackInfoReturnable<Float> cir) {
        if (EncantationConfig.isMinecartMomentumPhysicsEnabled(this.level().isClientSide)) {
            cir.setReturnValue((float) MinecartMomentumPhysics.MAX_SAFE_SPEED_LAND);
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void encantation$saveFuelSpeed(CompoundTag tag, CallbackInfo ci) {
        tag.putInt("EncantationLavaFuel", this.encantation$lavaFuel);
        tag.putInt("EncantationCoalFuel", this.encantation$coalFuel);
        tag.putInt("EncantationOtherFuel", this.encantation$otherFuel);
        tag.putDouble("EncantationPushY", this.encantation$yPush);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void encantation$loadFuelSpeed(CompoundTag tag, CallbackInfo ci) {
        if (this.fuel > MinecartMomentumPhysics.FURNACE_MAX_FUEL_TICKS) {
            this.fuel = MinecartMomentumPhysics.FURNACE_MAX_FUEL_TICKS;
        }
        this.encantation$yPush = tag.getDouble("EncantationPushY");
        if (tag.contains("EncantationLavaFuel") || tag.contains("EncantationCoalFuel") || tag.contains("EncantationOtherFuel")) {
            this.encantation$lavaFuel = Math.max(0, Math.min(this.fuel, tag.getInt("EncantationLavaFuel")));
            this.encantation$coalFuel = Math.max(0, Math.min(this.fuel, tag.getInt("EncantationCoalFuel")));
            this.encantation$otherFuel = Math.max(0, Math.min(this.fuel, tag.getInt("EncantationOtherFuel")));
        } else if (this.fuel > 0) {
            float legacySpeed = tag.contains("EncantationFuelMaxSpeed") ? tag.getFloat("EncantationFuelMaxSpeed") : 0.0F;
            if (legacySpeed >= MinecartMomentumPhysics.FURNACE_SPEED_LAVA - 1.0E-4D) {
                this.encantation$lavaFuel = this.fuel;
            } else if (legacySpeed > 0.0F && legacySpeed < MinecartMomentumPhysics.FURNACE_SPEED_COAL - 1.0E-4D) {
                this.encantation$otherFuel = this.fuel;
            } else {
                this.encantation$coalFuel = this.fuel;
            }
        }
        encantation$syncActiveTierSpeed();
    }

    @Unique
    private void encantation$syncActiveTierSpeed() {
        float active = (float) MinecartMomentumPhysics.resolveActiveFuelTierSpeed(
                this.encantation$lavaFuel, this.encantation$coalFuel, this.encantation$otherFuel
        );
        if (this.entityData.get(ENCANTATION_FUEL_MAX_SPEED) != active) {
            this.entityData.set(ENCANTATION_FUEL_MAX_SPEED, active);
        }
    }

    @Override
    public boolean encantation$hasFuel() {
        return this.level().isClientSide ? this.hasFuel() : this.fuel > 0;
    }

    @Override
    public double encantation$getFuelMaxSpeed(boolean inWater) {
        if (!encantation$hasFuel()) {
            return 0.0D;
        }
        float raw = this.entityData.get(ENCANTATION_FUEL_MAX_SPEED);
        double landSpeed = raw > 1.0E-4F ? raw : MinecartMomentumPhysics.FURNACE_SPEED_COAL;
        return inWater ? landSpeed * 0.5D : landSpeed;
    }

    @Override
    public double encantation$getPushX() {
        return this.xPush;
    }

    @Override
    public double encantation$getPushY() {
        return this.encantation$yPush;
    }

    @Override
    public double encantation$getPushZ() {
        return this.zPush;
    }

    @Override
    public void encantation$setPushDir(double x, double y, double z) {
        this.xPush = x;
        this.encantation$yPush = y;
        this.zPush = z;
    }
}
