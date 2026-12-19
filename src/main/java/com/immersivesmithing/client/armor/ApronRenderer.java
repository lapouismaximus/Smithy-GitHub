package com.immersivesmithing.client.armor;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.item.ApronTools;
import com.immersivesmithing.item.SmithingApronItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer;

/**
 * Кузнечный фартук через GeckoLib: всё висит на теле (дочерние кости тела {@code legs_*}), ноги фартук не повторяет.
 * Кости {@code tool_*} — петли: если инструмент есть в инвентаре (и не в руках), он висит на своей петле и качается
 * вместе с ней — молот на левом боку, клещи на правом, щётка и метла сзади, полировальный камень спереди справа.
 */
public class ApronRenderer extends GeoArmorRenderer<SmithingApronItem> {
    public ApronRenderer(SmithingApronItem item) {
        super(new ApronModel());
        addRenderLayer(new ToolLayer(this));
    }

    @Override
    protected void applyBoneVisibilityBySlot(EquipmentSlot slot) {
        super.applyBoneVisibilityBySlot(slot);
        // фартук висит на теле: ванильный слой поножей тело не показывает — включаем его сами
        if (this.body != null && slot == EquipmentSlot.LEGS) setBoneVisible(this.body, ((HumanoidModel<?>) this).body.visible);
    }

    /** Как висит инструмент на петле (какой инструмент на какой петле — {@link ApronTools}). */
    private enum Tool {
        HAMMER(ApronTools.HAMMER, 0.42F, true, 135),
        TONGS(ApronTools.TONGS, 0.42F, true, 135),
        BRUSH(ApronTools.BRUSH, 0.36F, false, 135),
        BROOM(ApronTools.BROOM, 0.5F, false, 135),
        // полировальный камень — спереди на поясе, справа (на теле — слева по экрану), стоймя
        STONE(ApronTools.STONE, 0.3F, false, 135);

        final ApronTools kind;
        /** Размер (иконка 16 px → столько блока), повернуть плашмя к боку, поворот иконки (голова вниз / камень стоймя). */
        final float scale;
        final boolean side;
        final float roll;

        Tool(ApronTools kind, float scale, boolean side, float roll) {
            this.kind = kind;
            this.scale = scale;
            this.side = side;
            this.roll = roll;
        }

        static Tool of(String bone) {
            for (Tool t : values()) if (t.kind.bone.equals(bone)) return t;
            return null;
        }
    }

    /** Инструменты на петлях фартука. */
    private static final class ToolLayer extends BlockAndItemGeoLayer<SmithingApronItem> {
        /** Насколько задние инструменты отнесены назад от петли, блоки (+Z кости — назад). */
        private static final float BACK_CLEARANCE = 0.5F / 16.0F;
        private final ApronRenderer renderer;

        ToolLayer(ApronRenderer renderer) {
            super(renderer);
            this.renderer = renderer;
        }

        @Override
        protected ItemStack getStackForBone(GeoBone bone, SmithingApronItem animatable) {
            Tool tool = Tool.of(bone.getName());
            if (tool == null || !(renderer.getCurrentEntity() instanceof Player player)) return null;
            // свой инвентарь клиент знает сразу; у чужих игроков — что сервер записал в их фартук
            ItemStack s = player == net.minecraft.client.Minecraft.getInstance().player
                    ? tool.kind.find(player) : tool.kind.fromApron(player);
            return s.isEmpty() ? null : s;
        }

        @Override
        protected ItemDisplayContext getTransformTypeForStack(GeoBone bone, ItemStack stack, SmithingApronItem animatable) {
            return ItemDisplayContext.FIXED;
        }

        @Override
        protected void renderStackForBone(PoseStack poseStack, GeoBone bone, ItemStack stack, SmithingApronItem animatable,
                                          MultiBufferSource bufferSource, float partialTick, int packedLight, int packedOverlay) {
            Tool tool = Tool.of(bone.getName());
            if (tool == null) return;
            poseStack.pushPose();
            // щётка и веник сзади: на полпикселя дальше от спины — за завязками фартука (те доходят до z 2,95),
            // а не сквозь них
            if (tool == Tool.BRUSH || tool == Tool.BROOM) poseStack.translate(0, 0, BACK_CLEARANCE);
            // камень спереди: на полпикселя перед карманом фартука (тот выступает до z −3,35), а не внутри него
            if (tool == Tool.STONE) poseStack.translate(0, 0, -BACK_CLEARANCE);
            if (tool.side) poseStack.mulPose(Axis.YP.rotationDegrees(90));   // плашмя к боку
            if (tool == Tool.STONE) {
                // камень висит в петле за дырочку, дырочкой вверх; вид FIXED зеркалит иконку по X
                poseStack.mulPose(Axis.ZP.rotationDegrees(-45));
                poseStack.scale(tool.scale, tool.scale, tool.scale);
                poseStack.translate(com.immersivesmithing.item.PolishingStoneItem.HOLE_X,
                        -com.immersivesmithing.item.PolishingStoneItem.HOLE_Y, 0);
            } else {
                // висит рукоятью в петле: середина ниже петли
                poseStack.translate(0, -0.62F * tool.scale, 0);
                poseStack.mulPose(Axis.ZP.rotationDegrees(tool.roll));
                poseStack.scale(tool.scale, tool.scale, tool.scale);
            }
            super.renderStackForBone(poseStack, bone, stack, animatable, bufferSource, partialTick, packedLight, packedOverlay);
            poseStack.popPose();
        }
    }

    private static final class ApronModel extends GeoModel<SmithingApronItem> {
        private static final ResourceLocation MODEL = ImmersiveSmithing.id("geo/armor/smithing_apron.geo.json"),
                TEXTURE = ImmersiveSmithing.id("textures/armor/smithing_apron.png"),
                ANIMATION = ImmersiveSmithing.id("animations/armor/smithing_apron.animation.json");

        @Override
        public ResourceLocation getModelResource(SmithingApronItem animatable) {
            return MODEL;
        }

        @Override
        public ResourceLocation getTextureResource(SmithingApronItem animatable) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(SmithingApronItem animatable) {
            return ANIMATION;
        }
    }
}
