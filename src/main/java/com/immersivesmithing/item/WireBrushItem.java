package com.immersivesmithing.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Металлическая щётка: ПКМ по заготовке на наковальне счищает слой окалины, которая нарастает в горне.
 * Сама логика — в {@link com.immersivesmithing.block.SmithingAnvilBlock}.
 */
public class WireBrushItem extends Item {
    /** Пауза между проходами щёткой, тики. */
    public static final int COOLDOWN_TICKS = 6;

    public WireBrushItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.immersivesmithing.wire_brush").withStyle(ChatFormatting.GRAY));
    }
}
