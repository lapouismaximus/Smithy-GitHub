package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModDataComponents;
import net.minecraft.world.item.ItemStack;

/**
 * Окалина — корка окислов, которая нарастает на металле в горне. Пока она есть, ковать нельзя:
 * её счищают металлической щёткой прямо на наковальне (каждый проход — минус один слой).
 *
 * <p>Уровень окалины дробный (0..{@link #MAX}): в горне она нарастает плавно, и ровно столько же чешуек остаётся
 * на металле, когда его перекладывают на наковальню. Для логики (можно ли ковать, сколько проходов щёткой) —
 * целые слои, {@link #of}: начатый слой считается за слой.</p>
 */
public final class Scale {
    /** Сплошная корка. */
    public static final int MAX = 3;
    /** С какой температуры в горне нарастает окалина, °C. */
    public static final float FORMS_AT = 850.0F;
    /** Сколько тиков в горне при 1400 °C нарастает один слой: сплошная корка — за 45 с (ниже — медленнее). */
    public static final int TICKS_PER_LAYER = 300;
    /** Скорость при самых {@link #FORMS_AT} — доля от скорости при 1400 °C (едва заметно). */
    private static final float SLOWEST = 0.05F;

    /** Нарастает ли окалина в горне (переработана: с 850 °C, тем быстрее, чем горячее). */
    public static final boolean ENABLED = true;
    /** Отлетает ли окалина от ударов на наковальню (старая механика, пока не включена). */
    public static final boolean HIT_DEBRIS = false;

    /**
     * Скорость нарастания при этой температуре: 0 ниже {@link #formsAt}, от {@link #SLOWEST} до 1 к 1400 °C «по
     * железу». У мифрила и адамантия пороги сдвинуты, как и вся их ковка ({@link Alloy#workShift}): мифрил покрывается
     * окалиной с 1150 °C, адамантий — с 1550 °C (и даже ифритовым углём с мехами не доходит до полной скорости).
     */
    public static float rate(ItemStack stack, float temperature) {
        float from = formsAt(stack);
        if (temperature < from) return 0;
        float k = Math.min(1, (temperature - from) / (Heat.MAX - FORMS_AT));
        return SLOWEST + (1 - SLOWEST) * k;
    }

    /** С какой температуры окалина нарастает на этом металле. */
    public static float formsAt(ItemStack stack) {
        return FORMS_AT + Alloy.of(stack).workShift;
    }

    private Scale() {}

    /** Окалина нарастает на любом металле в горне: заготовках, поковках и деталях. */
    public static boolean canForm(ItemStack stack) {
        return ENABLED && !stack.isEmpty() && (stack.is(com.immersivesmithing.registry.ModTags.ANVIL_WORKABLE)
                || stack.is(com.immersivesmithing.registry.ModItems.WORKPIECE.get())
                || ToolParts.isPart(stack));
    }

    /** Слоёв окалины (начатый слой — за слой). */
    public static int of(ItemStack stack) {
        return layers(level(stack));
    }

    /** Уровень окалины, дробный: 0..{@link #MAX}. */
    public static float level(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.SCALE.get(), 0.0F);
    }

    /**
     * С какого уровня окалина видна и мешает ковать. Меньше — чешуйки ещё не проступили (на заготовке ни одной), и
     * удары не должны глохнуть о невидимую корку. С этого уровня на металле всегда есть хотя бы одна чешуйка.
     */
    public static final float VISIBLE = 0.15F;

    /** Целые слои из дробного уровня (начатый слой — за слой; ещё не видимая окалина — не слой). */
    public static int layers(float level) {
        return level < VISIBLE ? 0 : (int) Math.ceil(level - 0.001F);
    }

    /** Проход щёткой: снят один (начатый) слой. */
    public static float brushed(float level) {
        return Math.max(0, layers(level) - 1);
    }

    public static ItemStack apply(ItemStack stack, int scale) {
        return applyLevel(stack, scale);
    }

    public static ItemStack applyLevel(ItemStack stack, float level) {
        if (level <= 0.001F) stack.remove(ModDataComponents.SCALE.get());
        else stack.set(ModDataComponents.SCALE.get(), Math.min(level, MAX));
        return stack;
    }
}
