package com.encantation.sign;

import com.encantation.config.EncantationConfig;
import com.encantation.registry.ModAttachments;
import net.minecraft.server.network.FilteredText;
import net.minecraft.stats.Stats;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;

import javax.annotation.Nullable;
import java.util.List;

public final class SignCoalHelper {
    private SignCoalHelper() {
    }

    public static boolean shouldRequireCoal(Player player) {
        return EncantationConfig.isRequireCoalToEditSignsEnabled(player.level().isClientSide())
                && !player.hasInfiniteMaterials();
    }

    public static boolean isCoalItem(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ItemTags.COALS);
    }

    public static void recordPendingEdit(
            Player player,
            SignBlockEntity sign,
            boolean frontText,
            InteractionHand hand
    ) {
        ModAttachments.PendingSignEdit pending = player.getData(ModAttachments.PENDING_SIGN_EDIT);
        pending.dimension = player.level().dimension();
        pending.pos = sign.getBlockPos().immutable();
        pending.frontText = frontText;
        pending.hand = hand;
    }

    /**
     * Validates and handles coal consumption when a player finishes editing a sign.
     *
     * @return {@code true} if the text update should proceed, or {@code false} if the player
     * attempted to modify text without holding coal.
     */
    public static boolean handleSignTextUpdate(
            SignBlockEntity sign,
            Player player,
            boolean isFrontText,
            List<FilteredText> filteredText
    ) {
        ModAttachments.PendingSignEdit pending = player.getData(ModAttachments.PENDING_SIGN_EDIT);
        InteractionHand preferredHand = matchesPendingEdit(pending, sign, player, isFrontText)
                ? pending.hand
                : null;
        pending.clear();

        SignText oldText = sign.getText(isFrontText);
        boolean filterEnabled = player.isTextFilteringEnabled();
        boolean anyChanged = false;
        boolean wroteNonBlankText = false;

        int lineCount = Math.min(SignText.LINES, filteredText.size());
        for (int i = 0; i < lineCount; i++) {
            String oldLine = oldText.getMessage(i, filterEnabled).getString();
            FilteredText incoming = filteredText.get(i);
            String newLine = filterEnabled ? incoming.filteredOrEmpty() : incoming.raw();
            if (!newLine.equals(oldLine)) {
                anyChanged = true;
                if (!newLine.isBlank()) {
                    wroteNonBlankText = true;
                }
            }
        }

        if (!anyChanged) {
            return true;
        }

        InteractionHand coalHand = findCoalHand(player, preferredHand);
        if (coalHand == null) {
            return false;
        }

        if (wroteNonBlankText && EncantationConfig.getLocalConsumeCoalOnSignEditEnabled()) {
            ItemStack coalStack = player.getItemInHand(coalHand);
            Item coalItem = coalStack.getItem();
            coalStack.consume(1, player);
            player.awardStat(Stats.ITEM_USED.get(coalItem));
        }

        return true;
    }

    private static boolean matchesPendingEdit(
            ModAttachments.PendingSignEdit pending,
            SignBlockEntity sign,
            Player player,
            boolean isFrontText
    ) {
        return pending.hand != null
                && pending.dimension == player.level().dimension()
                && pending.frontText == isFrontText
                && sign.getBlockPos().equals(pending.pos);
    }

    @Nullable
    public static InteractionHand findCoalHand(Player player, @Nullable InteractionHand preferredHand) {
        if (preferredHand != null && isCoalItem(player.getItemInHand(preferredHand))) {
            return preferredHand;
        }
        if (isCoalItem(player.getMainHandItem())) {
            return InteractionHand.MAIN_HAND;
        }
        if (isCoalItem(player.getOffhandItem())) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }
}
