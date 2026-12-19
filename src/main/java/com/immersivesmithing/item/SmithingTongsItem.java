package com.immersivesmithing.item;

import net.minecraft.core.BlockPos;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.List;

/**
 * Кузнечные клещи. Берут металл из горна и с наковальни и держат его в губках (компонент HELD),
 * а не кладут в инвентарь: ПКМ клещами с металлом по горну / наковальне — положить туда,
 * пустыми клещами — взять. Shift + ПКМ — разжать клещи, металл уходит в инвентарь.
 */
public class SmithingTongsItem extends Item {
    public SmithingTongsItem(Properties properties) {
        super(properties);
    }

    // ---------- Что в губках ----------

    public static ItemStack getHeld(ItemStack tongs) {
        ItemContainerContents contents = tongs.get(ModDataComponents.HELD.get());
        return contents == null ? ItemStack.EMPTY : contents.copyOne();
    }

    public static boolean isHolding(ItemStack tongs) {
        return !getHeld(tongs).isEmpty();
    }

    public static void setHeld(ItemStack tongs, ItemStack held) {
        if (held.isEmpty()) tongs.remove(ModDataComponents.HELD.get());
        else tongs.set(ModDataComponents.HELD.get(), ItemContainerContents.fromItems(List.of(held.copy())));
    }

    // ---------- Shift + ПКМ — разжать ----------

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack tongs = player.getItemInHand(hand);
        if (player.isSecondaryUseActive() && isHolding(tongs)) {
            if (!level.isClientSide) release(tongs, player);
            return InteractionResultHolder.sidedSuccess(tongs, level.isClientSide);
        }
        return InteractionResultHolder.pass(tongs);
    }

    /** С зажатой Shift клик по блоку не доходит до блока — разжимаем и здесь. */
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && player.isSecondaryUseActive() && isHolding(context.getItemInHand())) {
            if (!context.getLevel().isClientSide) release(context.getItemInHand(), player);
            return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
        }
        // тигель в губках — поставить на верх блока
        ItemStack held = getHeld(context.getItemInHand());
        if (com.immersivesmithing.smithing.Crucible.is(held) && context.getClickedFace() == net.minecraft.core.Direction.UP) {
            Level level = context.getLevel();
            if (!level.isClientSide && com.immersivesmithing.block.CrucibleBlock.place(level,
                    context.getClickedPos().above(), held, context.getHorizontalDirection().getOpposite())) {
                setHeld(context.getItemInHand(), ItemStack.EMPTY);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    private static void release(ItemStack tongs, Player player) {
        ItemStack held = getHeld(tongs);
        setHeld(tongs, ItemStack.EMPTY);
        ItemHandlerHelper.giveItemToPlayer(player, held);
        player.level().playSound(null, player.blockPosition(), ModSounds.WORKPIECE_TAKE.get(),
                SoundSource.PLAYERS, 0.6F, 1.2F);
    }

    // ---------- Бочка с песком и закалочный чан ----------

    /** Shift + ПКМ клещами по сосуду для детали доходит до блока — так из него достают деталь. */
    @Override
    public boolean doesSneakBypassUse(ItemStack stack, net.minecraft.world.level.LevelReader level, BlockPos pos,
                                      Player player) {
        return level.getBlockState(pos).getBlock() instanceof com.immersivesmithing.block.MetalVesselBlock;
    }
    // ---------- Подсказка ----------

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ItemStack held = getHeld(stack);
        if (!held.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.immersivesmithing.tongs.holding",
                    held.getHoverName(), held.getCount()).withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.translatable("tooltip.immersivesmithing.tongs.release")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        tooltip.add(Component.translatable("tooltip.immersivesmithing.smithing_tongs").withStyle(ChatFormatting.GRAY));
    }
}
