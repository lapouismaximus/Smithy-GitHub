package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Единый стиль интерфейсов мода: медь с золотыми уголками ({@code textures/gui/sprites/smith_*.png}, nine_slice).
 * Кнопки — тёмная медная пластина (наведение — раскалённо-медная, выбранная — в золотой оправе), панели с золотыми
 * уголками и ромбами, таблички-подсказки, ячейки значков и шкала прогресса.
 */
public final class SmithUi {
    private SmithUi() {}

    public static final int NORMAL = 0, HOVER = 1, DISABLED = 2, SELECTED = 3;
    public static final int TEXT = 0xFFE8E0D4, TEXT_HOT = 0xFFFFE6B0, TEXT_OFF = 0xFF6E665E, TEXT_SEL = 0xFFFFFFFF,
            TEXT_DIM = 0xFFB0A898;
    public static final int EMBER = 0xFFFFC23A;

    private static final ResourceLocation[] SPRITES = {
            ImmersiveSmithing.id("smith_button"), ImmersiveSmithing.id("smith_button_highlighted"),
            ImmersiveSmithing.id("smith_button_disabled"), ImmersiveSmithing.id("smith_button_selected")};

    /** Кованая пластина без надписи. */
    public static void plate(GuiGraphics g, int x0, int y0, int x1, int y1, int state) {
        g.blitSprite(SPRITES[state], x0, y0, x1 - x0, y1 - y0);
    }

    private static final ResourceLocation PANEL = ImmersiveSmithing.id("smith_panel"),
            DIAMOND = ImmersiveSmithing.id("smith_diamond"), TOOLTIP = ImmersiveSmithing.id("smith_tooltip"),
            SLOT = ImmersiveSmithing.id("smith_slot"), SLOT_HI = ImmersiveSmithing.id("smith_slot_highlighted"),
            BAR = ImmersiveSmithing.id("smith_bar"), BAR_FILL = ImmersiveSmithing.id("smith_bar_fill");

    /** Панель: медная рамка с золотыми уголками; широкая — с золотыми ромбами сверху и снизу. */
    public static void panel(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.blitSprite(PANEL, x0, y0, x1 - x0, y1 - y0);
        if (x1 - x0 >= 48 && y1 - y0 >= 24) {
            int cx = (x0 + x1) / 2 - 3;
            g.blitSprite(DIAMOND, cx, y0 - 1, 7, 7);
            g.blitSprite(DIAMOND, cx, y1 - 6, 7, 7);
        }
    }

    /** Табличка-подсказка (вместо ванильного фона подсказки): рамка вокруг содержимого (x, y, w, h) с отступом 3. */
    public static void tooltip(GuiGraphics g, int x, int y, int w, int h) {
        g.blitSprite(TOOLTIP, x - 4, y - 4, w + 8, h + 8);
    }

    /** Ячейка значка; hi — наведена или выбрана (золотые уголки). */
    public static void slot(GuiGraphics g, int x0, int y0, int x1, int y1, boolean hi) {
        g.blitSprite(hi ? SLOT_HI : SLOT, x0, y0, x1 - x0, y1 - y0);
    }

    /** Шкала прогресса: медная рамка и раскалённая заливка на долю frac. */
    public static void bar(GuiGraphics g, int x0, int y0, int x1, int y1, float frac) {
        g.blitSprite(BAR, x0, y0, x1 - x0, y1 - y0);
        int fw = Math.round((x1 - x0 - 4) * Math.max(0, Math.min(1, frac)));
        if (fw > 0) g.blitSprite(BAR_FILL, x0 + 2, y0 + 2, fw, y1 - y0 - 4);
    }

    /** Кнопка: пластина и надпись посередине (scale — во сколько раз крупнее обычного текста). */
    public static void button(GuiGraphics g, Font font, int x0, int y0, int x1, int y1, Component label, int state, float scale) {
        plate(g, x0, y0, x1, y1, state);
        int color = state == DISABLED ? TEXT_OFF : state == HOVER ? TEXT_HOT : state == SELECTED ? TEXT_SEL : TEXT;
        float cy = (y0 + y1 + 1) / 2.0F;
        g.pose().pushPose();
        g.pose().translate((x0 + x1) / 2.0F, cy - (font.lineHeight - 1) * scale / 2, 0);
        g.pose().scale(scale, scale, 1);
        centered(g, font, label, 0, 0, color);
        g.pose().popPose();
    }

    /** Цвет тени надписей — тёмная окалина, гуще ванильной. */
    public static final int SHADOW = 0xFF1A120C;

    /** То же в масштабе scale (cx, y — в обычных координатах экрана). */
    public static void centered(GuiGraphics g, Font font, Component text, float cx, float y, int color, float scale) {
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(scale, scale, 1);
        centered(g, font, text, 0, 0, color);
        g.pose().popPose();
    }

    /** Надпись по центру с тенью (на пиксель вправо-вниз). */
    public static void centered(GuiGraphics g, Font font, Component text, int cx, int y, int color) {
        int x = cx - font.width(text) / 2;
        g.drawString(font, text, x + 1, y + 1, SHADOW, false);
        g.drawString(font, text, x, y, color, false);
    }

    public static int state(boolean enabled, boolean hover, boolean selected) {
        if (!enabled) return DISABLED;
        if (hover) return HOVER;
        return selected ? SELECTED : NORMAL;
    }
}
