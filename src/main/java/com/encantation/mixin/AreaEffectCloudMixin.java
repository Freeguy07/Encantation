package com.encantation.mixin;

import com.encantation.wetness.EffectlessPotionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Ticks effectless water {@link AreaEffectCloud} entities on the vanilla 5-tick cadence so they
 * apply wetness with standard lingering cloud victim cooldown and shrink rules, and hydrate
 * farmland within their current radius.
 */
@Mixin(AreaEffectCloud.class)
public abstract class AreaEffectCloudMixin {
    @Shadow
    private PotionContents potionContents;

    @Shadow
    @Final
    private Map<Entity, Integer> victims;

    @Shadow
    private int reapplicationDelay;

    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;clear()V"
            ),
            cancellable = true
    )
    private void encantation$tickEffectlessWaterCloud(CallbackInfo ci) {
        AreaEffectCloud self = (AreaEffectCloud) (Object) this;
        if (!(self.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!EffectlessPotionHelper.isEffectlessWaterCloud(self, this.potionContents)) {
            return;
        }
        EffectlessPotionHelper.tickWaterCloud(serverLevel, self, this.victims, this.reapplicationDelay);
        ci.cancel();
    }
}
