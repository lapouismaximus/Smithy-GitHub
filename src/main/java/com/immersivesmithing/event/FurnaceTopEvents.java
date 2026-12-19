package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.MeltingFurnaceBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/** На верх плавильной печи ничего не ставят: там стоит труба. */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class FurnaceTopEvents {
    private FurnaceTopEvents() {}

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (MeltingFurnaceBlock.isFurnaceTop(event.getLevel(), event.getPos())) event.setCanceled(true);
    }
}
