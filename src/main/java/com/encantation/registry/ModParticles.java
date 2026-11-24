package com.encantation.registry;

import com.encantation.Encantation;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, Encantation.MODID);

    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> WET_DROPLET_FALL =
            PARTICLE_TYPES.register("wet_droplet_fall", () -> new SimpleParticleType(false));

    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> WET_DROPLET_LAND =
            PARTICLE_TYPES.register("wet_droplet_land", () -> new SimpleParticleType(false));

    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> RAIN_SPLASH =
            PARTICLE_TYPES.register("rain_splash", () -> new SimpleParticleType(false));

    private ModParticles() {
    }
}
