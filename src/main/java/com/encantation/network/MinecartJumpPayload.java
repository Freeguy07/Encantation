package com.encantation.network;

import com.encantation.Encantation;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.SplineCartAccess;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server payload dispatched when a seated rider releases a horse-style charged jump
 * while riding a minecart on rails ({@code ON_TRACK}).
 */
public record MinecartJumpPayload(
        int entityId,
        float jumpScale
) implements CustomPacketPayload {
    public static final Type<MinecartJumpPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "minecart_jump"));

    public static final StreamCodec<ByteBuf, MinecartJumpPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            MinecartJumpPayload::entityId,
            ByteBufCodecs.FLOAT,
            MinecartJumpPayload::jumpScale,
            MinecartJumpPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(MinecartJumpPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Player player = context.player();
            if (!Float.isFinite(payload.jumpScale()) || payload.jumpScale() <= 0.0F) {
                return;
            }
            Entity entity = player.level().getEntity(payload.entityId());
            if (entity instanceof AbstractMinecart cart
                    && player.getVehicle() == cart
                    && MinecartEngine.canPlayerChargeJump(player, cart)
                    && cart instanceof SplineCartAccess access) {
                float clampedScale = Mth.clamp(payload.jumpScale(), 0.0F, 1.0F);
                access.encantation$getEngineState().queuePendingJump(clampedScale);
            }
        });
    }
}
