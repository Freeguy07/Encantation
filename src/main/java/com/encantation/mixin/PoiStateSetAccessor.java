package com.encantation.mixin;

import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.world.poi.PoiStateSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Set;

/**
 * Exposes {@link PoiStateSet}'s mutable backing set so {@link com.encantation.anvil.ToolsmithPoiHelper}
 * can cleanly rebind {@link net.minecraft.world.entity.ai.village.poi.PoiTypes#TOOLSMITH}
 * between Smithing Tables and Anvils according to config.
 */
@Mixin(PoiStateSet.class)
public interface PoiStateSetAccessor {
    @Accessor("backingSet")
    Set<BlockState> encantation$getBackingSet();
}
