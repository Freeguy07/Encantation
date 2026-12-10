package com.encantation;

import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.client.DurabilityTooltipHelper;
import com.encantation.client.gui.AnvilScreenExtension;
import com.encantation.client.gui.CloudNoiseScreen;
import com.encantation.client.gui.EncantationConfigSectionScreen;
import com.encantation.client.particle.BiomeRainSplashParticle;
import com.encantation.client.particle.WetDropletParticle;
import com.encantation.client.render.BiomeRainTextureManager;
import com.encantation.client.render.BloodMoonSectionReloader;
import com.encantation.client.render.BloodMoonWaterTintCache;
import com.encantation.client.render.CelestialStarRenderer;
import com.encantation.client.render.CloudNoiseManager;
import com.encantation.client.render.DimensionLightingConfig;
import com.encantation.client.render.EndFlashManager;
import com.encantation.client.render.FogControlManager;
import com.encantation.client.render.GradientCloudRenderer;
import com.encantation.client.render.HorizonDepthFogRenderer;
import com.encantation.client.render.MoonPhaseLightHelper;
import com.encantation.client.render.SpawnAnimationClientHandler;
import com.encantation.client.render.SunVisibilityTracker;
import com.encantation.client.render.TwilightHorizonRenderer;
import com.encantation.client.render.WaterLightFogTracker;
import com.encantation.client.render.rail.RailPlacementPreviewRenderer;
import com.encantation.client.render.rail.SplineRailAnchorRenderer;
import com.encantation.config.EncantationConfig;
import com.encantation.equipment.BrokenItemHelper;
import com.encantation.equipment.EquipmentHandlingHelper;
import com.encantation.mixin.client.CreativeModeTabsAccessor;
import com.encantation.network.SyncBloodMoonPayload;
import com.encantation.network.SyncConfigPayload;
import com.encantation.network.SyncEndDragonPayload;
import com.encantation.network.SyncSpawnAnimationPayload;
import com.encantation.network.SyncWeatherCloudPayload;
import com.encantation.rail.RailPlacementEvents;
import com.encantation.rail.RailPlacementSession;
import com.encantation.registry.ModBlockEntities;
import com.encantation.registry.ModParticles;
import com.encantation.weather.HighAltitudeWeatherHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.AddAttributeTooltipsEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.List;

@Mod(value = Encantation.MODID, dist = Dist.CLIENT)
public class EncantationClient {
    public static final KeyMapping OPEN_CLOUD_NOISE_KEY = new KeyMapping(
            "key.encantation.cloud_noise_editor",
            GLFW.GLFW_KEY_K,
            "key.categories.encantation"
    );

    public EncantationClient(IEventBus modEventBus, ModContainer container) {
        container.registerExtensionPoint(
                IConfigScreenFactory.class,
                (modContainer, parent) -> new ConfigurationScreen(
                        modContainer,
                        parent,
                        EncantationConfigSectionScreen::new
                )
        );
        modEventBus.addListener(EncantationClient::onRegisterParticleProviders);
        modEventBus.addListener(EncantationClient::onRegisterClientReloadListeners);
        modEventBus.addListener(EncantationClient::onRegisterShaders);
        modEventBus.addListener(EncantationClient::onRegisterKeyMappings);
        modEventBus.addListener(EncantationClient::onRegisterRenderers);
        modEventBus.addListener(EncantationClient::onRegisterGuiLayers);
        modEventBus.addListener(EncantationClient::onConfigLoading);
        modEventBus.addListener(EncantationClient::onConfigReloading);
        NeoForge.EVENT_BUS.addListener(EncantationClient::onClientLoggingOut);
        NeoForge.EVENT_BUS.addListener(EncantationClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(EncantationClient::onScreenRenderPost);
        NeoForge.EVENT_BUS.addListener(EncantationClient::onAddAttributeTooltips);
        NeoForge.EVENT_BUS.addListener(EncantationClient::onItemTooltip);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, DurabilityTooltipHelper::onItemTooltip);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, HorizonDepthFogRenderer::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(SplineRailAnchorRenderer::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(RailPlacementPreviewRenderer::onRenderLevelStage);
        SyncConfigPayload.setClientSyncCallback(EncantationClient::invalidateCreativeTabsCache);
        SyncWeatherCloudPayload.setClientHandler(CloudNoiseManager::setSyncedWeather);
        SyncBloodMoonPayload.setClientHandler(BloodMoonManager::setClientSyncedState);
        SyncEndDragonPayload.setClientHandler(EndFlashManager::setServerSyncedDragonAlive);
        SyncSpawnAnimationPayload.setClientHandler(SpawnAnimationClientHandler::onSyncPayload);
        SpawnAnimationClientHandler.register();
        RailPlacementEvents.setClientSmoothCurveSupplier(RailPlacementPreviewRenderer::isSmoothCurveHeld);
        HighAltitudeWeatherHelper.setClientCloudHeightResolver(level ->
                level instanceof ClientLevel clientLevel ? clientLevel.effects().getCloudHeight() : null
        );
    }

    private static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!BrokenItemHelper.isBroken(stack, true)) {
            return;
        }
        List<Component> tooltip = event.getToolTip();
        Component brokenLine = Component.translatable("tooltip.encantation.broken_item").withStyle(ChatFormatting.RED);
        if (tooltip.isEmpty()) {
            tooltip.add(brokenLine);
        } else {
            tooltip.add(1, brokenLine);
        }
    }

    private static void onAddAttributeTooltips(AddAttributeTooltipsEvent event) {
        ItemStack stack = event.getStack();
        if (EncantationConfig.getEffectiveShovelExtraKnockbackEnabled() && EquipmentHandlingHelper.isShovel(stack)) {
            event.addTooltipLines(Component.translatable("tooltip.encantation.shovel_knockback").withStyle(ChatFormatting.BLUE));
        }
        if (EncantationConfig.getEffectiveHoeExtraReachEnabled() && EquipmentHandlingHelper.isHoe(stack)) {
            double reach = EncantationConfig.getEffectiveHoeAdditionalReach();
            if (reach > 1.0E-6D) {
                event.addTooltipLines(Component.translatable(
                        "tooltip.encantation.hoe_additional_reach",
                        EquipmentHandlingHelper.formatReachValue(reach)
                ).withStyle(ChatFormatting.BLUE));
            }
        }
        if (EncantationConfig.getEffectivePickaxeIgnoresArmorEnabled() && EquipmentHandlingHelper.isPickaxe(stack)) {
            event.addTooltipLines(Component.translatable("tooltip.encantation.pickaxe_pierces_armor").withStyle(ChatFormatting.BLUE));
        }
    }

    private static void invalidateCreativeTabsCache() {
        if (RenderSystem.isOnRenderThread()) {
            CreativeModeTabsAccessor.encantation$setCachedParameters(null);
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null) {
            minecraft.execute(() -> CreativeModeTabsAccessor.encantation$setCachedParameters(null));
        }
    }

    private static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof AnvilScreenExtension anvilScreen) {
            anvilScreen.encantation$renderReworkedTooltips(event.getGuiGraphics(), event.getMouseX(), event.getMouseY());
        }
    }

    private static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.WET_DROPLET_FALL.get(), WetDropletParticle.FallProvider::new);
        event.registerSpriteSet(ModParticles.WET_DROPLET_LAND.get(), WetDropletParticle.LandProvider::new);
        event.registerSpriteSet(ModParticles.RAIN_SPLASH.get(), BiomeRainSplashParticle.Provider::new);
    }

    private static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(BiomeRainTextureManager.INSTANCE);
        event.registerReloadListener(GradientCloudRenderer.INSTANCE);
        event.registerReloadListener(CelestialStarRenderer.INSTANCE);
    }

    private static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(
                    new ShaderInstance(
                            event.getResourceProvider(),
                            GradientCloudRenderer.SHADER_LOCATION,
                            DefaultVertexFormat.POSITION_COLOR
                    ),
                    GradientCloudRenderer::setShader
            );
        } catch (IOException ex) {
            Encantation.LOGGER.error("Failed to register gradient_clouds shader; falling back to vanilla clouds.", ex);
            GradientCloudRenderer.setShader(null);
        }

        try {
            event.registerShader(
                    new ShaderInstance(
                            event.getResourceProvider(),
                            CelestialStarRenderer.SHADER_LOCATION,
                            DefaultVertexFormat.POSITION_TEX_COLOR
                    ),
                    CelestialStarRenderer::setShader
            );
        } catch (IOException ex) {
            Encantation.LOGGER.error("Failed to register celestial_stars shader; falling back to vanilla stars.", ex);
            CelestialStarRenderer.setShader(null);
        }

        try {
            event.registerShader(
                    new ShaderInstance(
                            event.getResourceProvider(),
                            TwilightHorizonRenderer.SHADER_LOCATION,
                            DefaultVertexFormat.POSITION
                    ),
                    TwilightHorizonRenderer::setShader
            );
        } catch (IOException ex) {
            Encantation.LOGGER.error("Failed to register twilight_horizon shader; falling back to vanilla sunrise/sunset.", ex);
            TwilightHorizonRenderer.setShader(null);
        }

        try {
            event.registerShader(
                    new ShaderInstance(
                            event.getResourceProvider(),
                            HorizonDepthFogRenderer.SHADER_LOCATION,
                            DefaultVertexFormat.POSITION
                    ),
                    HorizonDepthFogRenderer::setShader
            );
        } catch (IOException ex) {
            Encantation.LOGGER.error("Failed to register horizon_depth_fog shader; falling back to directional horizon fog.", ex);
            HorizonDepthFogRenderer.setShader(null);
        }
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(OPEN_CLOUD_NOISE_KEY);
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.SPLINE_RAIL_ANCHOR_BE.get(), SplineRailAnchorRenderer::new);
    }

    private static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(
                VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "rail_placement_hud"),
                RailPlacementPreviewRenderer::renderHudOverlay
        );
    }

    private static void onConfigLoading(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == EncantationConfig.SPEC) {
            reloadClientConfigCaches();
        }
    }

    private static void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == EncantationConfig.SPEC) {
            reloadClientConfigCaches();
        }
    }

    private static void reloadClientConfigCaches() {
        CloudNoiseManager.reloadFromConfig();
        FogControlManager.reloadFromConfig();
        CelestialStarRenderer.reloadConfig();
        TwilightHorizonRenderer.reloadConfig();
        MoonPhaseLightHelper.reloadConfig();
        DimensionLightingConfig.reloadConfig();
        EndFlashManager.reloadConfig();
        invalidateCreativeTabsCache();
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof AnvilScreenExtension anvilScreen) {
            anvilScreen.encantation$tickReworkedHints();
        }
        EndFlashManager.onClientTick(minecraft.level, minecraft.gameRenderer.getMainCamera());
        if (minecraft.level == null || !minecraft.isPaused()) {
            WaterLightFogTracker.onClientTick(minecraft.level, minecraft.gameRenderer.getMainCamera());
            HorizonDepthFogRenderer.onClientTick(minecraft.level, minecraft.gameRenderer.getMainCamera());
            SunVisibilityTracker.onClientTick(
                    minecraft.level,
                    minecraft.gameRenderer.getMainCamera(),
                    minecraft.gameRenderer.getRenderDistance()
            );
            com.encantation.client.render.CaveSkyOcclusionTracker.onClientTick(
                    minecraft.level,
                    minecraft.gameRenderer.getMainCamera(),
                    minecraft.gameRenderer.getRenderDistance()
            );
            FogControlManager.onClientTick(
                    minecraft.level,
                    minecraft.gameRenderer.getMainCamera(),
                    minecraft.gameRenderer.getRenderDistance()
            );
            RailPlacementPreviewRenderer.clientTick();
        }
        if (minecraft.level == null) {
            return;
        }
        if (BloodMoonManager.updateClientWaterTint(minecraft.level)) {
            if (minecraft.level instanceof BloodMoonWaterTintCache waterTintCache) {
                waterTintCache.encantation$invalidateWaterTintCache();
            }
            if (minecraft.levelRenderer instanceof BloodMoonSectionReloader reloader) {
                reloader.encantation$scheduleWaterSectionReload();
            }
        } else if (minecraft.levelRenderer instanceof BloodMoonSectionReloader reloader) {
            if (minecraft.level.dimension() != Level.OVERWORLD) {
                reloader.encantation$clearBloodMoonSectionReload();
            } else {
                reloader.encantation$tickBloodMoonSectionReload();
            }
        }
        while (OPEN_CLOUD_NOISE_KEY.consumeClick()) {
            if (minecraft.screen == null) {
                minecraft.setScreen(new CloudNoiseScreen());
            } else if (minecraft.screen instanceof CloudNoiseScreen) {
                minecraft.screen.onClose();
            }
        }
    }

    private static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        EncantationConfig.clearServerSync();
        invalidateCreativeTabsCache();
        CloudNoiseManager.clearSyncedWeather();
        FogControlManager.resetTransientState();
        WaterLightFogTracker.reset();
        HorizonDepthFogRenderer.reset();
        SunVisibilityTracker.reset();
        com.encantation.client.render.CaveSkyOcclusionTracker.reset();
        EndFlashManager.reset();
        EndFlashManager.clearServerSyncedDragonAlive();
        BloodMoonManager.clearClientSyncedState();
        RailPlacementSession.clearClientSelection();
        RailPlacementPreviewRenderer.resetPreview();
        SpawnAnimationClientHandler.clearTransientState();
        com.encantation.rail.SplineRailAnchorBlockEntity.clearClientSpatialIndexes();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.levelRenderer instanceof BloodMoonSectionReloader reloader) {
            reloader.encantation$clearBloodMoonSectionReload();
        }
    }
}
