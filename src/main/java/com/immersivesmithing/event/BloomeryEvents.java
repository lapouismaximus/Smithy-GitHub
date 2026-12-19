package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.BloomeryTapBlock;
import com.immersivesmithing.block.entity.BloomeryTapBlockEntity;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Сборка штукофена: сложил шахту (подставка, кладка, стенки по рёбрам, кольцо плит) — ПКМ молотком по любому её блоку.
 * Кладка посередине низа стенки, обращённой к кузнецу, становится леткой с железным носиком — печь готова.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class BloomeryEvents {
    /** В жерло собранного штукофена (полый столб шахты и отверстие колошника) блоки не ставятся. */
    @SubscribeEvent
    public static void onPlace(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof Level level)) return;
        if (inShaft(level, event.getPos())) event.setCanceled(true);
    }

    /** Попадает ли pos в жерло какого-нибудь собранного штукофена. */
    public static boolean inShaft(Level level, BlockPos pos) {
        // летка — внизу стены, в блоке от середины шахты; жерло — 5 блоков вверх от пода (с колошником)
        for (int dy = -4; dy <= 0; dy++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos tapPos = pos.offset(d.getStepX(), dy, d.getStepZ());
                if (level.getBlockEntity(tapPos) instanceof BloomeryTapBlockEntity tap && tap.isFormed()) {
                    BlockPos c = tap.shaft();
                    if (c.getX() == pos.getX() && c.getZ() == pos.getZ() && pos.getY() >= c.getY()
                            && pos.getY() <= c.getY() + 4) return true;
                }
            }
        }
        return false;
    }

    private BloomeryEvents() {}

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getItemStack().is(ModTags.HAMMERS)) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState s = level.getBlockState(pos);
        boolean wall = s.is(ModBlocks.FIREBRICK_MASONRY.get()) || s.is(ModBlocks.FIREBRICK_WALL.get());
        if (!wall && !s.is(Blocks.SMOOTH_STONE) && !s.is(Blocks.SMOOTH_STONE_SLAB) && !s.is(ModBlocks.BLOOMERY_TUYERE.get())) return;
        Player player = event.getEntity();
        BlockPos c = findShaft(level, pos);
        if (c == null) {
            // кладку бьют молотком зря — подсказать, что печь не сложена (если это не уже собранная печь)
            if (!wall || nearTap(level, pos)) return;
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
            if (!level.isClientSide) player.displayClientMessage(
                    Component.translatable("message.immersivesmithing.bloomery.not_built"), true);
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        if (level.isClientSide) return;
        // летка — в той стенке, что обращена к кузнецу
        Direction facing = Direction.getNearest(player.getX() - (c.getX() + 0.5), 0, player.getZ() - (c.getZ() + 0.5));
        if (facing.getAxis().isVertical()) facing = player.getDirection().getOpposite();
        BlockPos tapPos = c.relative(facing);
        level.setBlock(tapPos, ModBlocks.BLOOMERY_TAP.get().defaultBlockState().setValue(BloomeryTapBlock.FACING, facing), Block.UPDATE_ALL);
        if (level.getBlockEntity(tapPos) instanceof BloomeryTapBlockEntity tap) tap.markFormed();
        level.playSound(null, tapPos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.7F, 0.8F);
        level.playSound(null, tapPos, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
        if (level instanceof ServerLevel server) {
            server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ModBlocks.FIREBRICK_MASONRY.get().defaultBlockState()),
                    tapPos.getX() + 0.5 + facing.getStepX() * 0.5, tapPos.getY() + 0.5, tapPos.getZ() + 0.5 + facing.getStepZ() * 0.5,
                    20, 0.25, 0.25, 0.25, 0.05);
        }
        player.displayClientMessage(Component.translatable("message.immersivesmithing.bloomery.built"), true);
    }

    /** Середина шахты (уровень пода) сложенной, но ещё не собранной печи, в которую входит блок pos; null — нет такой. */
    @Nullable
    private static BlockPos findShaft(Level level, BlockPos pos) {
        // pos может быть в подставке (на 1 ниже пода), в стенке (0..3) или в кольце плит (4)
        for (int dy = -1; dy <= 4; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos c = pos.offset(-dx, -dy, -dz);
            if (BloomeryTapBlockEntity.structureAt(level, c, null)) return c;
        }
        return null;
    }

    /** Блок — часть уже собранной печи (рядом её летка). */
    private static boolean nearTap(Level level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-2, -4, -2), pos.offset(2, 1, 2))) {
            if (level.getBlockState(p).is(ModBlocks.BLOOMERY_TAP.get())) return true;
        }
        return false;
    }
}
