package com.encantation.network;

import com.encantation.config.EncantationConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class EncantationNetwork {
    private static final String PROTOCOL_VERSION = "1";

    private EncantationNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(EncantationNetwork::onRegisterPayloads);
        modEventBus.addListener(EncantationNetwork::onConfigReloading);
        NeoForge.EVENT_BUS.addListener(EncantationNetwork::onPlayerLoggedIn);
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(PROTOCOL_VERSION)
                .optional()
                .playToClient(
                        SyncConfigPayload.TYPE,
                        SyncConfigPayload.STREAM_CODEC,
                        SyncConfigPayload::handleClient
                );
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            sendConfigToPlayer(serverPlayer, SyncConfigPayload.fromLocalConfig());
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

    private static void sendConfigToPlayer(ServerPlayer player, SyncConfigPayload payload) {
        if (player.connection != null && player.connection.hasChannel(SyncConfigPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }
}
