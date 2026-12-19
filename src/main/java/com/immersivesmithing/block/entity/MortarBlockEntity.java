package com.immersivesmithing.block.entity;

import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.recipe.MortarRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Ступка: что в ней лежит (до {@link MortarRecipes#CAPACITY} предметов; натолчённого может быть больше) и сколько
 * раз уже ударили пестиком. После {@link MortarRecipes#STROKES} ударов содержимое превращается в порошок по рецепту.
 */
public class MortarBlockEntity extends BlockEntity {
    /** Не чаще удара в столько тиков (защита от слишком быстрых «ударов» с клиента). */
    private static final int MIN_STROKE_TICKS = 3;

    private final List<ItemStack> contents = new ArrayList<>();
    private int strokes;
    private long lastStroke = -100;

    public MortarBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MORTAR.get(), pos, state);
    }

    public List<ItemStack> getContents() {
        return contents;
    }

    public boolean isEmpty() {
        return contents.isEmpty();
    }

    public int count() {
        int n = 0;
        for (ItemStack s : contents) n += s.getCount();
        return n;
    }

    public int getStrokes() {
        return strokes;
    }

    /** Толчётся ли содержимое (есть рецепт с такими пропорциями). */
    public boolean isGrindable() {
        return MortarRecipes.result(contents) != null || MortarRecipes.isOilBatch(contents);
    }

    public boolean canAdd(ItemStack stack) {
        return !oil && MortarRecipes.canAdd(contents, stack);
    }

    // ---------- Масло из семян ----------

    /** В чаше выжатое масло — его набирают пустым ведром (Shift + ПКМ). */
    private boolean oil;

    public boolean hasOil() {
        return oil;
    }

    /** Набрать масло ведром; false — масла нет. */
    public boolean takeOil() {
        if (!oil) return false;
        oil = false;
        changed();
        return true;
    }

    /** Положить один предмет из стопки (стопку не трогает). */
    public void add(ItemStack stack) {
        ItemStack one = stack.copyWithCount(1);
        for (ItemStack s : contents) {
            if (ItemStack.isSameItemSameComponents(s, one)) {
                s.grow(1);
                strokes = 0;
                changed();
                return;
            }
        }
        contents.add(one);
        strokes = 0;
        changed();
    }

    /** Забрать всё. */
    public List<ItemStack> takeAll() {
        List<ItemStack> out = new ArrayList<>(contents);
        contents.clear();
        strokes = 0;
        changed();
        return out;
    }

    /** Убрать столько-то предметов (ссыпали в банку): содержимое — один вид. */
    public void shrink(int n) {
        if (contents.isEmpty()) return;
        ItemStack s = contents.get(0);
        s.shrink(n);
        if (s.isEmpty()) contents.remove(0);
        strokes = 0;
        changed();
    }

    /**
     * Удар пестиком. Возвращает: −1 — не засчитан (нечего толочь или слишком быстро), 0 — засчитан,
     * 1 — последний: содержимое перетолчено.
     */
    public int stroke(long gameTime) {
        ItemStack result = MortarRecipes.result(contents);
        boolean seeds = MortarRecipes.isOilBatch(contents);
        if ((result == null && !seeds) || gameTime - lastStroke < MIN_STROKE_TICKS) return -1;
        lastStroke = gameTime;
        strokes++;
        if (strokes >= MortarRecipes.STROKES) {
            contents.clear();
            if (seeds) oil = true; // семена выжаты — в чаше ведро масла
            else contents.add(result);
            strokes = 0;
            changed();
            return 1;
        }
        changed();
        return 0;
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (ItemStack s : contents) if (!s.isEmpty()) list.add(s.save(registries));
        tag.put("Contents", list);
        tag.putInt("Strokes", strokes);
        tag.putBoolean("Oil", oil);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        contents.clear();
        ListTag list = tag.getList("Contents", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            ItemStack s = ItemStack.parseOptional(registries, list.getCompound(i));
            if (!s.isEmpty()) contents.add(s);
        }
        strokes = tag.getInt("Strokes");
        oil = tag.getBoolean("Oil");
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
