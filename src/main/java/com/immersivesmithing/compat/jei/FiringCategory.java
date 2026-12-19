package com.immersivesmithing.compat.jei;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.client.render.CrucibleVisuals;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Crucible;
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
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Обжиг сырого тигля в горне: сырой тигель (3D) на жару, под ним пляшет огонь → обожжённый тигель. Внизу — шкала
 * (с какой температуры обжигается), на чём греть и сколько держать.
 */
public class FiringCategory implements IRecipeCategory<FiringCategory.Entry> {
    public static final RecipeType<Entry> TYPE = RecipeType.create(ImmersiveSmithing.MODID, "crucible_firing", Entry.class);

    public record Entry(ItemStack raw, ItemStack fired) {
        static List<Entry> all() {
            return List.of(new Entry(new ItemStack(ModItems.RAW_CRUCIBLE.get()), new ItemStack(ModItems.CRUCIBLE.get())),
                    new Entry(new ItemStack(ModItems.RAW_QUARTZ_CRUCIBLE.get()), new ItemStack(ModItems.QUARTZ_CRUCIBLE.get())));
        }
    }

    private static final int WIDTH = 162, HEIGHT = 74, SLOT_Y = 17, OUT_X = 140;
    private static final float CX = 80, CY = 22, SIZE = 50, TURN = 225;
    private static final float PERIOD = 3.6F, DONE = 2.4F;

    private final IDrawable icon;
    private final IDrawable slot;
    private final IDrawableStatic arrow, arrowFilled;

    public FiringCategory(IGuiHelper gui) {
        this.icon = gui.createDrawableItemStack(new ItemStack(ModItems.SMITHING_FORGE.get()));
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
        return Component.translatable("jei.immersivesmithing.firing");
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
        builder.addSlot(RecipeIngredientRole.INPUT, 3, SLOT_Y + 1).setBackground(slot, -1, -1).addItemStack(e.raw());
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X + 1, SLOT_Y + 1).setBackground(slot, -1, -1).addItemStack(e.fired());
    }

    @Override
    public void draw(Entry e, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        float t = JeiScene.cycle(PERIOD);
        boolean done = t >= DONE;
        JeiScene.arrow(g, arrow, arrowFilled, 23, SLOT_Y + 1, 0);
        JeiScene.arrow(g, arrow, arrowFilled, 111, SLOT_Y + 1, done ? 1 : t / DONE);
        boolean quartz = e.fired().is(ModItems.QUARTZ_CRUCIBLE.get());

        JeiScene.begin(g, CX, CY, SIZE, TURN);
        int light = LightTexture.FULL_BRIGHT;
        if (done) CrucibleVisuals.render(g.pose(), g.bufferSource(), light, Crucible.Data.EMPTY, 20, quartz, true);
        else CrucibleVisuals.renderRaw(g.pose(), g.bufferSource(), light, e.raw());
        JeiScene.end(g);

        // огонь под тиглем, пока обжигается
        if (!done) {
            float[] base = JeiScene.project(CX, CY, SIZE, TURN, 8, 0, 8);
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            for (int i = 0; i < 10; i++) {
                float life = (t * 1.7F + i * 0.137F) % 1;
                var r = new java.util.Random(i * 977L + (long) ((t * 1.7F + i * 0.137F)));
                int x = Math.round(base[0] - 9 + r.nextFloat() * 18), y = Math.round(base[1] + 2 - life * 9);
                int a = (int) (230 * (1 - life));
                g.fill(x, y, x + 1, y + 1, a << 24 | (life < 0.4F ? 0xFFE070 : 0xFF7A20));
            }
            g.pose().popPose();
        }

        float temp = SmithingForgeBlockEntity.fireTemp(e.raw());
        JeiFuel.furnaceBar(g, 2, 46, temp);
        JeiScene.text(g, Component.translatable("jei.immersivesmithing.seconds", SmithingForgeBlockEntity.FIRE_TICKS / 20), 84, 49,
                WIDTH - 86, JeiScene.TEXT);
        // глиняный — в горне на угле; кварцевый проще в плавильной печи (в горне — только ифритовый уголь с мехами)
        JeiScene.text(g, quartz ? JeiFuel.furnace(temp) : JeiFuel.forge(temp), 2, 61, WIDTH - 4, JeiScene.TEXT);
    }
}
