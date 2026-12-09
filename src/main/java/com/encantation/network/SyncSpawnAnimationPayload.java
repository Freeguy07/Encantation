package com.encantation.network;

import com.encantation.Encantation;
import com.encantation.spawning.SpawnAnimationState;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;

/**
 * Play-to-client synchronization payload for a mob's ground-emerging spawn animation state.
 */
public record SyncSpawnAnimationPayload(
        int entityId,
        boolean active,
        int elapsedTicks,
        int totalTicks,
        BlockPos groundPos,
        boolean completedBurst
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SyncSpawnAnimationPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_spawn_animation"));

    public static final StreamCodec<ByteBuf, SyncSpawnAnimationPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            SyncSpawnAnimationPayload::entityId,
            ByteBufCodecs.BOOL,
            SyncSpawnAnimationPayload::active,
            ByteBufCodecs.VAR_INT,
            SyncSpawnAnimationPayload::elapsedTicks,
            ByteBufCodecs.VAR_INT,
            SyncSpawnAnimationPayload::totalTicks,
            BlockPos.STREAM_CODEC,
            SyncSpawnAnimationPayload::groundPos,
            ByteBufCodecs.BOOL,
            SyncSpawnAnimationPayload::completedBurst,
            SyncSpawnAnimationPayload::new
    );

    @FunctionalInterface
    public interface ClientHandler {
        void onSpawnAnimationSync(SyncSpawnAnimationPayload payload);
    }

    @Nullable
    private static volatile ClientHandler clientHandler;

    public static void setClientHandler(@Nullable ClientHandler handler) {
        clientHandler = handler;
    }

    public static SyncSpawnAnimationPayload active(Mob mob, SpawnAnimationState state) {
        return new SyncSpawnAnimationPayload(
                mob.getId(),
                true,
                state.elapsedTicks(),
                state.totalTicks(),
                state.groundPos(),
                false
        );
    }

    public static SyncSpawnAnimationPayload clear(Mob mob, BlockPos groundPos, boolean completedBurst) {
        return new SyncSpawnAnimationPayload(
                mob.getId(),
                false,
                0,
                0,
                groundPos,
                completedBurst
        );
    }

    public static void handleClient(SyncSpawnAnimationPayload payload, IPayloadContext context) {
        ClientHandler handler = clientHandler;
        if (handler == null) {
            return;
        }
        context.enqueueWork(() -> handler.onSpawnAnimationSync(payload));
    }

    @Override
    public Type<SyncSpawnAnimationPayload> type() {
        return TYPE;
    }
}
