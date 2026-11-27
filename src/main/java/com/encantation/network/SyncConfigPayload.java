package com.encantation.network;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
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
        boolean removePhantoms
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncConfigPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_config"));

    private static volatile Runnable clientSyncCallback;

    public static final StreamCodec<ByteBuf, SyncConfigPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            SyncConfigPayload::removeShieldBlockDelay,
            ByteBufCodecs.BOOL,
            SyncConfigPayload::requireCoalToEditSigns,
            ByteBufCodecs.BOOL,
            SyncConfigPayload::snowAboveClouds,
            ByteBufCodecs.BOOL,
            SyncConfigPayload::modestMealsStaminaOnSwordBlocking,
            ByteBufCodecs.BOOL,
            SyncConfigPayload::removeGlowLichen,
            ByteBufCodecs.BOOL,
            SyncConfigPayload::removePhantoms,
            SyncConfigPayload::new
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
                EncantationConfig.getLocalRemovePhantoms()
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
                    payload.removePhantoms()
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
