package com.encantation.rail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Per-dimension {@link SavedData} recording spline connections whose partner chunk was unloaded
 * when the first endpoint was broken, ensuring the unloaded partner prunes its stale half on load
 * without ever duplicating refunded rails—even if the first chunk unloads in the meantime.
 */
public final class SplineRailOrphanSavedData extends SavedData {
    public static final String DATA_NAME = "encantation_spline_rail_orphans";

    private static final String TAG_ENTRIES = "PendingDetaches";
    private static final String TAG_TARGET = "Target";
    private static final String TAG_PARTNERS = "Partners";

    private static final SavedData.Factory<SplineRailOrphanSavedData> FACTORY =
            new SavedData.Factory<>(SplineRailOrphanSavedData::new, SplineRailOrphanSavedData::load);

    private final Map<BlockPos, Set<BlockPos>> pendingByTarget = new LinkedHashMap<>();

    public SplineRailOrphanSavedData() {
    }

    public static SplineRailOrphanSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public static SplineRailOrphanSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        SplineRailOrphanSavedData data = new SplineRailOrphanSavedData();
        if (tag.contains(TAG_ENTRIES, Tag.TAG_LIST)) {
            ListTag list = tag.getList(TAG_ENTRIES, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                if (!entry.contains(TAG_TARGET, Tag.TAG_LONG) || !entry.contains(TAG_PARTNERS, Tag.TAG_LONG_ARRAY)) {
                    continue;
                }
                BlockPos target = BlockPos.of(entry.getLong(TAG_TARGET));
                long[] partners = entry.getLongArray(TAG_PARTNERS);
                if (partners.length == 0) {
                    continue;
                }
                Set<BlockPos> set = new LinkedHashSet<>(partners.length);
                for (long packed : partners) {
                    set.add(BlockPos.of(packed));
                }
                data.pendingByTarget.put(target, set);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (this.pendingByTarget.isEmpty()) {
            return tag;
        }
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, Set<BlockPos>> mapEntry : this.pendingByTarget.entrySet()) {
            Set<BlockPos> partners = mapEntry.getValue();
            if (partners.isEmpty()) {
                continue;
            }
            CompoundTag entry = new CompoundTag();
            entry.putLong(TAG_TARGET, mapEntry.getKey().asLong());
            long[] packed = new long[partners.size()];
            int idx = 0;
            for (BlockPos partner : partners) {
                packed[idx++] = partner.asLong();
            }
            entry.putLongArray(TAG_PARTNERS, packed);
            list.add(entry);
        }
        if (!list.isEmpty()) {
            tag.put(TAG_ENTRIES, list);
        }
        return tag;
    }

    public void recordPendingDetach(BlockPos unloadedTargetAnchor, BlockPos brokenPartner) {
        Set<BlockPos> set = this.pendingByTarget.computeIfAbsent(
                unloadedTargetAnchor.immutable(), ignored -> new LinkedHashSet<>()
        );
        if (set.add(brokenPartner.immutable())) {
            setDirty();
        }
    }

    public void clearPendingDetachPair(BlockPos posA, BlockPos posB) {
        boolean changed = removeSingle(posA, posB);
        changed |= removeSingle(posB, posA);
        if (changed) {
            setDirty();
        }
    }

    public Set<BlockPos> consumePendingDetaches(BlockPos targetAnchor) {
        Set<BlockPos> removed = this.pendingByTarget.remove(targetAnchor);
        if (removed == null || removed.isEmpty()) {
            return Collections.emptySet();
        }
        setDirty();
        return Collections.unmodifiableSet(removed);
    }

    private boolean removeSingle(BlockPos target, BlockPos partner) {
        Set<BlockPos> set = this.pendingByTarget.get(target);
        if (set == null || !set.remove(partner)) {
            return false;
        }
        if (set.isEmpty()) {
            this.pendingByTarget.remove(target);
        }
        return true;
    }
}
