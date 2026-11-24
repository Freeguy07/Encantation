package com.encantation.weather;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

public record CloudNoiseSettings(
        CloudNoiseType type,
        double scale,
        double coverage,
        int octaves,
        double persistence,
        double lacunarity,
        double stretchX,
        double stretchZ,
        double warp,
        double morphSpeed,
        long seed
) {
    public static final CloudNoiseType DEFAULT_TYPE = CloudNoiseType.CELLULAR;

    public static final double MIN_SCALE = 4.0D;
    public static final double MAX_SCALE = 128.0D;
    public static final double DEFAULT_SCALE = 10.0D;

    public static final double MIN_COVERAGE = 0.0D;
    public static final double MAX_COVERAGE = 2.0D;
    public static final double DEFAULT_COVERAGE = 0.25D;

    public static final int MIN_OCTAVES = 1;
    public static final int MAX_OCTAVES = 6;
    public static final int DEFAULT_OCTAVES = 2;

    public static final double MIN_PERSISTENCE = 0.1D;
    public static final double MAX_PERSISTENCE = 1.0D;
    public static final double DEFAULT_PERSISTENCE = 0.70D;

    public static final double MIN_LACUNARITY = 1.2D;
    public static final double MAX_LACUNARITY = 4.0D;
    public static final double DEFAULT_LACUNARITY = 2.10D;

    public static final double MIN_STRETCH = 0.25D;
    public static final double MAX_STRETCH = 4.0D;
    public static final double DEFAULT_STRETCH_X = 1.0D;
    public static final double DEFAULT_STRETCH_Z = 1.0D;

    public static final double MIN_WARP = 0.0D;
    public static final double MAX_WARP = 2.0D;
    public static final double DEFAULT_WARP = 0.0D;

    public static final double MIN_MORPH_SPEED = 0.0D;
    public static final double MAX_MORPH_SPEED = 2.0D;
    public static final double DEFAULT_MORPH_SPEED = 0.0D;

    public static final long DEFAULT_SEED = 0L;

    public static final CloudNoiseSettings DEFAULT = new CloudNoiseSettings(
            DEFAULT_TYPE,
            DEFAULT_SCALE,
            DEFAULT_COVERAGE,
            DEFAULT_OCTAVES,
            DEFAULT_PERSISTENCE,
            DEFAULT_LACUNARITY,
            DEFAULT_STRETCH_X,
            DEFAULT_STRETCH_Z,
            DEFAULT_WARP,
            DEFAULT_MORPH_SPEED,
            DEFAULT_SEED
    );

    public CloudNoiseSettings {
        type = type != null ? type : DEFAULT_TYPE;
        scale = clampFinite(scale, MIN_SCALE, MAX_SCALE, DEFAULT_SCALE);
        coverage = clampFinite(coverage, MIN_COVERAGE, MAX_COVERAGE, DEFAULT_COVERAGE);
        octaves = Mth.clamp(octaves, MIN_OCTAVES, MAX_OCTAVES);
        persistence = clampFinite(persistence, MIN_PERSISTENCE, MAX_PERSISTENCE, DEFAULT_PERSISTENCE);
        lacunarity = clampFinite(lacunarity, MIN_LACUNARITY, MAX_LACUNARITY, DEFAULT_LACUNARITY);
        stretchX = clampFinite(stretchX, MIN_STRETCH, MAX_STRETCH, DEFAULT_STRETCH_X);
        stretchZ = clampFinite(stretchZ, MIN_STRETCH, MAX_STRETCH, DEFAULT_STRETCH_Z);
        warp = clampFinite(warp, MIN_WARP, MAX_WARP, DEFAULT_WARP);
        morphSpeed = clampFinite(morphSpeed, MIN_MORPH_SPEED, MAX_MORPH_SPEED, DEFAULT_MORPH_SPEED);
    }

    public static long randomSeed() {
        return ThreadLocalRandom.current().nextInt(Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    public static CloudNoiseSettings defaultWithRandomSeed() {
        return DEFAULT.withSeed(randomSeed());
    }

    public CloudNoiseSettings withType(CloudNoiseType newType) {
        return new CloudNoiseSettings(newType, scale, coverage, octaves, persistence, lacunarity, stretchX, stretchZ, warp, morphSpeed, seed);
    }

    public CloudNoiseSettings withScale(double newScale) {
        return new CloudNoiseSettings(type, newScale, coverage, octaves, persistence, lacunarity, stretchX, stretchZ, warp, morphSpeed, seed);
    }

    public CloudNoiseSettings withCoverage(double newCoverage) {
        return new CloudNoiseSettings(type, scale, newCoverage, octaves, persistence, lacunarity, stretchX, stretchZ, warp, morphSpeed, seed);
    }

    public CloudNoiseSettings withOctaves(int newOctaves) {
        return new CloudNoiseSettings(type, scale, coverage, newOctaves, persistence, lacunarity, stretchX, stretchZ, warp, morphSpeed, seed);
    }

    public CloudNoiseSettings withPersistence(double newPersistence) {
        return new CloudNoiseSettings(type, scale, coverage, octaves, newPersistence, lacunarity, stretchX, stretchZ, warp, morphSpeed, seed);
    }

    public CloudNoiseSettings withLacunarity(double newLacunarity) {
        return new CloudNoiseSettings(type, scale, coverage, octaves, persistence, newLacunarity, stretchX, stretchZ, warp, morphSpeed, seed);
    }

    public CloudNoiseSettings withStretchX(double newStretchX) {
        return new CloudNoiseSettings(type, scale, coverage, octaves, persistence, lacunarity, newStretchX, stretchZ, warp, morphSpeed, seed);
    }

    public CloudNoiseSettings withStretchZ(double newStretchZ) {
        return new CloudNoiseSettings(type, scale, coverage, octaves, persistence, lacunarity, stretchX, newStretchZ, warp, morphSpeed, seed);
    }

    public CloudNoiseSettings withWarp(double newWarp) {
        return new CloudNoiseSettings(type, scale, coverage, octaves, persistence, lacunarity, stretchX, stretchZ, newWarp, morphSpeed, seed);
    }

    public CloudNoiseSettings withMorphSpeed(double newMorphSpeed) {
        return new CloudNoiseSettings(type, scale, coverage, octaves, persistence, lacunarity, stretchX, stretchZ, warp, newMorphSpeed, seed);
    }

    public CloudNoiseSettings withSeed(long newSeed) {
        return new CloudNoiseSettings(type, scale, coverage, octaves, persistence, lacunarity, stretchX, stretchZ, warp, morphSpeed, newSeed);
    }

    private static double clampFinite(double value, double min, double max, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Mth.clamp(value, min, max);
    }

    public enum Preset {
        VANILLA(
                "vanilla",
                "encantation.cloud_noise.preset.vanilla",
                new CloudNoiseSettings(CloudNoiseType.VANILLA, 24.0D, 0.40D, 4, 0.65D, 2.1D, 1.0D, 1.0D, 0.0D, 0.0D, 0L)
        ),
        SCATTERED(
                "scattered",
                "encantation.cloud_noise.preset.scattered",
                new CloudNoiseSettings(CloudNoiseType.SIMPLEX, 18.0D, 0.30D, 3, 0.45D, 2.0D, 1.0D, 1.0D, 0.15D, 0.0D, 0L)
        ),
        OVERCAST(
                "overcast",
                "encantation.cloud_noise.preset.overcast",
                new CloudNoiseSettings(CloudNoiseType.PERLIN, 30.0D, 0.90D, 4, 0.55D, 2.0D, 1.0D, 1.0D, 0.20D, 0.0D, 0L)
        ),
        STREAKS(
                "streaks",
                "encantation.cloud_noise.preset.streaks",
                new CloudNoiseSettings(CloudNoiseType.RIDGED, 34.0D, 0.45D, 3, 0.50D, 2.1D, 2.8D, 0.7D, 0.35D, 0.0D, 0L)
        ),
        STORM_FRONT(
                "storm",
                "encantation.cloud_noise.preset.storm",
                new CloudNoiseSettings(CloudNoiseType.RIDGED, 40.0D, 1.00D, 4, 0.60D, 2.2D, 1.6D, 1.0D, 0.55D, 0.15D, 0L)
        ),
        PUFFY(
                "puffy",
                "encantation.cloud_noise.preset.puffy",
                new CloudNoiseSettings(CloudNoiseType.BILLOW, 20.0D, 0.50D, 3, 0.45D, 2.0D, 1.0D, 1.0D, 0.0D, 0.0D, 0L)
        ),
        CELLULAR(
                "cellular",
                "encantation.cloud_noise.preset.cellular",
                new CloudNoiseSettings(CloudNoiseType.CELLULAR, 16.0D, 0.45D, 2, 0.40D, 2.0D, 1.0D, 1.0D, 0.15D, 0.0D, 0L)
        );

        private final String serializedName;
        private final String translationKey;
        private final CloudNoiseSettings settings;

        Preset(String serializedName, String translationKey, CloudNoiseSettings settings) {
            this.serializedName = serializedName;
            this.translationKey = translationKey;
            this.settings = settings;
        }

        public String serializedName() {
            return this.serializedName;
        }

        public Component displayName() {
            return Component.translatable(this.translationKey);
        }

        public CloudNoiseSettings settingsPreservingSeed(long seed) {
            return this.settings.withSeed(seed);
        }

        public boolean matchesIgnoringSeed(CloudNoiseSettings other) {
            if (other == null) {
                return false;
            }
            return this.settings.type == other.type
                    && this.settings.octaves == other.octaves
                    && approxEqual(this.settings.scale, other.scale)
                    && approxEqual(this.settings.coverage, other.coverage)
                    && approxEqual(this.settings.persistence, other.persistence)
                    && approxEqual(this.settings.lacunarity, other.lacunarity)
                    && approxEqual(this.settings.stretchX, other.stretchX)
                    && approxEqual(this.settings.stretchZ, other.stretchZ)
                    && approxEqual(this.settings.warp, other.warp)
                    && approxEqual(this.settings.morphSpeed, other.morphSpeed);
        }

        public Preset next() {
            Preset[] values = values();
            return values[(this.ordinal() + 1) % values.length];
        }

        public static Preset match(CloudNoiseSettings settings) {
            for (Preset preset : values()) {
                if (preset.matchesIgnoringSeed(settings)) {
                    return preset;
                }
            }
            return null;
        }

        public static Preset byName(String name) {
            if (name == null) {
                return null;
            }
            String normalized = name.trim().toLowerCase(Locale.ROOT);
            if ("vanilla_like".equals(normalized)) {
                return VANILLA;
            }
            for (Preset preset : values()) {
                if (preset.serializedName.equals(normalized) || preset.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                    return preset;
                }
            }
            return null;
        }

        private static boolean approxEqual(double a, double b) {
            return Math.abs(a - b) <= 1.0E-4D;
        }
    }
}
