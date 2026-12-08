package com.encantation.client;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DurabilityTooltipHelperTest {

    @Test
    void nonAdvancedTooltipAppendsVanillaDurabilityLineAtBottomForUndamagedAndDamagedItems() {
        List<Component> undamaged = new ArrayList<>(List.of(
                Component.literal("Diamond Pickaxe"),
                Component.literal("Unbreaking III"),
                Component.literal("When in Main Hand:")
        ));

        assertTrue(DurabilityTooltipHelper.addDurabilityTooltip(undamaged, 0, 1561, false, false, null));
        assertEquals(4, undamaged.size());
        assertDurabilityLine(undamaged.get(3), 1561, 1561);

        List<Component> damaged = new ArrayList<>(List.of(
                Component.literal("Diamond Pickaxe"),
                Component.translatable("tooltip.encantation.broken_item").withStyle(ChatFormatting.RED)
        ));

        assertTrue(DurabilityTooltipHelper.addDurabilityTooltip(damaged, 1560, 1561, true, false, null));
        assertEquals(3, damaged.size());
        assertDurabilityLine(damaged.get(2), 1, 1561);
    }

    @Test
    void advancedUndamagedItemInsertsDirectlyAboveDarkGrayItemIdAndComponentsLines() {
        List<Component> tooltip = new ArrayList<>(List.of(
                Component.literal("Diamond Pickaxe"),
                Component.literal("When in Main Hand:"),
                Component.literal("minecraft:diamond_pickaxe").withStyle(ChatFormatting.DARK_GRAY),
                Component.translatable("item.components", 8).withStyle(ChatFormatting.DARK_GRAY),
                Component.literal("Minecraft").withStyle(ChatFormatting.BLUE)
        ));

        assertTrue(DurabilityTooltipHelper.addDurabilityTooltip(
                tooltip, 0, 1561, false, true, "minecraft:diamond_pickaxe"
        ));
        assertEquals(6, tooltip.size());
        assertDurabilityLine(tooltip.get(2), 1561, 1561);
        assertEquals("minecraft:diamond_pickaxe", tooltip.get(3).getString());
        assertInstanceOf(TranslatableContents.class, tooltip.get(4).getContents());
        assertEquals("Minecraft", tooltip.get(5).getString());
    }

    @Test
    void advancedUndamagedItemFallsBackAboveComponentsLineWhenItemIdIsMissing() {
        List<Component> tooltip = new ArrayList<>(List.of(
                Component.literal("Custom Sword"),
                Component.translatable("item.components", 4).withStyle(ChatFormatting.DARK_GRAY)
        ));

        assertTrue(DurabilityTooltipHelper.addDurabilityTooltip(
                tooltip, 0, 250, false, true, "modid:custom_sword"
        ));
        assertEquals(3, tooltip.size());
        assertDurabilityLine(tooltip.get(1), 250, 250);
        assertEquals("item.components", ((TranslatableContents) tooltip.get(2).getContents()).getKey());
    }

    @Test
    void advancedPlacementNeverMatchesItemTitleRenamedToRegistryId() {
        List<Component> tooltip = new ArrayList<>(List.of(
                Component.literal("minecraft:diamond_sword").withStyle(ChatFormatting.DARK_GRAY),
                Component.literal("Sharpness V"),
                Component.literal("minecraft:diamond_sword").withStyle(ChatFormatting.DARK_GRAY),
                Component.translatable("item.components", 7).withStyle(ChatFormatting.DARK_GRAY)
        ));

        assertTrue(DurabilityTooltipHelper.addDurabilityTooltip(
                tooltip, 0, 1561, false, true, "minecraft:diamond_sword"
        ));
        assertEquals(5, tooltip.size());
        assertEquals("Sharpness V", tooltip.get(1).getString());
        assertDurabilityLine(tooltip.get(2), 1561, 1561);
    }

    @Test
    void deduplicatesWhenAdvancedAndDamagedOrWhenDurabilityLineAlreadyExists() {
        // Vanilla F3+H damaged item already includes item.durability
        List<Component> vanillaAdvanced = new ArrayList<>(List.of(
                Component.literal("Iron Pickaxe"),
                Component.translatable("item.durability", 100, 250),
                Component.literal("minecraft:iron_pickaxe").withStyle(ChatFormatting.DARK_GRAY)
        ));
        assertFalse(DurabilityTooltipHelper.addDurabilityTooltip(
                vanillaAdvanced, 150, 250, true, true, "minecraft:iron_pickaxe"
        ));
        assertEquals(3, vanillaAdvanced.size());

        // Another mod already added item.durability even with F3+H off
        List<Component> modAdded = new ArrayList<>(List.of(
                Component.literal("Iron Pickaxe"),
                Component.empty().append(Component.translatable("item.durability", 250, 250))
        ));
        assertFalse(DurabilityTooltipHelper.addDurabilityTooltip(
                modAdded, 0, 250, false, false, null
        ));
        assertEquals(2, modAdded.size());
    }

    @Test
    void skipsItemsWithNonPositiveMaxDamage() {
        List<Component> tooltip = new ArrayList<>(List.of(Component.literal("Weird Item")));
        assertFalse(DurabilityTooltipHelper.addDurabilityTooltip(tooltip, 0, 0, false, false, null));
        assertFalse(DurabilityTooltipHelper.addDurabilityTooltip(tooltip, 0, -10, false, true, "mod:item"));
        assertEquals(1, tooltip.size());
    }

    private static void assertDurabilityLine(Component component, int expectedRemaining, int expectedMax) {
        TranslatableContents contents = assertInstanceOf(TranslatableContents.class, component.getContents());
        assertEquals("item.durability", contents.getKey());
        assertArrayEquals(new Object[]{expectedRemaining, expectedMax}, contents.getArgs());
        assertEquals(Style.EMPTY, component.getStyle());
    }
}
