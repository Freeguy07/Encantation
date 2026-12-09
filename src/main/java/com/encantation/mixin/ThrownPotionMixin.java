package com.encantation.mixin;

import com.encantation.wetness.EffectlessPotionHelper;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies wetness and farmland hydration for effectless splash potions, and spawns an effectless
 * water {@link net.minecraft.world.entity.AreaEffectCloud} for effectless lingering potions.
 */
@Mixin(ThrownPotion.class)
public abstract class ThrownPotionMixin {
    @Shadow
    private boolean isLingering() {
        throw new AssertionError();
    }

    @Inject(
            method = "onHit",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/projectile/ThrownPotion;discard()V"
            )
    )
    private void encantation$handleEffectlessPotionHit(HitResult result, CallbackInfo ci) {
        ThrownPotion self = (ThrownPotion) (Object) this;
        if (!(self.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        PotionContents potionContents = self.getItem().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!EffectlessPotionHelper.isEffectless(potionContents)) {
            return;
        }
        if (this.isLingering()) {
            EffectlessPotionHelper.spawnWaterCloud(serverLevel, self, potionContents);
        } else {
            EffectlessPotionHelper.applySplashEffect(serverLevel, self, result);
        }
    }
}
