package com.encantation.turtle;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import com.encantation.oxygen.OxygenMechanicsHelper;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class TurtleUpgradeEvents {
    private TurtleUpgradeEvents() {
    }

    @SubscribeEvent
    public static void onLivingDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Turtle turtle) || turtle.level().isClientSide()) {
            return;
        }
        if (!EncantationConfig.getLocalTurtleScuteDropsEnabled()) {
            return;
        }
        if (!turtle.level().getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            return;
        }
        if (TurtleUpgradeHelper.shouldDropScuteOnKill(turtle.isBaby(), turtle.getRandom().nextFloat())) {
            event.getDrops().add(new ItemEntity(
                    turtle.level(),
                    turtle.getX(),
                    turtle.getY(),
                    turtle.getZ(),
                    new ItemStack(Items.TURTLE_SCUTE)
            ));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Turtle turtle)) {
            return;
        }
        InteractionResult result = TurtleUpgradeHelper.handleTurtleBrush(
                event.getEntity(),
                turtle,
                event.getHand(),
                event.getItemStack()
        );
        if (result != InteractionResult.PASS) {
            event.setCancellationResult(result);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLivingEquipmentChange(LivingEquipmentChangeEvent event) {
        if (event.getSlot() != EquipmentSlot.HEAD || !(event.getEntity() instanceof Player player)) {
            return;
        }
        TurtleUpgradeHelper.handleHeadEquipmentChange(player, event.getFrom(), event.getTo());
    }

    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        int air = player.getAirSupply();
        if (air <= OxygenMechanicsHelper.VANILLA_BASE_MAX_AIR) {
            return;
        }
        int maxAir = player.getMaxAirSupply();
        if (air > maxAir) {
            player.setAirSupply(maxAir);
        }
    }
}
