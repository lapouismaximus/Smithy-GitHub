package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.CastingStandBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Литейная подставка со встроенной формой (1 блок; слитки остужают на отдельной подставке для остывания). Наверху, в рамке на оси, — тигель носиком назад (от FACING); за ним,
 * на основании у заднего края блока, — деревянная рамка формы с песком. Тигель наклоняется назад и льёт из носика
 * вниз, в отпечаток.
 * <ul>
 *     <li>тигель в руке / клещами с тиглем — поставить тигель; пустыми клещами — снять (горячий тоже);</li>
 *     <li>пустой рукой — разлить один слиток; Shift + ПКМ (или ПКМ, когда лить нечего) — снять остывший тигель;</li>
 *     <li>песком — засыпать форму, любым слитком — отпечаток, лопатой — высыпать песок;</li>
 *     <li>по форме (нижняя часть блока) пустыми клещами или рукой — вынуть отлитый слиток.</li>
 * </ul>
 */
public class CastingStandBlock extends BaseEntityBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public static final MapCodec<CastingStandBlock> CODEC = simpleCodec(CastingStandBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /**
     * Форма (пиксели блока, перед — Z 0) — за тиглем, до заднего края: песок внутри рамки X 3.5..12.5, Z 5.5..15,
     * от Y 1.5 до {@link #SAND_TOP}; отпечаток — 8 × 8 с центром (8, {@link #IMPRINT_Z}) — под носиком наклонённого
     * тигля, на {@link #DEPTH} глубже.
     */
    public static final float SAND_X0 = 3.5F, SAND_X1 = 12.5F, SAND_Z0 = 5.5F, SAND_Z1 = 15.0F,
            SAND_FLOOR = 1.5F, SAND_TOP = 4.0F, DEPTH = 0.5F, IMPRINT_Z = 9.5F;
    /** Ниже этой высоты (пиксели) клик — по форме, выше — по тиглю. */
    private static final double MOLD_HIT_Y = 7.0 + 4.0;
    /**
     * Подставка стоит на плите из гладкого камня высотой {@code BASE} пикселей (как подставка для остывания): все
     * координаты этого класса и рендера — над плитой, в мир их переводят прибавкой BASE по Y.
     */
    public static final float BASE = 4.0F;
    /**
     * Форма по деталям (основание, рамка формы, ножки, перекладины, зона тигля в держателе, крышка), повёрнутая по
     * FACING: так луч упирается в то, на что наведён, — в слиток в форме или в тигель.
     */
    private static final java.util.Map<Direction, VoxelShape> SHAPES = new java.util.EnumMap<>(Direction.class);

    static {
        double[][] parts = {
                {0, 0, 0.25, 15.5, 1, 16}, {2.5, 1, 4.5, 13.5, 4.5, 16},
                {1, 1, 1, 2.5, 12, 2.5}, {13.5, 1, 1, 15, 12, 2.5}, {1, 1, 7.5, 2.5, 12, 9}, {13.5, 1, 7.5, 15, 12, 9},
                {1, 12, 1, 2.5, 13, 9}, {13.5, 12, 1, 15, 13, 9},
                {3.25, 9, 0.25, 12.75, 16, 9.75}, {3.75, 1, 0.25, 12.25, 9.5, 1.75}};
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int steps = (facing.get2DDataValue() + 2) % 4; // north 0, east 1, south 2, west 3 — как y-поворот блокстейта
            VoxelShape shape = Shapes.empty();
            for (double[] b : parts) {
                double x0 = b[0], z0 = b[2], x1 = b[3], z1 = b[5];
                for (int i = 0; i < steps; i++) {
                    double nx0 = 16 - z1, nx1 = 16 - z0;
                    z0 = x0;
                    z1 = x1;
                    x0 = nx0;
                    x1 = nx1;
                }
                shape = Shapes.or(shape, Block.box(x0, b[1] + 4, z0, x1, Math.min(16, b[4] + 4), z1));
            }
            shape = Shapes.or(shape, Block.box(0, 0, 0, 16, 4, 16)); // каменная плита
            SHAPES.put(facing, shape.optimize());
        }
    }
    public CastingStandBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(Waterlog.WATERLOGGED, false));
    }

    /** Наступил на подставку с раскалённым тиглем или отливкой — жжёт, как магма, кратно жару. */
    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.Entity entity) {
        if (level.getBlockEntity(pos) instanceof CastingStandBlockEntity stand) {
            com.immersivesmithing.smithing.WaterQuench.burnFeet(level, entity, stand.hottest());
        }
        super.stepOn(level, pos, state, entity);
    }

    @Override
    protected net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return Waterlog.fluid(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        Waterlog.tick(state, level, pos);
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    /** Где от основной части решётка: справа от игрока, смотрящего на подставку спереди (локальный −X). */
    public static Direction sideDir(Direction facing) {
        return facing.getCounterClockWise();
    }

    /** Пиксели блока (локальные: перед — Z 0, −X — к решётке) точки в мире. */
    public static float[] local(BlockState state, BlockPos pos, net.minecraft.world.phys.Vec3 p) {
        Direction f = state.getValue(FACING), l = sideDir(f);
        double dx = (p.x - pos.getX() - 0.5) * 16, dz = (p.z - pos.getZ() - 0.5) * 16;
        return new float[]{(float) (8 - (dx * l.getStepX() + dz * l.getStepZ())),
                (float) (8 - (dx * f.getStepX() + dz * f.getStepZ()))};
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, Waterlog.WATERLOGGED);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        // форма с песком (у заднего края, против FACING) — к игроку
        return Waterlog.place(defaultBlockState().setValue(FACING, context.getHorizontalDirection()), context);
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

    /** Расплав в тигле на подставке булькает: глухие хлопки пузырей и изредка — искорка с поверхности. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof CastingStandBlockEntity stand) || stand.getCrucible().isEmpty()) return;
        if (!Crucible.isLiquid(stand.getData(), stand.getTemperature())) return;
        if (random.nextInt(6) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, SoundEvents.LAVA_POP, SoundSource.BLOCKS,
                    0.25F, 1.1F + random.nextFloat() * 0.4F, false);
        }
        if (random.nextInt(4) == 0) {
            level.addParticle(com.immersivesmithing.registry.ModParticles.EMBER.get(), pos.getX() + 0.4 + random.nextDouble() * 0.2,
                    pos.getY() + 0.75, pos.getZ() + 0.4 + random.nextDouble() * 0.2, 0, 0.03, 0);
        }
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CastingStandBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, ModBlockEntities.CASTING_STAND.get(), CastingStandBlockEntity::serverTick);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof CastingStandBlockEntity stand) {
            double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
            if (!stand.getCrucible().isEmpty()) Containers.dropItemStack(level, x, pos.getY() + 0.8, z, stand.take());
            ItemStack ingot = stand.takeIngot();
            if (!ingot.isEmpty()) Containers.dropItemStack(level, x, pos.getY() + 0.3, z, ingot);
            if (stand.hasSand()) Containers.dropItemStack(level, x, pos.getY() + 0.3, z, new ItemStack(stand.getSand().item()));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** Клик по форме (низ блока за крышкой), а не по тиглю. */
    private static boolean atMold(BlockState state, BlockPos pos, BlockHitResult hit) {
        return (hit.getLocation().y - pos.getY()) * 16 < MOLD_HIT_Y && local(state, pos, hit.getLocation())[1] > 4.3F;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CastingStandBlockEntity stand)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (stand.isPouring()) return ItemInteractionResult.CONSUME;
        // тигель в руке: подставка пуста — поставить; занята — как пустой рукой (снять / разлить)
        if (Crucible.is(stack)) {
            if (!stand.getCrucible().isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) {
                stand.put(stack);
                stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
                level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.8F, 0.8F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // форма: песок, отпечаток, лопата
        com.immersivesmithing.smithing.MoldSand sandType = com.immersivesmithing.smithing.MoldSand.of(stack);
        if (sandType != null && !stand.hasSand()) {
            if (!level.isClientSide) {
                stack.consume(1, player);
                stand.setSand(sandType);
                level.playSound(null, pos, SoundEvents.SAND_PLACE, SoundSource.BLOCKS, 1.0F, 0.9F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // отпечаток: любым слитком или деревянной формой заготовки (маленькой, обычной, большой) — в масштабе
        // предмета, как на наковальне. Отпечаток держится, сколько ни лей; другой формой — сменить, веником — стереть
        Item formShape = com.immersivesmithing.smithing.Blanks.formShape(stack.getItem());
        if (stack.is(Tags.Items.INGOTS) || formShape != null) {
            if (!level.isClientSide) {
                if (!stand.hasSand()) msg(player, "mold_no_sand");
                else if (stand.hasMetal()) msg(player, "mold_full");
                else {
                    stand.imprint(formShape != null ? formShape : stack.getItem());
                    level.playSound(null, pos, SoundEvents.SAND_HIT, SoundSource.BLOCKS, 1.0F, 0.8F);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // веником по песку — стереть отпечаток
        if (stack.getItem() instanceof com.immersivesmithing.item.BroomItem && stand.hasSand() && stand.getImprint() != null
                && !stand.hasMetal()) {
            if (!level.isClientSide) {
                stand.clearImprint();
                stack.hurtAndBreak(1, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
                level.playSound(null, pos, SoundEvents.BRUSH_SAND, SoundSource.BLOCKS, 1.0F, 1.0F);
                if (level instanceof net.minecraft.server.level.ServerLevel server) {
                    var p = hit.getLocation();
                    server.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                                    net.minecraft.core.particles.ParticleTypes.BLOCK, Block.byItem(stand.getSand().item()).defaultBlockState()),
                            p.x, p.y + 0.05, p.z, 10, 0.15, 0.02, 0.15, 0.05);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.canPerformAction(ItemAbilities.SHOVEL_DIG) && stand.hasSand() && !stand.hasMetal()) {
            if (!level.isClientSide) {
                ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(stand.getSand().item()));
                stand.setSand(null);
                level.playSound(null, pos, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!stack.is(ModTags.TONGS)) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;

        ItemStack held = SmithingTongsItem.getHeld(stack);
        if (!held.isEmpty()) {
            if (!Crucible.is(held)) return ItemInteractionResult.FAIL;
            if (!level.isClientSide) {
                if (!stand.getCrucible().isEmpty()) msg(player, "stand_occupied");
                else {
                    stand.put(held);
                    SmithingTongsItem.setHeld(stack, ItemStack.EMPTY);
                    level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.8F, 0.8F);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // пустые клещи: по форме (или тигля нет) — слиток, иначе — тигель
        boolean ingot = stand.hasMetal() && (atMold(state, pos, hit) || stand.getCrucible().isEmpty());
        if (!ingot && stand.getCrucible().isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            if (ingot) {
                if (!stand.isSolid()) msg(player, "mold_liquid");
                else {
                    ItemStack cast = stand.takeIngot();
                    SmithingTongsItem.setHeld(stack, cast);
                    if (player instanceof net.minecraft.server.level.ServerPlayer sp) com.immersivesmithing.advancement.SmithingAdvancements.cast(sp, cast);
                    level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
                }
            } else {
                SmithingTongsItem.setHeld(stack, stand.take());
                level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 0.9F);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Пустой рукой: слиток из формы, разливка, снять тигель. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CastingStandBlockEntity stand)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (stand.isPouring()) return InteractionResult.CONSUME;
        // по форме (или тигля нет) — вынуть слиток
        if (stand.hasMetal() && (atMold(state, pos, hit) || stand.getCrucible().isEmpty())) {
            if (!stand.isSolid()) msg(player, "mold_liquid");
            else {
                Heat.burnHand(player, stand.getMoldTemperature());
                ItemStack cast = stand.takeIngot();
                if (player instanceof net.minecraft.server.level.ServerPlayer sp) com.immersivesmithing.advancement.SmithingAdvancements.cast(sp, cast);
                ItemHandlerHelper.giveItemToPlayer(player, cast);
                level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
            }
            return InteractionResult.CONSUME;
        }
        if (stand.getCrucible().isEmpty()) {
            msg(player, "stand_empty");
            return InteractionResult.CONSUME;
        }
        Crucible.Data data = stand.getData();
        // Shift + ПКМ — снять тигель; без Shift — тоже снять, если лить нечего
        if (player.isShiftKeyDown() || data.metal() <= 0) {
            Heat.burnHand(player, stand.getTemperature());
            ItemHandlerHelper.giveItemToPlayer(player, stand.take());
            level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
            return InteractionResult.CONSUME;
        }
        if (!Crucible.isLiquid(data, stand.getTemperature())) {
            msg(player, "stand_solid");
            return InteractionResult.CONSUME;
        }
        if (!stand.canPour()) {
            msg(player, !stand.hasSand() ? "mold_no_sand" : stand.hasMetal() ? "mold_full" : "mold_no_imprint");
            return InteractionResult.CONSUME;
        }
        // адамантий — только в песок душ
        if (!stand.getSand().accepts(data.alloy())) {
            msg(player, "mold_needs_soul_sand");
            return InteractionResult.CONSUME;
        }
        // на отпечаток нужно столько металла: слиток и заготовка — слиток, маленькая — половина
        if (data.metal() < stand.getCasting().halves) {
            msg(player, "stand_not_enough_metal");
            return InteractionResult.CONSUME;
        }
        stand.startPour();
        return InteractionResult.CONSUME;
    }

    private static void msg(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.immersivesmithing." + key), true);
    }
}
