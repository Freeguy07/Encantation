package com.encantation.removal;

import com.encantation.config.EncantationConfig;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContentRemovalHelperTest {
    private static final ResourceLocation TORCH_ID = ResourceLocation.withDefaultNamespace("torch");
    private static final ResourceLocation PHANTOM_MEMBRANE_ID = ResourceLocation.withDefaultNamespace("phantom_membrane");
    private static final ResourceLocation ZOMBIE_ID = ResourceLocation.withDefaultNamespace("zombie");

    @AfterEach
    void clearSyncedConfig() {
        EncantationConfig.clearServerSync();
    }

    @Test
    void glowLichenToggleOperatesIndependentlyOfPhantomToggle() {
        assertTrue(ContentRemovalHelper.isItemIdRemoved(ContentRemovalHelper.GLOW_LICHEN_ID, true, false));
        assertTrue(ContentRemovalHelper.isGlowLichenBlockId(ContentRemovalHelper.GLOW_LICHEN_ID, true));
        assertFalse(ContentRemovalHelper.isItemIdRemoved(ContentRemovalHelper.PHANTOM_SPAWN_EGG_ID, true, false));
        assertFalse(ContentRemovalHelper.isEntityIdRemoved(ContentRemovalHelper.PHANTOM_ID, false));

        assertFalse(ContentRemovalHelper.isItemIdRemoved(ContentRemovalHelper.GLOW_LICHEN_ID, false, true));
        assertFalse(ContentRemovalHelper.isGlowLichenBlockId(ContentRemovalHelper.GLOW_LICHEN_ID, false));
    }

    @Test
    void phantomToggleRemovesPhantomsAndSpawnEggsWithoutAffectingUnrelatedItemsOrMembrane() {
        assertTrue(ContentRemovalHelper.isItemIdRemoved(ContentRemovalHelper.PHANTOM_SPAWN_EGG_ID, false, true));
        assertTrue(ContentRemovalHelper.isEntityIdRemoved(ContentRemovalHelper.PHANTOM_ID, true));
        assertFalse(ContentRemovalHelper.isItemIdRemoved(PHANTOM_MEMBRANE_ID, true, true));
        assertFalse(ContentRemovalHelper.isItemIdRemoved(TORCH_ID, true, true));
        assertFalse(ContentRemovalHelper.isEntityIdRemoved(ZOMBIE_ID, true));

        assertFalse(ContentRemovalHelper.isItemIdRemoved(ContentRemovalHelper.PHANTOM_SPAWN_EGG_ID, false, false));
        assertFalse(ContentRemovalHelper.isEntityIdRemoved(ContentRemovalHelper.PHANTOM_ID, false));
    }

    @Test
    void nullIdsNeverMatchRemovalPredicates() {
        assertFalse(ContentRemovalHelper.isItemIdRemoved(null, true, true));
        assertFalse(ContentRemovalHelper.isEntityIdRemoved(null, true));
        assertFalse(ContentRemovalHelper.isGlowLichenBlockId(null, true));
    }

    @Test
    void serverSyncOverridesClientRemovalConfigValues() {
        EncantationConfig.applyServerSync(true, true, true, true, false, false);
        assertFalse(EncantationConfig.isRemoveGlowLichenEnabled(true));
        assertFalse(EncantationConfig.isRemovePhantomsEnabled(true));
        assertTrue(EncantationConfig.isRemoveGlowLichenEnabled(false));
        assertTrue(EncantationConfig.isRemovePhantomsEnabled(false));

        EncantationConfig.clearServerSync();
        assertTrue(EncantationConfig.isRemoveGlowLichenEnabled(true));
        assertTrue(EncantationConfig.isRemovePhantomsEnabled(true));
    }
}
