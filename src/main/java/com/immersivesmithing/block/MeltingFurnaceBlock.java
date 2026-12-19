package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.MeltingFurnaceBlockEntity;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Heat;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Плавильная печь из огнеупорного кирпича — 2 блока в высоту: внизу топка (топливо, огниво), вверху камера с железной
 * дверцей и трубой. Только для тиглей: ПКМ пустой рукой — открыть/закрыть дверцу; клещами с тиглем (или тиглем в
 * руке) при открытой дверце — поставить в камеру, пустыми клещами — достать. Мехи ставят к топке.
 */
public class MeltingFurnaceBlock extends BaseEntityBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public static final MapCodec<MeltingFurnaceBlock> CODEC = simpleCodec(MeltingFurnaceBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public MeltingFurnaceBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(LIT, false).setValue(Waterlog.WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF, LIT, Waterlog.WATERLOGGED);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos above = context.getClickedPos().above();
        Level level = context.getLevel();
        if (above.getY() >= level.getMaxBuildHeight() || !level.getBlockState(above).canBeReplaced(context)) return null;
        return Waterlog.place(defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()), context);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER)
                .setValue(Waterlog.WATERLOGGED, level.getFluidState(pos.above()).getType() == net.minecraft.world.level.material.Fluids.WATER), Block.UPDATE_ALL);
    }

    @Override
    protected net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return Waterlog.fluid(state);
    }

    /**
     * Вода снизу — в нижней (топочной) половине или вплотную к ней сбоку/снизу: печь тухнет.
     */
    public static boolean flooded(Level level, BlockPos lower) {
        if (level.getFluidState(lower).is(net.minecraft.tags.FluidTags.WATER)) return true;
        for (Direction d : Direction.values()) {
            if (d == Direction.UP) continue;
            if (level.getFluidState(lower.relative(d)).is(net.minecraft.tags.FluidTags.WATER)) return true;
        }
        return false;
    }

    /**
     * Верхняя половина — кладка камеры и труба над ней (6 × 6, до 26 пикселей над низом половины, у задней стенки):
     * труба твёрдая, на неё можно запрыгнуть. Нижняя — полный блок.
     */
    private static final java.util.Map<Direction, net.minecraft.world.phys.shapes.VoxelShape> UPPER_SHAPES = new java.util.EnumMap<>(Direction.class);

    static {
        // модель смотрит на север: труба X 5..11, Z 9..15; остальные стороны — поворот блокстейта
        UPPER_SHAPES.put(Direction.NORTH, upper(5, 9, 11, 15));
        UPPER_SHAPES.put(Direction.SOUTH, upper(5, 1, 11, 7));
        UPPER_SHAPES.put(Direction.EAST, upper(1, 5, 7, 11));
        UPPER_SHAPES.put(Direction.WEST, upper(9, 5, 15, 11));
    }

    private static net.minecraft.world.phys.shapes.VoxelShape upper(double x0, double z0, double x1, double z1) {
        return net.minecraft.world.phys.shapes.Shapes.or(net.minecraft.world.phys.shapes.Shapes.block(),
                Block.box(x0, 16, z0, x1, 26, z1));
    }

    @Override
    protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level,
                                                                  BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context) {
        if (state.getValue(HALF) != DoubleBlockHalf.UPPER) return net.minecraft.world.phys.shapes.Shapes.block();
        net.minecraft.world.phys.shapes.VoxelShape shape = UPPER_SHAPES.get(state.getValue(FACING));
        // открытая дверца торчит перед печью — по ней тоже попадает клик (иначе он проходит насквозь к блоку за ней)
        if (level.getBlockEntity(pos.below()) instanceof MeltingFurnaceBlockEntity f && f.isDoorOpen()) {
            shape = net.minecraft.world.phys.shapes.Shapes.or(shape, OPEN_DOOR_SHAPES.get(state.getValue(FACING)));
        }
        return shape;
    }

    /**
     * Открытая дверца (повёрнута на 100° вокруг петли X 3, Z 0 модели, смотрящей на север): полоса X ≈ 0.5..3.8,
     * Z ≈ −10..0 — перед лицевой стороной, Y 2..14 верхней половины.
     */
    private static final java.util.Map<Direction, net.minecraft.world.phys.shapes.VoxelShape> OPEN_DOOR_SHAPES = new java.util.EnumMap<>(Direction.class);

    static {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            net.minecraft.world.phys.Vec3 a = com.immersivesmithing.smithing.AnvilGeometry.localToWorld(
                    new net.minecraft.world.phys.Vec3(0.3 / 16, 2 / 16.0, -10.2 / 16), d);
            net.minecraft.world.phys.Vec3 b = com.immersivesmithing.smithing.AnvilGeometry.localToWorld(
                    new net.minecraft.world.phys.Vec3(3.9 / 16, 14 / 16.0, 0), d);
            OPEN_DOOR_SHAPES.put(d, net.minecraft.world.phys.shapes.Shapes.box(Math.min(a.x, b.x), Math.min(a.y, b.y),
                    Math.min(a.z, b.z), Math.max(a.x, b.x), Math.max(a.y, b.y), Math.max(a.z, b.z)));
        }
    }

    /** Форма открытой дверцы верхней половины, смотрящей в facing (выходит за блок — вперёд). */
    public static net.minecraft.world.phys.shapes.VoxelShape openDoorShape(Direction facing) {
        return OPEN_DOOR_SHAPES.get(facing);
    }

    @Override
    protected net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(BlockState state, net.minecraft.world.level.BlockGetter level,
                                                                           BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context) {
        // дверца — только для клика, не стена
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? UPPER_SHAPES.get(state.getValue(FACING))
                : net.minecraft.world.phys.shapes.Shapes.block();
    }

    /** На верх печи ничего не ставят: там труба (см. {@link com.immersivesmithing.event.FurnaceTopEvents}). */
    public static boolean isFurnaceTop(net.minecraft.world.level.LevelReader level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        return below.getBlock() instanceof MeltingFurnaceBlock && below.getValue(HALF) == DoubleBlockHalf.UPPER;
    }

    /** В креативе вторая половина убирается без выпадения (как у дверей): иначе она разваливалась и роняла печь. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()) {
            BlockPos other = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            BlockState o = level.getBlockState(other);
            if (o.is(this) && o.getValue(HALF) != state.getValue(HALF)) {
                // без обновления формы соседей: иначе ломаемая половина «разваливается» (updateShape) — и выпадает
                // предметом даже в креативе (как было у стола сборки)
                level.setBlock(other, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, other, Block.getId(o));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Без второй половины печь разваливается. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        Waterlog.tick(state, level, pos);
        boolean lower = state.getValue(HALF) == DoubleBlockHalf.LOWER;
        if (direction == (lower ? Direction.UP : Direction.DOWN)
                && (!neighbor.is(this) || neighbor.getValue(HALF) == state.getValue(HALF))) {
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

    /**
     * Горящая топка: огоньки над углями, стреляющие угольки, искорки и дымок, выходящий из устья топки.
     * Угли лежат в топке на 2..11 пикселей вглубь от передней стенки, на ±3 пикселя от середины, на высоте ~4–6 пикселей.
     */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (state.getValue(HALF) != DoubleBlockHalf.LOWER || !state.getValue(LIT)) return;
        Direction front = state.getValue(FACING), side = front.getClockWise();
        java.util.function.BiFunction<Double, Double, double[]> at = (depth, across) -> new double[]{
                pos.getX() + 0.5 + front.getStepX() * (8 - depth) / 16.0 + side.getStepX() * across / 16.0,
                pos.getZ() + 0.5 + front.getStepZ() * (8 - depth) / 16.0 + side.getStepZ() * across / 16.0};
        double coalY = pos.getY() + 5.0 / 16.0;
        // огоньки над углями
        for (int i = 0; i < 2; i++) {
            double[] p = at.apply(2.5 + random.nextDouble() * 8, (random.nextDouble() - 0.5) * 6);
            level.addParticle(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, p[0], coalY + random.nextDouble() * 0.06, p[1],
                    0, 0.006 + random.nextDouble() * 0.006, 0);
        }
        if (random.nextInt(3) == 0) {
            double[] p = at.apply(3 + random.nextDouble() * 7, (random.nextDouble() - 0.5) * 5);
            level.addParticle(net.minecraft.core.particles.ParticleTypes.FLAME, p[0], coalY, p[1], 0, 0.012, 0);
        }
        // стреляющий уголёк
        if (random.nextInt(7) == 0) {
            double[] p = at.apply(3 + random.nextDouble() * 7, (random.nextDouble() - 0.5) * 5);
            level.addParticle(net.minecraft.core.particles.ParticleTypes.LAVA, p[0], coalY, p[1], 0, 0, 0);
        }
        // искорка вылетает из устья
        if (random.nextInt(5) == 0) {
            double[] p = at.apply(1.0, (random.nextDouble() - 0.5) * 4);
            double out = 0.02 + random.nextDouble() * 0.02;
            level.addParticle(com.immersivesmithing.registry.ModParticles.SPARK.get(), p[0], coalY + 0.05, p[1],
                    front.getStepX() * out, 0.03 + random.nextDouble() * 0.03, front.getStepZ() * out);
        }
        // дымок выходит из устья топки и поднимается по стенке
        if (random.nextInt(4) == 0) {
            double[] p = at.apply(0.2, (random.nextDouble() - 0.5) * 4);
            level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, p[0], pos.getY() + 7.0 / 16.0, p[1],
                    front.getStepX() * 0.01, 0.02, front.getStepZ() * 0.01);
        }
        if (random.nextInt(14) == 0) {
            level.playLocalSound(pos.getX() + 0.5, coalY, pos.getZ() + 0.5, net.minecraft.sounds.SoundEvents.FURNACE_FIRE_CRACKLE,
                    SoundSource.BLOCKS, 0.6F, 0.9F + random.nextFloat() * 0.2F, false);
        }
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new MeltingFurnaceBlockEntity(pos, state) : null;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || state.getValue(HALF) != DoubleBlockHalf.LOWER ? null
                : createTickerHelper(type, ModBlockEntities.MELTING_FURNACE.get(), MeltingFurnaceBlockEntity::serverTick);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof MeltingFurnaceBlockEntity furnace
                && !furnace.getContent().isEmpty()) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, furnace.take());
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Nullable
    public static MeltingFurnaceBlockEntity furnace(Level level, BlockPos pos, BlockState state) {
        BlockPos lower = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
        return level.getBlockEntity(lower) instanceof MeltingFurnaceBlockEntity f ? f : null;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        MeltingFurnaceBlockEntity f = furnace(level, pos, state);
        if (f == null || stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        // растопка (бумага, палки) — в негорящую топку, перед углём (в горящую палки идут как топливо)
        if (stack.is(ModTags.KINDLING) && !f.isLit()) {
            if (!level.isClientSide) {
                if (f.addKindling(stack)) {
                    stack.consume(1, player);
                    level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.8F, 0.9F);
                } else {
                    msg(player, f.isSmoldering() ? "forge.smoldering" : "forge.kindling_full");
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // огниво — поджечь растопку (дальше раздувать мехами), как в горне
        if (stack.is(Items.FLINT_AND_STEEL)) {
            if (!level.isClientSide) {
                switch (f.ignite()) {
                    case OK -> {
                        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F,
                                0.9F + level.random.nextFloat() * 0.2F);
                        stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.ignited",
                                SmithingForgeBlockEntity.PUMPS_TO_LIGHT), true);
                    }
                    case LIT -> {
                        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
                        stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                    }
                    case BURNING -> msg(player, f.isLit() ? "furnace_burning" : "forge.smoldering");
                    case NO_KINDLING -> player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.need_kindling",
                            f.getKindling(), SmithingForgeBlockEntity.KINDLING_NEEDED), true);
                    case NO_FUEL, WET -> msg(player, "furnace_no_fuel");
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // ифритовый порошок — разжечь уголь сразу, без растопки и мехов
        if (stack.is(Items.BLAZE_POWDER)) {
            if (!level.isClientSide) {
                switch (f.igniteNow()) {
                    case LIT -> {
                        stack.consume(1, player);
                        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BLAZE_SHOOT, SoundSource.BLOCKS, 0.6F, 1.2F);
                    }
                    case BURNING -> msg(player, f.isLit() ? "furnace_burning" : "forge.smoldering");
                    default -> msg(player, "furnace_no_fuel");
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // тигель: в клещах или в руке
        boolean tongs = stack.is(ModTags.TONGS);
        ItemStack held = tongs ? SmithingTongsItem.getHeld(stack) : stack;
        if (MeltingFurnaceBlockEntity.accepts(held)) {
            if (!level.isClientSide) {
                if (!f.isDoorOpen()) msg(player, "furnace_door_closed");
                else if (!f.getContent().isEmpty()) msg(player, "furnace_occupied");
                else if (f.insert(held)) {
                    if (!tongs) Heat.burnHand(player, Heat.of(held, level));
                    if (tongs) SmithingTongsItem.setHeld(stack, ItemStack.EMPTY);
                    else stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
                    level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.8F, 0.8F);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (tongs && held.isEmpty()) {
            if (f.getContent().isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) {
                if (!f.isDoorOpen()) msg(player, "furnace_door_closed");
                else {
                    SmithingTongsItem.setHeld(stack, f.take());
                    level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 0.9F);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // топливо — в топку
        if (MeltingFurnaceBlockEntity.isFuel(stack)) {
            if (!level.isClientSide) {
                if (!f.canTakeFuel(stack)) {
                    // как в горне: в холодную топку уголь — только на полную растопку
                    player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.need_kindling",
                            f.getKindling(), SmithingForgeBlockEntity.KINDLING_NEEDED), true);
                } else if (f.addFuel(stack)) {
                    ItemStack remainder = stack.getCraftingRemainingItem();
                    stack.consume(1, player);
                    if (!remainder.isEmpty()) net.neoforged.neoforge.items.ItemHandlerHelper.giveItemToPlayer(player, remainder);
                    level.playSound(null, pos, net.minecraft.sounds.SoundEvents.TUFF_PLACE, SoundSource.BLOCKS, 0.7F, 1.3F + level.random.nextFloat() * 0.2F);
                    level.playSound(null, pos, net.minecraft.sounds.SoundEvents.GRAVEL_FALL, SoundSource.BLOCKS, 0.4F, 1.5F);
                } else {
                    msg(player, "furnace_full");
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // дрова, доски и прочее, что горит в обычной печи, — сюда нельзя
        if (SmithingForgeBlockEntity.isWrongFuel(stack)) {
            if (!level.isClientSide) msg(player, "furnace_only_coal");
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // клещами — дверца тоже открывается; остальное — как обычно (поставить блок и т. п.)
        return tongs ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION : ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
    }

    /** Пустой рукой — открыть или закрыть дверцу камеры. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        MeltingFurnaceBlockEntity f = furnace(level, pos, state);
        if (f == null) return InteractionResult.PASS;
        // Shift + пустая рука при открытой дверце: тигель можно вынуть руками (горячий обжигает, см. Heat.burnHand)
        if (player.isShiftKeyDown() && f.isDoorOpen() && !f.getContent().isEmpty()) {
            if (!level.isClientSide) {
                Heat.burnHand(player, f.getContentTemp());
                net.neoforged.neoforge.items.ItemHandlerHelper.giveItemToPlayer(player, f.take());
                level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!level.isClientSide) f.toggleDoor();
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void msg(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.immersivesmithing." + key), true);
    }
}
