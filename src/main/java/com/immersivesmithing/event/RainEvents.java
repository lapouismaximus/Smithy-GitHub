package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.Rain;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Дождь остужает горячий металл быстрее: весь инвентарь игрока под дождём и предметы, лежащие на земле. */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class RainEvents {
    /** Как часто досчитывать дополнительное остывание, тиков. */
    private static final int PERIOD = 20;

    private RainEvents() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || player.tickCount % PERIOD != 0) return;
        if (!Rain.at(player.level(), player.blockPosition().above())) return;
        // кузнечные перчатки: дождь не остужает горячий металл в руках и в инвентаре
        if (com.immersivesmithing.smithing.Heat.wearsGloves(player)) return;
        var inventory = player.getInventory();
        boolean changed = false;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (Rain.coolItem(stack, player.level(), PERIOD)) changed = true;
        }
        if (changed) inventory.setChanged();
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity item) || item.level().isClientSide) return;
        if (item.tickCount % PERIOD != 0 || !Rain.at(item.level(), item.blockPosition())) return;
        ItemStack stack = item.getItem().copy();
        if (Rain.coolItem(stack, item.level(), PERIOD)) item.setItem(stack);
    }
}
