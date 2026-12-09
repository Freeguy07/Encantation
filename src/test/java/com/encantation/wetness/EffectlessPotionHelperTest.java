package com.encantation.wetness;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EffectlessPotionHelperTest {
    @Test
    void waterCloudIdentificationMatchesEffectlessCloudsAndExcludesDecorativeEmptyClouds() {
        // Effectless lingering potion (Water, Awkward, Mundane, Thick) with flag + potion holder
        assertTrue(EffectlessPotionHelper.isEffectlessWaterCloud(false, true, true));

        // Effectless lingering potion with PotionContents.EMPTY (flagged by our ThrownPotionMixin)
        assertTrue(EffectlessPotionHelper.isEffectlessWaterCloud(false, true, false));

        // Command-summoned water/awkward/mundane/thick cloud (no flag, has potion holder, no effects)
        assertTrue(EffectlessPotionHelper.isEffectlessWaterCloud(false, false, true));

        // Decorative/command particle cloud (PotionContents.EMPTY, no flag, no potion holder)
        assertFalse(EffectlessPotionHelper.isEffectlessWaterCloud(false, false, false));

        // Any cloud with effects (normal lingering potion, dragon breath, or custom effects added)
        assertFalse(EffectlessPotionHelper.isEffectlessWaterCloud(true, true, true));
        assertFalse(EffectlessPotionHelper.isEffectlessWaterCloud(true, true, false));
        assertFalse(EffectlessPotionHelper.isEffectlessWaterCloud(true, false, true));
        assertFalse(EffectlessPotionHelper.isEffectlessWaterCloud(true, false, false));
    }

    @Test
    void splashFarmlandCoversExact5x5FootprintAtImpactYAndOneBelow() {
        // Impact on top of a crop/air block above farmland at y = 63
        Set<BlockPos> visitedAbove = new HashSet<>();
        EffectlessPotionHelper.forEachSplashFarmlandCandidate(
                10.5, 64.0, -5.2,
                pos -> visitedAbove.add(pos.immutable())
        );

        // 5x5 horizontal * 2 vertical layers = 50 candidate positions
        assertEquals(50, visitedAbove.size());
        for (int x = 8; x <= 12; x++) {
            for (int z = -8; z <= -4; z++) {
                assertTrue(visitedAbove.contains(new BlockPos(x, 64, z)), "Missing y=64 at (" + x + "," + z + ")");
                assertTrue(visitedAbove.contains(new BlockPos(x, 63, z)), "Missing y=63 at (" + x + "," + z + ")");
            }
        }
        assertFalse(visitedAbove.contains(new BlockPos(7, 63, -6)));
        assertFalse(visitedAbove.contains(new BlockPos(13, 63, -6)));
        assertFalse(visitedAbove.contains(new BlockPos(10, 62, -6)));
        assertFalse(visitedAbove.contains(new BlockPos(10, 65, -6)));

        // Direct impact on farmland top face (y = 63.9375 -> baseY = 63, checks 63 and 62)
        Set<BlockPos> visitedDirect = new HashSet<>();
        EffectlessPotionHelper.forEachSplashFarmlandCandidate(
                0.5, 63.9375, 0.5,
                pos -> visitedDirect.add(pos.immutable())
        );
        assertEquals(50, visitedDirect.size());
        assertTrue(visitedDirect.contains(new BlockPos(-2, 63, -2)));
        assertTrue(visitedDirect.contains(new BlockPos(2, 63, 2)));
        assertTrue(visitedDirect.contains(new BlockPos(0, 62, 0)));
        assertFalse(visitedDirect.contains(new BlockPos(0, 64, 0)));
    }

    @Test
    void cloudFarmlandUsesCircularCurrentRadiusAtBaseYAndOneBelow() {
        Set<BlockPos> visited = new HashSet<>();
        EffectlessPotionHelper.forEachCloudFarmlandCandidate(
                0.5, 64.0, 0.5, 3.0,
                pos -> visited.add(pos.immutable())
        );

        assertTrue(visited.contains(new BlockPos(0, 63, 0)));
        assertTrue(visited.contains(new BlockPos(3, 63, 0)));
        assertTrue(visited.contains(new BlockPos(-3, 63, 0)));
        assertTrue(visited.contains(new BlockPos(2, 63, 2)));   // dist^2 = 8 <= 9
        assertTrue(visited.contains(new BlockPos(2, 64, 2)));
        assertFalse(visited.contains(new BlockPos(3, 63, 1)));  // dist^2 = 10 > 9
        assertFalse(visited.contains(new BlockPos(3, 63, 3)));  // dist^2 = 18 > 9

        Set<BlockPos> emptyZero = new HashSet<>();
        EffectlessPotionHelper.forEachCloudFarmlandCandidate(0.5, 64.0, 0.5, 0.0, pos -> emptyZero.add(pos.immutable()));
        assertTrue(emptyZero.isEmpty());

        Set<BlockPos> emptyNaN = new HashSet<>();
        EffectlessPotionHelper.forEachCloudFarmlandCandidate(0.5, 64.0, 0.5, Double.NaN, pos -> emptyNaN.add(pos.immutable()));
        assertTrue(emptyNaN.isEmpty());
    }

    @Test
    void rangeChecksMatchVanillaSplashAndCloudBounds() {
        assertTrue(EffectlessPotionHelper.isWithinSplashEntityRange(0.0));
        assertTrue(EffectlessPotionHelper.isWithinSplashEntityRange(15.999));
        assertFalse(EffectlessPotionHelper.isWithinSplashEntityRange(16.0));

        assertTrue(EffectlessPotionHelper.isWithinCloudHorizontalRange(3.0, 0.0, 3.0F));
        assertTrue(EffectlessPotionHelper.isWithinCloudHorizontalRange(0.0, 0.5, 0.5F));
        assertFalse(EffectlessPotionHelper.isWithinCloudHorizontalRange(3.01, 0.0, 3.0F));
        assertFalse(EffectlessPotionHelper.isWithinCloudHorizontalRange(0.0, 0.0, 0.0F));
        assertFalse(EffectlessPotionHelper.isWithinCloudHorizontalRange(0.0, 0.0, Float.NaN));
    }

    @Test
    void cloudConstantsMatchVanillaLingeringPotionDefaults() {
        assertEquals(3.0F, EffectlessPotionHelper.CLOUD_INITIAL_RADIUS);
        assertEquals(-0.5F, EffectlessPotionHelper.CLOUD_RADIUS_ON_USE);
        assertEquals(10, EffectlessPotionHelper.CLOUD_WAIT_TIME);
        assertEquals(0.5F, EffectlessPotionHelper.CLOUD_MIN_RADIUS);
    }
}
