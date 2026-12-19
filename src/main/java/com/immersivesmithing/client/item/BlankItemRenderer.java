package com.immersivesmithing.client.item;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Metal;
import com.immersivesmithing.smithing.Scale;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Кузнечные заготовки ({@code iron_blank}, {@code small_iron_blank}) везде — в инвентаре, в руке, на земле, в рамке —
 * рисуются той же объёмной моделью, что лежит на наковальне: воксельный брусок из {@link Metal#blank}, тем же
 * {@link MetalRenderer}. Поэтому и нагрев у них такой же, как у всех деталей: своя текстура в цвете каления,
 * пиксели светятся и переливаются.
 *
 * <p>Повороты по видам задаёт JSON-модель ({@code builtin/entity}, блок {@code display}); здесь брусок только
 * ставится в центр куба модели и масштабируется: в мире 1 воксель = 1 пиксель предмета, в ячейке инвентаря —
 * крупнее, чтобы брусок занимал ячейку.</p>
 */
public class BlankItemRenderer extends BlockEntityWithoutLevelRenderer {
    /** Вне инвентаря: воксель наковальни (1/32 блока) → пиксель предмета (1/16 куба модели). */
    private static final float WORLD_SCALE = 2.0F;
    /** В ячейке: длинная сторона бруска — такая доля куба модели… */
    private static final float SLOT_FILL = 1.0F;
    /** …но не крупнее этого (малая заготовка 2×2 иначе стала бы огромной). */
    private static final float SLOT_MAX_SCALE = 8.0F;

    public BlankItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        // деревянная форма — брусок той же заготовки, в своей текстуре (ели)
        net.minecraft.world.item.Item shape = com.immersivesmithing.smithing.Blanks.formShape(stack.getItem());
        Metal metal = Metal.blank(shape != null ? shape : stack.getItem());
        if (metal.pixels().isEmpty()) return;
        // рамка бруска в клетках сетки наковальни
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (Metal.Px p : metal.pixels()) {
            float x = p.x() / (float) Metal.SUB, z = p.z() / (float) Metal.SUB;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x + 1);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z + 1);
        }
        double v = AnvilGeometry.VOXEL;
        float longest = Math.max(maxX - minX, maxZ - minZ) * (float) v;
        float k = context == ItemDisplayContext.GUI ? Math.min(SLOT_MAX_SCALE, SLOT_FILL / longest) : WORLD_SCALE;
        double cx = AnvilGeometry.ORIGIN + (minX + maxX) / 2 * v, cz = AnvilGeometry.ORIGIN + (minZ + maxZ) / 2 * v;
        double cy = AnvilGeometry.SURFACE_Y + v / 2;

        float temperature = stack.has(ModDataComponents.HEAT.get()) ? Heat.of(stack, level) : Heat.AMBIENT;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5); // центр куба модели
        // без вида (иконка клещей в инвентаре) — брусок лицом к зрителю, а не ребром
        if (context == ItemDisplayContext.NONE) pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(90));
        pose.scale(k, k, k);
        pose.translate(-cx, -cy, -cz); // центр бруска на наковальне → в центр
        MetalRenderer.render(metal, null, stack.getItem(), temperature, Scale.level(stack), pose, buffers, light,
                level, null, 0, null);
        pose.popPose();
    }
}
