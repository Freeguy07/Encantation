package com.encantation.compat;

import com.encantation.Encantation;
import com.encantation.client.render.EncantationGammaOptions;
import com.encantation.client.render.GammaHelper;
import com.google.common.collect.ImmutableList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Reflection-based compatibility bridge for Sodium's Video Settings screen.
 * Supports both Sodium 0.6.x ({@code SodiumGameOptionPages}) and Sodium 0.8.x ({@code IntegerOptionBuilderImpl})
 * with zero compile-time dependency on Sodium.
 */
public final class SodiumGammaCompat {
    private static final String VANILLA_GAMMA_TRANSLATION_KEY = "options.gamma";
    private static final String SODIUM_08_GAMMA_OPTION_ID = "sodium:general.gamma";

    private static final String OPTION_PAGE_CLASS = "net.caffeinemc.mods.sodium.client.gui.options.OptionPage";
    private static final String OPTION_GROUP_CLASS = "net.caffeinemc.mods.sodium.client.gui.options.OptionGroup";
    private static final String OPTION_CLASS = "net.caffeinemc.mods.sodium.client.gui.options.Option";
    private static final String OPTION_IMPL_CLASS = "net.caffeinemc.mods.sodium.client.gui.options.OptionImpl";
    private static final String OPTION_STORAGE_CLASS = "net.caffeinemc.mods.sodium.client.gui.options.storage.OptionStorage";
    private static final String SLIDER_CONTROL_CLASS = "net.caffeinemc.mods.sodium.client.gui.options.control.SliderControl";
    private static final String FORMATTER_06_CLASS = "net.caffeinemc.mods.sodium.client.gui.options.control.ControlValueFormatter";

    private static final String INT_OPTION_BUILDER_08_CLASS = "net.caffeinemc.mods.sodium.api.config.structure.IntegerOptionBuilder";
    private static final String FORMATTER_08_CLASS = "net.caffeinemc.mods.sodium.api.config.option.ControlValueFormatter";

    private static final Component GAMMA_NAME = Component.translatable("options.encantation.gamma");
    private static final Component GAMMA_TOOLTIP = Component.translatable("options.encantation.gamma.tooltip");
    private static final Component GAMMA_DEFAULT_LABEL = Component.translatable("options.encantation.gamma.default");

    private static final Consumer<Integer> SODIUM_08_SETTER = value -> {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.options instanceof EncantationGammaOptions gammaOptions) {
            gammaOptions.encantation$displayGamma().set(GammaHelper.clampSlider(value));
        }
    };

    private static final Supplier<Integer> SODIUM_08_GETTER = () -> {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.options instanceof EncantationGammaOptions gammaOptions) {
            return gammaOptions.encantation$getDisplayGammaSlider();
        }
        return GammaHelper.DEFAULT_SLIDER;
    };

    private static final BiConsumer<Object, Object> SODIUM_06_SETTER = (opts, value) -> {
        if (opts instanceof EncantationGammaOptions gammaOptions && value instanceof Integer intValue) {
            gammaOptions.encantation$displayGamma().set(GammaHelper.clampSlider(intValue));
        } else if (Minecraft.getInstance().options instanceof EncantationGammaOptions gammaOptions
                && value instanceof Integer intValue) {
            gammaOptions.encantation$displayGamma().set(GammaHelper.clampSlider(intValue));
        }
    };

    private static final Function<Object, Object> SODIUM_06_GETTER = opts -> {
        if (opts instanceof EncantationGammaOptions gammaOptions) {
            return gammaOptions.encantation$getDisplayGammaSlider();
        }
        Options mcOptions = Minecraft.getInstance().options;
        if (mcOptions instanceof EncantationGammaOptions gammaOptions) {
            return gammaOptions.encantation$getDisplayGammaSlider();
        }
        return GammaHelper.DEFAULT_SLIDER;
    };

    @Nullable
    private static Sodium06Reflection cached06;
    @Nullable
    private static Sodium08Reflection cached08;
    @Nullable
    private static Class<?> cachedIdFieldOwner;
    @Nullable
    private static Field cachedIdField;

    private static boolean logged06Failure;
    private static boolean logged08Failure;

    private SodiumGammaCompat() {
    }

    /**
     * Replaces Sodium 0.6.x's Brightness slider in the General {@code OptionPage} with Encantation's Gamma slider.
     */
    @Nullable
    public static Object replaceBrightnessInSodium06GeneralPage(Object originalPage) {
        if (originalPage == null) {
            return null;
        }
        try {
            Sodium06Reflection ref = getOrInit06(originalPage.getClass().getClassLoader());
            Component pageName = (Component) ref.pageGetName.invoke(originalPage);
            @SuppressWarnings("unchecked")
            List<Object> originalGroups = (List<Object>) ref.pageGetGroups.invoke(originalPage);

            ImmutableList.Builder<Object> rebuiltGroups = ImmutableList.builder();
            boolean replaced = false;

            for (Object group : originalGroups) {
                @SuppressWarnings("unchecked")
                List<Object> groupOptions = (List<Object>) ref.groupGetOptions.invoke(group);
                boolean groupModified = false;

                for (Object option : groupOptions) {
                    if (isVanillaBrightnessOption((Component) ref.optionGetName.invoke(option))) {
                        groupModified = true;
                        break;
                    }
                }

                if (!groupModified) {
                    rebuiltGroups.add(group);
                    continue;
                }

                Object groupBuilder = ref.groupCreateBuilder.invoke(null);
                ref.ensureGroupBuilderMethods(groupBuilder.getClass());

                for (Object option : groupOptions) {
                    if (isVanillaBrightnessOption((Component) ref.optionGetName.invoke(option))) {
                        Object storage = ref.optionGetStorage.invoke(option);
                        Object gammaOption = buildSodium06GammaOption(ref, storage);
                        ref.groupBuilderAdd.invoke(groupBuilder, gammaOption);
                        replaced = true;
                    } else {
                        ref.groupBuilderAdd.invoke(groupBuilder, option);
                    }
                }

                rebuiltGroups.add(ref.groupBuilderBuild.invoke(groupBuilder));
            }

            if (!replaced) {
                return null;
            }
            return ref.pageCtor.newInstance(pageName, rebuiltGroups.build());
        } catch (Throwable ex) {
            if (!logged06Failure) {
                logged06Failure = true;
                Encantation.LOGGER.error("Failed to replace Brightness with Gamma in Sodium 0.6 options page.", ex);
            }
            return null;
        }
    }

    /**
     * Reconfigures Sodium 0.8.x's {@code sodium:general.gamma} {@code IntegerOptionBuilderImpl} in-place
     * into Encantation's Gamma slider right before {@code build()}.
     */
    public static void replaceBrightnessInSodium08Builder(Object builder) {
        if (builder == null) {
            return;
        }
        try {
            Object id = readIdFieldCached(builder);
            if (id == null || !SODIUM_08_GAMMA_OPTION_ID.equals(id.toString())) {
                return;
            }

            Sodium08Reflection ref = getOrInit08(builder.getClass().getClassLoader());
            ref.setName.invoke(builder, GAMMA_NAME);
            ref.setTooltip.invoke(builder, GAMMA_TOOLTIP);
            ref.setValueFormatter.invoke(builder, ref.formatter);
            ref.setRange.invoke(builder, GammaHelper.MIN_SLIDER, GammaHelper.MAX_SLIDER, 1);
            ref.setDefaultValue.invoke(builder, GammaHelper.DEFAULT_SLIDER);
            ref.setBinding.invoke(builder, SODIUM_08_SETTER, SODIUM_08_GETTER);
        } catch (Throwable ex) {
            if (!logged08Failure) {
                logged08Failure = true;
                Encantation.LOGGER.error("Failed to replace Brightness with Gamma in Sodium 0.8 config builder.", ex);
            }
        }
    }

    private static Object buildSodium06GammaOption(Sodium06Reflection ref, Object storage) throws Exception {
        Object builder = ref.optionCreateBuilder.invoke(null, int.class, storage);
        ref.ensureOptionBuilderMethods(builder.getClass());
        ref.optionBuilderSetName.invoke(builder, GAMMA_NAME);
        ref.optionBuilderSetTooltip.invoke(builder, GAMMA_TOOLTIP);
        ref.optionBuilderSetControl.invoke(builder, ref.controlFactory);
        ref.optionBuilderSetBinding.invoke(builder, SODIUM_06_SETTER, SODIUM_06_GETTER);
        return ref.optionBuilderBuild.invoke(builder);
    }

    private static Sodium06Reflection getOrInit06(ClassLoader loader) throws Exception {
        Sodium06Reflection ref = cached06;
        if (ref == null) {
            ref = new Sodium06Reflection(loader);
            cached06 = ref;
        }
        return ref;
    }

    private static Sodium08Reflection getOrInit08(ClassLoader loader) throws Exception {
        Sodium08Reflection ref = cached08;
        if (ref == null) {
            ref = new Sodium08Reflection(loader);
            cached08 = ref;
        }
        return ref;
    }

    private static Object createFormatterProxy(ClassLoader loader, Class<?> formatterInterface) {
        return Proxy.newProxyInstance(loader, new Class<?>[]{formatterInterface}, (proxy, method, args) -> {
            if ("format".equals(method.getName()) && args != null && args.length == 1 && args[0] instanceof Integer value) {
                return formatSodiumValue(value);
            }
            if ("toString".equals(method.getName())) {
                return "EncantationGammaFormatter";
            }
            if ("hashCode".equals(method.getName())) {
                return System.identityHashCode(proxy);
            }
            if ("equals".equals(method.getName()) && args != null && args.length == 1) {
                return proxy == args[0];
            }
            return null;
        });
    }

    private static Component formatSodiumValue(int value) {
        int clamped = GammaHelper.clampSlider(value);
        if (clamped == GammaHelper.DEFAULT_SLIDER) {
            return GAMMA_DEFAULT_LABEL;
        }
        return Component.literal(GammaHelper.formatSliderValue(clamped));
    }

    private static boolean isVanillaBrightnessOption(@Nullable Component name) {
        return name != null
                && name.getContents() instanceof TranslatableContents translatable
                && VANILLA_GAMMA_TRANSLATION_KEY.equals(translatable.getKey());
    }

    @Nullable
    private static Object readIdFieldCached(Object target) throws IllegalAccessException {
        Class<?> targetClass = target.getClass();
        Field field = cachedIdField;
        if (cachedIdFieldOwner != targetClass) {
            field = findFieldInHierarchy(targetClass, "id");
            cachedIdFieldOwner = targetClass;
            cachedIdField = field;
        }
        return field != null ? field.get(target) : null;
    }

    @Nullable
    private static Field findFieldInHierarchy(Class<?> startClass, String fieldName) {
        Class<?> current = startClass;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private static final class Sodium06Reflection {
        final Class<?> optionClass;
        final Method pageGetName;
        final Method pageGetGroups;
        final Constructor<?> pageCtor;
        final Method groupGetOptions;
        final Method groupCreateBuilder;
        final Method optionGetName;
        final Method optionGetStorage;
        final Method optionCreateBuilder;
        final Function<Object, Object> controlFactory;

        @Nullable
        Method groupBuilderAdd;
        @Nullable
        Method groupBuilderBuild;

        @Nullable
        Method optionBuilderSetName;
        @Nullable
        Method optionBuilderSetTooltip;
        @Nullable
        Method optionBuilderSetControl;
        @Nullable
        Method optionBuilderSetBinding;
        @Nullable
        Method optionBuilderBuild;

        Sodium06Reflection(ClassLoader loader) throws Exception {
            Class<?> optionPageClass = Class.forName(OPTION_PAGE_CLASS, false, loader);
            Class<?> optionGroupClass = Class.forName(OPTION_GROUP_CLASS, false, loader);
            this.optionClass = Class.forName(OPTION_CLASS, false, loader);
            Class<?> optionImplClass = Class.forName(OPTION_IMPL_CLASS, false, loader);
            Class<?> optionStorageClass = Class.forName(OPTION_STORAGE_CLASS, false, loader);
            Class<?> sliderControlClass = Class.forName(SLIDER_CONTROL_CLASS, false, loader);
            Class<?> formatterClass = Class.forName(FORMATTER_06_CLASS, false, loader);

            this.pageGetName = optionPageClass.getMethod("getName");
            this.pageGetGroups = optionPageClass.getMethod("getGroups");
            this.pageCtor = optionPageClass.getConstructor(Component.class, ImmutableList.class);

            this.groupGetOptions = optionGroupClass.getMethod("getOptions");
            this.groupCreateBuilder = optionGroupClass.getMethod("createBuilder");

            this.optionGetName = this.optionClass.getMethod("getName");
            this.optionGetStorage = this.optionClass.getMethod("getStorage");
            this.optionCreateBuilder = optionImplClass.getMethod("createBuilder", Class.class, optionStorageClass);

            Constructor<?> sliderCtor = sliderControlClass.getConstructor(
                    this.optionClass,
                    int.class,
                    int.class,
                    int.class,
                    formatterClass
            );
            Object formatter = createFormatterProxy(loader, formatterClass);
            this.controlFactory = option -> {
                try {
                    return sliderCtor.newInstance(
                            option,
                            GammaHelper.MIN_SLIDER,
                            GammaHelper.MAX_SLIDER,
                            1,
                            formatter
                    );
                } catch (Exception ex) {
                    throw new RuntimeException("Failed to construct Sodium SliderControl for Gamma option", ex);
                }
            };
        }

        void ensureGroupBuilderMethods(Class<?> groupBuilderClass) throws NoSuchMethodException {
            if (this.groupBuilderAdd == null) {
                this.groupBuilderAdd = groupBuilderClass.getMethod("add", this.optionClass);
                this.groupBuilderBuild = groupBuilderClass.getMethod("build");
            }
        }

        void ensureOptionBuilderMethods(Class<?> builderClass) throws NoSuchMethodException {
            if (this.optionBuilderSetName == null) {
                this.optionBuilderSetName = builderClass.getMethod("setName", Component.class);
                this.optionBuilderSetTooltip = builderClass.getMethod("setTooltip", Component.class);
                this.optionBuilderSetControl = builderClass.getMethod("setControl", Function.class);
                this.optionBuilderSetBinding = builderClass.getMethod("setBinding", BiConsumer.class, Function.class);
                this.optionBuilderBuild = builderClass.getMethod("build");
            }
        }
    }

    private static final class Sodium08Reflection {
        final Object formatter;
        final Method setName;
        final Method setTooltip;
        final Method setValueFormatter;
        final Method setRange;
        final Method setDefaultValue;
        final Method setBinding;

        Sodium08Reflection(ClassLoader loader) throws Exception {
            Class<?> intBuilderClass = Class.forName(INT_OPTION_BUILDER_08_CLASS, false, loader);
            Class<?> formatterClass = Class.forName(FORMATTER_08_CLASS, false, loader);
            this.formatter = createFormatterProxy(loader, formatterClass);
            this.setName = intBuilderClass.getMethod("setName", Component.class);
            this.setTooltip = intBuilderClass.getMethod("setTooltip", Component.class);
            this.setValueFormatter = intBuilderClass.getMethod("setValueFormatter", formatterClass);
            this.setRange = intBuilderClass.getMethod("setRange", int.class, int.class, int.class);
            this.setDefaultValue = intBuilderClass.getMethod("setDefaultValue", Integer.class);
            this.setBinding = intBuilderClass.getMethod("setBinding", Consumer.class, Supplier.class);
        }
    }
}
