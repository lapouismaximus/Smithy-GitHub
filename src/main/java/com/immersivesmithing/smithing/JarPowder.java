package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModItems;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** Что можно ссыпать в банку: бура, огненный порошок, пыль из ступки (в том числе аметистовая и плачущего обсидиана), глина и кварцевая глина. В одной банке — один вид. */
public enum JarPowder implements StringRepresentable {
    BORAX("borax", ModItems.BORAX),
    BLAZE_POWDER("blaze_powder", () -> Items.BLAZE_POWDER),
    DIAMOND_DUST("diamond_dust", ModItems.DIAMOND_DUST),
    PRISMARINE_DUST("prismarine_dust", ModItems.PRISMARINE_DUST),
    MITHRIL_ORE_DUST("mithril_ore_dust", ModItems.MITHRIL_ORE_DUST),
    COAL_DUST("coal_dust", ModItems.COAL_DUST),
    QUARTZ_DUST("quartz_dust", ModItems.QUARTZ_DUST),
    CLAY("clay", () -> Items.CLAY_BALL),
    QUARTZ_CLAY("quartz_clay", ModItems.QUARTZ_CLAY),
    IRON_ORE_DUST("iron_ore_dust", ModItems.IRON_ORE_DUST),
    AMETHYST_DUST("amethyst_dust", ModItems.AMETHYST_DUST),
    OBSIDIAN_DUST("obsidian_dust", ModItems.OBSIDIAN_DUST);

    private final String name;
    private final Supplier<? extends Item> item;

    JarPowder(String name, Supplier<? extends Item> item) {
        this.name = name;
        this.item = item;
    }

    public Item item() {
        return item.get();
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    @Nullable
    public static JarPowder of(ItemStack stack) {
        if (stack.isEmpty()) return null;
        for (JarPowder p : values()) if (stack.is(p.item())) return p;
        return null;
    }
}
