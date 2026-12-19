package com.immersivesmithing.recipe;

import com.immersivesmithing.registry.ModRecipes;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * Бесформенный рецепт, в котором инструмент (ножницы и т. п.) не тратится: остаётся в сетке, потеряв одну единицу
 * прочности — как после одного использования. Сломался — пропадает. JSON — как у обычного бесформенного рецепта.
 */
public class ToolDamagingRecipe extends ShapelessRecipe {
    public ToolDamagingRecipe(ShapelessRecipe base) {
        super(base.getGroup(), base.category(), base.getResultItem(null), base.getIngredients());
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> out = super.getRemainingItems(input);
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (!stack.isDamageableItem()) continue;
            ItemStack tool = stack.copyWithCount(1);
            tool.setDamageValue(tool.getDamageValue() + 1);
            out.set(i, tool.getDamageValue() >= tool.getMaxDamage() ? ItemStack.EMPTY : tool);
        }
        return out;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.TOOL_DAMAGING_SERIALIZER.get();
    }

    public static class Serializer implements RecipeSerializer<ToolDamagingRecipe> {
        @SuppressWarnings("unchecked")
        private static final RecipeSerializer<ShapelessRecipe> BASE = (RecipeSerializer<ShapelessRecipe>) (Object) RecipeSerializer.SHAPELESS_RECIPE;
        private static final MapCodec<ToolDamagingRecipe> CODEC = BASE.codec().xmap(ToolDamagingRecipe::new, r -> r);
        private static final StreamCodec<RegistryFriendlyByteBuf, ToolDamagingRecipe> STREAM_CODEC =
                BASE.streamCodec().map(ToolDamagingRecipe::new, r -> r);

        @Override
        public MapCodec<ToolDamagingRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ToolDamagingRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
