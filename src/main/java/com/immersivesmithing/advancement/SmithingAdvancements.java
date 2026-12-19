package com.immersivesmithing.advancement;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.smithing.Alloy;
import com.immersivesmithing.smithing.ArmorSets;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolParts;
import net.minecraft.core.registries.Registries;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Достижения, которые открывают главы книг. Почти все шаги видны по тому, что у игрока в инвентаре и в клещах
 * (раз в секунду): выкованная, отожжённая, отшлифованная, закалённая деталь, собранная вещь, раскалённая заготовка,
 * расплав в тигле, надетый набор. Розжиг горна и отливка ловятся там, где они происходят.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class SmithingAdvancements {
    private SmithingAdvancements() {}

    public static final DeferredRegister<CriterionTrigger<?>> TRIGGERS = DeferredRegister.create(Registries.TRIGGER_TYPE, ImmersiveSmithing.MODID);
    public static final DeferredHolder<CriterionTrigger<?>, SmithingStepTrigger> STEP = TRIGGERS.register("smithing_step", SmithingStepTrigger::new);

    /** Как часто осматривать инвентарь, тиков. */
    private static final int SCAN_PERIOD = 20;

    public static void step(ServerPlayer player, String step) {
        STEP.get().trigger(player, step);
    }

    /** Горн разожгли (огнивом по растопке или огненным порошком по углю). */
    public static void forgeLit(ServerPlayer player) {
        step(player, "forge_lit");
    }

    /** Из формы литейной подставки вынули отливку. */
    public static void cast(ServerPlayer player, ItemStack cast) {
        if (cast.isEmpty()) return;
        step(player, "cast");
        if (Alloy.of(cast.getItem()) == Alloy.ADAMANTIUM) step(player, "cast_adamantium");
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % SCAN_PERIOD != 0) return;
        var inv = player.getInventory();
        for (List<ItemStack> list : List.of(inv.items, inv.armor, inv.offhand)) {
            for (ItemStack s : list) {
                if (s.isEmpty()) continue;
                inspect(player, s);
                if (s.getItem() instanceof SmithingTongsItem) {
                    ItemStack held = SmithingTongsItem.getHeld(s);
                    if (!held.isEmpty()) inspect(player, held);
                }
            }
        }
        ArmorSets.State sets = ArmorSets.of(player);
        for (ArmorSets.Entry e : sets.sets().values()) {
            if (e.pieces() >= ArmorSets.FIRST) {
                step(player, "set2");
                break;
            }
        }
        if (sets.hasPair()) step(player, "pair");
    }

    private static void inspect(ServerPlayer player, ItemStack s) {
        // раскалённая заготовка (или поковка) — до ковочного жара своего металла
        Alloy blank = Alloy.of(s.getItem());
        if (blank == null && s.has(ModDataComponents.WORKPIECE.get())) blank = Alloy.of(s);
        if (blank != null && Heat.of(s, player.level()) >= blank.forgeMin()) step(player, "heated");

        // расплав мифрила или адамантия — его дают только плавильная печь и штукофен
        if (Crucible.is(s)) {
            Crucible.Data d = Crucible.of(s);
            if (d.molten() && d.metal() > 0 && d.alloy() != Alloy.IRON) step(player, "furnace_melt");
            return;
        }

        boolean part = ToolParts.isPart(s);
        int[] armor = ToolParts.smithedArmor(s);
        boolean assembled = s.has(ModDataComponents.ASSEMBLY.get()) || armor != null;
        if (!part && !assembled) return;
        Alloy metal = armor != null ? armorMetal(armor[0]) : Alloy.metal(s.getItem());

        if (ToolParts.isRough(s)) {
            step(player, "forged");
            if (metal == Alloy.MITHRIL) step(player, "forged_mithril");
        }
        if (part && s.has(ModDataComponents.ANNEAL.get())) step(player, "annealed");
        if (ToolParts.isPolished(s)) step(player, "polished");

        Tempering.Medium medium = medium(s);
        if (medium != null) {
            step(player, "quenched");
            if (medium != Tempering.Medium.WATER && medium != Tempering.Medium.OIL) step(player, "special_quench");
            if (metal == Alloy.ADAMANTIUM && ArmorSets.affinity(medium, 2)) step(player, "native_adamantium");
        }
        if (assembled) {
            step(player, "assembled");
            if (metal == Alloy.MITHRIL) step(player, "assembled_mithril");
            else if (metal == Alloy.ADAMANTIUM) step(player, "assembled_adamantium");
        }
    }

    /** Металл кованой брони по номеру: 0 железо, 1 мифрил, 2 адамантий. */
    private static Alloy armorMetal(int m) {
        return m == 1 ? Alloy.MITHRIL : m == 2 ? Alloy.ADAMANTIUM : Alloy.IRON;
    }

    /** Жидкость закалки: детали и инструмента — своя, брони — первого слоя. */
    @Nullable
    private static Tempering.Medium medium(ItemStack s) {
        Tempering.Medium m = Tempering.of(s);
        if (m != null) return m;
        var layers = Tempering.layers(s);
        return layers.isEmpty() ? null : layers.get(0).medium();
    }
}
