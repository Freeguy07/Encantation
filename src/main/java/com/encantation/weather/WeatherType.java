package com.encantation.weather;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public enum WeatherType {
    CLEAR(0, "encantation.weather.type.clear", ChatFormatting.YELLOW),
    RAIN(1, "encantation.weather.type.rain", ChatFormatting.AQUA),
    THUNDER(2, "encantation.weather.type.thunder", ChatFormatting.LIGHT_PURPLE);

    private final int id;
    private final String translationKey;
    private final ChatFormatting color;

    WeatherType(int id, String translationKey, ChatFormatting color) {
        this.id = id;
        this.translationKey = translationKey;
        this.color = color;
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

    public MutableComponent displayName() {
        return Component.translatable(this.translationKey).withStyle(this.color);
    }

    public static WeatherType byId(int id) {
        return switch (id) {
            case 1 -> RAIN;
            case 2 -> THUNDER;
            default -> CLEAR;
        };
    }

    public static WeatherType fromFlags(boolean isRaining, boolean isThundering) {
        if (isThundering) {
            return THUNDER;
        }
        return isRaining ? RAIN : CLEAR;
    }
}
