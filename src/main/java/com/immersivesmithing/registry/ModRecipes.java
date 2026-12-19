package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.recipe.AnvilForgingRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRecipes {
    public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES =
            DeferredRegister.create(Registries.RECIPE_TYPE, ImmersiveSmithing.MODID);
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, ImmersiveSmithing.MODID);

    public static final DeferredHolder<RecipeType<?>, RecipeType<AnvilForgingRecipe>> ANVIL_FORGING =
            RECIPE_TYPES.register("anvil_forging", () -> RecipeType.simple(ImmersiveSmithing.id("anvil_forging")));

    public static final DeferredHolder<RecipeSerializer<?>, AnvilForgingRecipe.Serializer> ANVIL_FORGING_SERIALIZER =
            RECIPE_SERIALIZERS.register("anvil_forging", AnvilForgingRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, com.immersivesmithing.recipe.ToolAssemblyRecipe.Serializer> TOOL_ASSEMBLY_SERIALIZER =
            RECIPE_SERIALIZERS.register("tool_assembly", com.immersivesmithing.recipe.ToolAssemblyRecipe.Serializer::new);

    /** Бесформенный крафт, где инструмент (ножницы) остаётся в сетке, теряя единицу прочности. */
    public static final DeferredHolder<RecipeSerializer<?>, com.immersivesmithing.recipe.ToolDamagingRecipe.Serializer> TOOL_DAMAGING_SERIALIZER =
            RECIPE_SERIALIZERS.register("tool_damaging", com.immersivesmithing.recipe.ToolDamagingRecipe.Serializer::new);

    private ModRecipes() {}
}
