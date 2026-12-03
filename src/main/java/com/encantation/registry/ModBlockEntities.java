package com.encantation.registry;

import com.encantation.Encantation;
import com.encantation.rail.SplineRailAnchorBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Encantation.MODID);

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SplineRailAnchorBlockEntity>> SPLINE_RAIL_ANCHOR_BE =
            BLOCK_ENTITY_TYPES.register(
                    "spline_rail_anchor",
                    () -> BlockEntityType.Builder.of(
                            SplineRailAnchorBlockEntity::new,
                            ModBlocks.SPLINE_RAIL_ANCHOR.get()
                    ).build(null)
            );

    private ModBlockEntities() {
    }
}
