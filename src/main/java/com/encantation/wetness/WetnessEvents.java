package com.encantation.wetness;

import com.encantation.Encantation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class WetnessEvents {
    private WetnessEvents() {
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity living) {
            WetnessHelper.syncWetStateFromSavedTicks(living);
        }
    }

    @SubscribeEvent
    public static void onEntityTickPost(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity living)) {
            return;
        }
        if (living.level().isClientSide()) {
            WetnessHelper.tickClientDroplets(living);
        } else {
            WetnessHelper.tickServerWetness(living);
        }
    }

    @SubscribeEvent
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (!event.getSource().is(DamageTypeTags.IS_FIRE)) {
            return;
        }
        LivingEntity living = event.getEntity();
        if (living.level().isClientSide()) {
            return;
        }
        if (WetnessHelper.isWet(living)) {
            WetnessHelper.extinguishFromWetness(living);
            event.setCanceled(true);
        } else if (WetnessHelper.hasExtinguishGraceThisTick(living)) {
            event.setCanceled(true);
        }
    }
}
