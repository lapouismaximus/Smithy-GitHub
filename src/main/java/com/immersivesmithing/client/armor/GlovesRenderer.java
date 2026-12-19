package com.immersivesmithing.client.armor;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * Кузнечные перчатки: тонкие кожаные, прямо по руке (а не раздутые, как слой нагрудника), только кисти и низ
 * предплечий; видны и от первого лица.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class GlovesRenderer {
    private GlovesRenderer() {}

    public static final ResourceLocation TEXTURE =
            ImmersiveSmithing.id("textures/models/armor/smithing_gloves_layer_1.png");
    /** Насколько перчатка толще руки: чуть больше слоя рукава скина (0,25), чтобы не мерцали. */
    private static final float INFLATE = 0.3F;

    private static HumanoidModel<LivingEntity> model;

    static HumanoidModel<LivingEntity> model() {
        if (model == null) {
            model = new HumanoidModel<>(LayerDefinition.create(
                    HumanoidModel.createMesh(new CubeDeformation(INFLATE), 0), 64, 32).bakeRoot());
        }
        return model;
    }

    /** Расширение предмета: на теле — тонкая модель, только руки. */
    public static IClientItemExtensions extensions() {
        return new IClientItemExtensions() {
            @Override
            public HumanoidModel<?> getHumanoidArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot slot,
                                                          HumanoidModel<?> original) {
                HumanoidModel<LivingEntity> m = model();
                @SuppressWarnings("unchecked") HumanoidModel<LivingEntity> o = (HumanoidModel<LivingEntity>) original;
                o.copyPropertiesTo(m);
                m.setAllVisible(false);
                m.rightArm.visible = true;
                m.leftArm.visible = true;
                return m;
            }
        };
    }

    /** От первого лица: рисуем руку сами (как ванильная) и поверх — перчатку в той же позе. */
    @SubscribeEvent
    public static void onRenderArm(RenderArmEvent event) {
        // renderRightHand/renderLeftHand сами снова шлют RenderArmEvent — внутренний вызов пропускаем, пусть рисует
        // ванильная рука, иначе бесконечная рекурсия (StackOverflowError)
        if (drawingArm) return;
        AbstractClientPlayer player = event.getPlayer();
        if (!player.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.SMITHING_GLOVES.get())) return;
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return;
        event.setCanceled(true);
        renderArm(renderer, event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), player,
                event.getArm() == HumanoidArm.RIGHT);
    }

    /**
     * Рука игрока (скин, рукав) и, если надеты, перчатка поверх — от первого лица и в сценах станций. Ванильная
     * отрисовка руки сама шлёт RenderArmEvent; на время неё onRenderArm молчит, перчатка рисуется здесь один раз.
     */
    public static void renderArm(PlayerRenderer renderer, PoseStack pose, MultiBufferSource buffers, int light,
                                 AbstractClientPlayer player, boolean right) {
        drawingArm = true;
        try {
            if (right) renderer.renderRightHand(pose, buffers, light, player);
            else renderer.renderLeftHand(pose, buffers, light, player);
        } finally {
            drawingArm = false;
        }
        if (worn(player)) renderOn(pose, buffers, light, right ? renderer.getModel().rightArm : renderer.getModel().leftArm, right);
    }

    /** Идёт ли наша отрисовка ванильной руки (защита от повторного входа в onRenderArm). */
    private static boolean drawingArm;

    /** Перчатка поверх руки игрока arm (в её текущей позе). */
    public static void renderOn(PoseStack pose, MultiBufferSource buffers, int light, ModelPart arm, boolean right) {
        ModelPart glove = right ? model().rightArm : model().leftArm;
        glove.copyFrom(arm);
        glove.visible = true;
        glove.render(pose, buffers.getBuffer(RenderType.armorCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY);
    }

    /** Надеты ли перчатки на игрока (для рук в сценах). */
    public static boolean worn(LivingEntity entity) {
        return entity != null && entity.getItemBySlot(EquipmentSlot.CHEST).is(ModItems.SMITHING_GLOVES.get());
    }
}
