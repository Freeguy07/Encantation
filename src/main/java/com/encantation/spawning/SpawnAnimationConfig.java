package com.encantation.spawning;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Optional;

/**
 * Per-entity-type datapack override loaded via NeoForge's {@code DataMapType} on
 * {@code minecraft:entity_type} ({@code data/encantation/data_maps/entity_type/spawn_animation.json}).
 *
 * <p>All fields are optional so datapacks can override individual properties (for example, only
 * {@code duration_ticks} or only {@code enabled}) without restating defaults.
 */
public record SpawnAnimationConfig(
        Optional<Boolean> enabled,
        Optional<Integer> durationTicks,
        Optional<SpawnAnimationStyle> animationStyle
) {
    public static final Codec<SpawnAnimationConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("enabled").forGetter(SpawnAnimationConfig::enabled),
            Codec.intRange(SpawnAnimationMath.MIN_OVERRIDE_DURATION_TICKS, SpawnAnimationMath.MAX_OVERRIDE_DURATION_TICKS)
                    .optionalFieldOf("duration_ticks")
                    .forGetter(SpawnAnimationConfig::durationTicks),
            SpawnAnimationStyle.CODEC.optionalFieldOf("animation_style").forGetter(SpawnAnimationConfig::animationStyle)
    ).apply(instance, SpawnAnimationConfig::new));
}
