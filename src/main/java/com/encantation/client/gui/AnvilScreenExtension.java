package com.encantation.client.gui;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Client-side extension interface implemented by {@link com.encantation.mixin.client.AnvilScreenMixin}
 * so cycling hint ticks and onboarding tooltips run via NeoForge client events without raw
 * superclass {@code @Override} methods on {@link net.minecraft.client.gui.screens.inventory.AnvilScreen}.
 */
public interface AnvilScreenExtension {
    void encantation$tickReworkedHints();

    void encantation$renderReworkedTooltips(GuiGraphics guiGraphics, int mouseX, int mouseY);
}
