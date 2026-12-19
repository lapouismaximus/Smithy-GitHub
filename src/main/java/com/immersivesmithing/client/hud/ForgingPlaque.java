package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Heat;
import com.pockyl.diegesis.api.client.DiegesisClient;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Табличка ковки в сцене наковальни — слева, в стиле таблички «подметите» ({@link DirtyHint}), с линией к металлу:
 * что куётся, материал заготовки, температура (с цветом каления) и прогресс ковки полоской.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class ForgingPlaque {
    private static final int TITLE = 0xFFFFE8B0, LABEL = 0xAAAAAA, BAR_DONE = 0x70FF70, BAR_LEFT = 0x555555;
    private static final int BAR_CELLS = 20;
    /** Сдвиг таблички от середины наковальни на экране: левее и выше (как у DirtyHint — 28 и 34). */
    private static final int OFFSET_X = 28, OFFSET_Y = 34;
    /** Высота таблички «подметите» (2 строки). */
    private static final int DIRTY_HEIGHT = 2 + 2 * 12;

    private ForgingPlaque() {}

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!DiegesisClient.isFocused()) return;
        DiegesisClient.focusedStation().ifPresent(view -> render(event.getGuiGraphics(), view.pos()));
    }

    private static void render(GuiGraphics g, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getBlockEntity(pos) instanceof SmithingAnvilBlockEntity anvil)) return;
        if (anvil.getMetal() == null || anvil.getMaterial() == null) return;

        List<Component> lines = new ArrayList<>();
        var recipe = anvil.getTargetRecipe();
        lines.add(recipe.isPresent()
                ? Component.translatable("hud.immersivesmithing.forging.title", recipe.get().value().result().getHoverName())
                : Component.translatable("hud.immersivesmithing.forging.no_form"));
        lines.add(label("hud.immersivesmithing.forging.material")
                .append(ApronOverlay.materialName(anvil.getMaterial()).withStyle(ChatFormatting.WHITE)));

        float t = anvil.getTemperature();
        lines.add(HeatBar.line(HeatBar.metal(anvil.getAlloy(), t, HeatBar.forgeMarks(anvil.getAlloy()))));
        float ft = anvil.getForgeTemperature(); // по шкале своего металла
        if (ft < Heat.FORGE_1) {
            lines.add(Component.translatable("hud.immersivesmithing.forging.cold").withStyle(ChatFormatting.RED));
        } else if (Math.abs(ft - Heat.FORGE_4) <= 50) {
            lines.add(Component.translatable("hud.immersivesmithing.forging.optimal").withStyle(ChatFormatting.GREEN));
        }

        float progress = anvil.getProgress();
        if (progress >= 0) {
            int done = Math.round(progress * BAR_CELLS);
            lines.add(label("hud.immersivesmithing.forging.progress")
                    .append(Component.literal("|".repeat(done)).withStyle(Style.EMPTY.withColor(BAR_DONE)))
                    .append(Component.literal("|".repeat(BAR_CELLS - done)).withStyle(Style.EMPTY.withColor(BAR_LEFT)))
                    .append(Component.literal(" " + Math.round(progress * 100) + "%").withStyle(ChatFormatting.WHITE)));
        }

        // табличка — чуть выше и левее середины наковальни; линия — к середине рабочей поверхности
        int[] size = DirtyHint.plaqueSize(lines);
        Vec3 anchor = AnvilGeometry.localToWorld(new Vec3(0.5, AnvilGeometry.SURFACE_Y + AnvilGeometry.VOXEL, 0.5),
                anvil.getFacing()).add(pos.getX(), pos.getY(), pos.getZ());
        float[] screen = DirtyHint.project(anchor, g.guiWidth(), g.guiHeight());
        int px = screen != null ? Math.round(screen[0]) : g.guiWidth() / 2;
        int py = screen != null ? Math.round(screen[1]) : g.guiHeight() / 2;
        int x = px - size[0] - OFFSET_X, y = py - size[1] - OFFSET_Y;
        // наковальня засыпана — там же висит «подметите» (DirtyHint): встаём над ней
        if (anvil.isDirty()) y -= DIRTY_HEIGHT + 6;
        x = DirtyHint.clamp(x, 6, g.guiWidth() - size[0] - 6);
        y = DirtyHint.clamp(y, 6, g.guiHeight() - size[1] - 6);
        DirtyHint.plaque(g, x, y, px, py, new ItemStack(ModItems.SMITHING_HAMMER.get()), lines, TITLE);
    }

    private static MutableComponent label(String key) {
        return Component.translatable(key).withStyle(Style.EMPTY.withColor(LABEL));
    }
}
