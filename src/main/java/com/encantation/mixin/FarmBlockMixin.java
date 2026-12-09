package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.soil.PersistentSoilHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps hydrated {@link Blocks#FARMLAND} at maximum moisture for
 * {@link PersistentSoilHelper#HYDRATION_DURATION_TICKS} ticks via a chunk-level attachment, and
 * optionally restricts water hydration to immediately adjacent blocks ({@code 3x2x3}).
 */
@Mixin(FarmBlock.class)
public abstract class FarmBlockMixin {
    @Shadow
    private static boolean isNearWater(LevelReader level, BlockPos pos) {
        throw new AssertionError();
    }

    @Inject(method = "isNearWater", at = @At("HEAD"), cancellable = true)
    private static void encantation$limitWaterHydrationRadius(
            LevelReader level,
            BlockPos pos,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!EncantationConfig.getLocalAdjacentWaterHydrationOnlyEnabled()) {
            return;
        }
        cir.setReturnValue(PersistentSoilHelper.isNearAdjacentWater(level, pos));
    }

    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void encantation$handlePersistentHydration(
            BlockState state,
            ServerLevel level,
            BlockPos pos,
            RandomSource random,
            CallbackInfo ci
    ) {
        if (!EncantationConfig.getLocalPersistentSoilEnabled() || !state.is(Blocks.FARMLAND)) {
            return;
        }
        boolean nearWaterOrRain = isNearWater(level, pos) || level.isRainingAt(pos.above());
        if (PersistentSoilHelper.handleRandomTick(state, level, pos, nearWaterOrRain)) {
            ci.cancel();
        }
    }
}
