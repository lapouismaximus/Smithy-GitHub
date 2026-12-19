package com.immersivesmithing.client.scene;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.client.hud.SmithUi;
import com.immersivesmithing.registry.ModBlocks;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.StationView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Переходы между станциями: в любой сцене у левого и правого края — вкладки станций в пределах {@link #RANGE} блоков
 * (значок станции и стрелка к той стороне, где она стоит). При наведении из вкладки плавно выезжает подпись,
 * щелчок — камера перелетает к той станции. Встроенный переход Diegesis «мышью к краю экрана» в сценах отключён.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class StationNav {
    private StationNav() {}

    public static final int RANGE = 3;
    private static final int TAB_W = 28, TAB_H = 26, GAP = 4;
    /** Подпись мельче обычного текста. */
    private static final float TEXT = 0.75F;

    /** slot — какой слот хотбара взять в руку перед переходом (−1 — подходит то, что в руке); reason — почему нельзя. */
    private record Target(BlockPos pos, ItemStack icon, Component name, int slot, @Nullable Component reason) {}

    private static List<Target> targets = List.of();
    @Nullable private static BlockPos scannedFrom;
    private static long scannedAt = -100;
    /** Насколько выехала подпись у вкладки, 0..1. */
    private static final Map<BlockPos, Float> open = new HashMap<>();
    private static long lastNanos;
    /** Вкладки на экране этого кадра: {x0, y0, x1, y1} → станция. */
    private static final List<Object[]> hits = new ArrayList<>();

    private static boolean isStation(BlockState s) {
        return s.is(ModBlocks.SMITHING_ANVIL.get()) || s.is(ModBlocks.ASSEMBLY_TABLE.get()) || s.is(ModBlocks.CRUCIBLE.get())
                || s.is(ModBlocks.QUARTZ_CRUCIBLE.get()) || s.is(ModBlocks.MORTAR.get());
    }

    /** Главная клетка станции (у верстака сборки — его главная половина). */
    private static BlockPos anchor(Level level, BlockPos pos, BlockState s) {
        return s.is(ModBlocks.ASSEMBLY_TABLE.get()) ? com.immersivesmithing.block.AssemblyTableBlock.mainPos(pos, s) : pos;
    }

    private static void scan(StationView view) {
        Level level = view.level();
        BlockPos from = view.pos();
        BlockState here = level.getBlockState(from);
        BlockPos self = isStation(here) ? anchor(level, from, here) : from;
        List<Target> out = new ArrayList<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(from.offset(-RANGE, -1, -RANGE), from.offset(RANGE, 1, RANGE))) {
            BlockState s = level.getBlockState(p);
            if (!isStation(s)) continue;
            BlockPos a = anchor(level, p, s).immutable();
            if (a.equals(self) || !seen.add(a)) continue;
            Block block = s.getBlock();
            BlockState as = level.getBlockState(a);
            int slot = openSlot(a, as);
            out.add(new Target(a, new ItemStack(block), block.getName(), slot, slot == NO_SLOT ? reason(level, a, as) : null));
        }
        out.sort(java.util.Comparator.comparingDouble(t -> t.pos().distSqr(from)));
        targets = out;
        scannedFrom = from;
    }

    private static final int NO_SLOT = -2;

    /**
     * С чем в руке станция откроется: −1 — с тем, что уже в руке; 0..8 — со слотом хотбара (его возьмём перед
     * переходом); {@link #NO_SLOT} — ни с чем. Проверка — правилами самой станции (молот у наковальни и т. п.).
     */
    private static int openSlot(BlockPos pos, BlockState state) {
        var player = Minecraft.getInstance().player;
        if (player == null) return NO_SLOT;
        var type = com.pockyl.diegesis.impl.StationRegistry.find(state).orElse(null);
        if (type == null) return NO_SLOT;
        var inv = player.getInventory();
        int selected = inv.selected;
        try {
            if (com.pockyl.diegesis.impl.client.DiegesisClientRuntime.mayOpen(player, type, pos, state)) return -1;
            for (int i = 0; i < 9; i++) {
                if (i == selected) continue;
                inv.selected = i;
                if (com.pockyl.diegesis.impl.client.DiegesisClientRuntime.mayOpen(player, type, pos, state)) return i;
            }
        } finally {
            inv.selected = selected;
        }
        return NO_SLOT;
    }

    /** Почему к станции не перейти. */
    private static Component reason(Level level, BlockPos pos, BlockState state) {
        if (level.getBlockEntity(pos) instanceof com.immersivesmithing.block.entity.SmithingAnvilBlockEntity anvil) {
            return Component.translatable(anvil.hasWorkpiece() ? "screen.immersivesmithing.nav.no_hammer"
                    : "screen.immersivesmithing.nav.no_workpiece");
        }
        return Component.translatable("screen.immersivesmithing.nav.unavailable");
    }

    @SubscribeEvent
    public static void onRender(ScreenEvent.Render.Post event) {
        hits.clear();
        if (!DiegesisClient.isFocused()) return;
        StationView view = DiegesisClient.focusedStation().orElse(null);
        Minecraft mc = Minecraft.getInstance();
        if (view == null || mc.level == null) return;
        long tick = mc.level.getGameTime();
        if (!view.pos().equals(scannedFrom) || tick - scannedAt >= 10) {
            scan(view);
            scannedAt = tick;
        }
        if (targets.isEmpty()) return;
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : Math.min(0.1F, (now - lastNanos) / 1e9F);
        lastNanos = now;

        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight();
        var camera = mc.gameRenderer.getMainCamera();
        var leftVec = camera.getLeftVector();
        List<Target> left = new ArrayList<>(), right = new ArrayList<>();
        for (Target t : targets) {
            Vec3 d = Vec3.atCenterOf(t.pos()).subtract(camera.getPosition());
            (d.x * leftVec.x() + d.y * leftVec.y() + d.z * leftVec.z() > 0 ? left : right).add(t);
        }
        int mx = (int) event.getMouseX(), my = (int) event.getMouseY();
        drawSide(g, font, left, true, w, h, mx, my, dt);
        drawSide(g, font, right, false, w, h, mx, my, dt);
    }

    private static void drawSide(GuiGraphics g, Font font, List<Target> list, boolean leftSide, int w, int h,
                                 int mx, int my, float dt) {
        int total = list.size() * TAB_H + (list.size() - 1) * GAP;
        int y = h / 2 - total / 2;
        Component go = Component.translatable("screen.immersivesmithing.nav.go");
        for (Target t : list) {
            // вкладка прижата к краю, внешняя кромка уходит за экран
            int x0 = leftSide ? -4 : w - TAB_W, x1 = leftSide ? TAB_W : w + 4;
            boolean able = t.reason() == null;
            Component sub = able ? go : t.reason();
            int labelW = Math.round(Math.max(font.width(t.name()), font.width(sub)) * TEXT) + 12;
            float k = open.getOrDefault(t.pos(), 0.0F);
            int ext = Math.round(labelW * ease(k));
            int lx0 = leftSide ? x1 - 4 : x0 - ext, lx1 = leftSide ? x1 + ext : x0 + 4;
            boolean hover = (mx >= Math.min(x0, lx0) && mx < Math.max(x1, lx1) && my >= y && my < y + TAB_H);
            k = Math.max(0, Math.min(1, k + (hover ? dt : -dt) * 6));
            open.put(t.pos(), k);

            // подпись выезжает из-под вкладки
            if (ext > 6) {
                SmithUi.plate(g, lx0, y, lx1, y + TAB_H, SmithUi.NORMAL);
                g.enableScissor(Math.max(0, lx0 + 2), y, Math.min(w, lx1 - 2), y + TAB_H);
                int cx = leftSide ? x1 - 4 + labelW / 2 + 2 : x0 - labelW / 2 + 2;
                SmithUi.centered(g, font, t.name(), cx, y + 6, SmithUi.TEXT_HOT, TEXT);
                SmithUi.centered(g, font, sub, cx, y + 14, able ? SmithUi.TEXT_DIM : 0xFFFF9070, TEXT);
                g.disableScissor();
            }
            SmithUi.plate(g, x0, y, x1, y + TAB_H, !able ? SmithUi.DISABLED : hover ? SmithUi.HOVER : SmithUi.NORMAL);
            // значок станции и стрелка к краю — в ту сторону, где станция
            int ix = leftSide ? x1 - 20 : x0 + 4;
            g.renderItem(t.icon(), ix, y + 3);
            int chevron = !able ? 0xFF6E665E : hover ? SmithUi.EMBER : 0xFFC8B8A0;
            int cx = leftSide ? x1 - 25 : x0 + 22, cy = y + 11;
            for (int i = 0; i < 3; i++) {
                int px = leftSide ? cx + 2 - i : cx + i;
                g.fill(px, cy - 3 + i, px + 1, cy - 2 + i, chevron);
                g.fill(px, cy + 3 - i, px + 1, cy + 4 - i, chevron);
            }
            hits.add(new Object[]{new int[]{Math.min(x0, lx0), y, Math.max(x1, lx1), y + TAB_H}, t});
            y += TAB_H + GAP;
        }
    }

    private static float ease(float t) {
        return t * t * (3 - 2 * t);
    }

    @SubscribeEvent
    public static void onPress(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != 0 || !DiegesisClient.isFocused()) return;
        double mx = event.getMouseX(), my = event.getMouseY();
        for (Object[] hit : hits) {
            int[] r = (int[]) hit[0];
            if (mx < r[0] || mx >= r[2] || my < r[1] || my >= r[3]) continue;
            Target t = (Target) hit[1];
            event.setCanceled(true);
            if (t.reason() != null) return;
            Minecraft mc = Minecraft.getInstance();
            // нужный инструмент — в руку (молот для наковальни, …)
            if (t.slot() >= 0 && mc.player != null && mc.getConnection() != null) {
                mc.player.getInventory().selected = t.slot();
                mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(t.slot()));
            }
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            com.pockyl.diegesis.impl.client.DiegesisClientRuntime.goOver(t.pos(),
                    com.pockyl.diegesis.api.scene.CameraNeighbors.DEFAULT.time());
            return;
        }
    }
}
