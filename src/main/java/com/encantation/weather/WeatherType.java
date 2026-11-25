package com.encantation.weather;

import com.encantation.Encantation;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public enum WeatherType {
    CLEAR(0, "encantation.weather.type.clear"),
    RAIN(1, "encantation.weather.type.rain"),
    THUNDER(2, "encantation.weather.type.thunder"),
    SUNNY(3, "encantation.weather.type.sunny"),
    CLOUDY(4, "encantation.weather.type.cloudy");

    private final int id;
    private final String translationKey;

    WeatherType(int id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public int id() {
        return this.id;
    }

    public boolean isRaining() {
        return this == RAIN || this == THUNDER;
    }

    public boolean isThundering() {
        return this == THUNDER;
    }

    public boolean matchesLevelFlags(boolean isRaining, boolean isThundering) {
        return isRaining == this.isRaining() && isThundering == this.isThundering();
    }

    public MutableComponent displayName() {
        return Component.translatable(this.translationKey);
    }

    public static WeatherType byId(int id) {
        return switch (id) {
            case 0 -> CLEAR;
            case 1 -> RAIN;
            case 2 -> THUNDER;
            case 3 -> SUNNY;
            case 4 -> CLOUDY;
            default -> {
                Encantation.LOGGER.warn("Unknown weather type id '{}', falling back to CLEAR", id);
                yield CLEAR;
            }
        };
    }

    public static WeatherType fromFlags(boolean isRaining, boolean isThundering) {
        if (isThundering) {
            return THUNDER;
        }
        return isRaining ? RAIN : CLEAR;
    }
}
