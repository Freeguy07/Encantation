package com.encantation.mixin;

import com.encantation.beacon.BeaconRangeMath;
import com.encantation.config.EncantationConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import javax.annotation.Nullable;

/**
 * Replaces vanilla's linear beacon effect radius ({@code levels * 10 + 10}) with exponential
 * doubling per pyramid layer via {@link BeaconRangeMath}, leaving vertical build-height expansion,
 * effect duration, tier checks, and beam rendering untouched.
 */
@Mixin(BeaconBlockEntity.class)
public abstract class BeaconBlockEntityMixin {
    @ModifyVariable(method = "applyEffects", at = @At("STORE"), ordinal = 0)
    private static double encantation$scaleBeaconRange(
            double originalRange,
            Level level,
            BlockPos pos,
            int beaconLevel,
            @Nullable Holder<MobEffect> primaryEffect,
            @Nullable Holder<MobEffect> secondaryEffect
    ) {
        if (!EncantationConfig.getLocalExponentialBeaconRangeEnabled()) {
            return originalRange;
        }
        return BeaconRangeMath.calculateRange(beaconLevel, originalRange);
    }
}
