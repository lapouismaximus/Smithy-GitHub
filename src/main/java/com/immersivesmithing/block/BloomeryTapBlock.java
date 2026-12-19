package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.BloomeryTapBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Crucible;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Летка штукофена — сердце печи: стоит внизу посередине передней стенки шахты 3 × 3 × 4 из огнеупорной кладки
 * (лицом наружу; шахта — за ней). Через летку разжигают (огниво, огненный порошок), подкладывают топливо и шихту
 * (их можно и бросать сверху в колошник), выпускают расплав — в ковш или в тигель в клещах; запечённый ифритовый уголь
 * забирают пустой рукой.
 */
public class BloomeryTapBlock extends BaseEntityBlock {
    public static final MapCodec<BloomeryTapBlock> CODEC = simpleCodec(BloomeryTapBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public BloomeryTapBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        // лицом к игроку — шахта за леткой
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BloomeryTapBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, ModBlockEntities.BLOOMERY_TAP.get(),
                level.isClientSide ? BloomeryTapBlockEntity::clientTick : BloomeryTapBlockEntity::serverTick);
    }

    /** Летку не крафтят — её выбивают молотком из кладки собранной печи; ломаешь — остаётся кладка. */
    @Override
    public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ModItems.FIREBRICK_MASONRY.get());
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof BloomeryTapBlockEntity tap) {
            for (ItemStack s : tap.contents()) net.minecraft.world.Containers.dropItemStack(level, pos.getX() + 0.5,
                    pos.getY() + 0.5, pos.getZ() + 0.5, s);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    private static void msg(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.immersivesmithing.bloomery." + key, args), true);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof BloomeryTapBlockEntity tap)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (!tap.isFormed()) {
            msg(player, "not_formed");
            return ItemInteractionResult.CONSUME;
        }
        // разжечь: огниво или щепоть огненного порошка
        if (stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.BLAZE_POWDER) && tap.getFuel() > 0 && !tap.isLit()) {
            String r = tap.ignite();
            if (r == null) {
                if (stack.is(Items.FLINT_AND_STEEL)) stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                else stack.consume(1, player);
                level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, 0.9F);
                level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.8F, 0.8F);
            } else {
                msg(player, r);
            }
            return ItemInteractionResult.CONSUME;
        }
        // выпуск в тигель в клещах — до 2 слитков
        if (stack.is(ModTags.TONGS) && Crucible.is(SmithingTongsItem.getHeld(stack))) {
            ItemStack held = SmithingTongsItem.getHeld(stack);
            String r = tap.tapInto(held, 2 * Crucible.HALVES);
            SmithingTongsItem.setHeld(stack, held);
            if (r != null) msg(player, r);
            return ItemInteractionResult.CONSUME;
        }
        // топливо и шихта — через летку (или бросить сверху в колошник)
        String r = tap.insert(stack);
        if (r == null) {
            ItemStack remainder = stack.getCraftingRemainingItem();
            stack.consume(1, player);
            if (!remainder.isEmpty()) ItemHandlerHelper.giveItemToPlayer(player, remainder);
            level.playSound(null, pos, SoundEvents.GRAVEL_FALL, SoundSource.BLOCKS, 0.5F, 1.3F);
            return ItemInteractionResult.CONSUME;
        }
        if (!"not_charge".equals(r)) {
            msg(player, r);
            return ItemInteractionResult.CONSUME;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /**
     * Пустой рукой: забрать запечённый ифритовый уголь; иначе — выпустить расплав через носик летки в тигель, стоящий
     * перед ней (до 2 слитков); иначе — что в печи.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof BloomeryTapBlockEntity tap)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        ItemStack coal = tap.takeBaked();
        if (!coal.isEmpty()) {
            ItemHandlerHelper.giveItemToPlayer(player, coal);
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6F, 1.0F);
            return InteractionResult.CONSUME;
        }
        if (tap.getMolten() > 0) {
            String r = tap.tapIntoCrucible();
            if (r != null) msg(player, r);
            return InteractionResult.CONSUME;
        }
        player.displayClientMessage(tap.status(), true);
        return InteractionResult.CONSUME;
    }
}
