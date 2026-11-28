package com.encantation.milk;

import com.encantation.Encantation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.Animal;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class MilkMechanicsEvents {
    private MilkMechanicsEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Animal animal)) {
            return;
        }
        InteractionResult result = MilkMechanicsHelper.handleMilkInteraction(
                event.getEntity(),
                animal,
                event.getItemStack()
        );
        if (result != InteractionResult.PASS) {
            event.setCancellationResult(result);
            event.setCanceled(true);
        }
    }
}
