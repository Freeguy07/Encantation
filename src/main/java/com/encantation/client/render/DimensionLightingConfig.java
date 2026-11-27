package com.encantation.client.render;

import com.encantation.config.EncantationConfig;

/**
 * Client-side cached configuration flags for Encantation's dimension lighting overhaul
 * (Overworld pitch-black caves, dark maroon Nether lighting, and dark purple End lighting).
 */
public final class DimensionLightingConfig {
    private static volatile boolean configLoaded;
    private static volatile boolean pitchBlackCaves = true;
    private static volatile boolean darkMaroonNether = true;
    private static volatile boolean pitchBlackEnd = true;

    private DimensionLightingConfig() {
    }

    public static void reloadConfig() {
        pitchBlackCaves = EncantationConfig.getLocalPitchBlackCavesEnabled();
        darkMaroonNether = EncantationConfig.getLocalDarkMaroonNetherLightingEnabled();
        pitchBlackEnd = EncantationConfig.getLocalPitchBlackEndLightingEnabled();
        configLoaded = true;
    }

    private static void ensureConfigLoaded() {
        if (!configLoaded && EncantationConfig.SPEC.isLoaded()) {
            reloadConfig();
        }
    }

    public static boolean isPitchBlackCavesEnabled() {
        ensureConfigLoaded();
        return pitchBlackCaves;
    }

    public static boolean isDarkMaroonNetherEnabled() {
        ensureConfigLoaded();
        return darkMaroonNether;
    }

    public static boolean isPitchBlackEndEnabled() {
        ensureConfigLoaded();
        return pitchBlackEnd;
    }
}
