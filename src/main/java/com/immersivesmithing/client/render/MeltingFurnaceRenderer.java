package com.immersivesmithing.client.render;

import com.immersivesmithing.client.TintedBuffers;
import com.immersivesmithing.client.HeatVisuals;
import com.immersivesmithing.client.ShadedModel;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.MeltingFurnaceBlock;
import com.immersivesmithing.block.entity.MeltingFurnaceBlockEntity;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

/**
 * Плавильная печь: огонь и угли в топке, раскалённая кладка камеры (светится по температуре камеры), тигель внутри,
 * железная дверца на петлях (открывается плавно), из щели закрытой дверцы — свет жара. Координаты — пиксели нижнего
 * блока (камера — Y 16..32, перед — Z 0).
 */
public class MeltingFurnaceRenderer implements BlockEntityRenderer<MeltingFurnaceBlockEntity> {
    public static final ModelResourceLocation DOOR_MODEL =
            ModelResourceLocation.standalone(ImmersiveSmithing.id("block/melting_furnace_door"));
    private static final ResourceLocation FIRE = ResourceLocation.withDefaultNamespace("block/fire_0");
    private static final ResourceLocation COAL = ResourceLocation.withDefaultNamespace("block/coal_block");
    private static final ResourceLocation BRICK = ImmersiveSmithing.id("block/firebrick");
    private static final int FULL_BRIGHT = 0xF000F0;
    /** Камера внутри (пиксели нижнего блока). */
    private static final float CX0 = 3, CX1 = 13, CY0 = 18, CY1 = 30, CZ0 = 0, CZ1 = 14;

    public MeltingFurnaceRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(MeltingFurnaceBlockEntity f, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        // дверца плавно
        long now = System.nanoTime();
        float dt = f.doorNanos == 0 ? 0 : Math.min(0.1F, (now - f.doorNanos) / 1.0e9F);
        f.doorNanos = now;
        f.doorAnim = Math.max(0, Math.min(1, f.doorAnim + (f.isDoorOpen() ? dt : -dt) * 3.0F));
        float door = f.doorAnim * f.doorAnim * (3 - 2 * f.doorAnim);
        int upperLight = LevelRenderer.getLightColor(mc.level, f.getBlockPos().above());

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(AnvilGeometry.renderRotationDegrees(f.getBlockState().getValue(MeltingFurnaceBlock.FACING))));
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
        VertexConsumer vc = CrucibleVisuals.metalBuffer(buffers);

        // топка: угли и огонь
        // топливо — кусками вразнобой, как в горне: чем больше запас, тем больше кусков; горит — тлеет
        int pieces = f.getFuelPieces();
        if (pieces > 0) {
            float time = (mc.level.getGameTime() % 100000L + partialTick) / 20.0F;
            long seed = f.getBlockPos().asLong() * 31L;
            // топка — слоями по сетке 2 × 4 на всё дно (полная — 32 угля, 4 слоя), в слое ячейки заполняются вразнобой
            for (int i = 0; i < pieces; i++) {
                int layer = i / 8, cell = shuffled(seed + layer, 8)[i % 8];
                net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(seed + i * 7919L);
                float shift = layer % 2 == 0 ? 0 : 1.0F; // нечётные слои сдвинуты
                float x = 6.0F + (cell % 2) * 4.0F + (r.nextFloat() - 0.5F) * 0.8F + shift * 0.5F;
                float z = 2.8F + (cell / 2) * 2.6F + (r.nextFloat() - 0.5F) * 0.6F - shift * 0.6F;
                float y = 3.6F + layer * 0.5F + r.nextFloat() * 0.15F;
                pose.pushPose();
                pose.translate(x, y, z);
                pose.mulPose(Axis.YP.rotationDegrees(r.nextFloat() * 360));
                pose.mulPose(Axis.XP.rotationDegrees(90 + (r.nextFloat() - 0.5F) * 30));
                pose.scale(5.5F, 5.5F, 5.5F);
                MultiBufferSource b = buffers;
                int l = light;
                if (f.isLit()) {
                    float phase = r.nextFloat() * net.minecraft.util.Mth.TWO_PI, speed = 0.7F + r.nextFloat() * 0.9F;
                    // тление как в горне: кусок медленно разгорается и притухает в своём ритме, притухая — краснеет
                    float wave = 0.5F + 0.5F * net.minecraft.util.Mth.sin(time * speed + phase);
                    float flick = 0.5F + 0.5F * net.minecraft.util.Mth.sin(time * speed * 4.3F + phase * 2.0F);
                    float k = 0.45F + 0.45F * wave + 0.1F * flick;
                    b = new TintedBuffers(buffers, k, k * (0.55F + 0.45F * k), k * (0.35F + 0.5F * k));
                    l = FULL_BRIGHT;
                }
                mc.getItemRenderer().renderStatic(f.getFuelItem(), net.minecraft.world.item.ItemDisplayContext.FIXED, l,
                        OverlayTexture.NO_OVERLAY, pose, b, mc.level, i);
                pose.popPose();
            }
        }
        // растопка (бумага, палки) — плашмя в топке поверх углей; тлеет — тёмная с красным жаром
        var kindling = f.getKindlingItems();
        if (!kindling.isEmpty()) {
            float time = (mc.level.getGameTime() % 100000L + partialTick) / 20.0F;
            long seed = f.getBlockPos().asLong() * 131L + 17;
            float baseY = f.getFuel() > 0 ? 4.6F : 3.6F;
            for (int i = 0; i < kindling.size(); i++) {
                net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(seed + i * 4513L);
                float x = 6.5F + (i % 2) * 3 + (r.nextFloat() - 0.5F) * 1.2F;
                float z = 4.0F + (i / 2) * 4 + (r.nextFloat() - 0.5F) * 1.2F;
                pose.pushPose();
                pose.translate(x, baseY + i * 0.02F, z);
                pose.mulPose(Axis.YP.rotationDegrees(r.nextFloat() * 360));
                pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.scale(5, 5, 5);
                MultiBufferSource b = buffers;
                int l = light;
                if (f.isSmoldering()) {
                    float k = 0.55F + 0.15F * net.minecraft.util.Mth.sin(time * 2.3F + i);
                    b = new TintedBuffers(buffers, k, k * 0.6F, k * 0.45F);
                    l = FULL_BRIGHT;
                }
                mc.getItemRenderer().renderStatic(kindling.get(i), net.minecraft.world.item.ItemDisplayContext.FIXED, l,
                        net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, b, mc.level, i);
                pose.popPose();
            }
        }
        // горение — как в горне: без языков пламени, только тлеющее топливо

        // камера: раскалённая кладка (внутренние грани поверх модели, чуть внутри)
        float chamber = f.getChamber();
        if (chamber > Heat.AMBIENT + 30) {
            TextureAtlasSprite brick = CrucibleVisuals.sprite(BRICK);
            float[] tint = HeatVisuals.brickTint(chamber);
            int hot = HeatVisuals.brickLight(upperLight, chamber);
            float e = 0.02F;
            // пол, потолок, задняя стенка, бока
            CrucibleVisuals.top(pose, vc, brick, CX0, CZ0, CX1, CZ1, CY0 + e, tint, hot, -1, -1);
            wall(pose, vc, brick, CX0, CY1 - e, CZ0, CX1, CY1 - e, CZ0, CX1, CY1 - e, CZ1, CX0, CY1 - e, CZ1, tint, hot);
            wall(pose, vc, brick, CX0, CY0, CZ1 - e, CX1, CY0, CZ1 - e, CX1, CY1, CZ1 - e, CX0, CY1, CZ1 - e, tint, hot);
            wall(pose, vc, brick, CX0 + e, CY0, CZ0, CX0 + e, CY0, CZ1, CX0 + e, CY1, CZ1, CX0 + e, CY1, CZ0, tint, hot);
            wall(pose, vc, brick, CX1 - e, CY0, CZ0, CX1 - e, CY0, CZ1, CX1 - e, CY1, CZ1, CX1 - e, CY1, CZ0, tint, hot);
        }

        // тигель в камере
        var content = f.getContent();
        if (!content.isEmpty()) {
            int cl = HeatVisuals.light(upperLight, chamber);
            pose.pushPose();
            pose.translate(0, CY0, -1);
            if (SmithingForgeBlockEntity.isRawCrucible(content)) {
                CrucibleVisuals.renderRaw(pose, buffers, cl, content, f.getContentTemp());
            } else if (Crucible.is(content)) {
                CrucibleVisuals.render(pose, buffers, cl, Crucible.of(content), f.getContentTemp(), Crucible.isQuartz(content), true);
            }
            pose.popPose();
        }

        // дверца на петлях (ось — левый край проёма X 3, Z 0), из щели — свет жара
        pose.pushPose();
        pose.translate(CX0, 16, 0);
        pose.mulPose(Axis.YP.rotationDegrees(100 * door));
        pose.translate(-CX0, 0, 0);
        pose.pushPose();
        pose.scale(16, 16, 16);
        ShadedModel.render(pose.last(), buffers, mc.getModelManager().getModel(DOOR_MODEL), 1, 1, 1, upperLight);
        pose.popPose();
        if (chamber > 450) {
            float[] c = Heat.glowColor(chamber);
            float k = Math.min(1, (chamber - 450) / 700);
            float[] tint = {c[0] * k, c[1] * k, c[2] * k};
            // щель смотровая в дверце (модель дверцы — X 3..13, Y 2..14, Z −0.75..0)
            wall(pose, vc, CrucibleVisuals.sprite(CrucibleVisuals.MOLTEN), 6, 8, -0.8F, 10, 8, -0.8F, 10, 9, -0.8F, 6, 9, -0.8F,
                    tint, FULL_BRIGHT);
        }
        pose.popPose();
        pose.popPose();
    }

    /** Порядок ячеек 0..n−1, перемешанный по seed (постоянный для блока). */
    static int[] shuffled(long seed, int n) {
        int[] order = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(seed);
        for (int i = n - 1; i > 0; i--) {
            int j = r.nextInt(i + 1), tmp = order[i];
            order[i] = order[j];
            order[j] = tmp;
        }
        return order;
    }

    /** Четырёхугольник a-b-c-d с текстурой по пикселям (1 тексель = 1 пиксель, по наибольшему размаху). */
    private static void wall(PoseStack pose, VertexConsumer vc, TextureAtlasSprite sp,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float[] tint, int light) {
        PoseStack.Pose p = pose.last();
        float w = Math.min(16, (float) Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az)));
        float h = Math.min(16, (float) Math.sqrt((dx - ax) * (dx - ax) + (dy - ay) * (dy - ay) + (dz - az) * (dz - az)));
        float u0 = sp.getU(0), u1 = sp.getU(w / 16), v0 = sp.getV(0), v1 = sp.getV(h / 16);
        CrucibleVisuals.vertex(vc, p, ax, ay, az, tint, u0, v1, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, bx, by, bz, tint, u1, v1, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, cx, cy, cz, tint, u1, v0, light, 0, 1, 0);
        CrucibleVisuals.vertex(vc, p, dx, dy, dz, tint, u0, v0, light, 0, 1, 0);
    }

    @Override
    public AABB getRenderBoundingBox(MeltingFurnaceBlockEntity f) {
        return new AABB(f.getBlockPos()).expandTowards(0, 2, 0).inflate(1.0);
    }
}
