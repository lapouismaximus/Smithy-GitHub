package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Alloy;
import com.immersivesmithing.smithing.Annealing;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolParts;
import com.mojang.datafixers.util.Either;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Шкала температуры вместо цифр: рамка в золоте, внутри — градиент каления этого металла (у мифрила и адамантия
 * растянут до их белого каления), заполнен до текущей температуры, ползунок — где она сейчас. Над шкалой —
 * отметки: зона ковки (зелёная), окно отжига (янтарное, середина ярче), окно закалки (голубое), предел
 * горна, нужная температура плавки. Справа — название каления. Цифр нет.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class HeatBar {
    private HeatBar() {}

    /** Ширина градиента и высота шкалы (без рамки), пиксели. */
    public static final int W = 72, H = 3;
    /** Рамка (контур + золото), отметки над шкалой и под ней (по 1 + зазор), «пиксель» градиента. */
    private static final int FRAME = 2, MARK_H = 1, CELL = 4, HEIGHT = MARK_H + 1 + H + FRAME * 2 + 1 + MARK_H;

    private static final int GOLD = 0xFFC89A48, GOLD_DARK = 0xFF6A4A1C, OUTLINE = 0xFF1C1206, INSIDE = 0xFF140C06;
    public static final int FORGE = 0xFF4FBF4F, FORGE_BEST = 0xFF8CFF6A, ANNEAL = 0xFFE09A38, ANNEAL_BEST = 0xFFFFE070,
            QUENCH = 0xFF5FB4FF, CAP = 0xFFE8E8E8, TARGET = 0xFFFFF0B0;

    /** Отметка на шкале: от и до (одинаковые — риска), цвет; below — под шкалой (окно закалки), иначе над ней. */
    public record Mark(float from, float to, int color, boolean below) {
        public Mark(float from, float to, int color) {
            this(from, to, color, false);
        }
    }

    /**
     * Что рисовать: температура, верх шкалы, масштаб цвета (цвет каления берётся у температуры
     * AMBIENT + (T − AMBIENT) × scale), отметки и подпись справа (null — без неё).
     */
    public record Spec(float t, float top, float scale, List<Mark> marks, @Nullable Component label,
                       float focusFrom, float focusTo) implements TooltipComponent {
        public Spec(float t, float top, float scale, List<Mark> marks, @Nullable Component label) {
            this(t, top, scale, marks, label, 0, 0);
        }

        boolean focused() {
            return focusTo > focusFrom;
        }

        /** Температура → доля ширины: участок focus растянут на {@link #FOCUS_SHARE}, остальное — сжато. */
        float frac(float temp) {
            float a = Heat.AMBIENT;
            temp = Mth.clamp(temp, a, top);
            if (!focused()) return (temp - a) / (top - a);
            float rest = (top - a) - (focusTo - focusFrom);
            float left = (1 - FOCUS_SHARE) * (focusFrom - a) / rest;   // доля под всё, что холоднее фокуса
            if (temp <= focusFrom) return left * (temp - a) / Math.max(1, focusFrom - a);
            if (temp <= focusTo) return left + FOCUS_SHARE * (temp - focusFrom) / (focusTo - focusFrom);
            return left + FOCUS_SHARE + (1 - left - FOCUS_SHARE) * (temp - focusTo) / Math.max(1, top - focusTo);
        }

        /** Доля ширины → температура (обратное к {@link #frac}). */
        float tempAt(float f) {
            float a = Heat.AMBIENT;
            if (!focused()) return a + (top - a) * f;
            float rest = (top - a) - (focusTo - focusFrom);
            float left = (1 - FOCUS_SHARE) * (focusFrom - a) / rest;
            if (f <= left) return a + (focusFrom - a) * f / Math.max(1e-4F, left);
            if (f <= left + FOCUS_SHARE) return focusFrom + (focusTo - focusFrom) * (f - left) / FOCUS_SHARE;
            return focusTo + (top - focusTo) * (f - left - FOCUS_SHARE) / Math.max(1e-4F, 1 - left - FOCUS_SHARE);
        }
    }

    /** Какую долю ширины занимает растянутый участок вокруг окон отжига и закалки. */
    public static final float FOCUS_SHARE = 0.5F;
    /** Запас вокруг окон отжига и закалки на растянутом участке, °C. */
    private static final float FOCUS_PAD = 60;

    // ---------- Шкалы ----------

    /**
     * Шкала металла: верх — его белое каление. Если есть окна отжига или закалки — шкала растянута вокруг них
     * (на половину ширины), остальное сжато: окна в сотню градусов видно как следует.
     */
    public static Spec metal(Alloy alloy, float t, List<Mark> marks) {
        float scale = alloy.visualScale();
        float top = Heat.AMBIENT + (Heat.MAX - Heat.AMBIENT) / scale;
        float from = Float.MAX_VALUE, to = -Float.MAX_VALUE;
        for (Mark m : marks) {
            if (m.below() || m.color() == ANNEAL || m.color() == ANNEAL_BEST) {
                from = Math.min(from, m.from());
                to = Math.max(to, m.to());
            }
        }
        Component label = Heat.stage(Heat.AMBIENT + (t - Heat.AMBIENT) * scale);
        if (to < from) return new Spec(t, top, scale, marks, label);
        return new Spec(t, top, scale, marks, label, Math.max(Heat.AMBIENT + 1, from - FOCUS_PAD), Math.min(top - 1, to + FOCUS_PAD));
    }

    /** Шкала печи и тигля: до 2600 °C (ифритовый уголь с мехами). */
    public static Spec furnace(float t, List<Mark> marks) {
        float top = 2600.0F;
        float scale = (Heat.MAX - Heat.AMBIENT) / (top - Heat.AMBIENT);
        return new Spec(t, top, scale, marks, Heat.stage(Heat.AMBIENT + (t - Heat.AMBIENT) * scale));
    }

    /** Шкала предмета: металл — по своему металлу с отметками (ковка, отжиг, закалка); тигель — как печь. */
    public static Spec item(ItemStack stack, float t) {
        if (com.immersivesmithing.smithing.Crucible.is(stack)) return furnace(t, List.of());
        Alloy metal = Alloy.of(stack);
        return metal(metal, t, marks(stack, metal));
    }

    /** Отметки для предмета. */
    public static List<Mark> marks(ItemStack stack, Alloy metal) {
        List<Mark> out = new ArrayList<>();
        if (forgeable(stack)) {
            out.add(new Mark(metal.forgeMin(), Heat.MAX + metal.workShift, FORGE));
            out.add(new Mark(metal.forgeBest() - 50, metal.forgeBest() + 50, FORGE_BEST));
        }
        if (temperable(stack) && !Tempering.isTempered(stack)) {
            if (Annealing.of(stack) < 0) {
                float a = metal.annealBest();
                out.add(new Mark(a - Annealing.STEP * 5, a + Annealing.STEP * 5, ANNEAL));
                out.add(new Mark(a - Annealing.STEP, a + Annealing.STEP, ANNEAL_BEST));
            }
            out.add(new Mark(metal.quenchMin(), metal.quenchMax(), QUENCH, true));
        }
        return out;
    }

    /** Только зона ковки металла. */
    public static List<Mark> forgeMarks(Alloy metal) {
        return List.of(new Mark(metal.forgeMin(), Heat.MAX + metal.workShift, FORGE),
                new Mark(metal.forgeBest() - 50, metal.forgeBest() + 50, FORGE_BEST));
    }

    /** Список отметок с добавленной (например, предел горна). */
    public static List<Mark> with(List<Mark> marks, Mark extra) {
        List<Mark> out = new ArrayList<>(marks);
        out.add(extra);
        return out;
    }

    private static boolean forgeable(ItemStack stack) {
        return stack.is(ModTags.ANVIL_WORKABLE) || stack.is(ModItems.WORKPIECE.get()) || com.immersivesmithing.smithing.Blanks.isBlank(stack);
    }

    private static boolean temperable(ItemStack stack) {
        return ToolParts.canTemper(stack);
    }

    /** Строки под шкалой: можно ли ковать, готова ли деталь к отжигу и к закалке. */
    public static List<Component> status(ItemStack stack, float t) {
        List<Component> out = new ArrayList<>();
        if (com.immersivesmithing.smithing.Crucible.is(stack)) return out;
        Alloy metal = Alloy.of(stack);
        if (forgeable(stack)) {
            if (t >= metal.forgeBest() - 50 && t <= metal.forgeBest() + 50) {
                out.add(Component.translatable("heatbar.immersivesmithing.forge_best").withColor(FORGE_BEST));
            } else if (t >= metal.forgeMin()) {
                out.add(Component.translatable("heatbar.immersivesmithing.forge").withColor(FORGE));
            } else {
                out.add(Component.translatable("heatbar.immersivesmithing.forge_cold").withStyle(ChatFormatting.GRAY));
            }
        }
        if (temperable(stack)) {
            if (Tempering.isTempered(stack)) {
                out.add(Component.translatable("hud.immersivesmithing.forge.tempered").withColor(0xFF8FC3E8));
                return out;
            }
            int anneal = Annealing.of(stack);
            if (anneal >= 0) {
                out.add(Component.translatable("hud.immersivesmithing.anneal." + Annealing.NAMES[anneal]).withColor(0xFFE8C08F));
            } else {
                int grade = Annealing.grade(t, metal);
                out.add(grade >= 0
                        ? Component.translatable("heatbar.immersivesmithing.anneal_ready",
                        Component.translatable("hud.immersivesmithing.anneal." + Annealing.NAMES[grade])).withColor(ANNEAL)
                        : Component.translatable(t > metal.annealBest() ? "heatbar.immersivesmithing.anneal_hot"
                        : "heatbar.immersivesmithing.anneal_cold").withStyle(ChatFormatting.GRAY));
            }
            if (t > metal.quenchMax()) {
                out.add(Component.translatable("hud.immersivesmithing.forge.quench_hot").withStyle(ChatFormatting.GOLD));
            } else if (t >= metal.quenchMin()) {
                out.add(Component.translatable("hud.immersivesmithing.forge.quench_ready").withColor(QUENCH));
            } else {
                out.add(Component.translatable("hud.immersivesmithing.forge.quench_surface").withStyle(ChatFormatting.GRAY));
            }
        }
        return out;
    }

    // ---------- Рисование ----------

    public static int width(Spec spec, Font font) {
        int w = W + FRAME * 2;
        if (spec.label() != null) w += 3 + font.width(spec.label()) + 1;
        return w;
    }

    public static int height() {
        return HEIGHT + 1;
    }

    private static int xOf(Spec s, float temp) {
        return Math.round(Mth.clamp(s.frac(temp), 0, 1) * (W - 1));
    }

    private static int color(Spec s, float temp, float brightness) {
        float[] c = Heat.glowColor(Heat.AMBIENT + (temp - Heat.AMBIENT) * s.scale());
        int r = Math.round(Mth.clamp(c[0] * brightness, 0, 1) * 255), g = Math.round(Mth.clamp(c[1] * brightness, 0, 1) * 255),
                b = Math.round(Mth.clamp(c[2] * brightness, 0, 1) * 255);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Прямоугольник со скруглёнными (срезанными на пиксель) углами. */
    private static void round(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        g.fill(x0 + 1, y0, x1 - 1, y1, color);
        g.fill(x0, y0 + 1, x0 + 1, y1 - 1, color);
        g.fill(x1 - 1, y0 + 1, x1, y1 - 1, color);
    }

    /** Нарисовать шкалу; (x, y) — левый верхний угол (вместе с отметками сверху). */
    public static void draw(GuiGraphics g, Font font, int x, int y, Spec s) {
        int bx = x, by = y + MARK_H + 1;               // рамка
        int ix = bx + FRAME, iy = by + FRAME;          // градиент
        int bw = W + FRAME * 2, bh = H + FRAME * 2;
        // рамка со скруглёнными углами: тёмный контур, золото, тёмная подложка
        round(g, bx, by, bx + bw, by + bh, OUTLINE);
        round(g, bx + 1, by + 1, bx + bw - 1, by + bh - 1, GOLD);
        g.fill(ix, iy, ix + W, iy + H, INSIDE);
        // градиент крупными «пикселями» по CELL: заполнено до текущей температуры, дальше — тускло
        int cur = xOf(s, s.t());
        boolean hot = s.t() > Heat.AMBIENT + 5;
        for (int i = 0; i < W; i++) {
            int cell = i / CELL;
            float temp = s.tempAt((cell * CELL + CELL / 2.0F) / W);
            boolean filled = hot && i <= cur;
            g.fill(ix + i, iy, ix + i + 1, iy + H, color(s, temp, filled ? 1.0F : 0.3F));
            if (filled) g.fill(ix + i, iy, ix + i + 1, iy + 1, color(s, temp, 1.35F));   // блик сверху
        }
        // растянутый участок: по краям — тёмные риски внизу шкалы, чтобы было видно, где масштаб меняется
        if (s.focused()) {
            for (float edge : new float[]{s.focusFrom(), s.focusTo()}) {
                int ex = ix + xOf(s, edge);
                g.fill(ex, iy + H - 1, ex + 1, iy + H, 0xA0000000);
            }
        }
        // отметки: над шкалой (ковка, отжиг, риски) и под ней (закалка); зоны — полоской с «ушками», риски — столбиком
        int bottom = by + H + FRAME * 2;               // первая строка под рамкой
        int below = bottom + 1;
        for (Mark m : s.marks()) {
            int x0 = ix + xOf(s, m.from()), x1 = ix + xOf(s, m.to());
            if (x1 <= x0) {
                if (m.below()) g.fill(x0, iy, x0 + 1, below + MARK_H, m.color());
                else g.fill(x0, y, x0 + 1, iy + H, m.color());
            } else if (m.below()) {
                g.fill(x0, below, x1 + 1, below + MARK_H, m.color());
                g.fill(x0, bottom - 1, x0 + 1, below, m.color());
                g.fill(x1, bottom - 1, x1 + 1, below, m.color());
            } else {
                g.fill(x0, y, x1 + 1, y + MARK_H, m.color());
                g.fill(x0, y, x0 + 1, by + 1, m.color());
                g.fill(x1, y, x1 + 1, by + 1, m.color());
            }
        }
        // ползунок: светлая риска сквозь шкалу и «язычки» за рамкой
        int sx = ix + cur;
        g.fill(sx, by - 1, sx + 1, by + H + FRAME * 2 + 1, 0xFFFFFFFF);
        g.fill(sx - 1, by + H + FRAME * 2, sx + 2, by + H + FRAME * 2 + 1, 0xFFFFFFFF);
        g.fill(sx - 1, by - 1, sx + 2, by, 0xFFFFFFFF);
        // подпись справа — просто текст рядом со шкалой, цветом каления
        if (s.label() != null) {
            g.drawString(font, s.label(), bx + bw + 3, y + 2, color(s, Math.max(s.t(), 500), 1.15F), true);
        }
    }

    // ---------- Шкала строкой в табличках (DirtyHint) ----------

    /** Строка-заглушка для табличек: вместо текста на её месте рисуется шкала. */
    private static final Map<Component, Spec> LINES = Collections.synchronizedMap(new IdentityHashMap<>());

    public static Component line(Spec spec) {
        if (LINES.size() > 512) LINES.clear();
        Component c = Component.literal("");
        LINES.put(c, spec);
        return c;
    }

    @Nullable
    public static Spec specOf(Component line) {
        return LINES.get(line);
    }

    /** Строки → элементы ванильной подсказки (шкала — картинкой). */
    public static List<Either<FormattedText, TooltipComponent>> elements(List<Component> lines) {
        List<Either<FormattedText, TooltipComponent>> out = new ArrayList<>();
        for (Component c : lines) {
            Spec s = LINES.remove(c);
            out.add(s != null ? Either.right(s) : Either.left(c));
        }
        return out;
    }

    // ---------- Подсказка предмета ----------

    @SubscribeEvent
    public static void registerTooltip(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(Spec.class, Tip::new);
    }

    /** Горячий предмет: под названием — шкала и что с ним сейчас можно делать. */
    @SubscribeEvent
    public static void onGather(RenderTooltipEvent.GatherComponents event) {
        Minecraft mc = Minecraft.getInstance();
        ItemStack stack = event.getItemStack();
        if (mc.level == null || stack.isEmpty() || !stack.has(ModDataComponents.HEAT.get())) return;
        float t = Heat.of(stack, mc.level);
        if (t <= Heat.AMBIENT + 5.0F) return;
        var elements = event.getTooltipElements();
        int at = Math.min(1, elements.size());
        elements.add(at++, Either.right(item(stack, t)));
        for (Component c : status(stack, t)) elements.add(at++, Either.left(c));
    }

    /** Шкала в ванильной подсказке. */
    public record Tip(Spec spec) implements ClientTooltipComponent {
        @Override
        public int getHeight() {
            return HEIGHT + 3;
        }

        @Override
        public int getWidth(Font font) {
            return width(spec, font);
        }

        @Override
        public void renderImage(Font font, int x, int y, GuiGraphics g) {
            draw(g, font, x, y, spec);
        }
    }
}
