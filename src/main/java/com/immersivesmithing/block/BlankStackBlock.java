package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.BlankStackBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Blanks;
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
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Заготовки на блоке — до четырёх стопок, по одной в каждой четверти (как на подставке для остывания), в каждой — до
 * {@link BlankStackBlockEntity#MAX} одного вида: обычные лежат стопкой, маленькие — кучкой насыпью. Ставится Shift + ПКМ
 * заготовкой (в руке или в клещах) по верху блока — в четверть под курсором. Заготовкой — положить в четверть под
 * курсором (не тот вид или полна — в первую подходящую; клещами — и горячую), пустой рукой — снять верхнюю (остывшую),
 * пустыми клещами — снять верхнюю (горячую тоже); Shift + ПКМ пустой рукой — забрать всё (остывшее). Последнюю сняли —
 * блока нет.
 */
public class BlankStackBlock extends BaseEntityBlock {
    public static final MapCodec<BlankStackBlock> CODEC = simpleCodec(BlankStackBlock::new);
    public static final IntegerProperty COUNT = IntegerProperty.create("count", 1, BlankStackBlockEntity.MAX);
    /** Толщина заготовки, пиксели (воксель — полпикселя). */
    public static final float LAYER = 0.5F;
    private static final VoxelShape[] SHAPES = new VoxelShape[BlankStackBlockEntity.MAX + 1];

    static {
        for (int n = 1; n <= BlankStackBlockEntity.MAX; n++) SHAPES[n] = Block.box(1, 0, 1, 15, Math.max(1, n * LAYER + 0.5), 15);
    }

    public BlankStackBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(COUNT, 1));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COUNT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(COUNT)];
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE; // рисует BlankStackRenderer
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BlankStackBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type,
                com.immersivesmithing.registry.ModBlockEntities.BLANK_STACK.get(), BlankStackBlockEntity::serverTick);
    }

    /** Стопка низкая — на неё не столько встают, сколько наступают: жжёт любого, кто ногой в стопке или на ней. */
    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.Entity entity) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof BlankStackBlockEntity be
                && entity.getBoundingBox().intersects(SHAPES[state.getValue(COUNT)].bounds().move(pos).expandTowards(0, 0.1, 0))) {
            com.immersivesmithing.smithing.WaterQuench.burnFeet(level, entity, be.hottest());
        }
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        return direction == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof BlankStackBlockEntity stack) {
            for (ItemStack s : stack.all()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, s.copy());
            stack.clear();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** Заготовка (обычная — стопкой, маленькая — кучкой) — её можно класть на блок. */
    public static boolean stackable(ItemStack stack) {
        return Blanks.isBlank(stack);
    }

    /** Четверть по точке клика: X — 0 / 1 (меньший / больший), Z — + 0 / 2. */
    public static int quarterAt(BlockPos pos, net.minecraft.world.phys.Vec3 at) {
        int x = (at.x - pos.getX()) * 16 < 8 ? 0 : 1;
        int z = (at.z - pos.getZ()) * 16 < 8 ? 0 : 2;
        return x + z;
    }

    /** Новые заготовки на блоке pos (над блоком, по верху которого кликнули) — в четверть q. */
    public static boolean place(Level level, BlockPos pos, ItemStack blank, int q) {
        BlockState state = ModBlocks.BLANK_STACK.get().defaultBlockState();
        if (!level.getBlockState(pos).canBeReplaced() || !state.canSurvive(level, pos)) return false;
        if (!level.isClientSide) {
            level.setBlock(pos, state, Block.UPDATE_ALL);
            if (level.getBlockEntity(pos) instanceof BlankStackBlockEntity be) be.add(q, blank);
            level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.8F, 1.1F);
        }
        return true;
    }

    /** Положить заготовку в четверть под курсором (или первую подходящую); false — некуда. */
    public static boolean add(Level level, BlockPos pos, BlockState state, Player player, ItemStack blank, int under) {
        if (!(level.getBlockEntity(pos) instanceof BlankStackBlockEntity be)) return false;
        int q = be.placeTarget(under, blank);
        if (q < 0) {
            if (!level.isClientSide) msg(player, "stack_full");
            return false;
        }
        if (!level.isClientSide) {
            be.add(q, blank);
            level.setBlock(pos, state.setValue(COUNT, Math.max(1, be.tallest())), Block.UPDATE_ALL);
            level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.8F, 1.0F + be.count(q) * 0.02F);
        }
        return true;
    }

    private static ItemStack takeTop(Level level, BlockPos pos, BlockState state, BlankStackBlockEntity be, int q) {
        ItemStack out = be.takeTop(q);
        if (be.total() == 0) level.removeBlock(pos, false);
        else level.setBlock(pos, state.setValue(COUNT, Math.max(1, be.tallest())), Block.UPDATE_ALL);
        level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
        return out;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof BlankStackBlockEntity be)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        boolean tongs = stack.is(ModTags.TONGS);
        ItemStack held = tongs ? SmithingTongsItem.getHeld(stack) : stack;
        int under = quarterAt(pos, hit.getLocation());
        if (stackable(held)) {
            if (add(level, pos, state, player, held, under) && !level.isClientSide) {
                if (tongs) SmithingTongsItem.setHeld(stack, ItemStack.EMPTY);
                else stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (tongs && held.isEmpty()) {
            int q = be.takeTarget(under);
            if (q >= 0 && !level.isClientSide) SmithingTongsItem.setHeld(stack, takeTop(level, pos, state, be, q));
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof BlankStackBlockEntity be) || be.total() == 0) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown()) {
            // забрать всё
            Heat.burnHand(player, be.hottest());
            for (ItemStack s : be.all()) ItemHandlerHelper.giveItemToPlayer(player, s);
            be.clear();
            level.removeBlock(pos, false);
            level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 0.9F);
            return InteractionResult.CONSUME;
        }
        int q = be.takeTarget(quarterAt(pos, hit.getLocation()));
        Heat.burnHand(player, be.temperature(q, be.count(q) - 1));
        ItemHandlerHelper.giveItemToPlayer(player, takeTop(level, pos, state, be, q));
        return InteractionResult.CONSUME;
    }
    private static void msg(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.immersivesmithing." + key), true);
    }
}
