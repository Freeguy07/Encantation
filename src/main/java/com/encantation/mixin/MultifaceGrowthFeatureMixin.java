package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.MultifaceGrowthFeature;
import net.minecraft.world.level.levelgen.feature.configurations.MultifaceGrowthConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultifaceGrowthFeature.class)
public abstract class MultifaceGrowthFeatureMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void encantation$blockGlowLichenWorldgen(
            FeaturePlaceContext<MultifaceGrowthConfiguration> context,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (EncantationConfig.getLocalRemoveGlowLichen()
                && context.config().placeBlock == Blocks.GLOW_LICHEN) {
            cir.setReturnValue(false);
        }
    }
}
