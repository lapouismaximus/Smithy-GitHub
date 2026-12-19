package com.immersivesmithing.compat.jei;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.QuenchTubBlock;
import com.immersivesmithing.client.render.VesselRenderer;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Tempering;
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
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Закалочные жидкости: полный чан воды + добавка → добавка падает в чан (3D), с плеском, и новая жидкость расходится
 * от середины, меняя цвет воды → ведро этой жидкости (вычерпать пустым ведром).
 */
public class QuenchCategory implements IRecipeCategory<Tempering.Medium> {
    public static final RecipeType<Tempering.Medium> TYPE =
            RecipeType.create(ImmersiveSmithing.MODID, "quench_liquid", Tempering.Medium.class);

    /** Все жидкости, что готовятся в чане (вода и масло наливаются вёдрами). */
    static List<Tempering.Medium> all() {
        List<Tempering.Medium> out = new ArrayList<>();
        for (Tempering.Medium m : Tempering.Medium.values()) {
            if (m.additive != null && !Ingredient.of(m.additive).isEmpty()) out.add(m);
        }
        return out;
    }

    private static final int WIDTH = 162, HEIGHT = 68, OUT_X = 140, OUT_Y = 21;
    private static final float CX = 80, CY = 27, SIZE = 50, TURN = 225;
    /** Цикл: добавка падает, плеск, жидкость расходится, держится. */
    private static final float PERIOD = 4.0F, FALL = 0.8F, MIX = 1.6F;

    private final IDrawable icon;
    private final IDrawable slot;
    private final IDrawableStatic arrow, arrowFilled;

    public QuenchCategory(IGuiHelper gui) {
        this.icon = gui.createDrawableItemStack(new ItemStack(ModItems.QUENCH_TUB.get()));
        this.slot = gui.getSlotDrawable();
        this.arrow = gui.getRecipeArrow();
        this.arrowFilled = gui.getRecipeArrowFilled();
    }

    @Override
    public RecipeType<Tempering.Medium> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.immersivesmithing.quench_liquid");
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
    public void setRecipe(IRecipeLayoutBuilder builder, Tempering.Medium m, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, 3, OUT_Y - 8).setBackground(slot, -1, -1).addItemStack(new ItemStack(Items.WATER_BUCKET));
        builder.addSlot(RecipeIngredientRole.INPUT, 3, OUT_Y + 10).setBackground(slot, -1, -1).addIngredients(Ingredient.of(m.additive));
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X + 1, OUT_Y + 1).setBackground(slot, -1, -1).addItemStack(ModItems.quenchBucket(m));
    }

    @Override
    public void draw(Tempering.Medium m, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        float t = JeiScene.cycle(PERIOD);
        JeiScene.arrow(g, arrow, arrowFilled, 23, OUT_Y + 1, 0);
        JeiScene.arrow(g, arrow, arrowFilled, 111, OUT_Y + 1, 0);
        List<IRecipeSlotView> in = slots.getSlotViews(RecipeIngredientRole.INPUT);
        ItemStack additive = in.size() > 1 ? in.get(1).getDisplayedItemStack().orElse(ItemStack.EMPTY) : ItemStack.EMPTY;

        var state = ModBlocks.QUENCH_TUB.get().defaultBlockState();
        boolean alongX = QuenchTubBlock.alongX(state);
        float surface = (float) QuenchTubBlock.SURFACE_Y;
        JeiScene.begin(g, CX, CY, SIZE, TURN);
        JeiScene.block(g, state);
        // добавка падает в середину чана
        if (t < FALL && !additive.isEmpty()) {
            float y = 16 + (surface * 16 - 16) * (t / FALL) * (t / FALL);
            JeiScene.flatItem(g, additive, 8, y, 8, 7, t * 200);
        }
        var pose = g.pose();
        pose.pushPose();
        pose.scale(16, 16, 16);
        var vc = g.bufferSource().getBuffer(Sheets.translucentCullBlockSheet());
        int light = LightTexture.FULL_BRIGHT;
        if (t < FALL) {
            VesselRenderer.surface(vc, pose, Tempering.Medium.WATER, surface, alongX, 1, 1, light);
        } else {
            float mix = Math.min(1, (t - FALL) / MIX);
            VesselRenderer.surface(vc, pose, Tempering.Medium.WATER, surface, alongX, 1, 1, light);
            float grow = mix < 0.6F ? mix / 0.6F : 1;
            grow = 1 - (1 - grow) * (1 - grow);
            float alpha = mix < 0.6F ? 0.85F : 0.85F + 0.15F * (mix - 0.6F) / 0.4F;
            VesselRenderer.surface(vc, pose, m, surface + 0.0015F, alongX, Math.max(0.08F, grow), alpha, light);
        }
        pose.popPose();
        JeiScene.end(g);

        // плеск — капли цвета новой жидкости
        float[] at = JeiScene.project(CX, CY, SIZE, TURN, 8, surface * 16, 8);
        float age = (t - FALL) / 0.5F;
        if (age >= 0 && age <= 1) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            var r = new java.util.Random(7);
            int a = (int) (255 * (1 - age));
            for (int i = 0; i < 8; i++) {
                double ang = Math.PI * (1.1 + 0.8 * r.nextDouble());
                float sp = 6 + r.nextFloat() * 6;
                int x = Math.round(at[0] + (float) Math.cos(ang) * sp * age);
                int y = Math.round(at[1] + (float) Math.sin(ang) * sp * age + 10 * age * age);
                g.fill(x, y, x + 1, y + 1, a << 24 | (i % 2 == 0 ? m.color : 0xA8C8F0));
            }
            g.pose().popPose();
        }

        // какая жидкость; благородная — только для мифрила и адамантия
        Component name = Component.translatable(m.translationKey());
        JeiScene.centered(g, name, CX, 50, WIDTH - 40, 0xFF000000 | darken(m.color));
        if (m.nobleOnly) {
            JeiScene.centered(g, Component.translatable("jei.immersivesmithing.quench_liquid.noble"), CX, 60, WIDTH - 4, JeiScene.TEXT_DIM);
        }
    }

    /** Светлые цвета жидкостей на сером фоне окна не читаются — темнее до читаемого. */
    private static int darken(int rgb) {
        int r = rgb >> 16 & 255, gg = rgb >> 8 & 255, b = rgb & 255;
        float lum = (0.3F * r + 0.59F * gg + 0.11F * b) / 255;
        if (lum < 0.45F) return rgb == 0x1A1A2A ? 0x2A2A44 : rgb;
        float k = 0.45F / lum;
        return (int) (r * k) << 16 | (int) (gg * k) << 8 | (int) (b * k);
    }

    @Override
    public void getTooltip(mezz.jei.api.gui.builder.ITooltipBuilder tooltip, Tempering.Medium m, IRecipeSlotsView slots, double mouseX, double mouseY) {
        if (mouseX >= CX - 26 && mouseX < CX + 26 && mouseY >= 0 && mouseY < 48) {
            tooltip.add(Component.translatable("jei.immersivesmithing.quench_liquid.how"));
        }
    }
}
