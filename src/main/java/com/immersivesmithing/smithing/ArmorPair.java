package com.immersivesmithing.smithing;

import com.immersivesmithing.smithing.Tempering.Medium;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Свойства пар жидкостей (2 + 2 детали, все четыре мифрил или адамантий; design/quench_balance.xlsx, лист «Пары»).
 * Пара без свойства даёт только бонусы обеих жидкостей за 2 детали. {@code s} — средняя сила четырёх деталей.
 */
public enum ArmorPair {
    /** Огненный отвар + Иней: при уроне — облако пара, мобы вокруг слепнут и теряют цель. */
    STEAM("steam", Medium.MAGMA, Medium.FROST),
    /** Студёная вода + Тёмное масло: вредные эффекты на тебе короче. */
    EMULSION("emulsion", Medium.WATER, Medium.OIL),
    /** Тушь + Настой хоруса: невидимость после телепорта (жемчуг, плод хоруса). */
    SHADOW_STEP("shadow_step", Medium.INK, Medium.CHORUS),
    /** Морская ропа + Плач Незера: лечит в воде и под дождём, броня чинится в воде. */
    SEA_TEARS("sea_tears", Medium.SEA_BRINE, Medium.GHAST_TEAR),
    /** Огненный отвар + Студёная вода: меньше урона от взрывов. */
    OBSIDIAN("obsidian", Medium.MAGMA, Medium.WATER),
    /** Огненный отвар + Тёмное масло: горящие мобы получают больше урона. */
    BURNING_OIL("burning_oil", Medium.MAGMA, Medium.OIL),
    /** Огненный отвар + Плач Незера: сработал тотем бессмертия — огненный взрыв вокруг. */
    PHOENIX("phoenix", Medium.MAGMA, Medium.GHAST_TEAR),
    /** Иней + Настой хоруса: после телепорта мобы вокруг точки прибытия замерзают. */
    NORTH_WIND("north_wind", Medium.FROST, Medium.CHORUS),
    /** Иней + Морская ропа: вода под ногами замерзает. */
    ICY_SEA("icy_sea", Medium.FROST, Medium.SEA_BRINE),
    /** Тушь + Морская ропа: под водой невидим; при уроне — облако чернил, бьющий слепнет. */
    DEPTH("depth", Medium.INK, Medium.SEA_BRINE),
    /** Тушь + Тёмное масло: удар в спину сильнее. */
    HUSH("hush", Medium.INK, Medium.OIL),
    /** Настой хоруса + Плач Незера: смертельный удар — телепорт вместо смерти. */
    UNDERSIDE("underside", Medium.CHORUS, Medium.GHAST_TEAR),

    // ---------- Катализаторы (своего набора нет, только пары) ----------

    /** Студень + Плач Незера: мягче падение, меньше отбрасывает. */
    SPRINGY("springy", Medium.SLIME, Medium.GHAST_TEAR),
    /** Студень + Тёмное масло: бьющего вблизи отбрасывает. */
    REPEL("repel", Medium.SLIME, Medium.OIL),
    /** Студень + Настой хоруса: телепорт без урона от падения, с высоты — отскок. */
    RUBBER_STEP("rubber_step", Medium.SLIME, Medium.CHORUS),
    /** Медовуха + Студёная вода: еда сытнее. */
    MORS("mors", Medium.MEAD, Medium.WATER),
    /** Медовуха + Огненный отвар: поел — огнестойкость; не мёрзнешь. */
    MULLED("mulled", Medium.MEAD, Medium.MAGMA),
    /** Медовуха + Плач Незера: поел — регенерация. */
    HONEY_HEAL("honey_heal", Medium.MEAD, Medium.GHAST_TEAR),
    /** Опалесцирующая тушь + Тушь: мобы вокруг подсвечены. */
    PENUMBRA("penumbra", Medium.GLOW_INK, Medium.INK),
    /** Опалесцирующая тушь + Морская ропа: под водой ночное зрение и подсветка мобов. */
    DEEP_LANTERN("deep_lantern", Medium.GLOW_INK, Medium.SEA_BRINE),
    /** Опалесцирующая тушь + Иней: в темноте вспышка — мобы рядом подсвечены и замедлены. */
    AURORA("aurora", Medium.GLOW_INK, Medium.FROST),
    /** Паучий яд + Тушь: удар в спину отравляет. */
    WIDOW("widow", Medium.SPIDER_VENOM, Medium.INK),
    /** Паучий яд + Тёмное масло: бьющий вблизи отравляется. */
    TOXIC_OIL("toxic_oil", Medium.SPIDER_VENOM, Medium.OIL),
    /** Паучий яд + Плач Незера: яд не действует, иссушение короче. */
    IMMUNITY("immunity", Medium.SPIDER_VENOM, Medium.GHAST_TEAR);

    public final String name;
    public final Medium a, b;

    ArmorPair(String name, Medium a, Medium b) {
        this.name = name;
        this.a = a;
        this.b = b;
    }

    @Nullable
    public static ArmorPair of(@Nullable Medium x, @Nullable Medium y) {
        if (x == null || y == null) return null;
        for (ArmorPair p : values()) if ((p.a == x && p.b == y) || (p.a == y && p.b == x)) return p;
        return null;
    }

    public String translationKey() {
        return "pair.immersivesmithing." + name;
    }

    // ---------- Числа ----------

    private static float grow(float base, float s, float cap) {
        return Math.min(cap, base * s);
    }

    private static float shrink(float base, float s, float floor) {
        return s <= 0 ? base : Math.max(floor, base / s);
    }

    public static float steamBlind(float s) { return grow(3, s, 8); }
    public static float steamRadius(float s) { return grow(3, s, 6); }
    public static float steamCooldown(float s) { return shrink(20, s, 8); }
    public static float emulsion(float s) { return grow(0.3F, s, 0.6F); }
    public static float shadowStep(float s) { return grow(2, s, 6); }
    public static float seaTearsHeal(float s) { return shrink(3, s, 1); }
    public static float seaTearsRepair(float s) { return shrink(5, s, 1); }
    public static float obsidian(float s) { return grow(0.3F, s, 0.8F); }
    public static float burningOil(float s) { return grow(0.15F, s, 0.5F); }
    public static float phoenixDamage(float s) { return grow(6, s, 16); }
    public static float phoenixRadius(float s) { return grow(4, s, 8); }
    public static float northWind(float s) { return grow(2, s, 5); }
    public static float northWindRadius(float s) { return grow(3, s, 6); }
    public static float icySea(float s) { return grow(3, s, 10); }
    public static float depthBlind(float s) { return grow(3, s, 8); }
    public static float depthCooldown(float s) { return shrink(20, s, 8); }
    public static float hush(float s) { return grow(0.3F, s, 1.0F); }
    public static float undersideRange(float s) { return grow(8, s, 16); }
    /** Изнанка: перезарядка, мин. */
    public static float undersideCooldown(float s) { return shrink(15, s, 5); }

    public static float springyFall(float s) { return grow(0.5F, s, 0.9F); }
    public static float springyKnockback(float s) { return grow(0.2F, s, 0.6F); }
    public static float repel(float s) { return grow(1.0F, s, 2.5F); }
    /** Резиновый шаг: на какую долю высоты падения подбрасывает. */
    public static float rubberBounce(float s) { return grow(0.5F, s, 0.9F); }
    /** С какой высоты падения подбрасывает, блоков. */
    public static final float RUBBER_MIN_FALL = 4;
    public static float mors(float s) { return grow(0.3F, s, 1.0F); }
    public static float mulled(float s) { return grow(10, s, 30); }
    public static float honeyHeal(float s) { return grow(3, s, 8); }
    public static float penumbra(float s) { return grow(12, s, 24); }
    public static float deepLantern(float s) { return grow(12, s, 24); }
    public static float auroraRadius(float s) { return grow(6, s, 12); }
    public static float auroraCooldown(float s) { return shrink(20, s, 8); }
    public static float widow(float s) { return grow(3, s, 8); }
    public static float toxicOil(float s) { return grow(3, s, 8); }
    public static float immunityWither(float s) { return grow(0.5F, s, 0.9F); }

    /** Пары, в которых участвует эта жидкость (для подсказки катализатора). */
    public static java.util.List<Medium> partners(Medium m) {
        java.util.List<Medium> out = new java.util.ArrayList<>();
        for (ArmorPair p : values()) {
            if (p.a == m) out.add(p.b);
            else if (p.b == m) out.add(p.a);
        }
        return out;
    }

    /** Аргументы строки подсказки {@code tooltip.immersivesmithing.pair.<имя>}. */
    public Object[] args(float s) {
        return switch (this) {
            case STEAM -> new Object[]{num(steamRadius(s)), num(steamBlind(s)), num(steamCooldown(s))};
            case EMULSION -> new Object[]{pct(emulsion(s))};
            case SHADOW_STEP -> new Object[]{num(shadowStep(s))};
            case SEA_TEARS -> new Object[]{num(seaTearsHeal(s)), num(seaTearsRepair(s))};
            case OBSIDIAN -> new Object[]{pct(obsidian(s))};
            case BURNING_OIL -> new Object[]{pct(burningOil(s))};
            case PHOENIX -> new Object[]{num(phoenixRadius(s)), num(phoenixDamage(s))};
            case NORTH_WIND -> new Object[]{num(northWindRadius(s)), num(northWind(s))};
            case ICY_SEA -> new Object[]{num(icySea(s))};
            case DEPTH -> new Object[]{num(depthBlind(s)), num(depthCooldown(s))};
            case HUSH -> new Object[]{pct(hush(s))};
            case UNDERSIDE -> new Object[]{num(undersideRange(s)), num(undersideCooldown(s))};
            case SPRINGY -> new Object[]{pct(springyFall(s)), num(springyKnockback(s))};
            case REPEL -> new Object[]{num(repel(s))};
            case RUBBER_STEP -> new Object[]{num(RUBBER_MIN_FALL), pct(rubberBounce(s))};
            case MORS -> new Object[]{pct(mors(s))};
            case MULLED -> new Object[]{num(mulled(s))};
            case HONEY_HEAL -> new Object[]{num(honeyHeal(s))};
            case PENUMBRA -> new Object[]{num(penumbra(s))};
            case DEEP_LANTERN -> new Object[]{num(deepLantern(s))};
            case AURORA -> new Object[]{num(auroraRadius(s)), num(auroraCooldown(s))};
            case WIDOW -> new Object[]{num(widow(s))};
            case TOXIC_OIL -> new Object[]{num(toxicOil(s))};
            case IMMUNITY -> new Object[]{pct(immunityWither(s))};
        };
    }

    private static String pct(float v) {
        return Math.round(v * 100) + "%";
    }

    private static String num(float v) {
        return String.format(Locale.ROOT, "%.1f", v).replace(".0", "");
    }
}
