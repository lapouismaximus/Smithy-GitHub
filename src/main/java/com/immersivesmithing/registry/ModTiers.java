package com.immersivesmithing.registry;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.SimpleTier;

/**
 * Материалы инструментов из мифрила и адамантия (для сравнения: железо — 250 / 6 / +2 / 14, алмаз — 1561 / 8 / +3 / 10,
 * незерит — 2031 / 9 / +4 / 15).
 */
public final class ModTiers {
    /** Мифрил: лёгкий и прочный — копает как алмаз, быстрее, но урон чуть ниже; хорошо зачаровывается. */
    public static final Tier MITHRIL = new SimpleTier(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1100, 8.5F, 2.5F, 20,
            () -> Ingredient.of(ModItems.MITHRIL_INGOT.get()));
    /** Адамантий: выше незерита по прочности и скорости, не горит в лаве. */
    public static final Tier ADAMANTIUM = new SimpleTier(BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 2800, 10.0F, 4.5F, 15,
            () -> Ingredient.of(ModItems.ADAMANTIUM_INGOT.get()));

    private ModTiers() {}
}
