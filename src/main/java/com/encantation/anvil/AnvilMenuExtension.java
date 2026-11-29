package com.encantation.anvil;

/**
 * Duck interface implemented by {@link com.encantation.mixin.AnvilMenuMixin} so client UI
 * code can query whether the 4-slot Anvil Rework layout is active on a given menu instance.
 */
public interface AnvilMenuExtension {
    int REWORK_TEMPLATE_SLOT = 0;
    int REWORK_ITEM_SLOT = 1;
    int REWORK_MATERIAL_SLOT = 2;
    int REWORK_RESULT_SLOT = 3;

    int REWORK_TEMPLATE_SLOT_X = 17;
    int REWORK_ITEM_SLOT_X = 41;
    int REWORK_MATERIAL_SLOT_X = 84;
    int REWORK_RESULT_SLOT_X = 142;
    int REWORK_SLOT_Y = 47;

    boolean encantation$isReworkEnabled();
}
