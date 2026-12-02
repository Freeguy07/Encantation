package com.encantation.stealth;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;

/**
 * Listens for untargeted mobs acquiring a {@link Player} target (both goal-based and Brain-based)
 * and dispatches the high-pitched notice alert sound.
 */
public final class StealthEvents {
    private StealthEvents() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, StealthEvents::onLivingChangeTarget);
    }

    private static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Mob mob
                && event.getNewAboutToBeSetTarget() instanceof Player player) {
            StealthHelper.tryPlayNoticeSound(mob, player);
        }
    }
}
