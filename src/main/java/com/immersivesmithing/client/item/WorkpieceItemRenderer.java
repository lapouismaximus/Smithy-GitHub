package com.immersivesmithing.client.item;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Metal;
import com.immersivesmithing.smithing.Scale;
import com.immersivesmithing.smithing.Stretch;
import com.immersivesmithing.smithing.WorkpieceData;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Поковка (недокованная заготовка) рисуется из своих пикселей — ровно той формой, что выросла на наковальне:
 * плоская иконка толщиной в пиксель, клетка сетки (x, z) → пиксель иконки (15 − x, 15 − z), как у готовой детали
 * на наковальне. Цвет каждого пикселя — тексель иконки материала, из которого он вырос; горячая поковка
 * подкрашена цветом каления, окалина — тёмными чешуйками.
 */
public class WorkpieceItemRenderer extends BlockEntityWithoutLevelRenderer {
    public WorkpieceItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        WorkpieceData data = stack.get(ModDataComponents.WORKPIECE.get());
        var level = Minecraft.getInstance().level;
        if (data == null || level == null) return;
        TextureAtlasSprite sprite = MetalRenderer.icon(data.material(), level);
        int[] src = sources(stack, context == ItemDisplayContext.GUI);
        if (src == null) return;
        // в инвентаре нагрев рисует HeatSlotDecorator (цвет и переливание поверх иконки) — здесь без него
        float t = stack.has(ModDataComponents.HEAT.get()) && context != ItemDisplayContext.GUI
                ? Heat.of(stack, level) : Heat.AMBIENT;
        boolean[] solid = new boolean[256];
        for (int i = 0; i < 256; i++) solid[i] = src[i] >= 0;
        // своя текстура в цвете каления; пиксели под окалиной — текселем чешуйки (та же отрисовка, что везде)
        float[] cover = MetalRenderer.itemCover(solid, Scale.level(stack));
        PoseStack.Pose p = pose.last();
        MetalRenderer.renderItemPixels(src, sprite, cover, t, light, p, buffers.getBuffer(MetalRenderer.metalType()),
                com.immersivesmithing.smithing.Alloy.of(stack));
        // горячая поковка вне инвентаря (в руке, на земле) — пиксели светятся и переливаются, как на наковальне
        if (context != ItemDisplayContext.GUI) MetalRenderer.renderPixelGlow(solid, cover, t, p, buffers);
    }

    /**
     * Пиксели иконки поковки: для каждого пикселя (u + v·16) — тексель материала, из которого он вырос, −1 — пусто.
     * На наковальне форма сдвинута к центру — в иконке возвращаем её на место пикселей иконки детали.
     */
    @org.jetbrains.annotations.Nullable
    static int[] sources(ItemStack stack, boolean centered) {
        int[] src = sources(stack);
        if (src == null || !centered) return src;
        // в ячейке инвентаря — металл по центру иконки (как бы он ни лежал в форме)
        int minU = 16, maxU = -1, minV = 16, maxV = -1;
        for (int i = 0; i < 256; i++) {
            if (src[i] < 0) continue;
            int u = i & 15, v = i >> 4;
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            minV = Math.min(minV, v);
            maxV = Math.max(maxV, v);
        }
        if (maxU < 0) return src;
        int du = Math.floorDiv(15 - minU - maxU, 2), dv = Math.floorDiv(15 - minV - maxV, 2);
        if (du == 0 && dv == 0) return src;
        int[] out = new int[256];
        java.util.Arrays.fill(out, -1);
        for (int i = 0; i < 256; i++) {
            if (src[i] >= 0) out[((i & 15) + du) + ((i >> 4) + dv) * 16] = src[i];
        }
        return out;
    }

    @org.jetbrains.annotations.Nullable
    static int[] sources(ItemStack stack) {
        WorkpieceData data = stack.get(ModDataComponents.WORKPIECE.get());
        var level = Minecraft.getInstance().level;
        if (data == null || level == null) return null;
        int[] shift = data.target()
                .flatMap(id -> level.getRecipeManager().byKey(id))
                .filter(h -> h.value() instanceof com.immersivesmithing.recipe.AnvilForgingRecipe)
                .map(h -> ((com.immersivesmithing.recipe.AnvilForgingRecipe) h.value()).centerShift())
                .orElse(new int[]{0, 0});
        int[] src = new int[256];
        java.util.Arrays.fill(src, -1);
        for (Metal.Px p : data.metal().pixels()) {
            int c = Stretch.cellOf(p);
            int u = 15 - ((c & 15) - shift[0]), v = 15 - ((c >> 4) - shift[1]);
            if (u < 0 || u > 15 || v < 0 || v > 15) continue;
            int i = u + v * 16;
            if (src[i] < 0) src[i] = p.src();
        }
        return src;
    }

}
