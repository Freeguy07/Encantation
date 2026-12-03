package com.encantation.network;

import com.encantation.Encantation;
import com.encantation.rail.RailPlacementEvents;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Sent from client to server when confirming the second point of a spline rail placement,
 * carrying the client's Sprint/Ctrl smooth-curve modifier and aimed target block/face.
 */
public record PlaceSplineRailPayload(
        BlockPos clickedPos,
        Direction clickedFace,
        Vec3 playerLook,
        Vec3 hitLocation,
        boolean smoothCurve
) implements CustomPacketPayload {
    public static final Type<PlaceSplineRailPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "place_spline_rail"));

    private static final StreamCodec<ByteBuf, Vec3> VEC3_STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x,
            ByteBufCodecs.DOUBLE, Vec3::y,
            ByteBufCodecs.DOUBLE, Vec3::z,
            Vec3::new
    );

    public static final StreamCodec<ByteBuf, PlaceSplineRailPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PlaceSplineRailPayload::clickedPos,
            Direction.STREAM_CODEC, PlaceSplineRailPayload::clickedFace,
            VEC3_STREAM_CODEC, PlaceSplineRailPayload::playerLook,
            VEC3_STREAM_CODEC, PlaceSplineRailPayload::hitLocation,
            ByteBufCodecs.BOOL, PlaceSplineRailPayload::smoothCurve,
            PlaceSplineRailPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(PlaceSplineRailPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                Vec3 rawLook = payload.playerLook();
                Vec3 safeLook = (rawLook != null
                        && Double.isFinite(rawLook.x)
                        && Double.isFinite(rawLook.y)
                        && Double.isFinite(rawLook.z)
                        && rawLook.lengthSqr() > 1.0E-6D)
                        ? rawLook
                        : serverPlayer.getLookAngle();
                Vec3 rawHit = payload.hitLocation();
                Vec3 safeHit = (rawHit != null
                        && Double.isFinite(rawHit.x)
                        && Double.isFinite(rawHit.y)
                        && Double.isFinite(rawHit.z))
                        ? rawHit
                        : Vec3.atCenterOf(payload.clickedPos());
                RailPlacementEvents.handleConfirmPlacement(
                        serverPlayer,
                        payload.clickedPos(),
                        payload.clickedFace(),
                        safeLook,
                        safeHit,
                        payload.smoothCurve()
                );
            }
        });
    }
}
