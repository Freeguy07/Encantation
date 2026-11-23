package com.encantation;

import com.encantation.config.EncantationConfig;
import com.encantation.network.EncantationNetwork;
import com.encantation.registry.ModAttachments;
import com.encantation.registry.ModParticles;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(Encantation.MODID)
public class Encantation {
    public static final String MODID = "encantation";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Encantation(IEventBus modEventBus, ModContainer modContainer) {
        ModAttachments.ATTACHMENT_TYPES.register(modEventBus);
        ModParticles.PARTICLE_TYPES.register(modEventBus);
        modContainer.registerConfig(ModConfig.Type.COMMON, EncantationConfig.SPEC);
        EncantationNetwork.register(modEventBus);
    }
}
