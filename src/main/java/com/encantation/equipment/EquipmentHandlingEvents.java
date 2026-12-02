package com.encantation.equipment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class EquipmentHandlingEvents {
    private EquipmentHandlingEvents() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EquipmentHandlingEvents::onPlayerTickPre);
        NeoForge.EVENT_BUS.addListener(EquipmentHandlingEvents::onLivingEquipmentChange);
    }

    private static void onPlayerTickPre(PlayerTickEvent.Pre event) {
        EquipmentHandlingHelper.syncHoeReachModifiers(event.getEntity());
    }

    private static void onLivingEquipmentChange(LivingEquipmentChangeEvent event) {
        if (event.getSlot() == EquipmentSlot.MAINHAND && event.getEntity() instanceof Player player) {
            EquipmentHandlingHelper.syncHoeReachModifiers(player);
        }
    }
}
