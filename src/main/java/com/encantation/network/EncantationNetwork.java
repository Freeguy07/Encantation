package com.encantation.network;

import com.encantation.config.EncantationConfig;
import com.encantation.weather.DailyWeatherManager;
import com.encantation.weather.WeatherType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class EncantationNetwork {
    private static final String PROTOCOL_VERSION = "5";

    private EncantationNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(EncantationNetwork::onRegisterPayloads);
        modEventBus.addListener(EncantationNetwork::onConfigReloading);
        NeoForge.EVENT_BUS.addListener(EncantationNetwork::onPlayerLoggedIn);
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
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            sendConfigToPlayer(serverPlayer, SyncConfigPayload.fromLocalConfig());
            MinecraftServer server = serverPlayer.getServer();
            if (server != null) {
                ServerLevel overworld = server.overworld();
                sendWeatherCloudToPlayer(serverPlayer, DailyWeatherManager.getWeatherCloudSnapshot(overworld));
            }
        }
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

    public static void broadcastWeatherCloud(MinecraftServer server, WeatherType weather, int streakDays) {
        if (server == null) {
            return;
        }
        SyncWeatherCloudPayload payload = SyncWeatherCloudPayload.of(weather, streakDays);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendWeatherCloudToPlayer(player, payload);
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
}
