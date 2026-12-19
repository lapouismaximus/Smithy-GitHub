package com.immersivesmithing.item;

import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.smithing.ToolParts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.List;

/**
 * Полировальный камень — ручная шлифовка: камень в одной руке, нешлифованное навершие в другой,
 * удерживать ПКМ {@link #POLISH_TICKS} тиков (20 с). Руки трут деталь о камень (см. ClientSetup),
 * летят пыль и искорки. Отпустил раньше — начинать заново.
 */
public class PolishingStoneItem extends Item {
    /**
     * Дырочка для подвеса — пиксели (11..12, 2..3) иконки: её центр от центра иконки, в долях иконки (x вправо,
     * y вверх). На стойке и на фартуке камень висит на крючке за неё.
     */
    public static final float HOLE_X = 4.0F / 16, HOLE_Y = 5.0F / 16;

    public static final int POLISH_TICKS = 200;
    /** Один проход камня по детали туда-обратно, тики. */
    public static final int RUB_PERIOD = 10;

    public PolishingStoneItem(Properties properties) {
        super(properties);
    }

    private static InteractionHand other(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    /** Навершие, которое шлифуют этим камнем (в другой руке), или пусто. */
    public static ItemStack partFor(LivingEntity entity, InteractionHand stoneHand) {
        ItemStack part = entity.getItemInHand(other(stoneHand));
        return canPolish(part) ? part : ItemStack.EMPTY;
    }

    /** Шлифуют только до закалки: закалённую деталь камень не берёт. */
    public static boolean canPolish(ItemStack part) {
        return ToolParts.isRough(part) && !com.immersivesmithing.smithing.Tempering.hasTemper(part);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stone = player.getItemInHand(hand);
        ItemStack part = player.getItemInHand(other(hand));
        if (!canPolish(part)) {
            if (!level.isClientSide) {
                String key = ToolParts.isRough(part) ? "message.immersivesmithing.polish_tempered"
                        : ToolParts.isPolished(part) ? "message.immersivesmithing.grind_done"
                        : "message.immersivesmithing.polish_need_part";
                player.displayClientMessage(Component.translatable(key), true);
            }
            return InteractionResultHolder.fail(stone);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stone);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return POLISH_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE; // своя анимация трения, см. ClientSetup
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        ItemStack part = partFor(entity, entity.getUsedItemHand());
        if (part.isEmpty()) {
            entity.stopUsingItem(); // деталь убрали из второй руки
            return;
        }
        int used = POLISH_TICKS - remaining;
        if (!level.isClientSide) {
            if (used % (RUB_PERIOD / 2) == 0) {
                level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), ModSounds.POLISH.get(),
                        SoundSource.PLAYERS, 0.5F, 0.9F + level.random.nextFloat() * 0.25F);
            }
            return;
        }
        // перед игроком, между руками, чуть ниже глаз — там трутся камень и деталь
        Vec3 look = entity.getLookAngle();
        Vec3 at = entity.getEyePosition().add(look.scale(0.55)).add(0, -0.3, 0);
        if (used % 2 == 0) {
            level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, stack),
                    at.x, at.y, at.z, (level.random.nextDouble() - 0.5) * 0.06, 0.02, (level.random.nextDouble() - 0.5) * 0.06);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stone, Level level, LivingEntity entity) {
        InteractionHand hand = entity.getUsedItemHand();
        ItemStack part = partFor(entity, hand);
        if (level.isClientSide || part.isEmpty()) return stone;

        ItemStack polished = ToolParts.polish(part.copyWithCount(1));
        part.shrink(1);
        if (part.isEmpty()) {
            entity.setItemInHand(other(hand), polished);
        } else if (entity instanceof Player player) {
            ItemHandlerHelper.giveItemToPlayer(player, polished);
        } else {
            entity.spawnAtLocation(polished);
        }
        stone.hurtAndBreak(1, entity, LivingEntity.getSlotForHand(hand));
        level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.SMITHING_TABLE_USE,
                SoundSource.PLAYERS, 0.6F, 1.5F);
        if (entity instanceof Player player) {
            player.displayClientMessage(Component.translatable("message.immersivesmithing.ground"), true);
        }
        return stone;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.immersivesmithing.polishing_stone").withStyle(ChatFormatting.GRAY));
    }
}
