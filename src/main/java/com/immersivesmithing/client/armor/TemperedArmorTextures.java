package com.immersivesmithing.client.armor;

import com.immersivesmithing.client.item.ModularToolModels;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.Tempering;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Цвет закалки на броне: жидкость меняет цвет самого металла (отделка, подкладка, ремни, ткань и руны — свои).
 * Металл — по маске {@code textures/armor/mask/<набор>.png}; каждый его пиксель сдвигается к цвету жидкости
 * с сохранением теней и бликов: {@code пиксель × (1 − a) + цвет × (яркость / средняя яркость металла) × a}.
 * Альфа маски — сила закалки пикселя: 255 — полная, меньше — слабее (белая окантовка мифрила меняется чуть-чуть).
 * Текстура собирается на клиенте один раз на сочетание «текстура брони + жидкость».
 */
public final class TemperedArmorTextures {
    /** Цвет металла после закалки (RGB) и насколько он перекрывает родной. */
    private record Tone(int rgb, float strength) {}

    private static final Map<Tempering.Medium, Tone> TONES = new EnumMap<>(Tempering.Medium.class);

    static {
        TONES.put(Tempering.Medium.WATER, new Tone(0x5878A8, 0.55F));        // холодная синяя сталь
        TONES.put(Tempering.Medium.OIL, new Tone(0x4A3A30, 0.6F));           // тёмная, буро-серая
        TONES.put(Tempering.Medium.FROST, new Tone(0x9CBCD8, 0.55F));        // светлая инеевая
        TONES.put(Tempering.Medium.MAGMA, new Tone(0x8A4A30, 0.55F));        // медно-красная
        TONES.put(Tempering.Medium.SLIME, new Tone(0x6A8A48, 0.5F));         // болотная зелень
        TONES.put(Tempering.Medium.MEAD, new Tone(0xA88A50, 0.55F));         // соломенное золото
        TONES.put(Tempering.Medium.GLOW_INK, new Tone(0x1E3A40, 0.65F));     // чёрная с бирюзовым отливом
        TONES.put(Tempering.Medium.SPIDER_VENOM, new Tone(0x4A2A3E, 0.6F));  // лилово-бордовая
        TONES.put(Tempering.Medium.SEA_BRINE, new Tone(0x3A7A70, 0.55F));    // патина, бирюза
        TONES.put(Tempering.Medium.INK, new Tone(0x23232C, 0.7F));           // почти чёрная
        TONES.put(Tempering.Medium.CHORUS, new Tone(0x6A5490, 0.55F));       // сиреневая
        TONES.put(Tempering.Medium.GHAST_TEAR, new Tone(0xC4AEAA, 0.55F));   // тёплый жемчуг
    }

    /** У адамантия вся гамма закалки темнее. */
    private static final float ADAMANTIUM_DARK = 0.6F;

    /** Предел доли цвета жидкости при усилении: немного родного металла остаётся всегда. */
    private static final float MAX_STRENGTH = 0.92F;

    /** Есть ли у жидкости свой цвет металла. */
    public static boolean hasTone(Tempering.Medium medium) {
        return medium != null && TONES.containsKey(medium);
    }

    /**
     * Пиксель металла (ABGR, как {@link NativeImage#getPixelRGBA}) после закалки в жидкости — та же формула, что
     * у брони: цвет жидкости, приведённый к яркости пикселя относительно средней яркости металла mean.
     * Нужен и иконкам инструментов ({@link ModularToolModels}).
     */
    public static int tint(int abgr, double mean, Tempering.Medium medium, boolean adamantium) {
        return tint(abgr, mean, medium, adamantium, 1.0F);
    }

    /** То же с усилением: boost умножает долю цвета жидкости (не больше {@link #MAX_STRENGTH}). */
    public static int tint(int abgr, double mean, Tempering.Medium medium, boolean adamantium, float boost) {
        Tone tone = TONES.get(medium);
        if (tone == null || mean <= 0) return abgr;
        float dark = adamantium ? ADAMANTIUM_DARK : 1.0F;
        float tr = ((tone.rgb >> 16) & 255) * dark, tg = ((tone.rgb >> 8) & 255) * dark, tb = (tone.rgb & 255) * dark;
        float a = Math.min(MAX_STRENGTH, tone.strength * boost);
        double k = lum(abgr) / mean;
        int r = abgr & 255, g = (abgr >> 8) & 255, b = (abgr >> 16) & 255;
        int nr = clamp(r * (1 - a) + Math.min(255, tr * k) * a);
        int ng = clamp(g * (1 - a) + Math.min(255, tg * k) * a);
        int nb = clamp(b * (1 - a) + Math.min(255, tb * k) * a);
        return (abgr & 0xFF000000) | (nb << 16) | (ng << 8) | nr;
    }

    /** Яркость пикселя ABGR (для средней яркости металла). */
    public static double luminance(int abgr) {
        return lum(abgr);
    }

    private static final Map<String, ResourceLocation> CACHE = new HashMap<>();

    private TemperedArmorTextures() {}

    /** Жидкость, в которой закалено больше всего пластин этой брони; null — не закалена. */
    @Nullable
    public static Tempering.Medium medium(ItemStack armor) {
        List<Tempering.Layer> layers = Tempering.layers(armor);
        if (layers.isEmpty()) return Tempering.of(armor);
        Map<Tempering.Medium, Integer> count = new EnumMap<>(Tempering.Medium.class);
        Tempering.Medium best = null;
        int bestN = 0;
        for (Tempering.Layer l : layers) {
            int n = count.merge(l.medium(), 1, Integer::sum);
            if (n > bestN) {
                bestN = n;
                best = l.medium();
            }
        }
        return best;
    }

    /**
     * Текстура брони, закалённой в этой жидкости (собирается при первом обращении). Нет маски или текстуры —
     * исходная.
     */
    public static ResourceLocation get(ResourceLocation texture, String set, Tempering.Medium medium) {
        Tone tone = TONES.get(medium);
        if (tone == null) return texture;
        String key = texture + "|" + medium.getSerializedName();
        ResourceLocation done = CACHE.get(key);
        if (done != null) return done;
        ResourceLocation out = texture;
        try {
            out = build(texture, set, tone, medium);
        } catch (Exception e) {
            ImmersiveSmithing.LOGGER.warn("Tempered armor texture {} ({}) failed: {}", texture, medium, e.toString());
        }
        CACHE.put(key, out);
        return out;
    }

    private static ResourceLocation build(ResourceLocation texture, String set, Tone tone, Tempering.Medium medium) throws Exception {
        var resources = Minecraft.getInstance().getResourceManager();
        ResourceLocation maskLoc = ImmersiveSmithing.id("textures/armor/mask/" + set + ".png");
        if (resources.getResource(maskLoc).isEmpty() || resources.getResource(texture).isEmpty()) return texture;
        NativeImage img;
        try (InputStream in = resources.getResource(texture).get().open()) {
            img = NativeImage.read(in);
        }
        applyTo(img, set, medium);
        ResourceLocation out = ImmersiveSmithing.id("tempered/" + texture.getPath().replace(".png", "") + "_" + medium.getSerializedName());
        Minecraft.getInstance().getTextureManager().register(out, new DynamicTexture(img));
        return out;
    }

    /** Перекрасить металл картинки брони набора set под закалку (по маске набора); нет маски — без изменений. */
    public static void applyTo(NativeImage img, String set, @Nullable Tempering.Medium medium) throws Exception {
        if (medium == null || !TONES.containsKey(medium)) return;
        var resources = Minecraft.getInstance().getResourceManager();
        ResourceLocation maskLoc = ImmersiveSmithing.id("textures/armor/mask/" + set + ".png");
        if (resources.getResource(maskLoc).isEmpty()) return;
        NativeImage mask;
        try (InputStream in = resources.getResource(maskLoc).get().open()) {
            mask = NativeImage.read(in);
        }
        try {
            int w = Math.min(img.getWidth(), mask.getWidth()), h = Math.min(img.getHeight(), mask.getHeight());
            // средняя яркость металла — к ней приводится цвет жидкости (тени и блики сохраняются)
            // (с весом по силе из маски — слабо закаливаемые пиксели среднюю почти не сдвигают)
            double sum = 0, n = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    float s = strength(mask.getPixelRGBA(x, y));
                    if (s == 0) continue;
                    sum += lum(img.getPixelRGBA(x, y)) * s;
                    n += s;
                }
            }
            if (n > 0) {
                double mean = sum / n;
                boolean adamantium = set.startsWith("adamantium");
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        float s = strength(mask.getPixelRGBA(x, y));
                        if (s == 0) continue;
                        img.setPixelRGBA(x, y, tint(img.getPixelRGBA(x, y), mean, medium, adamantium, s)); // ABGR
                    }
                }
            }
        } finally {
            mask.close();
        }
    }

    /** Ресурсы перезагрузили — собрать заново (текстуры брони могли смениться). */
    public static void clear() {
        var manager = Minecraft.getInstance().getTextureManager();
        for (ResourceLocation loc : CACHE.values()) {
            if (loc.getPath().startsWith("tempered/")) manager.release(loc);
        }
        CACHE.clear();
    }

    /** Сила закалки пикселя маски (ABGR): альфа 0…255 → 0…1. */
    public static float strength(int maskAbgr) {
        return ((maskAbgr >>> 24) & 255) / 255.0F;
    }

    private static double lum(int abgr) {
        return 0.3 * (abgr & 255) + 0.59 * ((abgr >> 8) & 255) + 0.11 * ((abgr >> 16) & 255);
    }

    private static int clamp(double v) {
        return Math.max(0, Math.min(255, (int) v));
    }
}
