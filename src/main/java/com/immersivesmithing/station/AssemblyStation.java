package com.immersivesmithing.station;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.AssemblyTableBlock;
import com.immersivesmithing.block.entity.AssemblyTableBlockEntity;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.smithing.ToolParts;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.api.station.StationLogic;
import com.pockyl.diegesis.api.station.StationType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * Станция Diegesis для верстака сборки: камера над столом, детали перетаскиваются из панели внизу
 * на области стола; кнопка «Собрать». Готовый инструмент, брошенный на пустой стол, разбирается на детали.
 */
public final class AssemblyStation {
    public static final ResourceLocation ID = ImmersiveSmithing.id("assembly_table");
    /** Положить деталь из инвентаря: {inv — слот инвентаря, zone — область стола}. */
    public static final String ACTION_PLACE = "place";
    /** Забрать деталь со стола: {zone}. */
    public static final String ACTION_TAKE = "take";
    public static final String ACTION_ASSEMBLE = "assemble";
    /** Положить собранный инструмент из инвентаря в средний слот стола: {inv}. */
    public static final String ACTION_PUT_TOOL = "put_tool";
    /** Разобрать инструмент из среднего слота. */
    public static final String ACTION_DISASSEMBLE = "disassemble";
    /** Переложить деталь по столу: {zone, x, z}. */
    public static final String ACTION_MOVE = "move";
    /** Починить набором из инвентаря то, что лежит в середине стола: {inv}. */
    public static final String ACTION_REPAIR = "repair";

    private static StationType type;

    private AssemblyStation() {}

    public static void register() {
        if (type != null) return;
        type = Diegesis.register(Diegesis.station(ID)
                .block(ModBlocks.ASSEMBLY_TABLE)
                // с какой половины ни открой — сцена от главной: камера сразу над серединой стола
                .anchor((level, pos, state) -> state.is(ModBlocks.ASSEMBLY_TABLE.get())
                        ? AssemblyTableBlock.mainPos(pos, state) : pos)
                .scene(ID)
                .openWhen((player, pos, state) -> !player.isSecondaryUseActive())
                .logic(Logic::new)
                .reach(Stations.REACH)
                .build());
    }

    public static class Logic implements StationLogic {
        public Logic(StationContext context) {}

        @Override
        public void onCustomAction(StationContext station, Player player, String action, CompoundTag data) {
            if (!(station.level() instanceof ServerLevel level)) return;
            // сцену могли открыть с любой половины стола — детали хранит главная
            AssemblyTableBlockEntity table = tableAt(level, station.pos());
            if (table == null) return;
            BlockPos pos = table.getBlockPos();
            if (table.isBusy()) return; // детали ещё летят
            switch (action) {
                case ACTION_PLACE -> {
                    // деталь бросили на стол в точку {x, z}: место в рецепте стол выбирает сам
                    int inv = data.getInt("inv");
                    if (inv < 0 || inv >= player.getInventory().getContainerSize()) return;
                    ItemStack stack = player.getInventory().getItem(inv);
                    if (stack.isEmpty()) return;
                    // сколько штук несли (колесом при перетаскивании); без числа — вся ячейка
                    int count = data.contains("count") ? Math.max(1, Math.min(stack.getCount(), data.getInt("count")))
                            : stack.getCount();
                    String refusal = table.placeAnywhere(stack.copyWithCount(count), data.getFloat("x"), data.getFloat("z"),
                            data.contains("onto") ? data.getInt("onto") : -1);
                    if (refusal != null) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing." + refusal), true);
                        table.refused();
                        return;
                    }
                    // материал подкладки ложится стопкой — сколько нужно по выкройке
                    stack.shrink(table.placedCount());
                    level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.6F, 1.4F);
                }
                case ACTION_TAKE -> {
                    ItemStack out = data.contains("count") ? table.take(data.getInt("zone"), data.getInt("count"))
                            : table.take(data.getInt("zone"));
                    if (out.isEmpty()) return;
                    ItemHandlerHelper.giveItemToPlayer(player, out);
                    level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.6F, 1.3F);
                }
                case ACTION_ASSEMBLE -> {
                    ItemStack tool = table.assemble();
                    if (tool.isEmpty()) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.assembly_incomplete"), true);
                        return;
                    }
                    level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.8F, 1.0F);
                }
                case ACTION_PUT_TOOL -> {
                    int inv = data.getInt("inv");
                    if (inv < 0 || inv >= player.getInventory().getContainerSize()) return;
                    ItemStack tool = player.getInventory().getItem(inv);
                    if (!AssemblyTableBlockEntity.canDisassemble(tool)) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.disassemble_cannot"), true);
                        return;
                    }
                    if (!table.isEmpty()) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.disassemble_busy"), true);
                        return;
                    }
                    if (table.putTool(tool, data.contains("x") ? data.getFloat("x") : Float.NaN,
                            data.contains("z") ? data.getFloat("z") : Float.NaN)) {
                        tool.shrink(1);
                        level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.6F, 1.1F);
                    }
                }
                case ACTION_MOVE -> {
                    int zone = data.getInt("zone");
                    if (data.contains("count") && zone >= 0 && zone < AssemblyTableBlockEntity.ZONES
                            && data.getInt("count") < table.get(zone).getCount()) {
                        // часть стопки — отделить и положить туда, куда бросили
                        String refusal = table.split(zone, data.getInt("count"), data.getFloat("x"), data.getFloat("z"),
                                data.contains("onto") ? data.getInt("onto") : -1);
                        if (refusal != null) {
                            player.displayClientMessage(Component.translatable("message.immersivesmithing." + refusal), true);
                            table.refused();
                            return;
                        }
                        level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.5F, 1.5F);
                        return;
                    }
                    if (table.move(data.getInt("zone"), data.getFloat("x"), data.getFloat("z"))) {
                        level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.5F, 1.5F);
                    }
                }
                case ACTION_REPAIR -> {
                    int inv = data.getInt("inv");
                    if (inv < 0 || inv >= player.getInventory().getContainerSize()) return;
                    ItemStack kit = player.getInventory().getItem(inv);
                    String refusal = table.repair(kit, player);
                    if (refusal != null) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing." + refusal), true);
                        table.refused();
                        return;
                    }
                    player.displayClientMessage(com.immersivesmithing.item.RepairKitItem.doneMessage(table.getResult()), true);
                    level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.8F, 1.2F);
                    level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.3F, 1.6F);
                }
                case ACTION_DISASSEMBLE -> {
                    if (table.disassemble()) {
                        level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.6F, 0.7F);
                    }
                }
                default -> {}
            }
        }
    }

    /** Главная половина стола по любой его половине. */
    @org.jetbrains.annotations.Nullable
    public static AssemblyTableBlockEntity tableAt(net.minecraft.world.level.Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!state.is(ModBlocks.ASSEMBLY_TABLE.get())) return null;
        return level.getBlockEntity(AssemblyTableBlock.mainPos(pos, state)) instanceof AssemblyTableBlockEntity t ? t : null;
    }

    /** Подходит ли предмет для панели деталей сцены (детали для сборки и собранные инструменты). */
    public static boolean usable(ItemStack stack) {
        // непрокованные пластины тоже видны — стол объяснит, что их сперва куют
        // выкройки и материал подкладок (кольчужное полотно) — тоже
        return ToolParts.role(stack) != null || AssemblyTableBlockEntity.canDisassemble(stack)
                || stack.getItem() instanceof com.immersivesmithing.item.RepairKitItem
                || com.immersivesmithing.smithing.Padding.isPattern(stack)
                || com.immersivesmithing.smithing.Padding.fromMaterial(stack) != null
                || com.immersivesmithing.smithing.Blanks.isUnforgedPlate(stack.getItem());
    }
}
