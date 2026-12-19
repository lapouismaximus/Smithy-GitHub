package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Набор отмеченных блоков измерения, сохраняется вместе с миром: грядки, которые не затоптать (мотыга с паучьим ядом),
 * песок, который не осыпается (лопата с паучьим ядом), светящиеся тропинки (лопата с опалесцирующей тушью).
 */
final class MarkedBlocks extends SavedData {
    static final String STURDY_FARMLAND = "sturdy_farmland", HELD_SAND = "held_sand", GLOW_PATH = "glow_path", FAST_PATH = "fast_path", CLEAN_FARMLAND = "clean_farmland";

    private final LongOpenHashSet set = new LongOpenHashSet();

    static MarkedBlocks of(ServerLevel level, String kind) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(MarkedBlocks::new, MarkedBlocks::load, null),
                ImmersiveSmithing.MODID + "_" + kind);
    }

    private static MarkedBlocks load(CompoundTag tag, HolderLookup.Provider registries) {
        MarkedBlocks s = new MarkedBlocks();
        for (long l : tag.getLongArray("pos")) s.set.add(l);
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("pos", set.toLongArray());
        return tag;
    }

    void add(BlockPos p) { if (set.add(p.asLong())) setDirty(); }

    void remove(BlockPos p) { if (set.remove(p.asLong())) setDirty(); }

    boolean has(BlockPos p) { return set.contains(p.asLong()); }

    boolean isEmpty() { return set.isEmpty(); }

    /** Копия позиций: по ней можно ходить и менять набор. */
    long[] snapshot() { return set.toLongArray(); }
}
