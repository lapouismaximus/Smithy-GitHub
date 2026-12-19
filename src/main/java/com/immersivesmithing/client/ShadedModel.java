package com.immersivesmithing.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

/**
 * Подвижные части блоков (мехи, дверца печи, стоящий тигель) рисуются рендерером блока-сущности; через тип сущностей
 * они освещались не так, как соседние блоки мира, и выглядели плоскими. Здесь модель кладётся в блочный слой
 * ({@link RenderType#cutout()}, как падающий блок) с ванильным затенением граней: верх — 1, север/юг — 0,8,
 * запад/восток — 0,6, низ — 0,5 (по направлению грани в мире, с учётом поворота блока).
 */
public final class ShadedModel {
    private ShadedModel() {}

    private static final Direction[] DIRECTIONS = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.WEST, Direction.EAST, null};

    /** Модель целиком, цвет r g b на все грани (у наших моделей нет tintindex). */
    public static void render(PoseStack.Pose pose, MultiBufferSource buffers, BakedModel model, float r, float g, float b,
                              int light) {
        var vc = buffers.getBuffer(RenderType.cutout());
        RandomSource random = RandomSource.create();
        Vector3f n = new Vector3f();
        for (Direction d : DIRECTIONS) {
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(null, d, random, ModelData.EMPTY, RenderType.cutout())) {
                float s = shade(pose, quad, n);
                vc.putBulkData(pose, quad, r * s, g * s, b * s, 1.0F, light, OverlayTexture.NO_OVERLAY);
            }
        }
    }

    /** Ванильное затенение грани по её направлению в мире (повёрнутая грань — смесь по осям). */
    static float shade(PoseStack.Pose pose, BakedQuad quad, Vector3f tmp) {
        if (!quad.isShade()) return 1.0F;
        var dn = quad.getDirection().getNormal();
        pose.normal().transform(tmp.set(dn.getX(), dn.getY(), dn.getZ()));
        if (tmp.lengthSquared() < 1e-6F) return 1.0F;
        tmp.normalize();
        var level = Minecraft.getInstance().level;
        boolean constant = level != null && level.effects().constantAmbientLight();
        float up = constant ? 0.9F : 1.0F, down = constant ? 0.9F : 0.5F;
        return tmp.x * tmp.x * 0.6F + tmp.z * tmp.z * 0.8F + tmp.y * tmp.y * (tmp.y > 0 ? up : down);
    }
}
