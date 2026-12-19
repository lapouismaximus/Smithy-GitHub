package com.immersivesmithing.event;

import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModDataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Остывший металл в инвентаре теряет компонент температуры — чтобы снова складываться в стаки
 * с обычными слитками. Сама температура считается по времени и обновлять её не нужно.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class HeatEvents {

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;
        if (player.tickCount % 40 != 0) return;
        long now = player.level().getGameTime();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            Heat heat = stack.get(ModDataComponents.HEAT.get());
            if (heat != null && heat.at(now) <= Heat.AMBIENT + 5.0F) {
                stack.remove(ModDataComponents.HEAT.get());
            }
        }
    }

    private HeatEvents() {}
}
