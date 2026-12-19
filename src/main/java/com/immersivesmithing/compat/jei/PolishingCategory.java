package com.immersivesmithing.compat.jei;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.item.PolishingStoneItem;
import com.immersivesmithing.registry.ModItems;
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
 * Шлифовка: нешлифованная деталь → крупно, по ней туда-сюда ездит полировальный камень и сыплется пыль; стрелка
 * заполняется за время шлифовки → шлифованная деталь.
 */
public class PolishingCategory implements IRecipeCategory<PolishingCategory.Entry> {
    public static final RecipeType<Entry> TYPE = RecipeType.create(ImmersiveSmithing.MODID, "polishing", Entry.class);

    public record Entry(ItemStack rough, ItemStack polished) {}

    private static final int WIDTH = 162, HEIGHT = 64, SLOT_Y = 21, OUT_X = 140;
    private static final float CX = 80, CY = 29;
    private static final float PERIOD = 3.2F, DONE = 2.4F, RUB = 0.5F;

    private final IDrawable icon;
    private final IDrawable slot;
    private final IDrawableStatic arrow, arrowFilled;
    private final ItemStack stone = new ItemStack(ModItems.POLISHING_STONE.get());

    public PolishingCategory(IGuiHelper gui) {
        this.icon = gui.createDrawableItemStack(stone);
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
        return Component.translatable("jei.immersivesmithing.polishing");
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
        builder.addSlot(RecipeIngredientRole.INPUT, 3, SLOT_Y + 1).setBackground(slot, -1, -1).addItemStack(e.rough());
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X + 1, SLOT_Y + 1).setBackground(slot, -1, -1).addItemStack(e.polished());
    }

    @Override
    public void draw(Entry e, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        float t = JeiScene.cycle(PERIOD);
        boolean done = t >= DONE;
        JeiScene.arrow(g, arrow, arrowFilled, 23, SLOT_Y + 1, 0);
        JeiScene.arrow(g, arrow, arrowFilled, 111, SLOT_Y + 1, done ? 1 : t / DONE);

        // деталь крупно, по ней ездит камень
        JeiScene.icon(g, done ? e.polished() : e.rough(), CX, CY, 32, 0, 100);
        if (!done) {
            float x = CX + (float) Math.sin(t * Math.PI * 2 / RUB) * 9;
            JeiScene.icon(g, stone, x, CY - 4, 26, -12 + (float) Math.sin(t * Math.PI * 4) * 4, 200);
            var r = new java.util.Random((long) Math.floor(t * 20));
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            for (int i = 0; i < 4; i++) {
                int px = Math.round(x - 8 + r.nextFloat() * 16), py = Math.round(CY + 4 + r.nextFloat() * 6);
                g.fill(px, py, px + 1, py + 1, 0xCCE6E6EB);
            }
            g.pose().popPose();
        } else {
            JeiScene.icon(g, stone, CX + 20, CY - 9, 22, 20, 200);
            // блик на шлифованной детали
            int a = (int) (255 * (1 - (t - DONE) / (PERIOD - DONE)));
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            g.fill((int) CX + 6, (int) CY - 8, (int) CX + 7, (int) CY - 3, a << 24 | 0xFFFFFF);
            g.fill((int) CX + 4, (int) CY - 6, (int) CX + 9, (int) CY - 5, a << 24 | 0xFFFFFF);
            g.pose().popPose();
        }
        JeiScene.centered(g, Component.translatable("jei.immersivesmithing.seconds", PolishingStoneItem.POLISH_TICKS / 20),
                CX, 52, 80, JeiScene.TEXT);
    }

    @Override
    public void getTooltip(mezz.jei.api.gui.builder.ITooltipBuilder tooltip, Entry e, IRecipeSlotsView slots, double mouseX, double mouseY) {
        if (mouseX >= CX - 24 && mouseX < CX + 24 && mouseY >= 0 && mouseY < HEIGHT) {
            tooltip.add(Component.translatable("jei.immersivesmithing.polishing.how"));
        }
    }
}
