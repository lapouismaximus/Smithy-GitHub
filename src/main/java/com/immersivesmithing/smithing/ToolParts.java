package com.immersivesmithing.smithing;

import com.immersivesmithing.recipe.AnvilForgingRecipe;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModRecipes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * Металлические детали инструментов, по стадиям:
 * <ol>
 *   <li>нешлифованная — так деталь выходит с наковальни (тёмный необработанный металл);</li>
 *   <li>шлифованная — после полировального камня.</li>
 * </ol>
 * Закаливать можно на любой стадии, но шлифуют только до закалки: закалённую нешлифованную деталь уже не шлифуют.
 * Перегрев в горне до начала разрушения металла снимает закалку и отжиг. Хвостовиков больше нет —
 * клещи держат металл прямо за край.
 */
public final class ToolParts {
    private ToolParts() {}

    /** Нешлифованное навершие. */
    public static boolean isRough(ItemStack stack) {
        return indexOf(ModItems.ROUGH_PARTS, stack) >= 0;
    }

    /** Шлифованное навершие. */
    public static boolean isPolished(ItemStack stack) {
        return indexOf(ModItems.TOOL_PARTS, stack) >= 0;
    }

    /** Деталь (шлифованная или нет). */
    public static boolean isFinished(ItemStack stack) {
        return isRough(stack) || isPolished(stack);
    }

    /** Броневая пластина (любой ступени, шлифованная или нет): её закалка — прочность брони, не инструмента. */
    public static boolean isArmorPlate(ItemStack stack) {
        return !stack.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem())
                .getPath().contains("_plate");
    }

    /** Любая деталь — её можно греть в горне и класть на наковальню. */
    public static boolean isPart(ItemStack stack) {
        return isFinished(stack);
    }

    /**
     * Шлифованное навершие из нешлифованного — со всеми его данными (закалка, температура); окалина снята.
     */
    public static ItemStack polish(ItemStack rough) {
        int i = indexOf(ModItems.ROUGH_PARTS, rough);
        if (i < 0) return ItemStack.EMPTY;
        ItemStack out = rough.transmuteCopy(ModItems.TOOL_PARTS.get(i).get(), rough.getCount());
        out.remove(ModDataComponents.SCALE.get());
        return out;
    }

    // ---------- Роли деталей при сборке ----------

    /** Чем деталь служит в инструменте. Зона верстака: 0 — рабочая часть, 1 — гарда / клин, 2 — рукоять / держак, 3 — навершие меча. */
    public enum Role {
        WORKING(0), GUARD(1), WEDGE(1), GRIP(2), HANDLE(2), POMMEL(3),
        /**
         * Броня и пластины: основа (подкладка — кожаная или кольчужная часть, либо кованая броня, которую усиливают),
         * пластины (зоны 1 и 3 — их всегда две), добавка (флюс сварочного пакета или модификатор композитной пластины).
         */
        ARMOR_BASE(0), PLATE(1), ADDITIVE(2),
        /**
         * Держаки и рукояти: стержень (палка, кость, стержень ифрита / вихря, осколок призмарина — по два в боковые
         * области даёт держак, один в основу с обмоткой — рукоять меча), обмотка и ведро масла — в область добавки.
         */
        ROD(1), WRAP(2), OIL(2);

        public final int zone;

        Role(int zone) {
            this.zone = zone;
        }
    }

    /** Роль готовой (шлифованной или деревянной) детали; null — не деталь для сборки. */
    @org.jetbrains.annotations.Nullable
    public static Role role(ItemStack stack) {
        if (stack.is(ModItems.TOOL_HANDLE.get())) return Role.HANDLE;
        if (stack.is(ModItems.SWORD_GRIP.get())) return Role.GRIP;
        if (Handles.rodFromItem(stack) != null) return Role.ROD;
        if (Handles.wrapFromItem(stack) != null) return Role.WRAP;
        if (stack.is(ModItems.OIL_BUCKET.get())) return Role.OIL;
        if (paddingPiece(stack) >= 0 || stack.getItem() instanceof com.immersivesmithing.item.SmithedArmorItem) return Role.ARMOR_BASE;
        if (armorType(stack) >= 0) return Role.PLATE;
        if (isAdditive(stack)) return Role.ADDITIVE;
        int type = type(stack);
        if (type < 0) return null;
        return switch (type) {
            case GUARD_TYPE -> Role.GUARD;
            case POMMEL_TYPE -> Role.POMMEL;
            case WEDGE_TYPE -> Role.WEDGE;
            default -> Role.WORKING;
        };
    }

    /** Номера видов в {@link ModItems#PART_TYPES}. */
    public static final int BLADE_TYPE = 4, GUARD_TYPE = 5, POMMEL_TYPE = 6, WEDGE_TYPE = 7;

    /**
     * Вид детали инструмента (номер в {@link ModItems#PART_TYPES}) любого металла — шлифованной или нет (нешлифованные
     * тоже собираются, со штрафами, см. {@link Crude}); −1 — не деталь инструмента.
     */
    public static int type(ItemStack stack) {
        int i = indexOf(ModItems.TOOL_PARTS, stack);
        if (i < 0) i = indexOf(ModItems.ROUGH_PARTS, stack);
        return i < 0 || i >= ModItems.TOOL_PART_COUNT ? -1 : i % ModItems.PART_TYPES.length;
    }

    /** Ступень шлифованной пластины ({@link ModItems#PLATE}, REINFORCED, COMPOSITE), −1 — не пластина. */
    public static int armorType(ItemStack stack) {
        int i = indexOf(ModItems.TOOL_PARTS, stack);
        if (i < 0) i = indexOf(ModItems.ROUGH_PARTS, stack); // нешлифованные пластины тоже идут в броню (со штрафом)
        return i < ModItems.TOOL_PART_COUNT ? -1 : (i - ModItems.TOOL_PART_COUNT) % ModItems.ARMOR_PART_TYPES.length;
    }

    /** Металл шлифованной пластины (0 железо, 1 мифрил, 2 адамантий), −1 — не пластина. */
    public static int plateMetal(ItemStack stack) {
        int i = indexOf(ModItems.TOOL_PARTS, stack);
        if (i < 0) i = indexOf(ModItems.ROUGH_PARTS, stack);
        return i < ModItems.TOOL_PART_COUNT ? -1 : (i - ModItems.TOOL_PART_COUNT) / ModItems.ARMOR_PART_TYPES.length;
    }

    /** Кованая броня: {металл, тип (0 лёгкая … 2 тяжёлая), часть (0 шлем … 3 сапоги)}; null — не она. */
    @org.jetbrains.annotations.Nullable
    public static int[] smithedArmor(ItemStack stack) {
        for (int i = 0; i < ModItems.ARMOR.size(); i++) {
            if (!stack.is(ModItems.ARMOR.get(i).get())) continue;
            int pieces = ModItems.ARMOR_PIECES.length, tiers = ModItems.ARMOR_TIERS.length;
            return new int[]{i / (pieces * tiers), (i / pieces) % tiers, i % pieces};
        }
        return null;
    }

    /** Флюс сварочного пакета или модификатор композитной пластины (что угодно из них — роль «добавка»). */
    public static boolean isAdditive(ItemStack stack) {
        for (int m = 0; m < 3; m++) {
            if (stack.is(packetFlux(m)) || stack.is(compositeModifier(m))) return true;
        }
        return false;
    }

    /** Флюс сварочного пакета: железо — бура, мифрил и адамантий — огненный порошок. */
    public static Item packetFlux(int metal) {
        return metal == 0 ? ModItems.BORAX.get() : net.minecraft.world.item.Items.BLAZE_POWDER;
    }

    /** Модификатор композитной пластины: железо — аметистовая пыль, мифрил — пыль плачущего обсидиана, адамантий — незеритовый лом. */
    public static Item compositeModifier(int metal) {
        return switch (metal) {
            case 1 -> ModItems.OBSIDIAN_DUST.get(); // плачущий обсидиан, натолчённый в ступке
            case 2 -> net.minecraft.world.item.Items.NETHERITE_SCRAP;
            default -> ModItems.AMETHYST_DUST.get(); // осколок аметиста, натолчённый в ступке
        };
    }

    /** Подкладка (кожаная броня или кольчуга) какой части брони, −1 — не подкладка. */
    public static int paddingPiece(ItemStack stack) {
        // подкладки из кожи, кроличьих шкурок и кольчужного полотна
        int piece = Padding.pieceOf(stack);
        if (piece >= 0) return piece;
        // подкладка — обычная кожаная броня или кольчуга той же части
        net.minecraft.world.item.Item[][] linings = {
                {net.minecraft.world.item.Items.LEATHER_HELMET, net.minecraft.world.item.Items.CHAINMAIL_HELMET},
                {net.minecraft.world.item.Items.LEATHER_CHESTPLATE, net.minecraft.world.item.Items.CHAINMAIL_CHESTPLATE},
                {net.minecraft.world.item.Items.LEATHER_LEGGINGS, net.minecraft.world.item.Items.CHAINMAIL_LEGGINGS},
                {net.minecraft.world.item.Items.LEATHER_BOOTS, net.minecraft.world.item.Items.CHAINMAIL_BOOTS}};
        for (int p = 0; p < linings.length; p++) for (var item : linings[p]) if (stack.is(item)) return p;
        return -1;
    }

    /** Предмет системы брони (основа, пластина, добавка) — не деталь инструмента. */
    public static boolean isArmorSystem(Role role) {
        return role == Role.ARMOR_BASE || role == Role.PLATE || role == Role.ADDITIVE;
    }

    /** Деталь из маленькой заготовки — гарда или навершие меча (нешлифованные или шлифованные). */
    public static boolean isSmall(ItemStack stack) {
        ItemStack polished = polishedView(stack);
        Role role = role(polished.isEmpty() ? stack : polished);
        return role == Role.GUARD || role == Role.POMMEL;
    }

    /** Деталь, дающая малый бонус закалки (гарда, навершие меча, клин). */
    public static boolean isMinor(Role role) {
        return role == Role.GUARD || role == Role.POMMEL || role == Role.WEDGE;
    }

    /** Рабочая часть меча (клинок) — иначе инструмента (навершие). */
    public static boolean isBlade(ItemStack stack) {
        return type(stack) == BLADE_TYPE;
    }

    /** Закаливать можно любую выкованную деталь: рабочую часть, гарду, навершие меча и клин. */
    public static boolean canTemper(ItemStack stack) {
        if (Tempering.isLayeredPlate(stack)) return false; // непрокованную сборную пластину сперва куют
        return indexOf(ModItems.TOOL_PARTS, stack) >= 0 || indexOf(ModItems.ROUGH_PARTS, stack) >= 0;
    }

    /** Шлифованный вариант навершия (для отрисовки), пусто — если это не нешлифованное навершие. */
    public static ItemStack polishedView(ItemStack rough) {
        int i = indexOf(ModItems.ROUGH_PARTS, rough);
        return i < 0 ? ItemStack.EMPTY : new ItemStack(ModItems.TOOL_PARTS.get(i).get());
    }

    /**
     * Сдвиг детали к центру наковальни, клеток {dx, dz} — по её рецепту ковки (шлифованная — по рецепту своей
     * нешлифованной). Не деталь или рецепт не найден — {0, 0}.
     */
    public static int[] centerShift(Level level, ItemStack part) {
        int i = indexOf(ModItems.ROUGH_PARTS, part);
        if (i < 0) i = indexOf(ModItems.TOOL_PARTS, part);
        if (i >= 0) {
            Item forged = ModItems.ROUGH_PARTS.get(i).get();
            for (RecipeHolder<AnvilForgingRecipe> holder : level.getRecipeManager().getAllRecipesFor(ModRecipes.ANVIL_FORGING.get())) {
                if (holder.value().result().is(forged)) return holder.value().centerShift();
            }
        }
        return new int[]{0, 0};
    }

    private static int indexOf(java.util.List<DeferredItem<Item>> items, ItemStack stack) {
        for (int i = 0; i < items.size(); i++) {
            if (stack.is(items.get(i).get())) return i;
        }
        return -1;
    }
}
