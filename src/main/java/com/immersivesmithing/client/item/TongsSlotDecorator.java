package com.immersivesmithing.client.item;

import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModTags;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.IItemDecorator;

/**
 * Клещи в ячейке: что зажато в губках — маленьким значком (7 × 7) в правом верхнем углу ячейки, на тёмной подложке.
 * Горячий металл в значке светится цветом каления, как и в любой ячейке ({@link HeatSlotDecorator}).
 */
public final class TongsSlotDecorator implements IItemDecorator {
    public static final TongsSlotDecorator INSTANCE = new TongsSlotDecorator();
    /** Размер значка в пикселях ячейки и его масштаб относительно обычной иконки 16 × 16. */
    private static final int SIZE = 7;
    private static final float SCALE = SIZE / 16.0F;

    private TongsSlotDecorator() {}

    @Override
    public boolean render(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        if (!stack.is(ModTags.TONGS)) return false;
        ItemStack held = SmithingTongsItem.getHeld(stack);
        if (held.isEmpty()) return false;
        int bx = x + 16 - SIZE - 1, by = y;
        g.pose().pushPose();
        g.pose().translate(0, 0, 180);
        g.fill(bx - 1, by, bx + SIZE + 1, by + SIZE + 1, 0x90201A16);
        g.pose().popPose();
        g.pose().pushPose();
        g.pose().translate(bx, by + 0.5F, 185);
        g.pose().scale(SCALE, SCALE, SCALE);
        g.renderItem(held, 0, 0);
        HeatSlotDecorator.INSTANCE.render(g, font, held, 0, 0);
        g.pose().popPose();
        return true;
    }
}
