package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Штукофен — рецепты те же, что в тигле ({@link Crucible.Recipe}), только масштабнее: шахта вмещает
 * {@link #CAPACITY_HALVES} половин слитка расплава (8 слитков) и столько же наборов шихты, сколько на них нужно.
 * <ul>
 *   <li>железо: пыль железной руды и угольная пыль поровну — каждая пара даёт {@link Crucible#IRON_PER_DUST} слитка;</li>
 *   <li>мифрил: пыль мифриловой руды и угольная пыль поровну — слиток с пары;</li>
 *   <li>адамантий: наборы «2 слитка мифрила + алмазная пыль + призмариновая пыль» — 2 слитка с набора;</li>
 *   <li>ифритовый уголь: наборы «2 угольные пыли + 2 огненного порошка» — 2 ифритовых угля с набора (не расплав);</li>
 *   <li>переплавка: слитки, лом и металлическая пыль одного металла.</li>
 * </ul>
 */
public final class Bloomery {
    private Bloomery() {}

    /** Пыли руды и угольной пыли в шихте — не больше стольких каждой. */
    public static final int MAX_DUST = 16;
    /** Сколько расплава вмещает горн штукофена, половин слитка (полная железная шихта: 16 пар → 32 слитка). */
    public static final int CAPACITY_HALVES = MAX_DUST * Crucible.IRON_PER_DUST * Crucible.HALVES;
    /** Адамантий и переплавка — не больше 8 слитков за раз. */
    public static final int OTHER_HALVES = 16;
    /** Сколько ифритового угля можно запечь за раз. */
    public static final int MAX_BLAZE_COAL = 8;
    /** Плавка в штукофене — дольше, чем в тигле: масса больше (40 с при нужной температуре). */
    public static final int MELT_TICKS = 40 * 20;
    /** Запекание ифритового угля — как в тигле. */
    public static final int BAKE_TICKS = Crucible.BAKE_TICKS;

    public enum Kind { IRON, MITHRIL, ADAMANTIUM, BLAZE_COAL, REMELT }

    /** Готовая шихта: что выйдет и сколько (расплав — в половинах слитка, ифритовый уголь — штук). */
    public record Result(Kind kind, Alloy alloy, int amount) {
        public float temperature() {
            return kind == Kind.BLAZE_COAL ? Crucible.BAKE_TEMP : alloy.meltTemp;
        }

        public boolean molten() {
            return kind != Kind.BLAZE_COAL;
        }
    }

    private static int count(List<ItemStack> charge, Item item) {
        int n = 0;
        for (ItemStack s : charge) if (s.is(item)) n += s.getCount();
        return n;
    }

    private static int total(List<ItemStack> charge) {
        int n = 0;
        for (ItemStack s : charge) n += s.getCount();
        return n;
    }

    /** Металл слитка, лома или металлической пыли; null — не металл для переплавки. */
    @Nullable
    private static Alloy remeltAlloy(ItemStack s) {
        for (Alloy a : Alloy.values()) {
            if (s.is(a.ingot()) || s.is(Scrap.of(a)) || (Scrap.dust(a) != null && s.is(Scrap.dust(a)))) return a;
        }
        return null;
    }

    /** Половин слитка с переплавки (слиток — 2, лом — 1, пыль — ½: неполная половина теряется). */
    private static int remeltHalves(List<ItemStack> charge) {
        int quarters = 0;
        for (ItemStack s : charge) {
            if (Scrap.is(s) || Scrap.isDust(s)) quarters += Scrap.quarters(s);
            else quarters += 4 * s.getCount();
        }
        return quarters / 2;
    }

    /** Шихта сложилась в рецепт (точные пропорции); null — нет. */
    @Nullable
    public static Result recipe(List<ItemStack> charge) {
        int n = total(charge);
        if (n == 0) return null;
        int coal = count(charge, ModItems.COAL_DUST.get());
        int iron = count(charge, ModItems.IRON_ORE_DUST.get());
        if (iron > 0 && iron == coal && iron + coal == n) return new Result(Kind.IRON, Alloy.IRON, iron * Crucible.IRON_PER_DUST * Crucible.HALVES);
        int ore = count(charge, ModItems.MITHRIL_ORE_DUST.get());
        if (ore > 0 && ore == coal && ore + coal == n) return new Result(Kind.MITHRIL, Alloy.MITHRIL, ore * Crucible.HALVES);
        int diamond = count(charge, ModItems.DIAMOND_DUST.get()), prism = count(charge, ModItems.PRISMARINE_DUST.get());
        int mithril = count(charge, ModItems.MITHRIL_INGOT.get());
        if (diamond > 0 && diamond == prism && mithril == 2 * diamond && diamond + prism + mithril == n) {
            return new Result(Kind.ADAMANTIUM, Alloy.ADAMANTIUM, diamond * 2 * Crucible.HALVES);
        }
        int blaze = count(charge, Items.BLAZE_POWDER);
        if (blaze > 0 && blaze == coal && blaze % 2 == 0 && blaze + coal == n) return new Result(Kind.BLAZE_COAL, Alloy.MITHRIL, blaze);
        Alloy a = null;
        for (ItemStack s : charge) {
            Alloy x = remeltAlloy(s);
            if (x == null || (a != null && a != x)) return null;
            a = x;
        }
        int halves = remeltHalves(charge);
        return a == null || halves <= 0 ? null : new Result(Kind.REMELT, a, halves);
    }

    /**
     * Можно ли добавить этот предмет к шихте: всё вместе ещё может сложиться в один из рецептов и не перерастёт
     * горн (8 слитков расплава / 8 ифритовых углей).
     */
    public static boolean canAdd(List<ItemStack> charge, ItemStack add) {
        java.util.List<ItemStack> all = new java.util.ArrayList<>();
        for (ItemStack s : charge) all.add(s);
        all.add(add.copyWithCount(1));
        int coal = count(all, ModItems.COAL_DUST.get()), n = total(all);
        int iron = count(all, ModItems.IRON_ORE_DUST.get()), ore = count(all, ModItems.MITHRIL_ORE_DUST.get());
        int diamond = count(all, ModItems.DIAMOND_DUST.get()), prism = count(all, ModItems.PRISMARINE_DUST.get());
        int mithril = count(all, ModItems.MITHRIL_INGOT.get()), blaze = count(all, Items.BLAZE_POWDER);
        // железо: пары «руда + уголь», 2 слитка (4 половины) с пары
        if (iron + coal == n && Math.max(iron, coal) <= MAX_DUST) return true;
        // мифрил: пары «руда + уголь», слиток с пары
        if (ore + coal == n && Math.max(ore, coal) <= MAX_DUST) return true;
        // адамантий: наборы «2 мифрила + алмаз + призмарин», 2 слитка с набора
        if (diamond + prism + mithril == n && Math.max(Math.max(diamond, prism), (mithril + 1) / 2) * 2 * Crucible.HALVES <= OTHER_HALVES) return true;
        // ифритовый уголь: наборы «2 угольные пыли + 2 порошка»
        if (blaze + coal == n && Math.max(blaze, coal) <= MAX_BLAZE_COAL) return true;
        // переплавка одного металла
        Alloy a = null;
        for (ItemStack s : all) {
            Alloy x = remeltAlloy(s);
            if (x == null || (a != null && a != x)) return false;
            a = x;
        }
        return remeltHalves(all) <= OTHER_HALVES;
    }
}
