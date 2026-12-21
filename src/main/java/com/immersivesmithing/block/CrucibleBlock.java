package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.CrucibleBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Тигель (чуть меньше ступки). ПКМ — сцена: засыпать порошки из инвентаря и из банок рядом
 * ({@link com.immersivesmithing.station.CrucibleStation}). Shift + ПКМ пустой рукой — забрать вместе с содержимым
 * (горячий — только клещами). ПКМ пустыми клещами — взять в клещи: так его ставят в горн и на литейную подставку,
 * а клещами с тиглем по верху блока — поставить обратно. Сломанный выпадает с содержимым.
 */
public class CrucibleBlock extends BaseEntityBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public static final MapCodec<CrucibleBlock> CODEC = simpleCodec(CrucibleBlock::new);
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 9, 12);
    /** Куда смотрит носик: при постановке — к игроку. */
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING =
            net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

    public CrucibleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(Waterlog.WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, Waterlog.WATERLOGGED);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        return Waterlog.place(defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()), context);
    }

    @Override
    protected net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return Waterlog.fluid(state);
    }

    @Override
    public <T extends BlockEntity> @Nullable net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type,
                com.immersivesmithing.registry.ModBlockEntities.CRUCIBLE.get(), CrucibleBlock::serverTick);
    }

    /** Вода на горячем тигле (затоплен или натекла сверху) — трескается или резко остывает, расплав застывает. */
    private static void serverTick(Level level, BlockPos pos, BlockState state, CrucibleBlockEntity be) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel server)) return;
        // трескается — трещины растут, потом разваливается
        if (be.isCracking()) {
            be.tickCrack(server);
            return;
        }
        if (level.getGameTime() % 10 != 0 || be.getTemperature() < com.immersivesmithing.smithing.WaterQuench.HOT
                || !com.immersivesmithing.smithing.WaterQuench.wet(level, pos)) return;
        net.minecraft.world.phys.Vec3 at = net.minecraft.world.phys.Vec3.atBottomCenterOf(pos).add(0, 0.4, 0);
        com.immersivesmithing.smithing.WaterQuench.fx(server, at, be.getTemperature());
        float chance = be.isQuartz() ? com.immersivesmithing.smithing.WaterQuench.QUARTZ_BREAK : com.immersivesmithing.smithing.WaterQuench.CLAY_BREAK;
        if (level.random.nextFloat() < chance) {
            be.startCrack();
        } else {
            // уцелел — резко остыл, расплав застыл
            ItemStack item = be.toItem();
            Crucible.Data d = Crucible.of(item);
            item.remove(com.immersivesmithing.registry.ModDataComponents.HEAT.get());
            be.fromItem(Crucible.with(item, new Crucible.Data(d.powders(), d.metal(), false, 0, d.alloy())));
        }
    }

    /** Касание раскалённого тигля на полу — жжёт, как магма, кратно жару (осторожный шаг не спасает). */
    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.Entity entity) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof CrucibleBlockEntity be
                && entity.getBoundingBox().intersects(SHAPE.bounds().move(pos).inflate(0.05))) {
            com.immersivesmithing.smithing.WaterQuench.burnTouch(level, entity, be.getTemperature());
        }
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.Entity entity) {
        if (level.getBlockEntity(pos) instanceof CrucibleBlockEntity be) {
            com.immersivesmithing.smithing.WaterQuench.burnTouch(level, entity, be.getTemperature());
        }
        super.stepOn(level, pos, state, entity);
    }

    /** Под носиком летки собранного штукофена (тигель — перед леткой, на блок ниже): там он стоит без крышки. */
    public static boolean underBloomery(net.minecraft.world.level.BlockGetter level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState s = level.getBlockState(pos.above().relative(d));
            if (s.getBlock() instanceof BloomeryTapBlock && s.getValue(BloomeryTapBlock.FACING) == d.getOpposite()) return true;
        }
        return false;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** Расплав в тигле булькает: под крышкой — глухо, открытый (под леткой штукофена) — громче и с искорками. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof CrucibleBlockEntity be)) return;
        if (be.getData().metal() <= 0 || !Crucible.isLiquid(be.getData(), be.getTemperature())) return;
        boolean open = underBloomery(level, pos);
        if (random.nextInt(6) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, SoundEvents.LAVA_POP, SoundSource.BLOCKS,
                    open ? 0.3F : 0.15F, (open ? 1.1F : 0.8F) + random.nextFloat() * 0.4F, false);
        }
        if (open && random.nextInt(4) == 0) {
            level.addParticle(com.immersivesmithing.registry.ModParticles.EMBER.get(), pos.getX() + 0.4 + random.nextDouble() * 0.2,
                    pos.getY() + 0.5, pos.getZ() + 0.4 + random.nextDouble() * 0.2, 0, 0.03, 0);
        }
    }

    /** Тигель целиком рисует {@link com.immersivesmithing.client.render.CrucibleRenderer} — раскалённым по температуре. */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return canSupportCenter(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        Waterlog.tick(state, level, pos);
        return direction == Direction.DOWN && !canSurvive(state, level, pos)
                ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CrucibleBlockEntity(pos, state);
    }

    /** Пустыми клещами — взять тигель в клещи. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModTags.TONGS) || SmithingTongsItem.isHolding(stack)
                || !(level.getBlockEntity(pos) instanceof CrucibleBlockEntity crucible)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (crucible.isCracking()) return ItemInteractionResult.FAIL; // трескается — уже не взять
        if (!level.isClientSide) {
            SmithingTongsItem.setHeld(stack, crucible.toItem());
            level.removeBlock(pos, false);
            level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 0.8F);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Shift + ПКМ пустой рукой — забрать тигель целиком (если не горячий). */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!player.isShiftKeyDown() || !(level.getBlockEntity(pos) instanceof CrucibleBlockEntity crucible)) {
            return InteractionResult.PASS;
        }
        if (crucible.isCracking()) return InteractionResult.FAIL;
        if (!level.isClientSide) {
            // в перчатках — без вреда до оранжевого каления, горячее обжигает даже в них
            Heat.burnHand(player, crucible.getTemperature());
            ItemHandlerHelper.giveItemToPlayer(player, crucible.toItem());
            level.removeBlock(pos, false);
            level.playSound(null, pos, SoundEvents.DECORATED_POT_HIT, SoundSource.BLOCKS, 0.8F, 1.2F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Поставить тигель-предмет блоком (клещами по верху блока): true — встал. */
    public static boolean place(Level level, BlockPos pos, ItemStack crucible, Direction spout) {
        BlockState state = (com.immersivesmithing.smithing.Crucible.isQuartz(crucible)
                ? com.immersivesmithing.registry.ModBlocks.QUARTZ_CRUCIBLE : com.immersivesmithing.registry.ModBlocks.CRUCIBLE)
                .get().defaultBlockState().setValue(FACING, spout)
                .setValue(Waterlog.WATERLOGGED, level.getFluidState(pos).getType() == net.minecraft.world.level.material.Fluids.WATER);
        if (!level.getBlockState(pos).canBeReplaced() || !state.canSurvive(level, pos)) return false;
        level.setBlock(pos, state, Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof CrucibleBlockEntity be) be.fromItem(crucible);
        level.playSound(null, pos, SoundEvents.DECORATED_POT_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
        return true;
    }
}
