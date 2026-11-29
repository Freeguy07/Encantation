package com.encantation.removal;

import com.encantation.config.EncantationConfig;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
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
 * {@code remove_glow_lichen}, {@code remove_phantoms}, and Smithing Table ({@code rework_anvil})
 * removal toggles across Creative tabs, player and container inventories, world drops/pickups,
 * interactions, bonemeal, and mob spawns.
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
        boolean removeSmithingTable = EncantationConfig.isAnvilReworkEnabled(isClient);
        if (!removeGlowLichen && !removePhantoms && !removeSmithingTable) {
            return;
        }

        List<ItemStack> parentToRemove = null;
        for (ItemStack stack : event.getParentEntries()) {
            if (ContentRemovalHelper.isItemRemoved(stack.getItem(), removeGlowLichen, removePhantoms, removeSmithingTable)) {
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
            if (ContentRemovalHelper.isItemRemoved(stack.getItem(), removeGlowLichen, removePhantoms, removeSmithingTable)) {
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
        ContentRemovalHelper.scrubContainerMenu(event.getContainer(), player.getInventory());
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
        if (ContentRemovalHelper.isPhantomEntity(event.getEntity())
                && EncantationConfig.getLocalRemovePhantoms()) {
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
        if (event.getEntityType() == EntityType.PHANTOM && EncantationConfig.getLocalRemovePhantoms()) {
            event.setResult(MobSpawnEvent.SpawnPlacementCheck.Result.FAIL);
        }
    }

    private static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (ContentRemovalHelper.isPhantomEntity(event.getEntity())
                && EncantationConfig.getLocalRemovePhantoms()) {
            event.setSpawnCancelled(true);
        }
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        boolean isClient = event.getLevel().isClientSide();
        Player player = event.getEntity();
        if (ContentRemovalHelper.isItemRemoved(event.getItemStack(), isClient)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (!isClient) {
                player.setItemInHand(event.getHand(), ItemStack.EMPTY);
            }
            return;
        }
        if (!player.isSpectator()
                && event.getLevel().getBlockState(event.getPos()).is(Blocks.SMITHING_TABLE)
                && EncantationConfig.isAnvilReworkEnabled(isClient)) {
            boolean bypassBlock = player.isSecondaryUseActive()
                    && (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty());
            if (!bypassBlock) {
                event.setCanceled(true);
                event.setCancellationResult(isClient ? InteractionResult.SUCCESS : InteractionResult.CONSUME);
                if (!isClient) {
                    BlockState anvilState = Blocks.ANVIL.defaultBlockState()
                            .setValue(AnvilBlock.FACING, player.getDirection().getClockWise());
                    event.getLevel().setBlock(event.getPos(), anvilState, 3);
                    MenuProvider menuProvider = anvilState.getMenuProvider(event.getLevel(), event.getPos());
                    if (menuProvider != null) {
                        player.openMenu(menuProvider);
                    }
                    player.awardStat(Stats.INTERACT_WITH_ANVIL);
                }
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
        if (event.getState().is(Blocks.GLOW_LICHEN) && EncantationConfig.getLocalRemoveGlowLichen()) {
            event.setCanceled(true);
        }
    }
}
