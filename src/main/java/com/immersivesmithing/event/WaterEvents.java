package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.QuenchTubBlock;
import com.immersivesmithing.block.entity.QuenchTubBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.WaterQuench;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;

/**
 * Горячий металл и вода вне чана ({@link WaterQuench}): игрок зашёл в воду — всё горячее в инвентаре (и в клещах)
 * закаливается / остывает; брошенный в воду — тоже; брошенный в закалочный чан — закаливается его жидкостью
 * (или просто остывает) и тратит одно использование. Горячее в инвентаре без кузнечных перчаток жжёт.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class WaterEvents {
    /** Как часто проверять игрока, тики. */
    private static final int PLAYER_STEP = 5;
    /** Как часто жжёт горячее в инвентаре, тики (как магма — раз в полсекунды). */
    private static final int BURN_STEP = 10;

    private WaterEvents() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (!(player.level() instanceof ServerLevel level) || player.isSpectator()) return;
        Inventory inv = player.getInventory();
        if (player.tickCount % PLAYER_STEP == 0 && player.isInWater()) {
            Vec3 at = player.position().add(0, 0.5, 0);
            for (int i = 0; i < inv.getContainerSize(); i++) {
                List<ItemStack> r = WaterQuench.douse(level, inv.getItem(i), Tempering.Medium.WATER, at);
                if (r == null) continue;
                inv.setItem(i, r.get(0));
                for (int k = 1; k < r.size(); k++) {
                    if (!inv.add(r.get(k))) player.drop(r.get(k), false);
                }
            }
            inv.setChanged();
        }
        // горячий металл и тигель в инвентаре (не в клещах) жгут, если нет кузнечных перчаток
        if (player.tickCount % BURN_STEP == 0 && !player.isCreative() && !Heat.wearsGloves(player)) {
            float hottest = 0;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (!s.isEmpty() && !s.is(ModTags.TONGS) && s.has(ModDataComponents.HEAT.get())) {
                    hottest = Math.max(hottest, Heat.of(s, level));
                }
            }
            if (hottest >= WaterQuench.HOT && !player.fireImmune()) {
                player.hurt(level.damageSources().hotFloor(), WaterQuench.burn(hottest));
            }
        }
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity item) || !(item.level() instanceof ServerLevel level)) return;
        if (item.tickCount % 2 != 0) return;
        ItemStack stack = item.getItem();
        if (!stack.has(ModDataComponents.HEAT.get())
                && !(stack.is(ModTags.TONGS) && SmithingTongsItem.getHeld(stack).has(ModDataComponents.HEAT.get()))) return;
        // в закалочном чане: его жидкостью (если деталь можно закалить), одно использование
        BlockPos pos = item.blockPosition();
        if (level.getBlockState(pos).getBlock() instanceof QuenchTubBlock
                && level.getBlockEntity(pos) instanceof QuenchTubBlockEntity tub && tub.hasLiquid()
                && item.getY() - pos.getY() < tub.surfaceY(0)) {
            if (apply(level, item, tub.getLiquid())) tub.useUp();
            return;
        }
        if (item.isInWater()) apply(level, item, Tempering.Medium.WATER);
    }

    /** Окунуть брошенный предмет; true — что-то изменилось. */
    private static boolean apply(ServerLevel level, ItemEntity item, Tempering.Medium medium) {
        List<ItemStack> r = WaterQuench.douse(level, item.getItem(), medium, item.position());
        if (r == null) return false;
        if (r.get(0).isEmpty()) item.discard();
        else item.setItem(r.get(0));
        for (int k = 1; k < r.size(); k++) {
            ItemEntity extra = new ItemEntity(level, item.getX(), item.getY(), item.getZ(), r.get(k));
            extra.setDeltaMovement(item.getDeltaMovement());
            level.addFreshEntity(extra);
        }
        return true;
    }
}
