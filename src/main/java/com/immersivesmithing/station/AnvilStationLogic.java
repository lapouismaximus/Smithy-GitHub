package com.immersivesmithing.station;

import com.immersivesmithing.block.SmithingAnvilBlock;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity.StrikeResult;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.RhythmForging;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.api.station.StationLogic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Серверная логика станции: проверяет и выполняет удары, смену режима и шаблона. */
public class AnvilStationLogic implements StationLogic {
    /** Когда закрыть сцену после завершения ковки (игровой тик), −1 — не ждём. */
    private long closeAt = -1;

    public AnvilStationLogic(StationContext context) {}

    @Override
    public void onCustomAction(StationContext station, Player player, String action, CompoundTag data) {
        if (!(station.level() instanceof ServerLevel level)
                || !(level.getBlockEntity(station.pos()) instanceof SmithingAnvilBlockEntity anvil)) {
            return;
        }
        ItemStack hammer = player.getMainHandItem();

        switch (action) {
            case AnvilStation.ACTION_STRIKE -> {
                if (!hammer.is(ModTags.HAMMERS) || player.getCooldowns().isOnCooldown(hammer.getItem())) return;
                if (anvil.getMetal() == null) return;
                // засорённая наковальня или заготовка в окалине — молот не бьёт вовсе (даже посреди ковки)
                if (anvil.isDirty()) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.immersivesmithing.anvil_dirty"), true);
                    return;
                }
                if (anvil.getScale() > 0) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.immersivesmithing.scaled"), true);
                    return;
                }
                RhythmForging.Zone[] zones = RhythmForging.Zone.values();
                int zone = data.getInt("zone");
                if (zone < 0 || zone >= zones.length) return;
                StrikeResult result = SmithingAnvilBlock.performStrike(anvil, level, station.pos(), player,
                        hammer, InteractionHand.MAIN_HAND, zones[zone]);
                if (result == StrikeResult.COMPLETED) {
                    // сцену закрываем не сразу — пусть игрок увидит, как заготовка становится деталью
                    closeAt = level.getGameTime() + SmithingAnvilBlockEntity.FADE_TICKS + 6;
                }
            }
            case AnvilStation.ACTION_TARGET -> {
                if (!anvil.hasWorkpiece()) return;
                if (data.contains("id")) {
                    ResourceLocation id = ResourceLocation.tryParse(data.getString("id"));
                    if (id == null || !anvil.setTarget(id)) return;
                } else {
                    anvil.cycleTarget(data.getInt("delta") < 0 ? -1 : 1);
                }
                level.playSound(null, station.pos(), ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.4F, 1.6F);
            }
            case AnvilStation.ACTION_BRUSH -> {
                ItemStack brush = findInInventory(player, s -> s.is(com.immersivesmithing.registry.ModItems.WIRE_BRUSH.get()));
                if (brush.isEmpty() || player.getCooldowns().isOnCooldown(brush.getItem())) return;
                SmithingAnvilBlock.sceneBrush(anvil, level, station.pos(), player, brush);
            }
            case AnvilStation.ACTION_SWEEP -> {
                ItemStack broom = findInInventory(player, s -> s.getItem() instanceof com.immersivesmithing.item.BroomItem);
                if (broom.isEmpty() || player.getCooldowns().isOnCooldown(broom.getItem())) return;
                SmithingAnvilBlock.sceneSweep(anvil, level, station.pos(), player, broom);
            }
            default -> {}
        }
    }

    /** Первый подходящий предмет: сначала руки, потом инвентарь. */
    public static ItemStack findInInventory(Player player, java.util.function.Predicate<ItemStack> test) {
        if (test.test(player.getMainHandItem())) return player.getMainHandItem();
        if (test.test(player.getOffhandItem())) return player.getOffhandItem();
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && test.test(stack)) return stack;
        }
        return ItemStack.EMPTY;
    }

    /** Заготовку сняли (или выковали) — работать больше не с чем, отпускаем игроков. */
    @Override
    public void tick(StationContext station) {
        if (station.isClientSide()) return;
        if (station.level().getBlockEntity(station.pos()) instanceof SmithingAnvilBlockEntity anvil
                && anvil.hasWorkpiece()) {
            closeAt = -1;
            return;
        }
        if (closeAt > 0 && station.level().getGameTime() < closeAt) return;
        closeAt = -1;
        List<Player> users = new ArrayList<>(station.users());
        for (Player user : users) {
            if (user instanceof ServerPlayer sp) Diegesis.close(sp);
        }
    }
}
