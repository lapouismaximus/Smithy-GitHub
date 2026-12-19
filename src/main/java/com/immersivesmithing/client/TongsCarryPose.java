package com.immersivesmithing.client;

import com.immersivesmithing.smithing.TwoHanded;
import net.minecraft.client.model.HumanoidModel;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;

/**
 * Поза рук для ноши в обеих руках (тигель в клещах или в руках): обе руки вытянуты вперёд, кисти сведены к ручкам
 * клещей или разведены к стенкам тигля. Своё значение перечисления {@link HumanoidModel.ArmPose} — через
 * META-INF/enumextensions.json.
 */
public final class TongsCarryPose {
    private TongsCarryPose() {}

    public static final EnumProxy<HumanoidModel.ArmPose> ARM_POSE = new EnumProxy<>(HumanoidModel.ArmPose.class, true,
            (IArmPoseTransformer) (model, entity, arm) -> {
                TwoHanded.Kind kind = TongsCarry.kindFor(entity);
                float yaw = TongsCarry.handYaw(kind);
                float pitch = TongsCarry.ARM_PITCH + model.head.xRot * 0.2F;
                model.rightArm.xRot = pitch;
                model.leftArm.xRot = pitch;
                model.rightArm.yRot = -yaw;
                model.leftArm.yRot = yaw;
                model.rightArm.zRot = 0;
                model.leftArm.zRot = 0;
            });

    public static HumanoidModel.ArmPose pose() {
        return ARM_POSE.getValue();
    }
}
