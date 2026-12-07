package com.encantation.network;

import com.encantation.Encantation;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.SplineCartAccess;
import com.encantation.rail.TrackSegment;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;

/**
 * Unified server-to-client synchronization payload for all 3 minecart engine modes
 * ({@code ON_TRACK}, {@code AIRBORNE}, {@code GROUND}), eliminating vanilla {@code lerpTo} seams.
 */
public record SyncMinecartStatePayload(
        int entityId,
        MinecartEngineState.Mode mode,
        int seq,
        boolean snap,
        boolean vanillaFallbackReset,
        TrackSegment.Kind trackKind,
        BlockPos startPos,
        BlockPos endPos,
        double distance,
        double speed,
        double posX,
        double posY,
        double posZ,
        double velX,
        double velY,
        double velZ,
        boolean hasExitUp,
        float exitUpX,
        float exitUpY,
        float exitUpZ,
        int containerFillByte,
        boolean activelyBraking
) implements CustomPacketPayload {
    public static final Type<SyncMinecartStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "sync_minecart_state"));

    public static final StreamCodec<ByteBuf, SyncMinecartStatePayload> STREAM_CODEC = StreamCodec.of(
            SyncMinecartStatePayload::encode,
            SyncMinecartStatePayload::decode
    );

    private static final int FLAG_SNAP = 1;
    private static final int FLAG_HAS_EXIT_UP = 2;
    private static final int FLAG_VANILLA_RESET = 4;
    private static final int FLAG_HAS_CONTAINER_FILL = 8;
    private static final int FLAG_ACTIVELY_BRAKING = 16;

    public static SyncMinecartStatePayload of(
            AbstractMinecart cart,
            MinecartEngineState state,
            boolean snap,
            @Nullable Vec3 exitUp
    ) {
        if (!cart.level().isClientSide) {
            MinecartEngine.refreshServerContainerFill(cart, state);
        }
        int fillByte = state.containerFillByte();
        boolean braking = state.isActivelyBraking();

        if (state.mode() == MinecartEngineState.Mode.ON_TRACK) {
            BlockPos start = state.startPos() != null ? state.startPos() : BlockPos.ZERO;
            BlockPos end = state.endPos() != null ? state.endPos() : start;
            return new SyncMinecartStatePayload(
                    cart.getId(),
                    MinecartEngineState.Mode.ON_TRACK,
                    state.stateSeq(),
                    snap,
                    false,
                    state.trackKind(),
                    start,
                    end,
                    state.distance(),
                    state.trackSpeed(),
                    0.0D, 0.0D, 0.0D,
                    0.0D, 0.0D, 0.0D,
                    false, 0.0F, 1.0F, 0.0F,
                    fillByte,
                    braking
            );
        }
        Vec3 vel = cart.getDeltaMovement();
        boolean hasUp = exitUp != null && exitUp.lengthSqr() > 1.0E-4D;
        return new SyncMinecartStatePayload(
                cart.getId(),
                state.mode(),
                state.stateSeq(),
                snap,
                false,
                TrackSegment.Kind.VANILLA_RAIL,
                BlockPos.ZERO,
                BlockPos.ZERO,
                0.0D,
                0.0D,
                cart.getX(), cart.getY(), cart.getZ(),
                vel.x, vel.y, vel.z,
                hasUp,
                hasUp ? (float) exitUp.x : 0.0F,
                hasUp ? (float) exitUp.y : 1.0F,
                hasUp ? (float) exitUp.z : 0.0F,
                fillByte,
                braking
        );
    }

    public static SyncMinecartStatePayload vanillaReset(AbstractMinecart cart, MinecartEngineState state) {
        Vec3 vel = cart.getDeltaMovement();
        return new SyncMinecartStatePayload(
                cart.getId(),
                MinecartEngineState.Mode.GROUND,
                state.stateSeq(),
                true,
                true,
                TrackSegment.Kind.VANILLA_RAIL,
                BlockPos.ZERO,
                BlockPos.ZERO,
                0.0D,
                0.0D,
                cart.getX(), cart.getY(), cart.getZ(),
                vel.x, vel.y, vel.z,
                false, 0.0F, 1.0F, 0.0F,
                0,
                false
        );
    }

    private static void encode(ByteBuf buf, SyncMinecartStatePayload payload) {
        ByteBufCodecs.VAR_INT.encode(buf, payload.entityId());
        buf.writeByte(payload.mode().id());
        ByteBufCodecs.VAR_INT.encode(buf, payload.seq());
        boolean hasContainerFill = payload.containerFillByte() > 0;
        int flags = (payload.snap() ? FLAG_SNAP : 0)
                | (payload.hasExitUp() ? FLAG_HAS_EXIT_UP : 0)
                | (payload.vanillaFallbackReset() ? FLAG_VANILLA_RESET : 0)
                | (hasContainerFill ? FLAG_HAS_CONTAINER_FILL : 0)
                | (payload.activelyBraking() ? FLAG_ACTIVELY_BRAKING : 0);
        buf.writeByte(flags);

        if (payload.mode() == MinecartEngineState.Mode.ON_TRACK && !payload.vanillaFallbackReset()) {
            buf.writeByte(payload.trackKind().id());
            BlockPos.STREAM_CODEC.encode(buf, payload.startPos());
            BlockPos.STREAM_CODEC.encode(buf, payload.endPos());
            buf.writeDouble(payload.distance());
            buf.writeDouble(payload.speed());
        } else {
            buf.writeDouble(payload.posX());
            buf.writeDouble(payload.posY());
            buf.writeDouble(payload.posZ());
            buf.writeDouble(payload.velX());
            buf.writeDouble(payload.velY());
            buf.writeDouble(payload.velZ());
            if (payload.hasExitUp()) {
                buf.writeFloat(payload.exitUpX());
                buf.writeFloat(payload.exitUpY());
                buf.writeFloat(payload.exitUpZ());
            }
        }
        if (hasContainerFill) {
            buf.writeByte(payload.containerFillByte() & 0xFF);
        }
    }

    private static SyncMinecartStatePayload decode(ByteBuf buf) {
        int entityId = ByteBufCodecs.VAR_INT.decode(buf);
        MinecartEngineState.Mode mode = MinecartEngineState.Mode.fromId(buf.readByte());
        int seq = ByteBufCodecs.VAR_INT.decode(buf);
        int flags = buf.readUnsignedByte();
        boolean snap = (flags & FLAG_SNAP) != 0;
        boolean hasExitUp = (flags & FLAG_HAS_EXIT_UP) != 0;
        boolean vanillaReset = (flags & FLAG_VANILLA_RESET) != 0;
        boolean hasContainerFill = (flags & FLAG_HAS_CONTAINER_FILL) != 0;
        boolean activelyBraking = (flags & FLAG_ACTIVELY_BRAKING) != 0;

        if (mode == MinecartEngineState.Mode.ON_TRACK && !vanillaReset) {
            TrackSegment.Kind kind = TrackSegment.Kind.fromId(buf.readByte());
            BlockPos startPos = BlockPos.STREAM_CODEC.decode(buf);
            BlockPos endPos = BlockPos.STREAM_CODEC.decode(buf);
            double distance = buf.readDouble();
            double speed = buf.readDouble();
            int containerFillByte = hasContainerFill ? buf.readUnsignedByte() : 0;
            return new SyncMinecartStatePayload(
                    entityId, mode, seq, snap, false, kind, startPos, endPos, distance, speed,
                    0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, false, 0.0F, 1.0F, 0.0F,
                    containerFillByte, activelyBraking
            );
        }

        double posX = buf.readDouble();
        double posY = buf.readDouble();
        double posZ = buf.readDouble();
        double velX = buf.readDouble();
        double velY = buf.readDouble();
        double velZ = buf.readDouble();
        float exitUpX = 0.0F;
        float exitUpY = 1.0F;
        float exitUpZ = 0.0F;
        if (hasExitUp) {
            exitUpX = buf.readFloat();
            exitUpY = buf.readFloat();
            exitUpZ = buf.readFloat();
        }
        int containerFillByte = hasContainerFill ? buf.readUnsignedByte() : 0;
        return new SyncMinecartStatePayload(
                entityId, mode, seq, snap, vanillaReset,
                TrackSegment.Kind.VANILLA_RAIL, BlockPos.ZERO, BlockPos.ZERO, 0.0D, 0.0D,
                posX, posY, posZ, velX, velY, velZ, hasExitUp, exitUpX, exitUpY, exitUpZ,
                containerFillByte, activelyBraking
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(SyncMinecartStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Level level = context.player().level();
            Entity entity = level.getEntity(payload.entityId());
            if (entity instanceof AbstractMinecart cart && entity instanceof SplineCartAccess access) {
                MinecartEngineState state = access.encantation$getEngineState();
                Vec3 pos = new Vec3(payload.posX(), payload.posY(), payload.posZ());
                Vec3 vel = new Vec3(payload.velX(), payload.velY(), payload.velZ());
                Vec3 exitUp = new Vec3(payload.exitUpX(), payload.exitUpY(), payload.exitUpZ());
                if (!state.isEngineInitialized() && !payload.vanillaFallbackReset()) {
                    // Apply the very first state packet immediately so newly spawned carts render
                    // with the right orientation/position on frame 0.
                    state.applyClientSync(
                            cart,
                            level,
                            payload.mode(),
                            payload.seq(),
                            payload.snap(),
                            payload.trackKind(),
                            payload.startPos(),
                            payload.endPos(),
                            payload.distance(),
                            payload.speed(),
                            pos,
                            vel,
                            payload.hasExitUp(),
                            exitUp,
                            payload.containerFillByte(),
                            payload.activelyBraking()
                    );
                    return;
                }
                // Buffer subsequent packets until the start of the next 20Hz client tick so
                // mid-tick arrivals never mutate interpolation state between render frames.
                state.enqueueClientSync(new MinecartEngineState.PendingClientSync(
                        payload.mode(),
                        payload.seq(),
                        payload.snap(),
                        payload.vanillaFallbackReset(),
                        payload.trackKind(),
                        payload.startPos(),
                        payload.endPos(),
                        payload.distance(),
                        payload.speed(),
                        pos,
                        vel,
                        payload.hasExitUp(),
                        exitUp,
                        payload.containerFillByte(),
                        payload.activelyBraking()
                ));
            }
        });
    }
}
