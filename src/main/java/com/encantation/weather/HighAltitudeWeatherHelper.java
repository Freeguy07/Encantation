package com.encantation.weather;

import com.encantation.config.EncantationConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.function.Function;

public final class HighAltitudeWeatherHelper {
    public static final float OVERWORLD_CLOUD_HEIGHT = 192.0F;
    public static final float RAIN_CLOUD_FADE_OUT_HEIGHT = 2.0F;
    public static final float SNOW_CLOUD_FADE_IN_HEIGHT = 2.0F;
    public static final float SNOW_BUILD_LIMIT_FADE_OUT_HEIGHT = 2.0F;

    @Nullable
    private static volatile Function<Level, Float> clientCloudHeightResolver;

    private HighAltitudeWeatherHelper() {
    }

    public static void setClientCloudHeightResolver(@Nullable Function<Level, Float> resolver) {
        clientCloudHeightResolver = resolver;
    }

    public static boolean isEnabled(Level level) {
        return EncantationConfig.isSnowAboveCloudsEnabled(level.isClientSide());
    }

    /**
     * Returns the cloud layer height for {@code level}, or {@link Float#NaN} if the dimension has no cloud layer.
     */
    public static float getCloudHeight(Level level) {
        if (level.isClientSide()) {
            Function<Level, Float> resolver = clientCloudHeightResolver;
            if (resolver != null) {
                Float resolved = resolver.apply(level);
                if (resolved != null) {
                    return resolved;
                }
            }
        }
        return level.dimension() == Level.OVERWORLD ? OVERWORLD_CLOUD_HEIGHT : Float.NaN;
    }

    public static boolean isAboveCloudLayer(Level level, int blockY) {
        float cloudHeight = getCloudHeight(level);
        return !Float.isNaN(cloudHeight) && blockY >= cloudHeight;
    }

    public static Biome.Precipitation resolvePrecipitation(
            int y,
            float cloudHeight,
            int maxBuildHeight,
            Biome.Precipitation originalPrecipitation
    ) {
        if (originalPrecipitation == Biome.Precipitation.NONE || y >= maxBuildHeight) {
            return Biome.Precipitation.NONE;
        }
        if (!Float.isNaN(cloudHeight) && y >= cloudHeight) {
            return Biome.Precipitation.SNOW;
        }
        return originalPrecipitation;
    }

    public static Biome.Precipitation resolvePrecipitation(
            Level level,
            BlockPos pos,
            Biome.Precipitation originalPrecipitation
    ) {
        return resolvePrecipitation(pos.getY(), getCloudHeight(level), level.getMaxBuildHeight(), originalPrecipitation);
    }

    public static Biome.Precipitation getEffectivePrecipitation(
            Biome biome,
            BlockPos pos,
            float cloudHeight,
            int maxBuildHeight
    ) {
        if (!biome.hasPrecipitation()) {
            return Biome.Precipitation.NONE;
        }
        return resolvePrecipitation(pos.getY(), cloudHeight, maxBuildHeight, biome.getPrecipitationAt(pos));
    }

    public static Biome.Precipitation getEffectivePrecipitation(Level level, Biome biome, BlockPos pos) {
        return getEffectivePrecipitation(biome, pos, getCloudHeight(level), level.getMaxBuildHeight());
    }

    /**
     * Returns whether snow should accumulate at {@code pos} above the cloud layer in a precipitating biome.
     */
    public static boolean canSnowAboveClouds(ServerLevel level, Biome biome, BlockPos pos) {
        if (!isEnabled(level) || !biome.hasPrecipitation()) {
            return false;
        }
        int y = pos.getY();
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) {
            return false;
        }
        if (!isAboveCloudLayer(level, y)) {
            return false;
        }
        if (level.getBrightness(LightLayer.BLOCK, pos) >= 10) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return (state.isAir() || state.is(Blocks.SNOW))
                && Blocks.SNOW.defaultBlockState().canSurvive(level, pos);
    }

    /**
     * Returns the vertical fade factor in {@code [0, 1]} for rain approaching {@code cloudHeight} from below.
     * At {@code y <= cloudHeight - fadeHeight}, returns {@code 1.0F}.
     * At {@code y >= cloudHeight}, returns {@code 0.0F}.
     */
    public static float rainFadeAlpha(float y, float cloudHeight, float fadeHeight) {
        if (y >= cloudHeight) {
            return 0.0F;
        }
        if (fadeHeight <= 0.0F) {
            return 1.0F;
        }
        return Mth.clamp((cloudHeight - y) / fadeHeight, 0.0F, 1.0F);
    }

    /**
     * Returns the vertical fade-in factor in {@code [0, 1]} for snow replacing rain above {@code cloudHeight}.
     * At {@code y <= cloudHeight}, returns {@code 0.0F}.
     * At {@code y >= cloudHeight + fadeInHeight}, returns {@code 1.0F}.
     */
    public static float snowFadeInAlpha(float y, float cloudHeight, float fadeInHeight) {
        if (y <= cloudHeight) {
            return 0.0F;
        }
        if (fadeInHeight <= 0.0F) {
            return 1.0F;
        }
        return Mth.clamp((y - cloudHeight) / fadeInHeight, 0.0F, 1.0F);
    }

    /**
     * Computes up to two vertical rain segments (solid below the fade band, gradient inside the fade band)
     * clamped below {@code cloudHeight}.
     */
    public static RainSegments computeRainSegments(float minY, float maxY, float cloudHeight, float fadeHeight) {
        float rainTop = Math.min(maxY, cloudHeight);
        if (minY >= rainTop) {
            return RainSegments.EMPTY;
        }
        if (fadeHeight <= 0.0F) {
            return new RainSegments(new VerticalSegment(minY, rainTop, 1.0F, 1.0F), null);
        }

        float fadeStart = cloudHeight - fadeHeight;
        VerticalSegment solid = null;
        if (minY < fadeStart) {
            float solidTop = Math.min(rainTop, fadeStart);
            if (minY < solidTop) {
                solid = new VerticalSegment(minY, solidTop, 1.0F, 1.0F);
            }
        }

        VerticalSegment fade = null;
        if (rainTop > fadeStart) {
            float fadeBottom = Math.max(minY, fadeStart);
            if (fadeBottom < rainTop) {
                float bottomFactor = rainFadeAlpha(fadeBottom, cloudHeight, fadeHeight);
                float topFactor = rainFadeAlpha(rainTop, cloudHeight, fadeHeight);
                fade = new VerticalSegment(fadeBottom, rainTop, bottomFactor, topFactor);
            }
        }

        return new RainSegments(solid, fade);
    }

    /**
     * Returns the vertical fade-out factor in {@code [0, 1]} for snow approaching {@code maxBuildHeight} from below.
     * At {@code y <= maxBuildHeight - fadeOutHeight}, returns {@code 1.0F}.
     * At {@code y >= maxBuildHeight}, returns {@code 0.0F}.
     */
    public static float snowFadeOutAlpha(float y, float maxBuildHeight, float fadeOutHeight) {
        return rainFadeAlpha(y, maxBuildHeight, fadeOutHeight);
    }

    /**
     * Computes up to three vertical snow segments (optional cloud-deck fade-in, full-alpha middle,
     * and optional build-height fade-out) clamped to {@code maxBuildHeight}.
     */
    public static SnowSegments computeSnowSegments(
            float minY,
            float maxY,
            float cloudHeight,
            float maxBuildHeight,
            boolean replacesRainAboveClouds,
            float fadeInHeight,
            float fadeOutHeight
    ) {
        float snowBottom = replacesRainAboveClouds ? Math.max(minY, cloudHeight) : minY;
        float snowTop = Math.min(maxY, maxBuildHeight);
        if (snowBottom >= snowTop) {
            return SnowSegments.EMPTY;
        }

        boolean hasFadeIn = replacesRainAboveClouds && fadeInHeight > 0.0F;
        boolean hasFadeOut = fadeOutHeight > 0.0F;
        if (!hasFadeIn && !hasFadeOut) {
            return new SnowSegments(null, new VerticalSegment(snowBottom, snowTop, 1.0F, 1.0F), null);
        }

        float fadeInEnd = hasFadeIn ? cloudHeight + fadeInHeight : snowBottom;
        float fadeOutStart = hasFadeOut ? maxBuildHeight - fadeOutHeight : snowTop;

        if (hasFadeIn && hasFadeOut && fadeInEnd > fadeOutStart) {
            float mid = (cloudHeight + maxBuildHeight) * 0.5F;
            fadeInEnd = mid;
            fadeOutStart = mid;
        }

        VerticalSegment fadeIn = null;
        if (hasFadeIn && snowBottom < fadeInEnd) {
            float segTop = Math.min(snowTop, fadeInEnd);
            if (snowBottom < segTop) {
                float bottomFactor = snowFadeInAlpha(snowBottom, cloudHeight, fadeInHeight)
                        * (hasFadeOut ? snowFadeOutAlpha(snowBottom, maxBuildHeight, fadeOutHeight) : 1.0F);
                float topFactor = snowFadeInAlpha(segTop, cloudHeight, fadeInHeight)
                        * (hasFadeOut ? snowFadeOutAlpha(segTop, maxBuildHeight, fadeOutHeight) : 1.0F);
                fadeIn = new VerticalSegment(snowBottom, segTop, bottomFactor, topFactor);
            }
        }

        VerticalSegment solid = null;
        float solidBottom = hasFadeIn ? Math.max(snowBottom, fadeInEnd) : snowBottom;
        float solidTop = hasFadeOut ? Math.min(snowTop, fadeOutStart) : snowTop;
        if (solidBottom < solidTop) {
            solid = new VerticalSegment(solidBottom, solidTop, 1.0F, 1.0F);
        }

        VerticalSegment fadeOut = null;
        if (hasFadeOut && snowTop > fadeOutStart) {
            float segBottom = Math.max(snowBottom, fadeOutStart);
            if (segBottom < snowTop) {
                float bottomFactor = (hasFadeIn ? snowFadeInAlpha(segBottom, cloudHeight, fadeInHeight) : 1.0F)
                        * snowFadeOutAlpha(segBottom, maxBuildHeight, fadeOutHeight);
                float topFactor = (hasFadeIn ? snowFadeInAlpha(snowTop, cloudHeight, fadeInHeight) : 1.0F)
                        * snowFadeOutAlpha(snowTop, maxBuildHeight, fadeOutHeight);
                fadeOut = new VerticalSegment(segBottom, snowTop, bottomFactor, topFactor);
            }
        }

        return new SnowSegments(fadeIn, solid, fadeOut);
    }

    public record VerticalSegment(float bottomY, float topY, float bottomAlphaFactor, float topAlphaFactor) {
    }

    public record RainSegments(@Nullable VerticalSegment solid, @Nullable VerticalSegment fade) {
        public static final RainSegments EMPTY = new RainSegments(null, null);

        public boolean isEmpty() {
            return this.solid == null && this.fade == null;
        }
    }

    public record SnowSegments(
            @Nullable VerticalSegment fadeIn,
            @Nullable VerticalSegment solid,
            @Nullable VerticalSegment fadeOut
    ) {
        public static final SnowSegments EMPTY = new SnowSegments(null, null, null);

        public boolean isEmpty() {
            return this.fadeIn == null && this.solid == null && this.fadeOut == null;
        }
    }
}
