package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.MetalVesselBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.ToolParts;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Сосуд для одной детали (бочка с песком, закалочный чан). ПКМ клещами с деталью (или деталью в руке) — положить,
 * Shift + ПКМ пустыми клещами или пустой рукой — достать (рукой — только остывшую).
 */
public abstract class MetalVesselBlock extends BaseEntityBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    protected MetalVesselBlock(Properties properties) {
        super(properties);
    }

    // ---------- Затопление (свойство WATERLOGGED добавляют наследники в createBlockStateDefinition) ----------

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
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    /** Ключ сообщения, почему деталь сюда нельзя положить, или null — можно. */
    @Nullable
    protected abstract String refusal(Level level, BlockPos pos, BlockState state, ItemStack part, float temperature);

    /** Положить: деталь уже проверена. */
    protected abstract void insert(Level level, BlockPos pos, BlockState state, MetalVesselBlockEntity vessel,
                                   ItemStack part, float temperature, Player player);

    /** Что сказать, когда деталь достали (null — ничего). */
    @Nullable
    protected Component takenMessage(MetalVesselBlockEntity vessel, ItemStack taken, boolean early) {
        return null;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof MetalVesselBlockEntity vessel) {
            for (int guard = 0; guard < 8 && !vessel.isEmpty(); guard++) { // в бочке их может быть несколько
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ() + 0.5, vessel.take());
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    /** Деталь в клещах или в руке — положить; Shift + пустые клещи — достать. PASS — не наше. */
    protected ItemInteractionResult useMetal(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                             Player player, InteractionHand hand) {
        if (!(level.getBlockEntity(pos) instanceof MetalVesselBlockEntity vessel)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        boolean tongs = stack.is(ModTags.TONGS);
        if (tongs && !SmithingTongsItem.isHolding(stack)) {
            if (!player.isSecondaryUseActive() || vessel.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) {
                boolean early = !vessel.isDone(level.getGameTime());
                ItemStack taken = vessel.take();
                SmithingTongsItem.setHeld(stack, taken);
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 1.0F, 0.9F);
                Component msg = takenMessage(vessel, taken, early);
                if (msg != null) player.displayClientMessage(msg, true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        ItemStack part = tongs ? SmithingTongsItem.getHeld(stack) : stack;
        if (!ToolParts.isPart(part) || player.isSecondaryUseActive()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            float t = Heat.of(part, level);
            String problem = !ToolParts.isFinished(part) ? "message.immersivesmithing.quench_not_part"
                    : !vessel.canAccept(part) ? "message.immersivesmithing.vessel_occupied"
                    : !ToolParts.isFinished(part) ? "message.immersivesmithing.quench_not_part"
                    : refusal(level, pos, state, part, t);
            if (problem != null) {
                player.displayClientMessage(Component.translatable(problem), true);
            } else {
                insert(level, pos, state, vessel, part, t, player);
                if (tongs) {
                    ItemStack rest = part.copy();
                    rest.shrink(1);
                    SmithingTongsItem.setHeld(stack, rest);
                } else {
                    stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
                }
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Shift + ПКМ пустой рукой — достать остывшую деталь. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!player.isSecondaryUseActive() || !(level.getBlockEntity(pos) instanceof MetalVesselBlockEntity vessel)
                || vessel.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;
        Heat.burnHand(player, vessel.getTemperature());
        boolean early = !vessel.isDone(level.getGameTime());
        ItemStack taken = vessel.take();
        ItemHandlerHelper.giveItemToPlayer(player, taken);
        level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
        Component msg = takenMessage(vessel, taken, early);
        if (msg != null) player.displayClientMessage(msg, true);
        return InteractionResult.CONSUME;
    }
}
