package com.encantation.weather;

import net.minecraft.network.chat.Component;

public enum CloudNoiseType {
    VANILLA("encantation.cloud_noise.type.vanilla"),
    REALISTIC("encantation.cloud_noise.type.realistic");

    private final String translationKey;

    CloudNoiseType(String translationKey) {
        this.translationKey = translationKey;
    }

    public Component displayName() {
        return Component.translatable(this.translationKey);
    }

    public CloudNoiseType next() {
        CloudNoiseType[] values = values();
        return values[(this.ordinal() + 1) % values.length];
    }
}
