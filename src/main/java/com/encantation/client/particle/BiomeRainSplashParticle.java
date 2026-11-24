package com.encantation.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.WaterDropParticle;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.FastColor;

public class BiomeRainSplashParticle extends WaterDropParticle {
    protected BiomeRainSplashParticle(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
        int waterColor = BiomeColors.getAverageWaterColor(level, BlockPos.containing(x, y, z));
        this.setColor(
                FastColor.ARGB32.red(waterColor) / 255.0F,
                FastColor.ARGB32.green(waterColor) / 255.0F,
                FastColor.ARGB32.blue(waterColor) / 255.0F
        );
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(
                SimpleParticleType type,
                ClientLevel level,
                double x,
                double y,
                double z,
                double xSpeed,
                double ySpeed,
                double zSpeed
        ) {
            BiomeRainSplashParticle particle = new BiomeRainSplashParticle(level, x, y, z);
            particle.pickSprite(this.sprites);
            return particle;
        }
    }
}
