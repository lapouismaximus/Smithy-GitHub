package com.immersivesmithing.compat.jei;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Маленькие 3D-сцены в окнах JEI: блок станции в изометрии (как блок в инвентаре), предметы на нём и
 * простые анимации по времени. Координаты внутри сцены — пиксели блока (0..16).
 */
final class JeiScene {
    private JeiScene() {}

    /** Время для анимаций, секунды (непрерывно). */
    static float time() {
        return (Util.getMillis() % 3_600_000L) / 1000.0F;
    }

    /** Фаза цикла длиной period секунд, 0..period. */
    static float cycle(float period) {
        return time() % period;
    }

    static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /**
     * Начать сцену: середина блока — в точке (cx, cy) окна, size — сторона блока в пикселях окна, вид — как у блока
     * в инвентаре (наклон 30°, разворот 225°). Дальше рисовать в пикселях блока; закончить {@link #end}.
     */
    static void begin(GuiGraphics g, float cx, float cy, float size, float turn) {
        PoseStack p = g.pose();
        p.pushPose();
        p.translate(cx, cy, 120);
        p.scale(size, -size, size);
        p.mulPose(Axis.XP.rotationDegrees(30));
        p.mulPose(Axis.YP.rotationDegrees(turn));
        p.translate(-0.5, -0.5, -0.5);
        p.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
        Lighting.setupFor3DItems();
    }

    /** Где в окне окажется точка (x, y, z) пикселей блока сцены {@link #begin} с теми же cx, cy, size, turn. */
    static float[] project(float cx, float cy, float size, float turn, float x, float y, float z) {
        org.joml.Matrix4f m = new org.joml.Matrix4f().translate(cx, cy, 0).scale(size, -size, size)
                .rotate(Axis.XP.rotationDegrees(30)).rotate(Axis.YP.rotationDegrees(turn))
                .translate(-0.5F, -0.5F, -0.5F).scale(1 / 16.0F);
        org.joml.Vector4f v = m.transform(new org.joml.Vector4f(x, y, z, 1));
        return new float[]{v.x, v.y};
    }

    /** Строка текста; шире maxWidth — ужимается по ширине (и высоте) до неё. */
    static void text(GuiGraphics g, net.minecraft.network.chat.Component text, float x, float y, int maxWidth, int color) {
        var font = Minecraft.getInstance().font;
        int w = font.width(text);
        PoseStack p = g.pose();
        p.pushPose();
        p.translate(x, y, 0);
        if (w > maxWidth) {
            float k = maxWidth / (float) w;
            p.translate(0, 4 * (1 - k), 0);
            p.scale(k, k, 1);
        }
        g.drawString(font, text, 0, 0, color, false);
        p.popPose();
    }

    /** Та же строка по центру cx. */
    static void centered(GuiGraphics g, net.minecraft.network.chat.Component text, float cx, float y, int maxWidth, int color) {
        int w = Math.min(maxWidth, Minecraft.getInstance().font.width(text));
        text(g, text, cx - w / 2.0F, y, maxWidth, color);
    }

    /** Стрелка JEI: пустая, а поверх — заполненная на долю fill (0..1). */
    static void arrow(GuiGraphics g, mezz.jei.api.gui.drawable.IDrawableStatic empty,
                      mezz.jei.api.gui.drawable.IDrawableStatic filled, int x, int y, float fill) {
        empty.draw(g, x, y);
        if (fill <= 0) return;
        int w = filled.getWidth();
        filled.draw(g, x, y, 0, 0, 0, Math.round(w * (1 - Math.min(1, fill))));
    }

    static final int TEXT = 0xFF404040, TEXT_DIM = 0xFF707070;

    static void end(GuiGraphics g) {
        g.flush();
        g.pose().popPose();
        Lighting.setupFor3DItems();
    }

    /** Блок целиком (его модель) в начале координат сцены. */
    static void block(GuiGraphics g, BlockState state) {
        PoseStack p = g.pose();
        p.pushPose();
        p.scale(16, 16, 16);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, p, g.bufferSource(),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        p.popPose();
    }

    /** Отдельная модель (как пестик): её блок 0..1 — с точкой (x, y, z) пикселей посередине низа. */
    static void model(GuiGraphics g, ModelResourceLocation id, float x, float y, float z) {
        var mc = Minecraft.getInstance();
        PoseStack p = g.pose();
        p.pushPose();
        p.translate(x, y, z);
        p.scale(16, 16, 16);
        p.translate(-0.5, 0, -0.5);
        mc.getBlockRenderer().getModelRenderer().renderModel(p.last(), g.bufferSource().getBuffer(Sheets.cutoutBlockSheet()),
                null, mc.getModelManager().getModel(id), 1, 1, 1, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, RenderType.cutout());
        p.popPose();
    }

    /** Предмет плашмя лицом вверх: середина — в (x, y, z) пикселей, size — сторона иконки в пикселях, spin — разворот. */
    static void flatItem(GuiGraphics g, ItemStack stack, float x, float y, float z, float size, float spin) {
        if (stack.isEmpty()) return;
        PoseStack p = g.pose();
        p.pushPose();
        p.translate(x, y, z);
        p.mulPose(Axis.YP.rotationDegrees(spin));
        p.mulPose(Axis.XP.rotationDegrees(-90));
        p.scale(size, size, size);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, p, g.bufferSource(), Minecraft.getInstance().level, 0);
        p.popPose();
    }

    /** Иконка предмета в окне: середина — (cx, cy), сторона — size пикселей, поворот по часовой — angle градусов. */
    static void icon(GuiGraphics g, ItemStack stack, float cx, float cy, float size, float angle, float z) {
        if (stack.isEmpty()) return;
        PoseStack p = g.pose();
        p.pushPose();
        p.translate(cx, cy, z);
        p.mulPose(Axis.ZP.rotationDegrees(angle));
        p.scale(size / 16, size / 16, 1);
        g.renderItem(stack, -8, -8);
        p.popPose();
    }

    /** Искры: count точек разлетаются из (x, y) за время age (0..1) после удара; seed — свой разброс у каждого удара. */
    static void sparks(GuiGraphics g, float x, float y, float age, int seed, int count) {
        if (age < 0 || age > 1) return;
        var r = new java.util.Random(seed * 31L + 7);
        for (int i = 0; i < count; i++) {
            double a = Math.PI * (1.05 + 0.9 * r.nextDouble()); // вверх и в стороны
            float speed = 10 + r.nextFloat() * 10;
            float px = x + (float) Math.cos(a) * speed * age;
            float py = y + (float) Math.sin(a) * speed * age + 14 * age * age; // и падают
            int alpha = (int) (255 * (1 - age));
            int color = (alpha << 24) | (i % 3 == 0 ? 0xFFF2A0 : 0xFFB040);
            g.fill(Math.round(px), Math.round(py), Math.round(px) + 1, Math.round(py) + 1, color);
        }
    }
}
