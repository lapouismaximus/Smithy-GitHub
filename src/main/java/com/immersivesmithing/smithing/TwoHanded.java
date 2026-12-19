package com.immersivesmithing.smithing;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModTags;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Тигель несут двумя руками: в клещах (по ручке в каждой руке) или просто в руках (за боковые стенки). Пока в
 * основной руке такая ноша, левая рука занята: что в ней было — уходит в инвентарь, а если места нет — падает на землю.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class TwoHanded {
    private TwoHanded() {}

    public enum Kind { NONE, TONGS, POT }

    /** Тигель (обожжённый или сырой). */
    public static boolean isPot(ItemStack stack) {
        return Crucible.is(stack) || SmithingForgeBlockEntity.isRawCrucible(stack);
    }

    /** Что за ноша в этой руке: тигель в клещах, тигель в руках или ничего двуручного. */
    public static Kind of(ItemStack stack) {
        if (stack.is(ModTags.TONGS)) return isPot(SmithingTongsItem.getHeld(stack)) ? Kind.TONGS : Kind.NONE;
        return isPot(stack) ? Kind.POT : Kind.NONE;
    }

    public static Kind of(LivingEntity entity) {
        return entity == null ? Kind.NONE : of(entity.getMainHandItem());
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || of(player) == Kind.NONE) return;
        ItemStack off = player.getOffhandItem();
        if (off.isEmpty()) return;
        // левая рука нужна для ноши: предмет — в инвентарь, нет места — на землю
        ItemStack moved = off.copy();
        player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        if (!player.getInventory().add(moved)) {
            player.drop(moved, false);
            player.displayClientMessage(Component.translatable("message.immersivesmithing.two_hands_dropped"), true);
        } else {
            player.displayClientMessage(Component.translatable("message.immersivesmithing.two_hands"), true);
        }
    }
}
