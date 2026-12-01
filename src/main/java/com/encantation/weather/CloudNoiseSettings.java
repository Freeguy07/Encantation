package com.encantation.weather;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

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
    public static final CloudNoiseType DEFAULT_TYPE = CloudNoiseType.VANILLA;

    public static final double MIN_SCALE = 4.0D;
    public static final double MAX_SCALE = 128.0D;
    public static final double DEFAULT_SCALE = 11.0D;

    public static final double MIN_COVERAGE = 0.0D;
    public static final double MAX_COVERAGE = 2.0D;
    public static final double DEFAULT_COVERAGE = 0.25D;

    public static final int MIN_OCTAVES = 1;
    public static final int MAX_OCTAVES = 6;
    public static final int DEFAULT_OCTAVES = 3;

    public static final double MIN_PERSISTENCE = 0.1D;
    public static final double MAX_PERSISTENCE = 1.0D;
    public static final double DEFAULT_PERSISTENCE = 0.60D;

    public static final double MIN_LACUNARITY = 1.2D;
    public static final double MAX_LACUNARITY = 4.0D;
    public static final double DEFAULT_LACUNARITY = 2.00D;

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
                "encantation.cloud_noise.preset.vanilla",
                new CloudNoiseSettings(CloudNoiseType.VANILLA, DEFAULT_SCALE, DEFAULT_COVERAGE, DEFAULT_OCTAVES, DEFAULT_PERSISTENCE, DEFAULT_LACUNARITY, DEFAULT_STRETCH_X, DEFAULT_STRETCH_Z, DEFAULT_WARP, DEFAULT_MORPH_SPEED, 0L)
        ),
        REALISTIC(
                "encantation.cloud_noise.preset.realistic",
                new CloudNoiseSettings(CloudNoiseType.REALISTIC, 28.0D, DEFAULT_COVERAGE, 3, 0.34D, 2.00D, 1.0D, 1.0D, 0.0D, 0.0D, 0L)
        );

        private final String translationKey;
        private final CloudNoiseSettings settings;

        Preset(String translationKey, CloudNoiseSettings settings) {
            this.translationKey = translationKey;
            this.settings = settings;
        }

        public Component displayName() {
            return Component.translatable(this.translationKey);
        }

        public CloudNoiseSettings settingsPreservingSeed(long seed) {
            return this.settings.withSeed(seed);
        }

        public CloudNoiseSettings settingsPreservingSeedAndCoverage(long seed, double coverage) {
            return this.settings.withSeed(seed).withCoverage(coverage);
        }

        public boolean matchesIgnoringSeed(CloudNoiseSettings other) {
            return matchesStyleIgnoringSeedAndCoverage(other)
                    && approxEqual(this.settings.coverage, other.coverage);
        }

        public boolean matchesStyleIgnoringSeedAndCoverage(CloudNoiseSettings other) {
            if (other == null) {
                return false;
            }
            return this.settings.type == other.type
                    && this.settings.octaves == other.octaves
                    && approxEqual(this.settings.scale, other.scale)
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
                if (preset.matchesStyleIgnoringSeedAndCoverage(settings)) {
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
