package com.immersivesmithing.client.scene;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.AssemblyTableBlock;
import com.immersivesmithing.block.entity.AssemblyTableBlockEntity;
import com.immersivesmithing.client.hud.DirtyHint;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolParts;
import com.immersivesmithing.station.AssemblyStation;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Клиентская часть сцены сборки. Внизу — панель деталей из инвентаря (как инструменты в сцене наковальни):
 * деталь тянут мышью и отпускают над нужной областью стола. ЛКМ по детали или готовому предмету — забрать.
 * Кнопка «Собрать» — когда все детали на месте: предмет появляется посередине стола. Собранный инструмент,
 * положенный в середину стола, — кнопка «Разобрать».
 * <p>
 * Сверху — название станции; тип предмета и список деталей — как только легла рабочая часть. Таблички деталей —
 * полукругом над столом; под столом — значок будущего предмета и табличка с его названием, бонусами и прочностью.
 */
public class AssemblyStationBehavior implements StationBehavior {
    private static final int ICON = 22, GAP = 4;
    private static final int RESULT = AssemblyTableBlockEntity.RESULT;

    @Nullable private static AssemblyStationBehavior active;

    private final StationView view;
    /** Что тянем: слот инвентаря (−1 — ничего). */
    private int dragSlot = -1;
    private ItemStack dragStack = ItemStack.EMPTY;
    /** Область стола под курсором (−1 — нет, {@link AssemblyTableBlockEntity#RESULT} — середина). */
    private int hoverZone = -1;

    // хитбоксы последнего кадра
    private final List<int[]> slots = new ArrayList<>(); // {x, y, invIndex}
    private int btnX0, btnY0, btnX1, btnY1;
    private boolean btnEnabled, btnDisassemble;

    /** Выезжающая панелька «что получится». */
    private final SlidePanel outcomePanel = new SlidePanel();

    public AssemblyStationBehavior(StationView view) {
        this.view = view;
    }

    @Override
    public void onOpen(StationView view) {
        // к лицевой стороне верстака, посередине между его половинами
        net.minecraft.core.Direction side = com.immersivesmithing.block.AssemblyTableBlock.sideDir(view.facing());
        StationApproach.start(view.pos(), view.facing(),
                new net.minecraft.world.phys.Vec3(side.getStepX() * 0.5, 0, side.getStepZ() * 0.5));
        active = this;
        dragSlot = -1;
    }

    /** Точка курсора на столешнице (сцена всегда привязана к главной половине — см. AssemblyStation). */
    @Nullable
    private Vector3f cursorMain() {
        return view.cursorOn(AssemblyScene.TOP).orElse(null);
    }

    @Override
    public void onClose(StationView view) {
        StationApproach.stop();
        if (active == this) active = null;
        dragSlot = -1;
    }

    // ---------- Перетаскивание: у предмета есть вес ----------

    /** Где сейчас перетаскиваемый предмет над столом (пиксели сцены) и его скорость — он догоняет курсор на пружине. */
    private float dragX, dragZ, velX, velZ;
    private boolean dragOnTable;
    private long frameNanos;
    /** На сколько пикселей над столешницей висит перетаскиваемый предмет. */
    public static final float DRAG_LIFT = 5.0F;
    /** Столешница (пиксели сцены главной половины): над ней перетаскиваемый предмет — объёмный. */
    private static final float TABLE_X0 = -16.0F, TABLE_X1 = 16.0F, TABLE_Z0 = 0.0F, TABLE_Z1 = 16.0F;

    public boolean dragOnTable() {
        return (dragSlot >= 0 || tableDrag >= 0) && dragOnTable;
    }

    public float dragX() {
        return dragX;
    }

    public float dragZ() {
        return dragZ;
    }

    /** Наклон предмета от скорости: {вокруг X, вокруг Z}, градусы. */
    public float[] dragTilt() {
        return new float[]{Math.max(-35, Math.min(35, velZ * 1.6F)), Math.max(-35, Math.min(35, -velX * 1.6F))};
    }

    @Override
    public void frame(StationView view, float delta) {
        long now = System.nanoTime();
        float dt = frameNanos == 0 ? 0 : Math.min(0.05F, (now - frameNanos) / 1e9F);
        frameNanos = now;
        Vector3f p = cursorMain();
        AssemblyTableBlockEntity table = table();
        // предмет висит прямо под курсором (точка — на высоте самого предмета, а не столешницы), почти без запаздывания;
        // над декорациями его не проносят — упирается и скользит вдоль их края
        Vector3f held = view.cursorOn(AssemblyScene.TOP + DRAG_LIFT).orElse(null);
        // объёмным над столом предмет становится, только когда курсор над самой столешницей (и не на полосе
        // инвентаря внизу); до этого за курсором тянется его иконка
        boolean overTable = p != null && held != null && lastMouseY < barTop
                && p.x >= TABLE_X0 && p.x <= TABLE_X1 && p.z >= TABLE_Z0 && p.z <= TABLE_Z1;
        if ((dragSlot >= 0 || tableDrag >= 0) && overTable) {
            float[] t = AssemblyTableBlockEntity.pushOut(held.x, held.z);
            float tx = t[0], tz = t[1];
            if (!dragOnTable) {
                dragX = tx;
                dragZ = tz;
                velX = velZ = 0;
                dragOnTable = true;
            }
            float k = 900, damp = 55;
            velX += ((tx - dragX) * k - velX * damp) * dt;
            velZ += ((tz - dragZ) * k - velZ * damp) * dt;
            float nx = dragX + velX * dt, nz = dragZ + velZ * dt;
            // и по пути тоже не заходит на декорации
            float[] free = AssemblyTableBlockEntity.pushOut(nx, nz);
            if (free[0] != nx) velX = 0;
            if (free[1] != nz) velZ = 0;
            dragX = free[0];
            dragZ = free[1];
        } else {
            dragOnTable = false;
        }
        if (p == null || table == null) {
            hoverZone = -1;
        } else {
            hoverZone = AssemblyScene.partAt(table, AssemblyScene.layout(table, dragged()), p.x, p.z);
        }
    }

    @Nullable
    AssemblyTableBlockEntity table() {
        return AssemblyStation.tableAt(view.level(), view.pos());
    }

    /** Для рендерера стола (позиция главной половины): открыта ли у него сцена, что тянут и над какой областью. */
    @Nullable
    public static AssemblyStationBehavior activeAt(net.minecraft.core.BlockPos mainPos) {
        AssemblyStationBehavior b = active;
        if (b == null || !b.view.isFocused()) return null;
        AssemblyTableBlockEntity t = b.table();
        return t != null && t.getBlockPos().equals(mainPos) ? b : null;
    }

    public ItemStack dragged() {
        return dragSlot >= 0 || tableDrag >= 0 ? dragStack : ItemStack.EMPTY;
    }

    /** Деталь, которую подняли со стола и тянут (её область), −1 — нет. */
    private int tableDrag = -1;
    /** Последняя позиция мыши и верх панели инвентаря — куда отпустили поднятую со стола деталь. */
    private int lastMouseY, barTop = Integer.MAX_VALUE;

    public int tableDrag() {
        return tableDrag;
    }

    // ---------- HUD ----------

    void render(GuiGraphics g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        LocalPlayer player = Minecraft.getInstance().player;
        AssemblyTableBlockEntity table = table();
        if (player == null || table == null) return;
        int w = g.guiWidth(), h = g.guiHeight();
        boolean busy = table.isBusy();

        // ---- сверху: название станции; тип предмета и список деталей — когда легла рабочая часть ----
        Component title = Component.translatable("block.immersivesmithing.assembly_table");
        List<Component> lines = new ArrayList<>();
        // что получится — не сверху, а на выезжающей панельке справа (renderOutcome)
        int panelW = font.width(title) + 64;
        for (Component c : lines) panelW = Math.max(panelW, font.width(c) + 40);
        int x0 = (w - panelW) / 2, y0 = 6, y1 = Math.max(y0 + 26, y0 + 18 + lines.size() * 10 + (lines.isEmpty() ? 0 : 4));
        com.immersivesmithing.client.hud.SmithUi.panel(g, x0, y0, x0 + panelW, y1);
        g.drawCenteredString(font, title, w / 2, y0 + 7, 0xFFFFFFFF);
        int ly = y0 + 18;
        for (Component c : lines) {
            g.drawCenteredString(font, c, w / 2, ly, 0xFFFFFFFF);
            ly += 10;
        }
        // кнопка «Собрать» / «Разобрать» (инструмент в середине стола)
        btnDisassemble = !table.getResult().isEmpty() && !table.hasParts()
                && AssemblyTableBlockEntity.canDisassemble(table.getResult());
        boolean enabled = !busy && (btnDisassemble || table.isComplete());
        Component label = Component.translatable(btnDisassemble ? "screen.immersivesmithing.assembly.disassemble"
                : "screen.immersivesmithing.assembly.assemble");
        // кованая кнопка (SmithUi)
        int bw = font.width(label) + 48;
        btnX0 = (w - bw) / 2;
        btnY0 = y1 + 6;
        btnX1 = btnX0 + bw;
        btnY1 = btnY0 + 22;
        btnEnabled = enabled;
        boolean hover = enabled && inside(mouseX, mouseY, btnX0, btnY0, btnX1, btnY1);
        com.immersivesmithing.client.hud.SmithUi.button(g, font, btnX0, btnY0, btnX1, btnY1, label,
                com.immersivesmithing.client.hud.SmithUi.state(enabled, hover, false), 1.0F);

        // ---- снизу: детали и инструменты из инвентаря ----
        slots.clear();
        var inv = player.getInventory();
        List<Integer> usable = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && AssemblyStation.usable(s)) usable.add(i);
        }
        int iy = h - ICON - 24;
        barTop = iy - 6; // ниже — панель инвентаря: сюда бросают поднятую со стола деталь

        if (!busy) {
            renderPartPlaques(g, table, btnY1 + 8, iy - 10, mouseX, mouseY);
            renderOutcome(g, table, iy - 10);
        } else {
            outcomePanel.render(g, ItemStack.EMPTY, List.of(), 60);
        }

        if (!usable.isEmpty()) {
            int total = usable.size() * ICON + (usable.size() - 1) * GAP;
            int ix0 = (w - total) / 2;
            com.immersivesmithing.client.hud.SmithUi.panel(g, ix0 - 6, iy - 5, ix0 + total + 6, iy + ICON + 5);
            ItemStack hovered = ItemStack.EMPTY;
            for (int k = 0; k < usable.size(); k++) {
                int x = ix0 + k * (ICON + GAP);
                int idx = usable.get(k);
                ItemStack s = inv.getItem(idx);
                boolean over = inside(mouseX, mouseY, x, iy, x + ICON, iy + ICON);
                if (over) {
                    com.immersivesmithing.client.hud.SmithUi.slot(g, x - 2, iy - 2, x + ICON + 2, iy + ICON + 2, true);
                    hovered = s;
                }
                if (idx == dragSlot) continue; // её сейчас тянут
                g.renderItem(s, x + (ICON - 16) / 2, iy + (ICON - 16) / 2);
                g.renderItemDecorations(font, s, x + (ICON - 16) / 2, iy + (ICON - 16) / 2);
                slots.add(new int[]{x, iy, idx});
            }
            if (!hovered.isEmpty() && dragSlot < 0) {
                g.drawCenteredString(font, hovered.getHoverName(), w / 2, iy + ICON + 8, 0xFFFFFFFF);
            }
        } else {
            g.drawCenteredString(font, Component.translatable("screen.immersivesmithing.assembly.no_parts"), w / 2,
                    iy + 6, 0xB0FFFFFF);
        }
        // перетаскиваемая деталь — под курсором (над столом её рисует сам стол — объёмной, с физикой)
        lastMouseY = mouseY;
        if ((dragSlot >= 0 || tableDrag >= 0) && !dragOnTable) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 500);
            g.renderItem(dragStack, mouseX - 8, mouseY - 8);
            g.pose().popPose();
        }
        // сколько штук несёшь — под курсором (и над столом тоже)
        if ((dragSlot >= 0 && dragStack.getMaxStackSize() > 1) || (tableDrag >= 0 && dragSource() > 1)) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 600);
            g.drawString(font, "×" + dragStack.getCount(), mouseX + 6, mouseY + 8, 0xFFFFFFFF, true);
            g.pose().popPose();
        }
    }

    /** Точка столешницы (пиксели сцены главной половины) на экране; null — за камерой. */
    @Nullable
    private static float[] screenAt(GuiGraphics g, AssemblyTableBlockEntity table, float x, float z) {
        Direction facing = table.getBlockState().getValue(AssemblyTableBlock.FACING);
        Vec3 local = new Vec3(x / 16.0, AssemblyScene.TOP / 16.0, z / 16.0);
        Vec3 world = AnvilGeometry.localToWorld(local, facing)
                .add(table.getBlockPos().getX(), table.getBlockPos().getY(), table.getBlockPos().getZ());
        return DirtyHint.project(world, g.guiWidth(), g.guiHeight());
    }

    // ---------- Окна деталей: по наведению, плавно; булавкой — закрепить ----------

    /** Насколько проявлено окно детали, 0..1. */
    private final float[] plaqueAlpha = new float[AssemblyTableBlockEntity.ZONES];
    /** Закреплённые окна — стоят столбиком у левого края, пока деталь лежит. */
    private final boolean[] pinned = new boolean[AssemblyTableBlockEntity.ZONES];
    private final int[][] plaqueRects = new int[AssemblyTableBlockEntity.ZONES][];
    private final int[][] pinRects = new int[AssemblyTableBlockEntity.ZONES][];
    /** Где закреплено окно (экранные {x, y}) — там и остаётся. */
    private final int[][] pinPos = new int[AssemblyTableBlockEntity.ZONES][];
    private long plaqueNanos;

    /**
     * Окна деталей (в стиле подсказок метлы): появляются плавно, когда наводишь на деталь (или на само окно),
     * и тают, когда уводишь. Значок булавки в углу закрепляет окно — закреплённые складываются столбиком слева,
     * от каждого — линия к своей детали.
     */
    private void renderPartPlaques(GuiGraphics g, AssemblyTableBlockEntity table, int minY, int maxY, int mouseX, int mouseY) {
        long now = System.nanoTime();
        float dt = plaqueNanos == 0 ? 0 : Math.min(0.1F, (now - plaqueNanos) / 1e9F);
        plaqueNanos = now;
        AssemblyScene.Layout layout = AssemblyScene.layout(table, dragged());
        int pinnedY = minY;
        for (int zone = 0; zone < AssemblyTableBlockEntity.ZONES; zone++) {
            ItemStack stack = table.get(zone);
            if (stack.isEmpty() || table.isBusy()) {
                pinned[zone] = false;
                plaqueAlpha[zone] = 0;
                plaqueRects[zone] = pinRects[zone] = null;
                continue;
            }
            int[] r = plaqueRects[zone];
            boolean overPlaque = r != null && inside(mouseX, mouseY, r[0], r[1], r[2], r[3]);
            boolean want = pinned[zone] || (dragSlot < 0 && tableDrag < 0 && (hoverZone == zone || overPlaque));
            plaqueAlpha[zone] = Math.max(0, Math.min(1, plaqueAlpha[zone] + (want ? dt : -dt) * 7));
            float a = plaqueAlpha[zone];
            if (a <= 0.01F) {
                plaqueRects[zone] = pinRects[zone] = null;
                continue;
            }
            // стопка — с количеством; материал подкладки — сколько лежит и сколько нужно на выкройку
            List<Component> lines = plaqueFor(table, zone, null);
            if (lines == null) continue;
            int[] size = DirtyHint.plaqueSize(lines);
            float[] pp = AssemblyScene.resolved(table, layout, zone);
            float[] s = screenAt(g, table, pp[0], pp[1]);
            if (s == null) continue;
            int x, y;
            if (pinned[zone] && pinPos[zone] != null) {
                x = DirtyHint.clamp(pinPos[zone][0], 4, g.guiWidth() - size[0] - 4);
                y = DirtyHint.clamp(pinPos[zone][1], 4, g.guiHeight() - size[1] - 4);
            } else {
                x = DirtyHint.clamp(Math.round(s[0]) - size[0] / 2, 4, g.guiWidth() - size[0] - 4);
                y = DirtyHint.clamp(Math.round(s[1]) - size[1] - 22, minY, maxY - size[1]);
            }
            float e = a * a * (3 - 2 * a);
            if (!pinned[zone]) y += Math.round((1 - e) * 6); // выплывает снизу
            g.setColor(1, 1, 1, e);
            DirtyHint.plaque(g, x, y, Math.round(s[0]), Math.round(s[1]), stack, lines, 0xFFFFE8B0);
            // булавка в правом верхнем углу окна
            int px = x + size[0] - 11, py = y + 3;
            boolean overPin = inside(mouseX, mouseY, px - 1, py - 1, px + 9, py + 9);
            // окно рисуется на высоте подсказок (z 400) — булавку поверх него, иначе фон окна её закрывает
            g.pose().pushPose();
            g.pose().translate(0, 0, 500);
            drawPin(g, px, py, pinned[zone], overPin);
            g.pose().popPose();
            g.setColor(1, 1, 1, 1);
            plaqueRects[zone] = new int[]{x, y, x + size[0], y + size[1]};
            pinRects[zone] = new int[]{px - 1, py - 1, px + 9, py + 9};
        }
    }

    /** Булавка на тёмной плашке с рамкой — видна на любом фоне; закреплённая — горит цветом углей. */
    private static void drawPin(GuiGraphics g, int x, int y, boolean on, boolean hover) {
        g.fill(x - 2, y - 2, x + 10, y + 10, 0xFF000000);
        g.fill(x - 1, y - 1, x + 9, y + 9, on ? 0xFF6A3A12 : hover ? 0xFF3A322A : 0xFF1E1A16);
        int color = on ? 0xFFFFD050 : hover ? 0xFFFFFFFF : 0xFFE8E0D4;
        int dark = 0xFF000000;
        g.fill(x + 4, y, x + 7, y + 1, color);
        g.fill(x + 3, y + 1, x + 8, y + 3, color);
        g.fill(x + 4, y + 3, x + 7, y + 4, color);
        g.fill(x + 3, y + 3, x + 4, y + 4, dark);
        g.fill(x + 3, y + 4, x + 4, y + 5, color);
        g.fill(x + 2, y + 5, x + 3, y + 6, color);
        g.fill(x + 1, y + 6, x + 2, y + 7, color);
        g.fill(x, y + 7, x + 1, y + 8, color);
    }

    /**
     * Строки таблички области стола: лежит деталь — её табличка; пусто, но сборка начата и деталь здесь нужна —
     * тип детали и «Отсутствует»; иначе null (таблички нет).
     */
    @Nullable
    private static List<Component> plaqueFor(AssemblyTableBlockEntity table, int zone, @Nullable String[] keys) {
        ItemStack stack = table.get(zone);
        if (!stack.isEmpty() && zone == table.paddingMaterialZone() && table.paddingMode()) {
            // материал подкладки: сколько лежит и сколько нужно на часть выкройки (шлем 5, нагрудник 8, поножи 7, сапоги 4)
            List<Component> out = new ArrayList<>();
            out.add(stack.getHoverName().copy().append(" ×" + stack.getCount()));
            int piece = com.immersivesmithing.smithing.Padding.patternPiece(table.get(0));
            if (piece >= 0) {
                int need = com.immersivesmithing.smithing.Padding.PATTERN_COST[piece];
                out.add(Component.translatable("screen.immersivesmithing.assembly.padding_need", stack.getCount(), need)
                        .withColor(stack.getCount() == need ? 0xFF7CD67C : 0xFFFF7060));
            } else {
                out.add(Component.translatable("screen.immersivesmithing.assembly.padding_no_pattern").withColor(0xFFFF7060));
            }
            return out;
        }
        if (!stack.isEmpty()) {
            List<Component> out = plaqueLines(stack);
            // стопка одинаковых: «Мембрана фантома ×2» (модель на столе одна)
            if (stack.getCount() > 1) out.set(0, stack.getHoverName().copy().append(" ×" + stack.getCount()));
            return out;
        }
        if (keys == null || zone >= keys.length || keys[zone] == null) return null;
        return List.of(Component.translatable("screen.immersivesmithing.assembly.part." + keys[zone]),
                Component.translatable("screen.immersivesmithing.assembly.part_missing").withColor(0xFFFF7060));
    }

    /**
     * Под столом: значок будущего предмета (или того, что лежит в середине стола) и табличка — название
     * (материал клинка или рабочей части + тип), все улучшения и их сумма, итоговая прочность.
     */
    private void renderOutcome(GuiGraphics g, AssemblyTableBlockEntity table, int maxY) {
        ItemStack icon;
        List<Component> lines = new ArrayList<>();
        ItemStack result = table.getResult();
        if (!result.isEmpty()) {
            icon = result;
            lines.add(result.getHoverName());
            if (result.isDamageableItem()) {
                lines.add(Component.translatable("screen.immersivesmithing.assembly.durability_now",
                        result.getMaxDamage() - result.getDamageValue(), result.getMaxDamage()).withColor(0xFFFFE070));
            }
            lines.add(Component.translatable(AssemblyTableBlockEntity.canDisassemble(result)
                    ? "screen.immersivesmithing.assembly.ready_take_or_split"
                    : "screen.immersivesmithing.assembly.ready_take").withColor(0xFFC8C8C8));
        } else {
            // что выйдет — только когда детали совпали с рецептом: окошко выезжает справа; нет комбинации — молчим
            ItemStack preview = table.preview();
            if (preview.isEmpty()) {
                outcomePanel.render(g, ItemStack.EMPTY, List.of(), 60);
                return;
            }
            icon = preview;
            lines.add(Component.translatable("screen.immersivesmithing.will_make"));
            lines.add(icon.getHoverName());
            Item planned = table.plannedTool();
            if (planned != null) lines.add(Component.translatable("screen.immersivesmithing.assembly.type." + typeKey(planned))
                    .withColor(0xFFC8C8C8));
            if (com.immersivesmithing.smithing.Handles.isHandlePart(preview)) lines.addAll(handleLines(preview));
            int[] dur = table.plannedDurability();
            if (dur == null) {
                // держак, пластина — без прочности и бонусов
            } else {
            boolean any = false;
            for (int zone = 0; zone < AssemblyTableBlockEntity.ZONES; zone++) {
                ItemStack part = table.get(zone);
                if (part.isEmpty()) continue;
                if (Tempering.of(part) != null) {
                    int bonus = Math.round(Tempering.bonus(part) * 100);
                    lines.add(Component.translatable("screen.immersivesmithing.assembly.bonus.temper",
                            part.getHoverName(), gradeName(part), bonus).withColor(0xFF8FC3E8));
                    any = true;
                }
                if (ToolParts.role(part) == ToolParts.Role.WORKING) {
                    int wear = part.getOrDefault(ModDataComponents.WEAR.get(), 0);
                    if (wear > 0) {
                        lines.add(Component.translatable("screen.immersivesmithing.assembly.bonus.wear", wear / 10)
                                .withColor(0xFFFFB070));
                        any = true;
                    }
                }
            }
            if (!any) {
                lines.add(Component.translatable("screen.immersivesmithing.assembly.bonus.none").withColor(0xFF909090));
            } else {
                int pct = Math.round((dur[0] / (float) dur[1] - 1) * 100);
                lines.add(Component.translatable("screen.immersivesmithing.assembly.bonus.total",
                        (pct >= 0 ? "+" : "−") + Math.abs(pct)).withColor(0xFFFFE070));
            }
            lines.add(Component.translatable("screen.immersivesmithing.assembly.durability", dur[0], dur[1])
                    .withColor(0xFFFFE070));
            }
            outcomePanel.render(g, icon, lines, 60);
            return;
        }
        outcomePanel.render(g, ItemStack.EMPTY, List.of(), 60);
        float[] edge = screenAt(g, table, 0, 0);
        if (edge == null) return;
        int ex = Math.round(edge[0]), ey = Math.round(edge[1]);
        int[] size = DirtyHint.plaqueSize(lines);
        int x = DirtyHint.clamp(ex - size[0] / 2, 4, g.guiWidth() - size[0] - 4);
        int y = DirtyHint.clamp(ey + 22, 6, maxY - size[1]);
        DirtyHint.plaque(g, x, y, ex, ey, icon, lines, 0xFFFFE8B0, false);
        // крупный значок на нижней кромке стола
        g.pose().pushPose();
        g.pose().translate(ex - 16, ey - 16, 450);
        g.pose().scale(2, 2, 1);
        g.renderItem(icon, 0, 0);
        g.pose().popPose();
    }

    /** Название закалки детали: «Мастерская закалка» и т. п. */
    private static Component gradeName(ItemStack stack) {
        return Component.translatable("hud.immersivesmithing.temper." + Tempering.GRADE_NAMES[Tempering.grade(stack)]);
    }

    /** Тип предмета для заголовка: меч, кирка, топор, лопата, мотыга. */
    private static String typeKey(Item item) {
        if (item instanceof net.minecraft.world.item.ArmorItem armor) return armor.getType().getName(); // helmet, chestplate…
        if (com.immersivesmithing.smithing.Padding.pieceOf(new ItemStack(item)) >= 0) return "padding";
        if (item instanceof SwordItem) return "sword";
        if (item instanceof PickaxeItem) return "pickaxe";
        if (item instanceof AxeItem) return "axe";
        if (item instanceof ShovelItem) return "shovel";
        if (item instanceof HoeItem) return "hoe";
        if (item == com.immersivesmithing.registry.ModItems.TOOL_HANDLE.get()) return "handle";
        if (com.immersivesmithing.smithing.Blanks.isUnforgedPlate(item)) return "plate";
        if (ToolParts.armorType(new ItemStack(item)) >= 0) return "plate";
        if (item == com.immersivesmithing.registry.ModItems.SWORD_GRIP.get()) return "grip";
        return "tool";
    }

    /** Строки таблички детали: название, материал, бонусы и изъяны. */
    private static List<Component> plaqueLines(ItemStack stack) {
        List<Component> out = new ArrayList<>();
        out.add(stack.getHoverName());
        // бумажная выкройка подкладки — только название
        if (com.immersivesmithing.registry.ModItems.PADDING_PATTERNS.stream().anyMatch(p -> stack.is(p.get()))) return out;
        ToolParts.Role role = ToolParts.role(stack);
        // держаки, рукояти, стержни, обмотки — материал и что он даёт
        if (role == ToolParts.Role.HANDLE || role == ToolParts.Role.GRIP) {
            out.addAll(handleLines(stack));
            return out;
        }
        if (role == ToolParts.Role.ROD || role == ToolParts.Role.WRAP || role == ToolParts.Role.OIL) {
            var rod = com.immersivesmithing.smithing.Handles.rodFromItem(stack);
            var wrap = com.immersivesmithing.smithing.Handles.wrapFromItem(stack);
            if (role == ToolParts.Role.OIL) rod = com.immersivesmithing.smithing.Handles.Rod.OILED;
            // сырая обмотка: на рукояти меча и на держаке она даёт разное — оба пункта
            if (rod == null && wrap != null) {
                String sword = com.immersivesmithing.smithing.Handles.bonusKey(wrap, false);
                String tool = com.immersivesmithing.smithing.Handles.bonusKey(wrap, true);
                if (sword == null && tool == null) {
                    out.add(Component.translatable("hud.immersivesmithing.part.no_bonus").withColor(0xFF909090));
                    return out;
                }
                // по пункту на каждый инструмент: меч — боевой бонус, держак — у кроличьей шкуры у каждого свой
                Component none = Component.translatable("hud.immersivesmithing.part.no_bonus");
                out.add(Component.translatable("hud.immersivesmithing.part.wrap_sword",
                        sword == null ? none : Component.translatable(sword)).withColor(0xFF9FD89F));
                for (String kind : new String[]{"pickaxe", "axe", "shovel", "hoe"}) {
                    String k = wrap == com.immersivesmithing.smithing.Handles.Wrap.RABBIT
                            ? "tooltip.immersivesmithing.wrap_bonus_tool.rabbit_" + kind : tool;
                    out.add(Component.translatable("hud.immersivesmithing.part.wrap_" + kind,
                            k == null ? none : Component.translatable(k)).withColor(0xFF9FD89F));
                }
                return out;
            }
            String key = rod != null ? com.immersivesmithing.smithing.Handles.bonusKey(rod)
                    : com.immersivesmithing.smithing.Handles.bonusKey(wrap, false);
            out.add(key == null ? Component.translatable("hud.immersivesmithing.part.no_bonus").withColor(0xFF909090)
                    : Component.translatable(key).withColor(0xFF9FD89F));
            return out;
        }
        var pad = com.immersivesmithing.smithing.Padding.ofBase(stack);
        if (pad != null) {
            // подкладка (и броня с ней): материал и бонус
            out.add(Component.translatable("hud.immersivesmithing.part.material", Component.translatable(pad.translationKey()))
                    .withColor(0xFFC8C8C8));
            if (!pad.plain()) {
                out.add(Component.translatable(pad.bonusKey()).withColor(0xFF9FD89F));
            }
        }
        String material = pad != null || role == ToolParts.Role.ADDITIVE ? null
                : com.immersivesmithing.smithing.Alloy.of(stack).id();
        if (material != null) {
            out.add(Component.translatable("hud.immersivesmithing.part.material",
                    Component.translatable("hud.immersivesmithing.part.material." + material)).withColor(0xFFC8C8C8));
        }
        boolean any = false;
        var medium = Tempering.of(stack);
        if (medium != null) {
            int bonus = Math.round(Tempering.bonus(stack) * 100);
            out.add(Component.translatable("hud.immersivesmithing.part.tempered", gradeName(stack), bonus)
                    .withColor(0xFF8FC3E8));
            any = true;
        } else if (role == ToolParts.Role.WORKING || role == ToolParts.Role.PLATE || role == ToolParts.Role.GUARD || role == ToolParts.Role.POMMEL
                || role == ToolParts.Role.WEDGE) {
            out.add(Component.translatable("hud.immersivesmithing.part.not_tempered").withColor(0xFF909090));
        }
        int wear = stack.getOrDefault(ModDataComponents.WEAR.get(), 0);
        if (wear > 0) {
            out.add(Component.translatable("hud.immersivesmithing.part.wear", wear / 10).withColor(0xFFFFB070));
            any = true;
        }
        if (!any && medium == null && role != ToolParts.Role.WORKING && role != ToolParts.Role.PLATE && role != ToolParts.Role.GUARD
                && role != ToolParts.Role.POMMEL && role != ToolParts.Role.WEDGE) {
            out.add(Component.translatable("hud.immersivesmithing.part.no_bonus").withColor(0xFF909090));
        }
        return out;
    }

    /** Стержень и обмотка держака / рукояти с их бонусами. */
    private static List<Component> handleLines(ItemStack stack) {
        List<Component> out = new ArrayList<>();
        var rod = com.immersivesmithing.smithing.Handles.rodOf(stack);
        var wrap = com.immersivesmithing.smithing.Handles.wrapOf(stack);
        if (rod != null) {
            out.add(Component.translatable("tooltip.immersivesmithing.rod",
                    Component.translatable("handle.immersivesmithing.rod." + rod.getSerializedName())).withColor(0xFFC8C8C8));
            String b = com.immersivesmithing.smithing.Handles.bonusKey(rod);
            if (b != null) out.add(Component.translatable(b).withColor(0xFF9FD89F));
        }
        if (wrap != null) {
            out.add(Component.translatable("tooltip.immersivesmithing.wrap",
                    Component.translatable("handle.immersivesmithing.wrap." + wrap.getSerializedName())).withColor(0xFFC8C8C8));
            String b = com.immersivesmithing.smithing.Handles.bonusKey(wrap,
                    stack.is(com.immersivesmithing.registry.ModItems.TOOL_HANDLE.get()));
            if (b != null) out.add(Component.translatable(b).withColor(0xFF9FD89F));
        }
        return out;
    }

    boolean mousePressed(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        if (btnEnabled && inside(mouseX, mouseY, btnX0, btnY0, btnX1, btnY1)) {
            view.sendAction(btnDisassemble ? AssemblyStation.ACTION_DISASSEMBLE : AssemblyStation.ACTION_ASSEMBLE,
                    new CompoundTag());
            return true;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        for (int[] s : slots) {
            if (player != null && inside(mouseX, mouseY, s[0], s[1], s[0] + ICON, s[1] + ICON)) {
                dragSlot = s[2];
                dragStack = player.getInventory().getItem(s[2]).copy();
                // сколько нести — колесом; сначала одна штука (материал подкладки — вся стопка, стол возьмёт сколько нужно)
                if (com.immersivesmithing.smithing.Padding.fromMaterial(dragStack) == null) dragStack.setCount(1);
                return true;
            }
        }
        // булавка на окне детали — закрепить / открепить
        for (int zone = 0; zone < AssemblyTableBlockEntity.ZONES; zone++) {
            int[] r = pinRects[zone];
            if (r != null && inside(mouseX, mouseY, r[0], r[1], r[2], r[3])) {
                pinned[zone] = !pinned[zone];
                // закреплённое окно остаётся там, где его закрепили
                int[] pr = plaqueRects[zone];
                pinPos[zone] = pinned[zone] && pr != null ? new int[]{pr[0], pr[1]} : null;
                return true;
            }
        }
        // деталь на столе — поднять и тянуть (по столу — переложить, на панель инвентаря — забрать)
        AssemblyTableBlockEntity table = table();
        // предмет на столе (и из середины — собранный или положенный разобрать) — поднять и тянуть
        if (table != null && hoverZone >= 0 && hoverZone <= RESULT && !table.get(hoverZone).isEmpty()
                && !table.isBusy()) {
            tableDrag = hoverZone;
            dragStack = table.get(hoverZone).copy();
            float[] pp = AssemblyScene.resolved(table, AssemblyScene.layout(table, dragStack), hoverZone);
            dragX = pp[0];
            dragZ = pp[1];
            velX = velZ = 0;
            dragOnTable = true;
            return true;
        }
        // готовый предмет посередине — забрать щелчком
        if (table != null && hoverZone >= 0 && !table.get(hoverZone).isEmpty()) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("zone", hoverZone);
            view.sendAction(AssemblyStation.ACTION_TAKE, tag);
            return true;
        }
        return false;
    }

    // ---------- Брошенная деталь, пока сервер не ответил ----------

    /** Что бросили на стол и ждём ответа сервера: висит там, где отпустили (иначе мелькала на столе до падения). */
    private ItemStack pendingStack = ItemStack.EMPTY;
    /** Её область (переложенная деталь) или −1 (из инвентаря — место выберет стол). */
    private int pendingZone = -1;
    private float pendingX, pendingZ;
    private float[] pendingTilt = new float[2];
    private int pendingUpdates;
    private long pendingTick;

    private void startPending(int zone, ItemStack stack) {
        AssemblyTableBlockEntity t = table();
        if (t == null) return;
        pendingStack = stack.copy();
        pendingZone = zone;
        pendingX = dragX;
        pendingZ = dragZ;
        pendingTilt = dragTilt();
        pendingUpdates = t.clientUpdates();
        pendingTick = view.level().getGameTime();
    }

    /** Бросок ещё ждёт ответа сервера. Ответ пришёл — деталь падает с высоты, где её держали. */
    public boolean pendingDrop() {
        if (pendingStack.isEmpty()) return false;
        AssemblyTableBlockEntity t = table();
        long now = view.level().getGameTime();
        if (t != null && t.clientUpdates() == pendingUpdates && now - pendingTick < 20) return true;
        // переложили туда же, где лежала (место не изменилось) — уронить её всё равно
        if (t != null && pendingZone >= 0 && !t.get(pendingZone).isEmpty() && t.landedAt(pendingZone) < pendingTick) {
            t.markLanded(pendingZone);
        }
        pendingStack = ItemStack.EMPTY;
        pendingZone = -1;
        return false;
    }

    public ItemStack pendingStack() {
        return pendingStack;
    }

    public int pendingZone() {
        return pendingZone;
    }

    public float pendingX() {
        return pendingX;
    }

    public float pendingZ() {
        return pendingZ;
    }

    public float[] pendingTilt() {
        return pendingTilt;
    }

    /** Колесо, пока тянешь предмет из инвентаря или со стола: сколько штук нести (1 … сколько в ячейке / в стопке). */
    boolean mouseScrolled(double delta) {
        if ((dragSlot < 0 && tableDrag < 0) || delta == 0) return false;
        int have = dragSource();
        if (have <= 0) return true;
        int n = dragStack.getCount() + (delta > 0 ? 1 : -1);
        dragStack.setCount(Math.max(1, Math.min(have, n)));
        return true;
    }

    /** Сколько всего там, откуда тянут: в ячейке инвентаря или в стопке на столе (0 — неизвестно). */
    private int dragSource() {
        if (dragSlot >= 0) {
            LocalPlayer player = Minecraft.getInstance().player;
            return player == null ? 0 : player.getInventory().getItem(dragSlot).getCount();
        }
        AssemblyTableBlockEntity t = table();
        return tableDrag >= 0 && t != null ? t.get(tableDrag).getCount() : 0;
    }

    boolean mouseReleased(int button) {
        if (button == 0 && tableDrag >= 0) {
            int zone = tableDrag;
            int full = dragSource();
            tableDrag = -1;
            Vector3f p = cursorMain();
            boolean onTable = dragOnTable && p != null && lastMouseY < barTop;
            dragOnTable = false;
            CompoundTag tag = new CompoundTag();
            tag.putInt("zone", zone);
            tag.putInt("count", dragStack.getCount());
            AssemblyTableBlockEntity at = table();
            if (onTable && at != null && dragStack.getCount() < full) {
                // часть стопки — ложится отдельно (на такой же предмет — к нему), остальное остаётся на месте
                tag.putFloat("x", dragX);
                tag.putFloat("z", dragZ);
                int onto = AssemblyScene.partAt(at, AssemblyScene.layout(at, dragStack), p.x, p.z);
                if (onto >= 0 && onto < AssemblyTableBlockEntity.ZONES && onto != zone
                        && ItemStack.isSameItemSameComponents(at.get(onto), dragStack)) {
                    tag.putInt("onto", onto);
                }
                startPending(-1, dragStack);
                view.sendAction(AssemblyStation.ACTION_MOVE, tag);
            } else if (onTable) {
                tag.putFloat("x", dragX);
                tag.putFloat("z", dragZ);
                AssemblyTableBlockEntity t = table();
                if (t != null) startPending(zone, t.get(zone));
                view.sendAction(AssemblyStation.ACTION_MOVE, tag);
            } else {
                view.sendAction(AssemblyStation.ACTION_TAKE, tag);
            }
            return true;
        }
        if (button != 0 || dragSlot < 0) return false;
        int slot = dragSlot;
        dragSlot = -1;
        Vector3f p = cursorMain();
        AssemblyTableBlockEntity at = table();
        boolean onTable = dragOnTable;
        dragOnTable = false;
        if (p == null || at == null || !onTable) return true;
        CompoundTag tag = new CompoundTag();
        tag.putInt("inv", slot);
        tag.putInt("count", dragStack.getCount());
        // набор починки — чинит то, что лежит в середине стола (сам на стол не ложится)
        if (dragStack.getItem() instanceof com.immersivesmithing.item.RepairKitItem) {
            view.sendAction(AssemblyStation.ACTION_REPAIR, tag);
            return true;
        }
        // кованая броня, когда на столе пластины, — основа для усиления; иначе собранное кладут разобрать
        boolean armorBase = ToolParts.role(dragStack) == ToolParts.Role.ARMOR_BASE
                && (ToolParts.role(at.get(1)) == ToolParts.Role.PLATE || ToolParts.role(at.get(3)) == ToolParts.Role.PLATE
                || !AssemblyTableBlockEntity.canDisassemble(dragStack));
        if (!armorBase && AssemblyTableBlockEntity.canDisassemble(dragStack)) {
            // собранное (инструмент, броня) ложится туда, где отпустили, как любая деталь
            tag.putFloat("x", dragX);
            tag.putFloat("z", dragZ);
            view.sendAction(AssemblyStation.ACTION_PUT_TOOL, tag);
        } else {
            // деталь падает туда, где её отпустили; место в рецепте стол выберет сам
            tag.putFloat("x", dragX);
            tag.putFloat("z", dragZ);
            // отпустили точно на такой же предмет — ляжет к нему стопкой
            int onto = AssemblyScene.partAt(at, AssemblyScene.layout(at, dragStack), p.x, p.z);
            if (onto >= 0 && onto < AssemblyTableBlockEntity.ZONES
                    && ItemStack.isSameItemSameComponents(at.get(onto), dragStack)) {
                tag.putInt("onto", onto);
            }
            startPending(-1, dragStack);
            view.sendAction(AssemblyStation.ACTION_PLACE, tag);
        }
        return true;
    }

    private static boolean inside(double mx, double my, int x0, int y0, int x1, int y1) {
        return mx >= x0 && mx < x1 && my >= y0 && my < y1;
    }

    /** Подсвечивать ли эту область для перетаскиваемого предмета (пластины — обе боковые, кованая броня — основа и середина). */
    public static boolean fits(AssemblyTableBlockEntity table, ItemStack stack, int zone) {
        if (stack.getItem() instanceof com.immersivesmithing.item.RepairKitItem kit) {
            // набор подсвечивает середину, только если там лежит изношенное того же металла
            return zone == RESULT && !table.getResult().isEmpty() && table.getResult().isDamaged()
                    && kit.fits(table.getResult());
        }
        ToolParts.Role role = ToolParts.role(stack);
        if (zone == RESULT) return AssemblyTableBlockEntity.canDisassemble(stack);
        // стержни — куда велит выбранный режим (держак — по бокам, рукоять — в основу)
        if (role == ToolParts.Role.ROD) return table.rodFits(zone);
        return role != null && AssemblyTableBlockEntity.fits(role, zone);
    }

    // ---------- События экрана сцены ----------

    @EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
    public static final class Hud {
        @Nullable
        private static AssemblyStationBehavior current() {
            AssemblyStationBehavior b = active;
            return b != null && DiegesisClient.isFocused() && b.view.isFocused() ? b : null;
        }

        @SubscribeEvent
        public static void onRender(ScreenEvent.Render.Post event) {
            AssemblyStationBehavior b = current();
            if (b != null) b.render(event.getGuiGraphics(), event.getMouseX(), event.getMouseY());
        }

        @SubscribeEvent
        public static void onPress(ScreenEvent.MouseButtonPressed.Pre event) {
            AssemblyStationBehavior b = current();
            if (b != null && b.mousePressed(event.getMouseX(), event.getMouseY(), event.getButton())) event.setCanceled(true);
        }

        @SubscribeEvent
        public static void onScroll(ScreenEvent.MouseScrolled.Pre event) {
            AssemblyStationBehavior b = current();
            if (b != null && b.mouseScrolled(event.getScrollDeltaY())) event.setCanceled(true);
        }

        @SubscribeEvent
        public static void onRelease(ScreenEvent.MouseButtonReleased.Pre event) {
            AssemblyStationBehavior b = current();
            if (b != null && b.mouseReleased(event.getButton())) event.setCanceled(true);
        }

        private Hud() {}
    }
}
