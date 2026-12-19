package com.immersivesmithing.compat.jei;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.MortarBlock;
import com.immersivesmithing.client.render.MortarRenderer;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.recipe.MortarRecipes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.drawable.IDrawableStatic;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Ступка: что толочь → ступка (3D), пестик толчёт, на дне — содержимое, после ударов — порошок → результат.
 * Отдельно — масло: 4 любых семени, перетолочь, набрать пустым ведром.
 */
public class MortarCategory implements IRecipeCategory<MortarCategory.Entry> {
    public static final RecipeType<Entry> TYPE = RecipeType.create(ImmersiveSmithing.MODID, "mortar", Entry.class);

    private static final int WIDTH = 162, HEIGHT = 64, OUT_X = 140, OUT_Y = 21;
    private static final float CX = 80, CY = 25, SIZE = 42, TURN = 225;
    /** Цикл: 4 удара по 0,6 с, потом пестик поднят и на дне — результат. */
    private static final float PERIOD = 3.2F, STROKE = 0.6F, DONE = 2.4F;
    private static final float[][] SPOTS = {{6.6F, 6.6F}, {9.4F, 9.4F}, {9.4F, 6.6F}, {6.6F, 9.4F}};

    /** Входы (каждый — варианты и сколько), выход; пометка — подпись при наведении на ступку. */
    public record Entry(List<Ingredient> inputs, List<Integer> counts, ItemStack output, @Nullable String note) {
        static Entry of(MortarRecipes.Recipe r) {
            List<Ingredient> in = new ArrayList<>();
            List<Integer> n = new ArrayList<>();
            r.inputs().forEach((item, count) -> {
                in.add(Ingredient.of(item.get()));
                n.add(count);
            });
            return new Entry(in, n, new ItemStack(r.output().get(), r.count()), null);
        }

        /** 4 семени (любые, вперемешку) + пустое ведро → ведро масла. */
        static Entry oil() {
            return new Entry(List.of(Ingredient.of(net.neoforged.neoforge.common.Tags.Items.SEEDS), Ingredient.of(Items.BUCKET)),
                    List.of(MortarRecipes.SEEDS_FOR_OIL, 1), new ItemStack(ModItems.OIL_BUCKET.get()), "jei.immersivesmithing.mortar.oil");
        }
    }

    private final IDrawable icon;
    private final IDrawable slot;
    private final IDrawableStatic arrow, arrowFilled;

    public MortarCategory(IGuiHelper gui) {
        this.icon = gui.createDrawableItemStack(new ItemStack(ModItems.MORTAR.get()));
        this.slot = gui.getSlotDrawable();
        this.arrow = gui.getRecipeArrow();
        this.arrowFilled = gui.getRecipeArrowFilled();
    }

    @Override
    public RecipeType<Entry> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.immersivesmithing.mortar");
    }

    @Override
    public @Nullable IDrawable getIcon() {
        return icon;
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Entry e, IFocusGroup focuses) {
        int n = e.inputs().size();
        int y0 = OUT_Y + 9 - n * 9;
        for (int i = 0; i < n; i++) {
            int count = e.counts().get(i);
            List<ItemStack> stacks = new ArrayList<>();
            for (ItemStack s : e.inputs().get(i).getItems()) stacks.add(s.copyWithCount(count));
            builder.addSlot(RecipeIngredientRole.INPUT, 3, y0 + i * 18 + 1).setBackground(slot, -1, -1).addItemStacks(stacks);
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X + 1, OUT_Y + 1).setBackground(slot, -1, -1).addItemStack(e.output());
    }

    @Override
    public void draw(Entry e, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        float t = JeiScene.cycle(PERIOD);
        boolean done = t >= DONE;
        JeiScene.arrow(g, arrow, arrowFilled, 23, OUT_Y + 1, 0);
        JeiScene.arrow(g, arrow, arrowFilled, 111, OUT_Y + 1, 0);

        // что лежит на дне: до конца — входы (без вёдер), после — результат
        List<ItemStack> contents = new ArrayList<>();
        if (done) {
            contents.add(e.output().is(ModItems.OIL_BUCKET.get()) ? ItemStack.EMPTY : e.output());
        } else {
            for (IRecipeSlotView v : slots.getSlotViews(RecipeIngredientRole.INPUT)) {
                v.getDisplayedItemStack().filter(s -> !s.is(Items.BUCKET)).ifPresent(contents::add);
            }
        }
        float lift;
        if (!done) {
            float w = (t % STROKE) / STROKE;
            lift = w < 0.65F ? JeiScene.smooth(w / 0.65F) : 1 - (float) Math.pow((w - 0.65F) / 0.35F, 2);
        } else {
            lift = JeiScene.smooth((t - DONE) / 0.4F);
        }

        JeiScene.begin(g, CX, CY, SIZE, TURN);
        JeiScene.block(g, ModBlocks.MORTAR.get().defaultBlockState());
        int spot = 0;
        for (ItemStack s : contents) {
            for (int i = 0; i < Math.max(1, s.getCount()) && spot < SPOTS.length && !s.isEmpty(); i++, spot++) {
                JeiScene.flatItem(g, s.copyWithCount(1), SPOTS[spot][0], MortarBlock.FLOOR + 0.05F + spot * 0.02F,
                        SPOTS[spot][1], 3.6F, spot * 67.0F);
            }
        }
        JeiScene.model(g, MortarRenderer.PESTLE_MODEL, 8, MortarBlock.FLOOR + 0.15F + lift * MortarRenderer.TRAVEL, 8);
        JeiScene.end(g);

        // пыль при ударе пестика
        float[] hit = JeiScene.project(CX, CY, SIZE, TURN, 8, 2.5F, 8);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        if (!done) {
            for (int k = 1; k <= 4; k++) {
                float age = (t - STROKE * k + 0.21F) / 0.3F;
                if (age < 0 || age > 1) continue;
                var r = new java.util.Random(k * 101L);
                int a = (int) (255 * (1 - age));
                for (int i = 0; i < 6; i++) {
                    int x = Math.round(hit[0] + (r.nextFloat() - 0.5F) * 14 * age), y = Math.round(hit[1] - r.nextFloat() * 8 * age);
                    g.fill(x, y, x + 1, y + 1, a << 24 | 0xC8BEAF);
                }
            }
        }
        g.pose().popPose();
        JeiScene.centered(g, Component.translatable("jei.immersivesmithing.mortar.count", MortarRecipes.STROKES), CX, 54, 80,
                JeiScene.TEXT);
    }

    @Override
    public void getTooltip(mezz.jei.api.gui.builder.ITooltipBuilder tooltip, Entry e, IRecipeSlotsView slots, double mouseX, double mouseY) {
        if (mouseX >= CX - 24 && mouseX < CX + 24 && mouseY >= 0 && mouseY < HEIGHT) {
            tooltip.add(Component.translatable("jei.immersivesmithing.mortar.strokes", MortarRecipes.STROKES));
            if (e.note() != null) tooltip.add(Component.translatable(e.note()));
        }
    }
}
