package com.encantation.oxygen;

import com.encantation.Encantation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class OxygenMechanicsEvents {
    private OxygenMechanicsEvents() {
    }

    @SubscribeEvent
    public static void onLivingDamagePost(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide()) {
            return;
        }
        OxygenMechanicsHelper.onPlayerDamaged(
                player,
                event.getSource(),
                event.getNewDamage(),
                event.getReduction(DamageContainer.Reduction.ABSORPTION)
        );
    }
}
