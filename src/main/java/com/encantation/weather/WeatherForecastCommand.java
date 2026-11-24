package com.encantation.weather;

import com.encantation.config.EncantationConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;

public final class WeatherForecastCommand {
    private WeatherForecastCommand() {
    }

    public static int execute(CommandSourceStack source) {
        if (!EncantationConfig.getLocalDailyWeatherCycleEnabled()) {
            source.sendFailure(Component.translatable("encantation.command.weather.forecast.disabled"));
            return 0;
        }

        ServerLevel overworld = source.getServer().overworld();
        DailyWeatherManager.ForecastSnapshot snapshot = DailyWeatherManager.getForecast(overworld);

        MutableComponent message = Component.translatable(
                "encantation.command.weather.forecast.header",
                snapshot.upcomingDays().size()
        ).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);

        message.append("\n");
        if (snapshot.todayOverridden()) {
            message.append(Component.translatable(
                    "encantation.command.weather.forecast.today_override",
                    snapshot.currentDay(),
                    snapshot.actualToday().displayName(),
                    snapshot.scheduledToday().displayName()
            ).withStyle(ChatFormatting.WHITE));
        } else {
            message.append(Component.translatable(
                    "encantation.command.weather.forecast.today",
                    snapshot.currentDay(),
                    snapshot.actualToday().displayName()
            ).withStyle(ChatFormatting.WHITE));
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
                ).withStyle(ChatFormatting.GRAY));
            } else {
                message.append(Component.translatable(
                        "encantation.command.weather.forecast.day",
                        day.day(),
                        day.offset(),
                        day.scheduledWeather().displayName()
                ).withStyle(ChatFormatting.GRAY));
            }
        }

        if (!snapshot.weatherCycleEnabled()) {
            message.append("\n");
            message.append(Component.translatable("encantation.command.weather.forecast.cycle_paused")
                    .withStyle(ChatFormatting.YELLOW, ChatFormatting.ITALIC));
        }

        source.sendSuccess(() -> message, false);
        return snapshot.upcomingDays().size();
    }
}
