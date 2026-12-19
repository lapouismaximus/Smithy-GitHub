package com.immersivesmithing.client.book;

import com.immersivesmithing.smithing.Alloy;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.util.function.UnaryOperator;

/**
 * Живая страница книги: металл на странице раскаляется до белого и остывает до серого, ползунок бежит по шкале
 * каления, под ней — название цвета. С {@code windows: true} над и под шкалой — скобки окон ковки, отжига и закалки
 * этого металла (как на шкале фартука).
 * <p>Поля JSON (Patchouli задаёт их сам): {@code item} — что показывать, {@code windows} — скобки окон.</p>
 */
public class HeatDemo implements ICustomComponent {
    /** Что показывать (id предмета). */
    String item = "immersivesmithing:iron_blank";
    /** Показывать окна ковки, отжига и закалки. */
    String windows = "false";

    private transient int x, y;
    private transient ItemStack stack = ItemStack.EMPTY;
    private transient Alloy alloy = Alloy.IRON;
    private transient boolean showWindows;

    /** Цикл, тики: нагрев, выдержка на белом, остывание, выдержка холодным. */
    private static final int HEAT = 50, HOLD = 25, COOL = 170, REST = 25, CYCLE = HEAT + HOLD + COOL + REST;
    private static final float TOP = 1400;
    private static final int BAR_W = 108, BAR_H = 6;

    @Override
    public void build(int componentX, int componentY, int pageNum) {
        x = componentX;
        y = componentY;
    }

    @Override
    public void onVariablesAvailable(UnaryOperator<IVariable> lookup, HolderLookup.Provider registries) {
        // значения могут прийти переменными шаблона (#item, #windows)
        item = lookup.apply(IVariable.wrap(item, registries)).asString(item);
        showWindows = lookup.apply(IVariable.wrap(windows, registries)).asBoolean(false);
        var id = ResourceLocation.tryParse(item);
        stack = id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(id));
        alloy = Alloy.of(stack);
    }

    /** Температура в момент t (тики): быстро разгорается, медленно остывает (как на воздухе — быстрее, пока жарко). */
    private float temperature(float t) {
        float top = Math.min(TOP + alloy.workShift, 1800);
        t %= CYCLE;
        if (t < HEAT) {
            float k = t / HEAT;
            return Heat.AMBIENT + (top - Heat.AMBIENT) * (1 - (1 - k) * (1 - k));
        }
        if (t < HEAT + HOLD) return top;
        if (t < HEAT + HOLD + COOL) {
            float k = (t - HEAT - HOLD) / COOL;
            return Heat.AMBIENT + (top - Heat.AMBIENT) * (1 - k) * (1 - k);
        }
        return Heat.AMBIENT;
    }

    @Override
    public void render(GuiGraphics g, IComponentRenderContext ctx, float pticks, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || stack.isEmpty()) return;
        float t = temperature(ctx.getTicksInBook() + pticks);
        float scaleTop = Math.max(TOP, Math.min(TOP + alloy.workShift, 1800) + 100);
        Font font = mc.font;

        // металл крупно: та же отрисовка, что в инвентаре, — с накалом
        ItemStack hot = Heat.apply(stack.copy(), t, mc.level.getGameTime());
        g.pose().pushPose();
        g.pose().translate(x + 58 - 24, y, 0);
        g.pose().scale(3, 3, 1);
        g.renderItem(hot, 0, 0);
        g.pose().popPose();
        // ореол жара за металлом
        float glow = Mth.clamp((t - 450) / 900, 0, 1);
        if (glow > 0) {
            int c = Heat.rgb(t), a = (int) (glow * 70);
            g.fill(x + 58 - 28, y - 2, x + 58 + 28, y + 52, (a << 24) | c);
        }

        // шкала: градиент цвета каления
        int bx = x + 4, by = y + 62;
        for (int i = 0; i < BAR_W; i++) {
            float ti = Heat.AMBIENT + (scaleTop - Heat.AMBIENT) * i / (BAR_W - 1);
            // как шкала фартука: холодный край — серо-бурый и плавно темнеет к тёмно-красному (Heat.rgb ниже 450°
            // даёт ровный серый цвет холодного металла — на шкале это выглядело пустой серой плашкой)
            float[] c = Heat.glowColor(ti);
            g.fill(bx + i, by, bx + i + 1, by + BAR_H,
                    0xFF000000 | (int) (c[0] * 255) << 16 | (int) (c[1] * 255) << 8 | (int) (c[2] * 255));
        }
        g.renderOutline(bx - 1, by - 1, BAR_W + 2, BAR_H + 2, 0xFF3B281A);
        if (showWindows) {
            // скобки окон: ковка — сверху зелёная, отжиг — сверху янтарная, закалка — снизу голубая
            bracket(g, bx, by - 4, alloy.forgeMin(), scaleTop, scaleTop, 0xFF3FB34A, true);
            bracket(g, bx, by - 7, alloy.annealBest() - 50, alloy.annealLostAbove(), scaleTop, 0xFFE0A030, true);
            bracket(g, bx, by + BAR_H + 2, alloy.quenchMin(), alloy.quenchMax(), scaleTop, 0xFF4FB4E6, false);
        }
        // ползунок
        int mx = bx + Math.round((BAR_W - 1) * Mth.clamp((t - Heat.AMBIENT) / (scaleTop - Heat.AMBIENT), 0, 1));
        g.fill(mx - 1, by - 2, mx + 2, by + BAR_H + 2, 0xFFFFFFFF);
        g.fill(mx, by - 1, mx + 1, by + BAR_H + 1, 0xFF000000);

        // название цвета
        Component stage = Heat.stage(t);
        int w = font.width(stage);
        g.drawString(font, stage, x + 58 - w / 2, by + (showWindows ? 14 : 11), 0xFF000000 | darken(Heat.rgb(Math.max(t, 460))), false);
    }

    /** Скобка над (или под) шкалой: от from до to. */
    private static void bracket(GuiGraphics g, int bx, int y, float from, float to, float top, int color, boolean above) {
        int x0 = bx + Math.round((BAR_W - 1) * Mth.clamp((from - Heat.AMBIENT) / (top - Heat.AMBIENT), 0, 1));
        int x1 = bx + Math.round((BAR_W - 1) * Mth.clamp((to - Heat.AMBIENT) / (top - Heat.AMBIENT), 0, 1));
        g.fill(x0, y, x1 + 1, y + 1, color);
        int tick = above ? 1 : -1;
        g.fill(x0, Math.min(y, y + tick * 2), x0 + 1, Math.max(y, y + tick * 2) + 1, color);
        g.fill(x1, Math.min(y, y + tick * 2), x1 + 1, Math.max(y, y + tick * 2) + 1, color);
    }

    /** Цвет надписи — потемнее, чтобы читался на бумаге. */
    private static int darken(int rgb) {
        int r = (rgb >> 16 & 255) * 3 / 5, gg = (rgb >> 8 & 255) * 3 / 5, b = (rgb & 255) * 3 / 5;
        return r << 16 | gg << 8 | b;
    }
}
