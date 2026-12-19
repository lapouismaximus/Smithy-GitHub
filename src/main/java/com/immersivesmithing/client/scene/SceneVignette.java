package com.immersivesmithing.client.scene;

import com.immersivesmithing.ImmersiveSmithing;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.pockyl.diegesis.api.client.DiegesisClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Ванильное виньетирование в сценах станций. Сцена Diegesis — экран, и вместе со всем интерфейсом прячет затемнение
 * краёв; рисуем его сами под интерфейсом сцены, как {@code Gui#renderVignette}: та же текстура и смешивание, яркость
 * плавно идёт за освещённостью там, где камера (только при «детальной» графике — как в ванили).
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class SceneVignette {
    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/misc/vignette.png");
    private static float brightness = 1.0F;
    private static long nanos;

    private SceneVignette() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRender(ScreenEvent.Render.Pre event) {
        if (!DiegesisClient.isFocused()) {
            nanos = 0;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Entity camera = mc.getCameraEntity();
        if (mc.level == null || camera == null || !Minecraft.useFancyGraphics()) return;

        // как Gui#updateVignetteBrightness: темнее, где темно; ваниль подтягивает на 1 % за тик — здесь за кадр по времени
        float light = LightTexture.getBrightness(mc.level.dimensionType(),
                mc.level.getMaxLocalRawBrightness(BlockPos.containing(camera.getX(), camera.getEyeY(), camera.getZ())));
        float target = Mth.clamp(1.0F - light, 0.0F, 1.0F);
        long now = System.nanoTime();
        if (nanos == 0) brightness = target;
        else brightness += (target - brightness) * Math.min(1.0F, (now - nanos) / 1e9F * 20 * 0.01F);
        nanos = now;

        GuiGraphics g = event.getGuiGraphics();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
        g.setColor(brightness, brightness, brightness, 1.0F);
        g.blit(TEXTURE, 0, 0, -90, 0.0F, 0.0F, g.guiWidth(), g.guiHeight(), g.guiWidth(), g.guiHeight());
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
}
