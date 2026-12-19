package com.immersivesmithing.client.scene;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.FluxJarBlock;
import com.immersivesmithing.block.entity.MortarBlockEntity;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.JarPowder;
import com.immersivesmithing.recipe.MortarRecipes;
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
 * Клиентская часть сцены ступки. Внизу — панель: ингредиенты из инвентаря и банки в радиусе 3 блоков.
 * Ингредиент тянут мышью в ступку (или просто щёлкают по нему); банку тянут в ступку — взять из неё один порошок,
 * щелчок по банке — ссыпать в неё натолчённое. Пестик: зажать ЛКМ над сценой и водить мышью вверх-вниз —
 * каждый удар о дно после подъёма засчитывается, {@link MortarRecipes#STROKES} ударов — всё перетолчено.
 */
public class MortarStationBehavior implements StationBehavior {
    private static final int ICON = 22, GAP = 4;
    /** Сколько пикселей интерфейса мышью — полный ход пестика. */
    private static final float TRAVEL = 70.0F;
    /** Подъём, после которого удар о дно засчитывается, и что считается дном. */
    private static final float ARM = 0.6F, BOTTOM = 0.03F;

    @Nullable private static MortarStationBehavior active;

    private final StationView view;
    /** Что тянем: слот инвентаря или банку (−1 / null — ничего). */
    private int dragSlot = -1;
    @Nullable private BlockPos dragJar;
    private ItemStack dragStack = ItemStack.EMPTY;
    private double pressX, pressY;

    /** Пестик: держат ли его, откуда взяли и где он сейчас (0 — дно, 1 — верх хода). */
    private boolean grabbed, armed;
    private double grabY;
    private float grabLift, lift;
    private long lastFrame;

    /** Банки рядом (обновляются раз в полсекунды). */
    private final List<BlockPos> jars = new ArrayList<>();
    private int scanTimer;

    // хитбоксы последнего кадра
    private final List<int[]> slots = new ArrayList<>(); // {x, y, invIndex}
    private final List<Object[]> jarSlots = new ArrayList<>(); // {int[]{x, y}, BlockPos}
    private int btnX0, btnY0, btnX1, btnY1, panelY0 = Integer.MAX_VALUE;
    private boolean btnEnabled, distEnabled;
    private int distX0, distX1;

    /** Выезжающая панелька «что получится». */
    private final SlidePanel result = new SlidePanel();

    public MortarStationBehavior(StationView view) {
        this.view = view;
    }

    @Override
    public void onOpen(StationView view) {
        StationApproach.start(view.pos(), view.facing(), net.minecraft.world.phys.Vec3.ZERO); // к рабочей стороне
        active = this;
        dragSlot = -1;
        dragJar = null;
        grabbed = false;
        lift = 0;
        scanTimer = 0;
        lastFrame = System.nanoTime();
    }

    @Override
    public void onClose(StationView view) {
        StationApproach.stop();
        if (active == this) active = null;
        com.immersivesmithing.client.StationPose.sendNone(view.pos());
        dragSlot = -1;
        dragJar = null;
        grabbed = false;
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
        // ближние — первыми
        jars.sort((a, b) -> Double.compare(a.distSqr(c), b.distSqr(c)));
    }

    @Nullable
    MortarBlockEntity mortar() {
        return view.level().getBlockEntity(view.pos()) instanceof MortarBlockEntity m ? m : null;
    }

    /** Для рендерера ступки: открыта ли у неё сцена (тогда пестик стоит прямо и ходит за мышью). */
    @Nullable
    public static MortarStationBehavior activeAt(BlockPos pos) {
        MortarStationBehavior b = active;
        return b != null && b.view.isFocused() && b.view.pos().equals(pos) ? b : null;
    }

    /** Подъём пестика 0..1 (обновляется каждый кадр в {@link #render}). */
    public float pestleLift() {
        return lift;
    }

    // ---------- HUD ----------

    void render(GuiGraphics g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        LocalPlayer player = Minecraft.getInstance().player;
        MortarBlockEntity mortar = mortar();
        if (player == null || mortar == null) return;
        int w = g.guiWidth(), h = g.guiHeight();
        updatePestle(mouseY, mortar);

        // ---- сверху: название и сколько натолчено (что получится — на выезжающей панельке справа) ----
        Component title = ModItems.MORTAR.get().getDescription();
        List<Component> lines = new ArrayList<>();
        boolean grindable = mortar.isGrindable();
        if (grindable) {
            lines.add(Component.translatable("screen.immersivesmithing.mortar.progress", mortar.getStrokes(),
                    MortarRecipes.STROKES).withColor(0xFFFFFFFF));
        }
        ItemStack outcome = ItemStack.EMPTY;
        if (grindable) {
            outcome = MortarRecipes.isOilBatch(mortar.getContents()) ? new ItemStack(ModItems.OIL_BUCKET.get())
                    : MortarRecipes.result(mortar.getContents());
            if (outcome == null) outcome = ItemStack.EMPTY;
        }
        result.render(g, outcome, outcome.isEmpty() ? List.of() : List.of(
                Component.translatable("screen.immersivesmithing.will_make"),
                outcome.getHoverName().copy().append(outcome.getCount() > 1 ? " ×" + outcome.getCount() : "")), 60);
        int panelW = font.width(title) + 64;
        for (Component c : lines) panelW = Math.max(panelW, font.width(c) + 40);
        int barH = grindable ? 8 : 0;
        int x0 = (w - panelW) / 2, y0 = 6, y1 = Math.max(y0 + 26, y0 + 18 + lines.size() * 10 + 4 + barH);
        com.immersivesmithing.client.hud.SmithUi.panel(g, x0, y0, x0 + panelW, y1);
        g.drawCenteredString(font, title, w / 2, y0 + 7, 0xFFFFFFFF);
        int ly = y0 + 18;
        for (Component c : lines) {
            g.drawCenteredString(font, c, w / 2, ly, 0xFFFFFFFF);
            ly += 10;
        }
        if (grindable) {
            int bw = panelW - 24, bx = x0 + 12, by = ly + 1;
            com.immersivesmithing.client.hud.SmithUi.bar(g, bx, by - 1, bx + bw, by + 5, mortar.getStrokes() / (float) MortarRecipes.STROKES);
        }

        // кнопка «Забрать» — когда в ступке что-то есть; рядом «Разложить по банкам» — если натолчённое войдёт
        // в банку рядом (с тем же порошком или пустую)
        btnEnabled = !mortar.isEmpty();
        JarPowder pour = MortarStation.pourable(mortar);
        distEnabled = btnEnabled && pour != null && MortarStation.hasJarFor(view.level(), view.pos(), pour);
        Component label = Component.translatable("screen.immersivesmithing.mortar.take");
        Component distLabel = Component.translatable("screen.immersivesmithing.mortar.distribute");
        int bw = font.width(label) + 48, dw = font.width(distLabel) + 48;
        int both = distEnabled ? bw + 6 + dw : bw;
        btnX0 = (w - both) / 2;
        btnY0 = y1 + 6;
        btnX1 = btnX0 + bw;
        btnY1 = btnY0 + 22;
        distX0 = btnX1 + 6;
        distX1 = distX0 + dw;
        if (btnEnabled) {
            boolean hover = inside(mouseX, mouseY, btnX0, btnY0, btnX1, btnY1) && !grabbed;
            com.immersivesmithing.client.hud.SmithUi.button(g, font, btnX0, btnY0, btnX1, btnY1, label,
                    com.immersivesmithing.client.hud.SmithUi.state(true, hover, false), 1.0F);
        }
        if (distEnabled) {
            boolean hover = inside(mouseX, mouseY, distX0, btnY0, distX1, btnY1) && !grabbed;
            com.immersivesmithing.client.hud.SmithUi.button(g, font, distX0, btnY0, distX1, btnY1, distLabel,
                    com.immersivesmithing.client.hud.SmithUi.state(true, hover, false), 1.0F);
        }

        // ---- снизу: ингредиенты из инвентаря и банки рядом ----
        slots.clear();
        jarSlots.clear();
        var inv = player.getInventory();
        List<Integer> usable = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (MortarRecipes.isIngredient(inv.getItem(i))) usable.add(i);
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
                boolean over = inside(mouseX, mouseY, x, iy, x + ICON, iy + ICON);
                if (over) {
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
                ItemStack icon = FluxJarBlock.asItem(js);
                boolean over = inside(mouseX, mouseY, x, iy, x + ICON, iy + ICON);
                if (over) {
                    com.immersivesmithing.client.hud.SmithUi.slot(g, x - 2, iy - 2, x + ICON + 2, iy + ICON + 2, true);
                    hovered = jarName(js);
                }
                g.renderItem(icon, x + (ICON - 16) / 2, iy + (ICON - 16) / 2);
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
            if (hovered != null && dragSlot < 0 && dragJar == null && !grabbed) {
                g.drawCenteredString(font, hovered, w / 2, iy + ICON + 8, 0xFFFFFFFF);
            }
        } else {
            g.drawCenteredString(font, Component.translatable("screen.immersivesmithing.mortar.no_ingredients"), w / 2,
                    iy + 6, 0xB0FFFFFF);
        }
        // перетаскиваемое — под курсором
        if (!dragStack.isEmpty() && (dragSlot >= 0 || dragJar != null)) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 500);
            g.renderItem(dragStack, mouseX - 8, mouseY - 8);
            g.pose().popPose();
        }
    }

    /** Пестик: держат — идёт за мышью; отпустили — сам опускается на дно. Удар о дно после подъёма — засчитан. */
    private void updatePestle(int mouseY, MortarBlockEntity mortar) {
        long now = System.nanoTime();
        float dt = Math.min(0.1F, (now - lastFrame) / 1.0e9F);
        lastFrame = now;
        if (grabbed) {
            lift = Math.max(0, Math.min(1, grabLift + (float) (grabY - mouseY) / TRAVEL));
            if (lift >= ARM) armed = true;
            if (armed && lift <= BOTTOM) {
                armed = false;
                view.sendAction(MortarStation.ACTION_STROKE, new CompoundTag());
            }
        } else {
            lift = Math.max(0, lift - dt * 3.0F);
            armed = false;
        }
        // другие игроки видят, как ходит пестик и рука за ним
        com.immersivesmithing.client.StationPose.send(com.immersivesmithing.network.StationPosePacket.MORTAR,
                view.pos(), lift, new org.joml.Vector3f(), new org.joml.Vector3f(), false);
    }

    /** «Банка — Бура, 5 / 16» или «Банка — пусто». */
    private static Component jarName(BlockState js) {
        JarPowder p = FluxJarBlock.powder(js);
        return p == null
                ? Component.translatable("screen.immersivesmithing.mortar.jar_empty", ModItems.FLUX_JAR.get().getDescription())
                : Component.translatable("screen.immersivesmithing.mortar.jar", ModItems.FLUX_JAR.get().getDescription(),
                        p.item().getDescription(), FluxJarBlock.fill(js), FluxJarBlock.MAX);
    }

    boolean mousePressed(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        pressX = mouseX;
        pressY = mouseY;
        if (btnEnabled && inside(mouseX, mouseY, btnX0, btnY0, btnX1, btnY1)) {
            view.sendAction(MortarStation.ACTION_TAKE, new CompoundTag());
            return true;
        }
        if (distEnabled && inside(mouseX, mouseY, distX0, btnY0, distX1, btnY1)) {
            view.sendAction(MortarStation.ACTION_DISTRIBUTE, new CompoundTag());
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
        // над панелью — мимо; иначе взять пестик
        if (mouseY >= panelY0) return false;
        grabbed = true;
        grabY = mouseY;
        grabLift = lift;
        return true;
    }

    boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        if (grabbed) {
            grabbed = false;
            return true;
        }
        boolean click = Math.abs(mouseX - pressX) < 4 && Math.abs(mouseY - pressY) < 4;
        if (dragSlot >= 0) {
            int slot = dragSlot;
            dragSlot = -1;
            // щелчок по ингредиенту или бросили выше панели — в ступку
            if (click || mouseY < panelY0) {
                CompoundTag tag = new CompoundTag();
                tag.putInt("inv", slot);
                tag.putBoolean("all", net.minecraft.client.gui.screens.Screen.hasShiftDown()); // Shift — сколько влезет
                view.sendAction(MortarStation.ACTION_PLACE, tag);
            }
            return true;
        }
        if (dragJar != null) {
            BlockPos jar = dragJar;
            dragJar = null;
            CompoundTag tag = new CompoundTag();
            tag.putLong("jar", jar.asLong());
            tag.putBoolean("all", net.minecraft.client.gui.screens.Screen.hasShiftDown());
            if (click) view.sendAction(MortarStation.ACTION_POUR, tag); // щелчок — ссыпать натолчённое в банку
            else if (mouseY < panelY0 && !dragStack.isEmpty()) view.sendAction(MortarStation.ACTION_PLACE_JAR, tag);
            dragStack = ItemStack.EMPTY;
            return true;
        }
        return false;
    }

    private static boolean inside(double mx, double my, int x0, int y0, int x1, int y1) {
        return mx >= x0 && mx < x1 && my >= y0 && my < y1;
    }

    // ---------- События экрана сцены ----------

    @EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
    public static final class Hud {
        @Nullable
        private static MortarStationBehavior current() {
            MortarStationBehavior b = active;
            return b != null && DiegesisClient.isFocused() && b.view.isFocused() ? b : null;
        }

        @SubscribeEvent
        public static void onRender(ScreenEvent.Render.Post event) {
            MortarStationBehavior b = current();
            if (b != null) b.render(event.getGuiGraphics(), event.getMouseX(), event.getMouseY());
        }

        @SubscribeEvent
        public static void onPress(ScreenEvent.MouseButtonPressed.Pre event) {
            MortarStationBehavior b = current();
            if (b != null && b.mousePressed(event.getMouseX(), event.getMouseY(), event.getButton())) event.setCanceled(true);
        }

        @SubscribeEvent
        public static void onRelease(ScreenEvent.MouseButtonReleased.Pre event) {
            MortarStationBehavior b = current();
            if (b != null && b.mouseReleased(event.getMouseX(), event.getMouseY(), event.getButton())) event.setCanceled(true);
        }

        private Hud() {}
    }
}
