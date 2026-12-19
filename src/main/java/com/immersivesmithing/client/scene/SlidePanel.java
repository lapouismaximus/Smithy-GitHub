package com.immersivesmithing.client.scene;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Выезжающая панелька «что получится»: когда на станции сложилась комбинация, у правого края экрана плавно
 * выезжает окошко со значком и названием результата; комбинация распалась — уезжает обратно. Нет комбинации —
 * ничего не пишется.
 */
public final class SlidePanel {
    private static final int ICON = 32;
    private float shown;
    private long nanos;
    private ItemStack icon = ItemStack.EMPTY;
    private List<Component> lines = List.of();

    /** Нарисовать (каждый кадр). icon пустой — комбинации нет, панелька уезжает. */
    public void render(GuiGraphics g, ItemStack result, List<Component> text, int y) {
        long now = System.nanoTime();
        float dt = nanos == 0 ? 0 : Math.min(0.1F, (now - nanos) / 1e9F);
        nanos = now;
        boolean want = !result.isEmpty();
        if (want) {
            icon = result;
            lines = text;
        }
        shown = Math.max(0, Math.min(1, shown + (want ? dt : -dt) * 5));
        if (shown <= 0.001F || icon.isEmpty()) return;
        float e = 1 - (1 - shown) * (1 - shown) * (1 - shown);
        Font font = Minecraft.getInstance().font;
        int textW = 0;
        for (Component c : lines) textW = Math.max(textW, font.width(c));
        int w = ICON + 18 + textW + 10, h = Math.max(ICON + 12, lines.size() * 11 + 14);
        int x1 = g.guiWidth() - 8, x0 = x1 - w;
        int off = Math.round((1 - e) * (w + 12)); // выезжает справа
        g.pose().pushPose();
        g.pose().translate(off, 0, 300);
        com.immersivesmithing.client.hud.SmithUi.panel(g, x0, y, x1, y + h);
        com.immersivesmithing.client.hud.SmithUi.slot(g, x0 + 6, y + 4, x0 + 10 + ICON, y + 8 + ICON, false);
        g.pose().pushPose();
        g.pose().translate(x0 + 8, y + 6, 0);
        g.pose().scale(2, 2, 1);
        g.renderItem(icon, 0, 0);
        g.renderItemDecorations(font, icon, 0, 0);
        g.pose().popPose();
        int ty = y + (h - lines.size() * 11) / 2 + 1;
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(font, lines.get(i), x0 + ICON + 16, ty + i * 11, i == 0 ? 0xFFFFE8B0 : 0xFFD0D0D0, true);
        }
        g.pose().popPose();
    }
}
