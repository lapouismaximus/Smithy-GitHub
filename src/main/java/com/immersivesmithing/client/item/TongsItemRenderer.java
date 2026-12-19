package com.immersivesmithing.client.item;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.client.render.CrucibleVisuals;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Scale;
import com.immersivesmithing.smithing.WorkpieceData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Клещи с металлом в губках. Модель клещей — {@code builtin/entity}: сначала рисуется обычная плоская модель
 * {@code item/smithing_tongs_base}, затем зажатый предмет.
 *
 * <p>Всё зажатое держится <b>перпендикулярно плоскости клещей, за середину</b> — и заготовка с поковкой,
 * и готовые навершия инструментов. Заготовка и поковка — объёмной воксельной сеткой, остальные предметы (детали,
 * навершия) — своей иконкой, положенной так же, как она лежит на наковальне (пиксель (u, v) = воксель
 * (15 − u, 15 − v)). Поэтому обе ветки рисуются в координатах наковальни, а затем одним поворотом
 * переносятся в губки. В инвентаре — плоская иконка (ребром она читалась бы как чёрточка).</p>
 */
public class TongsItemRenderer extends BlockEntityWithoutLevelRenderer {
    public static final ModelResourceLocation BASE_MODEL =
            ModelResourceLocation.standalone(ImmersiveSmithing.id("item/smithing_tongs_base"));

    /**
     * Точка захвата — кончик клещей: общий угол двух крайних пикселей губок, (13, 2) и (14, 3) иконки
     * (доли иконки, y вверх). Зажатый предмет держится за середину ровно в этой точке.
     */
    private static final float JAW_X = 14.0F / 16, JAW_Y = 1 - 3.0F / 16;
    /** В мире (рука, земля, рамка) предмет не сдвигается от точки захвата. */
    private static final float HELD_LIFT = 0, HELD_FORWARD = 0;

    /**
     * Натуральный масштаб: воксель зажатого предмета в мире — как на наковальне (1/32 блока). Клещи в каждом виде
     * уже уменьшены своим масштабом из модели ({@code item/smithing_tongs}), поэтому сетку увеличиваем обратно.
     */
    private static float gridScale(ItemDisplayContext context) {
        return switch (context) {
            case THIRD_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND -> 1 / 0.85F;
            case FIRST_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND -> 1 / 0.68F;
            case GROUND -> 1 / 0.5F;
            default -> 1.0F;
        };
    }

    /** Масштаб сетки для текущего вида (ставится в начале {@link #renderByItem}). */
    private float gridInTongs = 1.0F;

    public TongsItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
                             MultiBufferSource buffer, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        ItemRenderer itemRenderer = mc.getItemRenderer();
        BakedModel base = mc.getModelManager().getModel(BASE_MODEL);
        itemRenderer.renderModelLists(base, stack, light, overlay, poseStack,
                ItemRenderer.getFoilBufferDirect(buffer, Sheets.translucentItemSheet(), true, stack.hasFoil()));

        ItemStack held = SmithingTongsItem.getHeld(stack);
        if (held.isEmpty() || mc.level == null) return;
        gridInTongs = gridScale(context);
        // в ячейке клещи остаются как есть, зажатое — значком в углу (TongsSlotDecorator)
        if (context == ItemDisplayContext.GUI) return;
        if (com.immersivesmithing.block.entity.SmithingForgeBlockEntity.isRawCrucible(held)) {
            poseStack.pushPose();
            poseStack.translate(JAW_X + HELD_FORWARD, JAW_Y + HELD_LIFT - 0.22F, 0.5F);
            poseStack.scale(0.5F / 16.0F, 0.5F / 16.0F, 0.5F / 16.0F);
            poseStack.translate(-8, 0, -8);
            CrucibleVisuals.renderRaw(poseStack, buffer, light, held);
            poseStack.popPose();
            return;
        }
        if (com.immersivesmithing.smithing.Crucible.is(held)) {
            // тигель зажат за край губками: висит на кончике клещей, вдвое меньше блока
            float temperature = Heat.of(held, mc.level);
            poseStack.pushPose();
            poseStack.translate(JAW_X + HELD_FORWARD, JAW_Y + HELD_LIFT - 0.22F, 0.5F);
            poseStack.scale(0.5F / 16.0F, 0.5F / 16.0F, 0.5F / 16.0F);
            poseStack.translate(-8, 0, -8);
            CrucibleVisuals.render(poseStack, buffer, light,
                    com.immersivesmithing.smithing.Crucible.settle(com.immersivesmithing.smithing.Crucible.of(held), temperature),
                    temperature, com.immersivesmithing.smithing.Crucible.isQuartz(held));
            poseStack.popPose();
            return;
        }
        com.immersivesmithing.smithing.Metal metal = heldMetal(held);
        if (metal != null) {
            // заготовку и поковку держат за середину: центр рамки, охватывающей металл
            WorkpieceData data = held.get(ModDataComponents.WORKPIECE.get());
            var recipe = data == null ? null : data.target().flatMap(id -> mc.level.getRecipeManager().byKey(id))
                    .filter(h -> h.value() instanceof com.immersivesmithing.recipe.AnvilForgingRecipe)
                    .map(h -> (com.immersivesmithing.recipe.AnvilForgingRecipe) h.value()).orElse(null);
            java.util.List<Integer> cells = recipe != null ? recipe.cells() : null;
            if (metal.pixels().isEmpty()) return;
            java.util.List<float[]> px = new java.util.ArrayList<>();
            for (var p : metal.pixels()) {
                px.add(new float[]{p.x() / (float) com.immersivesmithing.smithing.Metal.SUB,
                        p.z() / (float) com.immersivesmithing.smithing.Metal.SUB});
            }
            float[] center = grip(px);
            poseStack.pushPose();
            toAnvilSpace(poseStack, center);
            MetalRenderer.render(metal, cells,
                    data != null ? data.material() : held.getItem(), Heat.of(held, mc.level), Scale.level(held),
                    poseStack, buffer, light, mc.level, null, 0, null, true);
            poseStack.popPose();
        } else {
            float[] center = iconCenter(itemRenderer, held, mc);
            if (center == null) return;
            poseStack.pushPose();
            toAnvilSpace(poseStack, center);
            renderLyingIcon(itemRenderer, held, poseStack, buffer, light, mc);
            poseStack.popPose();
        }
    }

    /** Металл в губках: поковка — свои пиксели, кузнечная заготовка (или слиток) — пиксели заготовки. */
    @Nullable
    private static com.immersivesmithing.smithing.Metal heldMetal(ItemStack held) {
        WorkpieceData data = held.get(ModDataComponents.WORKPIECE.get());
        if (data != null) return data.metal();
        // сварочный пакет — не брусок: в губках своей иконкой, как деталь
        if (!com.immersivesmithing.smithing.Blanks.isUnforgedPlate(held.getItem())
                && (held.is(ModTags.ANVIL_WORKABLE) || com.immersivesmithing.smithing.Blanks.isBrick(held))) {
            return com.immersivesmithing.smithing.Metal.blank(held.getItem());
        }
        return null;
    }
    /**
     * Переход «губки клещей ← координаты наковальни»: сетка поворачивается так, что её −X (от хвостовика
     * к бруску) уходит от губок наружу по диагонали клещей; толщина (Y сетки) — поперёк клещей в их плоскости,
     * ширина (Z сетки) — по нормали к плоскости клещей. Точка grip (x, z) сетки (в клетках, см. {@link #grip}) на
     * середине толщины нижнего слоя — ровно на общем ребре губок.
     */
    private void toAnvilSpace(PoseStack poseStack, float[] grip) {
        float r = (float) Math.sqrt(0.5);
        org.joml.Matrix3f basis = new org.joml.Matrix3f(
                -r, -r, 0,   // X сетки (к хвостовику) → к ручкам клещей
                -r, r, 0,    // Y сетки (толщина) → поперёк клещей в их плоскости
                0, 0, -1);   // Z сетки → по нормали к плоскости клещей
        double v = AnvilGeometry.VOXEL, origin = AnvilGeometry.ORIGIN;
        poseStack.translate(JAW_X + HELD_FORWARD, JAW_Y + HELD_LIFT, 0.5F);
        poseStack.mulPose(new org.joml.Quaternionf().setFromNormalized(basis));
        poseStack.scale(gridInTongs, gridInTongs, gridInTongs);
        poseStack.translate(-(origin + grip[0] * v), -(AnvilGeometry.SURFACE_Y + 0.5 * v), -(origin + grip[1] * v));
    }

    /**
     * Где губки берут предмет: середина грани пикселя. Берётся пиксель, ближайший к середине рамки предмета, и его
     * грань по X (поперёк сетки), обращённая к середине: x — на грани, z — посередине пикселя. Пиксели — их левые
     * нижние углы в клетках (пиксель занимает [x, x + 1] × [z, z + 1]).
     */
    private static float[] grip(java.util.List<float[]> pixels) {
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        for (float[] p : pixels) {
            minX = Math.min(minX, p[0]);
            maxX = Math.max(maxX, p[0] + 1);
            minZ = Math.min(minZ, p[1]);
            maxZ = Math.max(maxZ, p[1] + 1);
        }
        float cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2;
        float[] best = pixels.get(0);
        float bestD = Float.MAX_VALUE;
        for (float[] p : pixels) {
            float dx = p[0] + 0.5F - cx, dz = p[1] + 0.5F - cz;
            float d = dx * dx + dz * dz;
            if (d < bestD - 1e-4F) {
                bestD = d;
                best = p;
            }
        }
        float face = cx >= best[0] + 0.5F ? best[0] + 1 : best[0];
        return new float[]{face, best[1] + 0.5F};
    }

    /**
     * Где губки берут иконку (хвостовика у наверший больше нет): {@link #grip} по непрозрачным пикселям,
     * в координатах сетки — пиксель (u, v) = клетка (15 − u, 15 − v).
     */
    @Nullable
    private static float[] iconCenter(ItemRenderer itemRenderer, ItemStack held, Minecraft mc) {
        TextureAtlasSprite sprite = itemRenderer.getModel(held, mc.level, null, 0).getParticleIcon();
        int w = sprite.contents().width(), h = sprite.contents().height();
        java.util.List<float[]> px = new java.util.ArrayList<>();
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                if (sprite.contents().isTransparent(0, u * w / 16, v * h / 16)) continue;
                px.add(new float[]{15 - u, 15 - v});
            }
        }
        return px.isEmpty() ? null : grip(px);
    }

    /** Предмет плашмя в координатах наковальни — ровно как готовая деталь лежит на ней (1 пиксель = 1 воксель). */
    private static void renderLyingIcon(ItemRenderer itemRenderer, ItemStack held, PoseStack poseStack,
                                        MultiBufferSource buffer, int light, Minecraft mc) {
        float s = (float) AnvilGeometry.GRID_SCALE;
        poseStack.pushPose();
        poseStack.translate(0.5, AnvilGeometry.SURFACE_Y + s * 0.5 / 16.0, 0.5);
        poseStack.scale(s, s, s);
        poseStack.mulPose(Axis.YP.rotationDegrees(180));
        poseStack.mulPose(Axis.XP.rotationDegrees(-90));
        MetalRenderer.renderPart(held, Heat.of(held, mc.level), Scale.level(held), poseStack, buffer, light, mc.level, 0);
        poseStack.popPose();
    }
}
