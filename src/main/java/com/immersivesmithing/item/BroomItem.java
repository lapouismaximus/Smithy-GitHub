package com.immersivesmithing.item;

import com.immersivesmithing.block.entity.Sweepable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Веник — сметает окалину с наковальни. Удерживать ПКМ, глядя на мусор: анимация и пыль как у кисти для
 * раскопок; каждые полсекунды сметается пара кусочков.
 */
public class BroomItem extends Item {
    /** Как часто взмах сметает мусор, тики. */
    private static final int SWEEP_EVERY = 10;
    public static final int PER_SWEEP = 3;

    public BroomItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && context.getLevel().getBlockEntity(context.getClickedPos()) instanceof Sweepable s
                && s.getDebris() > 0) {
            player.startUsingItem(context.getHand());
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 200;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BRUSH; // взмахи как у кисти для раскопок
    }

    @Nullable
    private static BlockHitResult target(Player player) {
        HitResult hit = player.pick(player.blockInteractionRange(), 0, false);
        return hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK ? b : null;
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (!(entity instanceof Player player)) {
            entity.releaseUsingItem();
            return;
        }
        BlockHitResult hit = target(player);
        Sweepable sweepable = hit != null && level.getBlockEntity(hit.getBlockPos()) instanceof Sweepable s ? s : null;
        if (sweepable == null || sweepable.getDebris() <= 0) {
            entity.releaseUsingItem();
            return;
        }
        int used = getUseDuration(stack, entity) - remaining + 1;
        if (used % SWEEP_EVERY != SWEEP_EVERY / 2) return;

        BlockPos pos = hit.getBlockPos();
        if (level.isClientSide) {
            spawnDust(level, player, hit);
            return;
        }
        level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 1.0F, 0.9F + level.random.nextFloat() * 0.2F);
        int left = sweepable.sweep(PER_SWEEP);
        stack.hurtAndBreak(1, entity, LivingEntity.getSlotForHand(entity.getUsedItemHand()));
        if (left == 0) {
            level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 0.6F, 1.5F);
            player.displayClientMessage(Component.translatable("message.immersivesmithing.swept"), true);
            entity.releaseUsingItem();
        }
    }

    /** Пыль летит из-под веника вбок от взгляда, как у кисти для раскопок. */
    private static void spawnDust(Level level, Player player, BlockHitResult hit) {
        BlockState dust = Blocks.COAL_BLOCK.defaultBlockState();
        Vec3 at = hit.getLocation();
        Vec3 look = player.getLookAngle();
        // поперёк взгляда, в сторону взмаха
        double side = player.getUseItemRemainingTicks() / SWEEP_EVERY % 2 == 0 ? 1 : -1;
        double sx = -look.z * side, sz = look.x * side;
        // клубы пыли — крупные медленные облачка, как дым ванильного костра: сносит вбок взмаха и тянет вверх
        for (int i = 0; i < 3; i++) {
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true,
                    at.x + (level.random.nextDouble() - 0.5) * 0.25, at.y + 0.05, at.z + (level.random.nextDouble() - 0.5) * 0.25,
                    sx * (0.015 + level.random.nextDouble() * 0.02), 0.012 + level.random.nextDouble() * 0.015,
                    sz * (0.015 + level.random.nextDouble() * 0.02));
        }
        // и немного мелких кусочков окалины / стружки, разлетающихся по поверхности
        for (int i = 0; i < 4; i++) {
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, dust),
                    at.x + (level.random.nextDouble() - 0.5) * 0.2, at.y + 0.02, at.z + (level.random.nextDouble() - 0.5) * 0.2,
                    sx * (2 + level.random.nextDouble() * 2), 0.0, sz * (2 + level.random.nextDouble() * 2));
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.immersivesmithing.broom").withStyle(ChatFormatting.GRAY));
    }
}
