package com.encantation.mixin.client;

import com.encantation.bloodmoon.BloodMoonHelper;
import com.encantation.bloodmoon.BloodMoonManager;
import com.encantation.client.render.BloodMoonWaterTintCache;
import com.encantation.client.render.MoonPhaseLightHelper;
import com.encantation.client.render.SmoothCelestialTimeAccess;
import com.encantation.client.render.SmoothCelestialTimeMath;
import com.encantation.config.EncantationConfig;
import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import net.minecraft.client.color.block.BlockTintCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.WritableLevelData;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Supplier;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin extends Level implements BloodMoonWaterTintCache, SmoothCelestialTimeAccess {
    @Shadow
    @Final
    private Object2ObjectArrayMap<ColorResolver, BlockTintCache> tintCaches;

    @Unique
    private final SmoothCelestialTimeMath.Smoother encantation$smoothCelestialTime =
            new SmoothCelestialTimeMath.Smoother();

    @Unique
    private boolean encantation$inTickTime;

    protected ClientLevelMixin(
            WritableLevelData levelData,
            ResourceKey<Level> dimension,
            RegistryAccess registryAccess,
            Holder<DimensionType> dimensionTypeRegistration,
            Supplier<ProfilerFiller> profiler,
            boolean isClientSide,
            boolean isDebug,
            long biomeZoomSeed,
            int maxChainedNeighborUpdates
    ) {
        super(
                levelData,
                dimension,
                registryAccess,
                dimensionTypeRegistration,
                profiler,
                isClientSide,
                isDebug,
                biomeZoomSeed,
                maxChainedNeighborUpdates
        );
    }

    @Override
    public void encantation$invalidateWaterTintCache() {
        BlockTintCache waterCache = this.tintCaches.get(BiomeColors.WATER_COLOR_RESOLVER);
        if (waterCache != null) {
            waterCache.invalidateAll();
        }
    }

    @Inject(method = "tickTime", at = @At("HEAD"))
    private void encantation$beginTickTime(CallbackInfo ci) {
        this.encantation$inTickTime = true;
    }

    @Inject(method = "tickTime", at = @At("RETURN"))
    private void encantation$endTickTime(CallbackInfo ci) {
        this.encantation$inTickTime = false;
        this.encantation$smoothCelestialTime.onClientTick(
                this.getDayTime(),
                this.getDayTimeFraction(),
                this.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT),
                this.getDayTimePerTick()
        );
    }

    @Inject(method = "setDayTime", at = @At("TAIL"))
    private void encantation$onExternalSetDayTime(long time, CallbackInfo ci) {
        if (!this.encantation$inTickTime) {
            this.encantation$smoothCelestialTime.onExternalSync(
                    this.getDayTime(),
                    this.getDayTimeFraction(),
                    this.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT),
                    this.getDayTimePerTick()
            );
        }
    }

    @Override
    public float getTimeOfDay(float partialTick) {
        if (!EncantationConfig.getLocalSmoothCelestialTimeEnabled()
                || this.dimensionType().hasFixedTime()) {
            return super.getTimeOfDay(partialTick);
        }
        return this.encantation$smoothCelestialTime.getTimeOfDay(
                this.getDayTime(),
                this.getDayTimeFraction(),
                this.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT),
                this.getDayTimePerTick(),
                partialTick
        );
    }

    @Override
    public long encantation$getSmoothDayTimeWhole(float partialTick) {
        return this.encantation$smoothCelestialTime.getVisualWholeTicks(
                this.getDayTime(),
                this.getDayTimeFraction(),
                this.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT),
                this.getDayTimePerTick(),
                partialTick
        );
    }

    @Override
    public double encantation$getSmoothDayTimeFraction(float partialTick) {
        return this.encantation$smoothCelestialTime.getVisualFracTicks(
                this.getDayTime(),
                this.getDayTimeFraction(),
                this.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT),
                this.getDayTimePerTick(),
                partialTick
        );
    }

    @Override
    public double encantation$getSmoothTimeOfDayTicks(float partialTick) {
        return this.encantation$smoothCelestialTime.getWrappedTimeOfDayTicks(
                this.getDayTime(),
                this.getDayTimeFraction(),
                this.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT),
                this.getDayTimePerTick(),
                partialTick
        );
    }

    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void encantation$tintSkyColorOnBloodMoon(Vec3 pos, float partialTick, CallbackInfoReturnable<Vec3> cir) {
        ClientLevel self = (ClientLevel) (Object) this;
        float intensity = BloodMoonManager.getClientIntensity(self, partialTick);
        if (intensity > 0.0F) {
            cir.setReturnValue(BloodMoonHelper.applySkyColorTint(cir.getReturnValue(), intensity));
        }
    }

    @Inject(method = "getCloudColor", at = @At("RETURN"), cancellable = true)
    private void encantation$tintCloudColorOnBloodMoon(float partialTick, CallbackInfoReturnable<Vec3> cir) {
        ClientLevel self = (ClientLevel) (Object) this;
        Vec3 color = cir.getReturnValue();
        boolean modified = false;

        float intensity = BloodMoonManager.getClientIntensity(self, partialTick);
        float nightScale = MoonPhaseLightHelper.getClientNightScale(self, partialTick, intensity);
        if (nightScale < 1.0F) {
            color = color.scale(nightScale);
            modified = true;
        }

        if (intensity > 0.0F) {
            color = BloodMoonHelper.applyCloudColorTint(color, intensity);
            modified = true;
        }

        if (modified) {
            cir.setReturnValue(color);
        }
    }

    @Inject(method = "calculateBlockTint", at = @At("RETURN"), cancellable = true)
    private void encantation$tintWaterColorOnBloodMoon(
            BlockPos blockPos,
            ColorResolver colorResolver,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (colorResolver != BiomeColors.WATER_COLOR_RESOLVER) {
            return;
        }
        ClientLevel self = (ClientLevel) (Object) this;
        float waterTint = BloodMoonManager.getClientWaterTintFactor(self);
        if (waterTint > 0.0F) {
            cir.setReturnValue(BloodMoonHelper.applyWaterColorTint(cir.getReturnValueI(), waterTint));
        }
    }
}
