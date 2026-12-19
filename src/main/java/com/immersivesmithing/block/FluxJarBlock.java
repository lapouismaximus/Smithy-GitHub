package com.immersivesmithing.block;

import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.JarPowder;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Стеклянная банка: ставится на поверхность, хранит до {@link #MAX} порошка одного вида ({@link JarPowder}: бура,
 * огненный порошок, алмазная и призмариновая пыль). ПКМ порошком — положить один, ПКМ пустой рукой — достать один,
 * Shift + ПКМ пустой рукой — забрать банку вместе с содержимым. Сколько и чего внутри — свойства блока
 * {@link #FILL} и {@link #POWDER}: банка заполняется на глаз, а в предмете они хранятся компонентом состояния блока.
 * Из банок рядом со ступкой порошок берут прямо в её сцене и туда же ссыпают натолчённое.
 */
public class FluxJarBlock extends Block {
    public static final MapCodec<FluxJarBlock> CODEC = simpleCodec(FluxJarBlock::new);
    public static final int MAX = 16;
    public static final IntegerProperty FILL = IntegerProperty.create("fill", 0, MAX);
    public static final EnumProperty<JarPowder> POWDER = EnumProperty.create("powder", JarPowder.class);

    /** Банка 6×9×6 пикселей с крышкой. */
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(5, 0, 5, 11, 9, 11),
            Block.box(5.5, 9, 5.5, 10.5, 10, 10.5));

    public FluxJarBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FILL, 0).setValue(POWDER, JarPowder.BORAX));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FILL, POWDER);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** Стоит только на твёрдом верху блока под собой. */
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return canSupportCenter(level, pos.below(), net.minecraft.core.Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.core.Direction direction, BlockState neighbor,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return direction == net.minecraft.core.Direction.DOWN && !canSurvive(state, level, pos)
                ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    /** Порошком в руке — положить один в банку (в пустую — любой, в начатую — только такой же). */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        JarPowder powder = JarPowder.of(stack);
        if (powder == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!accepts(state, powder)) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable(fill(state) >= MAX
                        ? "message.immersivesmithing.jar_full" : "message.immersivesmithing.jar_other"), true);
            }
            return ItemInteractionResult.CONSUME;
        }
        if (!level.isClientSide) {
            add(level, pos, state, powder, 1);
            if (!player.getAbilities().instabuild) stack.shrink(1);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Пустой рукой: Shift — забрать банку целиком, иначе достать один порошок. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                ItemHandlerHelper.giveItemToPlayer(player, asItem(state));
                level.removeBlock(pos, false);
                level.playSound(null, pos, SoundEvents.GLASS_HIT, SoundSource.BLOCKS, 0.8F, 1.2F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (fill(state) <= 0) return InteractionResult.PASS;
        if (!level.isClientSide) ItemHandlerHelper.giveItemToPlayer(player, takeOne(level, pos, state));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static int fill(BlockState state) {
        return state.getValue(FILL);
    }

    /** Какой порошок в банке; null — пустая. */
    @Nullable
    public static JarPowder powder(BlockState state) {
        return fill(state) > 0 ? state.getValue(POWDER) : null;
    }

    /** Влезет ли в банку ещё порошок этого вида. */
    public static boolean accepts(BlockState state, JarPowder powder) {
        int n = fill(state);
        return n < MAX && (n == 0 || state.getValue(POWDER) == powder);
    }

    /** Ссыпать в банку до count порошка (если он подходит); возвращает, сколько вошло. */
    public static int add(Level level, BlockPos pos, BlockState state, JarPowder powder, int count) {
        if (!accepts(state, powder) || count <= 0) return 0;
        int n = fill(state), put = Math.min(count, MAX - n);
        level.setBlock(pos, state.setValue(FILL, n + put).setValue(POWDER, powder), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.SAND_PLACE, SoundSource.BLOCKS, 0.5F, 1.4F + level.random.nextFloat() * 0.2F);
        return put;
    }

    /** Достать один порошок; пустая банка — пусто. */
    public static ItemStack takeOne(Level level, BlockPos pos, BlockState state) {
        JarPowder powder = powder(state);
        if (powder == null) return ItemStack.EMPTY;
        level.setBlock(pos, state.setValue(FILL, fill(state) - 1), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 0.5F, 1.5F + level.random.nextFloat() * 0.2F);
        return new ItemStack(powder.item());
    }

    /** Банка как предмет — с тем, что в ней. */
    public static ItemStack asItem(BlockState state) {
        ItemStack out = new ItemStack(ModItems.FLUX_JAR.get());
        int n = fill(state);
        if (n > 0) {
            out.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(FILL, n)
                    .with(POWDER, state.getValue(POWDER)));
        }
        return out;
    }

    /** Сколько порошка в банке-предмете. */
    public static int contents(ItemStack stack) {
        Integer n = stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).get(FILL);
        return n == null ? 0 : n;
    }

    /** Какой порошок в банке-предмете; null — пустая. */
    @Nullable
    public static JarPowder powder(ItemStack stack) {
        if (contents(stack) <= 0) return null;
        JarPowder p = stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).get(POWDER);
        return p == null ? JarPowder.BORAX : p;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return asItem(state);
    }
}
