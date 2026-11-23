package com.encantation.client.particle;

import com.encantation.registry.ModParticles;
import com.encantation.tag.ModTags;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.material.FluidState;

public class WetDropletParticle extends TextureSheetParticle {
    private final boolean falling;

    protected WetDropletParticle(ClientLevel level, double x, double y, double z, boolean falling) {
        super(level, x, y, z);
        this.falling = falling;
        this.setSize(0.01F, 0.01F);
        this.xd = 0.0D;
        this.yd = 0.0D;
        this.zd = 0.0D;

        int waterColor = BiomeColors.getAverageWaterColor(level, BlockPos.containing(x, y, z));
        this.setColor(
                FastColor.ARGB32.red(waterColor) / 255.0F,
                FastColor.ARGB32.green(waterColor) / 255.0F,
                FastColor.ARGB32.blue(waterColor) / 255.0F
        );

        if (falling) {
            this.gravity = 0.015F;
            this.lifetime = 40 + this.random.nextInt(41);
            this.hasPhysics = true;
        } else {
            this.gravity = 0.0F;
            this.lifetime = 16 + this.random.nextInt(13);
            this.hasPhysics = false;
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;

        if (this.lifetime-- <= 0) {
            this.remove();
            return;
        }

        if (!this.falling) {
            return;
        }

        this.yd -= this.gravity;
        this.move(this.xd, this.yd, this.zd);
        this.xd *= 0.98D;
        this.yd *= 0.98D;
        this.zd *= 0.98D;

        if (this.removed) {
            return;
        }

        if (this.onGround) {
            this.remove();
            this.level.addParticle(ModParticles.WET_DROPLET_LAND.get(), this.x, this.y, this.z, 0.0D, 0.0D, 0.0D);
            return;
        }

        BlockPos pos = BlockPos.containing(this.x, this.y, this.z);
        FluidState fluidState = this.level.getFluidState(pos);
        if (!fluidState.isEmpty()
                && fluidState.is(ModTags.Fluids.WET_LIQUID)
                && this.y < pos.getY() + fluidState.getHeight(this.level, pos)) {
            this.remove();
        }
    }

    public static class FallProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public FallProvider(SpriteSet sprites) {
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
            WetDropletParticle particle = new WetDropletParticle(level, x, y, z, true);
            particle.pickSprite(this.sprites);
            return particle;
        }
    }

    public static class LandProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public LandProvider(SpriteSet sprites) {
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
            WetDropletParticle particle = new WetDropletParticle(level, x, y, z, false);
            particle.pickSprite(this.sprites);
            return particle;
        }
    }
}
