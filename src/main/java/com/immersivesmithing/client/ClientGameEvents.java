package com.immersivesmithing.client;

import com.immersivesmithing.client.hud.HeatBar;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import com.immersivesmithing.registry.ModDataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Клиентские события игровой шины. */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class ClientGameEvents {

    /** Над заготовкой рисуем свою подсветку вокселя вместо ванильной рамки блока. */
    @SubscribeEvent
    public static void onRenderHighlight(RenderHighlightEvent.Block event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null
                && mc.level.getBlockEntity(event.getTarget().getBlockPos()) instanceof SmithingAnvilBlockEntity anvil
                && anvil.hasWorkpiece()) {
            event.setCanceled(true);
        }
    }

    /** У горячего металла в подсказке — температура и стадия каления. */
    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (com.immersivesmithing.smithing.Scale.of(event.getItemStack()) > 0) {
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.scale").withColor(0xC8925A));
        }
        int flux = com.immersivesmithing.smithing.Flux.of(event.getItemStack());
        if (flux > 0) {
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.flux", flux / 20).withColor(0xE8E8E0));
        }
        if (com.immersivesmithing.smithing.Crucible.is(event.getItemStack())) {
            var d = com.immersivesmithing.smithing.Crucible.of(event.getItemStack());
            int at = Math.min(1, event.getToolTip().size());
            if (d.metal() > 0) {
                event.getToolTip().add(at, Component.translatable("tooltip.immersivesmithing.crucible_metal",
                        d.alloy().ingot().getDescription(), com.immersivesmithing.smithing.Crucible.ingotsText(d.metal()))
                        .withColor(0xFFC080));
            }
            for (var s : d.powders()) {
                event.getToolTip().add(at, Component.translatable("screen.immersivesmithing.mortar.item",
                        s.getHoverName(), s.getCount()).withColor(0xE8E8E0));
            }
            if (d.isEmpty()) {
                event.getToolTip().add(at, Component.translatable("tooltip.immersivesmithing.jar_empty").withColor(0xA0A0A0));
            }
        }
        if (event.getItemStack().is(com.immersivesmithing.registry.ModItems.FLUX_JAR.get())) {
            var powder = com.immersivesmithing.block.FluxJarBlock.powder(event.getItemStack());
            event.getToolTip().add(Math.min(1, event.getToolTip().size()), powder == null
                    ? Component.translatable("tooltip.immersivesmithing.jar_empty").withColor(0xA0A0A0)
                    : Component.translatable("tooltip.immersivesmithing.flux_jar", powder.item().getDescription(),
                            com.immersivesmithing.block.FluxJarBlock.contents(event.getItemStack()),
                            com.immersivesmithing.block.FluxJarBlock.MAX).withColor(0xE8E8E0));
        }
        if (event.getItemStack().is(com.immersivesmithing.registry.ModItems.BORAX.get())) {
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.borax").withColor(0xA0A0A0));
        }
        // ---- свойства и бонусы: видны с зажатым Shift (у деталей, инструментов, оружия и брони) ----
        ItemStack stack = event.getItemStack();
        java.util.List<Component> details = new java.util.ArrayList<>();
        var rod = stack.get(ModDataComponents.HANDLE_ROD.get());
        var wrap = stack.get(ModDataComponents.GRIP_WRAP.get());
        if (com.immersivesmithing.smithing.Handles.isHandlePart(stack)) {
            rod = com.immersivesmithing.smithing.Handles.rodOf(stack);
            wrap = com.immersivesmithing.smithing.Handles.wrapOf(stack);
        }
        if (rod != null) {
            details.add(Component.translatable("tooltip.immersivesmithing.rod",
                    Component.translatable("handle.immersivesmithing.rod." + rod.getSerializedName())).withColor(0xD8C8A8));
            String bonus = com.immersivesmithing.smithing.Handles.bonusKey(rod);
            if (bonus != null) details.add(Component.literal("  ").append(Component.translatable(bonus)).withColor(0x9FD89F));
        }
        if (wrap != null) {
            boolean onTool = stack.is(com.immersivesmithing.registry.ModItems.TOOL_HANDLE.get())
                    || (!com.immersivesmithing.smithing.Handles.isHandlePart(stack) && !com.immersivesmithing.smithing.Handles.gripped(stack));
            details.add(Component.translatable("tooltip.immersivesmithing.wrap",
                    Component.translatable("handle.immersivesmithing.wrap." + wrap.getSerializedName())).withColor(0xD8C8A8));
            // на собранном инструменте — бонус именно этого инструмента (кроличья шкура у каждого своя)
            String bonus = onTool && !com.immersivesmithing.smithing.Handles.isHandlePart(stack)
                    ? com.immersivesmithing.smithing.Handles.bonusKeyOnTool(wrap, stack)
                    : com.immersivesmithing.smithing.Handles.bonusKey(wrap, onTool);
            if (bonus != null) details.add(Component.literal("  ").append(Component.translatable(bonus)).withColor(0x9FD89F));
        }
        // закалка: у детали — что она даст инструменту, у инструмента — что уже даёт
        com.immersivesmithing.smithing.Tempering.Medium medium = com.immersivesmithing.smithing.Tempering.of(stack);
        boolean isTool = stack.isDamageableItem();
        if (stack.has(ModDataComponents.TEMPER_LAYERS.get())) {
            // сложенная пластина и броня: закалка пластин суммируется, каждая пластина — предмет набора своей жидкости
            details.add(Component.translatable("tooltip.immersivesmithing.plate_layers",
                    Math.round(com.immersivesmithing.smithing.Tempering.layerBonus(stack) * 100)).withColor(0x8FC3E8));
            if (com.immersivesmithing.smithing.ToolParts.smithedArmor(stack) != null) armorSetLines(stack, details);
        } else if (medium != null) {
            // у инструмента — сумма всех закалённых деталей (рабочая часть, гарда, навершие, клин)
            int bonus = Math.round((isTool ? com.immersivesmithing.smithing.Tempering.toolBonus(stack)
                    : com.immersivesmithing.smithing.Tempering.bonus(stack)) * 100);
            // броневая пластина прибавляет прочность элементу брони, а не инструменту
            String key = isTool ? "tooltip.immersivesmithing.tempered_tool"
                    : com.immersivesmithing.smithing.ToolParts.isArmorPlate(stack) ? "tooltip.immersivesmithing.tempered_plate"
                    : "tooltip.immersivesmithing.tempered_part";
            details.add(Component.translatable(key,
                    Component.translatable("hud.immersivesmithing.temper." + com.immersivesmithing.smithing.Tempering.GRADE_NAMES[
                            com.immersivesmithing.smithing.Tempering.grade(stack)]), bonus).withColor(0x8FC3E8));
            details.add(Component.translatable("tooltip.immersivesmithing.quench_liquid", Component.translatable(medium.translationKey())
                    .withColor(0xFF000000 | medium.color | 0x404040)).withColor(0xA0A0A0));
        } else if (isTool && com.immersivesmithing.smithing.Tempering.toolBonus(stack) > 0) {
            // рабочая часть не закалена, но гарда/навершие/клин — да
            details.add(Component.translatable("tooltip.immersivesmithing.tempered_parts",
                    Math.round(com.immersivesmithing.smithing.Tempering.toolBonus(stack) * 100)).withColor(0x8FC3E8));
        } else {
            int anneal = com.immersivesmithing.smithing.Annealing.of(stack);
            if (anneal >= 0) {
                details.add(Component.translatable(
                        "hud.immersivesmithing.anneal." + com.immersivesmithing.smithing.Annealing.NAMES[anneal]).withColor(0xE8C08F));
            }
        }
        // что даёт закалка рабочей части (эффект удара / добычи, резонанс с рукоятью)
        details.addAll(com.immersivesmithing.smithing.ToolQuench.describe(stack));
        // подкладка (у предмета-подкладки и у брони с ней): материал и бонус
        var pad = com.immersivesmithing.smithing.Padding.pieceOf(stack) >= 0 ? com.immersivesmithing.smithing.Padding.ofBase(stack)
                : com.immersivesmithing.smithing.Padding.of(stack);
        if (pad != null) {
            details.add(Component.translatable("tooltip.immersivesmithing.padding", Component.translatable(pad.translationKey()))
                    .withColor(0xD8C8A8));
            details.add(Component.literal("  ").append(Component.translatable(pad.plain()
                    ? "hud.immersivesmithing.part.no_bonus" : pad.bonusKey())).withColor(0x9FD89F));
            // резонанс подкладки с закалкой: у брони — есть ли; иначе — с какими жидкостями
            var liquid = com.immersivesmithing.smithing.Padding.pieceOf(stack) >= 0 ? null
                    : com.immersivesmithing.smithing.Tempering.liquidOf(stack);
            if (pad.resonates(liquid)) {
                details.add(Component.literal("  ").append(Component.translatable("tooltip.immersivesmithing.padding_resonance",
                        liquidName(liquid))).withColor(0xE0B0FF));
            } else {
                Component names = Component.empty();
                var list = pad.resonantLiquids();
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) names = names.copy().append(", ");
                    names = names.copy().append(liquidName(list.get(i)));
                }
                details.add(Component.literal("  ").append(Component.translatable("tooltip.immersivesmithing.padding_resonance.with",
                        names)).withColor(0x908898));
            }
        }
        // замедляющая броня: насколько игрок к ней привык
        if (stack.getItem() instanceof com.immersivesmithing.item.SmithedArmorItem armor && armor.speedPenalty() > 0) {
            float habit = com.immersivesmithing.smithing.ArmorAbilities.Client.habit;
            details.add(Component.translatable("tooltip.immersivesmithing.armor_habit", Math.round(habit * 100),
                    Math.round(habit * com.immersivesmithing.event.ArmorSetEvents.HABIT_MAX * 100)).withColor(0xC8B8A0));
        }
        // штрафы за нешлифованные и незакалённые детали
        details.addAll(com.immersivesmithing.smithing.Crude.describe(stack));
        int wear = stack.getOrDefault(ModDataComponents.WEAR.get(), 0);
        if (wear > 0) details.add(Component.translatable("tooltip.immersivesmithing.wear", wear / 10).withColor(0xFFB070));

        if (stack.has(ModDataComponents.ASSEMBLY.get())) {
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.assembled").withColor(0xA0A0A0));
        }
        // сборные пластины: прошла ли ковку (непрокованную не шлифуют и не ставят в броню)
        if (com.immersivesmithing.smithing.Blanks.isUnforgedPlate(stack.getItem())) {
            int hits = stack.getOrDefault(ModDataComponents.PLATE_HITS.get(), 0);
            if (hits > 0) {
                boolean composite = com.immersivesmithing.registry.ModItems.UNFORGED_PLATES.stream()
                        .anyMatch(l -> stack.is(l.get(1).get()));
                int need = composite ? com.immersivesmithing.block.entity.SmithingAnvilBlockEntity.COMPOSITE_HITS
                        : com.immersivesmithing.block.entity.SmithingAnvilBlockEntity.REINFORCED_HITS;
                event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                        Component.translatable("tooltip.immersivesmithing.plate_hits", hits, need).withColor(0xFFC890));
            }
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.plate_unforged").withColor(0xFFA060));
        } else if (isAssembledPlate(stack)) {
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.plate_forged").withColor(0x9FD89F));
        }
        if (com.immersivesmithing.smithing.ToolParts.isRough(stack)) {
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.rough").withColor(0xA0A0A0));
        }
        if (stack.is(com.immersivesmithing.registry.ModItems.SMITHING_APRON.get())) {
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.smithing_apron").withColor(0xA0A0A0));
        }
        if (stack.getItem() instanceof com.immersivesmithing.item.GuideBookItem) {
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.smithing_guide").withColor(0xA0A0A0));
        }
        if (stack.is(com.immersivesmithing.registry.ModItems.SMITHING_GLOVES.get())) {
            event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                    Component.translatable("tooltip.immersivesmithing.smithing_gloves").withColor(0xA0A0A0));
        }
        if (!details.isEmpty()) {
            int at = Math.min(1, event.getToolTip().size());
            if (net.minecraft.client.gui.screens.Screen.hasShiftDown()) event.getToolTip().addAll(at, details);
            else event.getToolTip().add(at, Component.translatable("tooltip.immersivesmithing.hold_shift").withColor(0x808080));
        }
        // температура — шкалой (HeatBar.onGather), без цифр
    }

    /**
     * Подсказка кованой брони: в набор какой жидкости идёт и с какой силой; если броня надета — сколько деталей
     * этой жидкости на игроке, какие пороги открыты, есть ли пара.
     */
    private static void armorSetLines(ItemStack stack, java.util.List<Component> details) {
        var piece = com.immersivesmithing.smithing.ArmorSets.piece(stack);
        var layers = com.immersivesmithing.smithing.Tempering.layers(stack);
        if (piece == null) {
            com.immersivesmithing.smithing.Tempering.Medium first = layers.isEmpty() ? null : layers.get(0).medium();
            if (first == null) return;
            boolean mixed = layers.stream().anyMatch(l -> l.medium() != first);
            details.add((mixed ? Component.translatable("tooltip.immersivesmithing.armor_set.mixed")
                    : Component.translatable("tooltip.immersivesmithing.armor_set.no_set", liquidName(first))).withColor(0xA08080));
            return;
        }
        details.add(Component.translatable("tooltip.immersivesmithing.armor_set.piece", liquidName(piece.medium()),
                fmt(piece.strength())).withColor(0x9FD89F));
        if (piece.metal() == 0) details.add(Component.literal("  ")
                .append(Component.translatable("tooltip.immersivesmithing.armor_set.iron")).withColor(0xA0A0A0));
        var player = net.minecraft.client.Minecraft.getInstance().player;
        boolean worn = false;
        if (player != null) for (ItemStack s : player.getArmorSlots()) if (s == stack) worn = true;
        var state = worn ? com.immersivesmithing.smithing.ArmorSets.of(player) : null;
        int n = worn ? state.pieces(piece.medium()) : 0;
        // числа бонусов — при силе надетого набора, а если деталь не надета — при силе этой детали
        float s = worn ? state.strength(piece.medium(), 1) : piece.strength();
        if (worn) details.add(Component.literal("  ").append(Component.translatable("tooltip.immersivesmithing.armor_set.worn", n,
                fmt(s))).withColor(0xC8D8C8));
        String key = "tooltip.immersivesmithing.set_bonus." + piece.medium().getSerializedName();
        for (int need : new int[]{com.immersivesmithing.smithing.ArmorSets.FIRST, com.immersivesmithing.smithing.ArmorSets.SECOND}) {
            String v = com.immersivesmithing.smithing.SetBonus.value(piece.medium(), need, s);
            if (v == null) continue;
            details.add(tier(piece.medium(), need, n >= need, Component.translatable(key + "." + need, v)));
        }
        if (com.immersivesmithing.smithing.ArmorSets.CATALYSTS.contains(piece.medium())) {
            // катализатор: своего набора нет — только пары
            Component partners = Component.empty();
            var list = com.immersivesmithing.smithing.ArmorPair.partners(piece.medium());
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) partners = partners.copy().append(", ");
                partners = partners.copy().append(liquidName(list.get(i)));
            }
            details.add(Component.literal("  ").append(Component.translatable("tooltip.immersivesmithing.armor_set.catalyst", partners))
                    .withColor(0xC8B880));
        } else {
            int need = com.immersivesmithing.smithing.ArmorSets.ABILITY;
            details.add(tier(piece.medium(), need, n >= need,
                    Component.translatable(key + ".4", com.immersivesmithing.smithing.SetBonus.abilityArgs(piece.medium(), s))));
        }
        if (!worn) return;
        if (state.hasPair() && (state.pairA() == piece.medium() || state.pairB() == piece.medium())) {
            details.add(Component.literal("  ").append(Component.translatable("tooltip.immersivesmithing.armor_set.pair",
                    liquidName(state.pairA()), liquidName(state.pairB()))).withColor(0xE0C878));
            var pair = state.pair();
            details.add(Component.literal("    ").append(pair == null
                    ? Component.translatable("tooltip.immersivesmithing.pair.none")
                    : Component.translatable(pair.translationKey()).withColor(0xF0D890).append(Component.literal(" — ")
                    .append(Component.translatable("tooltip.immersivesmithing.pair." + pair.name, pair.args(state.pairStrength()))))
            ).withColor(0xC8B880));
        }
    }

    private static Component liquidName(com.immersivesmithing.smithing.Tempering.Medium m) {
        return Component.translatable(m.translationKey()).withColor(0xFF000000 | m.color | 0x404040);
    }

    private static String fmt(float v) {
        return String.format(java.util.Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    /**
     * Ступень набора: открытая — в цвете жидкости и с тем, что она даёт; закрытая — серая, только сколько деталей нужно.
     */
    private static Component tier(com.immersivesmithing.smithing.Tempering.Medium m, int need, boolean on, Component bonus) {
        Component label = Component.translatable("tooltip.immersivesmithing.armor_set.tier", need);
        if (!on) return Component.literal("  ").append(label).withColor(0x707070);
        return Component.literal("  ").append(label).append(": ").append(bonus).withColor(brighter(m.color));
    }

    /** Цвет жидкости, высветленный, чтобы читался на тёмном фоне подсказки. */
    private static int brighter(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        r += (255 - r) * 2 / 5;
        g += (255 - g) * 2 / 5;
        b += (255 - b) * 2 / 5;
        return r << 16 | g << 8 | b;
    }

    /** Усиленная или композитная пластина (нешлифованная или шлифованная) — она прошла ковку. */
    private static boolean isAssembledPlate(ItemStack stack) {
        for (int m = 0; m < com.immersivesmithing.registry.ModItems.METALS.length; m++) {
            for (int k : new int[]{com.immersivesmithing.registry.ModItems.REINFORCED, com.immersivesmithing.registry.ModItems.COMPOSITE}) {
                if (stack.is(com.immersivesmithing.registry.ModItems.ARMOR_PARTS.get(m).get(k).get())
                        || stack.is(com.immersivesmithing.registry.ModItems.ARMOR_ROUGH_PARTS.get(m).get(k).get())) return true;
            }
        }
        return false;
    }

    private ClientGameEvents() {}
}
