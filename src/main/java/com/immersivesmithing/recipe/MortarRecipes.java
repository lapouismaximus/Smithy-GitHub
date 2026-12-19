package com.immersivesmithing.recipe;

import com.immersivesmithing.smithing.JarPowder;
import com.immersivesmithing.registry.ModItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Рецепты ступки. Рецепт — строгие пропорции ингредиентов (сколько чего) и что выходит. В ступке может лежать
 * рецепт, повторённый k раз (не больше {@link #CAPACITY} предметов): тогда и выход ×k. Например, 3 ифритовых
 * стержня → 6 огненного порошка. Пока рецепты из одного ингредиента; смеси порошков добавятся сюда же.
 */
public final class MortarRecipes {
    /** Сколько предметов помещается в ступку. */
    public static final int CAPACITY = 4;
    /** Сколько раз нужно поднять и опустить пестик, чтобы всё перетолочь. */
    public static final int STROKES = 10;

    public record Recipe(Map<Supplier<? extends Item>, Integer> inputs, Supplier<? extends Item> output, int count) {}

    private static final List<Recipe> RECIPES = List.of(
            single(() -> Items.BLAZE_ROD, () -> Items.BLAZE_POWDER, 2),
            single(() -> Items.DIAMOND, ModItems.DIAMOND_DUST, 1),
            single(() -> Items.PRISMARINE_SHARD, ModItems.PRISMARINE_DUST, 1),
            single(() -> Items.CRYING_OBSIDIAN, ModItems.OBSIDIAN_DUST, 1), // модификатор мифриловой пластины
            single(ModItems.RAW_MITHRIL, ModItems.MITHRIL_ORE_DUST, 1),
            single(() -> Items.COAL, ModItems.COAL_DUST, 1), // только каменный уголь, не древесный
            single(() -> Items.QUARTZ, ModItems.QUARTZ_DUST, 1),
            single(() -> Items.AMETHYST_SHARD, ModItems.AMETHYST_DUST, 1),
            single(() -> Items.RAW_IRON, ModItems.IRON_ORE_DUST, 1),
            mix(ModItems.QUARTZ_DUST, () -> Items.CLAY_BALL, ModItems.QUARTZ_CLAY, 2), // 1 пыль + 1 комок → 2
            mix(() -> Items.CALCITE, () -> Items.BONE_MEAL, ModItems.BORAX, 2)); // бура: кальцит с костной мукой

    private MortarRecipes() {}

    /** Все рецепты ступки (для JEI). */
    public static List<Recipe> all() {
        return RECIPES;
    }

    private static Recipe single(Supplier<? extends Item> in, Supplier<? extends Item> out, int count) {
        Map<Supplier<? extends Item>, Integer> m = new LinkedHashMap<>();
        m.put(in, 1);
        return new Recipe(m, out, count);
    }

    /** Смесь двух ингредиентов поровну (по одному на рецепт). */
    private static Recipe mix(Supplier<? extends Item> a, Supplier<? extends Item> b, Supplier<? extends Item> out, int count) {
        Map<Supplier<? extends Item>, Integer> m = new LinkedHashMap<>();
        m.put(a, 1);
        m.put(b, 1);
        return new Recipe(m, out, count);
    }

    /** Семена любого вида — из 4 штук (можно вперемешку) выжимается ведро масла. */
    public static final int SEEDS_FOR_OIL = 4;

    public static boolean isSeed(ItemStack stack) {
        return stack.is(net.neoforged.neoforge.common.Tags.Items.SEEDS);
    }

    /** В ступке ровно столько семян, сколько нужно на ведро масла. */
    public static boolean isOilBatch(List<ItemStack> contents) {
        int n = 0;
        for (ItemStack s : contents) {
            if (!isSeed(s)) return false;
            n += s.getCount();
        }
        return n == SEEDS_FOR_OIL;
    }

    /** Можно ли класть предмет в ступку: ингредиент какого-нибудь рецепта или порошок для банки. */
    public static boolean isIngredient(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (isSeed(stack)) return true;
        if (JarPowder.of(stack) != null) return true;
        for (Recipe r : RECIPES) for (var in : r.inputs().keySet()) if (stack.is(in.get())) return true;
        return false;
    }

    /** Сколько каждого предмета лежит (по виду предмета). */
    private static Map<Item, Integer> count(List<ItemStack> contents) {
        Map<Item, Integer> m = new LinkedHashMap<>();
        for (ItemStack s : contents) if (!s.isEmpty()) m.merge(s.getItem(), s.getCount(), Integer::sum);
        return m;
    }

    /**
     * Можно ли добавить предмет к тому, что лежит: влезает, и все виды вместе — либо один и тот же предмет,
     * либо ингредиенты одного рецепта (пропорции проверяются, когда толкут).
     */
    public static boolean canAdd(List<ItemStack> contents, ItemStack stack) {
        if (!isIngredient(stack)) return false;
        Map<Item, Integer> m = count(contents);
        int total = 0;
        for (int n : m.values()) total += n;
        if (total + 1 > CAPACITY) return false;
        // семена — любые вперемешку, но только с семенами
        boolean seeds = isSeed(stack);
        for (ItemStack s : contents) if (isSeed(s) != seeds) return false;
        if (seeds) return true;
        m.merge(stack.getItem(), 1, Integer::sum);
        if (m.size() == 1) return true;
        for (Recipe r : RECIPES) {
            boolean all = true;
            for (Item item : m.keySet()) {
                boolean found = false;
                for (var in : r.inputs().keySet()) if (in.get() == item) found = true;
                if (!found) all = false;
            }
            if (all) return true;
        }
        return false;
    }

    /** Что выйдет, если перетолочь содержимое; null — не толчётся (нет рецепта или не те пропорции). */
    @Nullable
    public static ItemStack result(List<ItemStack> contents) {
        Map<Item, Integer> m = count(contents);
        if (m.isEmpty()) return null;
        for (Recipe r : RECIPES) {
            if (r.inputs().size() != m.size()) continue;
            int k = -1;
            boolean ok = true;
            for (var e : r.inputs().entrySet()) {
                Integer have = m.get(e.getKey().get());
                if (have == null || have % e.getValue() != 0) { ok = false; break; }
                int kk = have / e.getValue();
                if (k < 0) k = kk;
                else if (k != kk) { ok = false; break; }
            }
            if (ok && k > 0) return new ItemStack(r.output().get(), r.count() * k);
        }
        return null;
    }
}
