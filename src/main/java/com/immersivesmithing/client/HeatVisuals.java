package com.immersivesmithing.client;

import com.immersivesmithing.client.item.HeatSlotDecorator;
import com.immersivesmithing.smithing.Heat;

/**
 * Единственная точка, через которую рендереры берут вид нагрева предметов: цвет каления, свечение металла,
 * собственный свет раскалённого металла. Нагрев перерабатывается с нуля по стадиям (каждая — после отмашки).
 *
 * <p><b>Стадия 1 — горн:</b> своя текстура предмета плавно окрашивается в цвет каления, сами пиксели светятся
 * и переливаются всё сильнее — от комнатной температуры до максимума цвета и яркости при 1400 °C
 * ({@link Heat#tint}, {@link Heat#glow}, {@link Heat#light}).</p>
 *
 * <p><b>Стадия 2 — вне горна:</b> вынутый предмет сохраняет тот же вид нагрева (цвет и переливание) на наковальне,
 * в клещах и в инвентаре ({@link HeatSlotDecorator}) — по своей текущей температуре.</p>
 *
 * <p>Старые наработки, не вошедшие в стадии (выравнивание цвета раскалённого металла, «металл заготовки» на
 * деталях, жар перехода «поковка → деталь»), выключены флагом {@link #ENABLED}.</p>
 */
public final class HeatVisuals {
    /** Старые наработки нагрева, не вошедшие в стадии. */
    public static final boolean ENABLED = false;

    private HeatVisuals() {}

    /** Цвет каления, на который умножается текстура (1, 1, 1 — холодный металл). */
    public static float[] tint(float temperature) {
        return Heat.tint(temperature);
    }

    /**
     * Раскалённая кладка (камера плавильной печи, шахта штукофена): с 400 °C темнеет до тёмно-красного, к 1000 °C —
     * ярко-красная с оранжевым, дальше не белеет (кирпич не металл — краснеет, но до белого не доходит).
     */
    public static float[] brickTint(float temperature) {
        float k = net.minecraft.util.Mth.clamp((temperature - 400) / 600, 0, 1);
        float s = k * k * (3 - 2 * k);
        // сначала гаснут синий и зелёный (тёмно-красный), к пределу красный добирает яркость и чуть оранжевеет
        return new float[]{1.0F, 1.0F - 0.72F * s, 1.0F - 0.88F * s};
    }

    /** Свет раскалённой кладки: с тёмно-красного каления — сама светится. */
    public static int brickLight(int packedLight, float temperature) {
        int own = Math.round(net.minecraft.util.Mth.clamp((temperature - 350) / 450, 0, 1) * 15);
        int block = Math.max((packedLight & 0xFFFF) >> 4, own);
        int sky = Math.max((packedLight >> 20) & 0xF, own);
        return block << 4 | sky << 20;
    }

    /**
     * Раскалённый тигель: светлая керамика под цветом кладки выходила оранжевой — тигель краснеет сильнее, текстура
     * остаётся видна: с 500 °C темнеет к тёмно-красному, к 1200 °C — насыщенно-красный (зелёный и синий почти гаснут).
     */
    public static float[] crucibleTint(float temperature) {
        float k = net.minecraft.util.Mth.clamp((temperature - 500) / 700, 0, 1);
        float s = k * k * (3 - 2 * k);
        return new float[]{1.0F - 0.12F * s, 1.0F - 0.86F * s, 1.0F - 0.92F * s};
    }

    /** Свет раскалённого тигля: тлеет, но не сияет — свой свет не выше 11 (у кладки 15). */
    public static int crucibleLight(int packedLight, float temperature) {
        int own = Math.round(net.minecraft.util.Mth.clamp((temperature - 450) / 700, 0, 1) * 11);
        int block = Math.max((packedLight & 0xFFFF) >> 4, own);
        int sky = Math.max((packedLight >> 20) & 0xF, own);
        return block << 4 | sky << 20;
    }

    /** Освещение металла с учётом его собственного свечения. */
    public static int light(int packedLight, float temperature) {
        return Heat.light(packedLight, temperature);
    }

    /** Сила каления 0..1 (0 — металл выглядит холодным). */
    public static float glow(float temperature) {
        return Heat.glow(temperature);
    }
}
