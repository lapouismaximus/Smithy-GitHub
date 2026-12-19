package com.immersivesmithing.client;

import com.immersivesmithing.client.armor.GlovesRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Рука игрока (его скин, с рукавом) в сценах станций — держит клещи у наковальни, инструмент при заточке.
 * Камера сцены прячет самого игрока, поэтому руку рисуем сами — той же моделью, что и от первого лица.
 */
public final class SceneArms {
    private SceneArms() {}

    /**
     * @param grip       где кисть (в текущих координатах pose)
     * @param toHand     направление от плеча к кисти (рука тянется вдоль него)
     * @param blockSize  сколько единиц pose в одном блоке (сцены Diegesis — 16, пиксели)
     */
    public static void render(PoseStack pose, MultiBufferSource buffers, int light, boolean right,
                              Vector3f grip, Vector3f toHand, float blockSize) {
        Minecraft mc = Minecraft.getInstance();
        AbstractClientPlayer player = mc.player;
        if (player == null) return;
        EntityRenderer<? super AbstractClientPlayer> renderer = mc.getEntityRenderDispatcher().getRenderer(player);
        if (!(renderer instanceof PlayerRenderer playerRenderer)) return;
        Vector3f dir = new Vector3f(toHand).normalize();
        pose.pushPose();
        pose.translate(grip.x, grip.y, grip.z);
        // модель руки (без поворота) вытянута вдоль +Y: плечо у y = 0, кисть у y = 12/16 блока
        pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, dir.x, dir.y, dir.z));
        pose.scale(blockSize, blockSize, blockSize);
        // кисть (центр ладони, x = ∓6/16) — в точку хвата
        pose.translate(right ? 0.375F : -0.375F, -0.72F, 0);
        // рука и кузнечные перчатки, если надеты (как от первого лица)
        GlovesRenderer.renderArm(playerRenderer, pose, buffers, light, player, right);
        pose.popPose();
    }
}
