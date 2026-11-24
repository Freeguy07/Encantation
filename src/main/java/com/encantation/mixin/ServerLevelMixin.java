package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.weather.DailyWeatherManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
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
        boolean weatherCycleEnabled = original.call(gameRules, key);
        if (!EncantationConfig.getLocalDailyWeatherCycleEnabled()) {
            return weatherCycleEnabled;
        }
        ServerLevel self = (ServerLevel) (Object) this;
        if (weatherCycleEnabled && self.dimension() == Level.OVERWORLD) {
            DailyWeatherManager.tickWeather(self, this.serverLevelData);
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
        if (EncantationConfig.getLocalDailyWeatherCycleEnabled() && instance.dimension() == Level.OVERWORLD) {
            return;
        }
        original.call(instance);
    }

    @Inject(method = "setWeatherParameters", at = @At("HEAD"))
    private void encantation$trackExternalWeatherOverride(
            int clearTime,
            int weatherTime,
            boolean isRaining,
            boolean isThundering,
            CallbackInfo ci
    ) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (EncantationConfig.getLocalDailyWeatherCycleEnabled() && self.dimension() == Level.OVERWORLD) {
            DailyWeatherManager.onExternalWeatherChange(self, clearTime, weatherTime, isRaining, isThundering);
        }
    }
}
