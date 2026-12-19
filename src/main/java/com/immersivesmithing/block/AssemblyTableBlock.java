package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.AssemblyTableBlockEntity;
import com.mojang.serialization.MapCodec;
import com.pockyl.diegesis.api.Diegesis;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Верстак сборки инструментов — стол 2 × 1 блока. Главная половина (MAIN) хранит детали, вторая (SIDE) стоит
 * справа от игрока. ПКМ по любой половине — сцена сборки (Diegesis): детали перетаскивают из панели внизу
 * на нужную область стола.
 */
public class AssemblyTableBlock extends BaseEntityBlock {
    public static final MapCodec<AssemblyTableBlock> CODEC = simpleCodec(AssemblyTableBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    public enum Part implements StringRepresentable {
        MAIN("main"), SIDE("side");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /**
     * Столешница (верх Y 16) и ножки только по внешним углам стола: у главной половины — с её стороны,
     * у второй — со своей; на стыке ножек нет, стол выглядит одним. Форма — по {@link Part} и повороту.
     */
    private static final java.util.Map<Direction, VoxelShape[]> SHAPES = new java.util.EnumMap<>(Direction.class);

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            SHAPES.put(facing, new VoxelShape[]{
                    Shapes.or(Block.box(0, 13, 0, 16, 16, 16), leg(facing, 12, 1), leg(facing, 12, 12)),
                    Shapes.or(Block.box(0, 13, 0, 16, 16, 16), leg(facing, 1, 1), leg(facing, 1, 12))});
        }
    }

    /** Ножка 3 × 3 в (x, z) модели «на север», повёрнутая, как блок с этим facing (y-поворот блокстейта). */
    private static VoxelShape leg(Direction facing, double x, double z) {
        double x0 = x, z0 = z;
        for (int i = 0; i < (facing.get2DDataValue() + 2) % 4; i++) { // north 0 поворотов, east 1, south 2, west 3
            double nx = 16 - (z0 + 3);
            z0 = x0;
            x0 = nx;
        }
        return Block.box(x0, 0, z0, x0 + 3, 13, z0 + 3);
    }

    public AssemblyTableBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, Part.MAIN));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    /** Куда от главной половины стоит вторая: вправо от игрока, смотрящего на стол. */
    public static Direction sideDir(Direction facing) {
        return facing.getCounterClockWise();
    }

    /**
     * Огоньки свечей в правом дальнем углу стола (рисует их AssemblyTableRenderer): фитили трёх ванильных свечей
     * в пикселях сцены главной половины — {x, y над столешницей, z}.
     */
    private static final float[][] CANDLE_FLAMES = {
            // фитили свечей кованого подсвечника (модель assembly_candelabra, масштаб 0,7, середина в (−12, 12))
            {-12 + (6.0F - 8) * 0.7F, 13.4F * 0.7F, 12 + (6.0F - 8) * 0.7F},
            {-12 + (10.0F - 8) * 0.7F, 11.4F * 0.7F, 12 + (6.5F - 8) * 0.7F},
            {-12 + (8.0F - 8) * 0.7F, 14.9F * 0.7F, 12 + (9.5F - 8) * 0.7F}};

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (state.getValue(PART) != Part.MAIN) return;
        Direction facing = state.getValue(FACING);
        for (float[] f : CANDLE_FLAMES) {
            net.minecraft.world.phys.Vec3 at = com.immersivesmithing.smithing.AnvilGeometry.localToWorld(
                    new net.minecraft.world.phys.Vec3(f[0] / 16.0, (16 + f[1]) / 16.0, f[2] / 16.0), facing)
                    .add(pos.getX(), pos.getY(), pos.getZ());
            // как у ванильной свечи: огонёк всегда, иногда — дымок и потрескивание
            float r = random.nextFloat();
            if (r < 0.3F) level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, at.x, at.y, at.z, 0, 0, 0);
            if (r < 0.17F) {
                level.playLocalSound(at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.CANDLE_AMBIENT,
                        net.minecraft.sounds.SoundSource.BLOCKS, 1.0F + random.nextFloat(), random.nextFloat() * 0.7F + 0.3F, false);
            }
            level.addParticle(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 0, 0, 0);
        }
    }

    public static BlockPos mainPos(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.MAIN ? pos : pos.relative(sideDir(state.getValue(FACING)).getOpposite());
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection().getOpposite();
        BlockPos side = context.getClickedPos().relative(sideDir(facing));
        Level level = context.getLevel();
        if (!level.getBlockState(side).canBeReplaced(context) || !level.getWorldBorder().isWithinBounds(side)) return null;
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) {
            level.setBlock(pos.relative(sideDir(state.getValue(FACING))), state.setValue(PART, Part.SIDE), Block.UPDATE_ALL);
        }
    }

    /** В креативе вторая половина убирается без выпадения (как у дверей): иначе она разваливалась и роняла стол. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.player.Player player) {
        if (!level.isClientSide && player.isCreative()) {
            Direction toOther = state.getValue(PART) == Part.MAIN ? sideDir(state.getValue(FACING))
                    : sideDir(state.getValue(FACING)).getOpposite();
            BlockPos other = pos.relative(toOther);
            BlockState o = level.getBlockState(other);
            if (o.is(this) && o.getValue(PART) != state.getValue(PART)) {
                // без обновления формы соседей: иначе ломаемая половина «разваливается» (updateShape) — и выпадает
                // предметом даже в креативе
                level.setBlock(other, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, other, Block.getId(o));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Без второй половины стол разваливается. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        Direction toOther = state.getValue(PART) == Part.MAIN ? sideDir(state.getValue(FACING))
                : sideDir(state.getValue(FACING)).getOpposite();
        if (direction == toOther && (!neighbor.is(this) || neighbor.getValue(PART) == state.getValue(PART))) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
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
        return SHAPES.get(state.getValue(FACING))[state.getValue(PART) == Part.MAIN ? 0 : 1];
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.MAIN ? new AssemblyTableBlockEntity(pos, state) : null;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof AssemblyTableBlockEntity table) {
            for (ItemStack stack : table.takeAll()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, stack);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    // Сцену сборки открывает Diegesis с любой половины (см. AssemblyStation): у правой камера сдвинута.
}
