package com.encantation.sleep;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class SleepNightmareEvents {
    private SleepNightmareEvents() {
    }

    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        // Fastest possible hot-path guard: direct int field read rejects >99.9% of ticks
        // without touching SynchedEntityData or ModConfigSpec.
        if (event.getEntity().getSleepTimer() != SleepNightmareHelper.NIGHTMARE_CHECK_SLEEP_TICKS) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!player.isSleeping() || player.isSpectator()) {
            return;
        }
        if (!EncantationConfig.getLocalEnableSleepNightmares()) {
            return;
        }

        SleepNightmareManager.tryTriggerNightmare(player.serverLevel(), player);
    }
}
