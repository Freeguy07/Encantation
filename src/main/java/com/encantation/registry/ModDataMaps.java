package com.encantation.registry;

import com.encantation.Encantation;
import com.encantation.spawning.SpawnAnimationConfig;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * NeoForge registry DataMaps for datapack-driven customization.
 */
public final class ModDataMaps {
    public static final DataMapType<EntityType<?>, SpawnAnimationConfig> SPAWN_ANIMATION = DataMapType.builder(
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "spawn_animation"),
            Registries.ENTITY_TYPE,
            SpawnAnimationConfig.CODEC
    ).build();

    private ModDataMaps() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ModDataMaps::onRegisterDataMapTypes);
    }

    private static void onRegisterDataMapTypes(RegisterDataMapTypesEvent event) {
        event.register(SPAWN_ANIMATION);
    }
}
