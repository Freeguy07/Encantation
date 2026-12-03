package com.encantation.network;

import com.encantation.Encantation;
import com.encantation.rail.RailPlacementSession;
import com.encantation.rail.RailPose;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Syncs the active spline rail start selection (or clears it) from server to client.
 */
public record SyncRailSelectionPayload(
        boolean active,
        ResourceLocation dimensionId,
        BlockPos startPos,
        RailPose startPose
) implements CustomPacketPayload {
    public static final Type<SyncRailSelectionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_rail_selection"));

    private static final RailPose EMPTY_POSE = RailPose.of(Vec3.ZERO, new Vec3(0.0D, 0.0D, 1.0D), new Vec3(0.0D, 1.0D, 0.0D));

    public static final StreamCodec<ByteBuf, SyncRailSelectionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SyncRailSelectionPayload::active,
            ResourceLocation.STREAM_CODEC, SyncRailSelectionPayload::dimensionId,
            BlockPos.STREAM_CODEC, SyncRailSelectionPayload::startPos,
            RailPose.STREAM_CODEC, SyncRailSelectionPayload::startPose,
            SyncRailSelectionPayload::new
    );

    public static SyncRailSelectionPayload of(RailPlacementSession.Selection selection) {
        return new SyncRailSelectionPayload(
                true,
                selection.dimension().location(),
                selection.startPos(),
                selection.startPose()
        );
    }

    public static SyncRailSelectionPayload cleared() {
        return new SyncRailSelectionPayload(false, Level.OVERWORLD.location(), BlockPos.ZERO, EMPTY_POSE);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncRailSelectionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!payload.active()) {
                RailPlacementSession.clearClientSelection();
            } else {
                ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, payload.dimensionId());
                RailPlacementSession.setClientSelection(
                        new RailPlacementSession.Selection(dimension, payload.startPos(), payload.startPose())
                );
            }
        });
    }
}
