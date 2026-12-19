package com.immersivesmithing.block.entity;

import com.immersivesmithing.block.QuenchTubBlock;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModParticles;
import com.immersivesmithing.smithing.Annealing;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Tempering;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Закалочный чан: деталь лежит на дне и за {@link Tempering#QUENCH_TICKS} тиков остывает до комнатной —
 * сначала быстро, потом медленнее. Пока она горячая, с неё поднимаются пузыри, с поверхности идёт пар, чан булькает.
 * Когда остыла, решается исход: закалена (ступень по отжигу), не засчитана (перегрев) или треснула.
 */
public class QuenchTubBlockEntity extends MetalVesselBlockEntity {
    public enum Outcome { NONE, TEMPERED, OVERHEATED, CRACKED }

    /** Полный чан — на столько закалок; после последней жидкость выкипает и чан пустеет. */
    public static final int FULL = 2;
    /** Сколько тиков идёт смешивание (смена жидкости) и опускание уровня. */
    public static final int MIX_TICKS = 40, LEVEL_TICKS = 20;
    /** Поверхность при полном чане и при половине, доли блока. */
    public static final double FULL_Y = 7.0 / 16.0, HALF_Y = 4.5 / 16.0;

    private Tempering.Medium medium = Tempering.Medium.WATER;
    private Outcome outcome = Outcome.NONE;
    /** Жидкость в чане (null — пусто) и сколько закалок она ещё выдержит. */
    @org.jetbrains.annotations.Nullable
    private Tempering.Medium liquid;
    private int uses;
    /** Для анимаций: прежняя жидкость и когда началось смешивание; прежний запас и когда начал меняться уровень. */
    @org.jetbrains.annotations.Nullable
    private Tempering.Medium prevLiquid;
    private long mixStart = Long.MIN_VALUE / 2;
    private int prevUses;
    private long levelStart = Long.MIN_VALUE / 2;

    public QuenchTubBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.QUENCH_TUB.get(), pos, state);
    }

    @org.jetbrains.annotations.Nullable
    public Tempering.Medium getLiquid() {
        return liquid;
    }

    public int getUses() {
        return uses;
    }

    public boolean hasLiquid() {
        return liquid != null && uses > 0;
    }

    /** Налить полный чан. */
    public void fill(Tempering.Medium medium) {
        setLevel(medium, FULL);
    }

    /** Вычерпать всё. */
    public void drain() {
        setLevel(null, 0);
    }

    private void setLevel(@org.jetbrains.annotations.Nullable Tempering.Medium medium, int amount) {
        prevUses = uses;
        levelStart = level == null ? 0 : level.getGameTime();
        if (liquid != null) lastLiquid = liquid;
        liquid = medium;
        prevLiquid = medium;
        mixStart = Long.MIN_VALUE / 2;
        uses = amount;
        sync();
    }

    /** Добавили компонент в полный чан воды — вода превращается в другую жидкость (с анимацией смешивания). */
    public void mix(Tempering.Medium into) {
        prevLiquid = liquid;
        liquid = into;
        mixStart = level == null ? 0 : level.getGameTime();
        sync();
    }

    /** Закалка забрала часть жидкости; после последней чан пуст. */
    private void consume() {
        long now = level.getGameTime();
        prevUses = uses;
        levelStart = now;
        uses = Math.max(0, uses - 1);
        if (uses == 0) {
            lastLiquid = liquid;
            liquid = null;
        }
    }

    /** Брошенный в чан горячий металл (через Q или в клещах) забрал одно использование жидкости. */
    public void useUp() {
        if (level == null || !hasLiquid()) return;
        consume();
        sync();
    }

    /** Жидкость видна (в том числе пока уходит последняя). */
    public boolean showsLiquid(float partialTick) {
        if (hasLiquid()) return true;
        return level != null && lastLiquid != null && level.getGameTime() - levelStart + partialTick < LEVEL_TICKS;
    }

    private static double heightFor(int uses) {
        return uses >= FULL ? FULL_Y : uses == 1 ? HALF_Y : 1.0 / 16.0;
    }

    /** Высота поверхности жидкости (доли блока), с плавным опусканием после закалки. */
    public double surfaceY(float partialTick) {
        if (level == null) return heightFor(uses);
        float t = Math.min(1.0F, (level.getGameTime() - levelStart + partialTick) / LEVEL_TICKS);
        t = t * t * (3 - 2 * t);
        return heightFor(prevUses) + (heightFor(uses) - heightFor(prevUses)) * t;
    }

    /** Жидкость, видимая под новой при смешивании (null — смешивания нет). */
    @org.jetbrains.annotations.Nullable
    public Tempering.Medium mixingFrom() {
        return prevLiquid != liquid ? prevLiquid : null;
    }

    /** Ход смешивания 0..1 (1 — закончилось). */
    public float mixProgress(float partialTick) {
        if (level == null || mixingFrom() == null) return 1.0F;
        return Math.min(1.0F, (level.getGameTime() - mixStart + partialTick) / MIX_TICKS);
    }

    /** Жидкость, которую уровень ещё показывает, пока опускается до дна после последней закалки. */
    @org.jetbrains.annotations.Nullable
    public Tempering.Medium visibleLiquid() {
        return liquid != null ? liquid : lastLiquid;
    }

    @org.jetbrains.annotations.Nullable
    private Tempering.Medium lastLiquid;

    @Override
    public int duration() {
        return Tempering.QUENCH_TICKS;
    }

    /** В жидкости жар уходит быстро в начале и всё медленнее к концу. */
    @Override
    protected float remaining(float progress) {
        float k = 1.0F - progress;
        return k * k;
    }

    public Outcome getOutcome() {
        return outcome;
    }

    /** Идёт закалка (деталь ещё остывает). */
    public boolean isQuenching() {
        return !item.isEmpty() && outcome == Outcome.NONE;
    }

    public void put(ItemStack stack, float temperature, Tempering.Medium medium) {
        this.medium = medium;
        outcome = Outcome.NONE;
        super.put(stack, temperature);
        item.remove(com.immersivesmithing.registry.ModDataComponents.HEAT.get());
    }

    /** Вынули раньше срока — закалки нет, деталь как была (с текущей температурой). */
    @Override
    public ItemStack take() {
        ItemStack out = super.take();
        outcome = Outcome.NONE;
        return out;
    }

    /** Остыла — исход закалки. */
    private void resolve(Level level) {
        RandomSource random = level.random;
        int anneal = Math.max(Annealing.BAD, Annealing.of(item));
        BlockPos pos = worldPosition;
        com.immersivesmithing.smithing.Alloy alloy = com.immersivesmithing.smithing.Alloy.of(item);
        if (startTemp < alloy.quenchMin()) {
            // холоднее окна закалки — только поверхностная закалка, без риска
            Tempering.temper(item, medium, Tempering.SURFACE);
            outcome = Outcome.TEMPERED;
            level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.8F, 0.8F);
        } else if (random.nextFloat() < Tempering.crackChance(anneal, medium, startTemp, alloy)) {
            item = com.immersivesmithing.smithing.Scrap.cracked(item); // треснула — в чане лом (от навершия меча и клина — пыль)
            outcome = Outcome.CRACKED;
            level.playSound(null, pos, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 1.0F, 0.7F);
        } else if (startTemp > alloy.quenchMax()) {
            outcome = Outcome.OVERHEATED;
            level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.8F, 0.6F);
        } else {
            Tempering.temper(item, medium, Tempering.rollGrade(anneal, random));
            outcome = Outcome.TEMPERED;
            level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.8F, 0.8F);
        }
        consume();
        sync();
    }

    /** Насколько ещё горячая деталь (1 — только легла, 0 — остыла). */
    public float heatLeft(long now) {
        return isQuenching() ? remaining(progress(now)) : 0.0F;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, QuenchTubBlockEntity tub) {
        if (!tub.isQuenching()) return;
        long now = level.getGameTime();
        if (tub.isDone(now)) {
            tub.resolve(level);
            return;
        }
        // бульканье: чем горячее, тем чаще
        float h = tub.heatLeft(now);
        if (level.random.nextFloat() < 0.05F + 0.35F * h) {
            level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS,
                    0.3F + 0.5F * h, 0.8F + level.random.nextFloat() * 0.5F);
        }
        if (h > 0.4F && level.random.nextFloat() < 0.06F * h) {
            level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.6F * h, 1.0F);
        }
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, QuenchTubBlockEntity tub) {
        RandomSource r = level.random;
        boolean alongX = QuenchTubBlock.alongX(state);
        double cx = pos.getX() + 0.5, cz = pos.getZ() + 0.5;
        // смешивание: цветная взвесь закручивается от середины к краям и поднимаются пузыри
        float mix = tub.mixProgress(0);
        if (mix < 1.0F && tub.liquid != null) {
            double surfaceMix = pos.getY() + tub.surfaceY(0);
            int c = tub.liquid.color;
            org.joml.Vector3f rgb = new org.joml.Vector3f(((c >> 16) & 255) / 255F, ((c >> 8) & 255) / 255F, (c & 255) / 255F);
            for (int i = 0; i < 2; i++) {
                double ang = (level.getGameTime() * 0.5 + i * Math.PI) + r.nextDouble() * 0.6;
                double rad = 0.05 + 0.3 * mix;
                double a = Math.cos(ang) * rad, b = Math.sin(ang) * rad * 0.45;
                level.addParticle(new net.minecraft.core.particles.DustParticleOptions(rgb, 0.6F),
                        cx + (alongX ? a : b), surfaceMix + 0.02, cz + (alongX ? b : a), 0, 0.01, 0);
            }
            if (r.nextFloat() < 0.5F) {
                double a = (r.nextDouble() - 0.5) * 0.6, b = (r.nextDouble() - 0.5) * 0.25;
                level.addParticle(ModParticles.QUENCH_BUBBLE.get(), cx + (alongX ? a : b), pos.getY() + 0.08,
                        cz + (alongX ? b : a), 0, 0.03 + r.nextDouble() * 0.03, 0);
            }
            if (tub.liquid.glows && r.nextFloat() < 0.3F) {
                double a = (r.nextDouble() - 0.5) * 0.6, b = (r.nextDouble() - 0.5) * 0.25;
                level.addParticle(net.minecraft.core.particles.ParticleTypes.GLOW, cx + (alongX ? a : b), surfaceMix + 0.03,
                        cz + (alongX ? b : a), 0, 0.02, 0);
            }
        }
        if (!tub.isQuenching()) return;
        float h = tub.heatLeft(level.getGameTime());
        if (h <= 0.01F) return;
        double bottom = pos.getY() + QuenchTubBlock.ITEM_Y, surface = pos.getY() + tub.surfaceY(0);
        // пузыри — с поверхности детали
        int bubbles = (int) (h * 3) + (r.nextFloat() < h * 3 % 1 ? 1 : 0);
        for (int i = 0; i < bubbles; i++) {
            double a = (r.nextDouble() - 0.5) * 0.32, b = (r.nextDouble() - 0.5) * 0.18;
            level.addParticle(ModParticles.QUENCH_BUBBLE.get(), cx + (alongX ? a : b), bottom + r.nextDouble() * 0.03,
                    cz + (alongX ? b : a), 0, 0.03 + r.nextDouble() * 0.03, 0);
        }
        // белый пар с поверхности
        if (r.nextFloat() < 0.15F + 0.5F * h) {
            double a = (r.nextDouble() - 0.5) * 0.6, b = (r.nextDouble() - 0.5) * 0.25;
            level.addAlwaysVisibleParticle(ModParticles.QUENCH_STEAM.get(), true, cx + (alongX ? a : b), surface + 0.02,
                    cz + (alongX ? b : a), (r.nextDouble() - 0.5) * 0.01, 0.03 + 0.04 * h, (r.nextDouble() - 0.5) * 0.01);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Medium", medium.getSerializedName());
        tag.putString("Outcome", outcome.name());
        if (liquid != null) tag.putString("Liquid", liquid.getSerializedName());
        tag.putInt("Uses", uses);
        if (prevLiquid != null) tag.putString("PrevLiquid", prevLiquid.getSerializedName());
        if (lastLiquid != null) tag.putString("LastLiquid", lastLiquid.getSerializedName());
        tag.putLong("MixStart", mixStart);
        tag.putInt("PrevUses", prevUses);
        tag.putLong("LevelStart", levelStart);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        medium = Tempering.Medium.byName(tag.getString("Medium"), Tempering.Medium.WATER);
        liquid = tag.contains("Liquid") ? Tempering.Medium.byName(tag.getString("Liquid"), null) : null;
        uses = tag.getInt("Uses");
        prevLiquid = tag.contains("PrevLiquid") ? Tempering.Medium.byName(tag.getString("PrevLiquid"), null) : null;
        lastLiquid = tag.contains("LastLiquid") ? Tempering.Medium.byName(tag.getString("LastLiquid"), null) : null;
        mixStart = tag.contains("MixStart") ? tag.getLong("MixStart") : Long.MIN_VALUE / 2;
        prevUses = tag.contains("PrevUses") ? tag.getInt("PrevUses") : uses;
        levelStart = tag.contains("LevelStart") ? tag.getLong("LevelStart") : Long.MIN_VALUE / 2;
        try {
            outcome = Outcome.valueOf(tag.getString("Outcome"));
        } catch (IllegalArgumentException e) {
            outcome = Outcome.NONE;
        }
    }

    /** Температура для табличек: после исхода — комнатная. */
    @Override
    public float temperatureAt(long now) {
        return outcome == Outcome.NONE ? super.temperatureAt(now) : Heat.AMBIENT;
    }
}
