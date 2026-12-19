package com.immersivesmithing.block.entity;

import com.immersivesmithing.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Доска для инструментов: 4 крючка, на каждом — один кузнечный инструмент (со всеми его данными, износом). */
public class ToolRackBlockEntity extends BlockEntity {
    public static final int HOOKS = 4;
    private final ItemStack[] hooks = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};

    public ToolRackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TOOL_RACK.get(), pos, state);
    }

    public ItemStack get(int i) {
        return hooks[i];
    }

    /** Когда инструмент повешен (номер по счётчику доски): повешенный позже висит поверх соседей. */
    private final long[] placed = new long[HOOKS];
    private long counter;

    public void put(int i, ItemStack stack) {
        hooks[i] = stack.copyWithCount(1);
        placed[i] = ++counter;
        sync();
    }

    public ItemStack take(int i) {
        ItemStack out = hooks[i];
        hooks[i] = ItemStack.EMPTY;
        sync();
        return out;
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("HasContent", true); // пустой тег клиент не применяет — флаг пишется всегда
        for (int i = 0; i < HOOKS; i++) {
            if (hooks[i].isEmpty()) continue;
            tag.put("Hook" + i, hooks[i].save(registries));
            tag.putLong("Placed" + i, placed[i]);
        }
        tag.putLong("Counter", counter);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (int i = 0; i < HOOKS; i++) {
            hooks[i] = tag.contains("Hook" + i) ? ItemStack.parseOptional(registries, tag.getCompound("Hook" + i)) : ItemStack.EMPTY;
            placed[i] = tag.getLong("Placed" + i); // в старых сохранениях порядка нет — 0, тогда слева направо
        }
        counter = tag.getLong("Counter");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
