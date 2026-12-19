package com.immersivesmithing.client.render;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.MortarBlock;
import com.immersivesmithing.block.entity.MortarBlockEntity;
import com.immersivesmithing.client.scene.MortarStationBehavior;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Ступка: содержимое лежит плашмя на дне чаши, пестик — отдельной моделью. В покое он стоит наискось,
 * опираясь на край; в открытой сцене — прямо посередине и ходит вверх-вниз за мышью.
 */
public class MortarRenderer implements BlockEntityRenderer<MortarBlockEntity> {
    public static final ModelResourceLocation PESTLE_MODEL =
            ModelResourceLocation.standalone(ImmersiveSmithing.id("block/mortar_pestle"));
    /** Ход пестика, пиксели: от дна до верха. */
    public static final float TRAVEL = 7.0F;
    /** Места предметов на дне {x, z} и размер их иконки. */
    private static final float[][] SPOTS = {{6.6F, 6.6F}, {9.4F, 9.4F}, {9.4F, 6.6F}, {6.6F, 9.4F}};
    private static final float ICON = 3.6F;

    public MortarRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(MortarBlockEntity mortar, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(AnvilGeometry.renderRotationDegrees(
                mortar.getBlockState().getValue(MortarBlock.FACING))));
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F); // дальше — пиксели блока

        // содержимое: по иконке на предмет, не больше четырёх
        int spot = 0;
        for (ItemStack s : mortar.getContents()) {
            for (int i = 0; i < s.getCount() && spot < SPOTS.length; i++, spot++) {
                pose.pushPose();
                pose.translate(SPOTS[spot][0], MortarBlock.FLOOR + 0.05F + spot * 0.02F, SPOTS[spot][1]);
                pose.mulPose(Axis.YP.rotationDegrees(spot * 67.0F));
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                pose.scale(ICON, ICON, ICON);
                mc.getItemRenderer().renderStatic(s, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                        pose, buffers, mc.level, 0);
                pose.popPose();
            }
        }

        // выжатое масло — тёмная гладь в чаше (текстура масла в закалочном чане)
        if (mortar.hasOil()) {
            var sprite = mc.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                    .apply(ImmersiveSmithing.id("block/quench_tub_oil"));
            var vc = buffers.getBuffer(Sheets.translucentCullBlockSheet());
            var last = pose.last();
            float y = MortarBlock.FLOOR + 2.5F, a = 3.6F, b = 12.4F;
            float[][] p = {{a, a}, {a, b}, {b, b}, {b, a}};
            for (float[] q : p) {
                vc.addVertex(last, q[0], y, q[1]).setColor(255, 255, 255, 230)
                        .setUv(sprite.getU((q[0] - a) / (b - a)), sprite.getV((q[1] - a) / (b - a)))
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(last, 0, 1, 0);
            }
        }

        // пестик
        MortarStationBehavior scene = MortarStationBehavior.activeAt(mortar.getBlockPos());
        // толчёт другой игрок — пестик ходит, как у него в сцене
        var remote = scene == null ? com.immersivesmithing.network.StationPosePacket.Client.mortarAt(mortar.getBlockPos()) : null;
        if (remote != null) remote.smooth(System.currentTimeMillis());
        pose.pushPose();
        if (scene != null || remote != null) {
            float lift = scene != null ? scene.pestleLift() : remote.shownLift;
            pose.translate(8, MortarBlock.FLOOR + lift * TRAVEL, 8);
        } else {
            // наискось: низ у дна чуть сбоку, верх опирается на дальний правый край
            pose.translate(7.2F, MortarBlock.FLOOR, 7.4F);
            pose.mulPose(Axis.XP.rotationDegrees(16));
            pose.mulPose(Axis.ZP.rotationDegrees(-14));
        }
        pose.scale(16, 16, 16);
        pose.translate(-0.5, 0, -0.5);
        var model = mc.getModelManager().getModel(PESTLE_MODEL);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(),
                buffers.getBuffer(Sheets.cutoutBlockSheet()), null, model, 1.0F, 1.0F, 1.0F, light,
                OverlayTexture.NO_OVERLAY, ModelData.EMPTY, RenderType.cutout());
        pose.popPose();

        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(MortarBlockEntity mortar) {
        return new AABB(mortar.getBlockPos()).expandTowards(0, 1, 0);
    }
}
