package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Тигель: в него засыпают порошки (и слитки мифрила для адамантия), до {@link #CAPACITY} штук, ставят клещами в горн.
 * Рецепты — строгие пропорции ({@link Recipe}):
 * <ul>
 *     <li>1 пыль мифриловой руды + 1 угольная пыль = 1 слиток мифрила (в тигле максимум 2) — 1300 °C, 20 с;</li>
 *     <li>1 алмазная пыль + 2 слитка мифрила + 1 призмариновая пыль = 2 слитка адамантия — 2400 °C, 20 с;</li>
 *     <li>2 угольной пыли + 2 огненного порошка = 2 ифритовых угля — запекание от 1000 °C, 2 мин (жарче — быстрее);</li>
 *     <li>лом одного металла: 2 лома = 1 слиток (1 лом — половина) — при температуре плавления этого металла.</li>
 * </ul>
 * Расплав ({@link Alloy}) жидкий, пока тигель не остыл ниже температуры застывания металла; застыл — снова
 * расплавится, если нагреть до его температуры плавления. Жидкий металл разливают в форму литейной подставки.
 * <p>
 * Содержимое хранится компонентом {@link ModDataComponents#CRUCIBLE} — и на предмете (в инвентаре, в клещах, в горне,
 * на подставке), и в стоящем блоке тигля.
 */
public final class Crucible {
    public static final int CAPACITY = 4;
    /**
     * Тигель остывает медленно, °C за тик: с 1600 до застывания мифрила (1400) — полторы минуты на разливку
     * (адамантий 2200 → 2000 — тоже полторы, железо 1400 → 1100 — около 2¼ мин).
     */
    public static final float COOL_PER_TICK = 200.0F / (90 * 20);
    /** Пустой тигель (или только с порошками) жар не держит — остывает втрое быстрее. */
    public static final float EMPTY_COOL_PER_TICK = COOL_PER_TICK * 3;

    /** Как быстро остывает тигель: с расплавом (металлом) — медленно, без него — быстрее. */
    public static float coolRate(Data data) {
        return data.metal() > 0 ? COOL_PER_TICK : EMPTY_COOL_PER_TICK;
    }
    /** Плавка — 20 с при температуре плавления. Прогресс {@link Data#melt} — в десятых долях тика. */
    public static final int MELT_TICKS = 20 * 20;
    /** Запекание ифритового угля — 2 мин при 1000 °C. */
    public static final float BAKE_TEMP = 1000.0F;
    public static final int BAKE_TICKS = 120 * 20;
    private static final int UNIT = 10;

    private Crucible() {}

    /** Что получится из содержимого тигля. */
    public enum Recipe {
        MITHRIL, IRON, ADAMANTIUM, BLAZE_COAL, REMELT, SCRAP;

        /** С какой температуры идёт. */
        public float temperature(Data d) {
            return switch (this) {
                case MITHRIL -> Alloy.MITHRIL.meltTemp;
                case IRON -> Alloy.IRON.meltTemp;
                case ADAMANTIUM -> Alloy.ADAMANTIUM.meltTemp;
                case BLAZE_COAL -> BAKE_TEMP;
                case REMELT -> d.alloy().meltTemp;
                case SCRAP -> scrapAlloy(d).meltTemp;
            };
        }

        /** Сколько секунд при этой температуре. */
        public int seconds() {
            return (this == BLAZE_COAL ? BAKE_TICKS : MELT_TICKS) / 20;
        }

        int total() {
            return (this == BLAZE_COAL ? BAKE_TICKS : MELT_TICKS) * UNIT;
        }

        /** Прогресс за тик: запекание жарче (мехи) идёт быстрее — до ×4. */
        int rate(float temperature) {
            if (this != BLAZE_COAL) return UNIT;
            return Math.round(UNIT * Math.min(4, 1 + (temperature - BAKE_TEMP) / 200));
        }

        /** Сколько получится и чего. */
        public ItemStack result(Data d) {
            return switch (this) {
                case MITHRIL -> new ItemStack(ModItems.MITHRIL_INGOT.get(), d.count(ModItems.MITHRIL_ORE_DUST.get()));
                case IRON -> new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, IRON_PER_DUST);
                case ADAMANTIUM -> new ItemStack(ModItems.ADAMANTIUM_INGOT.get(), 2);
                case BLAZE_COAL -> new ItemStack(ModItems.BLAZE_COAL.get(), 2);
                case REMELT -> new ItemStack(d.alloy().ingot(), Math.max(1, d.metal() / HALVES));
                case SCRAP -> new ItemStack(scrapAlloy(d).ingot(), Math.max(1, scrapHalves(d) / HALVES));
            };
        }
    }

    /** Железо (руда, лом, переплавка) готовится и плавится вдвое быстрее остальных — 10 с вместо 20. */
    public static final int IRON_SPEED = 2;

    /** Сколько секунд при температуре плавки идёт плавка этого металла. */
    public static int meltSeconds(Alloy alloy) {
        return MELT_TICKS / 20 / (alloy == Alloy.IRON ? IRON_SPEED : 1);
    }

    /** Слитков железа из одной пыли железной руды (с одной угольной пылью). */
    public static final int IRON_PER_DUST = 2;

    /** Лома на слиток: 2 лома — слиток, 1 лом — половина слитка (на маленькую заготовку). */
    public static final int SCRAP_PER_INGOT = 2;

    /**
     * Сколько металла (половин слитка) даст переплавка лома и пыли: лом — половина слитка, пыль — четверть
     * (4 пыли — слиток); неполная половина теряется.
     */
    public static int scrapHalves(Data d) {
        int quarters = 0;
        for (ItemStack s : d.powders) quarters += metalQuarters(s);
        return Math.max(1, quarters / 2);
    }

    /** Слиток любого металла (железа, мифрила, адамантия) — его переплавляют в тигле. */
    public static boolean isIngot(ItemStack stack) {
        for (Alloy a : Alloy.values()) if (stack.is(a.ingot())) return true;
        return false;
    }

    /** Сколько металла (четвертей слитка) в стопке для переплавки: слиток — 4, лом — 2, пыль — 1. */
    public static int metalQuarters(ItemStack stack) {
        return isIngot(stack) ? 4 * stack.getCount() : Scrap.quarters(stack);
    }

    /** Металла для переплавки в тигле — не больше двух слитков (как железо из руды). */
    public static final int MAX_METAL_QUARTERS = 2 * 4;

    /** Металл переплавки в тигле (слитки, лом, пыль), если там только они и одного металла; иначе null. */
    @org.jetbrains.annotations.Nullable
    public static Alloy scrapAlloy(Data d) {
        Alloy found = null;
        for (ItemStack s : d.powders) {
            Alloy a = null;
            for (Alloy x : Alloy.values()) if (s.is(x.ingot()) || s.is(Scrap.of(x)) || (Scrap.dust(x) != null && s.is(Scrap.dust(x)))) a = x;
            if (a == null || (found != null && found != a)) return null;
            found = a;
        }
        return found;
    }

    /**
     * @param powders порошки и слитки (стопками по виду); после запекания — ифритовый уголь
     * @param metal   сколько металла внутри, в половинах слитка ({@link #HALVES} на слиток), жидкого или застывшего
     * @param molten  расплавлен ли металл (сбрасывается, когда тигель остыл ниже температуры застывания)
     * @param melt    прогресс плавки/запекания, десятые доли тика
     * @param alloy   какой металл
     */
    public record Data(List<ItemStack> powders, int metal, boolean molten, int melt, Alloy alloy) {
        public static final Data EMPTY = new Data(List.of(), 0, false, 0, Alloy.MITHRIL);

        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemStack.CODEC.listOf().optionalFieldOf("powders", List.of()).forGetter(Data::powders),
                Codec.INT.optionalFieldOf("metal", 0).forGetter(Data::metal),
                Codec.BOOL.optionalFieldOf("molten", false).forGetter(Data::molten),
                Codec.INT.optionalFieldOf("melt", 0).forGetter(Data::melt),
                Codec.STRING.optionalFieldOf("alloy", "mithril").xmap(Alloy::byId, Alloy::id).forGetter(Data::alloy)
        ).apply(i, Data::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, Data> STREAM_CODEC = StreamCodec.composite(
                ItemStack.LIST_STREAM_CODEC, Data::powders,
                ByteBufCodecs.VAR_INT, Data::metal,
                ByteBufCodecs.BOOL, Data::molten,
                ByteBufCodecs.VAR_INT, Data::melt,
                ByteBufCodecs.STRING_UTF8.map(Alloy::byId, Alloy::id), Data::alloy,
                Data::new);

        public Data {
            List<ItemStack> copy = new ArrayList<>();
            for (ItemStack s : powders) if (!s.isEmpty()) copy.add(s.copy());
            powders = List.copyOf(copy);
        }

        public Data(List<ItemStack> powders, int metal, boolean molten, int melt) {
            this(powders, metal, molten, melt, Alloy.MITHRIL);
        }

        public boolean isEmpty() {
            return powders.isEmpty() && metal <= 0;
        }

        public int powderCount() {
            int n = 0;
            for (ItemStack s : powders) n += s.getCount();
            return n;
        }

        public int count(Item item) {
            int n = 0;
            for (ItemStack s : powders) if (s.is(item)) n += s.getCount();
            return n;
        }

        public Data withMolten(boolean m) {
            return new Data(powders, metal, m, melt, alloy);
        }

        public Data withMelt(int m) {
            return new Data(powders, metal, molten, m, alloy);
        }

        /** Доля готовности плавки/запекания, 0..1. */
        public float progress() {
            Recipe r = recipe(this);
            return r == null ? 0 : Math.min(1, melt / (float) r.total());
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Data d && metal == d.metal && molten == d.molten && melt == d.melt && alloy == d.alloy
                    && ItemStack.listMatches(powders, d.powders);
        }

        @Override
        public int hashCode() {
            return ItemStack.hashStackList(powders) * 31 + metal * 7 + (molten ? 1 : 0) + melt * 131 + alloy.ordinal() * 17;
        }
    }

    /** Тигель любой: глиняный или кварцевый. */
    public static boolean is(ItemStack stack) {
        return stack.is(ModItems.CRUCIBLE.get()) || stack.is(ModItems.QUARTZ_CRUCIBLE.get());
    }

    /** Кварцевый тигель — выдерживает жар ифритового угля (адамантий). */
    public static boolean isQuartz(ItemStack stack) {
        return stack.is(ModItems.QUARTZ_CRUCIBLE.get());
    }

    /** Глиняный тигель выше этой температуры трескается ({@link #CRACK_TICKS} — и сгорает вместе с содержимым). */
    public static final float CLAY_CRACK = 1800.0F;
    public static final int CRACK_TICKS = 200;

    public static Data of(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.CRUCIBLE.get(), Data.EMPTY);
    }

    /**
     * То же для тигля в мире: сперва жар пересчитывается на «сейчас». Скорость остывания зависит от того, есть ли
     * металл ({@link #coolRate}), и без пересчёта новая скорость легла бы задним числом на всё время с прошлой отметки —
     * вылили расплав, и тигель скачком остыл на сотни градусов (налили — скачком нагрелся).
     */
    public static ItemStack with(ItemStack stack, Data data, net.minecraft.world.level.Level level) {
        if (stack.has(ModDataComponents.HEAT.get())) Heat.apply(stack, Heat.of(stack, level), level.getGameTime());
        return with(stack, data);
    }

    public static ItemStack with(ItemStack stack, Data data) {
        if (data.isEmpty() && data.melt == 0) stack.remove(ModDataComponents.CRUCIBLE.get());
        else stack.set(ModDataComponents.CRUCIBLE.get(), data);
        return stack;
    }

    /** Что можно засыпать: порошки для банок, слитки (переплавка; мифрил — ещё и на адамантий), лом и пыль. */
    public static boolean isIngredient(ItemStack stack) {
        JarPowder p = JarPowder.of(stack);
        // глина — не порошок: в тигель не идёт
        return (p != null && p != JarPowder.CLAY && p != JarPowder.QUARTZ_CLAY) || isIngot(stack)
                || Scrap.is(stack) || Scrap.isDust(stack);
    }

    /** Можно ли досыпать: пока в тигле нет металла, есть место и металла на переплавку не больше двух слитков. */
    public static boolean canAdd(Data data, ItemStack stack) {
        if (!isIngredient(stack) || data.metal > 0 || data.powderCount() >= CAPACITY) return false;
        int add = metalQuarters(stack.copyWithCount(1));
        if (add == 0) return true;
        int have = 0;
        for (ItemStack s : data.powders) have += metalQuarters(s);
        return have + add <= MAX_METAL_QUARTERS;
    }

    public static Data add(Data data, ItemStack stack) {
        ItemStack one = stack.copyWithCount(1);
        one.remove(ModDataComponents.HEAT.get()); // горячий слиток в тигле — просто металл
        List<ItemStack> list = new ArrayList<>();
        boolean merged = false;
        for (ItemStack s : data.powders) {
            ItemStack c = s.copy();
            if (!merged && ItemStack.isSameItemSameComponents(c, one)) {
                c.grow(1);
                merged = true;
            }
            list.add(c);
        }
        if (!merged) list.add(one);
        return new Data(list, data.metal, data.molten, 0, data.alloy);
    }

    /** Рецепт по содержимому (в кварцевом тигле); null — ничего не выйдет. */
    public static Recipe recipe(Data d) {
        return recipe(d, true);
    }

    /** Как {@link #recipe(Data)}, но адамантий — только в кварцевом тигле. */
    public static Recipe recipe(Data d, boolean quartz) {
        Recipe r = recipeAny(d);
        if (r == null || quartz) return r;
        // мифрил и адамантий (и их переплавка) — только в кварцевом тигле
        boolean needs = switch (r) {
            case MITHRIL -> Alloy.MITHRIL.needsQuartz();
            case ADAMANTIUM -> Alloy.ADAMANTIUM.needsQuartz();
            case IRON -> Alloy.IRON.needsQuartz();
            case REMELT -> d.alloy.needsQuartz();
            case SCRAP -> scrapAlloy(d).needsQuartz();
            case BLAZE_COAL -> false;
        };
        return needs ? null : r;
    }

    /** Состав — на адамантий, но тигель глиняный. */
    public static boolean needsQuartz(Data d, boolean quartz) {
        return !quartz && recipeAny(d) != null && recipe(d, false) == null;
    }

    private static Recipe recipeAny(Data d) {
        if (d.metal > 0) return d.molten ? null : Recipe.REMELT;
        int n = d.powderCount();
        if (n == 0) return null;
        if (scrapAlloy(d) != null) return Recipe.SCRAP; // лом одного металла — переплавка
        int ore = d.count(ModItems.MITHRIL_ORE_DUST.get()), coal = d.count(ModItems.COAL_DUST.get());
        if (ore > 0 && ore == coal && ore + coal == n) return Recipe.MITHRIL;
        int iron = d.count(ModItems.IRON_ORE_DUST.get());
        // железо: одна пыль руды с одной угольной — два слитка (больше в тигель не влезет)
        if (iron == 1 && coal == 1 && n == 2) return Recipe.IRON;
        if (n == 4 && d.count(ModItems.DIAMOND_DUST.get()) == 1 && d.count(ModItems.MITHRIL_INGOT.get()) == 2
                && d.count(ModItems.PRISMARINE_DUST.get()) == 1) return Recipe.ADAMANTIUM;
        if (n == 4 && coal == 2 && d.count(net.minecraft.world.item.Items.BLAZE_POWDER) == 2) return Recipe.BLAZE_COAL;
        return null;
    }

    /** Жидкий ли металл при этой температуре тигля. */
    public static boolean isLiquid(Data data, float temperature) {
        return data.metal > 0 && data.molten && temperature >= data.alloy.solidBelow;
    }

    /** Остыл ниже температуры застывания — расплав застыл. */
    public static Data settle(Data data, float temperature) {
        return data.molten && temperature < data.alloy.solidBelow ? data.withMolten(false) : data;
    }

    /**
     * Один тик в горне при этой температуре: пока держится температура рецепта, копится прогресс; набрался — порошки
     * становятся расплавом (или ифритовым углём), застывший металл — снова жидким. Остыл ниже — прогресс замирает.
     */
    public static Data tickInForge(Data data, float temperature, boolean quartz) {
        return tickInForge(data, temperature, quartz, false);
    }

    /**
     * Железо в горне (hearth) плавится уже на пределе угольного горна с мехами ({@link Heat#FORGE_BLAST}): руда с
     * углём, железный лом и застывшее железо — в любом тигле.
     */
    public static final float HEARTH_IRON_MELT = Heat.FORGE_BLAST;

    /** Металл, который даст (или снова расплавит) рецепт; null — не металл (ифритовый уголь). */
    @org.jetbrains.annotations.Nullable
    public static Alloy metalOf(Recipe r, Data d) {
        return switch (r) {
            case MITHRIL -> Alloy.MITHRIL;
            case IRON -> Alloy.IRON;
            case ADAMANTIUM -> Alloy.ADAMANTIUM;
            case BLAZE_COAL -> null;
            case REMELT -> d.alloy;
            case SCRAP -> scrapAlloy(d);
        };
    }

    /** С какой температуры идёт рецепт: в горне железо — с {@link #HEARTH_IRON_MELT}. */
    public static float meltTemperature(Recipe r, Data d, boolean hearth) {
        float t = r.temperature(d);
        return hearth && metalOf(r, d) == Alloy.IRON ? Math.min(t, HEARTH_IRON_MELT) : t;
    }

    /** Как {@link #tickInForge(Data, float, boolean)}; hearth — тигель в горне (железо плавится раньше). */
    public static Data tickInForge(Data data, float temperature, boolean quartz, boolean hearth) {
        data = settle(data, temperature);
        Recipe r = recipe(data, quartz);
        // состав не годится — прогресса нет; просто не хватает жара (вынули из горна, поставили на подставку, горн
        // ещё разгорается) — прогресс стоит и продолжится с того же места
        if (r == null) return data.melt == 0 ? data : data.withMelt(0);
        if (temperature < meltTemperature(r, data, hearth) - 0.5F) return data;
        int rate = r.rate(temperature) * (metalOf(r, data) == Alloy.IRON ? IRON_SPEED : 1);
        int melt = Math.min(r.total(), data.melt + rate);
        if (melt < r.total()) return data.withMelt(melt);
        return switch (r) {
            case MITHRIL -> new Data(List.of(), data.count(ModItems.MITHRIL_ORE_DUST.get()) * HALVES, true, 0, Alloy.MITHRIL);
            case IRON -> new Data(List.of(), IRON_PER_DUST * HALVES, true, 0, Alloy.IRON);
            case ADAMANTIUM -> new Data(List.of(), 2 * HALVES, true, 0, Alloy.ADAMANTIUM);
            case BLAZE_COAL -> new Data(List.of(new ItemStack(ModItems.BLAZE_COAL.get(), 2)), 0, false, 0, data.alloy);
            case REMELT -> new Data(data.powders, data.metal, true, 0, data.alloy);
            // каждый лом — половина слитка
            case SCRAP -> new Data(List.of(), scrapHalves(data), true, 0, scrapAlloy(data));
        };
    }

    /** Бульканье жидкого расплава (на сервере, каждый тик) — только пока из тигля льют в форму: выпуск короткий, булькает часто. */
    public static void bubble(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, Data data,
                              float temperature) {
        if (level.isClientSide || !isLiquid(data, temperature)) return;
        var random = level.getRandom();
        if (random.nextInt(8) == 0) {
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.LAVA_AMBIENT, net.minecraft.sounds.SoundSource.BLOCKS,
                    0.35F + random.nextFloat() * 0.2F, 0.9F + random.nextFloat() * 0.4F);
        } else if (random.nextInt(10) == 0) {
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.LAVA_POP, net.minecraft.sounds.SoundSource.BLOCKS,
                    0.3F + random.nextFloat() * 0.2F, 0.8F + random.nextFloat() * 0.5F);
        }
    }

    /** Половин слитка в одном слитке: металл в тигле считается половинами (маленькая заготовка — половина). */
    public static final int HALVES = 2;

    /** Сколько слитков в тигле — текстом: «2», «1½», «½». */
    public static String ingotsText(int halves) {
        int whole = halves / HALVES;
        boolean half = halves % HALVES != 0;
        return half ? (whole > 0 ? whole + "½" : "½") : String.valueOf(whole);
    }

    /** С какой вероятностью глиняный тигель трескается, когда в него наливают расплав мифрила или адамантия. */
    public static final float CLAY_POUR_CRACK = 0.75F;

    /** Треснет ли тигель от налитого расплава этого металла. */
    public static boolean cracksOnPour(boolean quartz, Alloy alloy, net.minecraft.util.RandomSource random) {
        return !quartz && alloy.needsQuartz() && random.nextFloat() < CLAY_POUR_CRACK;
    }

    /**
     * Что остаётся от треснувшего тигля — половина содержимого: порошков — половина каждой стопки; жидкий металл —
     * ломом (лом — половина слитка, остаток в четверть — пылью); застывший — слитками (остаток в половину — ломом).
     */
    public static List<ItemStack> crackRemains(Data d) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : d.powders) {
            int n = s.getCount() / 2;
            if (n > 0) out.add(s.copyWithCount(n));
        }
        if (d.metal > 0) {
            if (d.molten) {
                int quarters = d.metal; // половина от d.metal половин слитка = d.metal четвертей
                int scrap = quarters / 2, dust = quarters % 2;
                if (scrap > 0) out.add(new ItemStack(Scrap.of(d.alloy), scrap));
                Item du = Scrap.dust(d.alloy);
                if (dust > 0 && du != null) out.add(new ItemStack(du, dust));
            } else {
                int halves = d.metal / 2;
                if (halves / HALVES > 0) out.add(new ItemStack(d.alloy.ingot(), halves / HALVES));
                if (halves % HALVES > 0) out.add(new ItemStack(Scrap.of(d.alloy), halves % HALVES));
            }
        }
        return out;
    }

    /** Отлить столько половин слитка. */
    public static Data pour(Data data, int halves) {
        int m = Math.max(0, data.metal - halves);
        return new Data(data.powders, m, m > 0 && data.molten, data.melt, data.alloy);
    }
}
