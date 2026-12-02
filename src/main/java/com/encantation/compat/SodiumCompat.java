package com.encantation.compat;

import com.encantation.Encantation;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Reflection-based compatibility queries for Sodium client runtime options with zero compile-time dependency.
 */
public final class SodiumCompat {
    private static final String SODIUM_MOD_ID = "sodium";
    private static final String SODIUM_CLIENT_MOD_CLASS = "net.caffeinemc.mods.sodium.client.SodiumClientMod";

    private static volatile Boolean sodiumLoaded;
    @Nullable
    private static WeatherQualityReflection weatherReflection;
    private static boolean weatherReflectionFailed;

    private SodiumCompat() {
    }

    public static boolean isSodiumLoaded() {
        Boolean cached = sodiumLoaded;
        if (cached != null) {
            return cached;
        }
        ModList modList = ModList.get();
        if (modList != null) {
            boolean loaded = modList.isLoaded(SODIUM_MOD_ID);
            sodiumLoaded = loaded;
            return loaded;
        }
        return false;
    }

    /**
     * Evaluates Sodium's independent Weather Quality setting when Sodium is installed,
     * falling back to {@link Minecraft#useFancyGraphics()} otherwise.
     */
    public static boolean isFancyWeather() {
        if (!isSodiumLoaded() || weatherReflectionFailed) {
            return Minecraft.useFancyGraphics();
        }
        try {
            WeatherQualityReflection ref = getOrInitWeatherReflection();
            Object sodiumOptions = ref.optionsMethod.invoke(null);
            Object qualitySettings = ref.qualityField.get(sodiumOptions);
            Object weatherQuality = ref.weatherQualityField.get(qualitySettings);
            GraphicsStatus graphicsMode = Minecraft.getInstance().options.graphicsMode().get();
            Object result = ref.isFancyMethod.invoke(weatherQuality, graphicsMode);
            if (result instanceof Boolean fancy) {
                return fancy;
            }
        } catch (Throwable ex) {
            weatherReflectionFailed = true;
            Encantation.LOGGER.warn("Failed to query Sodium weather quality option; falling back to vanilla graphics mode.", ex);
        }
        return Minecraft.useFancyGraphics();
    }

    private static WeatherQualityReflection getOrInitWeatherReflection() throws Exception {
        WeatherQualityReflection ref = weatherReflection;
        if (ref == null) {
            ref = new WeatherQualityReflection();
            weatherReflection = ref;
        }
        return ref;
    }

    private static final class WeatherQualityReflection {
        final Method optionsMethod;
        final Field qualityField;
        final Field weatherQualityField;
        final Method isFancyMethod;

        WeatherQualityReflection() throws Exception {
            ClassLoader loader = SodiumCompat.class.getClassLoader();
            Class<?> sodiumClientModClass = Class.forName(SODIUM_CLIENT_MOD_CLASS, false, loader);
            this.optionsMethod = sodiumClientModClass.getMethod("options");
            Class<?> sodiumOptionsClass = this.optionsMethod.getReturnType();
            this.qualityField = sodiumOptionsClass.getField("quality");
            Class<?> qualitySettingsClass = this.qualityField.getType();
            this.weatherQualityField = qualitySettingsClass.getField("weatherQuality");
            Class<?> weatherQualityClass = this.weatherQualityField.getType();
            this.isFancyMethod = weatherQualityClass.getMethod("isFancy", GraphicsStatus.class);
        }
    }
}
