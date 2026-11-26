package com.encantation.client.render;

import net.minecraft.client.OptionInstance;

/**
 * Duck interface implemented by {@link com.encantation.mixin.client.OptionsMixin} to expose
 * Encantation's gameplay gamma option alongside vanilla options.
 */
public interface EncantationGammaOptions {
    OptionInstance<Integer> encantation$displayGamma();

    int encantation$getDisplayGammaSlider();

    void encantation$flushBrightnessMigrationSave();
}
