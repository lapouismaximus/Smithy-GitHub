package com.immersivesmithing.smithing;

import net.minecraft.util.Mth;

/**
 * Ритм ковки: индикатор (кольцо на заготовке) сжимается и расширяется, проход — ~1,09 с (55 ударов в минуту);
 * игрок жмёт ЛКМ, когда оно сжато и горит зелёным. Что делает удар с металлом — см. {@link Stretch}:
 * <ul>
 *   <li><b>зелёная зона</b> — из металла полосы под молотом вырастают новые пиксели (внутри формы);</li>
 *   <li><b>жёлтая зона</b> — рост откатывается: самые новые пиксели втягиваются обратно;</li>
 *   <li><b>красная зона</b> — мимо заготовки, по наковальне: ничего не меняется, молот изнашивается.</li>
 * </ul>
 */
public final class RhythmForging {
    public enum Zone { GREEN, YELLOW, RED }

    /** Один проход маркера, секунды (45 ударов в минуту). */
    public static final float SWEEP_SECONDS = 60.0F / 45.0F;
    /** Ширина жёлтой полосы с каждой стороны зелёной, доли шкалы. */
    public static final float YELLOW_BAND = 0.15F;
    /** Ширина полосы ударов, клеток по X. */
    public static final int STRIP = Stretch.STRIP;

    private RhythmForging() {}

    /**
     * Половина зелёной зоны: шире всего на оптимуме ({@link Heat#FORGE_4}, 1000 °C), уже — у остывающего металла
     * (к 700 °C) и чуть уже у перегретого (к 1400 °C).
     */
    public static float greenHalf(float temperature) {
        if (temperature <= Heat.FORGE_4) {
            float k = Mth.clamp((temperature - Heat.FORGE_1) / (Heat.FORGE_4 - Heat.FORGE_1), 0, 1);
            return Mth.lerp(k, 0.055F, 0.09F);
        }
        float k = Mth.clamp((temperature - Heat.FORGE_4) / (Heat.MAX - Heat.FORGE_4), 0, 1);
        return Mth.lerp(k, 0.09F, 0.07F);
    }

    /** Маркер (0..1) в момент time: туда-обратно, проход — {@link #SWEEP_SECONDS}. */
    public static float marker(float time) {
        float sweeps = time / SWEEP_SECONDS;
        int n = Mth.floor(sweeps);
        float f = sweeps - n;
        f = f * f * (3 - 2 * f) * 0.35F + f * 0.65F; // чуть притормаживает у краёв, как маятник
        return (n & 1) == 0 ? f : 1 - f;
    }

    /** Номер прохода маркера — за проход один удар. */
    public static int sweep(float time) {
        return Mth.floor(time / SWEEP_SECONDS);
    }

    public static Zone zoneAt(float marker, float temperature) {
        float d = Math.abs(marker - 0.5F);
        float green = greenHalf(temperature);
        if (d <= green) return Zone.GREEN;
        if (d <= green + YELLOW_BAND) return Zone.YELLOW;
        return Zone.RED;
    }
}
