package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModItems;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** «Записки кузнеца» выдаются один раз — при первом входе в мир. */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class GuideEvents {
    private static final String GIVEN = ImmersiveSmithing.MODID + ".guide_given";

    private GuideEvents() {}

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;
        var data = player.getPersistentData();
        if (data.getBoolean(GIVEN)) return;
        data.putBoolean(GIVEN, true);
        ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(ModItems.SMITHING_GUIDE.get()));
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.getOriginal().getPersistentData().getBoolean(GIVEN)) event.getEntity().getPersistentData().putBoolean(GIVEN, true);
    }
}
