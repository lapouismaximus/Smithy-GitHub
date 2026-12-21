package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.BellowsBlockEntity;
import com.immersivesmithing.block.entity.Blowable;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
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
import org.jetbrains.annotations.Nullable;

/**
 * Кузнечные мехи. Ставятся вплотную к горну (сопло — в сторону FACING, при установке само поворачивается
 * к соседнему горну). ПКМ — качок, не чаще раза в секунду: обдув горна плавно растёт и потом плавно спадает
 * (см. {@link Blowable#blow}). Верхняя доска и кожа рисуются {@code BellowsRenderer}
 * и плавно сжимаются при качке.
 */
public class BellowsBlock extends BaseEntityBlock {
    public static final MapCodec<BellowsBlock> CODEC = simpleCodec(BellowsBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 10, 15);

    public BellowsBlock(Properties properties) {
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
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BellowsBlockEntity(pos, state);
    }

    /** Соплом к горну, если он рядом; иначе — от игрока. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (canHook(context.getLevel(), context.getClickedPos(), d)
                    || bloomerySocket(context.getLevel(), context.getClickedPos(), d)) {
                facing = d;
                break;
            }
        }
        return defaultBlockState().setValue(FACING, facing);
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
        return SHAPE;
    }

    /**
     * Можно ли подключить мехи, стоящие в pos, к соседу в стороне d: горн — с любой стороны, плавильная печь —
     * кроме передней (там закладывают уголь), фурма штукофена — кроме передней стороны (там ставят тигель).
     */
    public static boolean canHook(Level level, BlockPos pos, Direction d) {
        BlockPos at = pos.relative(d);
        BlockEntity be = level.getBlockEntity(at);
        if (be instanceof com.immersivesmithing.block.entity.MeltingFurnaceBlockEntity) {
            return d.getOpposite() != level.getBlockState(at).getValue(MeltingFurnaceBlock.FACING);
        }
        if (be instanceof com.immersivesmithing.block.entity.BloomeryTuyereBlockEntity) {
            var tap = bloomeryOver(level, at);
            return tap != null && d.getOpposite() != tap.getBlockState().getValue(BloomeryTapBlock.FACING);
        }
        return be instanceof Blowable;
    }

    /** Гладкий камень подставки собранного штукофена, к которому можно приставить мехи (не спереди). */
    private static boolean bloomerySocket(Level level, BlockPos pos, Direction d) {
        BlockPos base = pos.relative(d);
        if (!level.getBlockState(base).is(net.minecraft.world.level.block.Blocks.SMOOTH_STONE)) return false;
        var tap = bloomeryOver(level, base);
        return tap != null && d.getOpposite() != tap.getBlockState().getValue(BloomeryTapBlock.FACING);
    }

    /** Поставили: сразу соединяемся с соседом (у штукофена в подставке появляется фурма). */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide && !old.is(this)) forgeOf(level, pos, state);
    }

    /** Горн или плавильная печь, в которые дуют мехи: перед соплом, иначе любые соседние. */
    @Nullable
    public static Blowable forgeOf(Level level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        if (canHook(level, pos, facing)) return (Blowable) level.getBlockEntity(pos.relative(facing));
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!canHook(level, pos, d)) continue;
            if (!level.isClientSide) level.setBlock(pos, state.setValue(FACING, d), UPDATE_ALL); // соплом к нему
            return (Blowable) level.getBlockEntity(pos.relative(d));
        }
        // приставлены к подставке собранного штукофена — пробивают в гладком камне фурму (отверстие с соплом)
        if (!level.isClientSide) {
            Direction first = state.getValue(FACING);
            for (Direction d : java.util.List.of(first, first.getClockWise(), first.getCounterClockWise(), first.getOpposite())) {
                BlockPos base = pos.relative(d);
                if (!bloomerySocket(level, pos, d)) continue;
                level.setBlock(base, com.immersivesmithing.registry.ModBlocks.BLOOMERY_TUYERE.get().defaultBlockState()
                        .setValue(BloomeryTuyereBlock.FACING, d.getOpposite()), UPDATE_ALL);
                level.playSound(null, base, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 0.8F, 0.9F);
                if (state.getValue(FACING) != d) level.setBlock(pos, state.setValue(FACING, d), UPDATE_ALL); // соплом в фурму
                if (level.getBlockEntity(base) instanceof Blowable forge) return forge;
            }
        }
        return null;
    }

    /** Собранный штукофен, в подставку которого (кроме середины) входит блок base. */
    @Nullable
    private static com.immersivesmithing.block.entity.BloomeryTapBlockEntity bloomeryOver(Level level, BlockPos base) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (level.getBlockEntity(base.offset(dx, 1, dz)) instanceof com.immersivesmithing.block.entity.BloomeryTapBlockEntity t
                    && t.isFormed() && t.inRing(base)) return t;
        }
        return null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        Blowable forge = forgeOf(level, pos, state);
        if (forge == null) {
            player.displayClientMessage(Component.translatable("message.immersivesmithing.bellows_no_forge"), true);
            return InteractionResult.CONSUME;
        }
        // не чаще раза в секунду: мехи ещё распрямляются — клик просто не срабатывает
        if (!forge.canPump()) return InteractionResult.CONSUME;
        if (!forge.blow()) {
            player.displayClientMessage(Component.translatable("message.immersivesmithing.bellows_cold"), true);
            return InteractionResult.CONSUME;
        }
        if (level.getBlockEntity(pos) instanceof BellowsBlockEntity bellows) bellows.pumped();
        level.playSound(null, pos, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.BLOCKS, 0.35F,
                1.5F + level.random.nextFloat() * 0.2F);
        if (level instanceof ServerLevel server) {
            BlockPos f = forge.blowPos();
            // качок — пачка искорок жара из углей; у штукофена — по всей шахте
            boolean bloomery = forge instanceof com.immersivesmithing.block.entity.BloomeryTuyereBlockEntity
                    || forge instanceof com.immersivesmithing.block.entity.BloomeryTapBlockEntity;
            var ember = com.immersivesmithing.registry.ModParticles.EMBER.get();
            if (bloomery) server.sendParticles(ember, f.getX() + 0.5, f.getY() + 2.2, f.getZ() + 0.5, 24, 0.22, 1.6, 0.22, 0.06);
            else server.sendParticles(ember, f.getX() + 0.5, f.getY() + 0.75, f.getZ() + 0.5, 14, 0.2, 0.04, 0.2, 0.05);
        }
        level.playSound(null, forge.blowPos(), SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.25F, 0.6F);
        return InteractionResult.CONSUME;
    }
}
