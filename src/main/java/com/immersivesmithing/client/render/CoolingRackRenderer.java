package com.immersivesmithing.client.render;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.block.CoolingRackBlock;
import com.immersivesmithing.block.entity.CoolingRackBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/**
 * Подставка для остывания: слитки и заготовки плашмя на плите, раскалённые по своей температуре (как в горне).
 * Плита — 4 четверти: каждый предмет в центре своей четверти, клинок — вдоль своей половины плиты (по Z).
 */
public class CoolingRackRenderer implements BlockEntityRenderer<CoolingRackBlockEntity> {
    public CoolingRackRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(CoolingRackBlockEntity rack, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        MultiBufferSource world = buffers;
        // тень у стен и в углах — та же, что ванильная на верхней грани плиты под предметами
        float[] ao = rack.getLevel() == null ? null
                : com.immersivesmithing.client.WorldShade.topCorners(rack.getLevel(), rack.getBlockPos().above());
        pose.pushPose();
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
        for (int i = 0; i < CoolingRackBlockEntity.SLOTS; i++) {
            var metal = rack.get(i);
            if (metal.isEmpty()) continue;
            buffers = ao == null ? world : com.immersivesmithing.client.WorldShade.wrap(world, rack.getBlockPos(),
                    (x, y, z) -> com.immersivesmithing.client.WorldShade.bilinear(ao, x, z),
                    com.immersivesmithing.client.HeatVisuals.glow(rack.temperature(i)));
            boolean blade = CoolingRackBlockEntity.isLong(metal);
            // центр места: своя четверть; клинок — середина своей половины
            float cxPx = CoolingRackBlock.SLOT_X[i % 2];
            float czPx = blade ? 8.0F : CoolingRackBlock.SLOT_Z[i / 2];
            // не клинок — чуть повёрнут (±5°, у каждого места свой угол): лежат немного неряшливо
            float tilt = blade ? 0 : untidy(rack, i);
            var wp = metal.get(com.immersivesmithing.registry.ModDataComponents.WORKPIECE.get());
            // заготовки и слитки — тем же объёмным бруском, что на наковальне и в горне (а не плоской иконкой)
            boolean blank = wp == null && !com.immersivesmithing.smithing.Blanks.isUnforgedPlate(metal.getItem()) && (metal.is(com.immersivesmithing.registry.ModTags.ANVIL_WORKABLE)
                    || com.immersivesmithing.smithing.Blanks.isBrick(metal)); // сварочный пакет — своей иконкой
            if (wp != null || blank) {
                // металл по сетке наковальни (8 × 8 пикселей) — его середина в центре своей четверти
                com.immersivesmithing.smithing.Metal m = wp != null ? wp.metal()
                        : com.immersivesmithing.smithing.Metal.blank(metal.getItem());
                float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
                for (var px : m.pixels()) {
                    float x = px.x() / (float) com.immersivesmithing.smithing.Metal.SUB, z = px.z() / (float) com.immersivesmithing.smithing.Metal.SUB;
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minZ = Math.min(minZ, z);
                    maxZ = Math.max(maxZ, z);
                }
                double voxel = com.immersivesmithing.smithing.AnvilGeometry.VOXEL, origin = com.immersivesmithing.smithing.AnvilGeometry.ORIGIN;
                double cx = m.isEmpty() ? 0.5 : origin + ((minX + maxX) / 2 + 0.5) * voxel;
                double cz = m.isEmpty() ? 0.5 : origin + ((minZ + maxZ) / 2 + 0.5) * voxel;
                pose.pushPose();
                pose.scale(16, 16, 16);
                pose.translate(cxPx / 16.0, CoolingRackBlock.TOP / 16.0 - com.immersivesmithing.smithing.AnvilGeometry.SURFACE_Y,
                        czPx / 16.0);
                pose.mulPose(Axis.YP.rotationDegrees(tilt));
                pose.translate(-cx, 0, -cz);
                if (wp != null) {
                    MetalRenderer.render(wp.metal(), null, wp.material(), rack.temperature(i), 0, pose, buffers, light,
                            mc.level, null, 0, null);
                } else {
                    MetalRenderer.render(com.immersivesmithing.smithing.Metal.blank(metal.getItem()), null, metal.getItem(),
                            rack.temperature(i), com.immersivesmithing.smithing.Scale.level(metal), pose, buffers, light,
                            mc.level, null, 0, null);
                }
                pose.popPose();
                continue;
            }
            float s = 8; // обычный масштаб предмета: пиксель иконки — полпикселя блока
            float offX = 0, offY = 0;
            if (!blade) {
                // широкие (пластины, кольчуга) вылезали за свою четверть и ложились на соседей: предмет
                // разворачиваем так (0°, ±45° или 90°), чтобы он занимал в четверти меньше всего места, и ставим
                // серединой видимой части в центр места
                float[] fit = fitTurn(metal, tilt);
                tilt = fit[0];
                offX = fit[1];
                offY = fit[2];
            }
            pose.pushPose();
            pose.translate(cxPx, CoolingRackBlock.TOP + s * 0.5F / 16, czPx);
            pose.scale(s, s, s);
            if (blade) {
                // клинок — вдоль половины плиты (по Z), диагональ иконки выпрямлена
                float[] l = VesselRenderer.layoutFull(metal);
                pose.mulPose(Axis.YP.rotationDegrees(90));
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                pose.mulPose(Axis.ZP.rotation(-l[2]));
                pose.translate(-l[0], -l[1], 0);
            } else {
                pose.mulPose(Axis.YP.rotationDegrees(180 + tilt));
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                pose.translate(-offX, -offY, 0);
            }
            MetalRenderer.renderPart(metal, rack.temperature(i), 0, pose, buffers, light, mc.level, i);
            pose.popPose();
        }
        pose.popPose();
    }

    /**
     * Разворот предмета на месте (градусы, вместе с небрежным tilt) и середина его видимой части на иконке {x, y}:
     * из поворотов 0°, ±45°, 90° — тот, при котором непрозрачные пиксели занимают по X и Z меньше всего; при равных —
     * без поворота.
     */
    private static float[] fitTurn(net.minecraft.world.item.ItemStack stack, float tilt) {
        var px = VesselRenderer.opaquePixels(stack);
        if (px.isEmpty()) return new float[]{tilt, 0, 0};
        float best = Float.MAX_VALUE, turn = 0;
        for (float t : new float[]{0, 45, -45, 90}) {
            double r = Math.toRadians(t + tilt), c = Math.cos(r), s = Math.sin(r);
            float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, z0 = Float.MAX_VALUE, z1 = -Float.MAX_VALUE;
            for (float[] p : px) {
                // пиксель — квадрат: его полуширина в повёрнутых осях
                float half = (float) ((Math.abs(c) + Math.abs(s)) / 32);
                float x = (float) (p[0] * c - p[1] * s), z = (float) (p[0] * s + p[1] * c);
                x0 = Math.min(x0, x - half);
                x1 = Math.max(x1, x + half);
                z0 = Math.min(z0, z - half);
                z1 = Math.max(z1, z + half);
            }
            float size = Math.max(x1 - x0, z1 - z0);
            if (size < best - 0.02F) {
                best = size;
                turn = t;
            }
        }
        float[] b = VesselRenderer.bounds(stack);
        return new float[]{tilt + turn, (b[0] + b[1]) / 2, (b[2] + b[3]) / 2};
    }

    /** Небольшой разворот предмета на месте i: ±5°, постоянный для этой подставки и места (не дёргается). */
    private static float untidy(CoolingRackBlockEntity rack, int i) {
        long seed = rack.getBlockPos().asLong() * 6364136223846793005L + i * 1442695040888963407L;
        float r = net.minecraft.util.RandomSource.create(seed).nextFloat() * 2 - 1;
        return r * 5.0F;
    }
}
