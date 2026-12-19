package com.immersivesmithing.client.render;

import com.immersivesmithing.client.ShadedModel;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.BellowsBlock;
import com.immersivesmithing.block.entity.BellowsBlockEntity;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;

/**
 * Подвижная часть мехов: кожаный мех и верхняя доска с ручкой. При качке доска плавно опускается
 * (мех сжимается с 6 до 2 пикселей) и так же плавно поднимается.
 */
public class BellowsRenderer implements BlockEntityRenderer<BellowsBlockEntity> {
    public static final ModelResourceLocation TOP_MODEL =
            ModelResourceLocation.standalone(ImmersiveSmithing.id("block/bellows_top"));
    public static final ModelResourceLocation LEATHER_MODEL =
            ModelResourceLocation.standalone(ImmersiveSmithing.id("block/bellows_leather"));
    public static final ModelResourceLocation CONNECTOR_MODEL =
            ModelResourceLocation.standalone(ImmersiveSmithing.id("block/bellows_connector"));
    /** Высота меха в покое и сжатого, пиксели; он стоит на нижней доске (верх Y 2). */
    private static final float OPEN = 6, CLOSED = 2, BASE = 2;

    public BellowsRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BellowsBlockEntity bellows, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        if (bellows.getLevel() == null) return;
        float c = bellows.compression(bellows.getLevel().getGameTime() + partialTick);
        float height = OPEN + (CLOSED - OPEN) * c;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(AnvilGeometry.renderRotationDegrees(
                bellows.getBlockState().getValue(BellowsBlock.FACING))));
        pose.translate(-0.5, 0, -0.5);
        // мех: модель высотой в 1 пиксель, растянутая на текущую высоту
        pose.pushPose();
        pose.translate(0, BASE / 16.0F, 0);
        pose.scale(1, height, 1);
        ShadedModel.render(pose.last(), buffers, mc.getModelManager().getModel(LEATHER_MODEL), 1, 1, 1, light);
        pose.popPose();
        // патрубок с фланцем: сопло входит в стену горна, печи или фурму штукофена
        if (BellowsBlock.canHook(bellows.getLevel(), bellows.getBlockPos(), bellows.getBlockState().getValue(BellowsBlock.FACING))) {
            ShadedModel.render(pose.last(), buffers, mc.getModelManager().getModel(CONNECTOR_MODEL), 1, 1, 1, light);
        }
        // верхняя доска с ручкой — на мехе
        pose.pushPose();
        pose.translate(0, (BASE + height) / 16.0F, 0);
        ShadedModel.render(pose.last(), buffers, mc.getModelManager().getModel(TOP_MODEL), 1, 1, 1, light);
        pose.popPose();
        pose.popPose();
    }
}
