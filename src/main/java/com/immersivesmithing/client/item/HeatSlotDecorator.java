package com.immersivesmithing.client.item;

import com.immersivesmithing.client.HeatVisuals;
import com.immersivesmithing.client.render.SmithingAnvilRenderer;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.IItemDecorator;

/**
 * Стадия 2 нагрева — инвентарь. Горячий предмет (с температурой) в слоте выглядит так же, как в горне: поверх
 * каждого его пикселя — цвет каления, плавно от комнатной температуры до максимума при 1400 °C, и у каждого пикселя
 * своё переливание (как у свечения металла в мире). Работает для любых предметов — слитков, заготовок, поковок,
 * деталей.
 */
public final class HeatSlotDecorator implements IItemDecorator {
    public static final HeatSlotDecorator INSTANCE = new HeatSlotDecorator();

    /** Насколько цвет каления перекрывает текстуру на максимуме (остаток — рисунок своей текстуры). */
    private static final float MAX_COVER = 0.85F;

    private HeatSlotDecorator() {}

    @Override
    public boolean render(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !stack.has(ModDataComponents.HEAT.get())) return false;
        // заготовки-бруски в ячейке — объёмная модель, нагрев у неё свой (BlankItemRenderer)
        if (com.immersivesmithing.smithing.Blanks.isBlank(stack)
                && !com.immersivesmithing.smithing.Blanks.isUnforgedPlate(stack.getItem())) return false;
        // тигель не раскаляется на вид
        if (com.immersivesmithing.smithing.Crucible.is(stack)) return false;
        float t = Heat.visual(stack.getItem(), Heat.of(stack, mc.level));
        float k = HeatVisuals.glow(t);
        if (k <= 0.004F) return false;
        boolean[] solid = pixels(stack, mc);
        if (solid == null) return false;
        float[] c = Heat.glowColor(t);
        float time = (net.minecraft.Util.getMillis() % 1_000_000L) / 1000.0F;
        g.pose().pushPose();
        g.pose().translate(0, 0, 190); // поверх иконки, под числом предметов
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                if (!solid[u + v * 16]) continue;
                float[] w = SmithingAnvilRenderer.glowVariation(u, 0, v, 1, time);
                int r = (int) (Math.min(1, c[0] * w[0]) * 255), gr = (int) (Math.min(1, c[1] * w[1]) * 255),
                        b = (int) (Math.min(1, c[2] * w[1]) * 255);
                int a = (int) (Mth.clamp(k * MAX_COVER * w[2], 0, 1) * 255);
                g.fill(x + u, y + v, x + u + 1, y + v + 1, FastColor.ARGB32.color(a, r, gr, b));
            }
        }
        g.pose().popPose();
        return false;
    }

    /** Непрозрачные пиксели иконки: у поковки — её металл, у остальных — пиксели текстуры предмета. */
    private static boolean[] pixels(ItemStack stack, Minecraft mc) {
        boolean[] solid = new boolean[256];
        if (stack.is(ModItems.WORKPIECE.get())) {
            int[] src = WorkpieceItemRenderer.sources(stack, true); // в ячейке поковка по центру
            if (src == null) return null;
            for (int i = 0; i < 256; i++) solid[i] = src[i] >= 0;
            return solid;
        }
        TextureAtlasSprite sprite = mc.getItemRenderer().getModel(stack, mc.level, null, 0).getParticleIcon();
        int w = sprite.contents().width(), h = sprite.contents().height();
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) solid[u + v * 16] = !sprite.contents().isTransparent(0, u * w / 16, v * h / 16);
        }
        return solid;
    }
}
