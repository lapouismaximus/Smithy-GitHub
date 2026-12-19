package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.CoolingRackBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Heat;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Подставка для остывания — плита из серого кирпича в четверть блока (как кладка горна), 4 четверти (клинок —
 * на половину плиты): слиток или заготовку в руке или в клещах — положить в четверть под курсором (или первую подходящую); пустыми клещами — взять
 * (горячий тоже), пустой рукой — взять остывший.
 */
public class CoolingRackBlock extends BaseEntityBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public static final MapCodec<CoolingRackBlock> CODEC = simpleCodec(CoolingRackBlock::new);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 4, 16);
    /** Верх плиты, пиксели (четверть блока). */
    public static final float TOP = 4.0F;
    /**
     * Центры четвертей (пиксели блока): место i — X = SLOT_X[i % 2], Z = SLOT_Z[i / 2]. Предмет лежит плашмя в масштабе
     * иконки (8 × 8 пикселей блока) в центре своей четверти; клинок — вдоль Z посередине своей половины.
     */
    public static final float[] SLOT_X = {4.0F, 12.0F};
    public static final float[] SLOT_Z = {4.0F, 12.0F};

    public CoolingRackBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(Waterlog.WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(Waterlog.WATERLOGGED);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
        return Waterlog.place(defaultBlockState(), ctx);
    }

    @Override
    protected net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return Waterlog.fluid(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.core.Direction dir, BlockState neighbor,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        Waterlog.tick(state, level, pos);
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CoolingRackBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type,
                com.immersivesmithing.registry.ModBlockEntities.COOLING_RACK.get(), CoolingRackBlockEntity::serverTick);
    }

    /** Наступил на подставку с раскалённым металлом — жжёт, как магма, сильнее с жаром. */
    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.Entity entity) {
        if (level.getBlockEntity(pos) instanceof CoolingRackBlockEntity rack) {
            com.immersivesmithing.smithing.WaterQuench.burnFeet(level, entity, rack.hottest());
        }
        super.stepOn(level, pos, state, entity);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof CoolingRackBlockEntity rack) {
            for (int i = 0; i < CoolingRackBlockEntity.SLOTS; i++) {
                if (!rack.get(i).isEmpty()) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, rack.take(i));
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** Четверть по точке клика: X — 0 / 1 (меньший / больший), Z — + 0 / 2. */
    public static int slotAt(BlockPos pos, BlockHitResult hit) {
        int x = (hit.getLocation().x - pos.getX()) * 16 < 8 ? 0 : 1;
        int z = (hit.getLocation().z - pos.getZ()) * 16 < 8 ? 0 : 2;
        return x + z;
    }

    /** Куда положить предмет: четверть под курсором, если он там поместится, иначе первая подходящая; −1 — некуда. */
    private static int placeTarget(CoolingRackBlockEntity rack, int preferred, ItemStack stack) {
        if (rack.canPut(preferred, stack)) return CoolingRackBlockEntity.slotFor(preferred, stack);
        for (int q = 0; q < CoolingRackBlockEntity.SLOTS; q++) {
            if (rack.canPut(q, stack)) return CoolingRackBlockEntity.slotFor(q, stack);
        }
        return -1;
    }

    /** Что взять: предмет под курсором (и клинок, если щёлкнули по его задней четверти), иначе первый лежащий; −1 — нечего. */
    private static int takeTarget(CoolingRackBlockEntity rack, int preferred) {
        int own = rack.owner(preferred);
        if (own >= 0) return own;
        for (int i = 0; i < CoolingRackBlockEntity.SLOTS; i++) if (!rack.get(i).isEmpty()) return i;
        return -1;
    }

    public static boolean accepts(ItemStack stack) {
        return stack.is(Tags.Items.INGOTS) || com.immersivesmithing.smithing.Blanks.isBlank(stack)
                || com.immersivesmithing.smithing.ToolParts.isPart(stack) || com.immersivesmithing.smithing.Scrap.is(stack)
                || stack.is(com.immersivesmithing.registry.ModItems.WORKPIECE.get()) // недокованная заготовка
                // кольчужный лист — с наковальни горячим
                || com.immersivesmithing.registry.ModItems.CHAINMAIL_SHEETS.stream().anyMatch(s -> stack.is(s.get()));
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CoolingRackBlockEntity rack) || stack.isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        int under = slotAt(pos, hit);
        boolean tongs = stack.is(ModTags.TONGS);
        ItemStack metal = tongs ? SmithingTongsItem.getHeld(stack) : stack;
        if (!metal.isEmpty() && accepts(metal)) {
            int slot = placeTarget(rack, under, metal);
            if (!level.isClientSide) {
                if (slot < 0) msg(player, "rack_full");
                else {
                    rack.put(slot, metal);
                    if (tongs) SmithingTongsItem.setHeld(stack, ItemStack.EMPTY);
                    else stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
                    level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (tongs && metal.isEmpty()) {
            int slot = takeTarget(rack, under);
            if (slot < 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) {
                SmithingTongsItem.setHeld(stack, rack.take(slot));
                level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof CoolingRackBlockEntity rack)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        int slot = takeTarget(rack, slotAt(pos, hit));
        if (slot < 0) msg(player, "rack_empty");
        else {
            Heat.burnHand(player, rack.temperature(slot));
            ItemHandlerHelper.giveItemToPlayer(player, rack.take(slot));
            level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 0.8F, 1.0F);
        }
        return InteractionResult.CONSUME;
    }

    private static void msg(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.immersivesmithing." + key), true);
    }
}
