package com.immersivesmithing.smithing;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Наборы закалённой брони (баланс — design/quench_balance.xlsx).
 * <ul>
 *   <li>Одна деталь — одна жидкость (все её пластины закалены в ней).</li>
 *   <li>Набор считается по надетым деталям этой жидкости: 1 — только прочность, 2 / 3 / 4 — бонусы;
 *   4 детали одной жидкости — единственная активная способность брони.</li>
 *   <li>Сила бонусов = металл × тир (среднее по деталям этой жидкости): железо ×0,5, мифрил ×1, адамантий ×1,6;
 *   лёгкая ×1, средняя ×1,25, тяжёлая ×1,5.</li>
 *   <li>Пара — ровно 2 + 2 детали двух жидкостей, все четыре мифриловые или адамантиевые: обе жидкости дают
 *   бонус за 2 детали плюс пассивное свойство пары. Железо пар не даёт.</li>
 * </ul>
 * Наборы дают 8 жидкостей ({@link #ARMOR_LIQUIDS}); 4 катализатора ({@link #CATALYSTS}) работают только в парах.
 */
public final class ArmorSets {
    /** Множитель силы по металлу (железо, мифрил, адамантий). */
    public static final float[] METAL = {0.5F, 1.0F, 1.6F};
    /** Множитель силы по тиру (лёгкая, средняя, тяжёлая). */
    public static final float[] TIER = {1.0F, 1.25F, 1.5F};
    /** Сродство металла со «своей» жидкостью: ×1,25 к силе детали (железо сродства не получает). */
    public static final float AFFINITY = 1.25F;
    /** Сколько деталей одной жидкости нужно для бонусов: 2, 3 и способность. */
    public static final int FIRST = 2, SECOND = 3, ABILITY = 4;

    /** Жидкости, которые дают наборы брони. */
    public static final java.util.Set<Tempering.Medium> ARMOR_LIQUIDS = java.util.EnumSet.of(
            Tempering.Medium.MAGMA, Tempering.Medium.FROST, Tempering.Medium.WATER, Tempering.Medium.OIL,
            Tempering.Medium.INK, Tempering.Medium.CHORUS, Tempering.Medium.SEA_BRINE, Tempering.Medium.GHAST_TEAR);

    /**
     * Жидкости-катализаторы: своего набора не дают (ни бонусов за 2/3, ни способности), но в паре 2 + 2 с одной из
     * основных открывают свойство пары ({@link ArmorPair}).
     */
    public static final java.util.Set<Tempering.Medium> CATALYSTS = java.util.EnumSet.of(
            Tempering.Medium.SLIME, Tempering.Medium.MEAD, Tempering.Medium.GLOW_INK, Tempering.Medium.SPIDER_VENOM);

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Деталь брони в наборе: жидкость, металл (0..2), тир (0..2) и её множитель силы. */
    public record Piece(Tempering.Medium medium, int metal, int tier, float strength) {}

    /** Набор одной жидкости: сколько деталей надето и средняя сила. */
    public record Entry(int pieces, float strength) {}

    /**
     * Всё, что надето: наборы по жидкостям, пара (две жидкости 2 + 2, иначе null) и жидкость способности
     * (4 детали одной, иначе null).
     */
    public record State(Map<Tempering.Medium, Entry> sets, @Nullable Tempering.Medium pairA, @Nullable Tempering.Medium pairB,
                        @Nullable Tempering.Medium ability) {
        public static final State EMPTY = new State(Collections.emptyMap(), null, null, null);

        public int pieces(Tempering.Medium m) {
            Entry e = sets.get(m);
            return e == null ? 0 : e.pieces();
        }

        /** Сила набора этой жидкости, если надето не меньше {@code need} деталей; 0 — бонуса нет. */
        public float strength(Tempering.Medium m, int need) {
            Entry e = sets.get(m);
            return e == null || e.pieces() < need ? 0 : e.strength();
        }

        public boolean hasPair() {
            return pairA != null;
        }

        /** Свойство пары; null — пары нет или у этих двух жидкостей нет свойства. */
        @Nullable
        public ArmorPair pair() {
            return ArmorPair.of(pairA, pairB);
        }

        /** Сила пары — среднее по четырём деталям; 0 — пары нет. */
        public float pairStrength() {
            if (pairA == null) return 0;
            return (sets.get(pairA).strength() + sets.get(pairB).strength()) / 2;
        }

        /** Сила этого свойства пары, если оно надето; 0 — нет. */
        public float pair(ArmorPair p) {
            return pair() == p ? pairStrength() : 0;
        }
    }

    private ArmorSets() {}

    /** Деталь кованой брони в наборе; null — не кованая броня, не закалена, жидкость не для брони или закалка смешанная. */
    @Nullable
    public static Piece piece(ItemStack armor) {
        int[] a = ToolParts.smithedArmor(armor);
        if (a == null) return null;
        List<Tempering.Layer> layers = Tempering.layers(armor);
        if (layers.isEmpty()) return null;
        Tempering.Medium m = layers.get(0).medium();
        for (Tempering.Layer l : layers) if (l.medium() != m) return null;   // старая смешанная закалка — вне наборов
        if (!ARMOR_LIQUIDS.contains(m) && !CATALYSTS.contains(m)) return null;
        // резонанс подкладки с закалкой: деталь сильнее в наборе
        float s = strength(m, a[0], a[1]) * (Padding.resonant(armor) ? Padding.RESONANCE_STRENGTH : 1);
        return new Piece(m, a[0], a[1], soften(s));
    }

    /** Выше этой силы прибавка идёт вполовину, и не выше {@link #MAX_STRENGTH}. */
    public static final float SOFT_CAP = 2.0F, MAX_STRENGTH = 2.6F;

    /**
     * Мягкий потолок силы детали: металл × тир × сродство × резонанс подкладки дают до ×3,6, а числа бонусов
     * рассчитаны примерно на ×2,4 — сверх ×2 сила растёт вдвое медленнее и упирается в ×2,6.
     */
    public static float soften(float s) {
        return s <= SOFT_CAP ? s : Math.min(MAX_STRENGTH, SOFT_CAP + (s - SOFT_CAP) * 0.5F);
    }

    /** Множитель силы детали: металл × тир (× сродство). */
    public static float strength(Tempering.Medium m, int metal, int tier) {
        return METAL[Math.max(0, Math.min(2, metal))] * TIER[Math.max(0, Math.min(2, tier))] * (affinity(m, metal) ? AFFINITY : 1);
    }

    /** «Своя» жидкость металла: мифрил — Иней, Морская ропа; адамантий — Огненный отвар, Тушь; оба — Хорус, Плач Незера. */
    public static boolean affinity(Tempering.Medium medium, int metal) {
        if (metal == 0) return false;
        if (medium == Tempering.Medium.CHORUS || medium == Tempering.Medium.GHAST_TEAR) return true;
        return metal == 1 ? medium == Tempering.Medium.FROST || medium == Tempering.Medium.SEA_BRINE
                : medium == Tempering.Medium.MAGMA || medium == Tempering.Medium.INK;
    }

    /** Посчитать набор по надетой броне. */
    public static State compute(LivingEntity entity) {
        Map<Tempering.Medium, Integer> count = new EnumMap<>(Tempering.Medium.class);
        Map<Tempering.Medium, Float> sum = new EnumMap<>(Tempering.Medium.class);
        int total = 0;
        boolean noble = true;
        for (EquipmentSlot slot : SLOTS) {
            Piece p = piece(entity.getItemBySlot(slot));
            if (p == null) continue;
            count.merge(p.medium(), 1, Integer::sum);
            sum.merge(p.medium(), p.strength(), Float::sum);
            total++;
            if (p.metal() == 0) noble = false;
        }
        if (total == 0) return State.EMPTY;
        Map<Tempering.Medium, Entry> sets = new EnumMap<>(Tempering.Medium.class);
        Tempering.Medium ability = null, a = null, b = null;
        for (var e : count.entrySet()) {
            int n = e.getValue();
            sets.put(e.getKey(), new Entry(n, sum.get(e.getKey()) / n));
            if (n >= ABILITY && ARMOR_LIQUIDS.contains(e.getKey())) ability = e.getKey();
        }
        // пара: ровно две жидкости по две детали, все четыре — мифрил или адамантий
        if (total == 4 && noble && count.size() == 2 && count.values().stream().allMatch(n -> n == 2)) {
            var it = count.keySet().iterator();
            a = it.next();
            b = it.next();
        }
        return new State(Collections.unmodifiableMap(sets), a, b, ability);
    }

    // ---------- Кэш на сервере: пересчёт только при смене брони ----------

    private static final Map<LivingEntity, State> CACHE = new WeakHashMap<>();

    /** Набор этого существа: на сервере — из кэша (сбрасывается при смене брони), на клиенте — считается сразу. */
    public static State of(LivingEntity entity) {
        if (entity.level().isClientSide) return compute(entity);
        return CACHE.computeIfAbsent(entity, ArmorSets::compute);
    }

    /** Броня сменилась — пересчитать при следующем запросе. */
    public static void invalidate(LivingEntity entity) {
        CACHE.remove(entity);
    }

    // ---------- Короткие вызовы ----------

    public static int pieces(LivingEntity entity, Tempering.Medium medium) {
        return of(entity).pieces(medium);
    }

    /** Сила набора этой жидкости, если надето не меньше {@code need} деталей; 0 — набора нет. */
    public static float strength(LivingEntity entity, Tempering.Medium medium, int need) {
        return of(entity).strength(medium, need);
    }

    public static boolean has(LivingEntity entity, Tempering.Medium medium, int need) {
        return pieces(entity, medium) >= need;
    }
}
