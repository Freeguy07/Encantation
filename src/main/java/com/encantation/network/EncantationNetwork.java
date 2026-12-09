package com.encantation.network;

import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.config.EncantationConfig;
import com.encantation.lighting.EndDragonFightState;
import com.encantation.rail.MinecartEngine;
import com.encantation.rail.MinecartEngineState;
import com.encantation.rail.SplineCartAccess;
import com.encantation.weather.DailyWeatherManager;
import com.encantation.weather.WeatherType;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class EncantationNetwork {
    private static final String PROTOCOL_VERSION = "18";

    private EncantationNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(EncantationNetwork::onRegisterPayloads);
        modEventBus.addListener(EncantationNetwork::onConfigReloading);
        NeoForge.EVENT_BUS.addListener(EncantationNetwork::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(EncantationNetwork::onPlayerChangedDimension);
        NeoForge.EVENT_BUS.addListener(EncantationNetwork::onStartTracking);
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION).optional();
        registrar.playToClient(
                SyncConfigPayload.TYPE,
                SyncConfigPayload.STREAM_CODEC,
                SyncConfigPayload::handleClient
        );
        registrar.playToClient(
                SyncWeatherCloudPayload.TYPE,
                SyncWeatherCloudPayload.STREAM_CODEC,
                SyncWeatherCloudPayload::handleClient
        );
        registrar.playToClient(
                SyncBloodMoonPayload.TYPE,
                SyncBloodMoonPayload.STREAM_CODEC,
                SyncBloodMoonPayload::handleClient
        );
        registrar.playToClient(
                SyncEndDragonPayload.TYPE,
                SyncEndDragonPayload.STREAM_CODEC,
                SyncEndDragonPayload::handleClient
        );
        registrar.playToClient(
                SyncRailSelectionPayload.TYPE,
                SyncRailSelectionPayload.STREAM_CODEC,
                SyncRailSelectionPayload::handleClient
        );
        registrar.playToServer(
                PlaceSplineRailPayload.TYPE,
                PlaceSplineRailPayload.STREAM_CODEC,
                PlaceSplineRailPayload::handleServer
        );
        registrar.playToClient(
                SyncMinecartStatePayload.TYPE,
                SyncMinecartStatePayload.STREAM_CODEC,
                SyncMinecartStatePayload::handleClient
        );
        registrar.playToServer(
                MinecartJumpPayload.TYPE,
                MinecartJumpPayload.STREAM_CODEC,
                MinecartJumpPayload::handleServer
        );
        registrar.playToClient(
                SyncSpawnAnimationPayload.TYPE,
                SyncSpawnAnimationPayload.STREAM_CODEC,
                SyncSpawnAnimationPayload::handleClient
        );
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            sendToPlayer(serverPlayer, SyncConfigPayload.fromLocalConfig());
            MinecraftServer server = serverPlayer.getServer();
            if (server != null) {
                ServerLevel overworld = server.overworld();
                sendToPlayer(serverPlayer, DailyWeatherManager.getWeatherCloudSnapshot(overworld));
                sendToPlayer(serverPlayer, BloodMoonManager.getSyncSnapshot(overworld));
                sendToPlayer(serverPlayer, new SyncEndDragonPayload(isEndDragonAlive(server)));
            }
        }
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer && event.getTo() == Level.END) {
            MinecraftServer server = serverPlayer.getServer();
            if (server != null) {
                sendToPlayer(serverPlayer, new SyncEndDragonPayload(isEndDragonAlive(server)));
            }
        }
    }

    private static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer
                && event.getTarget() instanceof AbstractMinecart cart) {
            MinecartEngineState state = ((SplineCartAccess) cart).encantation$getEngineState();
            if (MinecartEngine.isEngineManagingCart(cart, state) && state.isEngineInitialized()) {
                sendToPlayer(serverPlayer, SyncMinecartStatePayload.of(cart, state, true, null));
            }
        }
    }

    private static boolean isEndDragonAlive(MinecraftServer server) {
        ServerLevel endLevel = server.getLevel(Level.END);
        if (endLevel == null) {
            return false;
        }
        EndDragonFight fight = endLevel.getDragonFight();
        if (fight instanceof EndDragonFightState state) {
            return state.encantation$isDragonAlive();
        }
        return !endLevel.getDragons().isEmpty();
    }

    private static void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() != EncantationConfig.SPEC) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        SyncConfigPayload payload = SyncConfigPayload.fromLocalConfig();
        server.execute(() -> broadcastToAll(server, payload));
    }

    public static void broadcastWeatherCloud(MinecraftServer server, WeatherType weather) {
        broadcastToAll(server, SyncWeatherCloudPayload.of(weather));
    }

    public static void broadcastBloodMoon(MinecraftServer server, long day, boolean bloodMoonDay) {
        broadcastToAll(server, new SyncBloodMoonPayload(day, bloodMoonDay));
    }

    public static void broadcastEndDragonAlive(MinecraftServer server, boolean dragonAlive) {
        broadcastToAll(server, new SyncEndDragonPayload(dragonAlive));
    }

    private static void broadcastToAll(MinecraftServer server, CustomPacketPayload payload) {
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendToPlayer(player, payload);
        }
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && player.connection.hasChannel(payload.type())) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void sendToServer(CustomPacketPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    public static void sendToTrackingEntity(Entity entity, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayersTrackingEntity(entity, payload);
    }
}
