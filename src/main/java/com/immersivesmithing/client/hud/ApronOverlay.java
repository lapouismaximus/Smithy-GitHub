package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolParts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Кузнечный фартук на ногах + взгляд на горн → рядом с прицелом панель (в стиле подсказок, как очки Create):
 * топливо и сколько ему ещё гореть, что лежит на углях, температура, таймер до нужного каления и —
 * для наверший без хвостовика — готово ли к закалке.
 */
public final class ApronOverlay {
    public static final ResourceLocation ID = ImmersiveSmithing.id("apron_forge_info");
    private static final int GRAY = 0xAAAAAA, VALUE = 0x55FFFF;

    private ApronOverlay() {}

    public static boolean wearsApron(Minecraft mc) {
        return mc.player != null && mc.player.getItemBySlot(EquipmentSlot.LEGS).is(ModItems.SMITHING_APRON.get());
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.level == null || mc.screen != null || !wearsApron(mc)) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        net.minecraft.core.BlockPos pos = hit.getBlockPos();
        var be = mc.level.getBlockEntity(pos);
        List<Component> lines;
        net.minecraft.world.phys.Vec3 anchor;
        boolean dirty = false;
        if (be instanceof SmithingForgeBlockEntity forge) {
            lines = lines(forge, mc);
            anchor = new net.minecraft.world.phys.Vec3(pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5);
        } else if (be instanceof com.immersivesmithing.block.entity.SmithingAnvilBlockEntity anvil) {
            lines = anvilLines(anvil);
            anchor = com.immersivesmithing.smithing.AnvilGeometry.localToWorld(new net.minecraft.world.phys.Vec3(0.5,
                    com.immersivesmithing.smithing.AnvilGeometry.SURFACE_Y, 0.5), anvil.getFacing()).add(pos.getX(), pos.getY(), pos.getZ());
            dirty = anvil.isDirty();
        } else {
            var bloomery = com.immersivesmithing.block.entity.BloomeryTapBlockEntity.find(mc.level, pos);
            if (bloomery == null) return;
            lines = bloomeryLines(bloomery);
            net.minecraft.core.BlockPos tap = bloomery.getBlockPos();
            anchor = new net.minecraft.world.phys.Vec3(tap.getX() + 0.5, tap.getY() + 0.5, tap.getZ() + 0.5);
        }
        // риск ожога — сразу под заголовком
        HotHint.insert(mc, pos, lines);
        // табличка в стиле мода — как у бочки и чана: выше и левее блока, с ножкой к нему; значок фартука перед
        // заголовком рисует сама табличка (у заголовка убираем отступ под значок), шкала — картинкой на месте строки
        List<Component> shown = new ArrayList<>(lines);
        Component title = lines.get(0);
        if (!title.getSiblings().isEmpty()) shown.set(0, title.getSiblings().get(0));
        int[] size = DirtyHint.plaqueSize(shown);
        float[] screen = DirtyHint.project(anchor, g.guiWidth(), g.guiHeight());
        int px = screen != null ? Math.round(screen[0]) : g.guiWidth() / 2;
        int py = screen != null ? Math.round(screen[1]) : g.guiHeight() / 2;
        int x = px - size[0] - 28, y = py - size[1] - 34;
        // наковальня засыпана — там же висит «подметите» (DirtyHint): встаём над ней
        if (dirty) y -= 2 + 2 * 12 + 6;
        x = DirtyHint.clamp(x, 6, g.guiWidth() - size[0] - 6);
        y = DirtyHint.clamp(y, 6, g.guiHeight() - size[1] - 6);
        DirtyHint.plaque(g, x, y, px, py, new ItemStack(ModItems.SMITHING_APRON.get()), shown, 0xFFFFE8B0, screen != null);
        HeatBar.elements(lines); // строки-шкалы этого кадра больше не нужны — забыть их
    }

    private static List<Component> lines(SmithingForgeBlockEntity forge, Minecraft mc) {
        List<Component> out = new ArrayList<>();
        out.add(Component.literal("    ").append(Component.translatable("hud.immersivesmithing.forge.title")));

        // топливо: сколько углей лежит
        int fuel = forge.getFuelNow();
        if (fuel > 0) {
            out.add(FuelLine.of(forge.isLit(), forge.isBlazing(), forge.getFuelPieces()));
        } else {
            out.add(Component.translatable("hud.immersivesmithing.forge.no_fuel").withStyle(ChatFormatting.RED));
        }
        // предел нагрева — шкалой (пустой горн) или риской на шкале металла
        if (forge.getContent().isEmpty() && forge.isLit()) {
            out.add(HeatBar.line(HeatBar.metal(com.immersivesmithing.smithing.Alloy.IRON, forge.getCap(), List.of())));
        }
        // дождь: угли намокают — горн слабеет и гаснет
        if (forge.isDoused() && !forge.isLit()) {
            out.add(Component.translatable("hud.immersivesmithing.forge.drying").withColor(0x7FB4E0));
        } else if (forge.getWet() > 0.02F && forge.isLit()) {
            out.add(label("hud.immersivesmithing.forge.wet")
                    .append(value(Math.round(forge.getWet() * 100) + "%", 0x7FB4E0)));
        }

        // розжиг: растопка → уголь → огниво → мехи
        if (forge.isSmoldering()) {
            out.add(label("hud.immersivesmithing.forge.pumping")
                    .append(value(forge.getPumps() + " / " + SmithingForgeBlockEntity.PUMPS_TO_LIGHT, 0xFFAA33)));
        } else if (!forge.isLit() && !forge.isDoused()) {
            if (forge.getKindling() < SmithingForgeBlockEntity.KINDLING_NEEDED) {
                out.add(label("hud.immersivesmithing.forge.kindling")
                        .append(value(forge.getKindling() + " / " + SmithingForgeBlockEntity.KINDLING_NEEDED, VALUE)));
            } else if (forge.getFuel() <= 0) {
                out.add(Component.translatable("hud.immersivesmithing.forge.add_coal").withColor(GRAY));
            } else {
                out.add(Component.translatable("hud.immersivesmithing.forge.light_it").withColor(0xFFAA33));
            }
        }

        ItemStack content = forge.getContent();
        if (content.isEmpty()) {
            out.add(Component.translatable("hud.immersivesmithing.forge.empty").withColor(GRAY));
            return out;
        }
        out.add(label("hud.immersivesmithing.forge.content").append(content.getHoverName().copy().withColor(0xFFFFFF)));
        // тигель: что в нём, шкала готовности плавки и температура до нужной риски
        if (com.immersivesmithing.smithing.Crucible.is(content)) {
            CastingHint.crucible(com.immersivesmithing.smithing.Crucible.of(content), forge.getTemperature(),
                    com.immersivesmithing.smithing.Crucible.isQuartz(content), true, out);
            return out;
        }
        com.immersivesmithing.smithing.WorkpieceData data = content.get(com.immersivesmithing.registry.ModDataComponents.WORKPIECE.get());
        out.add(label("hud.immersivesmithing.anvil.material")
                .append(materialName(data != null ? data.material() : content.getItem())));
        if (forge.getOverheatTicks() > 0) {
            int left = SmithingForgeBlockEntity.BURN_AFTER - forge.getOverheatTicks();
            out.add(left > 0
                    ? Component.translatable("hud.immersivesmithing.forge.until_burn").withStyle(ChatFormatting.GOLD)
                    : Component.translatable("hud.immersivesmithing.forge.burning").withStyle(ChatFormatting.RED));
        }

        float t = forge.getTemperature();
        com.immersivesmithing.smithing.Alloy metal = com.immersivesmithing.smithing.Alloy.of(content);
        // шкала: зоны ковки / отжига / закалки, риска — предел нагрева горна
        out.add(HeatBar.line(HeatBar.metal(metal, t, HeatBar.with(HeatBar.marks(content, metal),
                new HeatBar.Mark(forge.getCap(), forge.getCap(), HeatBar.CAP)))));

        // таймер до нужного каления
        boolean head = ToolParts.isFinished(content);
        boolean tempered = Tempering.isTempered(content);
        if (forge.isLit() && fuel > 0) {
            String key = null;
            float target = 0;
            if (head && !tempered) {
                key = "hud.immersivesmithing.forge.until_quench";
                target = metal.quenchMin();
            } else if (content.is(ModTags.ANVIL_WORKABLE) || content.is(ModItems.WORKPIECE.get())) {
                if (t < metal.forgeMin()) {
                    // до ковки — без счётчика: зоны видны на шкале
                } else if (t < metal.forgeBest()) {
                    key = "hud.immersivesmithing.forge.until_wide";
                    target = metal.forgeBest();
                } else {
                    out.add(Component.translatable("hud.immersivesmithing.forge.ready_wide").withStyle(ChatFormatting.GREEN));
                }
            }
            if (key != null && t < target) {
                if (target > forge.getCap()) {
                    // без мехов горн так не нагреет
                    out.add(label(key).append(Component.translatable("hud.immersivesmithing.forge.need_bellows")
                            .withStyle(ChatFormatting.GOLD)));
                } else {
                    out.add(label(key).append(heatBar(t, target)));
                }
            }
        } else {
            out.add(Component.translatable("hud.immersivesmithing.forge.cooling").withColor(GRAY));
        }

        if (com.immersivesmithing.smithing.Scale.of(content) > 0) {
            out.add(label("hud.immersivesmithing.anvil.scale")
                    .append(value(com.immersivesmithing.smithing.Scale.of(content) + "/" + com.immersivesmithing.smithing.Scale.MAX, 0xC8925A)));
        }
        addFlux(out, forge.getFlux());
        // навершие без хвостовика — готово ли к закалке (клин не закаливают)
        if (head && ToolParts.canTemper(content)) addTemperLines(out, content, t);
        return out;
    }

    /** Отжиг и закалка детали: уже закалена / готова к отжигу (700..800 °C) / к закалке (650..750 °C) / перегрета. */
    private static void addTemperLines(List<Component> out, ItemStack part, float t) {
        com.immersivesmithing.smithing.Alloy metal = com.immersivesmithing.smithing.Alloy.of(part);
        if (Tempering.isTempered(part)) {
            out.add(Component.translatable("hud.immersivesmithing.forge.tempered").withColor(0x8FC3E8));
            return;
        }
        int anneal = com.immersivesmithing.smithing.Annealing.of(part);
        if (anneal >= 0) {
            out.add(Component.translatable("hud.immersivesmithing.anneal." + com.immersivesmithing.smithing.Annealing.NAMES[anneal])
                    .withColor(0xE8C08F));
        } else {
            boolean ready = com.immersivesmithing.smithing.Annealing.grade(t, metal) >= 0;
            out.add(Component.translatable(ready ? "hud.immersivesmithing.forge.anneal_ready" : "hud.immersivesmithing.forge.anneal_not_ready")
                    .withStyle(ready ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
        if (t > metal.quenchMax()) {
            out.add(Component.translatable("hud.immersivesmithing.forge.quench_hot").withStyle(ChatFormatting.GOLD));
        } else if (t >= metal.quenchMin()) {
            out.add(Component.translatable("hud.immersivesmithing.forge.quench_ready").withStyle(ChatFormatting.GREEN));
        } else {
            out.add(Component.translatable("hud.immersivesmithing.forge.quench_surface").withStyle(ChatFormatting.YELLOW));
        }
    }

    /**
     * Наковальня: что лежит и из какого металла, температура, можно ли ковать и сколько до остывания,
     * прогресс по шаблону, окалина; для деталей — рубка хвостовика и готовность к закалке; мусор на наковальне.
     */
    private static List<Component> anvilLines(com.immersivesmithing.block.entity.SmithingAnvilBlockEntity anvil) {
        List<Component> out = new ArrayList<>();
        out.add(Component.literal("    ").append(Component.translatable("hud.immersivesmithing.anvil.title")));
        if (anvil.isEmpty()) {
            out.add(Component.translatable("hud.immersivesmithing.anvil.empty").withColor(GRAY));
            addDebris(out, anvil, "anvil");
            return out;
        }
        float t = anvil.getTemperature();
        if (anvil.hasWorkpiece()) {
            out.add(label("hud.immersivesmithing.anvil.content").append(
                    Component.translatable(anvil.isModified() ? "item.immersivesmithing.workpiece"
                            : "hud.immersivesmithing.anvil.blank").withColor(0xFFFFFF)));
            if (anvil.getMaterial() != null) {
                out.add(label("hud.immersivesmithing.anvil.material").append(materialName(anvil.getMaterial())));
            }
        } else {
            out.add(label("hud.immersivesmithing.anvil.content")
                    .append(anvil.getResult().getHoverName().copy().withColor(0xFFFFFF)));
        }
        out.add(HeatBar.line(HeatBar.metal(anvil.getAlloy(), t, anvil.hasWorkpiece()
                ? HeatBar.forgeMarks(anvil.getAlloy()) : HeatBar.marks(anvil.getResult(), anvil.getAlloy()))));

        if (anvil.hasWorkpiece()) {
            // прогресс по шаблону
            anvil.getTargetRecipe().ifPresent(r -> out.add(label("hud.immersivesmithing.anvil.template")
                    .append(r.value().result().getHoverName().copy().withColor(0xFFFFFF))));
            float progress = anvil.getProgress();
            if (progress >= 0) {
                int pct = Math.round(progress * 100);
                out.add(label("hud.immersivesmithing.anvil.progress").append(value(bar(progress) + " " + pct + "%",
                        pct >= 100 ? 0x55FF55 : VALUE)));
            }
            // можно ли ковать и сколько до остывания
            com.immersivesmithing.smithing.Alloy metal = anvil.getAlloy();
            if (t >= metal.forgeBest()) {
                out.add(Component.translatable("hud.immersivesmithing.anvil.forge_wide").withStyle(ChatFormatting.GREEN));
            } else if (t >= metal.forgeMin()) {
                out.add(Component.translatable("hud.immersivesmithing.anvil.forge_narrow").withStyle(ChatFormatting.YELLOW));
            } else {
                out.add(Component.translatable("hud.immersivesmithing.anvil.too_cold").withStyle(ChatFormatting.RED));
            }
        } else {
            ItemStack result = anvil.getResult();
            if (ToolParts.isFinished(result) && ToolParts.canTemper(result)) {
                addTemperLines(out, result, t);
            }
        }
        if (anvil.getScale() > 0) {
            out.add(label("hud.immersivesmithing.anvil.scale")
                    .append(value(anvil.getScale() + "/" + com.immersivesmithing.smithing.Scale.MAX, 0xC8925A)));
        }
        addFlux(out, anvil.getFlux());
        addDebris(out, anvil, "anvil");
        return out;
    }

    /**
     * Штукофен: топливо и сколько ему гореть, жар горна шкалой (риски — предел горна и температура рецепта), тяга мехов,
     * шихта и ход плавки, расплав в горне, запечённый ифритовый уголь; подсказки — что делать дальше.
     */
    private static List<Component> bloomeryLines(com.immersivesmithing.block.entity.BloomeryTapBlockEntity b) {
        List<Component> out = new ArrayList<>();
        out.add(Component.literal("    ").append(Component.translatable("hud.immersivesmithing.bloomery.title")));
        if (!b.isFormed()) {
            out.add(Component.translatable("hud.immersivesmithing.bloomery.not_formed").withStyle(ChatFormatting.RED));
            return out;
        }
        // топливо: сколько углей и сколько ещё гореть
        int fuel = b.getBurnLeft();
        if (fuel > 0) {
            out.add(FuelLine.of(b.isLit(), b.isBlazing(), b.getFuelPieces()));
        } else {
            out.add(Component.translatable("hud.immersivesmithing.forge.no_fuel").withStyle(ChatFormatting.RED));
        }
        // жар горна: риска — предел горна сейчас, золотая — сколько нужно шихте
        var recipe = com.immersivesmithing.smithing.Bloomery.recipe(b.getCharge());
        List<HeatBar.Mark> marks = new ArrayList<>();
        if (b.isLit()) marks.add(new HeatBar.Mark(b.getCap(), b.getCap(), HeatBar.CAP));
        if (recipe != null) marks.add(new HeatBar.Mark(recipe.temperature(), recipe.temperature(), HeatBar.TARGET));
        out.add(HeatBar.line(HeatBar.furnace(b.getTemperature(), marks)));
        if (b.isLit() && b.getAir() > 0.02F) {
            out.add(label("hud.immersivesmithing.bloomery.air").append(value(Math.round(b.getAir() * 100) + "%", 0x9FD8FF)));
        }
        // шихта и ход плавки
        if (!b.getCharge().isEmpty()) {
            MutableComponent c = label("hud.immersivesmithing.bloomery.charge");
            boolean first = true;
            for (ItemStack s : b.getCharge()) {
                if (!first) c.append(Component.literal(", ").withColor(GRAY));
                c.append(Component.literal(s.getCount() + "× ").withColor(VALUE)).append(s.getHoverName().copy().withColor(0xFFFFFF));
                first = false;
            }
            out.add(c);
            if (recipe == null) {
                out.add(Component.translatable("hud.immersivesmithing.bloomery.charge_wait").withColor(GRAY));
            } else {
                Component what = recipe.molten()
                        ? Component.translatable("hud.immersivesmithing.bloomery.makes_molten",
                        Component.translatable("hud.immersivesmithing.part.material." + recipe.alloy().id()),
                        com.immersivesmithing.smithing.Crucible.ingotsText(recipe.amount()))
                        : Component.translatable("hud.immersivesmithing.bloomery.makes_coal", recipe.amount());
                out.add(label("hud.immersivesmithing.bloomery.makes").append(what.copy().withColor(0xFFFFFF)));
                float p = b.getMeltProgress();
                if (p > 0) {
                    out.add(label("hud.immersivesmithing.bloomery.progress").append(value(bar(p) + " " + Math.round(p * 100) + "%", VALUE)));
                } else if (recipe.temperature() > b.getCap() || !b.isLit()) {
                    out.add(Component.translatable(b.isLit() ? "hud.immersivesmithing.bloomery.need_heat"
                            : "hud.immersivesmithing.bloomery.need_fire").withStyle(ChatFormatting.GOLD));
                }
            }
        }
        // расплав
        if (b.getMolten() > 0) {
            out.add(label("hud.immersivesmithing.bloomery.molten").append(Component.translatable("hud.immersivesmithing.bloomery.molten_value",
                    Component.translatable("hud.immersivesmithing.part.material." + b.getAlloy().id()),
                    com.immersivesmithing.smithing.Crucible.ingotsText(b.getMolten())).withColor(0xFFFFFF)));
            out.add(Component.translatable(b.isLiquid() ? "hud.immersivesmithing.bloomery.tap_ready"
                    : "hud.immersivesmithing.bloomery.solid").withStyle(b.isLiquid() ? ChatFormatting.GREEN : ChatFormatting.GOLD));
        }
        if (b.getBaked() > 0) {
            out.add(Component.translatable("hud.immersivesmithing.bloomery.baked", b.getBaked()).withStyle(ChatFormatting.GREEN));
        }
        // что дальше
        if (!b.isLit()) {
            out.add(Component.translatable(fuel > 0 ? "hud.immersivesmithing.forge.light_it" : "hud.immersivesmithing.forge.add_coal")
                    .withColor(fuel > 0 ? 0xFFAA33 : GRAY));
        } else if (b.getCharge().isEmpty() && b.getMolten() == 0) {
            out.add(Component.translatable("hud.immersivesmithing.bloomery.add_charge").withColor(GRAY));
        }
        return out;
    }

    /** Мусор: засыпано — красным «работать нельзя», немного — серая подсказка. */
    private static void addDebris(List<Component> out, com.immersivesmithing.block.entity.Sweepable s, String what) {
        // «засыпано» показывает отдельная табличка с линией к поверхности (DirtyHint) — здесь не дублируем
        if (s.isDirty()) return;
        if (s.getDebris() > 0) {
            out.add(Component.translatable("hud.immersivesmithing." + what + ".debris").withColor(0x9A8A7A));
        }
    }

    /** Известные металлы (по id предмета: iron_blank, iron_ingot, iron_pickaxe_head… → «Железо»). */
    private static final String[] METALS = {"mithril", "adamantium", "netherite", "iron", "gold", "copper", "steel", "bronze", "tin", "silver",
            "lead", "nickel", "zinc", "brass", "aluminum", "titanium"};

    /** Материал — именно металл, а не название предмета; незнакомый — название предмета. */
    static MutableComponent materialName(net.minecraft.world.item.Item item) {
        String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath();
        for (String metal : METALS) {
            if (path.contains(metal)) {
                return Component.translatable("material.immersivesmithing." + metal).withColor(0xFFFFFF);
            }
        }
        return new ItemStack(item).getHoverName().copy().withColor(0xFFFFFF);
    }

    /** Полоска прогресса из 10 делений. */
    static String bar(float progress) {
        int filled = Math.round(Math.max(0, Math.min(1, progress)) * 10);
        return "■".repeat(filled) + "□".repeat(10 - filled);
    }

    private static MutableComponent label(String key) {
        return Component.literal(" ").append(Component.translatable(key)).append(" ").withColor(GRAY);
    }

    /** Металл посыпан бурой: сколько ещё в горне он защищён от окалины. */
    private static void addFlux(List<Component> out, int ticks) {
        if (ticks <= 0) return;
        out.add(Component.translatable("hud.immersivesmithing.flux").withColor(0xE8E8E0));
    }

    private static MutableComponent value(String text, int color) {
        return Component.literal(text).withColor(color);
    }

    /** Насколько нагрето до нужного каления — шкалой (подсказки не пишут ни время, ни градусы). */
    private static MutableComponent heatBar(float t, float target) {
        float p = (t - com.immersivesmithing.smithing.Heat.AMBIENT) / Math.max(1, target - com.immersivesmithing.smithing.Heat.AMBIENT);
        return value(bar(p), VALUE);
    }
}