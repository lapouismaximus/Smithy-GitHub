package com.immersivesmithing.station;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.FluxJarBlock;
import com.immersivesmithing.block.entity.CrucibleBlockEntity;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.JarPowder;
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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * Станция Diegesis для тигля: камера над ним, внизу — порошки из инвентаря и банки рядом (как у ступки).
 * Порошок тянут в тигель (или щёлкают по нему), банку — в тигель: взять из неё один порошок. «Высыпать» — вернуть
 * порошки в инвентарь (пока в тигле нет металла).
 */
public final class CrucibleStation {
    public static final ResourceLocation ID = ImmersiveSmithing.id("crucible");
    public static final String ACTION_PLACE = "place";
    public static final String ACTION_PLACE_JAR = "place_jar";
    public static final String ACTION_TAKE = "take";

    private static StationType type;

    private CrucibleStation() {}

    public static void register() {
        if (type != null) return;
        type = Diegesis.register(Diegesis.station(ID)
                .block(ModBlocks.CRUCIBLE)
                .block(ModBlocks.QUARTZ_CRUCIBLE)
                .scene(ID)
                // Shift + ПКМ — забрать тигель; клещами — взять в клещи; с блоком в руке — поставить блок рядом
                .openWhen((player, pos, state) -> !player.isSecondaryUseActive()
                        && !player.getMainHandItem().is(ModTags.TONGS)
                        && !(player.getMainHandItem().getItem() instanceof BlockItem)
                        && canOpen(player, pos))
                .logic(Logic::new)
                .reach(Stations.REACH)
                .build());
    }

    /** Горячий тигель (горячее, чем можно тронуть рукой) открывают только в кузнечных перчатках. */
    public static boolean canOpen(Player player, BlockPos pos) {
        if (!(player.level().getBlockEntity(pos) instanceof CrucibleBlockEntity c)) return true;
        // крышку снимают только со стороны носика
        BlockState state = c.getBlockState();
        if (state.hasProperty(com.immersivesmithing.block.CrucibleBlock.FACING)) {
            net.minecraft.core.Direction spout = state.getValue(com.immersivesmithing.block.CrucibleBlock.FACING);
            double dx = player.getX() - (pos.getX() + 0.5), dz = player.getZ() - (pos.getZ() + 0.5);
            if (net.minecraft.core.Direction.getNearest(dx, 0, dz) != spout) {
                if (!player.level().isClientSide) {
                    player.displayClientMessage(Component.translatable("message.immersivesmithing.crucible_spout_side"), true);
                }
                return false;
            }
        }
        if (c.getTemperature() < com.immersivesmithing.smithing.Heat.HOT_TO_TOUCH
                || com.immersivesmithing.smithing.Heat.wearsGloves(player)) return true;
        if (!player.level().isClientSide) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.immersivesmithing.crucible_hot_lid"), true);
        }
        return false;
    }

    public static class Logic implements StationLogic {
        public Logic(StationContext context) {}

        @Override
        public void onCustomAction(StationContext station, Player player, String action, CompoundTag data) {
            if (!(station.level() instanceof ServerLevel level)) return;
            BlockPos pos = station.pos();
            if (!(level.getBlockEntity(pos) instanceof CrucibleBlockEntity crucible)) return;
            Crucible.Data d = crucible.getData();
            switch (action) {
                case ACTION_PLACE -> {
                    int inv = data.getInt("inv");
                    if (inv < 0 || inv >= player.getInventory().getContainerSize()) return;
                    ItemStack stack = player.getInventory().getItem(inv);
                    if (stack.isEmpty()) return;
                    if (!Crucible.canAdd(d, stack)) {
                        refuse(player, d, stack);
                        return;
                    }
                    crucible.setData(Crucible.add(d, stack));
                    stack.shrink(1);
                    level.playSound(null, pos, SoundEvents.SAND_PLACE, SoundSource.BLOCKS, 0.5F, 1.3F);
                }
                case ACTION_PLACE_JAR -> {
                    BlockPos jar = BlockPos.of(data.getLong("jar"));
                    if (!MortarStation.isJarNear(level, pos, jar)) return;
                    BlockState js = level.getBlockState(jar);
                    JarPowder powder = FluxJarBlock.powder(js);
                    if (powder == null) return;
                    ItemStack one = new ItemStack(powder.item());
                    if (!Crucible.canAdd(d, one)) {
                        refuse(player, d, one);
                        return;
                    }
                    crucible.setData(Crucible.add(d, FluxJarBlock.takeOne(level, jar, js)));
                }
                case ACTION_TAKE -> {
                    if (d.powders().isEmpty()) return;
                    for (ItemStack s : d.powders()) ItemHandlerHelper.giveItemToPlayer(player, s.copy());
                    crucible.setData(new Crucible.Data(java.util.List.of(), d.metal(), d.molten(), 0, d.alloy()));
                    level.playSound(null, pos, SoundEvents.SAND_HIT, SoundSource.BLOCKS, 0.6F, 1.3F);
                }
                default -> {}
            }
        }

        private static void refuse(Player player, Crucible.Data d, ItemStack stack) {
            String key = d.metal() > 0 ? "message.immersivesmithing.crucible_has_metal"
                    : d.powderCount() >= Crucible.CAPACITY ? "message.immersivesmithing.crucible_full"
                    : Crucible.isIngredient(stack) ? "message.immersivesmithing.crucible_metal_full"
                    : "message.immersivesmithing.crucible_not_powder";
            player.displayClientMessage(Component.translatable(key), true);
        }
    }
}
