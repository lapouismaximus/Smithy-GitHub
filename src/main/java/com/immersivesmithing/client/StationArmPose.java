package com.immersivesmithing.client;

import net.minecraft.client.model.HumanoidModel;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;

/**
 * Значение {@link HumanoidModel.ArmPose} для кузнеца у станции (META-INF/enumextensions.json) — отдельным классом,
 * чтобы при раннем создании перечисления не грузить подписчика событий {@link StationPose}.
 */
public final class StationArmPose {
    private StationArmPose() {}

    public static final EnumProxy<HumanoidModel.ArmPose> ARM_POSE = new EnumProxy<>(HumanoidModel.ArmPose.class, false,
            (IArmPoseTransformer) (model, entity, arm) -> StationPose.poseArm(model, entity, arm));
}
