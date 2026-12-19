package com.immersivesmithing.client.render;

import com.immersivesmithing.client.SceneArms;
import com.immersivesmithing.block.entity.CrucibleBlockEntity;
import com.immersivesmithing.client.scene.CrucibleStationBehavior;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Стоящий тигель ({@link CrucibleVisuals}). Пока у тигля открыта сцена, крышку снимает левая рука игрока и держит
 * её за ручку слева (на экране); при выходе из сцены рука возвращает крышку на место (~0,4 с).
 */
public class CrucibleRenderer implements BlockEntityRenderer<CrucibleBlockEntity> {
    /** Ручка крышки (верх) в её модели, пиксели. */
    private static final Vector3f KNOB = new Vector3f(8, 9, 8);
    /** Где рука держит крышку в сцене (слева на экране — это +X сцены) и откуда тянется рука. */
    private static final Vector3f HELD = new Vector3f(17.5F, 12.5F, 2.5F), SHOULDER = new Vector3f(27, 4, -10);
    /** Насколько кисть правее ручки крышки, пиксели. */
    private static final float HAND_SHIFT = 1.5F;

    public CrucibleRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(CrucibleBlockEntity crucible, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        long now = System.nanoTime();
        float dt = crucible.lidNanos == 0 ? 0 : Math.min(0.1F, (now - crucible.lidNanos) / 1.0e9F);
        crucible.lidNanos = now;
        boolean open = CrucibleStationBehavior.isOpenAt(crucible.getBlockPos());
        crucible.lid = Math.max(0, Math.min(1, crucible.lid + (open ? dt : -dt) * 2.5F));
        // сторона, откуда смотрит камера сцены (пока сцена открыта): рука и крышка — слева от неё на экране
        if (open || crucible.lid <= 0) {
            float yaw = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getYRot();
            crucible.lidYaw = Math.round(yaw / 90.0F) * 90.0F;
        }
        float t = crucible.lid * crucible.lid * (3 - 2 * crucible.lid);
        float temp = crucible.getTemperature();
        // стенки и крышка прогреваются от налитого расплава постепенно
        float wall = crucible.getWallTemperature(partialTick);

        pose.pushPose();
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
        // носик — куда смотрит блок (модель тигля — носиком на север, −Z); под леткой штукофена — без крышки
        var state = crucible.getBlockState();
        float spoutYaw = state.hasProperty(com.immersivesmithing.block.CrucibleBlock.FACING)
                ? 180 - state.getValue(com.immersivesmithing.block.CrucibleBlock.FACING).toYRot() : 0;
        boolean lidOn = t <= 0 && (crucible.getLevel() == null
                || !com.immersivesmithing.block.CrucibleBlock.underBloomery(crucible.getLevel(), crucible.getBlockPos()));
        pose.pushPose();
        pose.translate(8, 0, 8);
        pose.mulPose(Axis.YP.rotationDegrees(spoutYaw));
        pose.translate(-8, 0, -8);
        CrucibleVisuals.worldShade = true;
        try {
            CrucibleVisuals.render(pose, buffers, light, crucible.getData(), temp, wall, crucible.isQuartz(), lidOn, true);
        } finally {
            CrucibleVisuals.worldShade = false;
        }
        pose.popPose();
        if (t > 0) {
            // HELD/SHOULDER заданы для камеры, смотрящей на юг (+Z); под другую сторону — поворот вокруг центра тигля
            pose.pushPose();
            pose.translate(8, 0, 8);
            pose.mulPose(Axis.YP.rotationDegrees(-crucible.lidYaw));
            pose.translate(-8, 0, -8);
            // крышку поднимают вверх и уносят влево, поворачивая к камере
            Vector3f grip = new Vector3f(KNOB).lerp(HELD, t).add(0, Mth.sin(t * Mth.PI) * 3.0F, 0);
            pose.pushPose();
            pose.translate(grip.x, grip.y, grip.z);
            pose.mulPose(Axis.XP.rotationDegrees(-40 * t));
            pose.mulPose(Axis.ZP.rotationDegrees(-20 * t));
            pose.translate(-KNOB.x, -KNOB.y, -KNOB.z);
            CrucibleVisuals.worldShade = true;
            try {
                CrucibleVisuals.renderLid(pose, buffers, light, crucible.isQuartz(), wall);
            } finally {
                CrucibleVisuals.worldShade = false;
            }
            pose.popPose();
            // левая рука держит крышку за ручку — кисть чуть правее ручки (на экране это −X), чтобы закрыть место,
            // где рука и крышка проходят друг сквозь друга
            Vector3f hand = new Vector3f(grip).add(-HAND_SHIFT * t, 0, 0);
            SceneArms.render(pose, buffers, light, false, hand, new Vector3f(hand).sub(SHOULDER), 16);
            pose.popPose();
        }
        pose.popPose();
        renderCracks(crucible, partialTick, pose, buffers, overlay);
    }

    /**
     * Трещины, как на блоке под киркой (вода на горячем тигле, расплав мифрила/адамантия в глиняном). Ванильный
     * оверлей ломания рисуется только у блоков с обычной моделью, а тигель рисует этот рендерер — накладываем сами
     * по модели блока.
     */
    private static void renderCracks(CrucibleBlockEntity crucible, float partialTick, PoseStack pose,
                                     MultiBufferSource buffers, int overlay) {
        int stage = crucible.crackStage(partialTick);
        if (stage < 0 || crucible.getLevel() == null) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        var state = crucible.getBlockState();
        var consumer = new com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator(
                buffers.getBuffer(net.minecraft.client.resources.model.ModelBakery.DESTROY_TYPES.get(stage)), pose.last(), 1.0F);
        var dispatcher = mc.getBlockRenderer();
        dispatcher.getModelRenderer().tesselateBlock(crucible.getLevel(), dispatcher.getBlockModel(state), state,
                crucible.getBlockPos(), pose, consumer, false, net.minecraft.util.RandomSource.create(),
                state.getSeed(crucible.getBlockPos()), overlay, net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
    }
}
