package com.immersivesmithing.recipe;

import com.immersivesmithing.smithing.ToolParts;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.registry.ModRecipes;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

/**
 * Сборка инструмента на верстаке: обычный рецепт с формой («immersivesmithing:tool_assembly», поля как у
 * minecraft:crafting_shaped), но если навершие закалено, инструмент получает бонус прочности своей ступени закалки
 * ({@link Tempering#applyToTool}) — это видно уже в слоте результата.
 */
public class ToolAssemblyRecipe extends ShapedRecipe {
    public ToolAssemblyRecipe(ShapedRecipe base) {
        super(base.getGroup(), base.category(), base.pattern, base.getResultItem(null), base.showNotification());
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack tool = super.assemble(input, registries);
        // отметка о закалке — от рабочей части; прочность — сумма бонусов всех закалённых деталей
        float bonus = 0;
        for (int i = 0; i < input.size(); i++) {
            ItemStack part = input.getItem(i);
            if (!Tempering.isTempered(part)) continue;
            bonus += Tempering.bonus(part);
            if (ToolParts.role(part) == ToolParts.Role.WORKING) Tempering.applyToTool(tool, part, 0);
        }
        if (bonus > 0 && tool.isDamageableItem()) {
            tool.set(net.minecraft.core.component.DataComponents.MAX_DAMAGE, Math.round(tool.getMaxDamage() * (1.0F + bonus)));
        }
        return tool;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.TOOL_ASSEMBLY_SERIALIZER.get();
    }

    public static class Serializer implements RecipeSerializer<ToolAssemblyRecipe> {
        private static final MapCodec<ToolAssemblyRecipe> CODEC =
                ShapedRecipe.Serializer.CODEC.xmap(ToolAssemblyRecipe::new, r -> r);
        private static final StreamCodec<RegistryFriendlyByteBuf, ToolAssemblyRecipe> STREAM_CODEC =
                ShapedRecipe.Serializer.STREAM_CODEC.map(ToolAssemblyRecipe::new, r -> r);

        @Override
        public MapCodec<ToolAssemblyRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ToolAssemblyRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
