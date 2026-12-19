package com.immersivesmithing.compat.jei;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.client.render.CrucibleVisuals;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Alloy;
import com.immersivesmithing.smithing.Crucible;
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
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Тигель: порошки → тигель (3D) с ними на дне; плавятся, поднимается расплав цвета металла, по нему всплывают и
 * лопаются пузырьки → слитки. Ифритовый уголь — запекается: порошки на дне становятся углём. Под тиглем — шкала
 * нагрева (зелёная скобка — с какой температуры идёт), где и на чём греть, сколько секунд и нужен ли кварцевый тигель.
 */
public class CrucibleCategory implements IRecipeCategory<CrucibleCategory.Entry> {
    public static final RecipeType<Entry> TYPE = RecipeType.create(ImmersiveSmithing.MODID, "crucible", Entry.class);

    /** Что засыпать (по предмету и сколько), что выйдет, какой металл (null — не металл), с какой температуры. */
    public record Entry(List<Item> inputs, List<Integer> counts, ItemStack output, @Nullable Alloy alloy, float temperature,
                        int seconds, boolean quartz) {
        static List<Entry> all() {
            List<Entry> out = new ArrayList<>();
            out.add(metal(List.of(ModItems.IRON_ORE_DUST.get(), ModItems.COAL_DUST.get()), List.of(1, 1),
                    new ItemStack(Items.IRON_INGOT, Crucible.IRON_PER_DUST), Alloy.IRON));
            out.add(metal(List.of(ModItems.MITHRIL_ORE_DUST.get(), ModItems.COAL_DUST.get()), List.of(2, 2),
                    new ItemStack(ModItems.MITHRIL_INGOT.get(), 2), Alloy.MITHRIL));
            out.add(metal(List.of(ModItems.DIAMOND_DUST.get(), ModItems.MITHRIL_INGOT.get(), ModItems.PRISMARINE_DUST.get()),
                    List.of(1, 2, 1), new ItemStack(ModItems.ADAMANTIUM_INGOT.get(), 2), Alloy.ADAMANTIUM));
            // переплавка: два лома — слиток, четыре пыли — слиток
            for (Alloy a : List.of(Alloy.IRON, Alloy.MITHRIL, Alloy.ADAMANTIUM)) {
                // слитки — до двух за раз
                out.add(metal(List.of(a.ingot()), List.of(2), new ItemStack(a.ingot(), 2), a));
                out.add(metal(List.of(com.immersivesmithing.smithing.Scrap.of(a)), List.of(Crucible.SCRAP_PER_INGOT),
                        new ItemStack(a.ingot()), a));
                Item dust = com.immersivesmithing.smithing.Scrap.dust(a);
                if (dust != null) out.add(metal(List.of(dust), List.of(4), new ItemStack(a.ingot()), a));
            }
            out.add(new Entry(List.of(ModItems.COAL_DUST.get(), Items.BLAZE_POWDER), List.of(2, 2),
                    new ItemStack(ModItems.BLAZE_COAL.get(), 2), null, Crucible.BAKE_TEMP, Crucible.Recipe.BLAZE_COAL.seconds(), false));
            return out;
        }

        private static Entry metal(List<Item> in, List<Integer> n, ItemStack result, Alloy alloy) {
            return new Entry(in, n, result, alloy, alloy.meltTemp, Crucible.meltSeconds(alloy), alloy.needsQuartz());
        }
    }

    private static final int WIDTH = 164, HEIGHT = 82, OUT_X = 142, OUT_Y = 17;
    private static final float CX = 91, CY = 22, SIZE = 50, TURN = 225;
    /** Цикл: порошки, потом поднимается расплав (или запекается уголь), потом пузырится. */
    private static final float PERIOD = 4.8F, MELT_FROM = 1.2F, MELT_TO = 3.0F;

    private final IDrawable icon;
    private final IDrawable slot;
    private final IDrawableStatic arrow, arrowFilled;

    public CrucibleCategory(IGuiHelper gui) {
        this.icon = gui.createDrawableItemStack(new ItemStack(ModItems.CRUCIBLE.get()));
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
        return Component.translatable("jei.immersivesmithing.crucible");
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
        for (int i = 0; i < e.inputs().size(); i++) {
            int x = 2 + (i % 2) * 18, y = 8 + (i / 2) * 18;
            builder.addSlot(RecipeIngredientRole.INPUT, x + 1, y + 1).setBackground(slot, -1, -1)
                    .addItemStack(new ItemStack(e.inputs().get(i), e.counts().get(i)));
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X + 1, OUT_Y + 1).setBackground(slot, -1, -1).addItemStack(e.output());
    }

    @Override
    public void draw(Entry e, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        float t = JeiScene.cycle(PERIOD);
        float k = JeiScene.smooth((t - MELT_FROM) / (MELT_TO - MELT_FROM));
        JeiScene.arrow(g, arrow, arrowFilled, 40, OUT_Y + 1, 0);
        JeiScene.arrow(g, arrow, arrowFilled, 116, OUT_Y + 1, 0);

        List<ItemStack> powders = new ArrayList<>();
        if (e.alloy() == null) {
            // запекание: порошки на дне → ифритовый уголь
            if (t < (MELT_FROM + MELT_TO) / 2) {
                for (IRecipeSlotView v : slots.getSlotViews(RecipeIngredientRole.INPUT)) v.getDisplayedItemStack().ifPresent(powders::add);
            } else {
                powders.add(e.output().copy());
            }
        } else if (t < MELT_FROM + 0.15F) {
            for (IRecipeSlotView v : slots.getSlotViews(RecipeIngredientRole.INPUT)) v.getDisplayedItemStack().ifPresent(powders::add);
        }

        JeiScene.begin(g, CX, CY, SIZE, TURN);
        var pose = g.pose();
        int light = LightTexture.FULL_BRIGHT;
        CrucibleVisuals.render(pose, g.bufferSource(), light, new Crucible.Data(powders, 0, false, 0), Heat_AMBIENT, e.quartz(), false);
        if (e.alloy() != null && k > 0) {
            float hot = e.temperature() + 100;
            float[] tint = CrucibleVisuals.moltenTint(e.alloy(), hot);
            int glow = CrucibleVisuals.moltenLight(light, hot);
            int halves = e.output().getCount() * Crucible.HALVES;
            float top = CrucibleVisuals.FLOOR + 0.05F + halves * CrucibleVisuals.PER_INGOT / Crucible.HALVES * k;
            var vc = CrucibleVisuals.metalBuffer(g.bufferSource());
            CrucibleVisuals.box(pose, vc, CrucibleVisuals.sprite(CrucibleVisuals.MOLTEN), CrucibleVisuals.IN0, CrucibleVisuals.FLOOR,
                    CrucibleVisuals.IN0, CrucibleVisuals.IN1, top, CrucibleVisuals.IN1, tint, glow);
            if (k > 0.3F) {
                CrucibleVisuals.bubbles(pose, vc, CrucibleVisuals.IN0, CrucibleVisuals.IN0, CrucibleVisuals.IN1, CrucibleVisuals.IN1,
                        top, CrucibleVisuals.TOP + 2, tint, glow, e.alloy().ordinal());
            }
        }
        JeiScene.end(g);

        // нагрев: шкала печи, сколько держать, где и на чём, какой тигель
        JeiFuel.furnaceBar(g, 2, 46, e.temperature());
        JeiScene.text(g, Component.translatable("jei.immersivesmithing.seconds", e.seconds()), 84, 49, WIDTH - 86, JeiScene.TEXT);
        Component place = e.alloy() == null ? JeiFuel.forge(e.temperature()) : JeiFuel.furnace(e.temperature());
        JeiScene.text(g, place, 2, 61, WIDTH - 4, JeiScene.TEXT);
        if (e.quartz()) {
            JeiScene.text(g, Component.translatable("jei.immersivesmithing.crucible.quartz"), 2, 72, WIDTH - 4, JeiScene.TEXT_DIM);
        }
    }

    private static final float Heat_AMBIENT = com.immersivesmithing.smithing.Heat.AMBIENT;
}
