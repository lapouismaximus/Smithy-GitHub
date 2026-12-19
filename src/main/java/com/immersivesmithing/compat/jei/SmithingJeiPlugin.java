package com.immersivesmithing.compat.jei;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModRecipes;
import com.immersivesmithing.recipe.AnvilForgingRecipe;
import com.immersivesmithing.recipe.MortarRecipes;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * JEI: ковка на наковальне (заготовка → деталь, с формой детали), ступка (что во что толчётся, и масло из семян),
 * закалочные вёдра — каждая жидкость отдельным предметом. JEI мод не требует: без него этот класс не загружается.
 */
@JeiPlugin
public class SmithingJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID = ImmersiveSmithing.id("jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        // ведро закалочной жидкости: какая жидкость — компонент, в JEI каждое ведро своё
        registration.registerSubtypeInterpreter(ModItems.QUENCH_BUCKET.get(), new ISubtypeInterpreter<>() {
            @Override
            public @Nullable Object getSubtypeData(ItemStack stack, UidContext context) {
                return stack.get(ModDataComponents.BUCKET_LIQUID.get());
            }

            @Override
            public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                var liquid = stack.get(ModDataComponents.BUCKET_LIQUID.get());
                return liquid == null ? "" : liquid.name();
            }
        });
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new AnvilForgingCategory(gui), new MortarCategory(gui), new PolishingCategory(gui),
                new CrucibleCategory(gui), new QuenchCategory(gui), new CastingCategory(gui),
                new AssemblyCategory(gui), new FiringCategory(gui));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        var level = Minecraft.getInstance().level;
        if (level != null) {
            List<AnvilForgingRecipe> forging = new ArrayList<>();
            for (RecipeHolder<AnvilForgingRecipe> h : level.getRecipeManager().getAllRecipesFor(ModRecipes.ANVIL_FORGING.get())) {
                forging.add(h.value());
            }
            // по металлу и порядку деталей — как в файлах рецептов
            forging.sort(java.util.Comparator.comparing(r -> BuiltInRegistries.ITEM.getKey(r.result().getItem()).getPath()));
            registration.addRecipes(AnvilForgingCategory.TYPE, forging);
        }
        List<MortarCategory.Entry> mortar = new ArrayList<>();
        for (MortarRecipes.Recipe r : MortarRecipes.all()) mortar.add(MortarCategory.Entry.of(r));
        mortar.add(MortarCategory.Entry.oil());
        registration.addRecipes(MortarCategory.TYPE, mortar);

        List<PolishingCategory.Entry> polishing = new ArrayList<>();
        for (int i = 0; i < ModItems.ROUGH_PARTS.size() && i < ModItems.TOOL_PARTS.size(); i++) {
            polishing.add(new PolishingCategory.Entry(new ItemStack(ModItems.ROUGH_PARTS.get(i).get()),
                    new ItemStack(ModItems.TOOL_PARTS.get(i).get())));
        }
        registration.addRecipes(PolishingCategory.TYPE, polishing);
        registration.addRecipes(CrucibleCategory.TYPE, CrucibleCategory.Entry.all());
        registration.addRecipes(QuenchCategory.TYPE, QuenchCategory.all());
        registration.addRecipes(CastingCategory.TYPE, CastingCategory.Entry.all());
        registration.addRecipes(AssemblyCategory.TYPE, AssemblyCategory.all());
        registration.addRecipes(FiringCategory.TYPE, FiringCategory.Entry.all());
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(ModItems.SMITHING_ANVIL.get()), AnvilForgingCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.SMITHING_HAMMER.get()), AnvilForgingCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.SMITHING_FORGE.get()), AnvilForgingCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.MORTAR.get()), MortarCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.POLISHING_STONE.get()), PolishingCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.CRUCIBLE.get()), CrucibleCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.QUARTZ_CRUCIBLE.get()), CrucibleCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.MELTING_FURNACE.get()), CrucibleCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.SMITHING_FORGE.get()), CrucibleCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.QUENCH_TUB.get()), QuenchCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.CASTING_STAND.get()), CastingCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.ASSEMBLY_TABLE.get()), AssemblyCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.SMITHING_FORGE.get()), FiringCategory.TYPE);
        registration.addRecipeCatalyst(new ItemStack(ModItems.MELTING_FURNACE.get()), FiringCategory.TYPE);
    }
}
