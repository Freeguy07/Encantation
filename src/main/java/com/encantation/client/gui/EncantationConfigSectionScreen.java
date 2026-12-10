package com.encantation.client.gui;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

import java.util.Map;
import java.util.Set;

/**
 * Custom NeoForge configuration section screen that opens the live {@link CloudNoiseScreen}
 * for {@code atmosphere -> clouds -> cloud_noise} and the live {@link FogControlScreen}
 * for {@code atmosphere -> fog} in the in-game config UI.
 */
public final class EncantationConfigSectionScreen extends ConfigurationScreen.ConfigurationSectionScreen {
    public EncantationConfigSectionScreen(
            Screen parent,
            ModConfig.Type type,
            ModConfig modConfig,
            Component title
    ) {
        super(parent, type, modConfig, title);
    }

    private EncantationConfigSectionScreen(
            Context parentContext,
            Screen parent,
            Map<String, Object> valueSpecs,
            String key,
            Set<? extends UnmodifiableConfig.Entry> entries,
            Component title
    ) {
        super(parentContext, parent, valueSpecs, key, entries, title);
    }

    @Override
    protected Element createSection(String key, UnmodifiableConfig subconfig, UnmodifiableConfig subsection) {
        Element original = super.createSection(key, subconfig, subsection);
        if (original == null) {
            return null;
        }

        int depth = this.context.keylist().size();
        boolean isAtmosphereRoot = depth == 0 && "atmosphere".equals(key);
        boolean isCloudsUnderAtmosphere = depth == 1
                && "atmosphere".equals(this.context.keylist().get(0))
                && "clouds".equals(key);
        boolean isSkyUnderAtmosphere = depth == 1
                && "atmosphere".equals(this.context.keylist().get(0))
                && "sky".equals(key);

        if (isAtmosphereRoot || isCloudsUnderAtmosphere || isSkyUnderAtmosphere) {
            return replaceSectionButton(
                    original,
                    button -> this.minecraft.setScreen(this.sectionCache.computeIfAbsent(
                            key,
                            k -> new EncantationConfigSectionScreen(
                                    this.context,
                                    this,
                                    subconfig.valueMap(),
                                    key,
                                    subsection.entrySet(),
                                    Component.translatable(getTranslationKey(key))
                            ).rebuild()
                    ))
            );
        }

        if (depth == 1
                && "atmosphere".equals(this.context.keylist().get(0))
                && "fog".equals(key)) {
            return replaceSectionButton(
                    original,
                    button -> this.minecraft.setScreen(new FogControlScreen(this))
            );
        }

        if (depth == 2
                && "atmosphere".equals(this.context.keylist().get(0))
                && "clouds".equals(this.context.keylist().get(1))
                && "cloud_noise".equals(key)) {
            return replaceSectionButton(
                    original,
                    button -> this.minecraft.setScreen(new CloudNoiseScreen(this))
            );
        }

        return original;
    }

    private static Element replaceSectionButton(Element original, Button.OnPress onPress) {
        Component buttonLabel = original.widget() != null
                ? original.widget().getMessage()
                : original.name();
        Button.Builder builder = Button.builder(buttonLabel, onPress).width(150);
        if (original.widget() != null && original.widget().getTooltip() != null) {
            builder.tooltip(original.widget().getTooltip());
        }
        return new Element(original.name(), original.tooltip(), builder.build(), false);
    }
}
