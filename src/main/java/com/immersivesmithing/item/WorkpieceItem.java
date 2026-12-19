package com.immersivesmithing.item;

import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Metal;
import com.immersivesmithing.smithing.WorkpieceData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * Недокованная заготовка. Положи её обратно на наковальню, чтобы продолжить. В инвентаре — текстура
 * промежуточной стадии ковки своей детали ({@code item/forging/<деталь>_stage1..3}), по проценту выковки.
 */
public class WorkpieceItem extends Item {
    public WorkpieceItem(Properties properties) {
        super(properties);
    }

    public static ItemStack create(Item material, Metal metal, @Nullable ResourceLocation target, int progress) {
        ItemStack stack = new ItemStack(ModItems.WORKPIECE.get());
        stack.set(ModDataComponents.WORKPIECE.get(), new WorkpieceData(material, metal, Optional.ofNullable(target),
                Math.max(0, Math.min(100, progress))));
        return stack;
    }

    @Override
    public Component getName(ItemStack stack) {
        WorkpieceData data = stack.get(ModDataComponents.WORKPIECE.get());
        if (data == null) return super.getName(stack);
        return Component.translatable("item.immersivesmithing.workpiece.of", data.material().getDescription());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        WorkpieceData data = stack.get(ModDataComponents.WORKPIECE.get());
        if (data != null) {
            tooltip.add(Component.translatable("tooltip.immersivesmithing.workpiece.progress", data.progress())
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("tooltip.immersivesmithing.workpiece").withStyle(ChatFormatting.DARK_GRAY));
    }
}
