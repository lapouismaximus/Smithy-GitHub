package com.immersivesmithing.client.render;

import com.immersivesmithing.client.BlueprintTableModel;
import com.immersivesmithing.block.AssemblyTableBlock;
import com.immersivesmithing.block.entity.AssemblyTableBlockEntity;
import com.immersivesmithing.client.scene.AssemblyScene;
import com.immersivesmithing.client.scene.AssemblyStationBehavior;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * Детали на верстаке сборки лежат плашмя каждая в своей области, собранный предмет — посередине стола.
 * Сборка: детали, подпрыгнув, слетаются к середине и тают, на их месте с разворотом вырастает предмет.
 * Разборка — наоборот. Пока в сцене тянут деталь — область, куда она ложится, обведена
 * (зелёным под курсором, жёлтым — где её место).
 */
public class AssemblyTableRenderer implements BlockEntityRenderer<AssemblyTableBlockEntity> {
    private static final int RESULT = AssemblyTableBlockEntity.RESULT;
    /** Доля анимации: детали летят к середине / предмет начинает появляться. */
    private static final float GATHER = 0.55F, APPEAR = 0.45F;

    public AssemblyTableRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(AssemblyTableBlockEntity table, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(AnvilGeometry.renderRotationDegrees(
                table.getBlockState().getValue(AssemblyTableBlock.FACING))));
        pose.translate(-0.5, 0, -0.5);
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F); // дальше — пиксели сцены

        float p = table.animProgress(partialTick);
        int anim = p < 1 ? table.getAnim() : AssemblyTableBlockEntity.ANIM_NONE;
        AssemblyStationBehavior scene = AssemblyStationBehavior.activeAt(table.getBlockPos());
        AssemblyScene.Layout layout = AssemblyScene.layout(table, scene != null ? scene.dragged() : ItemStack.EMPTY);
        float[] mid = AssemblyScene.resolved(table, layout, RESULT);

        if (anim == AssemblyTableBlockEntity.ANIM_ASSEMBLE) {
            // детали слетаются к середине, ускоряясь, и съёживаются
            float t = Math.min(1, p / GATHER), e = t * t;
            if (t < 1) {
                for (int zone = 0; zone < AssemblyTableBlockEntity.ZONES; zone++) {
                    ItemStack ghost = table.ghost(zone);
                    if (ghost.isEmpty()) continue;
                    float[] c = AssemblyScene.pos(table, layout, zone);
                    draw(mc, pose, buffers, light, ghost, Mth.lerp(e, c[0], mid[0]), Mth.lerp(e, c[1], mid[1]),
                            4 * Mth.sin(t * Mth.PI), AssemblyScene.iconSize(layout, zone) * (1 - 0.6F * e), 180 * e);
                }
            }
            // предмет вырастает с разворотом и опускается на стол
            float u = (p - APPEAR) / (1 - APPEAR);
            if (u > 0) {
                float k = (1 - u) * (1 - u);
                draw(mc, pose, buffers, light, table.getResult(), mid[0], mid[1], 3 * k,
                        AssemblyScene.RESULT_ICON * backOut(u), 360 * k);
            }
        } else if (anim == AssemblyTableBlockEntity.ANIM_DISASSEMBLE) {
            // инструмент съёживается с разворотом…
            float t = Math.min(1, p / 0.4F);
            if (t < 1) {
                draw(mc, pose, buffers, light, table.ghost(RESULT), mid[0], mid[1], 3 * t,
                        AssemblyScene.RESULT_ICON * (1 - t * t), 360 * t * t);
            }
            // …и детали разлетаются по местам
            float u = Math.max(0, (p - 0.3F) / 0.7F), e = 1 - (1 - u) * (1 - u);
            if (u > 0) {
                for (int zone = 0; zone < AssemblyTableBlockEntity.ZONES; zone++) {
                    ItemStack part = table.get(zone);
                    if (part.isEmpty()) continue;
                    float[] c = AssemblyScene.resolved(table, layout, zone);
                    draw(mc, pose, buffers, light, part, Mth.lerp(e, mid[0], c[0]), Mth.lerp(e, mid[1], c[1]),
                            4 * Mth.sin(u * Mth.PI), AssemblyScene.iconSize(layout, zone) * (0.4F + 0.6F * e), 180 * (1 - e));
                }
            }
        } else {
            float now = mc.level.getGameTime() + partialTick;
            boolean pending = scene != null && scene.pendingDrop();
            for (int zone = 0; zone <= RESULT; zone++) {
                ItemStack stack = table.get(zone);
                // её сейчас тянут (часть стопки — остальное лежит на месте)
                if (stack.isEmpty() || (scene != null && scene.tableDrag() == zone
                        && scene.dragged().getCount() >= stack.getCount())) continue;
                if (pending && scene.pendingZone() == zone) continue; // её только что бросили — висит, где отпустили
                // лежит там, где не задевает ни другие предметы, ни декорации; легла на занятое — съезжает на свободное
                float[] target = AssemblyScene.resolved(table, layout, zone);
                float[] c = zone < AssemblyTableBlockEntity.ZONES
                        ? table.shownPos(zone, AssemblyScene.pos(table, layout, zone), target) : target;
                // только что брошенная деталь падает на стол с той высоты, где её держали (с места, с ускорением),
                // и чуть подскакивает
                float lift = 0;
                long landed = table.landedAt(zone);
                if (landed > 0) {
                    float t = (now - landed) / 7.0F;
                    if (t < 1) lift = t < 0.7F ? AssemblyStationBehavior.DRAG_LIFT * (1 - (t / 0.7F) * (t / 0.7F))
                            : 0.8F * Mth.sin((t - 0.7F) / 0.3F * Mth.PI);
                }
                // упала на другие детали — лежит поверх них, чуть наклонившись со склона
                float[] rest = zone < AssemblyTableBlockEntity.ZONES
                        ? table.shownRest(zone, AssemblyScene.rest(table, layout, zone)) : new float[3];
                pose.pushPose();
                pose.translate(c[0], AssemblyScene.TOP + rest[0], c[1]); // наклон — вокруг точки на столешнице
                pose.mulPose(Axis.XP.rotationDegrees(rest[1]));
                pose.mulPose(Axis.ZP.rotationDegrees(rest[2]));
                draw(mc, pose, buffers, light, stack, 0, 0, lift - AssemblyScene.TOP, AssemblyScene.iconSize(layout, zone), 0);
                pose.popPose();
            }
        }

        // брошенный предмет, пока сервер не ответил, — там, где его отпустили, на той же высоте
        if (scene != null && anim != AssemblyTableBlockEntity.ANIM_ASSEMBLE && anim != AssemblyTableBlockEntity.ANIM_DISASSEMBLE
                && scene.pendingDrop()) {
            ItemStack dropped = scene.pendingStack();
            var role = com.immersivesmithing.smithing.ToolParts.role(dropped);
            float size = role == null ? AssemblyScene.RESULT_ICON : AssemblyScene.iconSize(layout, role.zone);
            float[] tilt = scene.pendingTilt();
            pose.pushPose();
            pose.translate(scene.pendingX(), AssemblyScene.TOP + AssemblyStationBehavior.DRAG_LIFT, scene.pendingZ());
            pose.mulPose(Axis.XP.rotationDegrees(tilt[0]));
            pose.mulPose(Axis.ZP.rotationDegrees(tilt[1]));
            draw(mc, pose, buffers, light, dropped, 0, 0, -AssemblyScene.TOP, size, 0);
            pose.popPose();
        }

        // перетаскиваемый предмет — над столом, догоняет курсор и качается от скорости
        if (scene != null && scene.dragOnTable()) {
            ItemStack dragged = scene.dragged();
            var role = com.immersivesmithing.smithing.ToolParts.role(dragged);
            float size = role == null ? AssemblyScene.RESULT_ICON : AssemblyScene.iconSize(layout, role.zone);
            float[] tilt = scene.dragTilt();
            pose.pushPose();
            pose.translate(scene.dragX(), AssemblyScene.TOP + AssemblyStationBehavior.DRAG_LIFT, scene.dragZ());
            pose.mulPose(Axis.XP.rotationDegrees(tilt[0]));
            pose.mulPose(Axis.ZP.rotationDegrees(tilt[1]));
            draw(mc, pose, buffers, light, dragged, 0, 0, -AssemblyScene.TOP, size, 0);
            pose.popPose();
        }

        pose.popPose();
    }

    /** Предмет плашмя на столешнице: середина (x, z), подъём над столом, размер и разворот вокруг вертикали. */
    private static void draw(Minecraft mc, PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack,
                             float x, float z, float lift, float size, float spin) {
        if (stack.isEmpty() || size <= 0.01F) return;
        pose.pushPose();
        pose.translate(x, AssemblyScene.TOP + 0.05F + lift, z);
        pose.mulPose(Axis.YP.rotationDegrees(180 + spin)); // +X иконки → −X сцены (вправо на экране)
        pose.mulPose(Axis.XP.rotationDegrees(-90)); // лицом вверх, верх иконки — от игрока
        pose.scale(size, size, size);
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                pose, unsorted(buffers), mc.level, 0);
        pose.popPose();
    }

    /**
     * Плоские иконки на столе — без сортировки полупрозрачного: слои предмета (стержень и обмотка держака) лежат
     * в одной плоскости, и сортировка по расстоянию под некоторыми углами рисовала стержень поверх обмотки — она
     * пропадала. В вырезке (cutout) слои идут по порядку, верхний всегда сверху.
     */
    private static MultiBufferSource unsorted(MultiBufferSource buffers) {
        return type -> buffers.getBuffer(type == net.minecraft.client.renderer.Sheets.translucentItemSheet()
                || type == net.minecraft.client.renderer.Sheets.translucentCullBlockSheet()
                ? net.minecraft.client.renderer.Sheets.cutoutBlockSheet() : type);
    }

    // ---------- Декорации стола (модели; на столешницу их кладёт BlueprintTableModel) ----------

    public static final net.minecraft.client.resources.model.ModelResourceLocation CANDELABRA =
            net.minecraft.client.resources.model.ModelResourceLocation.standalone(com.immersivesmithing.ImmersiveSmithing.id("block/assembly_candelabra"));
    public static final net.minecraft.client.resources.model.ModelResourceLocation RULER =
            net.minecraft.client.resources.model.ModelResourceLocation.standalone(com.immersivesmithing.ImmersiveSmithing.id("block/assembly_ruler"));
    public static final net.minecraft.client.resources.model.ModelResourceLocation SCROLLS =
            net.minecraft.client.resources.model.ModelResourceLocation.standalone(com.immersivesmithing.ImmersiveSmithing.id("block/assembly_scrolls"));
    public static final net.minecraft.client.resources.model.ModelResourceLocation COMPASS =
            net.minecraft.client.resources.model.ModelResourceLocation.standalone(com.immersivesmithing.ImmersiveSmithing.id("block/assembly_compass"));
    public static final net.minecraft.client.resources.model.ModelResourceLocation INKWELL =
            net.minecraft.client.resources.model.ModelResourceLocation.standalone(com.immersivesmithing.ImmersiveSmithing.id("block/assembly_inkwell"));

    /** Рост с лёгким перехлёстом в конце. */
    private static float backOut(float t) {
        float c = 1.70158F, x = t - 1;
        return 1 + (c + 1) * x * x * x + c * x * x;
    }

    @Override
    public AABB getRenderBoundingBox(AssemblyTableBlockEntity table) {
        return new AABB(table.getBlockPos()).inflate(1.0);
    }
}
