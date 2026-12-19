package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.BlankStackBlock;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Shift + ПКМ заготовкой (обычной или маленькой) (в руке или в клещах): по заготовкам на блоке — положить в четверть под курсором, по верху
 * другого блока — начать новые заготовки над ним (в четверти под курсором). Блоки самого мода не трогаем — у них Shift + ПКМ своё.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class BlankStackEvents {
    private BlankStackEvents() {}

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!player.isSecondaryUseActive()) return;
        ItemStack stack = event.getItemStack();
        boolean tongs = stack.is(ModTags.TONGS);
        ItemStack blank = tongs ? SmithingTongsItem.getHeld(stack) : stack;
        if (!BlankStackBlock.stackable(blank)) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState clicked = level.getBlockState(pos);
        boolean done;
        if (clicked.getBlock() instanceof BlankStackBlock) {
            done = BlankStackBlock.add(level, pos, clicked, player, blank,
                    BlankStackBlock.quarterAt(pos, event.getHitVec().getLocation()));
        } else {
            if (event.getFace() != Direction.UP
                    || ImmersiveSmithing.MODID.equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(clicked.getBlock()).getNamespace())) {
                return;
            }
            done = BlankStackBlock.place(level, pos.above(), blank,
                    BlankStackBlock.quarterAt(pos.above(), event.getHitVec().getLocation()));
        }
        if (done && !level.isClientSide) {
            if (tongs) SmithingTongsItem.setHeld(stack, ItemStack.EMPTY);
            else stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
    }
}
