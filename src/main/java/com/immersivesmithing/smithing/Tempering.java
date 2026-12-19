package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModDataComponents;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Закалка: деталь, нагретую до {@link #QUENCH_MIN}..{@link #QUENCH_MAX} °C, кладут на дно закалочного чана с водой
 * или маслом — за {@link #QUENCH_TICKS} тиков она остывает до комнатной. Сколько закалка прибавит прочности
 * и насколько рискованна, зависит от отжига ({@link Annealing}): без отжига — как после плохого.
 * Перегретая деталь (горячее {@link #QUENCH_MAX}) не закаливается, а шанс треснуть растёт на 10 % за каждые 50 °C.
 * Бонус ложится в стандартный компонент max_damage, поэтому его видят ванильная полоска прочности
 * и моды-подсказки вроде Durability Tooltip.
 */
public final class Tempering {
    /** Окно закалки, °C. */
    public static final float QUENCH_MIN = 650.0F, QUENCH_MAX = 750.0F;
    /** Сколько деталь остывает в чане, тики (20 с). */
    public static final int QUENCH_TICKS = 400;
    /** Перегрев: +10 % к шансу треснуть за каждые начатые 50 °C сверх {@link #QUENCH_MAX}. */
    public static final float OVERHEAT_STEP = 50.0F, OVERHEAT_CHANCE = 0.10F;

    /**
     * Ступени закалки: 0 — новичка, 1 — базовая, 2 — улучшенная, 3 — отличная, 4 — мастерская, 5 — гроссмейстерская,
     * 6 — поверхностная (деталь была холоднее {@link #QUENCH_MIN}). Ступень = качество отжига (без отжига — 0);
     * после идеального отжига с шансом {@link #GRANDMASTER_CHANCE} — 5.
     */
    public static final float[] GRADE_BONUS = {0.10F, 0.15F, 0.20F, 0.25F, 0.30F, 0.50F, 0.05F};
    /** То же для гарды, навершия меча и клина. */
    public static final float[] SMALL_BONUS = {0.02F, 0.04F, 0.06F, 0.08F, 0.10F, 0.15F, 0.01F};
    public static final String[] GRADE_NAMES = {"novice", "basic", "improved", "excellent", "master", "grandmaster", "surface"};
    public static final int MASTER = 4, GRANDMASTER = 5, SURFACE = 6;
    public static final float GRANDMASTER_CHANCE = 0.30F;
    /** Шанс треснуть по качеству отжига (0..4): в воде и в масле. */
    private static final float[] CRACK_WATER = {0.30F, 0.20F, 0.10F, 0.0F, 0.0F};
    private static final float[] CRACK_OIL = {0.20F, 0.10F, 0.0F, 0.0F, 0.0F};

    /**
     * Закалочная жидкость. Студёная вода и тёмное масло наливаются вёдрами; остальные готовятся в полном чане воды:
     * ПКМ по нему предметом из тега {@code immersivesmithing:quench_additive/<имя>}. По трещинам все «водные» жидкости
     * ведут себя как вода. Жидкость остаётся на детали (компонент tempered) — по ней потом считаются комплекты.
     */
    public enum Medium implements StringRepresentable {
        WATER("water", 0x3F76E4, false, false),
        OIL("oil", 0x3A2A12, false, false),
        FROST("frost", 0xBFE6F5, false, false),
        MAGMA("magma", 0xE8641E, true, false),
        SEA_BRINE("sea_brine", 0x2E9C8F, false, false),
        SLIME("slime", 0x7EC850, false, false),
        MEAD("mead", 0xE0A030, false, false),
        INK("ink", 0x1A1A2A, false, false),
        GLOW_INK("glow_ink", 0x3A9A8C, true, false),
        SPIDER_VENOM("spider_venom", 0x7A2E4A, false, false),
        CHORUS("chorus", 0xA070C0, false, false),
        GHAST_TEAR("ghast_tear", 0xD8E8F0, true, true);

        public static final Codec<Medium> CODEC = StringRepresentable.fromEnum(Medium::values);
        public static final StreamCodec<ByteBuf, Medium> STREAM_CODEC =
                ByteBufCodecs.idMapper(i -> values()[i], Enum::ordinal);

        private final String name;
        /** Цвет для частиц смешивания и подсказок, 0xRRGGBB. */
        public final int color;
        /** Светится сама (поверхность рисуется на полной яркости). */
        public final boolean glows;
        /** Только для мифрила и адамантия. */
        public final boolean nobleOnly;
        /** Что добавить в воду, чтобы её получить; null — наливается ведром. */
        @Nullable
        public final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> additive;

        Medium(String name, int color, boolean glows, boolean nobleOnly) {
            this.name = name;
            this.color = color;
            this.glows = glows;
            this.nobleOnly = nobleOnly;
            this.additive = name.equals("water") || name.equals("oil") ? null
                    : net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                            com.immersivesmithing.ImmersiveSmithing.id("quench_additive/" + name));
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        /** Как жидкость ведёт себя при закалке (шанс трещины): масло — как масло, остальное — как вода. */
        public boolean oily() {
            return this == OIL;
        }

        public String translationKey() {
            return "liquid.immersivesmithing." + name;
        }

        public static Medium byName(String name, Medium fallback) {
            for (Medium m : values()) if (m.name.equals(name)) return m;
            return fallback;
        }

        /** Жидкость, которую даёт этот предмет, добавленный в воду; null — никакую. */
        @Nullable
        public static Medium fromAdditive(ItemStack stack) {
            for (Medium m : values()) if (m.additive != null && stack.is(m.additive)) return m;
            return null;
        }
    }

    private Tempering() {}

    // ---------- Слои закалки пластин ----------

    /** Закалка одной обычной пластины внутри сложенной: жидкость и ступень. */
    public record Layer(Medium medium, int grade) {
        public static final Codec<Layer> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                Medium.CODEC.fieldOf("medium").forGetter(Layer::medium),
                Codec.INT.fieldOf("grade").forGetter(Layer::grade)).apply(i, Layer::new));
        public static final StreamCodec<ByteBuf, Layer> STREAM_CODEC = StreamCodec.composite(
                Medium.STREAM_CODEC, Layer::medium, ByteBufCodecs.VAR_INT, Layer::grade, Layer::new);
    }

    /**
     * Закаливают каждую пластину своей ступени: обычную — для лёгкой брони, прокованную усиленную — для средней,
     * прокованную композитную — для тяжёлой. Закалённые пластины не сваривают дальше (стол сборки не примет),
     * поэтому нельзя закалить только непрокованную сборную пластину.
     */
    public static boolean isLayeredPlate(ItemStack stack) {
        return Blanks.isUnforgedPlate(stack.getItem());
    }

    /** Жидкость закалки детали брони или пластины (одна деталь — одна жидкость); null — не закалена. */
    @Nullable
    public static Medium liquidOf(ItemStack stack) {
        if (stack.isEmpty()) return null;
        java.util.List<Layer> l = layers(stack);
        return l.isEmpty() ? null : l.get(0).medium();
    }

    /** Слои закалки: у сложенной пластины и брони — по пластинам, у закалённой обычной пластины — один. */
    public static java.util.List<Layer> layers(ItemStack stack) {
        java.util.List<Layer> l = stack.get(ModDataComponents.TEMPER_LAYERS.get());
        if (l != null) return l;
        Medium m = of(stack);
        return m == null ? java.util.List.of() : java.util.List.of(new Layer(m, grade(stack)));
    }

    /** Сложить слои закалки двух пластин (и основы брони) — бонусы суммируются. */
    public static void stackLayers(ItemStack out, ItemStack... from) {
        java.util.List<Layer> all = new java.util.ArrayList<>();
        for (ItemStack s : from) all.addAll(layers(s));
        if (all.isEmpty()) out.remove(ModDataComponents.TEMPER_LAYERS.get());
        else out.set(ModDataComponents.TEMPER_LAYERS.get(), java.util.List.copyOf(all));
    }

    /** Прибавка к прочности от слоёв: сумма бонусов пластин. */
    public static float layerBonus(ItemStack stack) {
        float sum = 0;
        for (Layer l : layers(stack)) sum += GRADE_BONUS[Math.max(0, Math.min(SURFACE, l.grade()))];
        return sum;
    }

    @Nullable
    public static Medium of(ItemStack stack) {
        return stack.get(ModDataComponents.TEMPERED.get());
    }

    public static boolean isTempered(ItemStack stack) {
        return of(stack) != null;
    }

    /** Ступень закалки детали или инструмента (0..5). */
    public static int grade(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.TEMPER_GRADE.get(), MASTER);
    }

    /**
     * Прибавка к прочности инструмента от закалённой детали (0, если не закалена): рабочая часть — по
     * {@link #GRADE_BONUS}, гарда, навершие меча и клин — по {@link #SMALL_BONUS}.
     */
    public static float bonus(ItemStack stack) {
        // сложенная пластина — сумма закалок её пластин
        if (stack.has(ModDataComponents.TEMPER_LAYERS.get())) return layerBonus(stack);
        if (!isTempered(stack)) return 0.0F;
        int g = Math.max(0, Math.min(SURFACE, grade(stack)));
        // нешлифованная деталь — по роли своей шлифованной (иначе нешлифованная гарда считалась бы рабочей частью)
        ItemStack polished = ToolParts.polishedView(stack);
        ToolParts.Role role = ToolParts.role(polished.isEmpty() ? stack : polished);
        boolean small = ToolParts.isMinor(role);
        return (small ? SMALL_BONUS : GRADE_BONUS)[g];
    }

    /**
     * Сколько закалка всех деталей даёт собранному инструменту: сумма бонусов деталей, что хранятся в нём (рабочая
     * часть, гарда, навершие, клин). Инструмент не с верстака сборки — по его собственной ступени.
     */
    public static float toolBonus(ItemStack tool) {
        var parts = tool.get(ModDataComponents.ASSEMBLY.get());
        if (parts == null || parts.stream().findAny().isEmpty()) return bonus(tool);
        float sum = 0;
        for (ItemStack p : parts.nonEmptyItems()) sum += bonus(p);
        return sum;
    }

    /** Шанс треснуть: по отжигу и жидкости, плюс перегрев. */
    public static float crackChance(int anneal, Medium medium, float temperature) {
        return crackChance(anneal, medium, temperature, Alloy.IRON);
    }

    /** То же для металла: окно закалки мифрила — 950–1050 °C, адамантия — 1350–1450 °C ({@link Alloy#quenchMax}). */
    public static float crackChance(int anneal, Medium medium, float temperature, Alloy alloy) {
        int a = Math.max(0, Math.min(Annealing.IDEAL, anneal));
        float chance = (medium.oily() ? CRACK_OIL : CRACK_WATER)[a];
        if (temperature > alloy.quenchMax()) {
            chance += OVERHEAT_CHANCE * (float) Math.ceil((temperature - alloy.quenchMax()) / OVERHEAT_STEP);
        }
        return Math.min(1.0F, chance);
    }

    /** Ступень, которую даст закалка после такого отжига. */
    public static int rollGrade(int anneal, RandomSource random) {
        int a = Math.max(0, Math.min(Annealing.IDEAL, anneal));
        if (a == Annealing.IDEAL && random.nextFloat() < GRANDMASTER_CHANCE) return GRANDMASTER;
        return a;
    }

    /** Помечает деталь закалённой; отжиг на ней больше не нужен. */
    public static ItemStack temper(ItemStack part, Medium medium, int grade) {
        part.set(ModDataComponents.TEMPERED.get(), medium);
        part.set(ModDataComponents.TEMPER_GRADE.get(), grade);
        part.remove(ModDataComponents.ANNEAL.get());
        part.remove(ModDataComponents.TEMPER_LAYERS.get()); // пластина закалена целиком, прежние слои не в счёт
        return part;
    }

    /** Закалена ли деталь хоть как-то (сама или слоями пластин). */
    public static boolean hasTemper(ItemStack stack) {
        return isTempered(stack) || stack.has(ModDataComponents.TEMPER_LAYERS.get());
    }

    /** Металл перегрет до начала разрушения — закалка (и слои закалки пластин) сходит. */
    public static boolean reset(ItemStack part) {
        if (!hasTemper(part)) return false;
        part.remove(ModDataComponents.TEMPERED.get());
        part.remove(ModDataComponents.TEMPER_GRADE.get());
        part.remove(ModDataComponents.TEMPER_LAYERS.get());
        return true;
    }

    /** Инструмент из закалённой детали: бонус её ступени к максимальной прочности и отметка о закалке. */
    public static void applyToTool(ItemStack tool, ItemStack part) {
        applyToTool(tool, part, bonus(part));
    }

    /** Отметка о закалке от детали и заданная прибавка к прочности (0 — прочность не трогать). */
    public static void applyToTool(ItemStack tool, ItemStack part, float durabilityBonus) {
        Medium medium = of(part);
        if (medium == null || isTempered(tool)) return;
        tool.set(ModDataComponents.TEMPERED.get(), medium);
        tool.set(ModDataComponents.TEMPER_GRADE.get(), grade(part));
        if (durabilityBonus > 0 && tool.isDamageableItem()) {
            tool.set(DataComponents.MAX_DAMAGE, Math.round(tool.getMaxDamage() * (1.0F + durabilityBonus)));
        }
    }
}
