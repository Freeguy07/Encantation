package com.encantation.removal;

import com.encantation.config.EncantationConfig;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Registers runtime NeoForge and Mod-bus event listeners that enforce the
 * {@code remove_glow_lichen} and {@code remove_phantoms} config toggles across Creative tabs,
 * player and container inventories, world drops/pickups, interactions, bonemeal, and mob spawns.
 */
public final class ContentRemovalEvents {
    private static final int PLAYER_INVENTORY_SCRUB_INTERVAL_TICKS = 10;

    private ContentRemovalEvents() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(EventPriority.LOWEST, ContentRemovalEvents::onBuildCreativeTabContents);

        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onPlayerRespawn);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onPlayerChangedDimension);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onContainerOpen);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onEntityJoinLevel);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onItemPickup);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onSpawnPlacementCheck);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onFinalizeSpawn);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onRightClickItem);
        NeoForge.EVENT_BUS.addListener(ContentRemovalEvents::onBonemeal);
    }

    private static void onBuildCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        boolean isClient = FMLEnvironment.dist.isClient();
        boolean removeGlowLichen = EncantationConfig.isRemoveGlowLichenEnabled(isClient);
        boolean removePhantoms = EncantationConfig.isRemovePhantomsEnabled(isClient);
        if (!removeGlowLichen && !removePhantoms) {
            return;
        }

        List<ItemStack> parentToRemove = null;
        for (ItemStack stack : event.getParentEntries()) {
            if (ContentRemovalHelper.isItemRemoved(stack.getItem(), removeGlowLichen, removePhantoms)) {
                if (parentToRemove == null) {
                    parentToRemove = new ArrayList<>(2);
                }
                parentToRemove.add(stack);
            }
        }
        if (parentToRemove != null) {
            for (ItemStack stack : parentToRemove) {
                event.remove(stack, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
            }
        }

        List<ItemStack> searchToRemove = null;
        for (ItemStack stack : event.getSearchEntries()) {
            if (ContentRemovalHelper.isItemRemoved(stack.getItem(), removeGlowLichen, removePhantoms)) {
                if (searchToRemove == null) {
                    searchToRemove = new ArrayList<>(2);
                }
                searchToRemove.add(stack);
            }
        }
        if (searchToRemove != null) {
            for (ItemStack stack : searchToRemove) {
                event.remove(stack, CreativeModeTab.TabVisibility.SEARCH_TAB_ONLY);
            }
        }
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        Player player = event.getEntity();
        ContentRemovalHelper.scrubPlayerInventory(player);
        ContentRemovalHelper.scrubEnderChest(player);
    }

    private static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        ContentRemovalHelper.scrubPlayerInventory(event.getEntity());
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        ContentRemovalHelper.scrubPlayerInventory(event.getEntity());
    }

    private static void onContainerOpen(PlayerContainerEvent.Open event) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        ContentRemovalHelper.scrubContainerMenu(event.getContainer());
        ContentRemovalHelper.scrubPlayerInventory(player);
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        if ((player.tickCount % PLAYER_INVENTORY_SCRUB_INTERVAL_TICKS) != 0) {
            return;
        }
        ContentRemovalHelper.scrubPlayerInventory(player);
    }

    private static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof ItemEntity itemEntity) {
            if (ContentRemovalHelper.isItemRemoved(itemEntity.getItem(), false)) {
                event.setCanceled(true);
            }
            return;
        }
        if (EncantationConfig.getLocalRemovePhantoms()
                && ContentRemovalHelper.isPhantomEntity(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static void onItemPickup(ItemEntityPickupEvent.Pre event) {
        if (event.getPlayer().level().isClientSide()) {
            return;
        }
        ItemEntity itemEntity = event.getItemEntity();
        if (ContentRemovalHelper.isItemRemoved(itemEntity.getItem(), false)) {
            itemEntity.discard();
            event.setCanPickup(TriState.FALSE);
        }
    }

    private static void onSpawnPlacementCheck(MobSpawnEvent.SpawnPlacementCheck event) {
        if (EncantationConfig.getLocalRemovePhantoms() && event.getEntityType() == EntityType.PHANTOM) {
            event.setResult(MobSpawnEvent.SpawnPlacementCheck.Result.FAIL);
        }
    }

    private static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (EncantationConfig.getLocalRemovePhantoms()
                && ContentRemovalHelper.isPhantomEntity(event.getEntity())) {
            event.setSpawnCancelled(true);
        }
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (ContentRemovalHelper.isItemRemoved(event.getItemStack(), event.getLevel().isClientSide())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (!event.getLevel().isClientSide()) {
                event.getEntity().setItemInHand(event.getHand(), ItemStack.EMPTY);
            }
        }
    }

    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (ContentRemovalHelper.isItemRemoved(event.getItemStack(), event.getLevel().isClientSide())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (!event.getLevel().isClientSide()) {
                event.getEntity().setItemInHand(event.getHand(), ItemStack.EMPTY);
            }
        }
    }

    private static void onBonemeal(BonemealEvent event) {
        if (EncantationConfig.getLocalRemoveGlowLichen() && event.getState().is(Blocks.GLOW_LICHEN)) {
            event.setCanceled(true);
        }
    }
}
