package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.ToolRackBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.registry.ModTags;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Доска для инструментов — вешается на стену; на ней 4 крючка. Кузнечным инструментом (молот, пустые клещи, щётка,
 * веник, полировальный камень) — повесить на крючок под курсором (занят — на ближайший свободный); пустой рукой —
 * снять инструмент под курсором. Инструменты висят в обычном размере предмета.
 */
public class ToolRackBlock extends BaseEntityBlock {
    public static final MapCodec<ToolRackBlock> CODEC = simpleCodec(ToolRackBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** Доска (локально: перед — −Z, стена — Z 16). */
    public static final float BOARD_Y0 = 10, BOARD_Y1 = 14, BOARD_Z0 = 14.5F;
    /** Крючки: X по местам, высота. */
    public static final float[] HOOK_X = {2.5F, 6.5F, 10.5F, 14.5F};
    public static final float HOOK_Y = 12.0F;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction f : Direction.Plane.HORIZONTAL) {
            int steps = (f.get2DDataValue() + 2) % 4;
            double x0 = 0, z0 = BOARD_Z0 - 1.5, x1 = 16, z1 = 16;
            for (int i = 0; i < steps; i++) {
                double nx0 = 16 - z1, nx1 = 16 - z0;
                z0 = x0;
                z1 = x1;
                x0 = nx0;
                x1 = nx1;
            }
            SHAPES.put(f, Block.box(x0, 2, z0, x1, BOARD_Y1, z1));
        }
    }

    public ToolRackBlock(Properties properties) {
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
        Direction face = context.getClickedFace();
        if (face.getAxis().isVertical()) face = context.getHorizontalDirection().getOpposite();
        BlockState state = defaultBlockState().setValue(FACING, face);
        return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        Direction f = state.getValue(FACING);
        BlockPos wall = pos.relative(f.getOpposite());
        return level.getBlockState(wall).isFaceSturdy(level, wall, f);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        return direction == state.getValue(FACING).getOpposite() && !canSurvive(state, level, pos)
                ? Blocks.AIR.defaultBlockState() : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ToolRackBlockEntity(pos, state);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ToolRackBlockEntity rack) {
            for (int i = 0; i < ToolRackBlockEntity.HOOKS; i++) {
                if (!rack.get(i).isEmpty()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, rack.take(i));
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** Кузнечный инструмент, который можно повесить. */
    public static boolean hangable(ItemStack stack) {
        if (stack.is(ModTags.TONGS)) return SmithingTongsItem.getHeld(stack).isEmpty();
        return stack.is(ModTags.HAMMERS) || stack.is(ModItems.WIRE_BRUSH.get()) || stack.is(ModItems.BROOM.get())
                || stack.is(ModItems.POLISHING_STONE.get()) || stack.is(net.minecraft.world.item.Items.FLINT_AND_STEEL);
    }

    /** Крючок под курсором. */
    private static int hookAt(BlockState state, BlockPos pos, BlockHitResult hit) {
        float x = CastingStandBlock.local(state, pos, hit.getLocation())[0];
        return Math.max(0, Math.min(ToolRackBlockEntity.HOOKS - 1, (int) (x / 4)));
    }

    /** Ближайший к i крючок, свободный (free) или занятый; −1 — нет. */
    private static int nearest(ToolRackBlockEntity rack, int i, boolean free) {
        for (int d = 0; d < ToolRackBlockEntity.HOOKS; d++) {
            for (int j : new int[]{i - d, i + d}) {
                if (j >= 0 && j < ToolRackBlockEntity.HOOKS && rack.get(j).isEmpty() == free) return j;
            }
        }
        return -1;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!hangable(stack) || !(level.getBlockEntity(pos) instanceof ToolRackBlockEntity rack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        int hook = nearest(rack, hookAt(state, pos, hit), true);
        if (hook < 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            rack.put(hook, stack);
            stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
            level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.6F, 1.3F);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof ToolRackBlockEntity rack)) return InteractionResult.PASS;
        int hook = nearest(rack, hookAt(state, pos, hit), false);
        if (hook < 0) return InteractionResult.PASS;
        if (!level.isClientSide) {
            ItemHandlerHelper.giveItemToPlayer(player, rack.take(hook));
            level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.6F, 1.3F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
