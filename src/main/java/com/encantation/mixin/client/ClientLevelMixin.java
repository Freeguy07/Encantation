package com.encantation.mixin.client;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.client.render.BloodMoonWaterTintCache;
import com.encantation.client.render.MoonPhaseLightHelper;
import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import net.minecraft.client.color.block.BlockTintCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin implements BloodMoonWaterTintCache {
    @Shadow
    @Final
    private Object2ObjectArrayMap<ColorResolver, BlockTintCache> tintCaches;

    @Override
    public void encantation$invalidateWaterTintCache() {
        BlockTintCache waterCache = this.tintCaches.get(BiomeColors.WATER_COLOR_RESOLVER);
        if (waterCache != null) {
            waterCache.invalidateAll();
        }
    }

    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void encantation$tintSkyColorOnBloodMoon(Vec3 pos, float partialTick, CallbackInfoReturnable<Vec3> cir) {
        ClientLevel self = (ClientLevel) (Object) this;
        float intensity = BloodMoonManager.getClientIntensity(self, partialTick);
        if (intensity > 0.0F) {
            cir.setReturnValue(BloodMoonHelper.applySkyColorTint(cir.getReturnValue(), intensity));
        }
    }

    @Inject(method = "getCloudColor", at = @At("RETURN"), cancellable = true)
    private void encantation$tintCloudColorOnBloodMoon(float partialTick, CallbackInfoReturnable<Vec3> cir) {
        ClientLevel self = (ClientLevel) (Object) this;
        Vec3 color = cir.getReturnValue();
        boolean modified = false;

        float intensity = BloodMoonManager.getClientIntensity(self, partialTick);
        float nightScale = MoonPhaseLightHelper.getClientNightScale(self, partialTick, intensity);
        if (nightScale < 1.0F) {
            color = color.scale(nightScale);
            modified = true;
        }

        if (intensity > 0.0F) {
            color = BloodMoonHelper.applyCloudColorTint(color, intensity);
            modified = true;
        }

        if (modified) {
            cir.setReturnValue(color);
        }
    }

    @Inject(method = "calculateBlockTint", at = @At("RETURN"), cancellable = true)
    private void encantation$tintWaterColorOnBloodMoon(
            BlockPos blockPos,
            ColorResolver colorResolver,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (colorResolver != BiomeColors.WATER_COLOR_RESOLVER) {
            return;
        }
        ClientLevel self = (ClientLevel) (Object) this;
        float waterTint = BloodMoonManager.getClientWaterTintFactor(self);
        if (waterTint > 0.0F) {
            cir.setReturnValue(BloodMoonHelper.applyWaterColorTint(cir.getReturnValueI(), waterTint));
        }
    }
}
