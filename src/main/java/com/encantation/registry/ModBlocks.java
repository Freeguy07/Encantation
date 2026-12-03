package com.encantation.registry;

import com.encantation.Encantation;
import com.encantation.rail.SplineRailAnchorBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Encantation.MODID);

    public static final DeferredBlock<SplineRailAnchorBlock> SPLINE_RAIL_ANCHOR = BLOCKS.register(
            "spline_rail_anchor",
            () -> new SplineRailAnchorBlock(
                    BlockBehaviour.Properties.of()
                            .noCollission()
                            .strength(0.7F)
                            .sound(SoundType.METAL)
                            .noOcclusion()
            )
    );

    private ModBlocks() {
    }
}
