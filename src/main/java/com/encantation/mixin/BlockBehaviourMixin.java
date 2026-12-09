package com.encantation.mixin;

import com.encantation.soil.PersistentSoilHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Removes tracked persistent hydration entries whenever a {@link Blocks#FARMLAND} block is
 * broken, turned to dirt, flattened by a shovel, or otherwise replaced by another block.
 */
@Mixin(BlockBehaviour.class)
public abstract class BlockBehaviourMixin {
    @Inject(method = "onRemove", at = @At("HEAD"))
    private void encantation$clearFarmlandHydrationOnRemove(
            BlockState state,
            Level level,
            BlockPos pos,
            BlockState newState,
            boolean movedByPiston,
            CallbackInfo ci
    ) {
        if (!level.isClientSide && state.is(Blocks.FARMLAND) && !state.is(newState.getBlock())) {
            PersistentSoilHelper.clearHydration(level, pos);
        }
    }
}
