package com.encantation.equipment;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.TntBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Disables item attributes, harvesting, tool actions, and item usage for broken items
 * frozen at 1 remaining durability until they are repaired.
 */
public final class BrokenItemEvents {
    private BrokenItemEvents() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BrokenItemEvents::onItemAttributeModifiers);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, BrokenItemEvents::onHarvestCheck);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BrokenItemEvents::onBlockToolModification);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BrokenItemEvents::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BrokenItemEvents::onEntityInteract);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BrokenItemEvents::onRightClickItem);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BrokenItemEvents::onUseItemStart);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BrokenItemEvents::onUseItemTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, BrokenItemEvents::onUseItemStop);
    }

    private static void onItemAttributeModifiers(ItemAttributeModifierEvent event) {
        if (BrokenItemHelper.isBroken(event.getItemStack())) {
            event.clearModifiers();
        }
    }

    private static void onHarvestCheck(PlayerEvent.HarvestCheck event) {
        if (!event.canHarvest() || !event.getTargetBlock().requiresCorrectToolForDrops()) {
            return;
        }
        Player player = event.getEntity();
        if (BrokenItemHelper.isBroken(player.getMainHandItem(), player.level().isClientSide())) {
            event.setCanHarvest(false);
        }
    }

    private static void onBlockToolModification(BlockEvent.BlockToolModificationEvent event) {
        if (BrokenItemHelper.isBroken(event.getHeldItemStack(), event.getContext().getLevel().isClientSide())) {
            event.setCanceled(true);
        }
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        boolean isClient = event.getLevel().isClientSide();
        if (!BrokenItemHelper.isBroken(stack, isClient)) {
            return;
        }
        // Prevent tool/item useOn & onItemUseFirst while preserving normal block interactions (chests, anvils, doors).
        event.setUseItem(TriState.FALSE);
        // TntBlock#useItemOn checks stack.is(Items.FLINT_AND_STEEL) directly on the block side.
        if ((stack.is(Items.FLINT_AND_STEEL) || stack.is(ItemTags.CREEPER_IGNITERS))
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof TntBlock) {
            event.setUseBlock(TriState.FALSE);
        }
    }

    private static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        ItemStack stack = event.getItemStack();
        boolean isClient = event.getLevel().isClientSide();
        if (!BrokenItemHelper.isBroken(stack, isClient)) {
            return;
        }
        // Creeper#mobInteract checks ItemTags.CREEPER_IGNITERS directly rather than ItemAbilities.
        if (event.getTarget() instanceof Creeper && stack.is(ItemTags.CREEPER_IGNITERS)) {
            event.setCancellationResult(InteractionResult.PASS);
            event.setCanceled(true);
        }
    }

    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        ItemStack stack = event.getItemStack();
        boolean isClient = event.getLevel().isClientSide();
        if (BrokenItemHelper.isBroken(stack, isClient) && !BrokenItemHelper.isArmorEquipable(stack)) {
            event.setCancellationResult(InteractionResult.PASS);
            event.setCanceled(true);
        }
    }

    private static void onUseItemStart(LivingEntityUseItemEvent.Start event) {
        if (BrokenItemHelper.isBroken(event.getItem(), event.getEntity().level().isClientSide())) {
            event.setCanceled(true);
        }
    }

    private static void onUseItemTick(LivingEntityUseItemEvent.Tick event) {
        if (BrokenItemHelper.isBroken(event.getItem(), event.getEntity().level().isClientSide())) {
            event.getEntity().stopUsingItem();
            event.setCanceled(true);
        }
    }

    private static void onUseItemStop(LivingEntityUseItemEvent.Stop event) {
        if (BrokenItemHelper.isBroken(event.getItem(), event.getEntity().level().isClientSide())) {
            event.setCanceled(true);
        }
    }
}
