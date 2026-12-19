package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ImmersiveSmithing.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = CREATIVE_TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.immersivesmithing"))
                    .icon(() -> ModItems.SMITHING_HAMMER.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        // книга и снаряжение кузнеца
                        output.accept(ModItems.SMITHING_GUIDE.get());
                        output.accept(ModItems.MITHRIL_GUIDE.get());
                        output.accept(ModItems.ADAMANTIUM_GUIDE.get());
                        output.accept(ModItems.SMITHING_APRON.get());
                        output.accept(ModItems.SMITHING_GLOVES.get());
                        // ручной инструмент
                        output.accept(ModItems.SMITHING_HAMMER.get());
                        output.accept(ModItems.SMITHING_TONGS.get());
                        output.accept(ModItems.WIRE_BRUSH.get());
                        output.accept(ModItems.BROOM.get());
                        output.accept(ModItems.POLISHING_STONE.get());
                        for (var kit : ModItems.REPAIR_KITS) output.accept(kit.get());
                        // станции кузницы — по ходу работы
                        output.accept(ModItems.SMITHING_FORGE.get());
                        output.accept(ModItems.BELLOWS.get());
                        output.accept(ModItems.SMITHING_ANVIL.get());
                        output.accept(ModItems.FLUX_JAR.get());
                        output.accept(ModItems.MORTAR.get());
                        output.accept(ModItems.QUENCH_BARREL.get());
                        output.accept(ModItems.QUENCH_TUB.get());
                        output.accept(ModItems.ASSEMBLY_TABLE.get());
                        output.accept(ModItems.COOLING_RACK.get());
                        output.accept(ModItems.TOOL_RACK.get());
                        // плавка и литьё
                        output.accept(ModItems.MELTING_FURNACE.get());
                        output.accept(ModItems.FIREBRICK_MASONRY.get());
                        output.accept(ModItems.FIREBRICK_WALL.get());
                        output.accept(ModItems.CASTING_STAND.get());
                        output.accept(ModItems.RAW_CRUCIBLE.get());
                        output.accept(ModItems.CRUCIBLE.get());
                        output.accept(ModItems.RAW_QUARTZ_CRUCIBLE.get());
                        output.accept(ModItems.QUARTZ_CRUCIBLE.get());
                        // руда и сырьё
                        output.accept(ModItems.MITHRIL_ORE.get());
                        output.accept(ModItems.DEEPSLATE_MITHRIL_ORE.get());
                        output.accept(ModItems.RAW_MITHRIL.get());
                        output.accept(ModItems.IRON_ORE_DUST.get());
                        output.accept(ModItems.MITHRIL_ORE_DUST.get());
                        output.accept(ModItems.MITHRIL_DUST.get());
                        output.accept(ModItems.ADAMANTIUM_DUST.get());
                        output.accept(ModItems.MITHRIL_INGOT.get());
                        output.accept(ModItems.ADAMANTIUM_INGOT.get());
                        output.accept(ModItems.IRON_SCRAP.get());
                        output.accept(ModItems.MITHRIL_SCRAP.get());
                        output.accept(ModItems.ADAMANTIUM_SCRAP.get());
                        // топливо и материалы для печей
                        output.accept(ModItems.BLAZE_COAL.get());
                        output.accept(ModItems.COAL_DUST.get());
                        output.accept(ModItems.FIREBRICK.get());
                        output.accept(ModItems.QUARTZ_DUST.get());
                        output.accept(ModItems.QUARTZ_CLAY.get());
                        // флюсы и порошки
                        output.accept(ModItems.BORAX.get());
                        output.accept(ModItems.DIAMOND_DUST.get());
                        output.accept(ModItems.PRISMARINE_DUST.get());
                        output.accept(ModItems.OBSIDIAN_DUST.get());
                        output.accept(ModItems.AMETHYST_DUST.get());
                        // закалочные жидкости
                        output.accept(ModItems.OIL_BUCKET.get());
                        for (var liquid : com.immersivesmithing.smithing.Tempering.Medium.values()) {
                            if (liquid.additive != null) output.accept(ModItems.quenchBucket(liquid));
                        }
                        // деревянные формы для отпечатка в литейной форме
                        output.accept(ModItems.SMALL_BLANK_FORM.get());
                        output.accept(ModItems.BLANK_FORM.get());
                        output.accept(ModItems.LARGE_BLANK_FORM.get());
                        // заготовки — по металлам: маленькая, обычная, большая
                        output.accept(ModItems.SMALL_IRON_BLANK.get());
                        output.accept(ModItems.IRON_BLANK.get());
                        output.accept(ModItems.LARGE_IRON_BLANK.get());
                        output.accept(ModItems.SMALL_MITHRIL_BLANK.get());
                        output.accept(ModItems.MITHRIL_BLANK.get());
                        output.accept(ModItems.LARGE_MITHRIL_BLANK.get());
                        output.accept(ModItems.SMALL_ADAMANTIUM_BLANK.get());
                        output.accept(ModItems.ADAMANTIUM_BLANK.get());
                        output.accept(ModItems.LARGE_ADAMANTIUM_BLANK.get());
                        // детали: нешлифованная рядом со шлифованной. TOOL_PARTS — сначала детали инструментов, потом
                        // пластины брони: держаки — сразу после деталей инструментов, а не среди пластин
                        int toolParts = ModItems.IRON_PARTS.size() + ModItems.MITHRIL_PARTS.size() + ModItems.ADAMANTIUM_PARTS.size();
                        for (int i = 0; i < ModItems.TOOL_PARTS.size(); i++) {
                            if (i == toolParts) {
                                output.accept(ModItems.TOOL_HANDLE.get());
                                output.accept(ModItems.SWORD_GRIP.get());
                            }
                            output.accept(ModItems.ROUGH_PARTS.get(i).get());
                            output.accept(ModItems.TOOL_PARTS.get(i).get());
                        }
                        // для брони: сборные пластины, кольчуга, выкройки, подкладки
                        ModItems.UNFORGED_PLATES.forEach(l -> l.forEach(p -> output.accept(p.get())));
                        ModItems.CHAINMAIL_SHEETS.forEach(s -> output.accept(s.get()));
                        ModItems.PADDING_PATTERNS.forEach(p -> output.accept(p.get()));
                        ModItems.PADDINGS.forEach(l -> l.forEach(p -> output.accept(p.get())));
                        // готовые вещи
                        ModItems.MITHRIL_TOOLS.forEach(tool -> output.accept(tool.get()));
                        ModItems.ADAMANTIUM_TOOLS.forEach(tool -> output.accept(tool.get()));
                        ModItems.ARMOR.forEach(armor -> output.accept(armor.get()));
                    })
                    .build());

    private ModCreativeTabs() {}
}
