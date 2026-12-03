package com.encantation.mixin;

import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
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
    private static final String MODEST_MEALS_FOOD_VALUES_MIXIN =
            "com.encantation.mixin.compat.ModestMealsFoodValuesMixin";
    private static final String EFFECTIVE_TRAITS_METHOD = "effectiveTraits";
    private static final String EFFECTIVE_TRAITS_DESC = "(Lnet/minecraft/world/item/ItemStack;I)Ljava/util/List;";
    private static final String AUGMENT_MILK_HANDLER_FRAGMENT = "encantation$augmentMilkBucketTraits";
    private static final String SODIUM_MOD_ID = "sodium";
    private static final String SODIUM_06_OPTION_PAGES_MIXIN =
            "com.encantation.mixin.compat.SodiumGameOptionPagesMixin";
    private static final String SODIUM_08_INT_OPTION_BUILDER_MIXIN =
            "com.encantation.mixin.compat.SodiumIntegerOptionBuilderMixin";
    private static final String SODIUM_LEVEL_COLOR_CACHE_MIXIN =
            "com.encantation.mixin.compat.SodiumLevelColorCacheMixin";

    private static volatile boolean foodValuesMixinApplied;

    public static boolean isFoodValuesMixinApplied() {
        return foodValuesMixinApplied;
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (MODEST_MEALS_SHIELD_BLOCKING_MIXIN.equals(mixinClassName)
                || MODEST_MEALS_FOOD_VALUES_MIXIN.equals(mixinClassName)) {
            return isModLoaded(MODEST_MEALS_MOD_ID) && isClassPresent(targetClassName);
        }
        if (SODIUM_06_OPTION_PAGES_MIXIN.equals(mixinClassName)
                || SODIUM_08_INT_OPTION_BUILDER_MIXIN.equals(mixinClassName)
                || SODIUM_LEVEL_COLOR_CACHE_MIXIN.equals(mixinClassName)) {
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
        if (MODEST_MEALS_FOOD_VALUES_MIXIN.equals(mixinClassName) && hasEffectiveTraitsHook(targetClass)) {
            foodValuesMixinApplied = true;
        }
    }

    private static boolean hasEffectiveTraitsHook(ClassNode targetClass) {
        if (targetClass == null || targetClass.methods == null) {
            return false;
        }
        for (MethodNode method : targetClass.methods) {
            if (!EFFECTIVE_TRAITS_METHOD.equals(method.name) || !EFFECTIVE_TRAITS_DESC.equals(method.desc)) {
                continue;
            }
            if (method.instructions == null) {
                return false;
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode methodInsn
                        && methodInsn.name != null
                        && methodInsn.name.contains(AUGMENT_MILK_HANDLER_FRAGMENT)) {
                    return true;
                }
            }
            return false;
        }
        return false;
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
