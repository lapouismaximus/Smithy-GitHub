package com.immersivesmithing.block.entity;

import com.immersivesmithing.smithing.Heat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Сосуд, в котором остывает одна деталь: бочка с песком (отжиг) и закалочный чан. Помнит, с какой температурой
 * и когда деталь туда легла; текущая температура считается по кривой остывания сосуда, поэтому клиенту хватает
 * этих двух чисел.
 */
public abstract class MetalVesselBlockEntity extends BlockEntity {
    protected ItemStack item = ItemStack.EMPTY;
    protected float startTemp = Heat.AMBIENT;
    protected long startTime;
    /** Во сколько раз быстрее идёт отсчёт (набор «Студёная вода» на 3 части: отжиг вдвое быстрее). */
    protected int speed = 1;

    protected MetalVesselBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** За сколько тиков деталь остывает до комнатной. */
    public abstract int duration();

    /** Доля остывания (0 — только положили, 1 — остыла) → во сколько раз меньше перепад температур. */
    protected abstract float remaining(float progress);

    public boolean isEmpty() {
        return item.isEmpty();
    }

    /** Влезет ли ещё эта деталь (обычно — только в пустой сосуд). */
    public boolean canAccept(ItemStack stack) {
        return item.isEmpty();
    }

    public ItemStack getItem() {
        return item;
    }

    /** Сколько отсчёта прошло (с учётом ускорения), тиков. */
    public long elapsed(long now) {
        return Math.max(0, now - startTime) * speed;
    }

    public float progress(long now) {
        return Math.min(1.0F, elapsed(now) / (float) duration());
    }

    public int ticksLeft(long now) {
        return (int) Math.max(0, (duration() - elapsed(now)) / speed);
    }

    public boolean isDone(long now) {
        return !item.isEmpty() && elapsed(now) >= duration();
    }

    public float temperatureAt(long now) {
        if (item.isEmpty()) return Heat.AMBIENT;
        return Heat.AMBIENT + (startTemp - Heat.AMBIENT) * remaining(progress(now));
    }

    public float getTemperature() {
        return level == null ? startTemp : temperatureAt(level.getGameTime());
    }

    /** Кладёт одну деталь с её текущей температурой. */
    public void put(ItemStack stack, float temperature) {
        put(stack, temperature, 1);
    }

    /** Кладёт деталь; speed — во сколько раз быстрее отсчёт. */
    public void put(ItemStack stack, float temperature, int speed) {
        if (level == null) return;
        item = stack.copyWithCount(1);
        startTemp = Math.max(Heat.AMBIENT, temperature);
        startTime = level.getGameTime();
        this.speed = Math.max(1, speed);
        sync();
    }

    /** Забирает деталь как есть (с той температурой, что у неё сейчас). */
    public ItemStack take() {
        if (item.isEmpty() || level == null) return ItemStack.EMPTY;
        ItemStack out = Heat.apply(item.copy(), getTemperature(), level.getGameTime());
        item = ItemStack.EMPTY;
        sync();
        return out;
    }

    public void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Item", item.saveOptional(registries));
        tag.putFloat("StartT", startTemp);
        tag.putLong("StartTime", startTime);
        tag.putInt("Speed", speed);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        item = ItemStack.parseOptional(registries, tag.getCompound("Item"));
        startTemp = tag.contains("StartT") ? tag.getFloat("StartT") : Heat.AMBIENT;
        startTime = tag.getLong("StartTime");
        speed = Math.max(1, tag.getInt("Speed"));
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
