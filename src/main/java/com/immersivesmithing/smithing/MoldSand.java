package com.immersivesmithing.smithing;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/** Чем засыпана литейная форма: обычный, красный песок или песок душ (только в него льют адамантий). */
public enum MoldSand {
    SAND("sand", Items.SAND, "block/sand"),
    RED_SAND("red_sand", Items.RED_SAND, "block/red_sand"),
    SOUL_SAND("soul_sand", Items.SOUL_SAND, "block/soul_sand");

    private final String id;
    private final Item item;
    private final ResourceLocation texture;

    MoldSand(String id, Item item, String texture) {
        this.id = id;
        this.item = item;
        this.texture = ResourceLocation.withDefaultNamespace(texture);
    }

    public String id() {
        return id;
    }

    /** Блок песка, которым засыпают и который возвращается лопатой. */
    public Item item() {
        return item;
    }

    public ResourceLocation texture() {
        return texture;
    }

    /** Подходит ли песок для металла. */
    public boolean accepts(Alloy alloy) {
        return !alloy.soulSandOnly || this == SOUL_SAND;
    }

    @Nullable
    public static MoldSand of(ItemStack stack) {
        for (MoldSand s : values()) if (stack.is(s.item)) return s;
        return null;
    }

    @Nullable
    public static MoldSand byId(String id) {
        for (MoldSand s : values()) if (s.id.equals(id)) return s;
        return null;
    }
}
