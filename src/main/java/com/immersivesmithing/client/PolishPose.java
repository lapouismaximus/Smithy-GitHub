package com.immersivesmithing.client;

import com.immersivesmithing.item.PolishingStoneItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;

/**
 * Поза рук при шлифовке полировальным камнем — от третьего лица (её видят и другие игроки): обе руки сведены перед
 * грудью, рука с камнем ходит туда-обратно вдоль детали, рука с деталью чуть подрагивает навстречу. Позу отдают
 * оба предмета — камень и деталь (не «двуручная»: иначе ванилла ставит второй руке обычную позу «предмет в руке»),
 * и каждая рука ставится сама. Период — {@link PolishingStoneItem#RUB_PERIOD}, как у звука и вида от первого лица.
 */
public final class PolishPose {
    private PolishPose() {}

    private static final float PITCH = -0.95F, YAW = 0.45F;

    public static final EnumProxy<HumanoidModel.ArmPose> ARM_POSE = new EnumProxy<>(HumanoidModel.ArmPose.class, false,
            (IArmPoseTransformer) (model, entity, arm) -> {
                // пока предмет «используется», ванилла ставит позу только руке с камнем — вторую руку (с деталью)
                // ставим отсюда же, иначе она просто висит
                if (entity.isUsingItem()) {
                    poseArm(model, entity, HumanoidArm.RIGHT);
                    poseArm(model, entity, HumanoidArm.LEFT);
                } else {
                    poseArm(model, entity, arm);
                }
            });

    private static void poseArm(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        float t = entity.tickCount + Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float phase = t / PolishingStoneItem.RUB_PERIOD * Mth.TWO_PI;
        boolean right = arm == HumanoidArm.RIGHT;
        ModelPart part = right ? model.rightArm : model.leftArm;
        float side = right ? 1 : -1;
        boolean stone = arm == stoneArm(entity);
        part.xRot = PITCH + model.head.xRot * 0.3F + (stone ? 0.12F * Mth.cos(phase) : 0);
        // руки к середине груди; камень ходит поперёк детали, деталь — немного навстречу
        part.yRot = -side * YAW + side * (stone ? 0.35F : 0.08F) * Mth.sin(phase);
        part.zRot = 0;
    }

    private static HumanoidArm stoneArm(LivingEntity entity) {
        return entity.getUsedItemHand() == InteractionHand.MAIN_HAND ? entity.getMainArm() : entity.getMainArm().getOpposite();
    }

    public static HumanoidModel.ArmPose pose() {
        return ARM_POSE.getValue();
    }
}
