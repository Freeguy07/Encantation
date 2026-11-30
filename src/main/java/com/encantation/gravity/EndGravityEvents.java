package com.encantation.gravity;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages transient lunar gravity, safe fall distance, and fall damage multiplier
 * {@link AttributeModifier}s on all {@link LivingEntity} instances in The End.
 *
 * <p>Because modifiers are strictly transient, leaving The End, disabling the config,
 * or uninstalling the mod leaves zero persistent attribute data on players or mobs.
 */
public final class EndGravityEvents {
    public static final ResourceLocation MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "end_low_gravity");

    private static final double MODIFIER_EPSILON = 1.0E-6D;
    private static final AtomicInteger CONFIG_VERSION = new AtomicInteger(0);
    private static int lastAppliedServerConfigVersion = CONFIG_VERSION.get();

    private EndGravityEvents() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EndGravityEvents::onEntityJoinLevel);
        NeoForge.EVENT_BUS.addListener(EndGravityEvents::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(EndGravityEvents::onPlayerRespawn);
        NeoForge.EVENT_BUS.addListener(EndGravityEvents::onPlayerChangedDimension);
        NeoForge.EVENT_BUS.addListener(EndGravityEvents::onServerTickPost);
    }

    public static void markConfigDirty() {
        CONFIG_VERSION.incrementAndGet();
    }

    private static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof LivingEntity living) {
            syncLivingEntity(living);
        }
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            syncLivingEntity(event.getEntity());
        }
    }

    private static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            syncLivingEntity(event.getEntity());
        }
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            syncLivingEntity(event.getEntity());
        }
    }

    private static void onServerTickPost(ServerTickEvent.Post event) {
        int currentVersion = CONFIG_VERSION.get();
        if (currentVersion == lastAppliedServerConfigVersion) {
            return;
        }
        lastAppliedServerConfigVersion = currentVersion;
        MinecraftServer server = event.getServer();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof LivingEntity living) {
                    syncLivingEntity(living);
                }
            }
        }
    }

    public static void syncLivingEntity(LivingEntity entity) {
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        if (EndGravityMath.isEndDimension(entity.level())) {
            double multiplier = EncantationConfig.getEffectiveEndGravityMultiplier(false);
            if (multiplier < EndGravityMath.MAX_GRAVITY_MULTIPLIER - MODIFIER_EPSILON) {
                applyOrUpdateTransient(entity, Attributes.GRAVITY, EndGravityMath.gravityAttributeModifierAmount(multiplier));
                applyOrUpdateTransient(entity, Attributes.SAFE_FALL_DISTANCE, EndGravityMath.safeFallDistanceModifierAmount(multiplier));
                applyOrUpdateTransient(entity, Attributes.FALL_DAMAGE_MULTIPLIER, EndGravityMath.fallDamageMultiplierModifierAmount(multiplier));
                return;
            }
        }
        removeModifier(entity, Attributes.GRAVITY);
        removeModifier(entity, Attributes.SAFE_FALL_DISTANCE);
        removeModifier(entity, Attributes.FALL_DAMAGE_MULTIPLIER);
    }

    private static void applyOrUpdateTransient(LivingEntity entity, Holder<Attribute> attribute, double amount) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(MODIFIER_ID);
        if (existing != null
                && existing.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
                && Math.abs(existing.amount() - amount) <= MODIFIER_EPSILON) {
            return;
        }
        instance.addOrUpdateTransientModifier(
                new AttributeModifier(MODIFIER_ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
        );
    }

    private static void removeModifier(LivingEntity entity, Holder<Attribute> attribute) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null && instance.hasModifier(MODIFIER_ID)) {
            instance.removeModifier(MODIFIER_ID);
        }
    }
}
