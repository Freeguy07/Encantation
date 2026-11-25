package com.encantation.weather;

import net.minecraft.network.chat.Component;

import java.util.Locale;

public enum CloudNoiseType {
    VANILLA("vanilla", "encantation.cloud_noise.type.vanilla"),
    PERLIN("perlin", "encantation.cloud_noise.type.perlin"),
    SIMPLEX("simplex", "encantation.cloud_noise.type.simplex"),
    RIDGED("ridged", "encantation.cloud_noise.type.ridged"),
    BILLOW("billow", "encantation.cloud_noise.type.billow"),
    CELLULAR("cellular", "encantation.cloud_noise.type.cellular");

    private final String serializedName;
    private final String translationKey;

    CloudNoiseType(String serializedName, String translationKey) {
        this.serializedName = serializedName;
        this.translationKey = translationKey;
    }

    public String serializedName() {
        return this.serializedName;
    }

    public Component displayName() {
        return Component.translatable(this.translationKey);
    }

    public CloudNoiseType next() {
        CloudNoiseType[] values = values();
        return values[(this.ordinal() + 1) % values.length];
    }

    public static CloudNoiseType byName(String name) {
        if (name == null) {
            return CloudNoiseSettings.DEFAULT_TYPE;
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        for (CloudNoiseType type : values()) {
            if (type.serializedName.equals(normalized) || type.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return type;
            }
        }
        return CloudNoiseSettings.DEFAULT_TYPE;
    }
}
