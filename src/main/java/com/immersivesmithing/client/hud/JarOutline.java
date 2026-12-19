package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.FluxJarBlock;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

import java.util.OptionalDouble;

/**
 * Рамка выделения банки с порошком. Стекло банки полупрозрачное и рисуется позже рамки, а ванильная рамка пишет
 * глубину — вдоль её линий стекло не рисовалось, и рамка выглядела щелью в банке. Здесь та же рамка, но без записи
 * глубины: стекло ложится поверх неё.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class JarOutline {
    private JarOutline() {}

    @SubscribeEvent
    public static void onHighlight(RenderHighlightEvent.Block event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        BlockPos pos = event.getTarget().getBlockPos();
        var state = mc.level.getBlockState(pos);
        if (!(state.getBlock() instanceof FluxJarBlock)) return;
        event.setCanceled(true);
        var shape = state.getShape(mc.level, pos, CollisionContext.of(event.getCamera().getEntity()));
        Vec3 cam = event.getCamera().getPosition();
        double ox = pos.getX() - cam.x, oy = pos.getY() - cam.y, oz = pos.getZ() - cam.z;
        MultiBufferSource buffers = event.getMultiBufferSource();
        VertexConsumer vc = buffers.getBuffer(Types.LINES_NO_DEPTH_WRITE);
        PoseStack.Pose p = event.getPoseStack().last();
        shape.forAllEdges((x0, y0, z0, x1, y1, z1) -> {
            float dx = (float) (x1 - x0), dy = (float) (y1 - y0), dz = (float) (z1 - z0);
            float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= len;
            dy /= len;
            dz /= len;
            vc.addVertex(p, (float) (x0 + ox), (float) (y0 + oy), (float) (z0 + oz)).setColor(0, 0, 0, 0.4F).setNormal(p, dx, dy, dz);
            vc.addVertex(p, (float) (x1 + ox), (float) (y1 + oy), (float) (z1 + oz)).setColor(0, 0, 0, 0.4F).setNormal(p, dx, dy, dz);
        });
        if (buffers instanceof MultiBufferSource.BufferSource source) source.endBatch(Types.LINES_NO_DEPTH_WRITE);
    }

    /** Как ванильные линии рамки, но без записи глубины. */
    private static final class Types extends RenderType {
        private Types() {
            super("immersivesmithing_unused", DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS, 0, false, false,
                    () -> {}, () -> {});
        }

        static final RenderType LINES_NO_DEPTH_WRITE = create("immersivesmithing_jar_outline",
                DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536, false, false,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_LINES_SHADER)
                        .setLineState(new LineStateShard(OptionalDouble.empty()))
                        .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setOutputState(ITEM_ENTITY_TARGET)
                        .setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL)
                        .createCompositeState(false));
    }
}
