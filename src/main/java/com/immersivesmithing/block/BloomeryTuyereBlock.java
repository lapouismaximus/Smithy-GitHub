package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.BloomeryTuyereBlockEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.jetbrains.annotations.Nullable;

/**
 * Фурма штукофена — гладкий камень с железным соплом в подставке печи (вместо блока гладкого камня, кроме середины).
 * К её соплу ставят мехи прямо на землю: воздух идёт снизу в горн.
 */
public class BloomeryTuyereBlock extends BaseEntityBlock {
    public static final MapCodec<BloomeryTuyereBlock> CODEC = simpleCodec(BloomeryTuyereBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public BloomeryTuyereBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BloomeryTuyereBlockEntity(pos, state);
    }
}
