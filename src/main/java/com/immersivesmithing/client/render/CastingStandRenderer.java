package com.immersivesmithing.client.render;

import com.immersivesmithing.client.HeatVisuals;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.CastingStandBlock;
import com.immersivesmithing.block.entity.CastingStandBlockEntity;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Crucible;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Литейная подставка со встроенной формой: четыре ножки, рамка-держатель вокруг тигля на оси (X через Y 12.5, Z 5),
 * ручка сбоку; тигель стоит носиком назад (+Z), за ним у заднего края блока — рамка формы с песком
 * ({@link CastingMoldVisuals}).
 * <p>
 * Разливка ({@link PourGeometry}): расплав внутри — горизонтальная поверхность, сколько бы тигель ни наклонился.
 * Тигель наклоняется назад, пока расплав не дойдёт до носика (с двумя слитками — чуть-чуть, с одним — сильнее), дальше,
 * пока льётся струя, наклоняется ещё — ровно так, чтобы ушёл один слиток (последний — до конца), и возвращается.
 */
public class CastingStandRenderer implements BlockEntityRenderer<CastingStandBlockEntity> {
    public static final ModelResourceLocation CRADLE_MODEL =
            ModelResourceLocation.standalone(ImmersiveSmithing.id("block/casting_stand_cradle"));
    /** Ось поворота, пиксели. */
    public static final float PIVOT_Y = 12.5F, PIVOT_Z = 5.0F;
    /** Тигель в рамке: его модель (X/Z 4..12, дно Y 0) встаёт на Z 1..9, дно — Y 9. */
    public static final float CRUCIBLE_Y = 9.0F, CRUCIBLE_SHIFT_Z = -3.0F;

    public CastingStandRenderer(BlockEntityRendererProvider.Context context) {}

    private static float smooth(float k) {
        k = Mth.clamp(k, 0, 1);
        return k * k * (3 - 2 * k);
    }

    @Override
    public void render(CastingStandBlockEntity stand, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(AnvilGeometry.renderRotationDegrees(
                stand.getBlockState().getValue(CastingStandBlock.FACING))));
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
        pose.translate(0, CastingStandBlock.BASE, 0); // подставка стоит на каменной плите

        CastingMoldVisuals.render(stand, partialTick, pose, buffers, light);

        boolean hasCrucible = !stand.getCrucible().isEmpty();
        Crucible.Data data = stand.getData();
        float temp = stand.getTemperature();
        // фаза разливки → наклон и сколько расплава в тигле
        float t = hasCrucible ? stand.pourTime(partialTick) : -1;
        float after = data.metal() * PourGeometry.PER_HALF, amount = after, tilt = 0;
        boolean flowing = false;
        if (t >= 0) {
            float before = after + stand.getPourCost() * PourGeometry.PER_HALF; // металл уже снят с тигля на сервере
            float start = PourGeometry.angleFor(before), end = PourGeometry.angleFor(after);
            int tiltT = CastingStandBlockEntity.TILT_TICKS, flowT = CastingStandBlockEntity.FLOW_TICKS;
            if (t < tiltT) {
                tilt = start * smooth(t / tiltT);
                amount = before;
            } else if (t <= tiltT + flowT) {
                float k = (t - tiltT) / flowT;
                tilt = Mth.lerp(1 - (1 - k) * (1 - k), start, end);
                amount = Mth.clamp(PourGeometry.capacity(tilt), after, before);
                flowing = amount > after + 0.05F || k < 0.9F;
            } else {
                tilt = end * smooth((CastingStandBlockEntity.POUR_TICKS - t) / tiltT);
            }
        }

        pose.pushPose();
        pose.translate(8, PIVOT_Y, PIVOT_Z);
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.translate(-8, -PIVOT_Y, -PIVOT_Z);
        pose.pushPose();
        pose.scale(16, 16, 16);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()),
                null, mc.getModelManager().getModel(CRADLE_MODEL), 1, 1, 1, light, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, RenderType.cutout());
        pose.popPose();
        boolean liquid = Crucible.isLiquid(data, temp) || t >= 0;
        // при разливке — металл, который льют: вылили всё — тигель пуст и «забыл» металл (пустой считается мифриловым),
        // и струя с каплями шла бледно-голубой вместо цвета железа
        var alloy = t >= 0 ? stand.getMoldAlloy() : data.alloy();
        float[] tint = liquid ? CrucibleVisuals.moltenTint(alloy, temp) : HeatVisuals.tint(com.immersivesmithing.smithing.Heat.visual(alloy.ingot(), temp));
        int hot = liquid ? CrucibleVisuals.moltenLight(light, temp) : HeatVisuals.light(light, temp);
        VertexConsumer vc = CrucibleVisuals.metalBuffer(buffers);
        var metal = CrucibleVisuals.sprite(liquid ? CrucibleVisuals.MOLTEN : alloy.metalTexture());
        if (hasCrucible) {
            pose.pushPose();
            pose.translate(0, CRUCIBLE_Y, CRUCIBLE_SHIFT_Z);
            // носиком назад, к форме; на подставке тигель всегда без крышки
            pose.translate(8, 0, 8);
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.translate(-8, 0, -8);
            CrucibleVisuals.render(pose, buffers, light, data, temp, Crucible.isQuartz(stand.getCrucible()), false, false);
            pose.popPose();
        }
        pose.popPose();
        if (!hasCrucible) {
            pose.popPose();
            return;
        }

        // расплав внутри — горизонтальная поверхность (в осях подставки, не тигля)
        float[] s = PourGeometry.surface(tilt, amount);
        if (s != null) {
            CrucibleVisuals.top(pose, vc, metal, CrucibleVisuals.IN0, s[1], CrucibleVisuals.IN1, s[2], s[0], tint, hot, -1, -1);
            // расплав булькает, пока тигель стоит ровно (при разливке — не до того)
            if (t < 0 && Crucible.isLiquid(data, temp) && s[2] - s[1] > 3) {
                CrucibleVisuals.bubbles(pose, vc, CrucibleVisuals.IN0, s[1], CrucibleVisuals.IN1, s[2], s[0], s[0] + 3, tint, hot,
                        stand.getBlockPos().asLong());
            }
        }
        if (flowing) {
            // струя тоньше, когда металла почти не осталось
            float w = 0.3F + 0.2F * Mth.clamp((amount - after) / PourGeometry.PER_HALF, 0, 1);
            renderStream(stand, pose, vc, metal, tilt, w, tint, hot);
        }
        // после разливки с носика срываются две капли расплава — в цвет металла
        if (t >= 0) renderDrips(pose, vc, metal, t, PourGeometry.angleFor(after), CrucibleVisuals.moltenTint(alloy, temp),
                CrucibleVisuals.moltenLight(light, temp));
        pose.popPose();
    }

    /** Скорость, с которой расплав слетает с носика, и «тяжесть» — пиксели (условные единицы времени). */
    private static final float SPOUT_SPEED = 1.0F, GRAVITY = 14.0F;

    /**
     * Струя — одна непрерывная трубка квадратного сечения: от края носика по жёлобу до кончика, дальше по параболе
     * вниз (сорвалась с носика вдоль него и падает) до песка формы. Сечения в соседних точках общие — без щелей.
     */
    private static void renderStream(CastingStandBlockEntity stand, PoseStack pose, VertexConsumer vc,
                                     net.minecraft.client.renderer.texture.TextureAtlasSprite sp,
                                     float tilt, float w, float[] tint, int light) {
        // путь: {y, z, x}
        java.util.List<float[]> path = new java.util.ArrayList<>();
        float[] lip = PourGeometry.rotate(PourGeometry.LIP_Y + w, PourGeometry.LIP_Z, tilt);
        path.add(new float[]{lip[0], lip[1], 8});
        float[] tip = PourGeometry.rotate(PourGeometry.TIP_Y + w, PourGeometry.TIP_Z, tilt);
        path.add(new float[]{tip[0], tip[1], 8});
        double a = Math.toRadians(tilt);
        float dy = (float) -Math.sin(a) * SPOUT_SPEED, dz = (float) Math.cos(a) * SPOUT_SPEED;
        float ty = CastingStandBlock.SAND_TOP - CastingStandBlock.DEPTH + 0.1F;
        float fall = Math.max(0.1F, tip[0] - ty);
        float tEnd = (float) ((dy + Math.sqrt(dy * dy + 2 * GRAVITY * fall)) / GRAVITY);
        // куда упала бы струя сама — и ближайший к этому пиксель отпечатка: струя доводится туда (по горизонтали —
        // плавно, чтобы падение оставалось параболой), так что всегда попадает в очертания заготовки
        float natZ = tip[1] + dz * tEnd;
        float[] aim = CastingMoldVisuals.aim(stand, 8, natZ);
        int steps = 10;
        for (int i = 1; i <= steps; i++) {
            float t = tEnd * i / steps, k = (float) i / steps, e = k * k;
            path.add(new float[]{tip[0] + dy * t - GRAVITY * t * t / 2, tip[1] + dz * t + (aim[1] - natZ) * e, 8 + (aim[0] - 8) * e});
        }
        // сечения: в плоскости YZ — перпендикуляр к пути, по X — ширина
        int n = path.size();
        float[][] up = new float[n][];
        for (int i = 0; i < n; i++) {
            float[] p0 = path.get(Math.max(0, i - 1)), p1 = path.get(Math.min(n - 1, i + 1));
            float ty2 = p1[0] - p0[0], tz2 = p1[1] - p0[1], len = (float) Math.sqrt(ty2 * ty2 + tz2 * tz2);
            if (len < 1e-4F) {
                ty2 = -1;
                tz2 = 0;
                len = 1;
            }
            up[i] = new float[]{tz2 / len * w, -ty2 / len * w};
        }
        PoseStack.Pose p = pose.last();
        float along = 0;
        float u0 = sp.getU(7.5F / 16), u1 = sp.getU(8.5F / 16);
        for (int i = 0; i + 1 < n; i++) {
            float[] a0 = path.get(i), a1 = path.get(i + 1);
            // бока трубки идут за смещением по X (струю ведёт к отпечатку)
            float seg = (float) Math.hypot(a1[0] - a0[0], a1[1] - a0[1]);
            float va = along % 16, vb = Math.min(16, va + seg);
            along += seg;
            float v0 = sp.getV(va / 16), v1 = sp.getV(vb / 16);
            float[] n0 = up[i], n1 = up[i + 1];
            // четыре грани трубки: «верх» и «низ» (±перпендикуляр), бока (±X)
            float ax0 = a0[2] - w, ax1 = a0[2] + w, bx0 = a1[2] - w, bx1 = a1[2] + w;
            for (int side = -1; side <= 1; side += 2) {
                float ay = a0[0] + n0[0] * side, az = a0[1] + n0[1] * side, by = a1[0] + n1[0] * side, bz = a1[1] + n1[1] * side;
                CrucibleVisuals.vertex(vc, p, ax0, ay, az, tint, u0, v0, light, 0, n0[0] * side, n0[1] * side);
                CrucibleVisuals.vertex(vc, p, ax1, ay, az, tint, u1, v0, light, 0, n0[0] * side, n0[1] * side);
                CrucibleVisuals.vertex(vc, p, bx1, by, bz, tint, u1, v1, light, 0, n1[0] * side, n1[1] * side);
                CrucibleVisuals.vertex(vc, p, bx0, by, bz, tint, u0, v1, light, 0, n1[0] * side, n1[1] * side);
                float xa = side < 0 ? ax0 : ax1, xb = side < 0 ? bx0 : bx1;
                CrucibleVisuals.vertex(vc, p, xa, a0[0] - n0[0], a0[1] - n0[1], tint, u0, v0, light, side, 0, 0);
                CrucibleVisuals.vertex(vc, p, xa, a0[0] + n0[0], a0[1] + n0[1], tint, u1, v0, light, side, 0, 0);
                CrucibleVisuals.vertex(vc, p, xb, a1[0] + n1[0], a1[1] + n1[1], tint, u1, v1, light, side, 0, 0);
                CrucibleVisuals.vertex(vc, p, xb, a1[0] - n1[0], a1[1] - n1[1], tint, u0, v1, light, side, 0, 0);
            }
        }
    }
    /** Капли после разливки: когда (тик разливки) капля начинает набухать на носике; набухает, потом падает. */
    private static final float[] DRIP_START = {CastingStandBlockEntity.TILT_TICKS + CastingStandBlockEntity.FLOW_TICKS + 1,
            CastingStandBlockEntity.TILT_TICKS + CastingStandBlockEntity.FLOW_TICKS + 7};
    private static final float DRIP_GROW = 5, DRIP_G = 0.7F;

    /**
     * Две капли расплава с носика, пока тигель возвращается: капля набухает на кончике носика (идёт вместе с ним),
     * срывается и падает отвесно, ускоряясь, до песка формы.
     */
    private static void renderDrips(PoseStack pose, VertexConsumer vc, net.minecraft.client.renderer.texture.TextureAtlasSprite sp,
                                    float t, float endTilt, float[] tint, int light) {
        int tiltT = CastingStandBlockEntity.TILT_TICKS;
        for (float start : DRIP_START) {
            float age = t - start;
            if (age < 0) continue;
            float release = start + DRIP_GROW;
            float at = Math.min(t, release);
            float tiltNow = endTilt * smooth((CastingStandBlockEntity.POUR_TICKS - at) / tiltT);
            float[] tip = PourGeometry.rotate(PourGeometry.TIP_Y, PourGeometry.TIP_Z, tiltNow);
            float r = 0.32F * Math.min(1, age / DRIP_GROW);
            float y = tip[0] - r, z = tip[1];
            if (t > release) {
                float f = t - release;
                y -= DRIP_G * f * f / 2;
                if (y < CastingStandBlock.SAND_TOP) continue; // упала в форму
            }
            float h = t > release ? r * 1.4F : r; // в падении чуть вытягивается
            box(pose.last(), vc, sp, 8 - r, y - h, z - r, 8 + r, y + h, z + r, tint, light);
        }
    }

    private static void box(PoseStack.Pose p, VertexConsumer vc, net.minecraft.client.renderer.texture.TextureAtlasSprite sp,
                            float x0, float y0, float z0, float x1, float y1, float z1, float[] tint, int light) {
        float u0 = sp.getU(7.5F / 16), u1 = sp.getU(8.5F / 16), v0 = sp.getV(7.5F / 16), v1 = sp.getV(8.5F / 16);
        float[][] f = {
                {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0},
                {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0},
                {x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, 0, 0, -1},
                {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1},
                {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0},
                {x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, 1, 0, 0}};
        for (float[] q : f) {
            CrucibleVisuals.vertex(vc, p, q[0], q[1], q[2], tint, u0, v0, light, q[12], q[13], q[14]);
            CrucibleVisuals.vertex(vc, p, q[3], q[4], q[5], tint, u0, v1, light, q[12], q[13], q[14]);
            CrucibleVisuals.vertex(vc, p, q[6], q[7], q[8], tint, u1, v1, light, q[12], q[13], q[14]);
            CrucibleVisuals.vertex(vc, p, q[9], q[10], q[11], tint, u1, v0, light, q[12], q[13], q[14]);
        }
    }

    @Override
    public AABB getRenderBoundingBox(CastingStandBlockEntity stand) {
        return new AABB(stand.getBlockPos()).inflate(1.0);
    }
}
