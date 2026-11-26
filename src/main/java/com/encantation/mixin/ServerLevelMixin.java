package com.encantation.mixin;

import com.encantation.weather.DailyWeatherManager;
import com.encantation.weather.HighAltitudeWeatherHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.storage.ServerLevelData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    @Shadow
    @Final
    private ServerLevelData serverLevelData;

    @WrapOperation(
            method = "advanceWeatherCycle",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"
            )
    )
    private boolean encantation$useDailyWeatherCycle(
            GameRules gameRules,
            GameRules.Key<GameRules.BooleanValue> key,
            Operation<Boolean> original
    ) {
        if (key != GameRules.RULE_WEATHER_CYCLE) {
            return original.call(gameRules, key);
        }
        boolean weatherCycleEnabled = original.call(gameRules, key);
        ServerLevel self = (ServerLevel) (Object) this;
        if (!DailyWeatherManager.isActiveFor(self)) {
            if (self.dimension() == Level.OVERWORLD) {
                DailyWeatherManager.syncCloudCoverageState(self);
            }
            return weatherCycleEnabled;
        }
        if (weatherCycleEnabled) {
            DailyWeatherManager.tickWeather(self, this.serverLevelData);
        } else {
            DailyWeatherManager.syncCloudCoverageState(self);
        }
        return false;
    }

    @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;resetWeatherCycle()V"
            )
    )
    private void encantation$preventSleepWeatherReset(ServerLevel instance, Operation<Void> original) {
        if (DailyWeatherManager.isActiveFor(instance)) {
            return;
        }
        original.call(instance);
        if (instance.dimension() == Level.OVERWORLD) {
            DailyWeatherManager.onVanillaWeatherReset(instance);
        }
    }

    @Inject(method = "setWeatherParameters", at = @At("HEAD"))
    private void encantation$trackExternalWeatherOverride(
            int clearTime,
            int weatherTime,
            boolean isRaining,
            boolean isThundering,
            CallbackInfo ci
    ) {
        if (DailyWeatherManager.isSuppressingExternalWeatherHook()) {
            return;
        }
        ServerLevel self = (ServerLevel) (Object) this;
        if (DailyWeatherManager.isActiveFor(self)) {
            DailyWeatherManager.onExternalWeatherChange(self, clearTime, weatherTime, isRaining, isThundering);
        } else if (self.dimension() == Level.OVERWORLD) {
            DailyWeatherManager.onExternalWeatherStreakUpdate(self, isRaining, isThundering);
        }
    }

    @WrapOperation(
            method = "tickPrecipitation",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/Biome;shouldSnow(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"
            )
    )
    private boolean encantation$allowSnowAboveClouds(
            Biome biome,
            LevelReader levelReader,
            BlockPos pos,
            Operation<Boolean> original
    ) {
        if (original.call(biome, levelReader, pos)) {
            return true;
        }
        return HighAltitudeWeatherHelper.canSnowAboveClouds((ServerLevel) (Object) this, biome, pos);
    }

    @WrapOperation(
            method = "tickPrecipitation",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"
            )
    )
    private Biome.Precipitation encantation$resolveHighAltitudePrecipitation(
            Biome biome,
            BlockPos pos,
            Operation<Biome.Precipitation> original
    ) {
        Biome.Precipitation basePrecipitation = original.call(biome, pos);
        ServerLevel self = (ServerLevel) (Object) this;
        if (!HighAltitudeWeatherHelper.isEnabled(self)) {
            return basePrecipitation;
        }
        return HighAltitudeWeatherHelper.resolvePrecipitation(self, pos, basePrecipitation);
    }
}
