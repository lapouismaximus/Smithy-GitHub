package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.item.ApronTools;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Раз в несколько тиков записывает в надетый фартук, какие инструменты на нём висят (их видят другие игроки). */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class ApronToolsEvents {
    private ApronToolsEvents() {
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity().level().isClientSide || event.getEntity().tickCount % 5 != 0) return;
        ApronTools.sync(event.getEntity());
    }
}
