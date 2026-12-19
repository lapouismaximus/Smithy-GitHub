package com.immersivesmithing.smithing;

import com.immersivesmithing.smithing.Tempering.Medium;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Числа пассивных бонусов наборов за 2 и 3 детали (design/quench_balance.xlsx, лист «Жидкости»).
 * {@code s} — сила набора ({@link ArmorSets}: металл × тир). «Рост» — база × s, не выше предела;
 * «обратный» — база ÷ s, не ниже предела.
 */
public final class SetBonus {
    private SetBonus() {}

    private static float grow(float base, float s, float cap) {
        return Math.min(cap, base * s);
    }

    private static float shrink(float base, float s, float floor) {
        return s <= 0 ? base : Math.max(floor, base / s);
    }

    // Огненный отвар
    /** 2: доля урона от огня и лавы, которая снимается. */
    public static float fireResist(float s) { return grow(0.25F, s, 1.0F); }
    /** 3: на сколько секунд поджигается тот, кто бьёт. */
    public static float burnAttacker(float s) { return grow(3, s, 10); }

    // Иней
    /** 2: прибавка к скорости на льду и снегу. */
    public static float iceSpeed(float s) { return grow(0.2F, s, 0.8F); }
    /** 3: замедление того, кто бьёт, секунд. */
    public static float chillAttacker(float s) { return grow(2, s, 6); }

    // Студёная вода
    /** 2: насколько медленнее расходуется голод. */
    public static float hunger(float s) { return grow(0.15F, s, 0.5F); }
    /** 3: через сколько секунд гаснет горение. */
    public static float fireOut(float s) { return shrink(2, s, 0.5F); }

    // Тёмное масло — смазка и скольжение
    /** 2 «Смазка»: прибавка к скорости передвижения. */
    public static float oiled(float s) { return grow(0.06F, s, 0.2F); }
    /** 3 «Скользкий»: шанс, что удар в ближнем бою соскользнёт без урона. */
    public static float glance(float s) { return grow(0.12F, s, 0.4F); }

    // Тушь — тень и скрытность
    /** 2 «Сумрак» (+ ночное зрение): насколько меньше дистанция обнаружения в темноте. */
    public static float dusk(float s) { return grow(0.25F, s, 0.75F); }
    /** 3 «Тень» (+ скалк не слышит): прибавка к урону по мобу, который на тебя не нацелен. */
    public static float shadowStrike(float s) { return grow(0.25F, s, 1.5F); }

    // Настой хоруса — пространство
    /** 2 «Свой для Энда» (эндермены не злятся на взгляд, жемчуг не ранит): насколько короче перезарядка плода хоруса. */
    public static float chorusCooldown(float s) { return grow(0.25F, s, 0.75F); }
    /** 3 «Шаг за спину»: раз в сколько секунд после удара или выстрела переносит за спину нападавшего. */
    public static float stepBehind(float s) { return shrink(12, s, 4); }
    /** Дальше этого нападавший — за спину не переносит, блоков. */
    public static final double STEP_BEHIND_RANGE = 24;

    // Морская ропа
    /** 2: прибавка к скорости плавания. */
    public static float swim(float s) { return grow(0.15F, s, 0.6F); }
    /** 3: насколько дольше можно быть под водой. */
    public static float gills(float s) { return grow(0.5F, s, 3.0F); }

    // Плач Незера
    /** 2: раз в сколько секунд лечит 1 ❤, пока здоровья меньше 30 %. */
    public static float tearsPeriod(float s) { return shrink(4, s, 1); }
    /** 3: дополнительное здоровье, сердец. */
    public static float fortitude(float s) { return grow(2, s, 8); }

    // ---------- Способности (4 детали одной жидкости) ----------

    /** Огненный отвар «Шаг по лаве»: длительность, с. */
    public static float lavaWalk(float s) { return grow(6, s, 20); }
    /** Иней «Ледяная тропа»: длительность, с. */
    public static float icePath(float s) { return grow(8, s, 20); }
    /** Иней «Ледяная тропа»: радиус, блоков. */
    public static int icePathRadius(float s) { return Math.round(grow(1, s, 3)); }
    /** Студёная вода «Ледяной душ»: регенерация, с. */
    public static float shower(float s) { return grow(4, s, 12); }
    /** Тёмное масло «Масляная лужа»: радиус, блоков. */
    public static float puddleRadius(float s) { return grow(3, s, 6); }
    /** Тёмное масло «Масляная лужа»: длительность, с. */
    public static float puddle(float s) { return grow(6, s, 15); }
    /** Тушь «Покров тьмы»: невидимость, с. */
    public static float cloak(float s) { return grow(5, s, 15); }
    /** Настой хоруса «Скачок»: дальность, блоков. */
    public static float leap(float s) { return grow(8, s, 24); }
    /** Морская ропа «Рывок»: дальность под водой, блоков. */
    public static float dash(float s) { return grow(6, s, 16); }
    /** Плач Незера «Слеза»: перезарядка, мин. */
    public static float tearCooldown(float s) { return shrink(20, s, 5); }
    /** Плач Незера «Слеза»: здоровье после спасения, сердец. */
    public static float tearHealth(float s) { return grow(4, s, 10); }

    /** Перезарядка способности на V, с (у Плача Незера своя — {@link #tearCooldown}, в минутах). */
    public static float cooldown(Medium m, float s) {
        return switch (m) {
            case MAGMA -> shrink(90, s, 30);
            case FROST -> shrink(60, s, 20);
            case WATER -> shrink(90, s, 30);
            case OIL -> shrink(45, s, 15);
            case INK -> shrink(75, s, 25);
            case CHORUS -> shrink(30, s, 8);
            case SEA_BRINE -> shrink(15, s, 5);
            default -> 60;
        };
    }

    /** Аргументы строки подсказки {@code tooltip.immersivesmithing.set_bonus.<жидкость>.4}. */
    public static Object[] abilityArgs(Medium m, float s) {
        String cd = num(cooldown(m, s));
        return switch (m) {
            case MAGMA -> new Object[]{num(lavaWalk(s)), cd};
            case FROST -> new Object[]{num(icePath(s)), icePathRadius(s), cd};
            case WATER -> new Object[]{num(shower(s)), cd};
            case OIL -> new Object[]{num(puddleRadius(s)), num(puddle(s)), cd};
            case INK -> new Object[]{num(cloak(s)), cd};
            case CHORUS -> new Object[]{num(leap(s)), cd};
            case SEA_BRINE -> new Object[]{num(dash(s)), cd};
            case GHAST_TEAR -> new Object[]{num(tearHealth(s)), num(tearCooldown(s))};
            default -> new Object[0];
        };
    }

    /** Порог здоровья для «Слёз гаста». */
    public static final float TEARS_BELOW = 0.3F;

    /** Аргументы строки подсказки {@code tooltip.immersivesmithing.set_bonus.<жидкость>.<порог>}; null — бонуса нет. */
    @Nullable
    public static String value(Medium m, int need, float s) {
        boolean first = need == ArmorSets.FIRST;
        return switch (m) {
            case MAGMA -> first ? pct(fireResist(s)) : sec(burnAttacker(s));
            case FROST -> first ? pct(iceSpeed(s)) : sec(chillAttacker(s));
            case WATER -> first ? pct(hunger(s)) : sec(fireOut(s));
            case OIL -> first ? pct(oiled(s)) : pct(glance(s));
            case INK -> first ? pct(dusk(s)) : pct(shadowStrike(s));
            case CHORUS -> first ? pct(chorusCooldown(s)) : sec(stepBehind(s));
            case SEA_BRINE -> first ? pct(swim(s)) : pct(gills(s));
            case GHAST_TEAR -> first ? sec(tearsPeriod(s)) : num(fortitude(s));
            default -> null;
        };
    }

    private static String pct(float v) {
        return Math.round(v * 100) + "%";
    }

    private static String sec(float v) {
        return num(v);
    }

    private static String num(float v) {
        return String.format(Locale.ROOT, "%.1f", v).replace(".0", "");
    }
}
