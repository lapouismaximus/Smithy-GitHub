package com.immersivesmithing.compat.jei;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.client.hud.HeatBar;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Alloy;
import com.immersivesmithing.recipe.AnvilForgingRecipe;
import com.immersivesmithing.smithing.Blanks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.drawable.IDrawableStatic;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Ковка на наковальне: заготовка → наковальня (3D), молот бьёт три раза, на третьем ударе заготовка становится
 * деталью и летят искры → деталь. Внизу — шкала нагрева металла (зелёная скобка — где куётся) и где его греть.
 */
public class AnvilForgingCategory implements IRecipeCategory<AnvilForgingRecipe> {
    public static final RecipeType<AnvilForgingRecipe> TYPE =
            RecipeType.create(ImmersiveSmithing.MODID, "anvil_forging", AnvilForgingRecipe.class);

    private static final int WIDTH = 172, HEIGHT = 74;
    private static final int IN_X = 2, SLOT_Y = 23, OUT_X = 151;
    /** Сцена: середина блока, сторона блока в пикселях окна, разворот как у блока в инвентаре. */
    private static final float CX = 80, CY = 34, SIZE = 44, TURN = 225;
    /** Цикл: три удара по 0,6 с, потом деталь лежит, молот поднят. */
    private static final float PERIOD = 3.0F, STROKE = 0.6F, DONE = 1.8F;
    /** Молот: длина от руки до бойка, угол рукояти иконки, углы удара и замаха, крупность иконки. */
    private static final float HAMMER_L = 23, ICON_ANGLE = -45, STRIKE = 200, RAISED = 262, HAMMER_K = 2.0F;

    private final IDrawable icon;
    private final IDrawable slot;
    private final IDrawableStatic arrow, arrowFilled;
    private final ItemStack hammer = new ItemStack(ModItems.SMITHING_HAMMER.get());

    public AnvilForgingCategory(IGuiHelper gui) {
        this.icon = gui.createDrawableItemStack(new ItemStack(ModItems.SMITHING_ANVIL.get()));
        this.slot = gui.getSlotDrawable();
        this.arrow = gui.getRecipeArrow();
        this.arrowFilled = gui.getRecipeArrowFilled();
    }

    @Override
    public RecipeType<AnvilForgingRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.immersivesmithing.anvil_forging");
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
    public void setRecipe(IRecipeLayoutBuilder builder, AnvilForgingRecipe recipe, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, IN_X + 1, SLOT_Y + 1).setBackground(slot, -1, -1).addIngredients(recipe.ingredient());
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X + 1, SLOT_Y + 1).setBackground(slot, -1, -1).addItemStack(recipe.result());
    }

    @Override
    public void draw(AnvilForgingRecipe recipe, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        float t = JeiScene.cycle(PERIOD);
        boolean done = t >= DONE;
        ItemStack blank = slots.getSlotViews(RecipeIngredientRole.INPUT).isEmpty() ? ItemStack.EMPTY
                : slots.getSlotViews(RecipeIngredientRole.INPUT).get(0).getDisplayedItemStack().orElse(ItemStack.EMPTY);

        JeiScene.arrow(g, arrow, arrowFilled, 23, SLOT_Y + 1, 0);
        JeiScene.arrow(g, arrow, arrowFilled, 122, SLOT_Y + 1, 0);

        // наковальня, на ней — заготовка, после третьего удара — деталь
        JeiScene.begin(g, CX, CY, SIZE, TURN);
        JeiScene.block(g, ModBlocks.SMITHING_ANVIL.get().defaultBlockState());
        float top = 12.05F;
        if (done) {
            JeiScene.flatItem(g, recipe.result(), 8, top, 8, 8, 0);
        } else if (!blank.isEmpty()) {
            // брусок заготовки — объёмный (своим рендером); сварочный пакет — иконкой
            JeiScene.flatItem(g, blank, 8, top, 8, Blanks.isBrick(blank) ? 16 : 8, 0);
        }
        JeiScene.end(g);

        // молот: замах и удар (рукоять — в руке справа сверху), после ковки — поднят
        float[] strike = JeiScene.project(CX, CY, SIZE, TURN, 8, 12.6F, 8);
        float phi;
        if (t < DONE) {
            float w = (t % STROKE) / STROKE;
            phi = w < 0.72F ? STRIKE + (RAISED - STRIKE) * JeiScene.smooth(w / 0.72F)
                    : RAISED + (STRIKE - RAISED) * (float) Math.pow((w - 0.72F) / 0.28F, 2);
        } else {
            phi = STRIKE + (RAISED - STRIKE) * JeiScene.smooth((t - DONE) / 0.5F);
        }
        double ps = Math.toRadians(STRIKE);
        float px = strike[0] - (float) Math.cos(ps) * HAMMER_L, py = strike[1] - (float) Math.sin(ps) * HAMMER_L;
        PoseStack p = g.pose();
        p.pushPose();
        p.translate(px, py, 250);
        p.mulPose(Axis.ZP.rotationDegrees(phi - ICON_ANGLE));
        p.scale(HAMMER_K, HAMMER_K, 1);
        p.translate(-1.5F, -14.5F, 0);
        g.renderItem(hammer, 0, 0);
        p.popPose();

        // искры на каждом ударе
        p.pushPose();
        p.translate(0, 0, 400);
        for (int k = 1; k <= 3; k++) JeiScene.sparks(g, strike[0], strike[1], (t - STROKE * k) / 0.35F, k, 9);
        p.popPose();

        // нагрев: где куётся этот металл и где его греть
        Alloy alloy = Alloy.of(recipe.result());
        JeiFuel.bar(g, 2, 58, HeatBar.metal(alloy, alloy.forgeBest(), HeatBar.forgeMarks(alloy)));
        JeiScene.text(g, JeiFuel.forge(alloy.forgeBest()), 84, 61, WIDTH - 86, JeiScene.TEXT);
    }
}
