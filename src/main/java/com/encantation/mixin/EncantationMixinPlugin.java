package com.encantation.mixin;

import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.io.IOException;
import java.util.List;
import java.util.Set;

public class EncantationMixinPlugin implements IMixinConfigPlugin {
    private static final String MODEST_MEALS_MOD_ID = "modest_meals";
    private static final String MODEST_MEALS_SHIELD_BLOCKING_MIXIN =
            "com.encantation.mixin.compat.ModestMealsShieldBlockingMixin";
    private static final String SODIUM_MOD_ID = "sodium";
    private static final String SODIUM_06_OPTION_PAGES_MIXIN =
            "com.encantation.mixin.compat.SodiumGameOptionPagesMixin";
    private static final String SODIUM_08_INT_OPTION_BUILDER_MIXIN =
            "com.encantation.mixin.compat.SodiumIntegerOptionBuilderMixin";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (MODEST_MEALS_SHIELD_BLOCKING_MIXIN.equals(mixinClassName)) {
            return isModLoaded(MODEST_MEALS_MOD_ID) && isClassPresent(targetClassName);
        }
        if (SODIUM_06_OPTION_PAGES_MIXIN.equals(mixinClassName)
                || SODIUM_08_INT_OPTION_BUILDER_MIXIN.equals(mixinClassName)) {
            return isModLoaded(SODIUM_MOD_ID) && isClassPresent(targetClassName);
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    private static boolean isModLoaded(String modId) {
        LoadingModList modList = LoadingModList.get();
        return modList != null && modList.getModFileById(modId) != null;
    }

    private static boolean isClassPresent(String className) {
        try {
            return MixinService.getService().getBytecodeProvider().getClassNode(className) != null;
        } catch (ClassNotFoundException | IOException ignored) {
            return false;
        }
    }
}
