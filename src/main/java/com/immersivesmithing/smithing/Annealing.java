package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModDataComponents;
import net.minecraft.world.item.ItemStack;

/**
 * Отжиг: деталь, нагретую около {@link #BEST} °C, оставляют остывать в бочке с песком на {@link #TICKS} тиков
 * (2 минуты, в перчатках — 1 минута). Чем ближе температура в момент, когда деталь легла в песок, к {@link #BEST}, тем лучше отжиг:
 * ±10 °C — идеальный, ±20 — хороший, ±30 — приемлемый, ±40 — посредственный, ±50 — плохой; дальше — не удался.
 * Качество (0..4) хранится на детали и определяет закалку ({@link Tempering}).
 */
public final class Annealing {
    public static final float BEST = 750.0F;
    /** Ширина ступени качества, °C. */
    public static final float STEP = 10.0F;
    /** Отожжённую деталь нагрели в горне выше этого — отжиг слетает, °C. */
    public static final float LOST_ABOVE = 800.0F;
    /** Сколько деталь лежит в песке, тики. */
    public static final int TICKS = 2400;
    /** В кузнечных перчатках отжиг быстрее во столько раз (2 минуты → 1 минута). */
    public static final int GLOVES_SPEED = 2;
    /** Качество: 0 — плохой … 4 — идеальный; {@link #FAILED} — не удался. */
    public static final int BAD = 0, IDEAL = 4, FAILED = -1;
    public static final String[] NAMES = {"bad", "mediocre", "acceptable", "good", "ideal"};

    private Annealing() {}

    /** Качество отжига для детали, легшей в песок при этой температуре. */
    public static int grade(float temperature) {
        return grade(temperature, Alloy.IRON);
    }

    /** То же для металла: мифрил отжигают около 1050 °C, адамантий — около 1450 °C ({@link Alloy#annealBest}). */
    public static int grade(float temperature, Alloy alloy) {
        float d = Math.abs(temperature - alloy.annealBest());
        if (d > STEP * 5) return FAILED;
        // 740..760 — идеальный (4), 730..740 / 760..770 — хороший (3) …
        int step = d <= STEP ? 0 : (int) Math.ceil(d / STEP) - 1;
        return IDEAL - step;
    }

    /** Качество отжига детали или {@link #FAILED}, если её не отжигали. */
    public static int of(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.ANNEAL.get(), FAILED);
    }

    public static ItemStack apply(ItemStack stack, int grade) {
        if (grade < 0) stack.remove(ModDataComponents.ANNEAL.get());
        else stack.set(ModDataComponents.ANNEAL.get(), grade);
        return stack;
    }
}
