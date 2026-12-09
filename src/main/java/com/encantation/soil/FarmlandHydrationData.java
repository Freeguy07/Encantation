package com.encantation.soil;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Chunk-level attachment storing hydrated {@code Blocks.FARMLAND} positions mapped to their
 * expiration {@code gameTime}.
 *
 * <p>Map keys are encoded as decimal string representations of {@link BlockPos#asLong()} so
 * {@link net.minecraft.nbt.NbtOps} can serialize {@link Codec#unboundedMap} cleanly, and decoded
 * maps are copied into a mutable {@link HashMap}.
 */
public final class FarmlandHydrationData {
    private static final Codec<BlockPos> BLOCK_POS_STRING_CODEC = Codec.STRING.comapFlatMap(
            key -> {
                try {
                    return DataResult.success(BlockPos.of(Long.parseLong(key)));
                } catch (NumberFormatException ex) {
                    return DataResult.error(() -> "Invalid farmland hydration BlockPos key: '" + key + "'");
                }
            },
            pos -> Long.toString(pos.asLong())
    );

    public static final Codec<FarmlandHydrationData> CODEC = Codec.unboundedMap(BLOCK_POS_STRING_CODEC, Codec.LONG)
            .xmap(FarmlandHydrationData::new, data -> data.expiries);

    private final Map<BlockPos, Long> expiries;

    public FarmlandHydrationData() {
        this.expiries = new HashMap<>();
    }

    public FarmlandHydrationData(Map<BlockPos, Long> initialEntries) {
        this.expiries = new HashMap<>(initialEntries.size());
        for (Map.Entry<BlockPos, Long> entry : initialEntries.entrySet()) {
            this.expiries.put(entry.getKey().immutable(), entry.getValue());
        }
    }

    @Nullable
    public Long getExpiry(BlockPos pos) {
        return this.expiries.get(pos);
    }

    /**
     * Records or updates the hydration expiration timestamp for {@code pos}.
     *
     * @return {@code true} if the stored value changed
     */
    public boolean setExpiry(BlockPos pos, long expiryGameTime) {
        Long previous = this.expiries.put(pos.immutable(), expiryGameTime);
        return previous == null || previous.longValue() != expiryGameTime;
    }

    /**
     * Removes {@code pos} from the map if present.
     *
     * @return {@code true} if an entry was removed
     */
    public boolean remove(BlockPos pos) {
        return this.expiries.remove(pos) != null;
    }

    public boolean isEmpty() {
        return this.expiries.isEmpty();
    }

    public int size() {
        return this.expiries.size();
    }

    public Map<BlockPos, Long> entries() {
        return Collections.unmodifiableMap(this.expiries);
    }
}
