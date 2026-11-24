package com.encantation.client.render;

import com.encantation.config.EncantationConfig;
import net.minecraft.util.FastColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiomeRainTextureManagerTest {
    @Test
    void biomeColoredRainDefaultsToEnabled() {
        assertTrue(EncantationConfig.getLocalBiomeColoredRainEnabled());
    }

    @Test
    void transparentPixelsStayZero() {
        int transparentBlue = FastColor.ABGR32.color(0, 204, 129, 96);
        assertEquals(0, BiomeRainTextureManager.desaturateRainPixel(transparentBlue, 204));
    }

    @Test
    void vanillaBlueRainNormalizesToBrightGrayscaleWithPreservedAlpha() {
        int maxPixel = FastColor.ABGR32.color(255, 204, 129, 96);
        int streakPixel = FastColor.ABGR32.color(134, 195, 103, 70);

        int maxGray = BiomeRainTextureManager.desaturateRainPixel(maxPixel, 204);
        assertEquals(255, FastColor.ABGR32.alpha(maxGray));
        assertEquals(255, FastColor.ABGR32.red(maxGray));
        assertEquals(255, FastColor.ABGR32.green(maxGray));
        assertEquals(255, FastColor.ABGR32.blue(maxGray));

        int streakGray = BiomeRainTextureManager.desaturateRainPixel(streakPixel, 204);
        assertEquals(134, FastColor.ABGR32.alpha(streakGray));
        assertEquals(244, FastColor.ABGR32.red(streakGray));
        assertEquals(244, FastColor.ABGR32.green(streakGray));
        assertEquals(244, FastColor.ABGR32.blue(streakGray));
    }

    @Test
    void alreadyGrayscaleTexturePreservesBrightness() {
        int grayPixel = FastColor.ABGR32.color(200, 180, 180, 180);
        int result = BiomeRainTextureManager.desaturateRainPixel(grayPixel, 255);
        assertEquals(200, FastColor.ABGR32.alpha(result));
        assertEquals(180, FastColor.ABGR32.red(result));
        assertEquals(180, FastColor.ABGR32.green(result));
        assertEquals(180, FastColor.ABGR32.blue(result));
    }
}
