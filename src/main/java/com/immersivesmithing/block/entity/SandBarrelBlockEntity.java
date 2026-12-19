package com.immersivesmithing.block.entity;

import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.smithing.Annealing;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Бочка с песком: деталь отжигается, медленно остывая {@link Annealing#TICKS} тиков. Вынули раньше — отжиг не
 * засчитан (и прежний сбрасывается); пролежала весь срок — получает качество по температуре, с которой легла.
 * <p>
 * Бочка поделена на {@link #SLOTS} четверти: в каждую втыкается одна деталь (любая), у каждой свой отсчёт и своё
 * постоянное место ({@link #slotOf}). Первая лежит в полях сосуда, остальные — в {@link #more}; достают по порядку,
 * как клали.
 */
public class SandBarrelBlockEntity extends MetalVesselBlockEntity {
    public static final int SLOTS = 4;

    /** Ещё одна деталь в песке: с какой температурой и когда легла, в какой четверти. */
    public record Entry(ItemStack item, float startTemp, long startTime, int speed, int slot) {}

    private final List<Entry> more = new ArrayList<>();
    /** Четверть первой детали. */
    private int firstSlot;

    public SandBarrelBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SAND_BARREL.get(), pos, state);
    }

    @Override
    public int duration() {
        return Annealing.TICKS;
    }

    /** Песок держит жар: остывание ровное, по прямой. */
    @Override
    protected float remaining(float progress) {
        return 1.0F - progress;
    }

    /** Качество отжига, который получит (или уже получила) первая деталь. */
    public int grade() {
        return Annealing.grade(startTemp, com.immersivesmithing.smithing.Alloy.of(item));
    }

    /** Качество отжига детали i — по температуре, с которой она легла, и её металлу. */
    public int grade(int i) {
        Entry e = entry(i);
        return Annealing.grade(e.startTemp(), com.immersivesmithing.smithing.Alloy.of(e.item()));
    }

    /** Сколько деталей в песке. */
    public int count() {
        return item.isEmpty() ? 0 : 1 + more.size();
    }

    /** Деталь i (0 — первая) с её стартом. */
    public Entry entry(int i) {
        return i == 0 ? new Entry(item, startTemp, startTime, speed, firstSlot) : more.get(i - 1);
    }

    /** Четверть бочки (0..3), где стоит деталь i. */
    public int slotOf(int i) {
        return entry(i).slot();
    }

    /** Первая свободная четверть. */
    private int freeSlot() {
        for (int s = 0; s < SLOTS; s++) {
            boolean used = false;
            for (int i = 0; i < count(); i++) if (slotOf(i) == s) used = true;
            if (!used) return s;
        }
        return 0;
    }

    public float temperatureAt(int i, long now) {
        Entry e = entry(i);
        float progress = Math.min(1.0F, Math.max(0, now - e.startTime()) * e.speed() / (float) duration());
        return Heat.AMBIENT + (e.startTemp() - Heat.AMBIENT) * remaining(progress);
    }

    public int ticksLeft(int i, long now) {
        Entry e = entry(i);
        return (int) Math.max(0, (duration() - Math.max(0, now - e.startTime()) * e.speed()) / e.speed());
    }

    /** Ход отжига детали i, 0..1. */
    public float progress(int i, long now) {
        Entry e = entry(i);
        return Math.min(1.0F, Math.max(0, now - e.startTime()) * e.speed() / (float) duration());
    }

    public boolean isDone(int i, long now) {
        return ticksLeft(i, now) <= 0;
    }

    @Override
    public boolean canAccept(ItemStack stack) {
        return count() < SLOTS;
    }

    @Override
    public void put(ItemStack stack, float temperature, int speed) {
        if (level == null) return;
        if (item.isEmpty()) {
            firstSlot = freeSlot();
            super.put(stack, temperature, speed);
            item.remove(com.immersivesmithing.registry.ModDataComponents.HEAT.get());
            return;
        }
        ItemStack one = stack.copyWithCount(1);
        one.remove(com.immersivesmithing.registry.ModDataComponents.HEAT.get());
        more.add(new Entry(one, Math.max(Heat.AMBIENT, temperature), level.getGameTime(), Math.max(1, speed), freeSlot()));
        sync();
    }

    @Override
    public ItemStack take() {
        if (item.isEmpty() || level == null) return ItemStack.EMPTY;
        boolean done = isDone(level.getGameTime());
        int grade = grade();
        ItemStack out = super.take();
        // следующая становится первой, но остаётся в своей четверти
        if (!more.isEmpty()) {
            Entry next = more.remove(0);
            item = next.item();
            startTemp = next.startTemp();
            startTime = next.startTime();
            speed = next.speed();
            firstSlot = next.slot();
            sync();
        }
        // не долежала — отжиг обнуляется
        return Annealing.apply(out, done ? grade : Annealing.FAILED);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (Entry e : more) {
            CompoundTag t = new CompoundTag();
            t.put("Item", e.item().saveOptional(registries));
            t.putFloat("StartT", e.startTemp());
            t.putLong("StartTime", e.startTime());
            t.putInt("Speed", e.speed());
            t.putInt("Slot", e.slot());
            list.add(t);
        }
        tag.put("More", list);
        tag.putInt("FirstSlot", firstSlot);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        more.clear();
        firstSlot = tag.getInt("FirstSlot");
        for (Tag t : tag.getList("More", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            ItemStack s = ItemStack.parseOptional(registries, c.getCompound("Item"));
            // старые сохранения — без мест: по порядку
            int slot = c.contains("Slot") ? c.getInt("Slot") : (firstSlot + 1 + more.size()) % SLOTS;
            if (!s.isEmpty()) more.add(new Entry(s, c.getFloat("StartT"), c.getLong("StartTime"), Math.max(1, c.getInt("Speed")), slot));
        }
    }
}
