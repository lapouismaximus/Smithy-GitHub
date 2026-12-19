package com.immersivesmithing.item;

import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Какие инструменты висят на петлях фартука. Общий код для сервера (он пишет их в фартук, чтобы видели другие игроки)
 * и для рендера фартука.
 */
public enum ApronTools {
    HAMMER("tool_hammer", s -> s.is(ModTags.HAMMERS)),
    // на поясе только пустые клещи: с заготовкой их «отложили», металл на бедре не висит
    TONGS("tool_tongs", s -> s.is(ModTags.TONGS) && SmithingTongsItem.getHeld(s).isEmpty()),
    BRUSH("tool_brush", s -> s.is(ModItems.WIRE_BRUSH.get())),
    BROOM("tool_broom", s -> s.is(ModItems.BROOM.get())),
    STONE("tool_stone", s -> s.is(ModItems.POLISHING_STONE.get()));

    public final String bone;
    private final Predicate<ItemStack> matches;

    ApronTools(String bone, Predicate<ItemStack> matches) {
        this.bone = bone;
        this.matches = matches;
    }

    public static ApronTools of(String bone) {
        for (ApronTools t : values()) if (t.bone.equals(bone)) return t;
        return null;
    }

    /** Инструмент этого вида из инвентаря игрока — не тот, что в руках; {@link ItemStack#EMPTY}, если нет. */
    public ItemStack find(Player player) {
        ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
        for (ItemStack s : player.getInventory().items) {
            if (s.isEmpty() || s == main || s == off || !matches.test(s)) continue;
            return s;
        }
        return ItemStack.EMPTY;
    }

    /** Что висит на этой петле у игрока, как это записано в его фартуке (для чужих игроков на клиенте). */
    public ItemStack fromApron(Player player) {
        ItemContainerContents tools = player.getItemBySlot(EquipmentSlot.LEGS).get(ModDataComponents.APRON_TOOLS.get());
        if (tools == null || tools.getSlots() <= ordinal()) return ItemStack.EMPTY;
        return tools.getStackInSlot(ordinal());
    }

    /** Сервер: записать в надетый фартук, что на нём висит; рассылается, только если что-то поменялось. */
    public static void sync(Player player) {
        ItemStack apron = player.getItemBySlot(EquipmentSlot.LEGS);
        if (!(apron.getItem() instanceof SmithingApronItem)) return;
        List<ItemStack> list = new ArrayList<>();
        for (ApronTools t : values()) list.add(t.find(player).copyWithCount(1));
        ItemContainerContents now = ItemContainerContents.fromItems(list);
        if (!now.equals(apron.get(ModDataComponents.APRON_TOOLS.get()))) apron.set(ModDataComponents.APRON_TOOLS.get(), now);
    }
}
