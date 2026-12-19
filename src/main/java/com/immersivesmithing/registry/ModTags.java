package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Теги вместо жёстких проверок на конкретные предметы: другие моды и датапаки
 * могут добавить свои молоты/клещи/заготовки, просто дописав их в JSON-тег.
 */
public final class ModTags {
    public static final TagKey<Item> HAMMERS = item("hammers");
    public static final TagKey<Item> TONGS = item("tongs");
    /** Что можно положить на наковальню. По умолчанию — все слитки (#c:ingots). */
    public static final TagKey<Item> ANVIL_WORKABLE = item("anvil_workable");
    /** Растопка для горна (бумага, палки) — кладётся перед углём, нужно 4 штуки в любом сочетании. */
    public static final TagKey<Item> KINDLING = item("kindling");

    private static TagKey<Item> item(String name) {
        return TagKey.create(Registries.ITEM, ImmersiveSmithing.id(name));
    }

    private ModTags() {}
}
