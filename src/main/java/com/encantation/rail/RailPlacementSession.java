package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Transient per-player spline placement selection state (server-side map + client mirror).
 * Storing the active start rail transiently avoids mutating vanilla rail {@code ItemStack} NBT,
 * keeping vanilla rails 100% stackable and clean.
 */
public final class RailPlacementSession {
    public record Selection(ResourceKey<Level> dimension, BlockPos startPos, RailPose startPose) {
    }

    private static final Map<UUID, Selection> SERVER_SELECTIONS = new ConcurrentHashMap<>();
    private static volatile Selection clientSelection;

    private RailPlacementSession() {
    }

    public static void setServerSelection(Player player, Selection selection) {
        SERVER_SELECTIONS.put(player.getUUID(), selection);
    }

    @Nullable
    public static Selection getServerSelection(Player player) {
        Selection selection = SERVER_SELECTIONS.get(player.getUUID());
        if (selection != null && !selection.dimension().equals(player.level().dimension())) {
            SERVER_SELECTIONS.remove(player.getUUID());
            return null;
        }
        return selection;
    }

    public static void clearServerSelection(UUID playerId) {
        SERVER_SELECTIONS.remove(playerId);
    }

    public static void clearAllServerSelections() {
        SERVER_SELECTIONS.clear();
    }

    public static void setClientSelection(@Nullable Selection selection) {
        clientSelection = selection;
    }

    @Nullable
    public static Selection getClientSelection(@Nullable Level level) {
        Selection selection = clientSelection;
        if (selection != null && level != null && !selection.dimension().equals(level.dimension())) {
            return null;
        }
        return selection;
    }

    public static void clearClientSelection() {
        clientSelection = null;
    }
}
