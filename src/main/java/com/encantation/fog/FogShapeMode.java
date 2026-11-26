package com.encantation.fog;

import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Decoupled fog distance shape selector for config, math, and UI.
 * Mapped to Blaze3D's {@code FogShape} only on the client render path.
 */
public enum FogShapeMode {
    CYLINDER,
    SPHERE;

    public FogShapeMode next() {
        FogShapeMode[] values = values();
        return values[(this.ordinal() + 1) % values.length];
    }

    public String translationKey() {
        return "encantation.fog.shape." + name().toLowerCase(Locale.ROOT);
    }

    public Component displayName() {
        return Component.translatable(translationKey());
    }
}
