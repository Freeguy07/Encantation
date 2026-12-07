package com.encantation.mixin.client;

import com.encantation.rail.MinecartEngine;
import com.encantation.rail.SplineCartAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Prevents vanilla {@code ClientboundMoveEntityPacket} and {@code ClientboundTeleportEntityPacket}
 * handlers from stomping {@link Entity#setOnGround(boolean)} on minecarts managed by
 * {@link MinecartEngine}, which already suppresses {@code lerpTo}/{@code lerpMotion} and owns
 * authoritative mode/ground synchronization via {@code SyncMinecartStatePayload}.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @WrapOperation(
            method = {"handleMoveEntity", "handleTeleportEntity"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;setOnGround(Z)V"
            )
    )
    private void encantation$suppressVanillaCartOnGroundStomp(
            Entity entity,
            boolean onGround,
            Operation<Void> original
    ) {
        if (entity instanceof AbstractMinecart cart
                && entity instanceof SplineCartAccess access
                && MinecartEngine.isEngineManagingCart(cart, access.encantation$getEngineState())) {
            return;
        }
        original.call(entity, onGround);
    }
}
