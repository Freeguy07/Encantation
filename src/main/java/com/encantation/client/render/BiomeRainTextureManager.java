package com.encantation.client.render;

import com.encantation.Encantation;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * Generates and caches a desaturated grayscale copy of the active rain texture so
 * per-column biome water tinting preserves accurate hues across all biomes and resource packs.
 */
public final class BiomeRainTextureManager implements ResourceManagerReloadListener {
    public static final BiomeRainTextureManager INSTANCE = new BiomeRainTextureManager();
    private static final ResourceLocation DYNAMIC_RAIN_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Encantation.MODID, "dynamic/biome_rain");

    private volatile boolean dirty = true;
    @Nullable
    private ResourceLocation cachedSource;
    @Nullable
    private ResourceLocation resolvedTexture;

    private BiomeRainTextureManager() {
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        this.dirty = true;
    }

    /**
     * Returns the dynamically desaturated rain texture matching {@code sourceTexture},
     * rebuilding it on the render thread after resource reloads. Falls back to {@code sourceTexture} on failure.
     */
    public static ResourceLocation getRainTexture(ResourceLocation sourceTexture) {
        return INSTANCE.resolve(sourceTexture);
    }

    private ResourceLocation resolve(ResourceLocation sourceTexture) {
        if (!this.dirty && this.resolvedTexture != null && sourceTexture.equals(this.cachedSource)) {
            return this.resolvedTexture;
        }

        this.dirty = false;
        this.cachedSource = sourceTexture;
        this.resolvedTexture = buildDesaturatedTexture(sourceTexture);
        return this.resolvedTexture != null ? this.resolvedTexture : sourceTexture;
    }

    @Nullable
    private static ResourceLocation buildDesaturatedTexture(ResourceLocation sourceTexture) {
        Minecraft minecraft = Minecraft.getInstance();
        Optional<Resource> resourceOpt = minecraft.getResourceManager().getResource(sourceTexture);
        if (resourceOpt.isEmpty()) {
            Encantation.LOGGER.warn("Could not locate rain texture {} for biome tinting; using default texture.", sourceTexture);
            return null;
        }

        NativeImage image = null;
        try (InputStream stream = resourceOpt.get().open()) {
            image = NativeImage.read(stream);
            desaturateImage(image);
            DynamicTexture dynamicTexture = new DynamicTexture(image);
            image = null; // Ownership transferred to DynamicTexture
            minecraft.getTextureManager().register(DYNAMIC_RAIN_TEXTURE, dynamicTexture);
            return DYNAMIC_RAIN_TEXTURE;
        } catch (IOException | RuntimeException ex) {
            Encantation.LOGGER.warn("Failed to build desaturated biome rain texture from {}", sourceTexture, ex);
            if (image != null) {
                image.close();
            }
            return null;
        }
    }

    private static void desaturateImage(NativeImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int maxChannelValue = 0;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int abgr = image.getPixelRGBA(x, y);
                int alpha = FastColor.ABGR32.alpha(abgr);
                if (alpha == 0) {
                    continue;
                }
                int value = pixelValue(abgr);
                if (value > maxChannelValue) {
                    maxChannelValue = value;
                }
            }
        }

        if (maxChannelValue <= 0) {
            return;
        }

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int abgr = image.getPixelRGBA(x, y);
                image.setPixelRGBA(x, y, desaturateRainPixel(abgr, maxChannelValue));
            }
        }
    }

    public static int pixelValue(int abgr) {
        int r = FastColor.ABGR32.red(abgr);
        int g = FastColor.ABGR32.green(abgr);
        int b = FastColor.ABGR32.blue(abgr);
        return Math.max(r, Math.max(g, b));
    }

    /**
     * Converts an ABGR rain pixel to normalized grayscale while preserving its alpha channel.
     */
    public static int desaturateRainPixel(int abgr, int maxChannelValue) {
        int alpha = FastColor.ABGR32.alpha(abgr);
        if (alpha == 0) {
            return 0;
        }
        int value = pixelValue(abgr);
        int gray = maxChannelValue > 0
                ? Mth.clamp(Math.round((float) value * 255.0F / (float) maxChannelValue), 0, 255)
                : value;
        return FastColor.ABGR32.color(alpha, gray, gray, gray);
    }
}
