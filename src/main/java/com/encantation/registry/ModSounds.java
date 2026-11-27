package com.encantation.registry;

import com.encantation.Encantation;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, Encantation.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> END_FLASH =
            SOUND_EVENTS.register(
                    "weather.end_flash",
                    () -> SoundEvent.createVariableRangeEvent(
                            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "weather.end_flash")
                    )
            );

    private ModSounds() {
    }
}
