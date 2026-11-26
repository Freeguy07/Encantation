package com.encantation.network;

import com.encantation.Encantation;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;

/**
 * Syncs whether the Overworld's current day has an active/upcoming Blood Moon night to clients.
 */
public record SyncBloodMoonPayload(
        long day,
        boolean bloodMoonDay
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncBloodMoonPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_blood_moon"));

    public static final StreamCodec<ByteBuf, SyncBloodMoonPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG,
            SyncBloodMoonPayload::day,
            ByteBufCodecs.BOOL,
            SyncBloodMoonPayload::bloodMoonDay,
            SyncBloodMoonPayload::new
    );

    @FunctionalInterface
    public interface ClientHandler {
        void onBloodMoonSync(long day, boolean bloodMoonDay);
    }

    @Nullable
    private static volatile ClientHandler clientHandler;

    public static void setClientHandler(@Nullable ClientHandler handler) {
        clientHandler = handler;
    }

    public static void handleClient(SyncBloodMoonPayload payload, IPayloadContext context) {
        ClientHandler handler = clientHandler;
        if (handler == null) {
            return;
        }
        context.enqueueWork(() -> handler.onBloodMoonSync(payload.day(), payload.bloodMoonDay()));
    }

    @Override
    public Type<SyncBloodMoonPayload> type() {
        return TYPE;
    }
}
