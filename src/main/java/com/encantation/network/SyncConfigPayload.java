package com.encantation.network;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record SyncConfigPayload(
        boolean removeShieldBlockDelay,
        boolean requireCoalToEditSigns,
        boolean snowAboveClouds,
        boolean modestMealsStaminaOnSwordBlocking,
        boolean removeGlowLichen,
        boolean removePhantoms,
        boolean turtleScuteDrops,
        boolean turtleShellUpgrade,
        boolean cowMilkingCooldown,
        boolean milkNutritionalValue,
        boolean reworkAnvil,
        boolean endLowGravity,
        double endGravityMultiplier
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncConfigPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_config"));

    private static volatile Runnable clientSyncCallback;

    public static final StreamCodec<ByteBuf, SyncConfigPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeBoolean(payload.removeShieldBlockDelay());
                buf.writeBoolean(payload.requireCoalToEditSigns());
                buf.writeBoolean(payload.snowAboveClouds());
                buf.writeBoolean(payload.modestMealsStaminaOnSwordBlocking());
                buf.writeBoolean(payload.removeGlowLichen());
                buf.writeBoolean(payload.removePhantoms());
                buf.writeBoolean(payload.turtleScuteDrops());
                buf.writeBoolean(payload.turtleShellUpgrade());
                buf.writeBoolean(payload.cowMilkingCooldown());
                buf.writeBoolean(payload.milkNutritionalValue());
                buf.writeBoolean(payload.reworkAnvil());
                buf.writeBoolean(payload.endLowGravity());
                buf.writeDouble(payload.endGravityMultiplier());
            },
            buf -> new SyncConfigPayload(
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readDouble()
            )
    );

    public static void setClientSyncCallback(Runnable callback) {
        clientSyncCallback = callback;
    }

    public static SyncConfigPayload fromLocalConfig() {
        return new SyncConfigPayload(
                EncantationConfig.getLocalRemoveShieldBlockDelayEnabled(),
                EncantationConfig.getLocalRequireCoalToEditSignsEnabled(),
                EncantationConfig.getLocalSnowAboveCloudsEnabled(),
                EncantationConfig.getLocalModestMealsSwordBlockingStaminaEnabled(),
                EncantationConfig.getLocalRemoveGlowLichen(),
                EncantationConfig.getLocalRemovePhantoms(),
                EncantationConfig.getLocalTurtleScuteDropsEnabled(),
                EncantationConfig.getLocalTurtleShellUpgradeEnabled(),
                EncantationConfig.getLocalCowMilkingCooldownEnabled(),
                EncantationConfig.getLocalMilkNutritionalValueEnabled(),
                EncantationConfig.getLocalAnvilReworkEnabled(),
                EncantationConfig.getLocalEndLowGravityEnabled(),
                EncantationConfig.getLocalEndGravityMultiplier()
        );
    }

    public static void handleClient(SyncConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            EncantationConfig.applyServerSync(
                    payload.removeShieldBlockDelay(),
                    payload.requireCoalToEditSigns(),
                    payload.snowAboveClouds(),
                    payload.modestMealsStaminaOnSwordBlocking(),
                    payload.removeGlowLichen(),
                    payload.removePhantoms(),
                    payload.turtleScuteDrops(),
                    payload.turtleShellUpgrade(),
                    payload.cowMilkingCooldown(),
                    payload.milkNutritionalValue(),
                    payload.reworkAnvil(),
                    payload.endLowGravity(),
                    payload.endGravityMultiplier()
            );
            Runnable callback = clientSyncCallback;
            if (callback != null) {
                callback.run();
            }
        });
    }

    @Override
    public Type<SyncConfigPayload> type() {
        return TYPE;
    }
}
