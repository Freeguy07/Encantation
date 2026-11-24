package com.encantation.mixin;

import com.encantation.config.EncantationConfig;
import com.encantation.weather.DailyWeatherManager;
import com.encantation.weather.WeatherForecastCommand;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.commands.WeatherCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.valueproviders.IntProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

@Mixin(WeatherCommand.class)
public abstract class WeatherCommandMixin {
    @Unique
    private static final ThreadLocal<Predicate<CommandSourceStack>> ENCANTATION$CAPTURED_ROOT_PREDICATE =
            new ThreadLocal<>();

    @WrapOperation(
            method = "register",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/brigadier/builder/LiteralArgumentBuilder;requires(Ljava/util/function/Predicate;)Lcom/mojang/brigadier/builder/ArgumentBuilder;"
            )
    )
    private static ArgumentBuilder<CommandSourceStack, ?> encantation$relaxWeatherRootPermission(
            LiteralArgumentBuilder<CommandSourceStack> builder,
            Predicate<CommandSourceStack> originalPredicate,
            Operation<ArgumentBuilder<CommandSourceStack, ?>> original
    ) {
        ENCANTATION$CAPTURED_ROOT_PREDICATE.set(originalPredicate);
        Predicate<CommandSourceStack> combined = source ->
                originalPredicate.test(source)
                        || (EncantationConfig.getLocalDailyWeatherCycleEnabled()
                                && source.hasPermission(EncantationConfig.getLocalWeatherForecastPermissionLevel()));
        return original.call(builder, combined);
    }

    @WrapOperation(
            method = "register",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/commands/Commands;literal(Ljava/lang/String;)Lcom/mojang/brigadier/builder/LiteralArgumentBuilder;"
            )
    )
    private static LiteralArgumentBuilder<CommandSourceStack> encantation$guardWeatherSubcommands(
            String name,
            Operation<LiteralArgumentBuilder<CommandSourceStack>> original
    ) {
        LiteralArgumentBuilder<CommandSourceStack> literal = original.call(name);
        if ("clear".equals(name) || "rain".equals(name) || "thunder".equals(name)) {
            Predicate<CommandSourceStack> captured = ENCANTATION$CAPTURED_ROOT_PREDICATE.get();
            literal.requires(captured != null ? captured : source -> source.hasPermission(2));
        }
        return literal;
    }

    @WrapOperation(
            method = "register",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/brigadier/CommandDispatcher;register(Lcom/mojang/brigadier/builder/LiteralArgumentBuilder;)Lcom/mojang/brigadier/tree/LiteralCommandNode;"
            )
    )
    private static LiteralCommandNode<CommandSourceStack> encantation$addForecastSubcommand(
            CommandDispatcher<CommandSourceStack> dispatcher,
            LiteralArgumentBuilder<CommandSourceStack> builder,
            Operation<LiteralCommandNode<CommandSourceStack>> original
    ) {
        try {
            builder.then(Commands.literal("forecast")
                    .requires(source -> source.hasPermission(EncantationConfig.getLocalWeatherForecastPermissionLevel()))
                    .executes(context -> WeatherForecastCommand.execute(context.getSource())));
            return original.call(dispatcher, builder);
        } finally {
            ENCANTATION$CAPTURED_ROOT_PREDICATE.remove();
        }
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
