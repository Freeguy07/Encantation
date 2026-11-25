package com.encantation.weather;

import com.encantation.Encantation;
import com.encantation.config.EncantationConfig;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.TimeArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class WeatherForecastCommand {
    private static final int DEFAULT_DURATION = -1;

    private WeatherForecastCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("weather")
                        .then(Commands.literal("forecast")
                                .requires(WeatherForecastCommand::hasForecastPermission)
                                .executes(context -> execute(context.getSource())))
                        .then(Commands.literal("sunny")
                                .requires(source -> source.hasPermission(2))
                                .executes(context -> executeSetCustomWeather(
                                        context.getSource(),
                                        WeatherType.SUNNY,
                                        DEFAULT_DURATION,
                                        "encantation.command.weather.set.sunny"
                                ))
                                .then(Commands.argument("duration", TimeArgument.time(1))
                                        .executes(context -> executeSetCustomWeather(
                                                context.getSource(),
                                                WeatherType.SUNNY,
                                                IntegerArgumentType.getInteger(context, "duration"),
                                                "encantation.command.weather.set.sunny"
                                        ))))
                        .then(Commands.literal("cloudy")
                                .requires(source -> source.hasPermission(2))
                                .executes(context -> executeSetCustomWeather(
                                        context.getSource(),
                                        WeatherType.CLOUDY,
                                        DEFAULT_DURATION,
                                        "encantation.command.weather.set.cloudy"
                                ))
                                .then(Commands.argument("duration", TimeArgument.time(1))
                                        .executes(context -> executeSetCustomWeather(
                                                context.getSource(),
                                                WeatherType.CLOUDY,
                                                IntegerArgumentType.getInteger(context, "duration"),
                                                "encantation.command.weather.set.cloudy"
                                        ))))
        );
    }

    private static int executeSetCustomWeather(
            CommandSourceStack source,
            WeatherType weather,
            int requestedDuration,
            String feedbackKey
    ) {
        ServerLevel overworld = source.getServer().overworld();
        int duration;
        if (requestedDuration != DEFAULT_DURATION) {
            duration = requestedDuration;
        } else if (EncantationConfig.getLocalDailyWeatherCycleEnabled()) {
            duration = DailyWeatherManager.getRemainingDayTicks(overworld.getDayTime());
        } else {
            duration = ServerLevel.RAIN_DELAY.sample(overworld.getRandom());
        }
        DailyWeatherManager.setCustomWeatherOverride(overworld, weather, duration);
        source.sendSuccess(() -> Component.translatable(feedbackKey), true);
        return duration;
    }

    public static boolean hasForecastPermission(CommandSourceStack source) {
        return source.hasPermission(EncantationConfig.getLocalWeatherForecastPermissionLevel());
    }

    public static boolean canAccessWeatherRootForForecast(CommandSourceStack source) {
        return EncantationConfig.getLocalDailyWeatherCycleEnabled() && hasForecastPermission(source);
    }

    public static int execute(CommandSourceStack source) {
        if (!EncantationConfig.getLocalDailyWeatherCycleEnabled()) {
            source.sendFailure(Component.translatable("encantation.command.weather.forecast.disabled"));
            return 0;
        }

        ServerLevel overworld = source.getServer().overworld();
        DailyWeatherManager.ForecastSnapshot snapshot = DailyWeatherManager.peekForecast(overworld);

        MutableComponent message = Component.translatable(
                "encantation.command.weather.forecast.header",
                snapshot.upcomingDays().size()
        );

        message.append("\n");
        if (snapshot.todayOverridden()) {
            message.append(Component.translatable(
                    "encantation.command.weather.forecast.today_override",
                    snapshot.currentDay(),
                    snapshot.actualToday().displayName(),
                    snapshot.scheduledToday().displayName()
            ));
        } else {
            message.append(Component.translatable(
                    "encantation.command.weather.forecast.today",
                    snapshot.currentDay(),
                    snapshot.actualToday().displayName()
            ));
        }

        for (DailyWeatherManager.ForecastDay day : snapshot.upcomingDays()) {
            message.append("\n");
            if (day.overrideWeather() != null && day.overrideWeather() != day.scheduledWeather()) {
                message.append(Component.translatable(
                        "encantation.command.weather.forecast.day_override",
                        day.day(),
                        day.offset(),
                        day.overrideWeather().displayName(),
                        day.scheduledWeather().displayName()
                ));
            } else {
                message.append(Component.translatable(
                        "encantation.command.weather.forecast.day",
                        day.day(),
                        day.offset(),
                        day.scheduledWeather().displayName()
                ));
            }
        }

        if (!snapshot.weatherCycleEnabled()) {
            message.append("\n");
            message.append(Component.translatable("encantation.command.weather.forecast.cycle_paused"));
        }

        source.sendSuccess(() -> message, false);
        return snapshot.upcomingDays().size();
    }
}
