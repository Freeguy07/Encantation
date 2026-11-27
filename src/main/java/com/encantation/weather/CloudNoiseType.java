package com.encantation.weather;

import net.minecraft.network.chat.Component;

public enum CloudNoiseType {
    VANILLA("encantation.cloud_noise.type.vanilla"),
    PERLIN("encantation.cloud_noise.type.perlin"),
    SIMPLEX("encantation.cloud_noise.type.simplex"),
    RIDGED("encantation.cloud_noise.type.ridged"),
    BILLOW("encantation.cloud_noise.type.billow"),
    CELLULAR("encantation.cloud_noise.type.cellular");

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
