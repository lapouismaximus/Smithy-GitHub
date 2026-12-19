package com.immersivesmithing.item;

import com.immersivesmithing.smithing.Alloy;
import net.minecraft.ChatFormatting;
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
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Ремонтный набор: кожаная сумка с тремя слитками, на каждый металл свой. Им чинят на столе сборки
 * инструменты, оружие и кованую броню того же металла: собранный предмет лежит в середине стола, набор
 * бросают на стол — каждая починка возвращает {@link #PER_USE} прочности. Или в руках: набор в одной руке,
 * вещь в другой, ПКМ зажат {@link #HAND_TICKS} тиков. Починок в наборе {@link #USES};
 * прочность набора — сколько починок осталось.
 */
public class RepairKitItem extends Item {
    /** Сколько починок в наборе. */
    public static final int USES = 6;
    /** Доля прочности, которую возвращает одна починка. */
    public static final float PER_USE = 0.25F;

    public final Alloy metal;

    public RepairKitItem(Alloy metal, Properties properties) {
        super(properties.durability(USES));
        this.metal = metal;
    }

    /** Починка в руках: набор в одной руке, вещь в другой, ПКМ зажат столько тиков (5 секунд). */
    public static final int HAND_TICKS = 100;

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    /** Сообщение после починки: «+25 % прочности» или, если вещь стала целой, «полностью починена». */
    public static Component doneMessage(ItemStack target) {
        return target.isDamaged()
                ? Component.translatable("message.immersivesmithing.repair_kit_done", Math.round(PER_USE * 100))
                : Component.translatable("message.immersivesmithing.repair_kit_full");
    }

    // ---------- Починка в руках ----------

    private static InteractionHand other(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    /** Почему вещь в другой руке не починить (ключ message.immersivesmithing.…); null — можно. */
    @Nullable
    private String refusal(ItemStack target) {
        if (target.isEmpty() || !target.isDamageableItem()) return "repair_kit_hand";
        if (!fits(target)) return "repair_kit_metal";
        if (!target.isDamaged()) return "repair_kit_whole";
        return null;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack kit = player.getItemInHand(hand);
        String why = refusal(player.getItemInHand(other(hand)));
        if (why != null) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("message.immersivesmithing." + why), true);
            return InteractionResultHolder.fail(kit);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(kit);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return HAND_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BRUSH;   // рука ходит туда-сюда — подгоняет и подбивает
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack kit, int remaining) {
        if (!(entity instanceof Player player)) return;
        // вещь убрали из другой руки или подменили — починка прерывается
        if (refusal(player.getItemInHand(other(player.getUsedItemHand()))) != null) {
            player.stopUsingItem();
            return;
        }
        if (!level.isClientSide && remaining % 10 == 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS,
                    0.5F, 0.9F + level.random.nextFloat() * 0.3F);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack kit, Level level, LivingEntity entity) {
        if (!(entity instanceof Player player) || level.isClientSide) return kit;
        InteractionHand hand = player.getUsedItemHand();
        ItemStack target = player.getItemInHand(other(hand));
        if (refusal(target) != null) return kit;
        int fix = Math.max(1, Math.round(target.getMaxDamage() * PER_USE));
        target.setDamageValue(Math.max(0, target.getDamageValue() - fix));
        player.displayClientMessage(doneMessage(target), true);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.6F, 1.1F);
        kit.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
        return kit;
    }

    /** Починок осталось. */
    public static int usesLeft(ItemStack kit) {
        return kit.getMaxDamage() - kit.getDamageValue();
    }

    /** Подходит ли набор к этому предмету: тот же металл, предмет изношен. */
    public boolean fits(ItemStack target) {
        return Alloy.of(target) == metal;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.immersivesmithing.repair_kit.uses", usesLeft(stack), USES)
                .withStyle(ChatFormatting.GRAY));
        if (!net.neoforged.fml.loading.FMLEnvironment.dist.isClient() || !ClientOnly.shift()) {
            tooltip.add(Component.translatable("tooltip.immersivesmithing.repair_kit.hold_shift").withColor(0x808080));
            return;
        }
        String k = "tooltip.immersivesmithing.repair_kit.";
        tooltip.add(Component.translatable(k + metal.id()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(k + "per_use", Math.round(PER_USE * 100)).withColor(0x9FD98A));
        tooltip.add(Component.translatable(k + "how").withColor(0xE0C080));
        tooltip.add(Component.translatable(k + "step1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(k + "step2").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(k + "hand", HAND_TICKS / 20).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(k + "assembled").withColor(0xE08A6A));
        tooltip.add(Component.translatable(k + "metal_only").withColor(0xE08A6A));
        tooltip.add(Component.translatable(k + "empty").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** Клиентская проверка Shift — отдельно, чтобы сервер не трогал классы экрана. */
    private static final class ClientOnly {
        static boolean shift() {
            return net.minecraft.client.gui.screens.Screen.hasShiftDown();
        }
    }
}
