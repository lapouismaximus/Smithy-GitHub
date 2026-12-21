package com.immersivesmithing.client.render;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.block.QuenchTubBlock;
import com.immersivesmithing.block.SandBarrelBlock;
import com.immersivesmithing.block.entity.MetalVesselBlockEntity;
import com.immersivesmithing.block.entity.QuenchTubBlockEntity;
import com.immersivesmithing.smithing.Scale;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Деталь в сосуде: в бочке с песком — стоймя, воткнутая в песок (торчит кончик), в закалочном чане — плашмя на дне,
 * вдоль чана. Рисуется тем же {@link MetalRenderer#renderPart}, что в горне, — с цветом каления остывающей детали.
 */
public class VesselRenderer<T extends MetalVesselBlockEntity> implements BlockEntityRenderer<T> {
    /** В масштабе наковальни и горна: пиксель иконки = полпикселя блока. */
    private static final float BARREL_SCALE = (float) com.immersivesmithing.smithing.AnvilGeometry.GRID_SCALE,
            TUB_SCALE = (float) com.immersivesmithing.smithing.AnvilGeometry.GRID_SCALE;
    /** Сколько пикселей иконки торчит из песка. */
    private static final int TIP_PIXELS = 5;

    public VesselRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(T vessel, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int light, int overlay) {
        Level level = vessel.getLevel();
        ItemStack item = vessel.getItem();
        if (level != null && vessel instanceof QuenchTubBlockEntity tub) renderLiquid(tub, partialTick, poseStack, buffer, light);
        if (level != null && vessel instanceof com.immersivesmithing.block.entity.SandBarrelBlockEntity barrel) {
            // песок и детали в бочке затеняются, как блоки: у стенок бочки и в глубине — темнее, у стен вокруг — тень
            var state = barrel.getBlockState();
            if (state.hasProperty(SandBarrelBlock.SAND) && state.getValue(SandBarrelBlock.SAND)) {
                float[] ao = com.immersivesmithing.client.WorldShade.topCorners(level, barrel.getBlockPos().above());
                com.immersivesmithing.client.WorldShade.Field field = (x, y, z) -> barrelShade(ao, x, y, z);
                renderSand(state, poseStack, com.immersivesmithing.client.WorldShade.wrap(buffer, barrel.getBlockPos(), field, 0), light);
                if (!item.isEmpty()) {
                    renderBarrel(barrel, level, (int) barrel.getBlockPos().asLong(), poseStack, buffer, light, field);
                }
            }
            return;
        }
        if (level == null || item.isEmpty()) return;
        float temperature = vessel.temperatureAt(level.getGameTime());
        int seed = (int) vessel.getBlockPos().asLong();
        poseStack.pushPose();
        if (vessel instanceof QuenchTubBlockEntity) {
            // плашмя, в масштабе наковальни; середина детали — в центре чана, её длинная ось — вдоль длинной стенки
            float s = TUB_SCALE;
            float[] axis = layout(item);
            poseStack.translate(0.5, QuenchTubBlock.ITEM_Y + s * 0.5 / 16.0, 0.5);
            if (!QuenchTubBlock.alongX(vessel.getBlockState())) poseStack.mulPose(Axis.YP.rotationDegrees(90));
            poseStack.scale(s, s, s);
            poseStack.mulPose(Axis.XP.rotationDegrees(-90));
            poseStack.mulPose(Axis.ZP.rotation(-axis[2]));
            poseStack.translate(-axis[0], -axis[1], 0);
        } else {
            float s = BARREL_SCALE;
            // верхний непустой ряд иконки — на TIP_PIXELS пикселей над песком
            int top = topRow(item);
            double centre = SandBarrelBlock.SAND_Y + TIP_PIXELS * s / 16.0 - s * (0.5 - top / 16.0);
            poseStack.translate(0.5, centre, 0.5);
            poseStack.mulPose(Axis.YP.rotationDegrees(Math.floorMod(seed * 37, 180) - 90));
            poseStack.scale(s, s, s);
        }
        MetalRenderer.renderPart(item, temperature, Scale.level(item), poseStack, buffer, light, level, seed);
        poseStack.popPose();
    }

    /**
     * Поверхность жидкости в чане: своя анимированная текстура у каждой жидкости ({@code block/quench_tub_<имя>}),
     * высота — по запасу (полный, половина), плавно опускается после закалки. При смешивании новая жидкость
     * расходится от середины поверх старой и проступает целиком.
     */
    private static void renderLiquid(QuenchTubBlockEntity tub, float partialTick, PoseStack poseStack,
                                     MultiBufferSource buffer, int light) {
        if (!tub.showsLiquid(partialTick)) return;
        com.immersivesmithing.smithing.Tempering.Medium liquid = tub.visibleLiquid();
        if (liquid == null) return;
        float y = (float) tub.surfaceY(partialTick);
        boolean alongX = QuenchTubBlock.alongX(tub.getBlockState());
        com.mojang.blaze3d.vertex.VertexConsumer vc = buffer.getBuffer(net.minecraft.client.renderer.Sheets.translucentCullBlockSheet());
        com.immersivesmithing.smithing.Tempering.Medium from = tub.mixingFrom();
        float mix = tub.mixProgress(partialTick);
        if (from != null && mix < 1.0F) {
            surface(vc, poseStack, from, y, alongX, 1.0F, 1.0F, light);
            // новая жидкость: пятно растёт от середины и набирает плотность
            float grow = mix < 0.6F ? mix / 0.6F : 1.0F;
            grow = 1 - (1 - grow) * (1 - grow);
            float alpha = mix < 0.6F ? 0.85F : 0.85F + 0.15F * (mix - 0.6F) / 0.4F;
            surface(vc, poseStack, liquid, y + 0.0015F, alongX, Math.max(0.08F, grow), alpha, light);
        } else {
            surface(vc, poseStack, liquid, y, alongX, 1.0F, 1.0F, light);
        }
    }

    /** Прямоугольник поверхности (внутри стенок 12 × 6 пикселей), ужатый к середине в {@code size} раз. */
    public static void surface(com.mojang.blaze3d.vertex.VertexConsumer vc, PoseStack poseStack,
                                com.immersivesmithing.smithing.Tempering.Medium liquid, float y, boolean alongX,
                                float size, float alpha, int light) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(com.immersivesmithing.ImmersiveSmithing.id("block/quench_tub_" + liquid.getSerializedName()));
        // вдоль X: x 2..14, z 5..11 пикселей; поперёк — наоборот
        float hx = 6 * size, hz = 3 * size;
        float x0 = 8 - hx, x1 = 8 + hx, z0 = 8 - hz, z1 = 8 + hz;
        float u0 = sprite.getU(x0 / 16F), u1 = sprite.getU(x1 / 16F), v0 = sprite.getV(z0 / 16F), v1 = sprite.getV(z1 / 16F);
        int lit = liquid.glows ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light;
        int a = Math.round(alpha * 255);
        PoseStack.Pose pose = poseStack.last();
        float[][] p = alongX
                ? new float[][]{{x0, z0}, {x0, z1}, {x1, z1}, {x1, z0}}
                : new float[][]{{z0, x0}, {z1, x0}, {z1, x1}, {z0, x1}};
        float[][] uv = {{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}};
        if (!alongX) {
            // поперёк: обход против часовой сверху сохраняем (иначе грань смотрит вниз)
            p = new float[][]{p[0], p[3], p[2], p[1]};
            uv = new float[][]{uv[0], uv[3], uv[2], uv[1]};
        }
        for (int i = 0; i < 4; i++) {
            vc.addVertex(pose, p[i][0] / 16F, y, p[i][1] / 16F).setColor(255, 255, 255, a)
                    .setUv(uv[i][0], uv[i][1]).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                    .setLight(lit).setNormal(pose, 0, 1, 0);
        }
    }

    /** Середины четвертей бочки (смещение от центра, пиксели блока): внутри бочки 14 × 14, четверть — 7 × 7. */
    private static final float QUARTER = 3.5F;
    private static final float[][] QUARTERS = {{-QUARTER, -QUARTER}, {QUARTER, -QUARTER}, {QUARTER, QUARTER}, {-QUARTER, QUARTER}};
    /** Сколько места от середины четверти до её края (с зазором до стенки и соседа), пиксели блока. */
    private static final float ROOM = 3.15F;
    /** Пол бочки под песком, пиксели блока (ниже деталь не уходит). */
    private static final float FLOOR = 1.5F;
    /** Какая доля высоты детали уходит в песок: не меньше полпикселя и не больше… */
    private static final float SINK_SHARE = 0.4F, SINK_MIN = 0.75F;
    /** Разброс: наклон в плоскости детали и разворот вокруг вертикали, градусы. */
    private static final float LEAN = 6.0F, TURN = 12.0F;

    /**
     * Детали, воткнутые в песок стоймя, каждая в своей четверти: длинная ось детали выпрямлена вертикально (как
     * клинок на подставке для остывания, только стоймя), с небольшим наклоном и разворотом. В песок уходит часть
     * детали — малая торчит почти целиком. Вся деталь (и над песком, и под ним) помещается в своей четверти, не задевая
     * стенок и соседей, и не уходит ниже дна; линия песка проходит посередине пикселя детали, а не по его грани.
     */
    /**
     * Затенение внутри бочки: ванильная тень от блоков вокруг (по верхней грани бочки), у стенок бочки — темнее
     * (стенки заслоняют свет), и чем глубже под краем — тем темнее.
     */
    private static float barrelShade(float[] ao, float x, float y, float z) {
        float edge = Math.min(Math.min(x, 1 - x), Math.min(z, 1 - z)) * 16 - 1; // пикселей до внутренней стенки
        float wall = 1 - 0.3F * Math.max(0, 1 - Math.max(0, edge) / 4.0F);
        float depth = 1 - 0.012F * Math.max(0, 16 - y * 16);
        return com.immersivesmithing.client.WorldShade.bilinear(ao, x, z) * wall * depth;
    }

    /**
     * Песок в бочке (раньше — грань модели блока): сеткой по пикселю, чтобы тень у стенок шла плавно. Текстура — песок
     * своего вида; свет — как у блока.
     */
    private static void renderSand(net.minecraft.world.level.block.state.BlockState state, PoseStack poseStack,
                                   MultiBufferSource buffer, int light) {
        var kind = state.getValue(SandBarrelBlock.KIND);
        TextureAtlasSprite sp = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(net.minecraft.resources.ResourceLocation.withDefaultNamespace("block/" + kind.getSerializedName()));
        com.mojang.blaze3d.vertex.VertexConsumer vc = buffer.getBuffer(net.minecraft.client.renderer.RenderType.cutout());
        PoseStack.Pose pose = poseStack.last();
        float y = (float) SandBarrelBlock.SAND_Y;
        for (int px = 1; px < 15; px++) {
            for (int pz = 1; pz < 15; pz++) {
                float x0 = px / 16F, x1 = (px + 1) / 16F, z0 = pz / 16F, z1 = (pz + 1) / 16F;
                float u0 = sp.getU(x0), u1 = sp.getU(x1), v0 = sp.getV(z0), v1 = sp.getV(z1);
                vc.addVertex(pose, x0, y, z0).setColor(255, 255, 255, 255).setUv(u0, v0).setLight(light).setNormal(pose, 0, 1, 0);
                vc.addVertex(pose, x0, y, z1).setColor(255, 255, 255, 255).setUv(u0, v1).setLight(light).setNormal(pose, 0, 1, 0);
                vc.addVertex(pose, x1, y, z1).setColor(255, 255, 255, 255).setUv(u1, v1).setLight(light).setNormal(pose, 0, 1, 0);
                vc.addVertex(pose, x1, y, z0).setColor(255, 255, 255, 255).setUv(u1, v0).setLight(light).setNormal(pose, 0, 1, 0);
            }
        }
    }

    private static void renderBarrel(com.immersivesmithing.block.entity.SandBarrelBlockEntity barrel, Level level, int seed,
                                     PoseStack poseStack, MultiBufferSource world, int light,
                                     com.immersivesmithing.client.WorldShade.Field field) {
        long now = level.getGameTime();
        float s = BARREL_SCALE;
        float px = 16 * s; // пикселей блока в единице модели предмета
        for (int i = 0; i < barrel.count(); i++) {
            ItemStack item = barrel.entry(i).item();
            int slot = barrel.slotOf(i);
            int itemSeed = seed + slot * 7919;
            net.minecraft.util.RandomSource rnd = net.minecraft.util.RandomSource.create(itemSeed * 31L + slot);
            float lean = (rnd.nextFloat() * 2 - 1) * LEAN, turn = (rnd.nextFloat() * 2 - 1) * TURN;
            boolean flip = rnd.nextBoolean();

            // поворот в плоскости детали: длинная ось — вертикально, верхний конец остаётся верхним
            float[] l = layoutFull(item);
            double r = l[3] < 1.3F ? 0 : (l[2] >= 0 ? Math.PI / 2 - l[2] : -Math.PI / 2 - l[2]);
            // клинок меча — вверх ногами: остриём в песок, хвостовиком вверх, как меч, воткнутый в землю
            if (com.immersivesmithing.smithing.ToolParts.isBlade(item)) r += Math.PI;
            r += Math.toRadians(lean);
            double c = Math.cos(r), sn = Math.sin(r);
            float half = (float) ((Math.abs(c) + Math.abs(sn)) / 32);
            float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y0 = Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
            for (float[] p : opaquePixels(item)) {
                float x = (float) (p[0] * c - p[1] * sn), y = (float) (p[0] * sn + p[1] * c);
                x0 = Math.min(x0, x - half);
                x1 = Math.max(x1, x + half);
                y0 = Math.min(y0, y - half);
                y1 = Math.max(y1, y + half);
            }
            if (x1 < x0) continue;

            // ширина в плоскости и толщина (пиксель иконки), пиксели блока
            float w = (x1 - x0) * px, th = px / 16;
            // разворот вокруг вертикали: плоскость детали — от центра бочки к стенке, с разбросом
            float[] q = QUARTERS[slot % QUARTERS.length];
            double yaw = Math.toDegrees(Math.atan2(-q[1], q[0])) + turn + (flip ? 180 : 0);
            double yr = Math.toRadians(yaw);
            float fit = (float) Math.max(Math.abs(Math.cos(yr)) * w / 2 + Math.abs(Math.sin(yr)) * th / 2,
                    Math.abs(Math.sin(yr)) * w / 2 + Math.abs(Math.cos(yr)) * th / 2);
            float k = fit > ROOM ? ROOM / fit : 1.0F; // широкая не по диагонали — чуть меньше, но в своей четверти

            // глубина: доля высоты, не ниже дна; линия песка — посередине пикселя детали
            float h = (y1 - y0) * px * k;
            float sandPx = (float) (SandBarrelBlock.SAND_Y * 16);
            float pix = th * k;
            float depth = Math.min(Math.max(h * SINK_SHARE, SINK_MIN), sandPx - FLOOR);
            depth = (float) (Math.floor(depth / pix) * pix + pix / 2);
            if (depth > sandPx - FLOOR) depth -= pix;

            poseStack.pushPose();
            poseStack.translate(0.5 + q[0] / 16.0, (sandPx - depth) / 16.0, 0.5 + q[1] / 16.0);
            poseStack.mulPose(Axis.YP.rotationDegrees((float) yaw));
            poseStack.scale(s * k, s * k, s * k);
            poseStack.translate(-(x0 + x1) / 2, -y0, 0);
            poseStack.mulPose(Axis.ZP.rotation((float) r));
            float temp = barrel.temperatureAt(i, now);
            MultiBufferSource buffer = com.immersivesmithing.client.WorldShade.wrap(world, barrel.getBlockPos(), field,
                    com.immersivesmithing.client.HeatVisuals.glow(temp));
            MetalRenderer.renderPart(item, temp, Scale.level(item), poseStack, buffer, light, level, itemSeed);
            poseStack.popPose();
        }
    }
    /**
     * Где деталь на иконке и как она вытянута: центр её непрозрачных пикселей (x, y — в координатах модели предмета,
     * от −0,5 до 0,5, y вверх) и угол её длинной оси к горизонтали иконки, радианы.
     */
    static float[] layout(ItemStack stack) {
        float[] l = layoutFull(stack);
        return new float[]{l[0], l[1], l[2]};
    }

    /** То же и ещё вытянутость (отношение длинной оси к короткой, ≥ 1) — 4-м числом. */
    static float[] layoutFull(ItemStack stack) {
        TextureAtlasSprite sprite = sprite(stack);
        int w = sprite.contents().width(), h = sprite.contents().height();
        double n = 0, sx = 0, sy = 0, sxx = 0, syy = 0, sxy = 0;
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                if (sprite.contents().isTransparent(0, u * w / 16, v * h / 16)) continue;
                double x = (u + 0.5) / 16.0 - 0.5, y = 0.5 - (v + 0.5) / 16.0;
                n++;
                sx += x;
                sy += y;
                sxx += x * x;
                syy += y * y;
                sxy += x * y;
            }
        }
        if (n == 0) return new float[]{0, 0, 0, 1};
        double cx = sx / n, cy = sy / n;
        double vxx = sxx / n - cx * cx, vyy = syy / n - cy * cy, vxy = sxy / n - cx * cy;
        double angle = 0.5 * Math.atan2(2 * vxy, vxx - vyy);
        double mid = (vxx + vyy) / 2, d = Math.sqrt((vxx - vyy) * (vxx - vyy) / 4 + vxy * vxy);
        double elong = Math.sqrt((mid + d) / Math.max(1e-6, mid - d));
        return new float[]{(float) cx, (float) cy, (float) angle, (float) elong};
    }

    /**
     * Границы непрозрачных пикселей иконки в координатах модели предмета (−0,5…0,5, y вверх):
     * {minX, maxX, minY, maxY}; пустая иконка — вся.
     */
    /** Центры непрозрачных пикселей иконки {x, y} в координатах модели предмета (−0,5…0,5, y вверх). */
    static java.util.List<float[]> opaquePixels(ItemStack stack) {
        TextureAtlasSprite sprite = sprite(stack);
        int w = sprite.contents().width(), h = sprite.contents().height();
        java.util.List<float[]> out = new java.util.ArrayList<>();
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                if (sprite.contents().isTransparent(0, u * w / 16, v * h / 16)) continue;
                out.add(new float[]{(u + 0.5F) / 16 - 0.5F, 0.5F - (v + 0.5F) / 16});
            }
        }
        return out;
    }

    static float[] bounds(ItemStack stack) {
        TextureAtlasSprite sprite = sprite(stack);
        int w = sprite.contents().width(), h = sprite.contents().height();
        int u0 = 16, u1 = -1, v0 = 16, v1 = -1;
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                if (sprite.contents().isTransparent(0, u * w / 16, v * h / 16)) continue;
                u0 = Math.min(u0, u);
                u1 = Math.max(u1, u);
                v0 = Math.min(v0, v);
                v1 = Math.max(v1, v);
            }
        }
        if (u1 < 0) return new float[]{-0.5F, 0.5F, -0.5F, 0.5F};
        return new float[]{u0 / 16.0F - 0.5F, (u1 + 1) / 16.0F - 0.5F, 0.5F - (v1 + 1) / 16.0F, 0.5F - v0 / 16.0F};
    }

    /** Текстура иконки — из модели предмета (layer0); имя текстуры не всегда совпадает с предметом (пакеты — …_rough). */
    private static TextureAtlasSprite sprite(ItemStack stack) {
        return Minecraft.getInstance().getItemRenderer().getModel(stack, null, null, 0).getParticleIcon();
    }

    /** Верхний ряд иконки, где есть непрозрачные пиксели (0 — самый верх). */
    private static int topRow(ItemStack stack) {
        TextureAtlasSprite sprite = sprite(stack);
        int w = sprite.contents().width(), h = sprite.contents().height();
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                if (!sprite.contents().isTransparent(0, u * w / 16, v * h / 16)) return v;
            }
        }
        return 0;
    }
}
