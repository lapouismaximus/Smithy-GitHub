package com.immersivesmithing.smithing;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.function.Supplier;

/**
 * Металл, который плавят в тигле и льют в форму. У каждого — что из него отливается (слиток, заготовка, маленькая
 * заготовка), температура плавления (сплавить и снова расплавить застывший), температура застывания, цвет свечения
 * расплава и текстуры (застывший металл, слиток).
 */
public enum Alloy {
    /** Мифрил: 2000 °C (плавильная печь с мехами, кварцевый тигель), застывает ниже 1400; куётся как железо. Расплав — бледно-голубое сияние. */
    MITHRIL("mithril", () -> ModItems.MITHRIL_INGOT.get(), () -> ModItems.MITHRIL_BLANK.get(),
            () -> ModItems.SMALL_MITHRIL_BLANK.get(), 2000, 1400, new float[]{0.70F, 0.93F, 1.0F},
            ImmersiveSmithing.id("item/mithril_ingot"), ImmersiveSmithing.id("block/mithril_metal"), false, 300, 1799),
    /** Адамантий: 2600 °C (печь на ифритовом угле с мехами, кварцевый тигель), застывает ниже 2400 (полторы минуты на разливку); только в песок душ. */
    ADAMANTIUM("adamantium", () -> ModItems.ADAMANTIUM_INGOT.get(), () -> ModItems.ADAMANTIUM_BLANK.get(),
            () -> ModItems.SMALL_ADAMANTIUM_BLANK.get(), 2600, 2400, new float[]{0.30F, 0.80F, 0.92F},
            ImmersiveSmithing.id("item/adamantium_ingot"), ImmersiveSmithing.id("block/adamantium_metal"), true, 700, Float.MAX_VALUE),
    /** Железо: 1600 °C (плавильная печь с мехами), застывает ниже 1100. Расплав — бело-жёлтый. */
    IRON("iron", () -> Items.IRON_INGOT, () -> ModItems.IRON_BLANK.get(), () -> ModItems.SMALL_IRON_BLANK.get(),
            1600, 1100, new float[]{1.0F, 0.86F, 0.58F},
            ResourceLocation.withDefaultNamespace("item/iron_ingot"), ResourceLocation.withDefaultNamespace("block/iron_block"), false,
            0, 1399);

    /**
     * Насколько ковка, отжиг и закалка этого металла горячее железных, °C: железо куётся от 700 (оптимум
     * 1000), отжиг 750 ± 50, закалка 650–750; мифрил — всё на 300 выше, адамантий — на 700.
     */
    public final float workShift;
    /** С какой температуры деталь прогорает в горне за 10 с: железо — 1400, мифрил — 1800, адамантий — никогда. */
    public final float burnTemp;

    /** От скольки куётся. */
    public float forgeMin() {
        return com.immersivesmithing.smithing.Heat.FORGE_1 + workShift;
    }

    /** Оптимум ковки (шире всего зелёная зона). */
    public float forgeBest() {
        return com.immersivesmithing.smithing.Heat.FORGE_4 + workShift;
    }

    /** Температура «как у железа» — для всего, что считает ковку по железным порогам (зоны ритма, подсказки). */
    public float asIron(float temperature) {
        return temperature - workShift;
    }

    public float annealBest() {
        return Annealing.BEST + workShift;
    }

    public float annealLostAbove() {
        return Annealing.LOST_ABOVE + workShift;
    }

    public float quenchMin() {
        return Tempering.QUENCH_MIN + workShift;
    }

    public float quenchMax() {
        return Tempering.QUENCH_MAX + workShift;
    }

    /**
     * Металл предмета: слиток, заготовка, лом, деталь, инструмент ({@code mithril_…}, {@code adamantium_…}) или
     * недокованная заготовка (по её материалу). Всё прочее — железо.
     */
    public static Alloy of(net.minecraft.world.item.ItemStack stack) {
        var wp = stack.get(com.immersivesmithing.registry.ModDataComponents.WORKPIECE.get());
        if (wp != null) {
            Alloy a = of(wp.material());
            return a == null ? IRON : a;
        }
        return metal(stack.getItem());
    }

    /** Металл предмета по нему самому (слиток, заготовка, лом, деталь, инструмент); всё прочее — железо. */
    public static Alloy metal(Item item) {
        Alloy a = of(item);
        if (a != null) return a;
        String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath();
        for (Alloy x : values()) if (x != IRON && path.startsWith(x.id + "_")) return x;
        return IRON;
    }

    private final String id;
    private final Supplier<Item> ingot, blank, smallBlank;
    public final float meltTemp, solidBelow;
    /** Цвет сияния расплава (множитель серой текстуры расплава). */
    public final float[] glow;
    private final ResourceLocation ingotTexture, metalTexture;
    /** Льётся только в форму из песка душ. */
    public final boolean soulSandOnly;

    /** Плавится только в кварцевом тигле (глиняный от такого жара трескается). */
    public boolean needsQuartz() {
        return this != IRON;
    }

    Alloy(String id, Supplier<Item> ingot, Supplier<Item> blank, Supplier<Item> smallBlank, float meltTemp, float solidBelow,
          float[] glow, ResourceLocation ingotTexture, ResourceLocation metalTexture, boolean soulSandOnly,
          float workShift, float burnTemp) {
        this.workShift = workShift;
        this.burnTemp = burnTemp;
        this.id = id;
        this.ingot = ingot;
        this.blank = blank;
        this.smallBlank = smallBlank;
        this.meltTemp = meltTemp;
        this.solidBelow = solidBelow;
        this.glow = glow;
        this.ingotTexture = ingotTexture;
        this.metalTexture = metalTexture;
        this.soulSandOnly = soulSandOnly;
    }

    public String id() {
        return id;
    }

    /** Большая заготовка (два слитка) — из неё куются детали брони. */
    public Item largeBlank() {
        return switch (this) {
            case MITHRIL -> ModItems.LARGE_MITHRIL_BLANK.get();
            case ADAMANTIUM -> ModItems.LARGE_ADAMANTIUM_BLANK.get();
            case IRON -> ModItems.LARGE_IRON_BLANK.get();
        };
    }

    public Item ingot() {
        return ingot.get();
    }

    /** Что отливается в отпечатке такого вида. */
    public Item cast(Casting kind) {
        return switch (kind) {
            case INGOT -> ingot.get();
            case BLANK -> blank.get();
            case SMALL_BLANK -> smallBlank.get();
            case LARGE_BLANK -> largeBlank();
        };
    }

    /** Застывший металл (для бруска в тигле и в форме). */
    public ResourceLocation metalTexture() {
        return metalTexture;
    }

    /** Металл предмета (слиток или заготовка); null — не из этих металлов. */
    @org.jetbrains.annotations.Nullable
    public static Alloy of(Item item) {
        for (Alloy a : values()) {
            if (item == a.ingot.get() || item == a.blank.get() || item == a.smallBlank.get() || item == a.largeBlank()) return a;
        }
        return null;
    }

    /**
     * Шкала каления этого металла: у железа белое каление — к 1400 °C, у остальных — к их температуре плавления
     * (мифрил краснеет и желтеет при более высоких температурах, адамантий — ещё выше).
     */
    public float visualScale() {
        return this == IRON ? 1.0F : 1400.0F / meltTemp;
        // (железо: белое каление — к 1400 °C, как в горне; плавится оно выше, в печи)
    }

    public static Alloy byId(String id) {
        for (Alloy a : values()) if (a.id.equals(id)) return a;
        return MITHRIL;
    }

    /** Вид отпечатка в форме и сколько металла (половин слитка) на него уходит. */
    public enum Casting {
        INGOT(2), BLANK(2), SMALL_BLANK(1), LARGE_BLANK(4);

        public final int halves;

        Casting(int halves) {
            this.halves = halves;
        }

        /** Вид отпечатка по предмету, которым его вдавили. */
        public static Casting of(Item imprint) {
            if (Blanks.isSmall(imprint)) return SMALL_BLANK;
            if (Blanks.isLarge(imprint)) return LARGE_BLANK;
            if (Blanks.isBlank(imprint)) return BLANK;
            return INGOT;
        }
    }
}
