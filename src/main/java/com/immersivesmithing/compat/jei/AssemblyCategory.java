package com.immersivesmithing.compat.jei;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.AssemblyTableBlockEntity;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Padding;
import com.immersivesmithing.smithing.ToolParts;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Верстак сборки: детали по местам стола (крестом — основа сверху, по бокам — пластины / клин, гарда, навершие,
 * посередине — держак, рукоять, флюс) слетаются к середине, и появляется вещь. Инструменты и мечи, держаки и
 * рукояти, подкладки, броня, сварка пластин.
 */
public class AssemblyCategory implements IRecipeCategory<AssemblyCategory.Entry> {
    public static final RecipeType<Entry> TYPE = RecipeType.create(ImmersiveSmithing.MODID, "assembly", Entry.class);

    /** Места стола: 0 — основа (сверху), 1 — слева, 2 — посередине, 3 — справа; пустой список — место пустое. */
    public record Entry(List<List<ItemStack>> zones, ItemStack output, @Nullable String note) {}

    private static final int WIDTH = 162, HEIGHT = 70, OUT_X = 132, OUT_Y = 22;
    private static final int[][] ZONE_XY = {{21, 3}, {2, 22}, {21, 22}, {40, 22}};
    private static final float PERIOD = 3.0F, FLY = 1.2F;

    private final IDrawable icon;
    private final IDrawable slot;
    private final IDrawableStatic arrow, arrowFilled;

    public AssemblyCategory(IGuiHelper gui) {
        this.icon = gui.createDrawableItemStack(new ItemStack(ModItems.ASSEMBLY_TABLE.get()));
        this.slot = gui.getSlotDrawable();
        this.arrow = gui.getRecipeArrow();
        this.arrowFilled = gui.getRecipeArrowFilled();
    }

    // ---------- рецепты ----------

    static List<Entry> all() {
        List<Entry> out = new ArrayList<>();
        tools(out);
        handles(out);
        padding(out);
        plates(out);
        armor(out);
        return out;
    }

    private static List<ItemStack> one(Item item) {
        return List.of(new ItemStack(item));
    }

    private static List<ItemStack> ofRole(ToolParts.Role role) {
        List<ItemStack> out = new ArrayList<>();
        for (var d : ModItems.TOOL_PARTS) {
            ItemStack s = new ItemStack(d.get());
            if (ToolParts.role(s) == role) out.add(s);
        }
        return out;
    }

    /** Наконечник + клин + держак → инструмент; клинок + гарда + рукоять + навершие → меч. */
    private static void tools(List<Entry> out) {
        List<ItemStack> wedges = ofRole(ToolParts.Role.WEDGE), guards = ofRole(ToolParts.Role.GUARD),
                pommels = ofRole(ToolParts.Role.POMMEL);
        for (var d : ModItems.TOOL_PARTS) {
            ItemStack head = new ItemStack(d.get());
            Item tool = AssemblyTableBlockEntity.toolFor(head);
            if (tool == null) continue;
            if (ToolParts.isBlade(head)) {
                out.add(new Entry(List.of(List.of(head), guards, one(ModItems.SWORD_GRIP.get()), pommels), new ItemStack(tool), null));
            } else {
                out.add(new Entry(List.of(List.of(head), wedges, one(ModItems.TOOL_HANDLE.get()), List.of()), new ItemStack(tool), null));
            }
        }
    }

    private static final Item[] RODS = {Items.STICK, Items.BONE, Items.BLAZE_ROD, Items.BREEZE_ROD, Items.PRISMARINE_SHARD};
    private static final Item[] WRAPS = {Items.LEATHER, Items.STRING, Items.RABBIT_HIDE, Items.PHANTOM_MEMBRANE,
            Items.DRIED_KELP, Items.ARMADILLO_SCUTE};

    private static List<ItemStack> list(Item... items) {
        List<ItemStack> out = new ArrayList<>();
        for (Item i : items) out.add(new ItemStack(i));
        return out;
    }

    /** Два одинаковых стержня → держак (с обмоткой — обмотанный); стержень + обмотка → рукоять; деревянный + масло. */
    private static void handles(List<Entry> out) {
        List<ItemStack> rods = list(RODS), wraps = list(WRAPS);
        ItemStack handle = new ItemStack(ModItems.TOOL_HANDLE.get());
        out.add(new Entry(List.of(List.of(), rods, List.of(), rods), handle, "jei.immersivesmithing.assembly.same_rods"));
        out.add(new Entry(List.of(List.of(), rods, wraps, rods), handle, "jei.immersivesmithing.assembly.same_rods"));
        out.add(new Entry(List.of(List.of(), rods, wraps, List.of()), new ItemStack(ModItems.SWORD_GRIP.get()), null));
        out.add(new Entry(List.of(List.of(), one(Items.STICK), one(ModItems.OIL_BUCKET.get()), one(Items.STICK)), handle,
                "jei.immersivesmithing.assembly.oiled"));
    }

    /** Выкройка + материал (сколько нужно на часть) → подкладка. */
    private static void padding(List<Entry> out) {
        for (int piece = 0; piece < ModItems.PADDING_PATTERNS.size(); piece++) {
            for (Padding p : Padding.values()) {
                out.add(new Entry(List.of(one(ModItems.PADDING_PATTERNS.get(piece).get()), List.of(),
                        List.of(new ItemStack(p.material(), Padding.PATTERN_COST[piece])), List.of()),
                        new ItemStack(ModItems.PADDINGS.get(p.ordinal()).get(piece).get()), "jei.immersivesmithing.assembly.pattern_stays"));
            }
        }
    }

    /** Две пластины + флюс → непрокованная усиленная; две усиленные + модификатор → непрокованная композитная. */
    private static void plates(List<Entry> out) {
        for (int m = 0; m < 3; m++) {
            List<ItemStack> plate = one(ModItems.armorPart(m, ModItems.PLATE)), reinf = one(ModItems.armorPart(m, ModItems.REINFORCED));
            out.add(new Entry(List.of(List.of(), plate, one(ToolParts.packetFlux(m)), plate),
                    new ItemStack(ModItems.unforged(m, ModItems.REINFORCED)), "jei.immersivesmithing.assembly.unforged"));
            out.add(new Entry(List.of(List.of(), reinf, one(ToolParts.compositeModifier(m)), reinf),
                    new ItemStack(ModItems.unforged(m, ModItems.COMPOSITE)), "jei.immersivesmithing.assembly.unforged"));
        }
    }

    /** Подкладка + две пластины → лёгкая; лёгкая + две усиленные → средняя; средняя + две композитные → тяжёлая. */
    private static void armor(List<Entry> out) {
        for (int m = 0; m < 3; m++) {
            for (int piece = 0; piece < 4; piece++) {
                List<ItemStack> pads = new ArrayList<>();
                for (Padding p : Padding.values()) pads.add(new ItemStack(ModItems.PADDINGS.get(p.ordinal()).get(piece).get()));
                for (int tier = 0; tier < 3; tier++) {
                    List<ItemStack> base = tier == 0 ? pads : one(ModItems.armor(m, tier - 1, piece));
                    List<ItemStack> plate = one(ModItems.armorPart(m, tier));
                    out.add(new Entry(List.of(base, plate, List.of(), plate), new ItemStack(ModItems.armor(m, tier, piece)), null));
                }
            }
        }
    }

    // ---------- окно ----------

    @Override
    public RecipeType<Entry> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.immersivesmithing.assembly");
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
        for (int z = 0; z < 4; z++) {
            var s = builder.addSlot(RecipeIngredientRole.INPUT, ZONE_XY[z][0] + 1, ZONE_XY[z][1] + 1).setBackground(slot, -1, -1);
            if (!e.zones().get(z).isEmpty()) s.addItemStacks(e.zones().get(z));
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, OUT_X + 1, OUT_Y + 1).setBackground(slot, -1, -1).addItemStack(e.output());
    }

    @Override
    public void draw(Entry e, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
        float t = JeiScene.cycle(PERIOD);
        float k = Math.min(1, t / FLY);
        JeiScene.arrow(g, arrow, arrowFilled, 72, OUT_Y + 1, k);
        // детали слетаются со своих мест к результату и тают; результат вспыхивает
        if (t < FLY) {
            float f = JeiScene.smooth(k);
            List<IRecipeSlotView> in = slots.getSlotViews(RecipeIngredientRole.INPUT);
            for (int z = 0; z < in.size() && z < 4; z++) {
                ItemStack s = in.get(z).getDisplayedItemStack().orElse(ItemStack.EMPTY);
                if (s.isEmpty()) continue;
                float x0 = ZONE_XY[z][0] + 9, y0 = ZONE_XY[z][1] + 9, x1 = OUT_X + 9, y1 = OUT_Y + 9;
                float x = x0 + (x1 - x0) * f, y = y0 + (y1 - y0) * f - (float) Math.sin(f * Math.PI) * 10;
                JeiScene.icon(g, s, x, y, 16 * (1 - 0.5F * f), 0, 300);
            }
        }
        float flash = (t - FLY) / 0.4F;
        if (flash >= 0 && flash <= 1) {
            int a = (int) (200 * (1 - flash));
            int r = 2 + Math.round(6 * flash);
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            g.fill(OUT_X + 9 - r, OUT_Y + 9 - r, OUT_X + 9 + r, OUT_Y + 9 + r, a << 24 | 0xFFF4C0);
            g.pose().popPose();
        }
        if (e.note() != null) JeiScene.centered(g, Component.translatable(e.note()), WIDTH / 2.0F, 50, WIDTH - 4, JeiScene.TEXT_DIM);
    }
}
