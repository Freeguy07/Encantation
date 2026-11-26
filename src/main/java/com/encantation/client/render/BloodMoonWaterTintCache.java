package com.encantation.client.render;

/**
 * Implemented by {@code ClientLevelMixin} to selectively invalidate only the biome water
 * {@code BlockTintCache} when the Blood Moon water tint changes, leaving grass and foliage
 * tint caches untouched.
 */
public interface BloodMoonWaterTintCache {
    void encantation$invalidateWaterTintCache();
}
