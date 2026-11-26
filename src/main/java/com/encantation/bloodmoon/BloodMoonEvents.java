package com.encantation.bloodmoon;

import com.encantation.Encantation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class BloodMoonEvents {
    private BloodMoonEvents() {
    }

    @SubscribeEvent
    public static void onLevelTickPre(LevelTickEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel serverLevel && serverLevel.dimension() == Level.OVERWORLD) {
            BloodMoonManager.tickOverworld(serverLevel);
        }
    }

    @SubscribeEvent
    public static void onCanPlayerSleep(CanPlayerSleepEvent event) {
        if (event.getProblem() != null) {
            return;
        }
        if (event.getLevel() instanceof ServerLevel serverLevel && BloodMoonManager.isBloodMoonActive(serverLevel)) {
            event.setProblem(Player.BedSleepingProblem.OTHER_PROBLEM);
            event.getEntity().displayClientMessage(Component.translatable("encantation.blood_moon.sleep_blocked"), true);
        }
    }

    @SubscribeEvent
    public static void onCanContinueSleeping(CanContinueSleepingEvent event) {
        if (!event.mayContinueSleeping()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player && BloodMoonManager.isBloodMoonActive(player.serverLevel())) {
            event.setContinueSleeping(false);
            player.displayClientMessage(Component.translatable("encantation.blood_moon.sleep_blocked"), true);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        BloodMoonManager.clearServerCache();
    }
}
