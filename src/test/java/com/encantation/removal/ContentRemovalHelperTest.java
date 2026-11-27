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
        EncantationConfig.applyServerSync(true, true, true, true, false, false, false);
        assertFalse(EncantationConfig.isRemoveGlowLichenEnabled(true));
        assertFalse(EncantationConfig.isRemovePhantomsEnabled(true));
        assertFalse(EncantationConfig.isTurtleShellUpgradeEnabled(true));
        assertTrue(EncantationConfig.isRemoveGlowLichenEnabled(false));
        assertTrue(EncantationConfig.isRemovePhantomsEnabled(false));
        assertTrue(EncantationConfig.isTurtleShellUpgradeEnabled(false));

        EncantationConfig.clearServerSync();
        assertTrue(EncantationConfig.isRemoveGlowLichenEnabled(true));
        assertTrue(EncantationConfig.isRemovePhantomsEnabled(true));
        assertTrue(EncantationConfig.isTurtleShellUpgradeEnabled(true));
    }
}
