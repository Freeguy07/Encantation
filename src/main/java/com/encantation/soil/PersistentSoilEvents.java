package com.encantation.soil;

import com.encantation.config.EncantationConfig;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Event handlers for Persistent Soil:
 * <ul>
 *     <li>Cancels farmland trampling for players and mobs.</li>
 *     <li>Allows right-clicking empty farmland with any shovel supporting {@link ItemAbilities#SHOVEL_FLATTEN}
 *     to revert it cleanly to dirt.</li>
 * </ul>
 */
public final class PersistentSoilEvents {
    private PersistentSoilEvents() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PersistentSoilEvents::onFarmlandTrample);
        NeoForge.EVENT_BUS.addListener(PersistentSoilEvents::onBlockToolModification);
    }

    private static void onFarmlandTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (!EncantationConfig.getLocalPersistentSoilEnabled()) {
            return;
        }
        // FarmBlock#fallOn passes Blocks.DIRT as event.getState(); inspect the actual block in the level.
        if (event.getLevel().getBlockState(event.getPos()).is(Blocks.FARMLAND)) {
            event.setCanceled(true);
        }
    }

    private static void onBlockToolModification(BlockEvent.BlockToolModificationEvent event) {
        if (!EncantationConfig.isPersistentSoilEnabled(event.getContext().getLevel().isClientSide())) {
            return;
        }
        if (event.getItemAbility() != ItemAbilities.SHOVEL_FLATTEN) {
            return;
        }
        if (!event.getState().is(Blocks.FARMLAND)) {
            return;
        }
        if (!event.getHeldItemStack().canPerformAction(ItemAbilities.SHOVEL_FLATTEN)) {
            return;
        }
        if (!event.getLevel().getBlockState(event.getPos().above()).isAir()) {
            return;
        }
        event.setFinalState(Blocks.DIRT.defaultBlockState());
    }
}
