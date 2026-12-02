package com.encantation.client.render;

import com.encantation.compat.SodiumCompat;
import com.encantation.weather.HighAltitudeWeatherHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

public final class HighAltitudeWeatherRenderer {
    private HighAltitudeWeatherRenderer() {
    }

    public static void render(
            ClientLevel level,
            LightTexture lightTexture,
            int ticks,
            float partialTick,
            double camX,
            double camY,
            double camZ,
            float[] rainSizeX,
            float[] rainSizeZ,
            ResourceLocation rainTexture,
            ResourceLocation snowTexture,
            boolean useHighAltitudeSnow,
            float cloudHeight,
            boolean useBiomeRainColor
    ) {
        float rainStrength = level.getRainLevel(partialTick);
        if (rainStrength <= 0.0F) {
            return;
        }

        boolean highAltitudeActive = useHighAltitudeSnow && !Float.isNaN(cloudHeight);

        lightTexture.turnOnLightLayer();

        int camBlockX = Mth.floor(camX);
        int camBlockY = Mth.floor(camY);
        int camBlockZ = Mth.floor(camZ);
        int range = SodiumCompat.isFancyWeather() ? 10 : 5;
        float maxBuildHeight = level.getMaxBuildHeight();
        int minLightY = level.getMinBuildHeight();
        int maxLightY = level.getMaxBuildHeight() - 1;
        float rainFadeHeight = HighAltitudeWeatherHelper.RAIN_CLOUD_FADE_OUT_HEIGHT;
        float snowTime = (float) ticks + partialTick;

        Tesselator tesselator = Tesselator.getInstance();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(Minecraft.useShaderTransparency());
        RenderSystem.setShader(GameRenderer::getParticleShader);

        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

        // Pass 1: Rain (with optional cloud cutoff + fade-out and optional biome water coloring)
        if (!highAltitudeActive || (float) (camBlockY - range) < cloudHeight) {
            BufferBuilder buffer = null;

            for (int z = camBlockZ - range; z <= camBlockZ + range; z++) {
                for (int x = camBlockX - range; x <= camBlockX + range; x++) {
                    int idx = (z - camBlockZ + 16) * 32 + (x - camBlockX + 16);
                    double dx = rainSizeX[idx] * 0.5D;
                    double dz = rainSizeZ[idx] * 0.5D;

                    mutablePos.set(x, camY, z);
                    Biome biome = level.getBiome(mutablePos).value();
                    if (!biome.hasPrecipitation()) {
                        continue;
                    }

                    int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                    int minY = Math.max(camBlockY - range, groundY);
                    int maxY = Math.max(camBlockY + range, groundY);
                    if (minY == maxY || (highAltitudeActive && (float) minY >= cloudHeight)) {
                        continue;
                    }

                    mutablePos.set(x, minY, z);
                    if (biome.getPrecipitationAt(mutablePos) != Biome.Precipitation.RAIN) {
                        continue;
                    }

                    HighAltitudeWeatherHelper.RainSegments segments = highAltitudeActive
                            ? HighAltitudeWeatherHelper.computeRainSegments(minY, maxY, cloudHeight, rainFadeHeight)
                            : new HighAltitudeWeatherHelper.RainSegments(
                                    new HighAltitudeWeatherHelper.VerticalSegment(minY, maxY, 1.0F, 1.0F),
                                    null
                            );
                    if (segments.isEmpty()) {
                        continue;
                    }

                    if (buffer == null) {
                        ResourceLocation activeRainTexture = useBiomeRainColor
                                ? BiomeRainTextureManager.getRainTexture(rainTexture)
                                : rainTexture;
                        RenderSystem.setShaderTexture(0, activeRainTexture);
                        buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
                    }

                    RandomSource random = createColumnRandom(x, z);
                    int timeMod = ticks & 131071;
                    int columnOffset = (x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761) & 0xFF;
                    float speed = 3.0F + random.nextFloat();
                    float vScroll = (-((float) (timeMod + columnOffset) + partialTick) / 32.0F * speed) % 32.0F;

                    double relX = (double) x + 0.5D - camX;
                    double relZ = (double) z + 0.5D - camZ;
                    float distRatio = (float) Math.sqrt(relX * relX + relZ * relZ) / (float) range;
                    float baseAlpha = ((1.0F - distRatio * distRatio) * 0.5F + 0.5F) * rainStrength;

                    int lightY = Mth.clamp(Math.max(groundY, camBlockY), minLightY, maxLightY);
                    mutablePos.set(x, lightY, z);
                    int packedLight = LevelRenderer.getLightColor(level, mutablePos);

                    float r = 1.0F;
                    float g = 1.0F;
                    float b = 1.0F;
                    if (useBiomeRainColor) {
                        int waterColor = BiomeColors.getAverageWaterColor(level, mutablePos);
                        r = FastColor.ARGB32.red(waterColor) / 255.0F;
                        g = FastColor.ARGB32.green(waterColor) / 255.0F;
                        b = FastColor.ARGB32.blue(waterColor) / 255.0F;
                    }

                    float x0 = (float) ((double) x - camX - dx + 0.5D);
                    float x1 = (float) ((double) x - camX + dx + 0.5D);
                    float z0 = (float) ((double) z - camZ - dz + 0.5D);
                    float z1 = (float) ((double) z - camZ + dz + 0.5D);

                    if (segments.solid() != null) {
                        emitRainQuad(buffer, x0, x1, z0, z1, camY, segments.solid(), vScroll, r, g, b, baseAlpha, packedLight);
                    }
                    if (segments.fade() != null) {
                        emitRainQuad(buffer, x0, x1, z0, z1, camY, segments.fade(), vScroll, r, g, b, baseAlpha, packedLight);
                    }
                }
            }

            if (buffer != null) {
                MeshData mesh = buffer.build();
                if (mesh != null) {
                    BufferUploader.drawWithShader(mesh);
                }
            }
        }

        // Pass 2: Snow (naturally snowy biomes, plus optional rain replacement above cloud height capped at build limit)
        if (!highAltitudeActive || (float) (camBlockY - range) < maxBuildHeight) {
            BufferBuilder buffer = null;

            for (int z = camBlockZ - range; z <= camBlockZ + range; z++) {
                for (int x = camBlockX - range; x <= camBlockX + range; x++) {
                    int idx = (z - camBlockZ + 16) * 32 + (x - camBlockX + 16);
                    double dx = rainSizeX[idx] * 0.5D;
                    double dz = rainSizeZ[idx] * 0.5D;

                    mutablePos.set(x, camY, z);
                    Biome biome = level.getBiome(mutablePos).value();
                    if (!biome.hasPrecipitation()) {
                        continue;
                    }

                    int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                    int minY = Math.max(camBlockY - range, groundY);
                    int maxY = Math.max(camBlockY + range, groundY);
                    if (minY == maxY || (highAltitudeActive && (float) minY >= maxBuildHeight)) {
                        continue;
                    }

                    mutablePos.set(x, minY, z);
                    Biome.Precipitation basePrecipitation = biome.getPrecipitationAt(mutablePos);
                    if (basePrecipitation == Biome.Precipitation.NONE) {
                        continue;
                    }

                    HighAltitudeWeatherHelper.SnowSegments segments;
                    if (highAltitudeActive) {
                        boolean replacesRain = basePrecipitation == Biome.Precipitation.RAIN;
                        if (replacesRain && (float) maxY <= cloudHeight) {
                            continue;
                        }
                        segments = HighAltitudeWeatherHelper.computeSnowSegments(
                                minY,
                                maxY,
                                cloudHeight,
                                maxBuildHeight,
                                replacesRain,
                                HighAltitudeWeatherHelper.SNOW_CLOUD_FADE_IN_HEIGHT,
                                HighAltitudeWeatherHelper.SNOW_BUILD_LIMIT_FADE_OUT_HEIGHT
                        );
                    } else {
                        if (basePrecipitation != Biome.Precipitation.SNOW) {
                            continue;
                        }
                        segments = new HighAltitudeWeatherHelper.SnowSegments(
                                null,
                                new HighAltitudeWeatherHelper.VerticalSegment(minY, maxY, 1.0F, 1.0F),
                                null
                        );
                    }
                    if (segments.isEmpty()) {
                        continue;
                    }

                    if (buffer == null) {
                        RenderSystem.setShaderTexture(0, snowTexture);
                        buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
                    }

                    RandomSource random = createColumnRandom(x, z);
                    float vFall = -((float) (ticks & 511) + partialTick) / 512.0F;
                    float uDrift = (float) (random.nextDouble() + (double) snowTime * 0.01D * (double) ((float) random.nextGaussian()));
                    float vDrift = (float) (random.nextDouble() + (double) (snowTime * (float) random.nextGaussian()) * 0.001D);

                    double relX = (double) x + 0.5D - camX;
                    double relZ = (double) z + 0.5D - camZ;
                    float distRatio = (float) Math.sqrt(relX * relX + relZ * relZ) / (float) range;
                    float baseAlpha = ((1.0F - distRatio * distRatio) * 0.3F + 0.5F) * rainStrength;

                    int lightY = Mth.clamp(Math.max(groundY, camBlockY), minLightY, maxLightY);
                    mutablePos.set(x, lightY, z);
                    int packedLight = LevelRenderer.getLightColor(level, mutablePos);
                    int skyLight = ((packedLight >> 16 & 0xFFFF) * 3 + 240) / 4;
                    int blockLight = ((packedLight & 0xFFFF) * 3 + 240) / 4;

                    float x0 = (float) ((double) x - camX - dx + 0.5D);
                    float x1 = (float) ((double) x - camX + dx + 0.5D);
                    float z0 = (float) ((double) z - camZ - dz + 0.5D);
                    float z1 = (float) ((double) z - camZ + dz + 0.5D);
                    float vOffset = vFall + vDrift;

                    if (segments.fadeIn() != null) {
                        emitSnowQuad(buffer, x0, x1, z0, z1, camY, segments.fadeIn(), uDrift, vOffset, baseAlpha, blockLight, skyLight);
                    }
                    if (segments.solid() != null) {
                        emitSnowQuad(buffer, x0, x1, z0, z1, camY, segments.solid(), uDrift, vOffset, baseAlpha, blockLight, skyLight);
                    }
                    if (segments.fadeOut() != null) {
                        emitSnowQuad(buffer, x0, x1, z0, z1, camY, segments.fadeOut(), uDrift, vOffset, baseAlpha, blockLight, skyLight);
                    }
                }
            }

            if (buffer != null) {
                MeshData mesh = buffer.build();
                if (mesh != null) {
                    BufferUploader.drawWithShader(mesh);
                }
            }
        }

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        lightTexture.turnOffLightLayer();
    }

    private static RandomSource createColumnRandom(int x, int z) {
        long seed = (long) x * (long) x * 3121L
                + (long) x * 45238971L
                ^ (long) z * (long) z * 418711L
                + (long) z * 13761L;
        return RandomSource.create((int) seed);
    }

    private static void emitRainQuad(
            BufferBuilder buffer,
            float x0,
            float x1,
            float z0,
            float z1,
            double camY,
            HighAltitudeWeatherHelper.VerticalSegment segment,
            float vScroll,
            float red,
            float green,
            float blue,
            float baseAlpha,
            int packedLight
    ) {
        float yTop = (float) ((double) segment.topY() - camY);
        float yBottom = (float) ((double) segment.bottomY() - camY);
        float vTop = -segment.topY() * 0.25F + vScroll;
        float vBottom = -segment.bottomY() * 0.25F + vScroll;
        float topAlpha = baseAlpha * segment.topAlphaFactor();
        float bottomAlpha = baseAlpha * segment.bottomAlphaFactor();

        buffer.addVertex(x0, yTop, z0).setUv(0.0F, vTop).setColor(red, green, blue, topAlpha).setLight(packedLight);
        buffer.addVertex(x1, yTop, z1).setUv(1.0F, vTop).setColor(red, green, blue, topAlpha).setLight(packedLight);
        buffer.addVertex(x1, yBottom, z1).setUv(1.0F, vBottom).setColor(red, green, blue, bottomAlpha).setLight(packedLight);
        buffer.addVertex(x0, yBottom, z0).setUv(0.0F, vBottom).setColor(red, green, blue, bottomAlpha).setLight(packedLight);
    }

    private static void emitSnowQuad(
            BufferBuilder buffer,
            float x0,
            float x1,
            float z0,
            float z1,
            double camY,
            HighAltitudeWeatherHelper.VerticalSegment segment,
            float uDrift,
            float vOffset,
            float baseAlpha,
            int blockLight,
            int skyLight
    ) {
        float yTop = (float) ((double) segment.topY() - camY);
        float yBottom = (float) ((double) segment.bottomY() - camY);
        float vTop = -segment.topY() * 0.25F + vOffset;
        float vBottom = -segment.bottomY() * 0.25F + vOffset;
        float topAlpha = baseAlpha * segment.topAlphaFactor();
        float bottomAlpha = baseAlpha * segment.bottomAlphaFactor();

        buffer.addVertex(x0, yTop, z0).setUv(0.0F + uDrift, vTop).setColor(1.0F, 1.0F, 1.0F, topAlpha).setUv2(blockLight, skyLight);
        buffer.addVertex(x1, yTop, z1).setUv(1.0F + uDrift, vTop).setColor(1.0F, 1.0F, 1.0F, topAlpha).setUv2(blockLight, skyLight);
        buffer.addVertex(x1, yBottom, z1).setUv(1.0F + uDrift, vBottom).setColor(1.0F, 1.0F, 1.0F, bottomAlpha).setUv2(blockLight, skyLight);
        buffer.addVertex(x0, yBottom, z0).setUv(0.0F + uDrift, vBottom).setColor(1.0F, 1.0F, 1.0F, bottomAlpha).setUv2(blockLight, skyLight);
    }
}
