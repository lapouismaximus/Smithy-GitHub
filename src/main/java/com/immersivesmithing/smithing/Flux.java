package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModDataComponents;
import net.minecraft.world.item.ItemStack;

/**
 * Бура (флюс): горячий металл на наковальне посыпают бурой — и он на время защищён от окалины. Защита — минута
 * в горне: тратится только пока металл лежит в горне и окалина могла бы нарастать; снаружи не убывает.
 * Посыпать можно металл не холоднее {@link #MIN_TEMPERATURE} и только чистый — окалину сначала счищают щёткой.
 */
public final class Flux {
    /** С какой температуры бура пристаёт к металлу, °C. */
    public static final float MIN_TEMPERATURE = 650.0F;
    /** Сколько тиков горна защищает одна посыпка (минута). */
    public static final int TICKS = 20 * 60;

    private Flux() {}

    /** Сколько тиков защиты осталось на предмете. */
    public static int of(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.FLUX.get(), 0);
    }

    public static ItemStack apply(ItemStack stack, int ticks) {
        if (ticks <= 0) stack.remove(ModDataComponents.FLUX.get());
        else stack.set(ModDataComponents.FLUX.get(), ticks);
        return stack;
    }
}
