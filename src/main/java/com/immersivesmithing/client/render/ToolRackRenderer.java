package com.immersivesmithing.client.render;

import com.immersivesmithing.block.ToolRackBlock;
import com.immersivesmithing.block.entity.ToolRackBlockEntity;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * Инструменты на доске: каждый висит на своём крючке головой вверх — диагональ иконки повёрнута отвесно, лицом
 * от стены; в обычном размере предмета (пиксель иконки — полпикселя блока).
 */
public class ToolRackRenderer implements BlockEntityRenderer<ToolRackBlockEntity> {
    private static final float SIZE = 8.0F;
    /** Длина повёрнутой отвесно иконки (диагональ рисунка инструмента), пиксели. */
    private static final float LENGTH = SIZE * 1.41F * 0.85F;
    /** Сдвиг каждого следующего слоя от доски, пиксели: чуть больше толщины иконки (1/16 от SIZE). */
    private static final float LAYER = SIZE / 16.0F + 0.05F;

    public ToolRackRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(ToolRackBlockEntity rack, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(AnvilGeometry.renderRotationDegrees(rack.getBlockState().getValue(ToolRackBlock.FACING))));
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
        for (int i = 0; i < ToolRackBlockEntity.HOOKS; i++) {
            var tool = rack.get(i);
            if (tool.isEmpty()) continue;
            pose.pushPose();
            // крючок — у правого края места; инструмент висит под ним, перед доской
            // шахматкой: через крючок инструмент на толщину иконки ближе к зрителю — соседи перекрываются без
            // мерцания, а от доски никто не отходит дальше одного слоя
            // полировальный камень висит за дырочку: она — на самом крючке, камень под ней
            boolean stone = tool.is(com.immersivesmithing.registry.ModItems.POLISHING_STONE.get());
            pose.translate(ToolRackBlock.HOOK_X[i], ToolRackBlock.HOOK_Y + 0.5F - (stone ? 0 : LENGTH / 2),
                    ToolRackBlock.BOARD_Z0 - 1.0F - (i % 2) * LAYER);
            pose.mulPose(Axis.YP.rotationDegrees(180));
            // клещи висят губками вверх, камень — дырочкой вверх, остальное — рукоятью вверх (головой вниз)
            // огниво — за кольцо кресала (левый верхний угол иконки), кремень внизу
            boolean flint = tool.is(net.minecraft.world.item.Items.FLINT_AND_STEEL);
            pose.mulPose(Axis.ZP.rotationDegrees(flint ? -45 : stone || tool.is(com.immersivesmithing.registry.ModTags.TONGS) ? 45 : 225));
            pose.scale(SIZE, SIZE, SIZE);
            if (stone) pose.translate(-com.immersivesmithing.item.PolishingStoneItem.HOLE_X,
                    -com.immersivesmithing.item.PolishingStoneItem.HOLE_Y, 0);
            mc.getItemRenderer().renderStatic(tool, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                    mc.level, i);
            pose.popPose();
        }
        pose.popPose();
    }
}
