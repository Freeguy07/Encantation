package com.encantation.spawning;

import javax.annotation.Nullable;

/**
 * Pure eligibility precedence resolver combining per-mob DataMap overrides, entity type tags,
 * and automatic mob-class exclusions.
 *
 * <p>Precedence (highest to lowest):
 * <ol>
 *   <li>DataMap entry ({@code enabled: false} or {@code animation_style: none} disables;
 *       explicit {@code enabled: true} or {@code animation_style: emerge} enables).</li>
 *   <li>{@code #encantation:spawn_animation_whitelist} tag (overrides blacklist and flying/water class checks).</li>
 *   <li>{@code #encantation:spawn_animation_blacklist} tag (disables).</li>
 *   <li>Automatic class exclusions ({@code FlyingMob} / {@code WaterAnimal}).</li>
 * </ol>
 */
public final class SpawnAnimationEligibility {
    private SpawnAnimationEligibility() {
    }

    public static boolean isEligible(
            @Nullable SpawnAnimationConfig dataMapConfig,
            boolean whitelisted,
            boolean blacklisted,
            boolean isFlyingOrWaterMob
    ) {
        if (dataMapConfig != null) {
            if (dataMapConfig.enabled().isPresent() && !dataMapConfig.enabled().get()) {
                return false;
            }
            if (dataMapConfig.animationStyle().isPresent()
                    && dataMapConfig.animationStyle().get() == SpawnAnimationStyle.NONE) {
                return false;
            }
            boolean explicitlyEnabled = dataMapConfig.enabled().orElse(false)
                    || dataMapConfig.animationStyle().map(style -> style == SpawnAnimationStyle.EMERGE).orElse(false);
            if (explicitlyEnabled) {
                return true;
            }
        }

        if (whitelisted) {
            return true;
        }
        if (blacklisted) {
            return false;
        }
        return !isFlyingOrWaterMob;
    }
}
