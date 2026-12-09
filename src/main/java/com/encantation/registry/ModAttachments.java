package com.encantation.registry;

import com.encantation.Encantation;
import com.encantation.soil.FarmlandHydrationData;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public final class ModAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Encantation.MODID);

    public static final Supplier<AttachmentType<Integer>> WET_TICKS = ATTACHMENT_TYPES.register(
            "wet_ticks",
            () -> AttachmentType.builder(() -> 0)
                    .serialize(Codec.INT, ticks -> ticks > 0)
                    .build()
    );

    public static final Supplier<AttachmentType<Boolean>> IS_WET = ATTACHMENT_TYPES.register(
            "is_wet",
            () -> AttachmentType.builder(() -> false)
                    .sync(ByteBufCodecs.BOOL)
                    .build()
    );

    public static final Supplier<AttachmentType<Integer>> EXTINGUISH_GRACE_TICK = ATTACHMENT_TYPES.register(
            "extinguish_grace_tick",
            () -> AttachmentType.builder(() -> Integer.MIN_VALUE)
                    .build()
    );

    public static final Supplier<AttachmentType<DryingCache>> DRYING_CACHE = ATTACHMENT_TYPES.register(
            "drying_cache",
            () -> AttachmentType.builder(DryingCache::new)
                    .build()
    );

    public static final Supplier<AttachmentType<PendingSignEdit>> PENDING_SIGN_EDIT = ATTACHMENT_TYPES.register(
            "pending_sign_edit",
            () -> AttachmentType.builder(PendingSignEdit::new)
                    .build()
    );

    public static final Supplier<AttachmentType<Long>> MILK_COOLDOWN_UNTIL = ATTACHMENT_TYPES.register(
            "milk_cooldown_until",
            () -> AttachmentType.builder(() -> 0L)
                    .serialize(Codec.LONG, until -> until > 0L)
                    .sync(ByteBufCodecs.VAR_LONG)
                    .build()
    );

    public static final Supplier<AttachmentType<FarmlandHydrationData>> FARMLAND_HYDRATION = ATTACHMENT_TYPES.register(
            "farmland_hydration",
            () -> AttachmentType.builder(() -> new FarmlandHydrationData())
                    .serialize(FarmlandHydrationData.CODEC, data -> !data.isEmpty())
                    .build()
    );

    public static final Supplier<AttachmentType<Boolean>> WATER_CLOUD = ATTACHMENT_TYPES.register(
            "water_cloud",
            () -> AttachmentType.builder(() -> false)
                    .serialize(Codec.BOOL, Boolean::booleanValue)
                    .build()
    );

    public static final Supplier<AttachmentType<com.encantation.spawning.SpawnAnimationState>> SPAWN_ANIMATION = ATTACHMENT_TYPES.register(
            "spawn_animation",
            () -> AttachmentType.builder(com.encantation.spawning.SpawnAnimationState::new)
                    .serialize(
                            com.encantation.spawning.SpawnAnimationState.CODEC,
                            com.encantation.spawning.SpawnAnimationState::isActive
                    )
                    .build()
    );

    private ModAttachments() {
    }

    public static final class DryingCache {
        public ResourceKey<Level> lastDimension = null;
        public int lastCheckTick = Integer.MIN_VALUE;
        public long lastBlockPos = Long.MIN_VALUE;
        public boolean nearDrying = false;
    }

    public static final class PendingSignEdit {
        public ResourceKey<Level> dimension = null;
        public BlockPos pos = null;
        public boolean frontText = true;
        public InteractionHand hand = null;

        public void clear() {
            this.dimension = null;
            this.pos = null;
            this.hand = null;
        }
    }
}
