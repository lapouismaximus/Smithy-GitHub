package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.block.entity.Sweepable;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.pockyl.diegesis.api.client.DiegesisClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Табличка «засыпано — подметите» в стиле панели фартука: когда наковальня засыпана окалиной
 * до предела, рядом висит подсказка, от неё к рабочей поверхности тянется тонкая линия.
 * Показывается в сцене этого блока и в мире при взгляде на него.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class DirtyHint {
    public static final ResourceLocation ID = ImmersiveSmithing.id("dirty_hint");
    private static final int LINE = 0xD0E8D8B0, TITLE = 0xFFFF7060, TEXT = 0xFFDDDDDD;

    /** Матрицы последнего кадра мира — чтобы перевести точку мира в точку экрана. */
    private static final Matrix4f VIEW_PROJ = new Matrix4f();
    private static Vec3 cameraPos = Vec3.ZERO;
    private static boolean hasMatrices;

    private DirtyHint() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        VIEW_PROJ.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).mul(event.getPoseStack().last().pose());
        cameraPos = event.getCamera().getPosition();
        hasMatrices = true;
    }

    /** В мире (без экрана) — слой интерфейса. */
    public static void renderLayer(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.level == null) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        render(g, hit.getBlockPos());
    }

    /** В сцене Diegesis (это экран) — поверх него. */
    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!DiegesisClient.isFocused()) return;
        DiegesisClient.focusedStation().ifPresent(view -> render(event.getGuiGraphics(), view.pos()));
    }

    private static void render(GuiGraphics g, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (!ApronOverlay.wearsApron(mc)) return; // подсказки — только в фартуке (в мире и в сцене)
        if (mc.level == null || !hasMatrices) return;
        var be = mc.level.getBlockEntity(pos);
        if (!(be instanceof Sweepable s) || !s.isDirty()) return;
        Vec3 anchor = anchor(be, pos);
        if (anchor == null) return;
        float[] screen = project(anchor, g.guiWidth(), g.guiHeight());
        if (screen == null) return;
        Component title = Component.translatable("hud.immersivesmithing.dirty.anvil");
        Component text = Component.translatable("hud.immersivesmithing.dirty.sweep");
        int[] size = plaqueSize(java.util.List.of(title, text));
        // табличка — выше и левее точки, но в пределах экрана
        int px = Math.round(screen[0]), py = Math.round(screen[1]);
        int x = clamp(px - size[0] - 28, 6, g.guiWidth() - size[0] - 6);
        int y = clamp(py - size[1] - 34, 6, g.guiHeight() - size[1] - 6);
        plaque(g, x, y, px, py, new ItemStack(com.immersivesmithing.registry.ModItems.BROOM.get()),
                java.util.List.of(title, text), TITLE);
    }

    /** Размер таблички {ширина, высота} под строки (первая — заголовок со значком). */
    public static int[] plaqueSize(java.util.List<Component> lines) {
        var font = Minecraft.getInstance().font;
        int w = 0, h = 2;
        for (int i = 0; i < lines.size(); i++) {
            HeatBar.Spec bar = HeatBar.specOf(lines.get(i));
            w = Math.max(w, (bar != null ? HeatBar.width(bar, font) : font.width(lines.get(i))) + (i == 0 ? 26 : 0)); // заголовок: значок слева и булавка справа
            h += lineHeight(lines.get(i));
        }
        return new int[]{w + 8, h};
    }

    /** Высота строки таблички: текст — 12, шкала температуры — по ней. */
    private static int lineHeight(Component line) {
        return HeatBar.specOf(line) != null ? HeatBar.height() + 3 : 12;
    }

    /**
     * Табличка в стиле панели фартука в (x, y) с тонкой линией к точке (px, py): значок предмета перед заголовком,
     * заголовок цветом titleColor, остальные строки — своим цветом (или серо-белым).
     */
    public static void plaque(GuiGraphics g, int x, int y, int px, int py, ItemStack icon,
                              java.util.List<Component> lines, int titleColor) {
        plaque(g, x, y, px, py, icon, lines, titleColor, true);
    }

    /** То же; pointer = false — без линии-указателя (px, py не нужны). */
    public static void plaque(GuiGraphics g, int x, int y, int px, int py, ItemStack icon,
                              java.util.List<Component> lines, int titleColor, boolean pointer) {
        var font = Minecraft.getInstance().font;
        int[] size = plaqueSize(lines);
        int w = size[0], h = size[1];
        if (pointer) {
            // линия от ближнего угла таблички к точке
            int lx = px >= x + w / 2 ? x + w : x, ly = py >= y + h / 2 ? y + h : y;
            line(g, lx, ly, px, py, LINE);
            g.fill(px - 1, py - 1, px + 2, py + 2, LINE);
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        SmithUi.tooltip(g, x, y, w, h);
        g.pose().pushPose();
        g.pose().translate(x + 1, y - 1, 10);
        g.pose().scale(0.75F, 0.75F, 1);
        g.renderItem(icon, 0, 0);
        g.pose().popPose();
        int ly = y + 2;
        for (int i = 0; i < lines.size(); i++) {
            HeatBar.Spec bar = HeatBar.specOf(lines.get(i));
            if (bar != null) HeatBar.draw(g, font, x + 2, ly, bar);
            else g.drawString(font, lines.get(i), x + (i == 0 ? 14 : 2), ly, i == 0 ? titleColor : TEXT, false);
            ly += lineHeight(lines.get(i));
        }
        g.pose().popPose();
    }

    /** Точка рабочей поверхности в мире: середина наковальни. */
    @Nullable
    private static Vec3 anchor(net.minecraft.world.level.block.entity.BlockEntity be, BlockPos pos) {
        Vec3 local;
        net.minecraft.core.Direction facing;
        if (be instanceof SmithingAnvilBlockEntity anvil) {
            local = new Vec3(0.5, AnvilGeometry.SURFACE_Y, 0.5);
            facing = anvil.getFacing();
        } else {
            return null;
        }
        return AnvilGeometry.localToWorld(local, facing).add(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Точка мира → точка экрана (координаты интерфейса); null — за камерой. */
    @Nullable
    public static float[] project(Vec3 world, int width, int height) {
        if (!hasMatrices) return null;
        Vector4f v = new Vector4f((float) (world.x - cameraPos.x), (float) (world.y - cameraPos.y),
                (float) (world.z - cameraPos.z), 1.0F);
        VIEW_PROJ.transform(v);
        if (v.w <= 0.01F) return null;
        float nx = v.x / v.w, ny = v.y / v.w;
        return new float[]{(nx * 0.5F + 0.5F) * width, (1 - (ny * 0.5F + 0.5F)) * height};
    }

    /** Тонкая линия в 1 пиксель интерфейса. */
    public static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= steps; i++) {
            float t = steps == 0 ? 0 : (float) i / steps;
            int x = Math.round(x0 + (x1 - x0) * t), y = Math.round(y0 + (y1 - y0) * t);
            g.fill(x, y, x + 1, y + 1, color);
        }
    }

    public static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(Math.max(lo, hi), v));
    }
}
