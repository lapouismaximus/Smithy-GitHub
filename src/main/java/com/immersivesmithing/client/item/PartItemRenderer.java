package com.immersivesmithing.client.item;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.client.TintedBuffers;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.smithing.Scale;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Деталь, покрытая окалиной, рисуется попиксельно (как обычная плоская иконка толщиной в пиксель):
 * по окалине — тёмные чешуйки (их больше с каждым слоем). Нагрев у деталей всегда поверх их собственной
 * текстуры — цвет каления и свечение даёт {@link TintedBuffers} у того, кто деталь рисует.
 * Обычные детали рисуются своей моделью — сюда их переключает свойство модели {@link #ALTERED}.
 */
public class PartItemRenderer extends BlockEntityWithoutLevelRenderer {
    public static final ResourceLocation ALTERED = ImmersiveSmithing.id("altered");

    public PartItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static boolean isAltered(ItemStack stack) {
        return Scale.of(stack) > 0 || hot(stack);
    }

    /** Деталь заметно горячее комнатной температуры — нагрев виден (стадия 2: в руке, на земле, в рамке). */
    private static boolean hot(ItemStack stack) {
        var level = Minecraft.getInstance().level;
        return level != null && stack.has(com.immersivesmithing.registry.ModDataComponents.HEAT.get())
                && com.immersivesmithing.smithing.Heat.of(stack, level) > com.immersivesmithing.smithing.Heat.AMBIENT + 5;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        var level = Minecraft.getInstance().level;
        if (context != ItemDisplayContext.GUI && level != null && (hot(stack) || Scale.level(stack) > 0.001F)) {
            // горячая или в окалине деталь вне инвентаря — так же, как на наковальне: своя текстура в цвете каления,
            // пиксели светятся и переливаются, чешуйки окалины (в инвентаре нагрев рисует HeatSlotDecorator)
            pose.pushPose();
            pose.translate(0.5F, 0.5F, 0.5F); // renderPart сам сдвигает модель предмета в куб 0..1
            MetalRenderer.renderPart(stack, com.immersivesmithing.smithing.Heat.of(stack, level), Scale.level(stack),
                    pose, buffers, light, level, 0);
            pose.popPose();
            return;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath()));
        boolean[] solid = new boolean[256];
        int w = sprite.contents().width(), h = sprite.contents().height();
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) solid[u + v * 16] = !sprite.contents().isTransparent(0, u * w / 16, v * h / 16);
        }
        // в ячейке — своя текстура, пиксели под окалиной — текселем чешуйки (та же отрисовка, что везде);
        // нагрев поверх рисует HeatSlotDecorator
        float[] cover = MetalRenderer.itemCover(solid, Scale.level(stack));
        MetalRenderer.renderItemPixels(MetalRenderer.ownTexels(solid), sprite, cover, com.immersivesmithing.smithing.Heat.AMBIENT,
                light, pose.last(), buffers.getBuffer(MetalRenderer.metalType()), com.immersivesmithing.smithing.Alloy.of(stack));
    }

}
