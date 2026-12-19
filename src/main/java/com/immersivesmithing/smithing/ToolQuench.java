package com.immersivesmithing.smithing;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Что закалочная жидкость рабочей части даёт инструменту и оружию. Рукоять отвечает за хват (скорость, отбрасывание,
 * крит, износ, среда), закалка — за сам металл: оружию — эффект удара, инструменту — особенность добычи. Сила растёт
 * со ступенью закалки ({@link #scale}). Некоторые пары рукояти и закалки усиливают друг друга (резонанс).
 * События — в {@link com.immersivesmithing.event.QuenchToolEvents}.
 */
public final class ToolQuench {
    private ToolQuench() {}

    /** Мотыга: огненный отвар — шанс запечь урожай; тушь — шанс +1 к урожаю в темноте; ропа — шанс удвоить водоросли. */
    public static final float HOE_COOK = 0.5F, HOE_INK_BONUS = 0.25F, HOE_BRINE_DOUBLE = 0.5F;

    /** Множитель силы эффекта по ступени закалки (новичка … гроссмейстерская, поверхностная). */
    private static final float[] GRADE_SCALE = {0.6F, 0.8F, 1.0F, 1.2F, 1.4F, 1.8F, 0.4F};

    public static final float OIL_DURABILITY = 0.05F, SLIME_SAVE = 0.50F;
    public static final int FROST_SLOW_TICKS = 40, MAGMA_FIRE_TICKS = 60, GLOW_TICKS = 100, VENOM_TICKS = 60;
    public static final float MAGMA_SMELT = 0.5F, BRINE_DAMAGE = 2.0F, BRINE_MINING = 0.5F,
            BRINE_RESONANCE = 1.5F, MEAD_STEAL = 0.05F, MEAD_STEAL_MIN = 1.0F, MEAD_FOOD = 0.25F, VENOM_MINING = 0.25F, INK_DAMAGE = 0.25F, INK_MINING = 0.5F,
            VENOM_DAMAGE = 1.5F, CHORUS_PIERCE = 0.25F, CHORUS_PIERCE_MAX = 0.6F, GHAST_REPAIR_SECONDS = 30;
    public static final int GLOW_RADIUS = 16;
    /** Больше радиус подсветки руды не бывает: перебор блоков вокруг дорог. */
    public static final int GLOW_RADIUS_MAX = 32;
    /** Студень: больше этой доли ударов прочность не сберегает (иначе прочность уходит в бесконечность). */
    public static final float SLIME_SAVE_MAX = 0.9F;

    /** Медовуха на оружии: сколько здоровья вернёт удар — доля урона, но не меньше ½ ❤ (у мелких деталей — пропорционально силе). */
    public static float meadSteal(ItemStack tool, float s, float damage) {
        float r = meadResonance(tool) ? MEAD_RESONANCE : 1;
        return Math.max(MEAD_STEAL_MIN * Math.min(1, s) * r, damage * MEAD_STEAL * s * r);
    }

    /** Медовуха: шанс, что добытая руда даст единицу сытости. */
    public static float meadFoodChance(float s) {
        return Math.min(1, MEAD_FOOD * s);
    }

    /** Мотыга: шанс сытости со спелого урожая (резонанс с кожей — ×1,5). */
    public static float hoeFoodChance(ItemStack tool, float s) {
        return Math.min(1, MEAD_FOOD * s * (meadResonance(tool) ? MEAD_RESONANCE : 1));
    }

    /** Иней: в каком радиусе вокруг добытого блока застывает лава (с мастерской закалки — шире). */
    public static int frostRadius(float s) {
        return s >= 1.4F ? 2 : 1;
    }

    @Nullable
    public static Tempering.Medium medium(ItemStack tool) {
        // броня закаливается ради комплектов — у неё свои бонусы
        return tool.isDamageableItem() && !(tool.getItem() instanceof net.minecraft.world.item.ArmorItem) ? Tempering.of(tool) : null;
    }

    public static float scale(ItemStack tool) {
        int g = Tempering.grade(tool);
        return GRADE_SCALE[Math.max(0, Math.min(GRADE_SCALE.length - 1, g))];
    }

    /** Гарда, навершие меча и клин дают эффект своей жидкости с такой долей силы (от своей ступени закалки). */
    public static final float MINOR_SHARE = 0.25F;

    /**
     * Жидкости инструмента и сила каждой: рабочая часть — по ступени закалки инструмента ({@link #scale}), гарда,
     * навершие меча и клин — по {@link #MINOR_SHARE} своей ступени. Одна жидкость в нескольких деталях складывается.
     * Первой идёт жидкость рабочей части. Пусто — броня, не инструмент или ничего не закалено.
     */
    public static java.util.Map<Tempering.Medium, Float> media(ItemStack tool) {
        java.util.Map<Tempering.Medium, Float> out = new java.util.LinkedHashMap<>();
        if (!tool.isDamageableItem() || tool.getItem() instanceof net.minecraft.world.item.ArmorItem) return out;
        Tempering.Medium head = Tempering.of(tool);
        if (head != null) out.put(head, scale(tool));
        var assembly = tool.get(com.immersivesmithing.registry.ModDataComponents.ASSEMBLY.get());
        if (assembly != null) {
            for (ItemStack p : assembly.nonEmptyItems()) {
                Tempering.Medium m = minorMedium(p);
                if (m != null) out.merge(m, MINOR_SHARE * scaleOf(p), Float::sum);
            }
        }
        return out;
    }

    /** Жидкость гарды, навершия меча или клина; null — другая деталь или не закалена. */
    @Nullable
    private static Tempering.Medium minorMedium(ItemStack part) {
        ToolParts.Role role = ToolParts.role(part);
        return role != null && ToolParts.isMinor(role) ? Tempering.of(part) : null;
    }

    /** Сила жидкости на инструменте (0 — её нет ни в одной детали). */
    public static float strength(ItemStack tool, Tempering.Medium m) {
        return media(tool).getOrDefault(m, 0.0F);
    }

    public static boolean has(ItemStack tool, Tempering.Medium m) {
        return strength(tool, m) > 0;
    }

    /** Закалена ли в этой жидкости рабочая часть (а не только гарда, навершие или клин). */
    public static boolean onHead(ItemStack tool, Tempering.Medium m) {
        return medium(tool) == m;
    }

    /**
     * Срабатывает ли особенность «да/нет» (хорус — добыча в инвентарь): с рабочей частью — всегда, только от
     * мелких деталей — с шансом, равным их силе.
     */
    public static boolean fires(ItemStack tool, Tempering.Medium m, net.minecraft.util.RandomSource random) {
        if (onHead(tool, m)) return true;
        float s = strength(tool, m);
        return s > 0 && random.nextFloat() < s;
    }

    /** Бьёт ли этим как оружием: меч (с рукоятью) или топор. */
    public static boolean isWeapon(ItemStack tool) {
        return Handles.gripped(tool) || tool.getItem() instanceof SwordItem || tool.getItem() instanceof AxeItem;
    }

    /** Копают ли этим (всё, кроме меча). */
    public static boolean isDigger(ItemStack tool) {
        return !Handles.gripped(tool) && !(tool.getItem() instanceof SwordItem);
    }

    /** Мотыга: у неё вместо особенностей добычи — фермерские ({@link com.immersivesmithing.event.HoeQuenchEvents}). */
    public static boolean isHoe(ItemStack tool) {
        return tool.getItem() instanceof net.minecraft.world.item.HoeItem
                || tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.HOE_TILL);
    }

    /** Лопата: огненный отвар, медовуха, опалесцирующая тушь и паучий яд у неё свои ({@link com.immersivesmithing.event.ShovelQuenchEvents}). */
    public static boolean isShovel(ItemStack tool) {
        return !isHoe(tool) && (tool.getItem() instanceof net.minecraft.world.item.ShovelItem
                || tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHOVEL_FLATTEN));
    }

    /** Лопата: шанс переплавить выкопанное; шанс корнеплода из земли. */
    public static final float SHOVEL_SMELT = 0.5F, SHOVEL_ROOT = 0.1F;
    /** Свет тропинки, проложенной лопатой с опалесцирующей тушью. */
    public static final int GLOW_PATH_LIGHT = 9;

    public static float shovelSmeltChance(ItemStack tool) {
        return Math.min(1, SHOVEL_SMELT * strength(tool, Tempering.Medium.MAGMA) * (magmaResonance(tool) ? 2 : 1));
    }

    public static float shovelRootChance(ItemStack tool) {
        return Math.min(1, SHOVEL_ROOT * strength(tool, Tempering.Medium.MEAD));
    }

    /**
     * Топор как инструмент: у огненного отвара, медовухи, опалесцирующей туши, паучьего яда и инея свои, лесные эффекты
     * ({@link com.immersivesmithing.event.AxeQuenchEvents}). Удар — как у меча.
     */
    public static boolean isAxe(ItemStack tool) {
        return !isHoe(tool) && !isShovel(tool) && !Handles.gripped(tool)
                && (tool.getItem() instanceof AxeItem || tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.AXE_DIG));
    }

    /** Топор: отвар — бревно в древесный уголь; медовуха — яблоко; тушь — бревно вдвое. */
    public static final float AXE_CHARCOAL = 0.5F, AXE_APPLE = 0.1F, AXE_STAR = 0.1F;
    /** Опалесцирующая тушь: сколько брёвен валится разом при силе ×1, и больше этого не бывает. */
    public static final int AXE_FELL = 32, AXE_FELL_MAX = 64;
    /** Опалесцирующая тушь: опыта за бревно, срубленное ночью (при силе ×1). */
    public static final float AXE_NIGHT_XP = 1.0F;

    public static float axeCharcoalChance(ItemStack tool) {
        return Math.min(1, AXE_CHARCOAL * strength(tool, Tempering.Medium.MAGMA) * (magmaResonance(tool) ? 2 : 1));
    }

    public static float axeAppleChance(ItemStack tool) {
        return Math.min(1, AXE_APPLE * strength(tool, Tempering.Medium.MEAD) * (meadResonance(tool) ? MEAD_RESONANCE : 1));
    }

    public static float axeStarChance(ItemStack tool) {
        return Math.min(1, AXE_STAR * strength(tool, Tempering.Medium.GLOW_INK) * (glowResonance(tool) ? GLOW_RESONANCE : 1));
    }

    public static float axeNightXp(ItemStack tool) {
        return AXE_NIGHT_XP * strength(tool, Tempering.Medium.GLOW_INK) * (glowResonance(tool) ? GLOW_RESONANCE : 1);
    }

    /** Сколько брёвен дерева валится разом (с одним срубленным). */
    public static int axeFellLimit(ItemStack tool) {
        return Math.max(1, Math.min(AXE_FELL_MAX, Math.round(AXE_FELL * strength(tool, Tempering.Medium.GLOW_INK))));
    }

    /** Иней: сколько блоков вперёд мотыга вспахивает вслед за кликнутым. */
    public static int frostStrip(float s) {
        return s >= 1.4F ? 3 : s >= 0.6F ? 2 : 1;
    }

    /** Огненный отвар: шанс запечь собранный урожай (ифритовый стержень — вдвое). */
    public static float hoeCookChance(ItemStack tool) {
        return Math.min(1, HOE_COOK * strength(tool, Tempering.Medium.MAGMA) * (magmaResonance(tool) ? 2 : 1));
    }

    /** Тушь: шанс +1 к спелому урожаю ночью и в темноте (кроличья обмотка — в 1,5 раза). */
    public static float hoeInkChance(ItemStack tool) {
        return Math.min(1, HOE_INK_BONUS * strength(tool, Tempering.Medium.INK) * (inkResonance(tool) ? 1.5F : 1));
    }

    /** Морская ропа: шанс удвоить водоросли, морские огурцы и кораллы. */
    public static float hoeBrineChance(ItemStack tool) {
        return Math.min(1, HOE_BRINE_DOUBLE * strength(tool, Tempering.Medium.SEA_BRINE) * (brineResonance(tool) ? BRINE_RESONANCE : 1));
    }

    /** Множитель прочности от жидкости закалки рабочей части (масло; студень — часть ударов не тратит прочность). */
    public static float durability(ItemStack head) {
        return durability(head, 1);
    }

    /** То же для детали с долей силы share (гарда, навершие меча, клин — {@link #MINOR_SHARE}). */
    public static float durability(ItemStack part, float share) {
        Tempering.Medium m = Tempering.of(part);
        if (m == Tempering.Medium.OIL) return 1 + OIL_DURABILITY * share;
        if (m == Tempering.Medium.SLIME) return 1 / (1 - Math.min(SLIME_SAVE_MAX, SLIME_SAVE * scaleOf(part) * share));
        return 1;
    }

    private static float scaleOf(ItemStack part) {
        int g = Tempering.grade(part);
        return GRADE_SCALE[Math.max(0, Math.min(GRADE_SCALE.length - 1, g))];
    }

    // ---------- Резонансы рукояти и закалки ----------

    public static boolean brineResonance(ItemStack tool) {
        return has(tool, Tempering.Medium.SEA_BRINE)
                && (Handles.has(tool, Handles.Rod.PRISMARINE) || Handles.has(tool, Handles.Wrap.KELP));
    }

    public static boolean magmaResonance(ItemStack tool) {
        return has(tool, Tempering.Medium.MAGMA) && Handles.has(tool, Handles.Rod.BLAZE);
    }

    public static boolean chorusResonance(ItemStack tool) {
        return has(tool, Tempering.Medium.CHORUS) && Handles.has(tool, Handles.Rod.BREEZE);
    }

    public static boolean slimeResonance(ItemStack tool) {
        return has(tool, Tempering.Medium.SLIME) && Handles.has(tool, Handles.Wrap.SCUTE);
    }

    /** Паучий яд + обмотка из нити (тетива): яд вдвое дольше. */
    public static boolean venomResonance(ItemStack tool) {
        return has(tool, Tempering.Medium.SPIDER_VENOM) && Handles.has(tool, Handles.Wrap.STRING);
    }

    /** Опалесцирующая тушь + мембрана фантома: подсветка (цели и руды) вдвое дольше и шире. */
    public static boolean glowResonance(ItemStack tool) {
        return has(tool, Tempering.Medium.GLOW_INK) && Handles.has(tool, Handles.Wrap.PHANTOM);
    }

    /** Медовуха + кожаная обмотка: убийство лечит в 1,5 раза больше. */
    public static boolean meadResonance(ItemStack tool) {
        return has(tool, Tempering.Medium.MEAD) && Handles.has(tool, Handles.Wrap.LEATHER);
    }

    /** Множители резонансов катализаторов. */
    public static final float VENOM_RESONANCE = 2.0F, GLOW_RESONANCE = 2.0F, MEAD_RESONANCE = 1.5F;
    /** Тушь + кролик: в темноте копает ещё в 1,5 раза быстрее; хорус + вихрь: опыта с добычи +25 %. */
    public static final float INK_RESONANCE = 1.5F, CHORUS_XP_RESONANCE = 0.25F;
    /** Медовуха + кожа на кирке: руда даёт ещё и насыщение (модификатор FoodData.eat). */
    public static final float MEAD_ORE_SATURATION = 1.0F;
    /** Медовуха + кожа на топоре: яблоко в 1,5 раза чаще, и с этим шансом оно золотое. */
    public static final float AXE_GOLDEN_APPLE = 0.01F;
    /** Студень + щиток: оружию и инструменту ещё +0,5 блока дальности, мотыге — сбережение прочности ×1,5. */
    public static final float SLIME_REACH = 0.5F, SLIME_RESONANCE = 1.5F;
    /** Опалесцирующая тушь + фантом у лопаты: скорость на тропинке (доля). */
    public static final float GLOW_PATH_SPEED = 0.20F;
    /** Паучий яд + нить у мотыги: шанс лишней стадии роста на чистой грядке (≈ +25 % скорости роста). */
    public static final float HOE_CLEAN_GROWTH = 0.25F;

    public static boolean inkResonance(ItemStack tool) {
        return has(tool, Tempering.Medium.INK) && Handles.has(tool, Handles.Wrap.RABBIT);
    }

    /** Радиус, в котором добытая руда подсвечивает такую же (опалесцирующая тушь). */
    public static int glowRadius(ItemStack tool) {
        return Math.max(2, Math.min(GLOW_RADIUS_MAX, Math.round(GLOW_RADIUS * strength(tool, Tempering.Medium.GLOW_INK) * (glowResonance(tool) ? GLOW_RESONANCE : 1))));
    }

    /** Доля брони цели, которую пробивает клинок, закалённый в хорусе. */
    public static float pierce(ItemStack tool) {
        float p = CHORUS_PIERCE * strength(tool, Tempering.Medium.CHORUS) * (chorusResonance(tool) ? 2 : 1);
        return Math.min(CHORUS_PIERCE_MAX, p);
    }

    // ---------- Подсказка ----------

    private static String pct(float f) {
        return Integer.toString(Math.round(f * 100));
    }

    private static String num(float f) {
        return f == Math.round(f) ? Integer.toString(Math.round(f)) : String.format(java.util.Locale.ROOT, "%.1f", f);
    }

    private static String sec(int ticks, float k) {
        return num(Math.round(ticks * k / 10.0F) / 2.0F);
    }

    /** Строки подсказки: что даёт закалка этому инструменту (с учётом ступени и резонансов). */
    public static List<Component> describe(ItemStack tool) {
        List<Component> out = new ArrayList<>();
        if (tool.get(com.immersivesmithing.registry.ModDataComponents.ASSEMBLY.get()) == null) return out;
        boolean minorHeader = false;
        for (var e : media(tool).entrySet()) {
            // жидкости только гарды, навершия меча или клина — под своим заголовком (¼ силы)
            if (!onHead(tool, e.getKey()) && !minorHeader) {
                out.add(Component.translatable("tooltip.immersivesmithing.quench_minor").withColor(0xA0A0A0));
                minorHeader = true;
            }
            describe(tool, e.getKey(), e.getValue(), out);
        }
        return out;
    }

    /** Строки одной жидкости с силой s. */
    private static void describe(ItemStack tool, Tempering.Medium m, float s, List<Component> out) {
        boolean weapon = isWeapon(tool), digger = isDigger(tool);
        String name = m.getSerializedName();
        if (isShovel(tool) && !weapon) {
            Object[] h = switch (m) {
                case MAGMA -> new Object[]{pct(shovelSmeltChance(tool))};
                case MEAD -> new Object[]{pct(shovelRootChance(tool))};
                case GLOW_INK, SPIDER_VENOM -> new Object[]{};
                default -> null;
            };
            if (h != null) {
                out.add(Component.translatable("tooltip.immersivesmithing.quench_shovel." + name, h).withColor(0x8FC3E8));
                if ((m == Tempering.Medium.MAGMA || m == Tempering.Medium.GLOW_INK || m == Tempering.Medium.SPIDER_VENOM
                        || m == Tempering.Medium.MEAD) && resonant(tool, m)) {
                    out.add(Component.translatable("tooltip.immersivesmithing.resonance_shovel." + name).withColor(0xE0B0FF));
                }
                return;
            }
        }
        if (isHoe(tool) && !weapon) {
            Object[] h = switch (m) {
                case WATER, SPIDER_VENOM, CHORUS -> new Object[]{};
                case FROST -> new Object[]{frostStrip(s)};
                case MAGMA -> new Object[]{pct(hoeCookChance(tool))};
                case SEA_BRINE -> new Object[]{pct(hoeBrineChance(tool))};
                case SLIME -> new Object[]{pct(Math.min(SLIME_SAVE_MAX, SLIME_SAVE * s * (slimeResonance(tool) ? SLIME_RESONANCE : 1)))};
                case MEAD -> new Object[]{pct(hoeFoodChance(tool, s))};
                case INK -> new Object[]{pct(hoeInkChance(tool))};
                case GLOW_INK -> new Object[]{Integer.toString(glowRadius(tool))};
                default -> null;
            };
            if (h != null) {
                out.add(Component.translatable("tooltip.immersivesmithing.quench_hoe." + name, h).withColor(0x8FC3E8));
                // у мотыги резонируют только те пары, что усиливают её эффект
                boolean hoeRes = m == Tempering.Medium.MAGMA || m == Tempering.Medium.INK || m == Tempering.Medium.SEA_BRINE
                        || m == Tempering.Medium.GLOW_INK || m == Tempering.Medium.SLIME || m == Tempering.Medium.MEAD
                        || m == Tempering.Medium.CHORUS || m == Tempering.Medium.SPIDER_VENOM;
                if (hoeRes && resonant(tool, m)) out.add(Component.translatable("tooltip.immersivesmithing.resonance_hoe." + name).withColor(0xE0B0FF));
                return;
            }
        }
        // топор: удар — как у меча, а в рубке у пяти жидкостей свои, лесные эффекты
        boolean axeOwn = isAxe(tool) && digger;
        Object[] axeArgs = !axeOwn ? null : switch (m) {
            case MAGMA -> new Object[]{pct(axeCharcoalChance(tool))};
            case MEAD -> new Object[]{pct(axeAppleChance(tool))};
            case GLOW_INK -> new Object[]{Integer.toString(axeFellLimit(tool)), pct(axeStarChance(tool))};
            case SPIDER_VENOM, FROST -> new Object[]{};
            default -> null;
        };
        Object[] wArgs = null, tArgs = null;
        switch (m) {
            case FROST -> {
                wArgs = new Object[]{sec(FROST_SLOW_TICKS, s)};
                tArgs = new Object[]{frostRadius(s)};
            }
            case MAGMA -> {
                wArgs = new Object[]{sec(MAGMA_FIRE_TICKS, s * (magmaResonance(tool) ? 2 : 1))};
                tArgs = new Object[]{pct(Math.min(1, MAGMA_SMELT * s))};
            }
            case SEA_BRINE -> {
                float r = brineResonance(tool) ? BRINE_RESONANCE : 1;
                wArgs = new Object[]{num(Math.round(BRINE_DAMAGE * s * r * 2) / 2.0F)};
                tArgs = new Object[]{pct(BRINE_MINING * s * r)};
            }
            case SLIME -> {
                wArgs = new Object[]{pct(Math.min(SLIME_SAVE_MAX, SLIME_SAVE * s))};
                tArgs = wArgs;
            }
            case MEAD -> {
                wArgs = new Object[]{pct(MEAD_STEAL * s * (meadResonance(tool) ? MEAD_RESONANCE : 1)),
                        num(Math.round(MEAD_STEAL_MIN * Math.min(1, s) * (meadResonance(tool) ? MEAD_RESONANCE : 1) * 2) / 4.0F)};
                tArgs = new Object[]{pct(meadFoodChance(s))};
            }
            case INK -> {
                wArgs = new Object[]{pct(INK_DAMAGE * s)};
                tArgs = new Object[]{pct(INK_MINING * s)};
            }
            case GLOW_INK -> {
                float r = glowResonance(tool) ? GLOW_RESONANCE : 1;
                wArgs = new Object[]{sec(GLOW_TICKS, s * r)};
                tArgs = new Object[]{Integer.toString(glowRadius(tool))};
            }
            case SPIDER_VENOM -> {
                wArgs = new Object[]{sec(VENOM_TICKS, s * (venomResonance(tool) ? VENOM_RESONANCE : 1)),
                        num(Math.round(VENOM_DAMAGE * s * 2) / 2.0F)};
                tArgs = new Object[]{pct(VENOM_MINING * s)};
            }
            case CHORUS -> {
                wArgs = new Object[]{pct(pierce(tool))};
                tArgs = new Object[]{};
            }
            case GHAST_TEAR -> {
                wArgs = new Object[]{num(Math.round(GHAST_REPAIR_SECONDS / s))};
                tArgs = wArgs;
            }
            case OIL -> {
                wArgs = new Object[]{pct(OIL_DURABILITY * (onHead(tool, m) ? 1 : MINOR_SHARE))};
                tArgs = wArgs;
            }
            default -> {}
        }
        if (m == Tempering.Medium.GHAST_TEAR || m == Tempering.Medium.OIL || m == Tempering.Medium.SLIME) {
            out.add(Component.translatable("tooltip.immersivesmithing.quench_any." + name, wArgs).withColor(0x8FC3E8));
        } else {
            if (weapon && wArgs != null) out.add(Component.translatable("tooltip.immersivesmithing.quench_weapon." + name, wArgs).withColor(0x8FC3E8));
            if (axeArgs != null) out.add(Component.translatable("tooltip.immersivesmithing.quench_axe." + name, axeArgs).withColor(0x8FC3E8));
            else if (digger && tArgs != null) out.add(Component.translatable("tooltip.immersivesmithing.quench_tool." + name, tArgs).withColor(0x8FC3E8));
        }
        if (resonant(tool, m)) for (String key : resonanceKeys(tool, m, weapon, digger, axeArgs != null)) {
            out.add(Component.translatable("tooltip.immersivesmithing." + key).withColor(0xE0B0FF));
        }
    }

    /**
     * Строки резонанса: у оружия — боевая, у инструмента — своя (у топора, который и рубит, и бьёт, — обе).
     * axeOwn — у топора на эту жидкость свой, лесной эффект.
     */
    private static List<String> resonanceKeys(ItemStack tool, Tempering.Medium m, boolean weapon, boolean digger, boolean axeOwn) {
        String name = m.getSerializedName();
        List<String> keys = new ArrayList<>();
        boolean axe = isAxe(tool), pick = digger && !axe && !isShovel(tool);
        switch (m) {
            case MAGMA -> {
                // у топора общий резонанс ифрита говорит про руду — ему только про поджог и уголь
                keys.add(axeOwn ? "resonance_weapon.magma" : "resonance.magma");
                if (axeOwn) keys.add("resonance_axe.magma");
            }
            case GLOW_INK -> {
                keys.add("resonance.glow_ink");
                if (axeOwn) keys.add("resonance_axe.glow_ink");
            }
            case CHORUS, INK -> {
                if (weapon) keys.add("resonance." + name);
                if (digger) keys.add("resonance_tool." + name);
            }
            case SPIDER_VENOM -> {
                if (weapon) keys.add("resonance.spider_venom");
                if (pick) keys.add("resonance_tool.spider_venom");
            }
            case MEAD -> {
                if (weapon) keys.add("resonance.mead");
                if (pick) keys.add("resonance_tool.mead");
                if (axeOwn) keys.add("resonance_axe.mead");
            }
            default -> keys.add("resonance." + name);
        }
        return keys;
    }

    /** Резонирует ли рукоять с этой жидкостью инструмента. */
    private static boolean resonant(ItemStack tool, Tempering.Medium m) {
        return switch (m) {
            case SEA_BRINE -> brineResonance(tool);
            case MAGMA -> magmaResonance(tool);
            case CHORUS -> chorusResonance(tool);
            case SLIME -> slimeResonance(tool);
            case INK -> inkResonance(tool);
            case SPIDER_VENOM -> venomResonance(tool);
            case GLOW_INK -> glowResonance(tool);
            case MEAD -> meadResonance(tool);
            default -> false;
        };
    }
}
