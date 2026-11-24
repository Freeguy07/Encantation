package com.encantation.weather;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WeatherCommandHelperTest {
    private record TestSource(int permissionLevel) {
        boolean hasPermission(int level) {
            return this.permissionLevel >= level;
        }
    }

    @Test
    void relaxesWeatherRootForForecastWhileGuardingVanillaSubcommands() throws Exception {
        AtomicBoolean cycleEnabled = new AtomicBoolean(true);
        CommandDispatcher<TestSource> dispatcher = new CommandDispatcher<>();

        LiteralArgumentBuilder<TestSource> vanillaWeather = LiteralArgumentBuilder.<TestSource>literal("weather")
                .requires(source -> source.hasPermission(2))
                .then(LiteralArgumentBuilder.<TestSource>literal("clear")
                        .executes(ctx -> 1)
                        .then(RequiredArgumentBuilder.<TestSource, Integer>argument("duration", IntegerArgumentType.integer(1))
                                .executes(ctx -> 10)))
                .then(LiteralArgumentBuilder.<TestSource>literal("rain")
                        .executes(ctx -> 2)
                        .then(RequiredArgumentBuilder.<TestSource, Integer>argument("duration", IntegerArgumentType.integer(1))
                                .executes(ctx -> 20)))
                .then(LiteralArgumentBuilder.<TestSource>literal("thunder")
                        .executes(ctx -> 3));

        LiteralArgumentBuilder<TestSource> rebuilt = WeatherCommandHelper.relaxRootAndGuardChildren(
                vanillaWeather,
                source -> cycleEnabled.get() && source.hasPermission(0)
        );
        dispatcher.register(rebuilt);

        // Simulates RegisterCommandsEvent registering /weather forecast onto the existing root
        dispatcher.register(
                LiteralArgumentBuilder.<TestSource>literal("weather")
                        .then(LiteralArgumentBuilder.<TestSource>literal("forecast")
                                .requires(source -> source.hasPermission(0))
                                .executes(ctx -> 99))
        );

        TestSource player = new TestSource(0);
        TestSource op = new TestSource(2);

        // Non-op can run forecast, but cannot run clear/rain/thunder (with or without arguments)
        assertEquals(99, dispatcher.execute("weather forecast", player));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("weather clear", player));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("weather clear 100", player));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("weather rain", player));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("weather rain 100", player));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("weather thunder", player));

        // Op can run everything
        assertEquals(1, dispatcher.execute("weather clear", op));
        assertEquals(10, dispatcher.execute("weather clear 100", op));
        assertEquals(2, dispatcher.execute("weather rain", op));
        assertEquals(20, dispatcher.execute("weather rain 100", op));
        assertEquals(3, dispatcher.execute("weather thunder", op));
        assertEquals(99, dispatcher.execute("weather forecast", op));

        // When daily weather cycle is disabled, non-op loses access to /weather entirely while op keeps forecast
        cycleEnabled.set(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("weather forecast", player));
        assertEquals(99, dispatcher.execute("weather forecast", op));
    }
}
