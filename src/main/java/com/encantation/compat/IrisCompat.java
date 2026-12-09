package com.encantation.compat;

import com.encantation.Encantation;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Method;

/**
 * Reflection-based compatibility query for Iris / Oculus shaderpacks with zero compile-time dependency.
 * When an external shaderpack is active, Encantation gracefully skips custom sky/fog/lightmap twilight
 * overrides so the shaderpack retains full control of atmospheric rendering.
 */
public final class IrisCompat {
    private static final String IRIS_MOD_ID = "iris";
    private static final String OCULUS_MOD_ID = "oculus";
    private static final String IRIS_API_CLASS = "net.irisshaders.iris.api.v0.IrisApi";

    private static volatile Boolean shaderModLoaded;
    @Nullable
    private static IrisApiReflection apiReflection;
    private static volatile boolean reflectionFailed;

    private IrisCompat() {
    }

    public static boolean isShaderModLoaded() {
        Boolean cached = shaderModLoaded;
        if (cached != null) {
            return cached;
        }
        ModList modList = ModList.get();
        if (modList != null) {
            boolean loaded = modList.isLoaded(IRIS_MOD_ID) || modList.isLoaded(OCULUS_MOD_ID);
            shaderModLoaded = loaded;
            return loaded;
        }
        return false;
    }

    /**
     * Returns {@code true} if Iris or Oculus is loaded and a shaderpack is currently active.
     * Always fails safe to {@code false} if no shader mod is present or reflection cannot query it.
     */
    public static boolean isShaderPackInUse() {
        if (!isShaderModLoaded() || reflectionFailed) {
            return false;
        }
        try {
            IrisApiReflection ref = getOrInitReflection();
            Object instance = ref.getInstanceMethod.invoke(null);
            if (instance == null) {
                return false;
            }
            Object result = ref.isShaderPackInUseMethod.invoke(instance);
            return result instanceof Boolean active && active;
        } catch (Throwable ex) {
            reflectionFailed = true;
            Encantation.LOGGER.warn("Failed to query Iris shaderpack status; assuming vanilla rendering pipeline.", ex);
            return false;
        }
    }

    private static IrisApiReflection getOrInitReflection() throws Exception {
        IrisApiReflection ref = apiReflection;
        if (ref == null) {
            ref = new IrisApiReflection();
            apiReflection = ref;
        }
        return ref;
    }

    private static final class IrisApiReflection {
        final Method getInstanceMethod;
        final Method isShaderPackInUseMethod;

        IrisApiReflection() throws Exception {
            ClassLoader loader = IrisCompat.class.getClassLoader();
            Class<?> irisApiClass = Class.forName(IRIS_API_CLASS, false, loader);
            this.getInstanceMethod = irisApiClass.getMethod("getInstance");
            this.isShaderPackInUseMethod = irisApiClass.getMethod("isShaderPackInUse");
        }
    }
}
