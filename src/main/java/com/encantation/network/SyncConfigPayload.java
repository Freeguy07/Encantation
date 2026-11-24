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
        boolean modestMealsStaminaOnSwordBlocking
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncConfigPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_config"));

    public static final StreamCodec<ByteBuf, SyncConfigPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            SyncConfigPayload::removeShieldBlockDelay,
            ByteBufCodecs.BOOL,
            SyncConfigPayload::requireCoalToEditSigns,
            ByteBufCodecs.BOOL,
            SyncConfigPayload::snowAboveClouds,
            ByteBufCodecs.BOOL,
            SyncConfigPayload::modestMealsStaminaOnSwordBlocking,
            SyncConfigPayload::new
    );

    public static SyncConfigPayload fromLocalConfig() {
        return new SyncConfigPayload(
                EncantationConfig.getLocalRemoveShieldBlockDelayEnabled(),
                EncantationConfig.getLocalRequireCoalToEditSignsEnabled(),
                EncantationConfig.getLocalSnowAboveCloudsEnabled(),
                EncantationConfig.getLocalModestMealsSwordBlockingStaminaEnabled()
        );
    }

    public static void handleClient(SyncConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> EncantationConfig.applyServerSync(
                payload.removeShieldBlockDelay(),
                payload.requireCoalToEditSigns(),
                payload.snowAboveClouds(),
                payload.modestMealsStaminaOnSwordBlocking()
        ));
    }

    @Override
    public Type<SyncConfigPayload> type() {
        return TYPE;
    }
}
