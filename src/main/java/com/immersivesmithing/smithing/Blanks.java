package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Кузнечные заготовки-бруски всех металлов: обычные (2 × 4) и маленькие (2 × 2). Железные куются на наковальне;
 * мифриловые и адамантиевые пока только отливаются в форму (ковка из них — отдельно).
 */
public final class Blanks {
    private Blanks() {}

    public static List<Item> normal() {
        return List.of(ModItems.IRON_BLANK.get(), ModItems.MITHRIL_BLANK.get(), ModItems.ADAMANTIUM_BLANK.get());
    }

    public static List<Item> small() {
        return List.of(ModItems.SMALL_IRON_BLANK.get(), ModItems.SMALL_MITHRIL_BLANK.get(), ModItems.SMALL_ADAMANTIUM_BLANK.get());
    }

    /** Большие заготовки (два слитка) — из них куются детали брони. */
    public static List<Item> large() {
        return List.of(ModItems.LARGE_IRON_BLANK.get(), ModItems.LARGE_MITHRIL_BLANK.get(), ModItems.LARGE_ADAMANTIUM_BLANK.get());
    }

    /**
     * Непрокованные сборные пластины (усиленные и композитные): греются и куются как заготовка, но в литейную форму
     * не годятся, и выглядят как пластина, а не как брусок.
     */
    public static List<Item> unforgedPlates() {
        return ModItems.UNFORGED_PLATES.stream().flatMap(List::stream).map(d -> (Item) d.get()).toList();
    }

    public static boolean isUnforgedPlate(Item item) {
        return unforgedPlates().contains(item);
    }

    public static boolean isSmall(Item item) {
        return small().contains(item);
    }

    public static boolean isLarge(Item item) {
        return large().contains(item);
    }

    public static boolean isBlank(Item item) {
        return isSmall(item) || normal().contains(item) || isLarge(item) || isUnforgedPlate(item);
    }

    public static boolean isBlank(ItemStack stack) {
        return !stack.isEmpty() && isBlank(stack.getItem());
    }

    /** Заготовка, которую рисуют объёмным бруском; сварочный пакет (непрокованная пластина) — своей иконкой. */
    public static boolean isBrick(ItemStack stack) {
        return isBlank(stack) && !isUnforgedPlate(stack.getItem());
    }

    /** Деревянные формы заготовок: маленькая, обычная, большая. */
    public static List<Item> forms() {
        return List.of(ModItems.SMALL_BLANK_FORM.get(), ModItems.BLANK_FORM.get(), ModItems.LARGE_BLANK_FORM.get());
    }

    /** Заготовка той же формы, что деревянная форма (отпечаток и вид — по ней); null — не форма. */
    @org.jetbrains.annotations.Nullable
    public static Item formShape(Item form) {
        if (form == ModItems.SMALL_BLANK_FORM.get()) return ModItems.SMALL_IRON_BLANK.get();
        if (form == ModItems.BLANK_FORM.get()) return ModItems.IRON_BLANK.get();
        if (form == ModItems.LARGE_BLANK_FORM.get()) return ModItems.LARGE_IRON_BLANK.get();
        return null;
    }

    /** Заготовки-бруски (объёмная иконка); непрокованные пластины сюда не входят — у них плоская иконка пластины. */
    public static Item[] all() {
        return java.util.stream.Stream.of(normal(), small(), large()).flatMap(List::stream).toArray(Item[]::new);
    }
}
