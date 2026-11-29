package com.encantation.removal;

import com.encantation.config.EncantationConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContentRemovalHelperTest {
    @AfterEach
    void clearSyncedConfig() {
        EncantationConfig.clearServerSync();
    }

    @Test
    void serverSyncOverridesClientRemovalConfigValues() {
        EncantationConfig.applyServerSync(true, true, true, true, false, false, false, false, false, false, false, false, 0.20D);
        assertFalse(EncantationConfig.isRemoveGlowLichenEnabled(true));
        assertFalse(EncantationConfig.isRemovePhantomsEnabled(true));
        assertFalse(EncantationConfig.isTurtleScuteDropsEnabled(true));
        assertFalse(EncantationConfig.isTurtleShellUpgradeEnabled(true));
        assertFalse(EncantationConfig.isCowMilkingCooldownEnabled(true));
        assertFalse(EncantationConfig.isMilkNutritionalValueEnabled(true));
        assertFalse(EncantationConfig.isAnvilReworkEnabled(true));
        assertFalse(EncantationConfig.isEndLowGravityEnabled(true));
        org.junit.jupiter.api.Assertions.assertEquals(0.20D, EncantationConfig.getEndGravityMultiplier(true), 1.0E-9D);
        assertTrue(EncantationConfig.isRemoveGlowLichenEnabled(false));
        assertTrue(EncantationConfig.isRemovePhantomsEnabled(false));
        assertTrue(EncantationConfig.isTurtleScuteDropsEnabled(false));
        assertTrue(EncantationConfig.isTurtleShellUpgradeEnabled(false));
        assertTrue(EncantationConfig.isCowMilkingCooldownEnabled(false));
        assertTrue(EncantationConfig.isMilkNutritionalValueEnabled(false));
        assertTrue(EncantationConfig.isAnvilReworkEnabled(false));
        assertTrue(EncantationConfig.isEndLowGravityEnabled(false));
        org.junit.jupiter.api.Assertions.assertEquals(0.30D, EncantationConfig.getEndGravityMultiplier(false), 1.0E-9D);

        EncantationConfig.clearServerSync();
        assertTrue(EncantationConfig.isRemoveGlowLichenEnabled(true));
        assertTrue(EncantationConfig.isRemovePhantomsEnabled(true));
        assertTrue(EncantationConfig.isTurtleScuteDropsEnabled(true));
        assertTrue(EncantationConfig.isTurtleShellUpgradeEnabled(true));
        assertTrue(EncantationConfig.isCowMilkingCooldownEnabled(true));
        assertTrue(EncantationConfig.isMilkNutritionalValueEnabled(true));
        assertTrue(EncantationConfig.isAnvilReworkEnabled(true));
        assertTrue(EncantationConfig.isEndLowGravityEnabled(true));
        org.junit.jupiter.api.Assertions.assertEquals(0.30D, EncantationConfig.getEndGravityMultiplier(true), 1.0E-9D);
    }

    @Test
    void nullItemIsNeverConsideredRemoved() {
        assertFalse(ContentRemovalHelper.isItemRemoved(null, true, true, true));
    }
}
