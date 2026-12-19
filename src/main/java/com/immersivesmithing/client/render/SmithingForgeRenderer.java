package com.immersivesmithing.client.render;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.client.TintedBuffers;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.WorkpieceData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Горн: на дне — куча топлива, кусками вразнобой (как предметы в котле), чем больше топлива, тем больше кусков;
 * пока горн горит, угли светятся. На куче лежит металл — объёмной воксельной заготовкой, как на наковальне.
 */
public class SmithingForgeRenderer implements BlockEntityRenderer<SmithingForgeBlockEntity> {
    /** Дно горна (верх корпуса), доли блока. */
    private static final float BED_Y = 11.0F / 16.0F;
    /** Размер куска топлива, доли блока. */
    private static final float PIECE_SIZE = 0.42F;
    /** Размер угля в горне — мельче растопки: их 16 в слое. */
    private static final float COAL_SIZE = 0.34F;

    /** На сколько градусов «горячее» выглядит металл на пике поддува мехами. */
    private static final float PUFF_HEAT = 200.0F;

    private final ItemRenderer itemRenderer;

    public SmithingForgeRenderer(BlockEntityRendererProvider.Context context) {
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(SmithingForgeBlockEntity forge, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        Level level = forge.getLevel();
        if (level == null) return;
        // сам корпус горна не пропускает свет — берём освещение над ним
        int light = LevelRenderer.getLightColor(level, forge.getBlockPos().above());
        int pieces = forge.getFuelPieces();
        // растопка — на самом дне, уголь насыпан поверх неё
        renderKindling(forge, partialTick, poseStack, buffer, light, level);
        renderFuel(forge, pieces, partialTick, poseStack, buffer, light, level);

        ItemStack content = forge.getContent();
        if (content.isEmpty()) return;
        // металл лежит поверх кучи: чем больше топлива, тем выше
        float top = BED_Y + 0.012F + kindlingLift(forge) + pileHeight(pieces);
        scaleLevel = forge.getScaleLevel(); // окалина нарастает плавно, а не слоями
        // стадия 1 нагрева: в горне металл виден раскалённым — цвет и свечение ровно по его температуре
        // (без вспышки от мехов: максимум цвета и яркости — ровно при 1400 °C)
        // стадия 3: на момент поддува мехами металл плавно разгорается ярче (как на ~200 °C горячее) и гаснет обратно;
        // выше 1400 °C вид не растёт — максимум цвета и яркости остаётся при 1400
        float shown = Math.min(Heat.MAX, forge.getTemperature() + PUFF_HEAT * forge.getPuffGlow(partialTick));
        // только что обожжённый тигель — волна «сырой → обожжённый»
        firingWave = forge.getFiredAt() < 0 ? -1
                : (level.getGameTime() - forge.getFiredAt() + partialTick) / CrucibleVisuals.FIRING_WAVE_TICKS;
        renderMetal(content, shown, top, poseStack, buffer, light, level,
                (int) forge.getBlockPos().asLong());
    }

    /** Сколько слоёв набралось: по 9 кусков в слое. */
    private static float pileHeight(int pieces) {
        int layers = (pieces + PER_LAYER - 1) / PER_LAYER;
        return layers * LAYER_STEP;
    }

    // ---------- Топливо ----------

    /** Куски лежат слоями: в слое сетка 4 × 4 по всему дну горна (с разбросом), слои сдвинуты; полный горн — 2 слоя. */
    private static final int PER_LAYER = 16;
    private static final float LAYER_STEP = 0.03F;
    /** Внутренняя часть горна — от 2/16 до 14/16; ячейка растопки — её треть (3 × 3), угля — четверть (4 × 4). */
    private static final float INNER0 = 2.0F / 16.0F, CELL = 0.75F / 3.0F, FCELL = 0.75F / 4.0F;

    private void renderFuel(SmithingForgeBlockEntity forge, int pieces, float partialTick, PoseStack poseStack,
                            MultiBufferSource buffer, int light, Level level) {
        if (pieces <= 0) return;
        ItemStack fuel = forge.getFuelItem();
        boolean lit = forge.isLit();
        int pieceLight = lit ? LightTexture.FULL_BRIGHT : light;
        long seed = forge.getBlockPos().asLong() * 31L;
        float time = (level.getGameTime() % 100000L + partialTick) / 20.0F;

        for (int i = 0; i < pieces; i++) {
            int layer = i / PER_LAYER;
            // в слое ячейки (сетка 4 × 4) заполняются вразнобой — малый запас лежит вразброс, а не в углу
            int cell = MeltingFurnaceRenderer.shuffled(seed + layer, PER_LAYER)[i % PER_LAYER];
            // у каждого куска постоянное место — куча не «прыгает», когда кусок сгорает
            RandomSource r = RandomSource.create(seed + i * 7919L);
            float shift = layer % 2 == 0 ? 0.0F : FCELL * 0.5F; // нечётные слои — со сдвигом на полклетки
            // разброс небольшой — полный слой (16 углей) закрывает дно целиком
            float x = INNER0 + ((cell % 4) + 0.5F) * FCELL + (r.nextFloat() - 0.5F) * FCELL * 0.35F + shift * 0.5F;
            float z = INNER0 + ((cell / 4) + 0.5F) * FCELL + (r.nextFloat() - 0.5F) * FCELL * 0.35F - shift * 0.5F;
            x = Mth.clamp(x, INNER0 + 0.09F, 1.0F - INNER0 - 0.09F);
            z = Mth.clamp(z, INNER0 + 0.09F, 1.0F - INNER0 - 0.09F);
            float y = BED_Y + 0.006F + kindlingLift(forge) + layer * LAYER_STEP + r.nextFloat() * 0.006F;
            float yaw = r.nextFloat() * 360.0F;
            float tiltX = (r.nextFloat() - 0.5F) * 30.0F;
            float tiltZ = (r.nextFloat() - 0.5F) * 30.0F;
            float phase = r.nextFloat() * Mth.TWO_PI, speed = 0.7F + r.nextFloat() * 0.9F;

            poseStack.pushPose();
            poseStack.translate(x, y, z);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(90 + tiltX));
            poseStack.mulPose(Axis.YP.rotationDegrees(tiltZ));
            poseStack.scale(COAL_SIZE, COAL_SIZE, COAL_SIZE);
            MultiBufferSource pieceBuffer = buffer;
            if (lit) {
                // тление: каждый кусок медленно разгорается и притухает в своём ритме, притухая — краснеет
                float wave = 0.5F + 0.5F * Mth.sin(time * speed + phase);
                float flick = 0.5F + 0.5F * Mth.sin(time * speed * 4.3F + phase * 2.0F);
                float k = 0.45F + 0.45F * wave + 0.1F * flick;
                pieceBuffer = new TintedBuffers(buffer, k, k * (0.55F + 0.45F * k), k * (0.35F + 0.5F * k));
            }
            itemRenderer.renderStatic(fuel, ItemDisplayContext.FIXED, pieceLight,
                    OverlayTexture.NO_OVERLAY, poseStack, pieceBuffer, level, 0);
            poseStack.popPose();
        }
    }

    // ---------- Растопка ----------

    /** Насколько растопка поднимает уголь над дном (один слой). */
    private static float kindlingLift(SmithingForgeBlockEntity forge) {
        return forge.getKindling() > 0 ? KINDLING_STEP : 0;
    }

    private static final float KINDLING_STEP = 0.014F;

    /**
     * Растопка (бумага, палки) — тем же механизмом, что уголь: каждая штука на своём постоянном месте сетки 3 × 3,
     * со случайным поворотом и наклоном, но плашмя на самом дне. Пока её раздувают — тлеет.
     */
    private void renderKindling(SmithingForgeBlockEntity forge, float partialTick, PoseStack poseStack,
                                MultiBufferSource buffer, int light, Level level) {
        java.util.List<ItemStack> items = forge.getKindlingItems();
        if (items.isEmpty()) return;
        boolean smolder = forge.isSmoldering();
        long seed = forge.getBlockPos().asLong() * 131L + 17;
        float time = (level.getGameTime() % 100000L + partialTick) / 20.0F;
        for (int i = 0; i < items.size(); i++) {
            int cell = shuffledCell(seed, i);
            RandomSource r = RandomSource.create(seed + i * 4513L);
            float x = INNER0 + ((cell % 3) + 0.5F) * CELL + (r.nextFloat() - 0.5F) * CELL * 0.6F;
            float z = INNER0 + ((cell / 3) + 0.5F) * CELL + (r.nextFloat() - 0.5F) * CELL * 0.6F;
            x = Mth.clamp(x, INNER0 + 0.09F, 1.0F - INNER0 - 0.09F);
            z = Mth.clamp(z, INNER0 + 0.09F, 1.0F - INNER0 - 0.09F);
            float y = BED_Y + 0.003F + i * 0.0015F;
            float yaw = r.nextFloat() * 360.0F;
            float tiltX = (r.nextFloat() - 0.5F) * 10.0F;
            float phase = r.nextFloat() * Mth.TWO_PI;

            poseStack.pushPose();
            poseStack.translate(x, y, z);
            poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(90 + tiltX));
            poseStack.scale(PIECE_SIZE, PIECE_SIZE, PIECE_SIZE);
            MultiBufferSource pieceBuffer = buffer;
            int pieceLight = light;
            if (smolder) {
                // тлеет: тёмная с красноватым жаром, слегка переливается
                float k = 0.55F + 0.15F * Mth.sin(time * 2.3F + phase);
                pieceBuffer = new TintedBuffers(buffer, k, k * 0.6F, k * 0.45F);
                pieceLight = LightTexture.FULL_BRIGHT;
            }
            itemRenderer.renderStatic(items.get(i), ItemDisplayContext.FIXED, pieceLight,
                    OverlayTexture.NO_OVERLAY, poseStack, pieceBuffer, level, 0);
            poseStack.popPose();
        }
    }

    /** k-я ячейка 3 × 3 в перемешанном (постоянном для этого горна и слоя) порядке. */
    private static int shuffledCell(long seed, int k) {
        int[] order = {4, 0, 8, 2, 6, 1, 7, 3, 5};
        RandomSource r = RandomSource.create(seed);
        for (int i = order.length - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int tmp = order[i];
            order[i] = order[j];
            order[j] = tmp;
        }
        return order[k];
    }
    /** Ход волны обжига тигля (0..1) в этом кадре; вне — не идёт. */
    private float firingWave = -1;

    // ---------- Металл ----------

    private void renderMetal(ItemStack content, float temperature, float top, PoseStack poseStack,
                             MultiBufferSource buffer, int light, Level level, int seed) {
        WorkpieceData data = content.get(ModDataComponents.WORKPIECE.get());
        if (com.immersivesmithing.block.entity.SmithingForgeBlockEntity.isRawCrucible(content)) {
            // сырой тигель на обжиге
            poseStack.pushPose();
            poseStack.translate(0, top, 0);
            poseStack.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
            CrucibleVisuals.renderRaw(poseStack, buffer, light, content, temperature);
            poseStack.popPose();
        } else if (com.immersivesmithing.smithing.Crucible.is(content)) {
            // тигель стоит на углях (стенки раскаляются, как кладка печи)
            poseStack.pushPose();
            poseStack.translate(0, top, 0);
            poseStack.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
            if (firingWave >= 0 && firingWave < 1 && com.immersivesmithing.smithing.Crucible.of(content).isEmpty()) {
                CrucibleVisuals.renderFiring(poseStack, buffer, light, com.immersivesmithing.smithing.Crucible.isQuartz(content),
                        temperature, firingWave);
            } else {
                CrucibleVisuals.render(poseStack, buffer, light, com.immersivesmithing.smithing.Crucible.of(content), temperature,
                        com.immersivesmithing.smithing.Crucible.isQuartz(content));
            }
            poseStack.popPose();
        } else if (data != null) {
            renderGrid(data.metal(), data.material(), data.target().orElse(null), temperature, top, poseStack, buffer, light, level);
        } else if (!com.immersivesmithing.smithing.Blanks.isUnforgedPlate(content.getItem())
                && (content.is(ModTags.ANVIL_WORKABLE) || com.immersivesmithing.smithing.Blanks.isBrick(content))) {
            // (сварочный пакет — как деталь, своей иконкой: ниже)
            renderGrid(com.immersivesmithing.smithing.Metal.blank(content.getItem()), content.getItem(), null, temperature, top, poseStack, buffer, light, level);
        } else {
            // готовая деталь — плашмя, в масштабе сетки (1 пиксель иконки = 1 воксель), объёмная модель предмета
            float s = (float) AnvilGeometry.GRID_SCALE;
            poseStack.pushPose();
            poseStack.translate(0.5, top + s * 0.5 / 16.0, 0.5);
            poseStack.scale(s, s, s);
            poseStack.mulPose(Axis.YP.rotationDegrees(180));
            poseStack.mulPose(Axis.XP.rotationDegrees(-90));
            // тем же рендером, что и на наковальне; окалина — плавная, как у заготовки в горне
            MetalRenderer.renderPart(content, temperature, scaleLevel, poseStack, buffer, light, level, seed);
            poseStack.popPose();
        }
    }

    /** Окалина металла в горне, который рисуется сейчас (непрерывно, 0..3). */
    private float scaleLevel;

    /** Металл заготовки — тем же рендером, что и на наковальне, только поднят на угли. */
    private void renderGrid(com.immersivesmithing.smithing.Metal metal, net.minecraft.world.item.Item material,
                            @org.jetbrains.annotations.Nullable net.minecraft.resources.ResourceLocation target,
                            float temperature, float top, PoseStack poseStack, MultiBufferSource buffer,
                            int light, Level level) {
        var recipe = target == null ? null : level.getRecipeManager().byKey(target)
                .filter(h -> h.value() instanceof com.immersivesmithing.recipe.AnvilForgingRecipe)
                .map(h -> (com.immersivesmithing.recipe.AnvilForgingRecipe) h.value()).orElse(null);
        poseStack.pushPose();
        poseStack.translate(0, top - AnvilGeometry.SURFACE_Y, 0);
        MetalRenderer.render(metal, recipe != null ? recipe.cells() : null,
                material, temperature, scaleLevel, poseStack, buffer, light, level, null, 0, null);
        poseStack.popPose();
    }
}
