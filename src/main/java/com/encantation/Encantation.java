package com.encantation;

import com.encantation.anvil.ToolsmithPoiHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.compat.MiningSparksEvents;
import com.encantation.config.EncantationConfig;
import com.encantation.config.EncantationConfigMigration;
import com.encantation.equipment.BrokenItemEvents;
import com.encantation.equipment.EquipmentHandlingEvents;
import com.encantation.gravity.EndGravityEvents;
import com.encantation.network.EncantationNetwork;
import com.encantation.rail.RailPlacementEvents;
import com.encantation.registry.ModAttachments;
import com.encantation.registry.ModBlockEntities;
import com.encantation.registry.ModBlocks;
import com.encantation.registry.ModDataMaps;
import com.encantation.registry.ModParticles;
import com.encantation.registry.ModRecipeSerializers;
import com.encantation.registry.ModSounds;
import com.encantation.removal.ContentRemovalEvents;
import com.encantation.soil.PersistentSoilEvents;
import com.encantation.spawning.SpawnAnimationEvents;
import com.encantation.stealth.StealthEvents;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

@Mod(Encantation.MODID)
public class Encantation {
    public static final String MODID = "encantation";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Encantation(IEventBus modEventBus, ModContainer container) {
        ModAttachments.ATTACHMENT_TYPES.register(modEventBus);
        ModBlocks.BLOCKS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITY_TYPES.register(modEventBus);
        ModParticles.PARTICLE_TYPES.register(modEventBus);
        ModRecipeSerializers.RECIPE_SERIALIZERS.register(modEventBus);
        ModSounds.SOUND_EVENTS.register(modEventBus);
        ModDataMaps.register(modEventBus);
        EncantationConfigMigration.migrateDefaultCommonConfig();
        container.registerConfig(ModConfig.Type.COMMON, EncantationConfig.SPEC);
        modEventBus.addListener(Encantation::onCommonSetup);
        modEventBus.addListener(Encantation::onConfigLoading);
        modEventBus.addListener(Encantation::onConfigReloading);
        EncantationNetwork.register(modEventBus);
        ContentRemovalEvents.register(modEventBus);
        EndGravityEvents.register();
        StealthEvents.register();
        RailPlacementEvents.register();
        EquipmentHandlingEvents.register();
        BrokenItemEvents.register();
        MiningSparksEvents.register();
        PersistentSoilEvents.register();
        SpawnAnimationEvents.register();
    }

    private static void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(ToolsmithPoiHelper::syncToolsmithPoi);
    }

    private static void onConfigLoading(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == EncantationConfig.SPEC) {
            EncantationConfig.reloadLocalCaches();
            BloodMoonManager.reloadConfig();
            EndGravityEvents.markConfigDirty();
        }
    }

    private static void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == EncantationConfig.SPEC) {
            EncantationConfig.reloadLocalCaches();
            BloodMoonManager.reloadConfig();
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                server.execute(ToolsmithPoiHelper::syncToolsmithPoi);
            }
            EndGravityEvents.markConfigDirty();
        }
    }
}
