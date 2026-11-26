package com.encantation.fog;

import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Extensible atmospheric/weather conditions that can apply start/end distance multipliers
 * to terrain fog. Weather states (SUNNY, CLOUDY, RAIN, THUNDER) are blended smoothly as
 * mutually exclusive weather weights, while overlay states (BLOOD_MOON) stack multiplicatively.
 */
public enum FogCondition {
    SUNNY("sunny", false, 70.0D / 55.0D, 1.00D),
    CLOUDY("cloudy", false, 40.0D / 55.0D, 0.90D),
    RAIN("rain", false, 25.0D / 55.0D, 0.70D),
    THUNDER("thunder", false, 5.0D / 55.0D, 0.55D),
    BLOOD_MOON("blood_moon", true, 1.00D, 1.00D);

    private static final FogCondition[] VALUES = values();
    private static final FogCondition[] OVERLAYS = java.util.Arrays.stream(VALUES)
            .filter(FogCondition::isOverlay)
            .toArray(FogCondition[]::new);

    private final String configKey;
    private final boolean overlay;
    private final FogMultiplier defaultMultiplier;

    FogCondition(String configKey, boolean overlay, double defaultStartMultiplier, double defaultEndMultiplier) {
        this.configKey = configKey;
        this.overlay = overlay;
        this.defaultMultiplier = new FogMultiplier(defaultStartMultiplier, defaultEndMultiplier);
    }

    public static FogCondition[] cachedValues() {
        return VALUES;
    }

    public static FogCondition[] overlayConditions() {
        return OVERLAYS;
    }

    public String configKey() {
        return this.configKey;
    }

    public String startConfigKey() {
        return this.configKey + "_start_multiplier";
    }

    public String endConfigKey() {
        return this.configKey + "_end_multiplier";
    }

    /**
     * @return {@code true} if this condition can coexist with weather states and stacks multiplicatively
     * (e.g. Blood Moon), or {@code false} if it is part of the blended weather state family.
     */
    public boolean isOverlay() {
        return this.overlay;
    }

    public FogMultiplier defaultMultiplier() {
        return this.defaultMultiplier;
    }

    public String translationKey() {
        return "encantation.fog.condition." + name().toLowerCase(Locale.ROOT);
    }

    public Component displayName() {
        return Component.translatable(translationKey());
    }

    public FogCondition next() {
        return VALUES[(this.ordinal() + 1) % VALUES.length];
    }
}
