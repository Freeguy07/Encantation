package com.encantation;

import com.encantation.client.particle.WetDropletParticle;
import com.encantation.config.EncantationConfig;
import com.encantation.registry.ModParticles;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = Encantation.MODID, dist = Dist.CLIENT)
public class EncantationClient {
    public EncantationClient(IEventBus modEventBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modEventBus.addListener(EncantationClient::onRegisterParticleProviders);
        NeoForge.EVENT_BUS.addListener(EncantationClient::onClientLoggingOut);
    }

    private static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.WET_DROPLET_FALL.get(), WetDropletParticle.FallProvider::new);
        event.registerSpriteSet(ModParticles.WET_DROPLET_LAND.get(), WetDropletParticle.LandProvider::new);
    }

    private static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        EncantationConfig.clearServerSync();
    }
}
