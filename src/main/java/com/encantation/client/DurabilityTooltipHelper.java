package com.encantation.client;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Always displays vanilla F3+H style item durability ({@code item.durability}) on damageable items
 * on the client, including undamaged items, while avoiding duplicates and preserving vanilla F3+H ordering.
 */
public final class DurabilityTooltipHelper {
    public static final String DURABILITY_TRANSLATION_KEY = "item.durability";
    public static final String COMPONENTS_TRANSLATION_KEY = "item.components";

    private static final TextColor DARK_GRAY_COLOR = TextColor.fromLegacyFormat(ChatFormatting.DARK_GRAY);

    private DurabilityTooltipHelper() {
    }

    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty() || !stack.isDamageableItem()) {
            return;
        }
        int maxDamage = stack.getMaxDamage();
        if (maxDamage <= 0) {
            return;
        }
        boolean isAdvanced = event.getFlags().isAdvanced();
        boolean isDamaged = stack.isDamaged();
        String itemId = isAdvanced ? BuiltInRegistries.ITEM.getKey(stack.getItem()).toString() : null;
        addDurabilityTooltip(event.getToolTip(), stack.getDamageValue(), maxDamage, isDamaged, isAdvanced, itemId);
    }

    /**
     * Inserts or appends the vanilla {@code item.durability} line into {@code tooltip} when eligible
     * and not already present.
     *
     * @return {@code true} if a durability line was added, {@code false} if skipped
     */
    public static boolean addDurabilityTooltip(
            List<Component> tooltip,
            int damageValue,
            int maxDamage,
            boolean isDamaged,
            boolean isAdvanced,
            @Nullable String itemId
    ) {
        if (tooltip == null || maxDamage <= 0) {
            return false;
        }
        // Vanilla already inserts item.durability when F3+H is active on a damaged item.
        if (isAdvanced && isDamaged) {
            return false;
        }
        if (containsDurabilityLine(tooltip)) {
            return false;
        }

        int remaining = maxDamage - damageValue;
        Component durabilityLine = createDurabilityLine(remaining, maxDamage);
        if (isAdvanced) {
            int insertionIndex = findAdvancedInsertionIndex(tooltip, itemId);
            tooltip.add(insertionIndex, durabilityLine);
        } else {
            tooltip.add(durabilityLine);
        }
        return true;
    }

    public static Component createDurabilityLine(int remaining, int maxDamage) {
        return Component.translatable(DURABILITY_TRANSLATION_KEY, remaining, maxDamage);
    }

    public static boolean containsDurabilityLine(List<Component> tooltip) {
        for (Component line : tooltip) {
            if (containsTranslationKey(line, DURABILITY_TRANSLATION_KEY)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Finds the index right above vanilla's F3+H advanced footer (the dark-gray item registry ID
     * and optional {@code item.components} line), never matching index {@code 0} (the item title).
     */
    public static int findAdvancedInsertionIndex(List<Component> tooltip, @Nullable String itemId) {
        int fallbackPlainIdIndex = -1;
        int componentsIndex = -1;

        for (int i = tooltip.size() - 1; i >= 1; i--) {
            Component line = tooltip.get(i);
            if (line == null) {
                continue;
            }
            if (itemId != null && matchesItemIdLine(line, itemId)) {
                if (DARK_GRAY_COLOR != null && DARK_GRAY_COLOR.equals(line.getStyle().getColor())) {
                    return i;
                }
                if (fallbackPlainIdIndex < 0) {
                    fallbackPlainIdIndex = i;
                }
            } else if (componentsIndex < 0 && isComponentsLine(line)) {
                componentsIndex = i;
            }
        }

        if (fallbackPlainIdIndex >= 0) {
            return fallbackPlainIdIndex;
        }
        if (componentsIndex >= 0) {
            return componentsIndex;
        }
        return tooltip.size();
    }

    private static boolean matchesItemIdLine(Component component, String itemId) {
        ComponentContents contents = component.getContents();
        if (contents instanceof PlainTextContents plain && itemId.equals(plain.text())) {
            return component.getSiblings().isEmpty();
        }
        return false;
    }

    private static boolean isComponentsLine(Component component) {
        return component.getContents() instanceof TranslatableContents translatable
                && COMPONENTS_TRANSLATION_KEY.equals(translatable.getKey());
    }

    private static boolean containsTranslationKey(@Nullable Component component, String key) {
        if (component == null) {
            return false;
        }
        if (component.getContents() instanceof TranslatableContents translatable
                && key.equals(translatable.getKey())) {
            return true;
        }
        for (Component sibling : component.getSiblings()) {
            if (containsTranslationKey(sibling, key)) {
                return true;
            }
        }
        return false;
    }
}
