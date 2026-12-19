package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.CastingStandBlockEntity;
import com.immersivesmithing.block.entity.CrucibleBlockEntity;
import com.immersivesmithing.block.entity.MortarBlockEntity;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.recipe.MortarRecipes;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Таблички новых блоков — как у веника на грязной наковальне ({@link DirtyHint}): при взгляде на блок рядом висит
 * подсказка с тонкой линией к нему. Ступка — что лежит и сколько ударов; тигель — содержимое, металл, температура;
 * литейная подставка — тигель и форма (песок, отпечаток, отливка); решётка — слитки и их температура.
 */
public final class CastingHint {
    public static final ResourceLocation ID = ImmersiveSmithing.id("casting_hint");
    private static final int TITLE = 0xFFE8E8E0, GRAY = 0xFFB0B0B0, OK = 0xFF9FE89F, WARN = 0xFFFF9070;

    private CastingHint() {}

    public static void renderLayer(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || mc.level == null || !ApronOverlay.wearsApron(mc)) return; // подсказки — только в фартуке
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos();
        BlockEntity be = mc.level.getBlockEntity(pos);
        var bs = mc.level.getBlockState(pos);
        if (bs.getBlock() instanceof com.immersivesmithing.block.MeltingFurnaceBlock) {
            var furnace = com.immersivesmithing.block.MeltingFurnaceBlock.furnace(mc.level, pos, bs);
            if (furnace == null) return;
            be = furnace;
            pos = furnace.getBlockPos();
        }
        List<Component> lines = new ArrayList<>();
        ItemStack icon;
        double anchorY;
        if (be instanceof MortarBlockEntity mortar) {
            icon = new ItemStack(ModItems.MORTAR.get());
            anchorY = 6 / 16.0;
            lines.add(ModItems.MORTAR.get().getDescription());
            mortar(mortar, lines);
        } else if (be instanceof com.immersivesmithing.block.entity.MeltingFurnaceBlockEntity furnace) {
            icon = new ItemStack(ModItems.MELTING_FURNACE.get());
            anchorY = 1.5;
            lines.add(ModItems.MELTING_FURNACE.get().getDescription());
            furnace(furnace, lines);
        } else if (be instanceof CrucibleBlockEntity crucible) {
            icon = new ItemStack(crucible.isQuartz() ? ModItems.QUARTZ_CRUCIBLE.get() : ModItems.CRUCIBLE.get());
            anchorY = 8 / 16.0;
            lines.add(icon.getHoverName());
            crucible(crucible.getData(), crucible.getTemperature(), crucible.isQuartz(), lines);
        } else if (be instanceof com.immersivesmithing.block.entity.BlankStackBlockEntity pile && pile.total() > 0) {
            // стопка в четверти под прицелом (там пусто — первая непустая)
            int q = pile.takeTarget(com.immersivesmithing.block.BlankStackBlock.quarterAt(pos, hit.getLocation()));
            icon = pile.kind(q).copy();
            anchorY = (pile.tallest() * com.immersivesmithing.block.BlankStackBlock.LAYER + 1) / 16.0;
            lines.add(Component.translatable("block.immersivesmithing.blank_stack"));
            lines.add(Component.translatable("hud.immersivesmithing.stack.count", pile.kind(q).getHoverName(), pile.count(q),
                    com.immersivesmithing.block.entity.BlankStackBlockEntity.MAX));
            float t = pile.hottest(q);
            if (t >= Heat.HOT_TO_TOUCH) lines.add(HeatBar.line(HeatBar.item(pile.kind(q), t)));
        } else if (be instanceof com.immersivesmithing.block.entity.CoolingRackBlockEntity rack) {
            icon = new ItemStack(ModItems.COOLING_RACK.get());
            anchorY = 4 / 16.0;
            lines.add(ModItems.COOLING_RACK.get().getDescription());
            rack(rack, lines);
        } else if (be instanceof CastingStandBlockEntity stand) {
            icon = new ItemStack(ModItems.CASTING_STAND.get());
            anchorY = 14 / 16.0;
            lines.add(ModItems.CASTING_STAND.get().getDescription());
            stand(stand, lines);
        } else {
            return;
        }
        float[] screen = DirtyHint.project(new Vec3(pos.getX() + 0.5, pos.getY() + anchorY, pos.getZ() + 0.5),
                g.guiWidth(), g.guiHeight());
        if (screen == null) return;
        HotHint.insert(mc, pos, lines); // риск ожога — под заголовком
        int[] size = DirtyHint.plaqueSize(lines);
        int px = Math.round(screen[0]), py = Math.round(screen[1]);
        int x = DirtyHint.clamp(px - size[0] - 28, 6, g.guiWidth() - size[0] - 6);
        int y = DirtyHint.clamp(py - size[1] - 34, 6, g.guiHeight() - size[1] - 6);
        DirtyHint.plaque(g, x, y, px, py, icon, lines, TITLE);
    }

    private static MutableComponent items(List<ItemStack> stacks) {
        MutableComponent c = Component.empty();
        boolean first = true;
        for (ItemStack s : stacks) {
            if (!first) c.append(", ");
            c.append(Component.translatable("screen.immersivesmithing.mortar.item", s.getHoverName(), s.getCount()));
            first = false;
        }
        return c;
    }

    private static void mortar(MortarBlockEntity mortar, List<Component> lines) {
        if (mortar.hasOil()) {
            lines.add(Component.translatable("hud.immersivesmithing.cast.mortar_oil").withColor(OK));
            return;
        }
        if (MortarRecipes.isOilBatch(mortar.getContents())) {
            lines.add(items(mortar.getContents()));
            lines.add(Component.translatable("hud.immersivesmithing.cast.mortar_press",
                    mortar.getStrokes(), MortarRecipes.STROKES).withColor(OK));
            return;
        }
        if (mortar.isEmpty()) {
            lines.add(Component.translatable("hud.immersivesmithing.cast.empty").withColor(GRAY));
            return;
        }
        lines.add(items(mortar.getContents()));
        ItemStack result = MortarRecipes.result(mortar.getContents());
        if (result == null) {
            lines.add(Component.translatable("hud.immersivesmithing.cast.mortar_no").withColor(WARN));
        } else {
            lines.add(Component.translatable("hud.immersivesmithing.cast.mortar_result", result.getHoverName(), result.getCount(),
                    mortar.getStrokes(), MortarRecipes.STROKES).withColor(OK));
        }
    }

    private static void crucible(Crucible.Data d, float t, boolean quartz, List<Component> lines) {
        crucible(d, t, quartz, false, lines);
    }

    /** Содержимое тигля, шкала готовности плавки и температура; hearth — тигель в горне (железо плавится раньше). */
    static void crucible(Crucible.Data d, float t, boolean quartz, boolean hearth, List<Component> lines) {
        if (d.isEmpty()) lines.add(Component.translatable("hud.immersivesmithing.cast.empty").withColor(GRAY));
        if (!d.powders().isEmpty()) lines.add(items(d.powders()));
        if (d.metal() > 0) {
            lines.add(Component.translatable(Crucible.isLiquid(d, t) ? "hud.immersivesmithing.cast.metal_liquid"
                    : "hud.immersivesmithing.cast.metal_solid", d.alloy().ingot().getDescription(), Crucible.ingotsText(d.metal())));
        }
        Crucible.Recipe r = Crucible.recipe(d, quartz);
        if (r != null && d.melt() > 0) {
            lines.add(Component.translatable("screen.immersivesmithing.crucible.progress", Math.round(d.progress() * 100))
                    .withColor(OK).append(" ").append(ApronOverlay.bar(d.progress())));
        } else if (Crucible.needsQuartz(d, quartz)) {
            lines.add(Component.translatable("screen.immersivesmithing.crucible.needs_quartz").withColor(WARN));
        }
        // температура — шкалой печи; риска — сколько нужно для плавки
        float need = r == null ? 0 : Crucible.meltTemperature(r, d, hearth);
        if (t > Heat.AMBIENT + 5) lines.add(HeatBar.line(HeatBar.furnace(t, r == null ? List.of()
                : List.of(new HeatBar.Mark(need, need, HeatBar.TARGET)))));
    }

    private static void stand(CastingStandBlockEntity stand, List<Component> lines) {
        // тигель
        if (stand.getCrucible().isEmpty()) {
            lines.add(Component.translatable("hud.immersivesmithing.cast.no_crucible").withColor(GRAY));
        } else {
            Crucible.Data d = stand.getData();
            float t = stand.getTemperature();
            MutableComponent c = Component.translatable("hud.immersivesmithing.cast.crucible");
            if (d.metal() > 0) {
                c.append(Component.translatable(Crucible.isLiquid(d, t) ? "hud.immersivesmithing.cast.metal_liquid"
                        : "hud.immersivesmithing.cast.metal_solid", d.alloy().ingot().getDescription(), Crucible.ingotsText(d.metal())));
            } else {
                c.append(Component.translatable("hud.immersivesmithing.cast.no_metal"));
            }
            lines.add(c);
            if (t > Heat.AMBIENT + 5) lines.add(HeatBar.line(HeatBar.furnace(t, List.of())));
        }
        // форма
        var sand = stand.getSand();
        if (sand == null) {
            lines.add(Component.translatable("message.immersivesmithing.mold_no_sand").withColor(WARN));
            return;
        }
        var imprint = stand.getImprint();
        lines.add(Component.translatable("hud.immersivesmithing.cast.mold", sand.item().getDescription(),
                imprint == null ? Component.translatable("hud.immersivesmithing.cast.no_imprint")
                        : Component.translatable("hud.immersivesmithing.cast.imprint." + stand.getCasting().name().toLowerCase(java.util.Locale.ROOT))));
        if (stand.hasMetal()) {
            float t = stand.getMoldTemperature();
            Component what = stand.getMoldAlloy().cast(stand.getCasting()).getDescription();
            lines.add(Component.translatable(stand.isSolid() ? "hud.immersivesmithing.cast.cast_ready" : "hud.immersivesmithing.cast.cast_liquid",
                    what).withColor(stand.isSolid() ? OK : 0xFFFFC080));
            if (t > Heat.AMBIENT + 5) lines.add(HeatBar.line(HeatBar.furnace(t, List.of())));
        } else if (imprint != null && !stand.getCrucible().isEmpty() && Crucible.isLiquid(stand.getData(), stand.getTemperature())) {
            if (!sand.accepts(stand.getData().alloy())) {
                lines.add(Component.translatable("message.immersivesmithing.mold_needs_soul_sand").withColor(WARN));
            } else {
                lines.add(Component.translatable("hud.immersivesmithing.cast.pour").withColor(OK));
            }
        }
    }

    private static void furnace(com.immersivesmithing.block.entity.MeltingFurnaceBlockEntity f, List<Component> lines) {
        // топка
        if (f.isLit() || f.getFuel() > 0) {
            lines.add(FuelLine.of(f.isLit(), f.isBlazing(), f.getFuelPieces()));
        } else {
            lines.add(Component.translatable("hud.immersivesmithing.furnace.no_fuel").withColor(WARN));
        }
        // розжиг — как у горна: растопка, уголь, огниво, мехи
        if (f.isSmoldering()) {
            lines.add(Component.translatable("hud.immersivesmithing.forge.pumping").append(" " + f.getPumps() + " / "
                    + com.immersivesmithing.block.entity.SmithingForgeBlockEntity.PUMPS_TO_LIGHT + " · ")
                    .append(Component.translatable("hud.immersivesmithing.forge.smolder_left", ApronOverlay.bar(
                            f.getSmolderTicks() / (float) com.immersivesmithing.block.entity.SmithingForgeBlockEntity.SMOLDER_TICKS)))
                    .withColor(0xFFFFAA33));
        } else if (!f.isLit()) {
            lines.add(Component.translatable("hud.immersivesmithing.forge.kindling").append(" " + f.getKindling() + " / "
                    + com.immersivesmithing.block.entity.SmithingForgeBlockEntity.KINDLING_NEEDED).withColor(GRAY));
        }
        // камера
        // камера — шкалой: риска — предел печи, у обжига тигля — нужная температура
        lines.add(Component.translatable("hud.immersivesmithing.furnace.chamber").withColor(GRAY));
        List<HeatBar.Mark> marks = new ArrayList<>();
        if (f.isLit()) marks.add(new HeatBar.Mark(f.getCap(), f.getCap(), HeatBar.CAP));
        if (com.immersivesmithing.block.entity.SmithingForgeBlockEntity.isRawCrucible(f.getContent())) {
            float fire = com.immersivesmithing.block.entity.SmithingForgeBlockEntity.fireTemp(f.getContent());
            marks.add(new HeatBar.Mark(fire, fire, HeatBar.TARGET));
        }
        lines.add(HeatBar.line(HeatBar.furnace(f.getChamber(), marks)));
        // дверца: «жар уходит» — только пока печь горит; потухшая печь жара не держит
        if (f.isLit()) {
            lines.add(Component.translatable(f.isDoorOpen() ? "hud.immersivesmithing.furnace.door_open" : "hud.immersivesmithing.furnace.door_closed")
                    .withColor(f.isDoorOpen() ? WARN : GRAY));
        }
        // что внутри
        ItemStack content = f.getContent();
        if (content.isEmpty()) {
            lines.add(Component.translatable("hud.immersivesmithing.furnace.empty").withColor(GRAY));
        } else if (com.immersivesmithing.block.entity.SmithingForgeBlockEntity.isRawCrucible(content)) {
            lines.add(Component.translatable("hud.immersivesmithing.furnace.firing", content.getHoverName(),
                    Math.round(f.getFireProgress() * 100)).withColor(OK));
        } else if (Crucible.is(content)) {
            lines.add(content.getHoverName().copy().withColor(TITLE));
            crucible(Crucible.of(content), f.getContentTemp(), Crucible.isQuartz(content), lines);
            if (!Crucible.isQuartz(content) && f.getContentTemp() >= Crucible.CLAY_CRACK) {
                lines.add(Component.translatable("hud.immersivesmithing.furnace.cracking").withColor(WARN));
            }
            // дверца открыта — можно вынуть руками (горячий обожжёт — об этом подсказка у прицела)
            if (f.isDoorOpen()) {
                lines.add(Component.translatable("hud.immersivesmithing.vessel.take").withColor(GRAY));
            }
        }
    }

    private static void rack(com.immersivesmithing.block.entity.CoolingRackBlockEntity rack, List<Component> lines) {
        boolean any = false;
        for (int i = 0; i < com.immersivesmithing.block.entity.CoolingRackBlockEntity.SLOTS; i++) {
            ItemStack s = rack.get(i);
            if (s.isEmpty()) continue;
            any = true;
            float t = rack.temperature(i);
            if (t >= Heat.HOT_TO_TOUCH) {
                lines.add(s.getHoverName());
                lines.add(HeatBar.line(HeatBar.item(s, t)));
            } else {
                lines.add(Component.empty().append(s.getHoverName()).append(" · ")
                        .append(Component.translatable("hud.immersivesmithing.cast.cool").withColor(OK)));
            }
        }
        if (!any) lines.add(Component.translatable("hud.immersivesmithing.cast.rack_empty").withColor(GRAY));
    }
}
