package com.immersivesmithing.client.scene;

import com.immersivesmithing.ImmersiveSmithing;
import com.pockyl.diegesis.api.client.DiegesisClient;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Интерфейс этапа ковки. Модальный оверлей Diegesis забирает себе всю мышь, поэтому во время ковки
 * свой HUD рисуется поверх экрана сцены через события экрана, а его клики перехватываются до сцены:
 * кнопка «◀ Форма» и ПКМ — назад к выбору формы, колесо — режим молота.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class ForgingHud {

    @Nullable
    private static AnvilStationBehavior forging() {
        AnvilStationBehavior b = AnvilStationBehavior.active();
        return b != null && b.isForging() && DiegesisClient.isFocused() ? b : null;
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Post event) {
        AnvilStationBehavior b = forging();
        if (b != null) {
            b.hud().render(event.getGuiGraphics(), event.getMouseX(), event.getMouseY(), event.getPartialTick());
        }
    }

    @SubscribeEvent
    public static void onClick(ScreenEvent.MouseButtonPressed.Pre event) {
        AnvilStationBehavior b = forging();
        if (b == null) return;
        if (event.getButton() == 1) {
            b.openSelection();
            event.setCanceled(true);
        } else if (b.hud().mouseClicked(event.getMouseX(), event.getMouseY(), event.getButton())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onScroll(ScreenEvent.MouseScrolled.Pre event) {
        AnvilStationBehavior b = forging();
        if (b == null || event.getScrollDeltaY() == 0) return;
        event.setCanceled(true); // колесо в сцене ковки не крутит камеру и хотбар
    }

    private ForgingHud() {}
}
