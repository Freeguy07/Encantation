package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.gravity.EndGravityMath;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Scales gravity for all non-living entities (projectiles such as arrows and Ender Pearls,
 * dropped items, falling blocks, primed TNT, XP orbs, boats, minecarts) in The End.
 *
 * <p>{@link LivingEntity} instances receive reduced gravity via {@code Attributes.GRAVITY}
 * transient modifiers in {@link com.encantation.gravity.EndGravityEvents} and are skipped here
 * to avoid double-scaling.
 */
@Mixin(Entity.class)
public abstract class EntityGravityMixin {
    @Shadow
    public abstract Level level();

    @ModifyReturnValue(method = "getGravity", at = @At("RETURN"))
    private double encantation$scaleEndNonLivingGravity(double baseGravity) {
        if (baseGravity == 0.0D || (Object) this instanceof LivingEntity) {
            return baseGravity;
        }
        Level level = this.level();
        if (!EndGravityMath.isEndDimension(level)) {
            return baseGravity;
        }
        double multiplier = EncantationConfig.getEffectiveEndGravityMultiplier(level.isClientSide());
        if (multiplier < EndGravityMath.MAX_GRAVITY_MULTIPLIER - 1.0E-6D) {
            return baseGravity * multiplier;
        }
        return baseGravity;
    }
}
