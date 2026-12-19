package com.immersivesmithing.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Кузнечный молот. Логика удара — в SmithingAnvilBlock#useItemOn и сцене ковки (удары в ритм).
 * Молотом считается любой предмет из тега #immersivesmithing:hammers.
 */
public class SmithingHammerItem extends Item {
    public SmithingHammerItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.immersivesmithing.smithing_hammer").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.immersivesmithing.hammer_rhythm").withStyle(ChatFormatting.DARK_GRAY));
    }
}
