package com.encantation.weather;

import net.minecraft.util.RandomSource;

import java.util.function.DoubleSupplier;

public final class WeatherScheduler {
    private WeatherScheduler() {
    }

    public static WeatherType roll(WeatherType previousDay, Weights weights, RandomSource random) {
        return roll(previousDay, weights, random::nextDouble);
    }

    public static WeatherType roll(WeatherType previousDay, Weights weights, DoubleSupplier randomDouble) {
        double clearWeight = Math.max(0.0D, weights.clear());
        double rainWeight = Math.max(0.0D, weights.rain());
        double thunderWeight = Math.max(0.0D, weights.thunder());

        if (previousDay == WeatherType.THUNDER) {
            thunderWeight = 0.0D;
        } else if (previousDay == WeatherType.RAIN) {
            rainWeight *= Math.max(0.0D, weights.rainAfterRainMultiplier());
            thunderWeight *= Math.max(0.0D, weights.thunderAfterRainMultiplier());
        }

        double totalWeight = clearWeight + rainWeight + thunderWeight;
        if (totalWeight <= 0.0D || !Double.isFinite(totalWeight)) {
            return WeatherType.CLEAR;
        }

        double roll = randomDouble.getAsDouble() * totalWeight;
        if (roll < clearWeight) {
            return WeatherType.CLEAR;
        }
        roll -= clearWeight;
        if (roll < rainWeight) {
            return WeatherType.RAIN;
        }
        if (thunderWeight > 0.0D) {
            return WeatherType.THUNDER;
        }
        return rainWeight > 0.0D ? WeatherType.RAIN : WeatherType.CLEAR;
    }

    public record Weights(
            double clear,
            double rain,
            double thunder,
            double rainAfterRainMultiplier,
            double thunderAfterRainMultiplier
    ) {
    }
}
