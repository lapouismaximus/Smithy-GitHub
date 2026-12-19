package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.MortarBlockEntity;
import com.immersivesmithing.registry.ModItems;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Масло из ступки: Shift + ПКМ пустым ведром по ступке, где выжаты семена. Через событие, потому что
 * с предметом в руке и зажатым Shift ванилла блоку клик не передаёт.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class MortarOilEvents {
    private MortarOilEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        ItemStack held = event.getItemStack();
        if (!player.isShiftKeyDown() || !held.is(Items.BUCKET)
                || !(event.getLevel().getBlockEntity(event.getPos()) instanceof MortarBlockEntity mortar) || !mortar.hasOil()) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getLevel().isClientSide || !mortar.takeOil()) return;
        player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(held, player, new ItemStack(ModItems.OIL_BUCKET.get())));
        event.getLevel().playSound(null, event.getPos(), SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
    }
}
