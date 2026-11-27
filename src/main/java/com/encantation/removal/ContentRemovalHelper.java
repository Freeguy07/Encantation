package com.encantation.removal;

import com.encantation.config.EncantationConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;

/**
 * Pure decision predicates and inventory/container scrubbing helpers for Encantation's
 * Glow Lichen and Phantom removal toggles.
 */
public final class ContentRemovalHelper {
    public static final ResourceLocation GLOW_LICHEN_ID = ResourceLocation.withDefaultNamespace("glow_lichen");
    public static final ResourceLocation PHANTOM_ID = ResourceLocation.withDefaultNamespace("phantom");
    public static final ResourceLocation PHANTOM_SPAWN_EGG_ID = ResourceLocation.withDefaultNamespace("phantom_spawn_egg");

    private ContentRemovalHelper() {
    }

    /**
     * Pure ID-based item removal predicate (safe to call in unit tests without Minecraft bootstrap).
     */
    public static boolean isItemIdRemoved(
            @Nullable ResourceLocation itemId,
            boolean removeGlowLichen,
            boolean removePhantoms
    ) {
        if (itemId == null) {
            return false;
        }
        if (removeGlowLichen && GLOW_LICHEN_ID.equals(itemId)) {
            return true;
        }
        return removePhantoms && PHANTOM_SPAWN_EGG_ID.equals(itemId);
    }

    /**
     * Pure ID-based entity removal predicate (safe to call in unit tests without Minecraft bootstrap).
     */
    public static boolean isEntityIdRemoved(@Nullable ResourceLocation entityId, boolean removePhantoms) {
        return removePhantoms && PHANTOM_ID.equals(entityId);
    }

    /**
     * Pure ID-based worldgen/block predicate for Glow Lichen.
     */
    public static boolean isGlowLichenBlockId(@Nullable ResourceLocation blockId, boolean removeGlowLichen) {
        return removeGlowLichen && GLOW_LICHEN_ID.equals(blockId);
    }

    public static boolean isItemRemoved(@Nullable Item item, boolean removeGlowLichen, boolean removePhantoms) {
        if (item == null) {
            return false;
        }
        if (removeGlowLichen && item == Items.GLOW_LICHEN) {
            return true;
        }
        return removePhantoms && item == Items.PHANTOM_SPAWN_EGG;
    }

    public static boolean isItemRemoved(@Nullable ItemStack stack, boolean isClientSide) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return isItemRemoved(
                stack.getItem(),
                EncantationConfig.isRemoveGlowLichenEnabled(isClientSide),
                EncantationConfig.isRemovePhantomsEnabled(isClientSide)
        );
    }

    public static boolean isPhantomEntity(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        return entity.getType() == EntityType.PHANTOM || entity instanceof Phantom;
    }

    public static int scrubPlayerInventory(Player player) {
        if (player == null || player.level().isClientSide()) {
            return 0;
        }
        boolean removeGlowLichen = EncantationConfig.getLocalRemoveGlowLichen();
        boolean removePhantoms = EncantationConfig.getLocalRemovePhantoms();
        if (!removeGlowLichen && !removePhantoms) {
            return 0;
        }

        Inventory inventory = player.getInventory();
        int removed = scrubContainer(inventory, removeGlowLichen, removePhantoms);

        AbstractContainerMenu menu = player.containerMenu;
        if (menu != null) {
            ItemStack carried = menu.getCarried();
            if (!carried.isEmpty() && isItemRemoved(carried.getItem(), removeGlowLichen, removePhantoms)) {
                menu.setCarried(ItemStack.EMPTY);
                removed++;
            }
        }

        if (removed > 0) {
            inventory.setChanged();
            player.inventoryMenu.broadcastChanges();
            if (menu != null && menu != player.inventoryMenu) {
                menu.broadcastChanges();
            }
        }
        return removed;
    }

    public static int scrubEnderChest(Player player) {
        if (player == null || player.level().isClientSide()) {
            return 0;
        }
        boolean removeGlowLichen = EncantationConfig.getLocalRemoveGlowLichen();
        boolean removePhantoms = EncantationConfig.getLocalRemovePhantoms();
        if (!removeGlowLichen && !removePhantoms) {
            return 0;
        }
        return scrubContainer(player.getEnderChestInventory(), removeGlowLichen, removePhantoms);
    }

    public static int scrubContainerMenu(@Nullable AbstractContainerMenu menu) {
        if (menu == null) {
            return 0;
        }
        boolean removeGlowLichen = EncantationConfig.getLocalRemoveGlowLichen();
        boolean removePhantoms = EncantationConfig.getLocalRemovePhantoms();
        if (!removeGlowLichen && !removePhantoms) {
            return 0;
        }

        int removed = 0;
        for (Slot slot : menu.slots) {
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty() && isItemRemoved(stack.getItem(), removeGlowLichen, removePhantoms)) {
                slot.set(ItemStack.EMPTY);
                removed++;
            }
        }
        ItemStack carried = menu.getCarried();
        if (!carried.isEmpty() && isItemRemoved(carried.getItem(), removeGlowLichen, removePhantoms)) {
            menu.setCarried(ItemStack.EMPTY);
            removed++;
        }
        if (removed > 0) {
            menu.broadcastChanges();
        }
        return removed;
    }

    private static int scrubContainer(Container container, boolean removeGlowLichen, boolean removePhantoms) {
        int removed = 0;
        int size = container.getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty() && isItemRemoved(stack.getItem(), removeGlowLichen, removePhantoms)) {
                container.setItem(i, ItemStack.EMPTY);
                removed++;
            }
        }
        if (removed > 0) {
            container.setChanged();
        }
        return removed;
    }
}
