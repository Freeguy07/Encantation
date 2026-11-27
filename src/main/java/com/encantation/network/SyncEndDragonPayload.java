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
 * Syncs whether The End's Ender Dragon is currently alive so clients can cleanly halt
 * End flashes (lighting, sounds, and exploding sky stars) for the duration of the fight.
 */
public record SyncEndDragonPayload(
        boolean dragonAlive
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncEndDragonPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_end_dragon"));

    public static final StreamCodec<ByteBuf, SyncEndDragonPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            SyncEndDragonPayload::dragonAlive,
            SyncEndDragonPayload::new
    );

    @FunctionalInterface
    public interface ClientHandler {
        void onEndDragonSync(boolean dragonAlive);
    }

    @Nullable
    private static volatile ClientHandler clientHandler;

    public static void setClientHandler(@Nullable ClientHandler handler) {
        clientHandler = handler;
    }

    public static void handleClient(SyncEndDragonPayload payload, IPayloadContext context) {
        ClientHandler handler = clientHandler;
        if (handler == null) {
            return;
        }
        context.enqueueWork(() -> handler.onEndDragonSync(payload.dragonAlive()));
    }

    @Override
    public Type<SyncEndDragonPayload> type() {
        return TYPE;
    }
}
