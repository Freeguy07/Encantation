package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.weather.DailyWeatherManager;
import com.encantation.weather.WeatherCommandHelper;
import com.encantation.weather.WeatherForecastCommand;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.WeatherCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.valueproviders.IntProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WeatherCommand.class)
public abstract class WeatherCommandMixin {
    @WrapOperation(
            method = "register",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/brigadier/CommandDispatcher;register(Lcom/mojang/brigadier/builder/LiteralArgumentBuilder;)Lcom/mojang/brigadier/tree/LiteralCommandNode;"
            )
    )
    private static LiteralCommandNode<CommandSourceStack> encantation$relaxWeatherRootForForecast(
            CommandDispatcher<CommandSourceStack> dispatcher,
            LiteralArgumentBuilder<CommandSourceStack> builder,
            Operation<LiteralCommandNode<CommandSourceStack>> original
    ) {
        LiteralArgumentBuilder<CommandSourceStack> rebuilt = WeatherCommandHelper.relaxRootAndGuardChildren(
                builder,
                WeatherForecastCommand::canAccessWeatherRootForForecast
        );
        return original.call(dispatcher, rebuilt);
    }

    @Inject(method = "getDuration", at = @At("HEAD"), cancellable = true)
    private static void encantation$useRemainingDayDuration(
            CommandSourceStack source,
            int time,
            IntProvider timeProvider,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (time == -1 && EncantationConfig.getLocalDailyWeatherCycleEnabled()) {
            ServerLevel overworld = source.getServer().overworld();
            cir.setReturnValue(DailyWeatherManager.getRemainingDayTicks(overworld.getDayTime()));
        }
    }
}
