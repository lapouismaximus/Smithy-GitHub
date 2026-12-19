package com.immersivesmithing.client.render;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.block.BlankStackBlock;
import com.immersivesmithing.block.entity.BlankStackBlockEntity;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Blanks;
import com.immersivesmithing.smithing.Metal;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.RandomSource;

/**
 * Заготовки на блоке — до четырёх стопок, каждая посередине своей четверти. Каждая заготовка — тем же металлом, что в
 * горне и на наковальне, раскалена по своей температуре. Обычные лежат стопкой: плашмя одна на другой, слегка
 * повёрнутые и сдвинутые, как сложенные руками. Маленькие (брусок 2 × 2) — кучкой насыпью: внизу вразброс, выше —
 * на них, кто как упал (повёрнуты как попало и чуть наклонены).
 */
public class BlankStackRenderer implements BlockEntityRenderer<BlankStackBlockEntity> {
    /** Наибольший поворот слоя стопки (градусы) и сдвиг (пиксели). */
    private static final float MAX_TURN = 7.0F, MAX_SHIFT = 0.35F;
    /** Кучка: сколько маленьких в нижнем слое, радиус россыпи (пиксели), наибольший наклон (градусы). */
    private static final int HEAP_BASE = 4;
    private static final float HEAP_RADIUS = 0.85F, HEAP_TILT = 14.0F;

    public BlankStackRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BlankStackBlockEntity stack, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (int q = 0; q < BlankStackBlockEntity.PILES; q++) {
            if (stack.count(q) == 0) continue;
            float cx = (q % 2 == 0 ? 4 : 12) / 16.0F, cz = (q < 2 ? 4 : 12) / 16.0F;
            RandomSource random = RandomSource.create(stack.getBlockPos().asLong() * 31 + q);
            if (Blanks.isSmall(stack.kind(q).getItem())) heap(stack, q, cx, cz, random, pose, buffers, light, mc);
            else pile(stack, q, cx, cz, random, pose, buffers, light, mc);
        }
    }

    /** Стопка обычных заготовок. */
    private static void pile(BlankStackBlockEntity stack, int q, float cx, float cz, RandomSource random, PoseStack pose,
                             MultiBufferSource buffers, int light, Minecraft mc) {
        float base = random.nextFloat() * 360.0F; // вся стопка повёрнута по-своему
        for (int i = 0; i < stack.count(q); i++) {
            var blank = stack.get(q, i);
            float turn = (random.nextFloat() * 2 - 1) * MAX_TURN;
            float sx = (random.nextFloat() * 2 - 1) * MAX_SHIFT / 16, sz = (random.nextFloat() * 2 - 1) * MAX_SHIFT / 16;
            pose.pushPose();
            pose.translate(cx + sx, 0, cz + sz);
            pose.mulPose(Axis.YP.rotationDegrees(base + turn));
            pose.translate(-0.5, i * BlankStackBlock.LAYER / 16.0 - AnvilGeometry.SURFACE_Y, -0.5);
            MetalRenderer.render(Metal.blank(blank.getItem()), null, blank.getItem(), stack.temperature(q, i), 0, pose,
                    buffers, light, mc.level, null, 0, null);
            pose.popPose();
        }
    }

    /**
     * Кучка маленьких: слои по {@link #HEAP_BASE}, {@code HEAP_BASE − 1}, … штук, каждый выше на толщину заготовки и
     * теснее к середине; в слое — по кругу со случайным разбросом, каждая повёрнута как попало и чуть наклонена.
     */
    private static void heap(BlankStackBlockEntity stack, int q, float cx, float cz, RandomSource random, PoseStack pose,
                             MultiBufferSource buffers, int light, Minecraft mc) {
        int layer = 0, inLayer = 0, size = HEAP_BASE;
        float start = random.nextFloat() * 360.0F;
        for (int i = 0; i < stack.count(q); i++) {
            if (inLayer >= size) {
                layer++;
                inLayer = 0;
                size = Math.max(1, size - 1);
            }
            var blank = stack.get(q, i);
            // место в слое: по кругу, верхние слои — ближе к середине и в промежутках нижних
            float radius = size == 1 ? 0.2F : HEAP_RADIUS * (1 - layer * 0.35F);
            double ang = Math.toRadians(start + layer * 45.0F + inLayer * 360.0F / size + (random.nextFloat() * 2 - 1) * 20);
            float px = (float) Math.cos(ang) * radius + (random.nextFloat() * 2 - 1) * 0.3F;
            float pz = (float) Math.sin(ang) * radius + (random.nextFloat() * 2 - 1) * 0.3F;
            float yaw = random.nextFloat() * 360.0F;
            // нижний слой лежит на блоке ровно, верхние — на нижних, наклонены
            float tiltX = layer == 0 ? 0 : (random.nextFloat() * 2 - 1) * HEAP_TILT;
            float tiltZ = layer == 0 ? 0 : (random.nextFloat() * 2 - 1) * HEAP_TILT;
            float y = layer * BlankStackBlock.LAYER * 0.9F + (layer == 0 ? 0 : 0.05F); // верхние чуть проседают между нижними
            pose.pushPose();
            pose.translate(cx + px / 16, y / 16, cz + pz / 16);
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.mulPose(Axis.XP.rotationDegrees(tiltX));
            pose.mulPose(Axis.ZP.rotationDegrees(tiltZ));
            pose.translate(-0.5, -AnvilGeometry.SURFACE_Y, -0.5);
            MetalRenderer.render(Metal.blank(blank.getItem()), null, blank.getItem(), stack.temperature(q, i), 0, pose,
                    buffers, light, mc.level, null, 0, null);
            pose.popPose();
            inLayer++;
        }
    }
}
