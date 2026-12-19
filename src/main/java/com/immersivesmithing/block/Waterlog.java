package com.immersivesmithing.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * Общее для кузнечных блоков, которые можно затопить (горн, наковальня, подставки, чан, бочка, печь, тигель):
 * свойство waterlogged, вода при установке в воду, вода течёт дальше.
 */
public final class Waterlog {
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private Waterlog() {}

    /** Состояние при установке: в воде — затоплен. */
    public static BlockState place(BlockState state, BlockPlaceContext ctx) {
        if (state == null) return null;
        return state.setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER);
    }

    public static FluidState fluid(BlockState state) {
        return state.hasProperty(WATERLOGGED) && state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : Fluids.EMPTY.defaultFluidState();
    }

    /** Из updateShape: затопленный блок даёт воде течь дальше. */
    public static void tick(BlockState state, LevelAccessor level, BlockPos pos) {
        if (state.hasProperty(WATERLOGGED) && state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
    }
}
