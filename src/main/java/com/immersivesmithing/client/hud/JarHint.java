package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.FluxJarBlock;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModItems;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Табличка у банки — как у веника на грязной наковальне ({@link DirtyHint}): при взгляде на банку рядом
 * висит подсказка с тонкой линией к крышке — какой в ней порошок и сколько.
 */
public final class JarHint {
    public static final ResourceLocation ID = ImmersiveSmithing.id("jar_hint");
    private static final int TITLE = 0xFFE8E8E0, AMOUNT = 0xFFFFFFFF;

    private JarHint() {}

    public static void renderLayer(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.level == null || !ApronOverlay.wearsApron(mc)) return; // подсказки — только в фартуке
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockState state = mc.level.getBlockState(hit.getBlockPos());
        if (!state.is(ModBlocks.FLUX_JAR.get())) return;
        var pos = hit.getBlockPos();
        // точка — крышка банки
        float[] screen = DirtyHint.project(new Vec3(pos.getX() + 0.5, pos.getY() + 10 / 16.0, pos.getZ() + 0.5),
                g.guiWidth(), g.guiHeight());
        if (screen == null) return;
        int n = FluxJarBlock.fill(state);
        var powder = FluxJarBlock.powder(state);
        Component title = ModItems.FLUX_JAR.get().getDescription();
        java.util.List<Component> lines = powder != null
                ? java.util.List.of(title,
                        Component.translatable("hud.immersivesmithing.jar.flux", powder.item().getDescription()),
                        Component.translatable("hud.immersivesmithing.jar.amount", n, FluxJarBlock.MAX).withColor(AMOUNT))
                : java.util.List.of(title, Component.translatable("hud.immersivesmithing.jar.empty"));
        int[] size = DirtyHint.plaqueSize(lines);
        int px = Math.round(screen[0]), py = Math.round(screen[1]);
        int x = DirtyHint.clamp(px - size[0] - 28, 6, g.guiWidth() - size[0] - 6);
        int y = DirtyHint.clamp(py - size[1] - 34, 6, g.guiHeight() - size[1] - 6);
        DirtyHint.plaque(g, x, y, px, py, FluxJarBlock.asItem(state), lines, TITLE);
    }
}
