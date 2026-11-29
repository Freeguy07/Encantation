package com.encantation.removal;

import com.encantation.config.EncantationConfig;
import net.minecraft.core.NonNullList;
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
 * Decision predicates and inventory/container scrubbing helpers for Encantation's
 * Glow Lichen, Phantom, and Smithing Table ({@code rework_anvil}) removal toggles.
 */
public final class ContentRemovalHelper {
    private ContentRemovalHelper() {
    }

    public static boolean isItemRemoved(@Nullable Item item, boolean removeGlowLichen, boolean removePhantoms) {
        return isItemRemoved(item, removeGlowLichen, removePhantoms, false);
    }

    public static boolean isItemRemoved(
            @Nullable Item item,
            boolean removeGlowLichen,
            boolean removePhantoms,
            boolean removeSmithingTable
    ) {
        if (item == null) {
            return false;
        }
        if (item == Items.GLOW_LICHEN) {
            return removeGlowLichen;
        }
        if (item == Items.PHANTOM_SPAWN_EGG) {
            return removePhantoms;
        }
        if (item == Items.SMITHING_TABLE) {
            return removeSmithingTable;
        }
        return false;
    }

    public static boolean isItemRemoved(@Nullable ItemStack stack, boolean isClientSide) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item == Items.GLOW_LICHEN) {
            return EncantationConfig.isRemoveGlowLichenEnabled(isClientSide);
        }
        if (item == Items.PHANTOM_SPAWN_EGG) {
            return EncantationConfig.isRemovePhantomsEnabled(isClientSide);
        }
        if (item == Items.SMITHING_TABLE) {
            return EncantationConfig.isAnvilReworkEnabled(isClientSide);
        }
        return false;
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
        boolean removeSmithingTable = EncantationConfig.getLocalAnvilReworkEnabled();
        if (!removeGlowLichen && !removePhantoms && !removeSmithingTable) {
            return 0;
        }

        Inventory inventory = player.getInventory();
        int removed = scrubItemList(inventory.items, removeGlowLichen, removePhantoms, removeSmithingTable)
                + scrubItemList(inventory.armor, removeGlowLichen, removePhantoms, removeSmithingTable)
                + scrubItemList(inventory.offhand, removeGlowLichen, removePhantoms, removeSmithingTable);

        AbstractContainerMenu menu = player.containerMenu;
        if (menu != null) {
            ItemStack carried = menu.getCarried();
            if (!carried.isEmpty() && isItemRemoved(carried.getItem(), removeGlowLichen, removePhantoms, removeSmithingTable)) {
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
        boolean removeSmithingTable = EncantationConfig.getLocalAnvilReworkEnabled();
        if (!removeGlowLichen && !removePhantoms && !removeSmithingTable) {
            return 0;
        }
        return scrubContainer(player.getEnderChestInventory(), removeGlowLichen, removePhantoms, removeSmithingTable);
    }

    public static int scrubContainerMenu(@Nullable AbstractContainerMenu menu) {
        return scrubContainerMenu(menu, null);
    }

    public static int scrubContainerMenu(@Nullable AbstractContainerMenu menu, @Nullable Container skipContainer) {
        if (menu == null) {
            return 0;
        }
        boolean removeGlowLichen = EncantationConfig.getLocalRemoveGlowLichen();
        boolean removePhantoms = EncantationConfig.getLocalRemovePhantoms();
        boolean removeSmithingTable = EncantationConfig.getLocalAnvilReworkEnabled();
        if (!removeGlowLichen && !removePhantoms && !removeSmithingTable) {
            return 0;
        }

        int removed = 0;
        for (int i = 0, n = menu.slots.size(); i < n; i++) {
            Slot slot = menu.slots.get(i);
            if (skipContainer != null && slot.container == skipContainer) {
                continue;
            }
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty() && isItemRemoved(stack.getItem(), removeGlowLichen, removePhantoms, removeSmithingTable)) {
                slot.set(ItemStack.EMPTY);
                removed++;
            }
        }
        ItemStack carried = menu.getCarried();
        if (!carried.isEmpty() && isItemRemoved(carried.getItem(), removeGlowLichen, removePhantoms, removeSmithingTable)) {
            menu.setCarried(ItemStack.EMPTY);
            removed++;
        }
        if (removed > 0) {
            menu.broadcastChanges();
        }
        return removed;
    }

    private static int scrubItemList(
            NonNullList<ItemStack> list,
            boolean removeGlowLichen,
            boolean removePhantoms,
            boolean removeSmithingTable
    ) {
        int removed = 0;
        for (int i = 0, size = list.size(); i < size; i++) {
            ItemStack stack = list.get(i);
            if (!stack.isEmpty() && isItemRemoved(stack.getItem(), removeGlowLichen, removePhantoms, removeSmithingTable)) {
                list.set(i, ItemStack.EMPTY);
                removed++;
            }
        }
        return removed;
    }

    private static int scrubContainer(
            Container container,
            boolean removeGlowLichen,
            boolean removePhantoms,
            boolean removeSmithingTable
    ) {
        int removed = 0;
        int size = container.getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty() && isItemRemoved(stack.getItem(), removeGlowLichen, removePhantoms, removeSmithingTable)) {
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
