package com.encantation.network;

import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.config.EncantationConfig;
import com.encantation.lighting.EndDragonFightState;
import com.encantation.weather.DailyWeatherManager;
import com.encantation.weather.WeatherType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
    private static final String PROTOCOL_VERSION = "9";

    private EncantationNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(EncantationNetwork::onRegisterPayloads);
        modEventBus.addListener(EncantationNetwork::onConfigReloading);
        NeoForge.EVENT_BUS.addListener(EncantationNetwork::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(EncantationNetwork::onPlayerChangedDimension);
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
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            sendConfigToPlayer(serverPlayer, SyncConfigPayload.fromLocalConfig());
            MinecraftServer server = serverPlayer.getServer();
            if (server != null) {
                ServerLevel overworld = server.overworld();
                sendWeatherCloudToPlayer(serverPlayer, DailyWeatherManager.getWeatherCloudSnapshot(overworld));
                sendBloodMoonToPlayer(serverPlayer, BloodMoonManager.getSyncSnapshot(overworld));
                sendEndDragonToPlayer(serverPlayer, new SyncEndDragonPayload(isEndDragonAlive(server)));
            }
        }
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer && event.getTo() == Level.END) {
            MinecraftServer server = serverPlayer.getServer();
            if (server != null) {
                sendEndDragonToPlayer(serverPlayer, new SyncEndDragonPayload(isEndDragonAlive(server)));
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
        server.execute(() -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                sendConfigToPlayer(player, payload);
            }
        });
    }

    public static void broadcastWeatherCloud(MinecraftServer server, WeatherType weather) {
        if (server == null) {
            return;
        }
        SyncWeatherCloudPayload payload = SyncWeatherCloudPayload.of(weather);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendWeatherCloudToPlayer(player, payload);
        }
    }

    public static void broadcastBloodMoon(MinecraftServer server, long day, boolean bloodMoonDay) {
        if (server == null) {
            return;
        }
        SyncBloodMoonPayload payload = new SyncBloodMoonPayload(day, bloodMoonDay);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendBloodMoonToPlayer(player, payload);
        }
    }

    public static void broadcastEndDragonAlive(MinecraftServer server, boolean dragonAlive) {
        if (server == null) {
            return;
        }
        SyncEndDragonPayload payload = new SyncEndDragonPayload(dragonAlive);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendEndDragonToPlayer(player, payload);
        }
    }

    private static void sendConfigToPlayer(ServerPlayer player, SyncConfigPayload payload) {
        if (player.connection != null && player.connection.hasChannel(SyncConfigPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static void sendWeatherCloudToPlayer(ServerPlayer player, SyncWeatherCloudPayload payload) {
        if (player.connection != null && player.connection.hasChannel(SyncWeatherCloudPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static void sendBloodMoonToPlayer(ServerPlayer player, SyncBloodMoonPayload payload) {
        if (player.connection != null && player.connection.hasChannel(SyncBloodMoonPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static void sendEndDragonToPlayer(ServerPlayer player, SyncEndDragonPayload payload) {
        if (player.connection != null && player.connection.hasChannel(SyncEndDragonPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }
}
