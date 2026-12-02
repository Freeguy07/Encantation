package com.encantation.mixin.compat;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies Blood Moon water tinting inside Sodium's off-thread {@code LevelColorCache}, which
 * calls {@link ColorResolver#getColor(Biome, double, double)} directly rather than routing through
 * {@code ClientLevel.calculateBlockTint}.
 */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.biome.LevelColorCache", remap = false)
public abstract class SodiumLevelColorCacheMixin {
    @WrapOperation(
            method = "updateColorBuffers(ILnet/minecraft/world/level/ColorResolver;Lnet/caffeinemc/mods/sodium/client/world/biome/LevelColorCache$Slice;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/ColorResolver;getColor(Lnet/minecraft/world/level/biome/Biome;DD)I"
            ),
            remap = false
    )
    private int encantation$tintWaterColorOnBloodMoon(
            ColorResolver resolver,
            Biome biome,
            double x,
            double z,
            Operation<Integer> original
    ) {
        int color = original.call(resolver, biome, x, z);
        if (resolver == BiomeColors.WATER_COLOR_RESOLVER) {
            Minecraft minecraft = Minecraft.getInstance();
            float waterTint = minecraft != null ? BloodMoonManager.getClientWaterTintFactor(minecraft.level) : 0.0F;
            if (waterTint > 0.0F) {
                return BloodMoonHelper.applyWaterColorTint(color, waterTint);
            }
        }
        return color;
    }
}
