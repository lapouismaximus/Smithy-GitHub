package com.immersivesmithing.recipe;

import com.immersivesmithing.smithing.VoxelGrid;
import com.immersivesmithing.smithing.Stretch;
import com.immersivesmithing.registry.ModRecipes;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Рецепт ковки на наковальне:
 * <pre>
 * {
 *   "type": "immersivesmithing:anvil_forging",
 *   "ingredient": { "item": "immersivesmithing:iron_blank" },
 *   "pattern": [ [ "16 строк по 16 символов" ] ],   // '#' = металл; это пиксели иконки детали 1:1
 *   "result": { "id": "immersivesmithing:iron_shovel_head_rough" }
 * }
 * </pre>
 * Деталь вырастает из заготовки до формы шаблона (см. {@link Stretch}). Ингредиент может быть списком
 * (например, гарда — из малой или обычной заготовки).
 */
public record AnvilForgingRecipe(Ingredient ingredient, VoxelGrid pattern, ItemStack result)
        implements Recipe<SingleRecipeInput> {

    /**
     * Клетки формы на наковальне (x + z·16) — шаблон сдвинут так, что деталь лежит по центру рабочей поверхности
     * (см. {@link #centerShift}).
     */
    public List<Integer> cells() {
        int[] s = centerShift();
        List<Integer> out = new java.util.ArrayList<>();
        for (int c : Stretch.cells(pattern)) out.add(((c & 15) + s[0]) + ((c >> 4) + s[1]) * 16);
        return out;
    }

    /**
     * Сдвиг шаблона к центру сетки, клеток {dx, dz}: середина контура детали встаёт в середину сетки 16 × 16.
     * Клетка шаблона (x, z) лежит на наковальне в (x + dx, z + dz); иконку детали и поковки сдвигают так же.
     */
    public int[] centerShift() {
        int minX = 15, maxX = 0, minZ = 15, maxZ = 0;
        boolean any = false;
        for (int c : Stretch.cells(pattern)) {
            any = true;
            minX = Math.min(minX, c & 15);
            maxX = Math.max(maxX, c & 15);
            minZ = Math.min(minZ, c >> 4);
            maxZ = Math.max(maxZ, c >> 4);
        }
        if (!any) return new int[]{0, 0};
        return new int[]{Math.floorDiv(15 - minX - maxX, 2), Math.floorDiv(15 - minZ - maxZ, 2)};
    }

    @Override
    public boolean matches(SingleRecipeInput input, Level level) {
        return ingredient.test(input.item());
    }

    @Override
    public ItemStack assemble(SingleRecipeInput input, HolderLookup.Provider registries) {
        return result.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return result;
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        return NonNullList.of(Ingredient.EMPTY, ingredient);
    }

    /** Не показывать в книге рецептов ванильного верстака. */
    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.ANVIL_FORGING_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ModRecipes.ANVIL_FORGING.get();
    }

    public static class Serializer implements RecipeSerializer<AnvilForgingRecipe> {
        private static final MapCodec<AnvilForgingRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(AnvilForgingRecipe::ingredient),
                VoxelGrid.PATTERN_CODEC.fieldOf("pattern").forGetter(AnvilForgingRecipe::pattern),
                ItemStack.STRICT_CODEC.fieldOf("result").forGetter(AnvilForgingRecipe::result)
        ).apply(i, AnvilForgingRecipe::new));

        private static final StreamCodec<RegistryFriendlyByteBuf, AnvilForgingRecipe> STREAM_CODEC = StreamCodec.composite(
                Ingredient.CONTENTS_STREAM_CODEC, AnvilForgingRecipe::ingredient,
                VoxelGrid.STREAM_CODEC, AnvilForgingRecipe::pattern,
                ItemStack.STREAM_CODEC, AnvilForgingRecipe::result,
                AnvilForgingRecipe::new);

        @Override
        public MapCodec<AnvilForgingRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, AnvilForgingRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
