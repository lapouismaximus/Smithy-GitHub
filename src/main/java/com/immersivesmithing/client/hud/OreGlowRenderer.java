package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.network.OreGlowPacket;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;
import java.util.OptionalDouble;

/**
 * Опалесцирующая тушь: найденная руда обведена бирюзовым контуром, видным сквозь стены (как «Свечение» у мобов),
 * несколько секунд (с резонансом — вдвое дольше); последнюю секунду контур гаснет.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class OreGlowRenderer {
    private OreGlowRenderer() {}

    private static final float R = 0.45F, G = 1.0F, B = 0.88F;

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        List<BlockPos> marks = OreGlowPacket.Client.marks;
        if (mc.level == null || marks.isEmpty()) return;
        float now = mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(true);
        float left = OreGlowPacket.Client.until - now;
        if (left <= 0) {
            OreGlowPacket.Client.marks = List.of();
            return;
        }
        float alpha = Math.min(1, left / 20.0F) * 0.9F;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        var buffers = mc.renderBuffers().bufferSource();
        var vc = buffers.getBuffer(Types.SEE_THROUGH_LINES);
        for (BlockPos p : marks) {
            // руду могли уже выкопать — её контур пропадает
            if (mc.level.getBlockState(p).isAir()) continue;
            LevelRenderer.renderLineBox(pose, vc, new AABB(p).inflate(0.002), R, G, B, alpha);
        }
        buffers.endBatch(Types.SEE_THROUGH_LINES);
        pose.popPose();
    }

    /** Линии без проверки глубины — видны сквозь блоки. */
    private static final class Types extends RenderType {
        private Types() {
            super("immersivesmithing_unused", DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS, 0, false, false,
                    () -> {}, () -> {});
        }

        static final RenderType SEE_THROUGH_LINES = create("immersivesmithing_ore_glow_lines",
                DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536, false, false,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_LINES_SHADER)
                        .setLineState(new LineStateShard(OptionalDouble.of(2.5)))
                        .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setOutputState(ITEM_ENTITY_TARGET)
                        .setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL)
                        .setDepthTestState(NO_DEPTH_TEST)
                        .createCompositeState(false));
    }
}
