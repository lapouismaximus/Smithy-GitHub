package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.SandBarrelBlock;
import com.immersivesmithing.block.entity.MetalVesselBlockEntity;
import com.immersivesmithing.block.entity.QuenchTubBlockEntity;
import com.immersivesmithing.block.entity.SandBarrelBlockEntity;
import com.immersivesmithing.smithing.Annealing;
import com.immersivesmithing.smithing.Tempering;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Табличка у бочки с песком и закалочного чана — как у веника ({@link DirtyHint}): что лежит, сколько ещё ждать
 * и какая температура; когда готово — качество отжига (без цифр) или ступень закалки.
 */
public final class VesselHint {
    public static final ResourceLocation ID = ImmersiveSmithing.id("vessel_hint");
    private static final int TITLE = 0xFFE8E8E0, TEXT = 0xFFFFFFFF, GRAY = 0xFFA0A0A0, GOOD = 0xFF8FE88F,
            BAD = 0xFFFF7070, TEMPERED = 0xFF8FC3E8;

    private VesselHint() {}

    public static void renderLayer(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.level == null || !ApronOverlay.wearsApron(mc)) return; // подсказки — только в фартуке
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos();
        if (!(mc.level.getBlockEntity(pos) instanceof MetalVesselBlockEntity vessel)) return;
        BlockState state = vessel.getBlockState();
        long now = mc.level.getGameTime();
        List<Component> lines = new ArrayList<>();
        lines.add(state.getBlock().getName());
        double anchorY;
        if (vessel instanceof SandBarrelBlockEntity barrel) {
            anchorY = 1.0;
            sandLines(lines, state, barrel, now);
        } else {
            anchorY = 0.5;
            tubLines(lines, state, (QuenchTubBlockEntity) vessel, now);
        }
        float[] screen = DirtyHint.project(new Vec3(pos.getX() + 0.5, pos.getY() + anchorY, pos.getZ() + 0.5),
                g.guiWidth(), g.guiHeight());
        if (screen == null) return;
        HotHint.insert(mc, pos, lines); // риск ожога — под заголовком
        int[] size = DirtyHint.plaqueSize(lines);
        int px = Math.round(screen[0]), py = Math.round(screen[1]);
        int x = DirtyHint.clamp(px - size[0] - 28, 6, g.guiWidth() - size[0] - 6);
        int y = DirtyHint.clamp(py - size[1] - 34, 6, g.guiHeight() - size[1] - 6);
        ItemStack icon = vessel.isEmpty() ? new ItemStack(state.getBlock()) : vessel.getItem();
        DirtyHint.plaque(g, x, y, px, py, icon, lines, TITLE);
    }

    private static void sandLines(List<Component> out, BlockState state, SandBarrelBlockEntity barrel, long now) {
        if (!state.getValue(SandBarrelBlock.SAND)) {
            out.add(Component.translatable("hud.immersivesmithing.barrel.no_sand").withColor(GRAY));
            return;
        }
        if (barrel.isEmpty()) {
            out.add(Component.translatable("hud.immersivesmithing.barrel.empty").withColor(GRAY));
            return;
        }
        if (barrel.count() > 1) {
            // несколько малых деталей: у каждой своя строка — сколько ждать или каким вышел отжиг
            for (int i = 0; i < barrel.count(); i++) {
                ItemStack item = barrel.entry(i).item();
                Component status;
                if (!barrel.isDone(i, now)) {
                    status = annealing(barrel.progress(i, now));
                } else {
                    int grade = barrel.grade(i);
                    status = grade < 0 ? Component.translatable("hud.immersivesmithing.anneal.failed")
                            : Component.translatable("hud.immersivesmithing.anneal." + Annealing.NAMES[grade]);
                }
                out.add(Component.empty().append(item.getHoverName()).append(" — ").append(status).withColor(TEXT));
                // у каждой детали своя температура: их клали в разное время и разными
                float t = barrel.temperatureAt(i, now);
                if (t > com.immersivesmithing.smithing.Heat.AMBIENT + 5) out.add(temperature(item, t));
            }
            out.add(Component.translatable("hud.immersivesmithing.vessel.take").withColor(GRAY));
            return;
        }
        out.add(barrel.getItem().getHoverName().copy().withColor(TEXT));
        if (!barrel.isDone(now)) {
            out.add(annealing(barrel.progress(0, now)).withColor(TEXT));
            out.add(temperature(barrel.getItem(), barrel.temperatureAt(now)));
        } else {
            int grade = barrel.grade();
            out.add(grade < 0 ? Component.translatable("hud.immersivesmithing.anneal.failed").withColor(BAD)
                    : Component.translatable("hud.immersivesmithing.anneal." + Annealing.NAMES[grade])
                    .withColor(grade >= Annealing.IDEAL - 1 ? GOOD : TEXT));
            out.add(Component.translatable("hud.immersivesmithing.vessel.take").withColor(GRAY));
        }
    }

    private static void tubLines(List<Component> out, BlockState state, QuenchTubBlockEntity tub, long now) {
        Tempering.Medium liquid = tub.getLiquid();
        if (liquid == null) {
            out.add(Component.translatable("hud.immersivesmithing.tub.empty").withColor(GRAY));
            if (tub.isEmpty()) return;
        } else {
            out.add(Component.translatable("hud.immersivesmithing.tub.liquid",
                    Component.translatable(liquid.translationKey()).withColor(0xFF000000 | lighten(liquid.color)),
                    tub.getUses(), QuenchTubBlockEntity.FULL).withColor(TEXT));
        }
        switch (tub.getOutcome()) {
            case CRACKED -> {
                out.add(Component.translatable("hud.immersivesmithing.tub.cracked").withColor(BAD));
                if (!tub.isEmpty()) out.add(tub.getItem().getHoverName().copy().withColor(TEXT));
            }
            case OVERHEATED -> {
                out.add(tub.getItem().getHoverName().copy().withColor(TEXT));
                out.add(Component.translatable("hud.immersivesmithing.tub.overheated").withColor(BAD));
            }
            case TEMPERED -> {
                ItemStack item = tub.getItem();
                out.add(item.getHoverName().copy().withColor(TEXT));
                out.add(Component.translatable("hud.immersivesmithing.temper." + Tempering.GRADE_NAMES[Tempering.grade(item)])
                        .withColor(TEMPERED));
                out.add(Component.translatable(com.immersivesmithing.smithing.ToolParts.isArmorPlate(item)
                                ? "hud.immersivesmithing.tub.bonus_armor" : "hud.immersivesmithing.tub.bonus",
                        Math.round(Tempering.bonus(item) * 100)).withColor(TEXT));
            }
            case NONE -> {
                if (tub.isEmpty()) return;
                out.add(tub.getItem().getHoverName().copy().withColor(TEXT));
                out.add(Component.translatable("hud.immersivesmithing.tub.quenching").withColor(TEXT));
                out.add(temperature(tub.getItem(), tub.temperatureAt(now)));
                return;
            }
        }
        if (!tub.isEmpty()) out.add(Component.translatable("hud.immersivesmithing.vessel.take").withColor(GRAY));
    }

    /** Тёмные жидкости (тушь, масло) на тёмном фоне подсказки не читаются — осветляем. */
    private static int lighten(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int max = Math.max(r, Math.max(g, b));
        if (max >= 140) return rgb;
        return (Math.min(255, r + 110) << 16) | (Math.min(255, g + 110) << 8) | Math.min(255, b + 110);
    }

    /** «Отжиг идёт» и шкала хода отжига (без времени). */
    private static net.minecraft.network.chat.MutableComponent annealing(float progress) {
        return Component.translatable("hud.immersivesmithing.barrel.annealing").append(" ")
                .append(Component.literal(ApronOverlay.bar(progress) + " " + Math.round(progress * 100) + "%").withColor(0xFFE8C08F));
    }

    /** Температура — шкалой металла детали (без цифр). */
    private static Component temperature(ItemStack item, float t) {
        return HeatBar.line(HeatBar.item(item, t));
    }

}
