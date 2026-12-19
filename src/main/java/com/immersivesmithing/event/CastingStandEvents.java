package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.CastingStandBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Shift + ПКМ по литейной подставке всегда доходит до неё, даже с предметом в руке (иначе ванилла пропускает блок
 * и, например, тигель в руке ставится рядом вместо того, чтобы снять тигель с подставки).
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class CastingStandEvents {
    private CastingStandEvents() {}

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity().isSecondaryUseActive()
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof CastingStandBlock) {
            event.setUseBlock(TriState.TRUE);
        }
    }
}
