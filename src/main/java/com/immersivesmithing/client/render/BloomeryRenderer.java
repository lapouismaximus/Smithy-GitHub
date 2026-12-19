package com.immersivesmithing.client.render;

import com.immersivesmithing.client.TintedBuffers;
import com.immersivesmithing.client.HeatVisuals;
import com.immersivesmithing.block.BloomeryTapBlock;
import com.immersivesmithing.block.entity.BloomeryTapBlockEntity;
import com.immersivesmithing.smithing.Bloomery;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

/**
 * Штукофен: что видно в шахте сверху, через колошник (на поду — топливо, шихта, лужа расплава), и струя расплава из
 * носика летки в тигель перед ней, пока металл выпускают.
 */
public class BloomeryRenderer implements BlockEntityRenderer<BloomeryTapBlockEntity> {
    private static final ResourceLocation COAL = ResourceLocation.withDefaultNamespace("block/coal_block");
    private static final ResourceLocation GRAVEL = ResourceLocation.withDefaultNamespace("block/gravel");
    private static final ResourceLocation BRICK = com.immersivesmithing.ImmersiveSmithing.id("block/firebrick");
    private static final int FULL_BRIGHT = 0xF000F0;

    public BloomeryRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BloomeryTapBlockEntity b, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Direction facing = b.getBlockState().getValue(BloomeryTapBlock.FACING);
        VertexConsumer vc = CrucibleVisuals.metalBuffer(buffers);
        float t = b.getTemperature();

        // струя из носика летки в тигель перед ней (носик — в модели летки: жёлоб X 7..9, Y 11, до Z −5 спереди)
        float pour = b.pourProgress(partialTick);
        if (pour >= 0) {
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot())); // модель летки смотрит на север (−Z)
            pose.translate(-0.5, 0, -0.5);
            pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
            float w = 0.45F * (float) Math.sin(Math.PI * Math.min(1, pour)); // струя нарастает и иссякает
            float[] tint = CrucibleVisuals.moltenTint(b.getPourAlloy(), b.getPourTemp());
            int lit = CrucibleVisuals.moltenLight(light, b.getPourTemp());
            var sp = CrucibleVisuals.sprite(CrucibleVisuals.MOLTEN);
            // одна непрерывная трубка, как у тигля на литейной подставке: из отверстия летки по жёлобу носика
            // (дно Y 1,5, до кончика Z −6), с кончика — по параболе вниз в тигель на земле (дно внутри — Y 2 − 16)
            w = Math.max(0.15F, w);
            java.util.List<float[]> path = new java.util.ArrayList<>(); // {y, z}
            float top = 1.5F + w;
            path.add(new float[]{top, 0.5F});
            path.add(new float[]{top, -6.0F});
            float fall = top + 13.5F, reach = 2.0F;
            for (int i = 1; i <= 10; i++) {
                float k = i / 10.0F;
                path.add(new float[]{top - fall * k * k, -6.0F - reach * k});
            }
            tube(pose, vc, sp, path, w, tint, lit);
            pose.popPose();
        }

        if (!b.isFormed()) return;
        Direction back = facing.getOpposite();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        renderSlit(b, facing, t, partialTick, pose, buffers, vc, light, mc);
        int shaftLight = LevelRenderer.getLightColor(mc.level, b.shaft().above());
        pose.pushPose();
        pose.translate(back.getStepX(), 0, back.getStepZ()); // середина шахты — за леткой
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);

        // раскалённая кладка шахты: внутренние стенки светятся по жару горна (как камера плавильной печи)
        if (t > Heat.AMBIENT + 30) {
            var brick = CrucibleVisuals.sprite(BRICK);
            float[] tint = HeatVisuals.brickTint(t);
            int hot = HeatVisuals.brickLight(shaftLight, t);
            float e = 0.02F;
            for (int k = 0; k < 4; k++) {
                float y0 = k * 16, y1 = y0 + 16;
                // жар у пода сильнее — выше по шахте стенки чуть темнее
                float fade = 1 - 0.12F * k;
                float[] tk = {tint[0] * fade, tint[1] * fade, tint[2] * fade};
                quad(pose, vc, brick, 0, y0, e, 16, y0, e, 16, y1, e, 0, y1, e, tk, hot);
                quad(pose, vc, brick, 16, y0, 16 - e, 0, y0, 16 - e, 0, y1, 16 - e, 16, y1, 16 - e, tk, hot);
                quad(pose, vc, brick, e, y0, 16, e, y0, 0, e, y1, 0, e, y1, 16, tk, hot);
                quad(pose, vc, brick, 16 - e, y0, 0, 16 - e, y0, 16, 16 - e, y1, 16, 16 - e, y1, 0, tk, hot);
            }
        }

        float y = 0;
        // топливо — кусками вразнобой, как в горне: кусок — один положенный уголь; горит — тлеет
        int pieces = b.getFuelPieces();
        if (pieces > 0) {
            float time = (mc.level.getGameTime() % 100000L + partialTick) / 20.0F;
            long seed = b.getBlockPos().asLong() * 31L;
            // под — слоями по сетке 4 × 4 (слой закрывает его целиком; полный запас — 32 угля, 2 слоя), вразнобой
            for (int i = 0; i < pieces; i++) {
                int layer = i / 16, cell = MeltingFurnaceRenderer.shuffled(seed + layer, 16)[i % 16];
                net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(seed + i * 7919L);
                float shift = layer % 2 == 0 ? 0 : 2.0F;
                float cx = Math.min(14.5F, 2.0F + (cell % 4) * 4.0F + (r.nextFloat() - 0.5F) * 0.8F + shift);
                float cz = Math.max(1.5F, 2.0F + (cell / 4) * 4.0F + (r.nextFloat() - 0.5F) * 0.8F - shift * 0.5F);
                float cy = 0.6F + layer * 0.9F + r.nextFloat() * 0.2F;
                pose.pushPose();
                pose.translate(cx, cy, cz);
                pose.mulPose(Axis.YP.rotationDegrees(r.nextFloat() * 360));
                pose.mulPose(Axis.XP.rotationDegrees(90 + (r.nextFloat() - 0.5F) * 30));
                pose.scale(6.5F, 6.5F, 6.5F);
                MultiBufferSource buf = buffers;
                int l = shaftLight;
                if (b.isLit()) {
                    float phase = r.nextFloat() * net.minecraft.util.Mth.TWO_PI, speed = 0.7F + r.nextFloat() * 0.9F;
                    float wave = 0.5F + 0.5F * net.minecraft.util.Mth.sin(time * speed + phase);
                    float k = 0.5F + 0.5F * wave;
                    buf = new TintedBuffers(buffers, k, k * (0.55F + 0.45F * k), k * (0.35F + 0.5F * k));
                    l = FULL_BRIGHT;
                }
                mc.getItemRenderer().renderStatic(b.getFuelItem(), net.minecraft.world.item.ItemDisplayContext.FIXED, l,
                        net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, buf, mc.level, i);
                pose.popPose();
            }
            y = 1.2F + ((pieces - 1) / 16) * 0.9F;
        }
        // шихта — как уголь: слоем предметов поверх топлива, по предмету на штуку, вперемешку (16 на слой, 4 × 4)
        java.util.List<net.minecraft.world.item.ItemStack> items = new java.util.ArrayList<>();
        for (var s : b.getCharge()) for (int k = 0; k < s.getCount(); k++) items.add(s.copyWithCount(1));
        if (!items.isEmpty()) {
            long seed = b.getBlockPos().asLong() * 53L + 11;
            java.util.Collections.shuffle(items, new java.util.Random(seed)); // руда и уголь вперемешку
            int heat = HeatVisuals.light(shaftLight, t);
            float[] ht = HeatVisuals.tint(t);
            MultiBufferSource tinted = ht[0] < 0.999F || ht[1] < 0.999F || ht[2] < 0.999F
                    ? new TintedBuffers(buffers, ht[0], ht[1], ht[2]) : buffers;
            float base = y;
            for (int i = 0; i < items.size(); i++) {
                int layer = i / 16, cell = MeltingFurnaceRenderer.shuffled(seed + layer, 16)[i % 16];
                net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(seed + i * 6151L);
                float shift = layer % 2 == 0 ? 1.0F : -1.0F; // сдвиг от сетки угля
                float cx = Math.max(1.5F, Math.min(14.5F, 2.0F + (cell % 4) * 4.0F + (r.nextFloat() - 0.5F) * 0.8F + shift));
                float cz = Math.max(1.5F, Math.min(14.5F, 2.0F + (cell / 4) * 4.0F + (r.nextFloat() - 0.5F) * 0.8F + shift * 0.5F));
                float cy = base + 0.3F + layer * 0.7F + r.nextFloat() * 0.15F;
                pose.pushPose();
                pose.translate(cx, cy, cz);
                pose.mulPose(Axis.YP.rotationDegrees(r.nextFloat() * 360));
                pose.mulPose(Axis.XP.rotationDegrees(90 + (r.nextFloat() - 0.5F) * 30));
                pose.scale(6.0F, 6.0F, 6.0F);
                mc.getItemRenderer().renderStatic(items.get(i), net.minecraft.world.item.ItemDisplayContext.FIXED, heat,
                        net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, tinted, mc.level, i);
                pose.popPose();
            }
            y = base + 0.6F + ((items.size() - 1) / 16) * 0.7F;
        }
        // расплав — лужей, растущей с количеством
        if (b.getMolten() > 0) {
            float h = 0.5F + 3.5F * b.getMolten() / (float) Bloomery.CAPACITY_HALVES;
            boolean liquid = b.isLiquid();
            float[] tint = liquid ? CrucibleVisuals.moltenTint(b.getAlloy(), t) : HeatVisuals.tint(t);
            CrucibleVisuals.top(pose, vc, CrucibleVisuals.sprite(liquid ? CrucibleVisuals.MOLTEN : b.getAlloy().metalTexture()),
                    1.5F, 1.5F, 14.5F, 14.5F, y + h, tint, liquid ? CrucibleVisuals.moltenLight(light, t) : HeatVisuals.light(light, t), -1, -1);
        }
        pose.popPose();
    }

    /**
     * Щель летки (передняя грань: X 6,5..9,5, Y 1,5..3 над дном носика) показывает, что лежит у пода: расплав,
     * застывший металл, уголь (тлеет, если горит) или шихту; пусто — остаётся тёмная щель текстуры.
     */
    private static void renderSlit(BloomeryTapBlockEntity b, Direction facing, float t, float partialTick, PoseStack pose,
                                   MultiBufferSource buffers, VertexConsumer vc, int light, Minecraft mc) {
        net.minecraft.client.renderer.texture.TextureAtlasSprite sp;
        float[] tint;
        int lit;
        if (b.getMolten() > 0 && b.isLiquid()) {
            sp = CrucibleVisuals.sprite(CrucibleVisuals.MOLTEN);
            tint = CrucibleVisuals.moltenTint(b.getAlloy(), t);
            lit = CrucibleVisuals.moltenLight(light, t);
        } else if (b.getMolten() > 0) {
            sp = CrucibleVisuals.sprite(b.getAlloy().metalTexture());
            tint = HeatVisuals.tint(t);
            lit = HeatVisuals.light(light, t);
        } else if (b.getFuelPieces() > 0) {
            sp = mc.getItemRenderer().getModel(b.getFuelItem(), mc.level, null, 0).getParticleIcon();
            if (b.isLit()) {
                float time = (mc.level.getGameTime() % 100000L + partialTick) / 20.0F;
                float k = 0.75F + 0.25F * net.minecraft.util.Mth.sin(time * 1.3F);
                tint = new float[]{k, k * (0.55F + 0.45F * k), k * (0.35F + 0.5F * k)};
                lit = FULL_BRIGHT;
            } else {
                tint = new float[]{1, 1, 1};
                lit = light;
            }
        } else if (!b.getCharge().isEmpty()) {
            sp = CrucibleVisuals.sprite(GRAVEL);
            tint = HeatVisuals.tint(t);
            lit = HeatVisuals.light(light, t);
        } else {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot())); // модель летки смотрит на север (−Z)
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
        PoseStack.Pose p = pose.last();
        // тексели — по размеру щели, без растяжения
        float u0 = sp.getU(6.5F / 16), u1 = sp.getU(9.5F / 16), v0 = sp.getV(6.5F / 16), v1 = sp.getV(8.0F / 16);
        float z = -0.01F;
        CrucibleVisuals.vertex(vc, p, 9.5F, 1.5F, z, tint, u0, v1, lit, 0, 0, -1);
        CrucibleVisuals.vertex(vc, p, 6.5F, 1.5F, z, tint, u1, v1, lit, 0, 0, -1);
        CrucibleVisuals.vertex(vc, p, 6.5F, 3.0F, z, tint, u1, v0, lit, 0, 0, -1);
        CrucibleVisuals.vertex(vc, p, 9.5F, 3.0F, z, tint, u0, v0, lit, 0, 0, -1);
        pose.popPose();
    }

    /**
     * Трубка квадратного сечения (полуширина w, по X — вокруг 8) вдоль пути {y, z}: сечения в соседних точках
     * общие — без щелей; текстура расплава идёт вдоль струи.
     */
    private static void tube(PoseStack pose, VertexConsumer vc, net.minecraft.client.renderer.texture.TextureAtlasSprite sp,
                             java.util.List<float[]> path, float w, float[] tint, int light) {
        int n = path.size();
        float[][] up = new float[n][];
        for (int i = 0; i < n; i++) {
            float[] p0 = path.get(Math.max(0, i - 1)), p1 = path.get(Math.min(n - 1, i + 1));
            float ty = p1[0] - p0[0], tz = p1[1] - p0[1], len = (float) Math.sqrt(ty * ty + tz * tz);
            if (len < 1e-4F) {
                ty = -1;
                tz = 0;
                len = 1;
            }
            up[i] = new float[]{tz / len * w, -ty / len * w};
        }
        PoseStack.Pose p = pose.last();
        float along = 0;
        float u0 = sp.getU(7.5F / 16), u1 = sp.getU(8.5F / 16);
        float x0 = 8 - w, x1 = 8 + w;
        for (int i = 0; i + 1 < n; i++) {
            float[] a = path.get(i), b = path.get(i + 1);
            float seg = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
            float va = along % 16, vb = Math.min(16, va + seg);
            along += seg;
            float v0 = sp.getV(va / 16), v1 = sp.getV(vb / 16);
            float[] n0 = up[i], n1 = up[i + 1];
            for (int side = -1; side <= 1; side += 2) {
                float ay = a[0] + n0[0] * side, az = a[1] + n0[1] * side, by = b[0] + n1[0] * side, bz = b[1] + n1[1] * side;
                CrucibleVisuals.vertex(vc, p, x0, ay, az, tint, u0, v0, light, 0, n0[0] * side, n0[1] * side);
                CrucibleVisuals.vertex(vc, p, x1, ay, az, tint, u1, v0, light, 0, n0[0] * side, n0[1] * side);
                CrucibleVisuals.vertex(vc, p, x1, by, bz, tint, u1, v1, light, 0, n1[0] * side, n1[1] * side);
                CrucibleVisuals.vertex(vc, p, x0, by, bz, tint, u0, v1, light, 0, n1[0] * side, n1[1] * side);
                float x = side < 0 ? x0 : x1;
                CrucibleVisuals.vertex(vc, p, x, a[0] - n0[0], a[1] - n0[1], tint, u0, v0, light, side, 0, 0);
                CrucibleVisuals.vertex(vc, p, x, a[0] + n0[0], a[1] + n0[1], tint, u1, v0, light, side, 0, 0);
                CrucibleVisuals.vertex(vc, p, x, b[0] + n1[0], b[1] + n1[1], tint, u1, v1, light, side, 0, 0);
                CrucibleVisuals.vertex(vc, p, x, b[0] - n1[0], b[1] - n1[1], tint, u0, v1, light, side, 0, 0);
            }
        }
    }

    /** Четырёхугольник a-b-c-d (блок 16 × 16), видно с обеих сторон. */
    private static void quad(PoseStack pose, VertexConsumer vc, net.minecraft.client.renderer.texture.TextureAtlasSprite sp,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float[] tint, int light) {
        PoseStack.Pose p = pose.last();
        float u0 = sp.getU0(), u1 = sp.getU1(), v0 = sp.getV0(), v1 = sp.getV1();
        CrucibleVisuals.vertex(vc, p, ax, ay, az, tint, u0, v1, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, bx, by, bz, tint, u1, v1, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, cx, cy, cz, tint, u1, v0, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, dx, dy, dz, tint, u0, v0, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, dx, dy, dz, tint, u0, v0, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, cx, cy, cz, tint, u1, v0, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, bx, by, bz, tint, u1, v1, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, ax, ay, az, tint, u0, v1, light, 0, 1, 0);
    }

    @Override
    public AABB getRenderBoundingBox(BloomeryTapBlockEntity b) {
        return new AABB(b.getBlockPos()).inflate(2.0).expandTowards(0, 4, 0);
    }
}
