package com.immersivesmithing.client;

import com.immersivesmithing.ImmersiveSmithing;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;
import vazkii.patchouli.api.PatchouliAPI;
import vazkii.patchouli.client.handler.MultiblockVisualizationHandler;

/**
 * 3D-проекция постройки из «Записок кузнеца» (кнопка «глаз» на странице мультиблока): Patchouli держит её, пока
 * постройка не собрана. Клавиша (H) убирает проекцию; проекция из нашей книги исчезает и сама, если книги нет в
 * инвентаре.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class GuideProjection {
    private GuideProjection() {}

    public static final KeyMapping KEY = new KeyMapping("key.immersivesmithing.hide_projection", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H, "key.categories.immersivesmithing");

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(KEY);
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean shown = MultiblockVisualizationHandler.hasMultiblock;
        while (KEY.consumeClick()) {
            if (shown && mc.screen == null) {
                PatchouliAPI.get().clearMultiblock();
                shown = false;
            }
        }
        if (!shown || mc.player == null) return;
        var bookmark = MultiblockVisualizationHandler.bookmark;
        boolean ours = bookmark != null && bookmark.entry != null && ImmersiveSmithing.MODID.equals(bookmark.entry.getNamespace());
        if (ours && !mc.player.getInventory().contains(s -> s.getItem() instanceof com.immersivesmithing.item.GuideBookItem)) {
            PatchouliAPI.get().clearMultiblock();
        }
    }
}
