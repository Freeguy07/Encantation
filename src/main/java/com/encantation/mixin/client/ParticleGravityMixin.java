package com.encantation.mixin.client;

import com.encantation.config.EncantationConfig;
import com.encantation.gravity.EndGravityMath;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Scales downward particle gravity in The End so block-breaking dust, landing debris,
 * and breaking item crumbs drift down smoothly in lunar gravity while rising particles
 * (negative gravity) remain unaffected.
 */
@Mixin(Particle.class)
public abstract class ParticleGravityMixin {
    @Shadow
    @Final
    protected ClientLevel level;

    @ModifyExpressionValue(
            method = "tick",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/particle/Particle;gravity:F")
    )
    private float encantation$scaleEndParticleGravity(float originalGravity) {
        if (originalGravity <= 0.0F || !EndGravityMath.isEndDimension(this.level)) {
            return originalGravity;
        }
        double multiplier = EncantationConfig.getEffectiveEndGravityMultiplier(true);
        if (multiplier < EndGravityMath.MAX_GRAVITY_MULTIPLIER - 1.0E-6D) {
            return (float) (originalGravity * multiplier);
        }
        return originalGravity;
    }
}
