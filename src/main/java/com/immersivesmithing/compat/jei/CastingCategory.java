package com.immersivesmithing.compat.jei;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.CastingStandBlockEntity;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Alloy;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.MoldSand;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.drawable.IDrawableStatic;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Отливка: песок в форму, отпечаток (вдавить в песок слиток или заготовку), расплав в тигле → литейная подставка (3D,
 * тем же рендером, что в мире): тигель наклоняется, струя льётся в отпечаток, металл застывает волной → отливка.
 */
public class CastingCategory implements IRecipeCategory<CastingCategory.Entry> {
    public static final RecipeType<Entry> TYPE = RecipeType.create(ImmersiveSmithing.MODID, "casting", Entry.class);

    public record Entry(Alloy alloy, Alloy.Casting kind) {
        static List<Entry> all() {
            List<Entry> out = new ArrayList<>();
            for (Alloy a : List.of(Alloy.IRON, Alloy.MITHRIL, Alloy.ADAMANTIUM)) {
                for (Alloy.Casting k : Alloy.Casting.values()) out.add(new Entry(a, k));
            }
            return out;
        }

        ItemStack result() {
            return new ItemStack(alloy.cast(kind));
        }
    }

    private static final int WIDTH = 164, HEIGHT = 80, OUT_X = 142, OUT_Y = 23;
    private static final float CX = 82, CY = 34, SIZE = 40, TURN = 45; // песочной формой к зрителю, тигель — за ней
    /** Цикл в тиках: пауза, разливка, ожидание застывания и волна, готовая отливка лежит. */
    private static final int LEAD = 20, CYCLE = 170;
    /** Металл в форме — чуть выше застывания: волна идёт через секунду после заливки. */
    private static final float MOLD_OVER = 30;

    private final IDrawable icon;
    private final IDrawable slot;
    private final IDrawableStatic arrow, arrowFilled;
    @Nullable private CastingStandBlockEntity stand;

    public CastingCategory(IGuiHelper gui) {
        this.icon = gui.createDrawableItemStack(new ItemStack(ModItems.CASTING_STAND.get()));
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
        return Component.translatable("jei.immersivesmithing.casting");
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

    private static List<ItemStack> sands(Alloy alloy) {
        List<ItemStack> out = new ArrayList<>();
        for (MoldSand s : MoldSand.values()) if (s.accepts(alloy)) out.add(new ItemStack(s.item()));
        return out;
    }

    /** Чем вдавить отпечаток: слиток — любым слитком, заготовку — деревянной формой той же заготовки. */
    private static List<ItemStack> imprints(Alloy.Casting kind) {
        List<ItemStack> out = new ArrayList<>();
        switch (kind) {
            case SMALL_BLANK -> out.add(new ItemStack(com.immersivesmithing.registry.ModItems.SMALL_BLANK_FORM.get()));
            case BLANK -> out.add(new ItemStack(com.immersivesmithing.registry.ModItems.BLANK_FORM.get()));
            case LARGE_BLANK -> out.add(new ItemStack(com.immersivesmithing.registry.ModItems.LARGE_BLANK_FORM.get()));
            case INGOT -> {
                for (Alloy a : List.of(Alloy.IRON, Alloy.MITHRIL, Alloy.ADAMANTIUM)) out.add(new ItemStack(a.cast(kind)));
            }
        }
        return out;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Entry e, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.INPUT, 3, 3).setBackground(slot, -1, -1).addItemStacks(sands(e.alloy()));
        builder.addSlot(RecipeIngredientRole.INPUT, 3, 23).setBackground(slot, -1, -1).addItemStacks(imprints(e.kind()));
        // расплав: слитками (половина слитка — маленькая заготовка)
        builder.addSlot(RecipeIngredientRole.INPUT, 3, 43).setBackground(slot, -1, -1)
                .addItemStack(new ItemStack(e.alloy().ingot(), Math.max(1, e.kind().halves / Crucible.HALVES)));
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X + 1, OUT_Y + 1).setBackground(slot, -1, -1).addItemStack(e.result());
    }

    @Override
    public void draw(Entry e, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        JeiScene.arrow(g, arrow, arrowFilled, 23, OUT_Y + 1, 0);
        JeiScene.arrow(g, arrow, arrowFilled, 116, OUT_Y + 1, 0);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        var state = ModBlocks.CASTING_STAND.get().defaultBlockState();
        if (stand == null) stand = new CastingStandBlockEntity(BlockPos.ZERO, state);
        if (stand.getLevel() != mc.level) stand.setLevel(mc.level);
        long now = mc.level.getGameTime();
        long start = now - Math.floorMod(now, CYCLE) + LEAD;
        Alloy alloy = e.alloy();
        float hot = alloy.meltTemp + 100;
        // в тигле после разливки остаётся слиток — тигель с крышкой, металл жидкий
        ItemStack crucible = new ItemStack(alloy.needsQuartz() ? ModItems.QUARTZ_CRUCIBLE.get() : ModItems.CRUCIBLE.get());
        Crucible.with(crucible, new Crucible.Data(List.of(), Crucible.HALVES, true, 0, alloy));
        crucible = Heat.apply(crucible, hot, now);
        MoldSand sand = alloy.soulSandOnly ? MoldSand.SOUL_SAND : MoldSand.SAND;
        Item imprint = alloy.cast(e.kind());
        stand.preview(sand, imprint, crucible, start, alloy.solidBelow + MOLD_OVER, alloy);
        stand.fxTick = now; // без искр в мир с фронта застывания

        float partial = mc.getTimer().getGameTimeDeltaPartialTick(true);
        JeiScene.begin(g, CX, CY, SIZE, TURN);
        JeiScene.block(g, state);
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(stand);
        if (renderer != null) {
            var pose = g.pose();
            pose.pushPose();
            pose.scale(16, 16, 16);
            renderer.render(stand, partial, pose, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        JeiScene.end(g);

        // сколько металла и в какой песок
        Component metal = Component.translatable("jei.immersivesmithing.casting.metal", Crucible.ingotsText(e.kind().halves));
        JeiScene.text(g, metal, 24, 62, WIDTH - 26, JeiScene.TEXT);
        if (alloy.soulSandOnly) {
            JeiScene.text(g, Component.translatable("jei.immersivesmithing.casting.soul_sand"), 24, 71, WIDTH - 26, JeiScene.TEXT_DIM);
        }
    }

    @Override
    public void getTooltip(mezz.jei.api.gui.builder.ITooltipBuilder tooltip, Entry e, IRecipeSlotsView slots, double mouseX, double mouseY) {
        if (mouseX >= CX - 24 && mouseX < CX + 24 && mouseY >= 0 && mouseY < 58) {
            tooltip.add(Component.translatable("jei.immersivesmithing.casting.how"));
        }
    }
}
