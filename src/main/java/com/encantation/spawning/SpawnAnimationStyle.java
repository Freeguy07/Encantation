package com.encantation.spawning;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * Supported animation styles for the {@code encantation:spawn_animation} entity type DataMap.
 */
public enum SpawnAnimationStyle implements StringRepresentable {
    EMERGE("emerge"),
    NONE("none");

    public static final Codec<SpawnAnimationStyle> CODEC = StringRepresentable.fromEnum(SpawnAnimationStyle::values);

    private final String serializedName;

    SpawnAnimationStyle(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }
}
