package com.encantation.anvil;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import com.encantation.mixin.PoiStateSetAccessor;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.GameData;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rebinds {@link PoiTypes#TOOLSMITH} (used by {@link net.minecraft.world.entity.npc.VillagerProfession#TOOLSMITH}
 * and {@code #minecraft:acquirable_job_site}) from {@link Blocks#SMITHING_TABLE} to all Anvil variants
 * ({@link Blocks#ANVIL}, {@link Blocks#CHIPPED_ANVIL}, {@link Blocks#DAMAGED_ANVIL}) when the Anvil Rework
 * is enabled, so Toolsmith villagers claim Anvils and keep their job even if an Anvil chips from use.
 */
public final class ToolsmithPoiHelper {
    private static final List<Block> ANVIL_BLOCKS = List.of(
            Blocks.ANVIL,
            Blocks.CHIPPED_ANVIL,
            Blocks.DAMAGED_ANVIL
    );

    private ToolsmithPoiHelper() {
    }

    public static synchronized void syncToolsmithPoi() {
        try {
            Holder.Reference<PoiType> toolsmithHolder = BuiltInRegistries.POINT_OF_INTEREST_TYPE
                    .getHolder(PoiTypes.TOOLSMITH)
                    .orElse(null);
            if (toolsmithHolder == null || !toolsmithHolder.isBound()) {
                return;
            }
            Set<BlockState> matchingStates = toolsmithHolder.value().matchingStates();
            if (!(matchingStates instanceof PoiStateSetAccessor accessor)) {
                return;
            }

            Set<BlockState> backingSet = accessor.encantation$getBackingSet();
            Map<BlockState, Holder<PoiType>> typeByState = GameData.getBlockStatePointOfInterestTypeMap();
            boolean reworkEnabled = EncantationConfig.getLocalAnvilReworkEnabled();

            List<BlockState> anvilStates = collectStates(ANVIL_BLOCKS);
            List<BlockState> smithingStates = collectStates(List.of(Blocks.SMITHING_TABLE));

            if (reworkEnabled) {
                for (BlockState state : smithingStates) {
                    backingSet.remove(state);
                    typeByState.remove(state, toolsmithHolder);
                }
                for (BlockState state : anvilStates) {
                    backingSet.add(state);
                    typeByState.put(state, toolsmithHolder);
                }
            } else {
                for (BlockState state : anvilStates) {
                    backingSet.remove(state);
                    typeByState.remove(state, toolsmithHolder);
                }
                for (BlockState state : smithingStates) {
                    backingSet.add(state);
                    typeByState.put(state, toolsmithHolder);
                }
            }
        } catch (Throwable ex) {
            Encantation.LOGGER.warn("Failed to synchronize Toolsmith POI states for Anvil Rework.", ex);
        }
    }

    private static List<BlockState> collectStates(List<Block> blocks) {
        List<BlockState> states = new ArrayList<>();
        for (Block block : blocks) {
            states.addAll(block.getStateDefinition().getPossibleStates());
        }
        return states;
    }
}
