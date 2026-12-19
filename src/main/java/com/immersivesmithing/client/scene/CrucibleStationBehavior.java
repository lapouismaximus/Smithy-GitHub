package com.immersivesmithing.client.scene;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.FluxJarBlock;
import com.immersivesmithing.block.entity.CrucibleBlockEntity;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.JarPowder;
import com.immersivesmithing.station.CrucibleStation;
import com.immersivesmithing.station.MortarStation;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Клиентская часть сцены тигля. Сверху — что в тигле и во что оно сплавится; внизу — порошки из инвентаря и банки
 * в радиусе 3 блоков (как у ступки). Порошок тянут в тигель или щёлкают по нему; банку тянут в тигель.
 */
public class CrucibleStationBehavior implements StationBehavior {
    private static final int ICON = 22, GAP = 4;

    @Nullable private static CrucibleStationBehavior active;

    private final StationView view;
    private final SlidePanel result = new SlidePanel();
    private int dragSlot = -1;
    @Nullable private BlockPos dragJar;
    private ItemStack dragStack = ItemStack.EMPTY;
    private double pressX, pressY;

    private final List<BlockPos> jars = new ArrayList<>();
    private int scanTimer;

    private final List<int[]> slots = new ArrayList<>();
    private final List<Object[]> jarSlots = new ArrayList<>();
    private int btnX0, btnY0, btnX1, btnY1, panelY0 = Integer.MAX_VALUE;
    private boolean btnEnabled;

    public CrucibleStationBehavior(StationView view) {
        this.view = view;
    }

    @Override
    public void onOpen(StationView view) {
        StationApproach.start(view.pos(), view.facing(), net.minecraft.world.phys.Vec3.ZERO); // к рабочей стороне
        active = this;
        dragSlot = -1;
        dragJar = null;
        scanTimer = 0;
    }

    @Override
    public void onClose(StationView view) {
        StationApproach.stop();
        if (active == this) active = null;
        dragSlot = -1;
        dragJar = null;
    }

    @Override
    public void tick(StationView view) {
        if (--scanTimer > 0) return;
        scanTimer = 10;
        jars.clear();
        BlockPos c = view.pos();
        int r = MortarStation.JAR_RADIUS;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (view.level().getBlockState(p).is(ModBlocks.FLUX_JAR.get())) jars.add(p.immutable());
        }
        jars.sort((a, b) -> Double.compare(a.distSqr(c), b.distSqr(c)));
    }

    /** Открыта ли сейчас сцена этого тигля (крышка открыта). */
    public static boolean isOpenAt(BlockPos pos) {
        CrucibleStationBehavior b = active;
        return b != null && b.view.isFocused() && b.view.pos().equals(pos);
    }

    @Nullable
    CrucibleBlockEntity crucible() {
        return view.level().getBlockEntity(view.pos()) instanceof CrucibleBlockEntity c ? c : null;
    }

    void render(GuiGraphics g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        LocalPlayer player = Minecraft.getInstance().player;
        CrucibleBlockEntity crucible = crucible();
        if (player == null || crucible == null) return;
        int w = g.guiWidth(), h = g.guiHeight();
        Crucible.Data d = crucible.getData();
        float temp = crucible.getTemperature();

        // ---- сверху: название, что внутри, во что сплавится ----
        boolean quartz = crucible.isQuartz();
        Component title = (quartz ? ModItems.QUARTZ_CRUCIBLE.get() : ModItems.CRUCIBLE.get()).getDescription();
        List<Component> lines = new ArrayList<>();
        // что получится и условия — на выезжающей панельке справа, как у ступки
        ItemStack outcome = ItemStack.EMPTY;
        List<Component> outcomeText = new ArrayList<>();
        if (d.isEmpty()) {
            lines.add(Component.translatable("screen.immersivesmithing.crucible.empty").withColor(0xFFB0B0B0));
        } else {
            if (!d.powders().isEmpty()) {
                MutableComponent c = Component.empty();
                boolean first = true;
                for (ItemStack s : d.powders()) {
                    if (!first) c.append(", ");
                    c.append(Component.translatable("screen.immersivesmithing.mortar.item", s.getHoverName(), s.getCount()));
                    first = false;
                }
                lines.add(c.withColor(0xFFFFE8B0));
                Crucible.Recipe recipe = Crucible.recipe(d, quartz);
                if (recipe != null) {
                    outcome = recipe.result(d);
                    String count = recipe == Crucible.Recipe.SCRAP // лом: слитки могут быть с половиной
                            ? Crucible.ingotsText(Crucible.scrapHalves(d)) : String.valueOf(outcome.getCount());
                    outcomeText.add(Component.translatable("screen.immersivesmithing.will_make"));
                    outcomeText.add(outcome.getHoverName().copy().append(" ×" + count));
                    outcomeText.add(Component.translatable("screen.immersivesmithing.crucible.conditions").withColor(0xFFFFE8B0));
                    String conds = Component.translatable("screen.immersivesmithing.crucible.cond."
                            + recipe.name().toLowerCase(java.util.Locale.ROOT)).getString();
                    for (String s : conds.split("\\|")) outcomeText.add(Component.literal("• " + s.trim()));
                    if (d.melt() > 0) lines.add(Component.translatable("screen.immersivesmithing.crucible.progress",
                            Math.round(d.progress() * 100)).withColor(0xFFFFE8B0));
                } else if (Crucible.needsQuartz(d, quartz)) {
                    lines.add(Component.translatable("screen.immersivesmithing.crucible.needs_quartz").withColor(0xFFFF9070));
                } else if (d.metal() <= 0 && !d.powders().stream().allMatch(st -> st.is(ModItems.BLAZE_COAL.get()))) {
                    lines.add(Component.translatable("screen.immersivesmithing.crucible.no_recipe").withColor(0xFFFF9070));
                }
            }
            if (d.metal() > 0) {
                lines.add(Component.translatable(Crucible.isLiquid(d, temp)
                                ? "screen.immersivesmithing.crucible.metal_liquid" : "screen.immersivesmithing.crucible.metal_solid",
                        d.alloy().ingot().getDescription(), Crucible.ingotsText(d.metal())).withColor(0xFFFFC080));
            }
        }
        result.render(g, outcome, outcomeText, 60);
        // температура — шкалой печи; риска — сколько нужно для плавки
        com.immersivesmithing.client.hud.HeatBar.Spec bar = null;
        if (temp > Heat.AMBIENT + 5 || !d.isEmpty()) {
            Crucible.Recipe r = Crucible.recipe(d, quartz);
            bar = com.immersivesmithing.client.hud.HeatBar.furnace(temp, r == null ? List.of()
                    : List.of(new com.immersivesmithing.client.hud.HeatBar.Mark(r.temperature(d), r.temperature(d),
                    com.immersivesmithing.client.hud.HeatBar.TARGET)));
        }
        int barH = bar == null ? 0 : com.immersivesmithing.client.hud.HeatBar.height() + 4;
        int panelW = font.width(title) + 64;
        for (Component c : lines) panelW = Math.max(panelW, font.width(c) + 40);
        if (bar != null) panelW = Math.max(panelW, com.immersivesmithing.client.hud.HeatBar.width(bar, font) + 40);
        int x0 = (w - panelW) / 2, y0 = 6, y1 = Math.max(y0 + 26, y0 + 18 + lines.size() * 10 + barH + 4);
        com.immersivesmithing.client.hud.SmithUi.panel(g, x0, y0, x0 + panelW, y1);
        g.drawCenteredString(font, title, w / 2, y0 + 7, 0xFFFFFFFF);
        int ly = y0 + 18;
        for (Component c : lines) {
            g.drawCenteredString(font, c, w / 2, ly, 0xFFFFFFFF);
            ly += 10;
        }
        if (bar != null) com.immersivesmithing.client.hud.HeatBar.draw(g, font, w / 2 - com.immersivesmithing.client.hud.HeatBar.width(bar, font) / 2, ly, bar);

        // кнопка «Высыпать» — вернуть порошки
        btnEnabled = !d.powders().isEmpty();
        Component label = Component.translatable("screen.immersivesmithing.crucible.take");
        int bw = font.width(label) + 48;
        btnX0 = (w - bw) / 2;
        btnY0 = y1 + 6;
        btnX1 = btnX0 + bw;
        btnY1 = btnY0 + 22;
        if (btnEnabled) {
            boolean hover = inside(mouseX, mouseY, btnX0, btnY0, btnX1, btnY1);
            com.immersivesmithing.client.hud.SmithUi.button(g, font, btnX0, btnY0, btnX1, btnY1, label,
                    com.immersivesmithing.client.hud.SmithUi.state(true, hover, false), 1.0F);
        }

        // ---- снизу: порошки из инвентаря и банки рядом ----
        slots.clear();
        jarSlots.clear();
        var inv = player.getInventory();
        List<Integer> usable = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (Crucible.isIngredient(inv.getItem(i))) usable.add(i);
        }
        int iy = h - ICON - 24;
        int n = usable.size() + jars.size();
        int sep = !usable.isEmpty() && !jars.isEmpty() ? 12 : 0;
        panelY0 = iy - 5;
        if (n > 0) {
            int total = n * ICON + (n - 1) * GAP + sep;
            int ix0 = (w - total) / 2;
            com.immersivesmithing.client.hud.SmithUi.panel(g, ix0 - 6, iy - 5, ix0 + total + 6, iy + ICON + 5);
            Component hovered = null;
            int x = ix0;
            for (int idx : usable) {
                ItemStack s = inv.getItem(idx);
                if (inside(mouseX, mouseY, x, iy, x + ICON, iy + ICON)) {
                    com.immersivesmithing.client.hud.SmithUi.slot(g, x - 2, iy - 2, x + ICON + 2, iy + ICON + 2, true);
                    hovered = s.getHoverName();
                }
                if (idx != dragSlot) {
                    g.renderItem(s, x + (ICON - 16) / 2, iy + (ICON - 16) / 2);
                    g.renderItemDecorations(font, s, x + (ICON - 16) / 2, iy + (ICON - 16) / 2);
                }
                slots.add(new int[]{x, iy, idx});
                x += ICON + GAP;
            }
            if (sep > 0) {
                g.fill(x + sep / 2 - GAP / 2 - 1, iy + 2, x + sep / 2 - GAP / 2, iy + ICON - 2, 0x60FFFFFF);
                x += sep;
            }
            for (BlockPos jp : jars) {
                BlockState js = view.level().getBlockState(jp);
                if (!js.is(ModBlocks.FLUX_JAR.get())) continue;
                if (inside(mouseX, mouseY, x, iy, x + ICON, iy + ICON)) {
                    com.immersivesmithing.client.hud.SmithUi.slot(g, x - 2, iy - 2, x + ICON + 2, iy + ICON + 2, true);
                    JarPowder p = FluxJarBlock.powder(js);
                    hovered = p == null
                            ? Component.translatable("screen.immersivesmithing.mortar.jar_empty", ModItems.FLUX_JAR.get().getDescription())
                            : Component.translatable("screen.immersivesmithing.mortar.jar", ModItems.FLUX_JAR.get().getDescription(),
                                    p.item().getDescription(), FluxJarBlock.fill(js), FluxJarBlock.MAX);
                }
                g.renderItem(FluxJarBlock.asItem(js), x + (ICON - 16) / 2, iy + (ICON - 16) / 2);
                int fill = FluxJarBlock.fill(js);
                if (fill > 0) {
                    String count = String.valueOf(fill);
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 200);
                    g.drawString(font, count, x + (ICON - 16) / 2 + 17 - font.width(count), iy + (ICON - 16) / 2 + 9,
                            0xFFFFFFFF, true);
                    g.pose().popPose();
                }
                jarSlots.add(new Object[]{new int[]{x, iy}, jp});
                x += ICON + GAP;
            }
            if (hovered != null && dragSlot < 0 && dragJar == null) {
                g.drawCenteredString(font, hovered, w / 2, iy + ICON + 8, 0xFFFFFFFF);
            }
        } else {
            g.drawCenteredString(font, Component.translatable("screen.immersivesmithing.crucible.no_powders"), w / 2,
                    iy + 6, 0xB0FFFFFF);
        }
        if (!dragStack.isEmpty() && (dragSlot >= 0 || dragJar != null)) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 500);
            g.renderItem(dragStack, mouseX - 8, mouseY - 8);
            g.pose().popPose();
        }
    }

    boolean mousePressed(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        pressX = mouseX;
        pressY = mouseY;
        if (btnEnabled && inside(mouseX, mouseY, btnX0, btnY0, btnX1, btnY1)) {
            view.sendAction(CrucibleStation.ACTION_TAKE, new CompoundTag());
            return true;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        for (int[] s : slots) {
            if (player != null && inside(mouseX, mouseY, s[0], s[1], s[0] + ICON, s[1] + ICON)) {
                dragSlot = s[2];
                dragStack = player.getInventory().getItem(s[2]).copy();
                return true;
            }
        }
        for (Object[] j : jarSlots) {
            int[] xy = (int[]) j[0];
            if (inside(mouseX, mouseY, xy[0], xy[1], xy[0] + ICON, xy[1] + ICON)) {
                dragJar = (BlockPos) j[1];
                JarPowder p = FluxJarBlock.powder(view.level().getBlockState(dragJar));
                dragStack = p == null ? ItemStack.EMPTY : new ItemStack(p.item());
                return true;
            }
        }
        return false;
    }

    boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        boolean click = Math.abs(mouseX - pressX) < 4 && Math.abs(mouseY - pressY) < 4;
        if (dragSlot >= 0) {
            int slot = dragSlot;
            dragSlot = -1;
            if (click || mouseY < panelY0) {
                CompoundTag tag = new CompoundTag();
                tag.putInt("inv", slot);
                view.sendAction(CrucibleStation.ACTION_PLACE, tag);
            }
            return true;
        }
        if (dragJar != null) {
            BlockPos jar = dragJar;
            dragJar = null;
            if ((click || mouseY < panelY0) && !dragStack.isEmpty()) {
                CompoundTag tag = new CompoundTag();
                tag.putLong("jar", jar.asLong());
                view.sendAction(CrucibleStation.ACTION_PLACE_JAR, tag);
            }
            dragStack = ItemStack.EMPTY;
            return true;
        }
        return false;
    }

    private static boolean inside(double mx, double my, int x0, int y0, int x1, int y1) {
        return mx >= x0 && mx < x1 && my >= y0 && my < y1;
    }

    @EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
    public static final class Hud {
        @Nullable
        private static CrucibleStationBehavior current() {
            CrucibleStationBehavior b = active;
            return b != null && DiegesisClient.isFocused() && b.view.isFocused() ? b : null;
        }

        @SubscribeEvent
        public static void onRender(ScreenEvent.Render.Post event) {
            CrucibleStationBehavior b = current();
            if (b != null) b.render(event.getGuiGraphics(), event.getMouseX(), event.getMouseY());
        }

        @SubscribeEvent
        public static void onPress(ScreenEvent.MouseButtonPressed.Pre event) {
            CrucibleStationBehavior b = current();
            if (b != null && b.mousePressed(event.getMouseX(), event.getMouseY(), event.getButton())) event.setCanceled(true);
        }

        @SubscribeEvent
        public static void onRelease(ScreenEvent.MouseButtonReleased.Pre event) {
            CrucibleStationBehavior b = current();
            if (b != null && b.mouseReleased(event.getMouseX(), event.getMouseY(), event.getButton())) event.setCanceled(true);
        }

        private Hud() {}
    }
}
