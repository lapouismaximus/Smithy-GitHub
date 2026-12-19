package com.immersivesmithing.station;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModTags;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.station.StationType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Станция Diegesis для кузнечной наковальни: ПКМ молотом по заготовке — камера подъезжает
 * к наковальне, дальше ковка идёт мышью прямо по 3D-сетке (без GUI).
 * Действия клиента приходят в {@link AnvilStationLogic}, сцена и отрисовка — в client/AnvilScene*.
 */
public final class AnvilStation {
    public static final ResourceLocation ID = ImmersiveSmithing.id("smithing_anvil");

    /** Имена действий клиент → сервер. */
    public static final String ACTION_STRIKE = "strike";
    public static final String ACTION_TARGET = "target";
    /** Инструменты из инвентаря прямо в сцене: проход щёткой по заготовке, взмах веником по наковальне. */
    public static final String ACTION_BRUSH = "brush";
    public static final String ACTION_SWEEP = "sweep";

    private static StationType type;

    private AnvilStation() {}

    public static void register() {
        if (type != null) return;
        type = Diegesis.register(Diegesis.station(ID)
                .block(ModBlocks.SMITHING_ANVIL)
                .scene(ID)
                .openWhen(AnvilStation::canOpen)
                .logic(AnvilStationLogic::new)
                .reach(Stations.REACH)
                .build());
    }

    /**
     * Сцена открывается обычным ПКМ с молотом в руке, если на наковальне лежит заготовка.
     * Shift + ПКМ молотом сцену не открывает — это быстрый удар в мире.
     */
    private static boolean canOpen(Player player, BlockPos pos, BlockState state) {
        return !player.isSecondaryUseActive()
                && player.getMainHandItem().is(ModTags.HAMMERS)
                && player.level().getBlockEntity(pos) instanceof SmithingAnvilBlockEntity anvil
                && anvil.hasWorkpiece();
    }
}
