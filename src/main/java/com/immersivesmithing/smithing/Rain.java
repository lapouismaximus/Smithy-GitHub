package com.immersivesmithing.smithing;

import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Дождь: горячий металл под ним остывает в {@link #COOLING} раза быстрее — у игрока в инвентаре (и в клещах),
 * на земле, на наковальне; горн под дождём слабеет и гаснет (это — в самом горне).
 */
public final class Rain {
    /** Во сколько раз быстрее остывает металл под дождём. */
    public static final float COOLING = 3.0F;

    private Rain() {}

    /** Мочит ли дождь эту точку (над ней открытое небо и в биоме идёт именно дождь). */
    public static boolean at(Level level, BlockPos pos) {
        return level.isRaining() && level.isRainingAt(pos);
    }

    /**
     * Остудить предмет под дождём сверх обычного за {@code ticks} тиков (обычное остывание идёт само, по времени).
     * Клещи — остужается зажатое в губках. true — предмет изменился.
     */
    public static boolean coolItem(ItemStack stack, Level level, int ticks) {
        if (stack.isEmpty()) return false;
        if (stack.is(ModTags.TONGS) && SmithingTongsItem.isHolding(stack)) {
            ItemStack held = SmithingTongsItem.getHeld(stack);
            if (!coolItem(held, level, ticks)) return false;
            SmithingTongsItem.setHeld(stack, held);
            return true;
        }
        if (!stack.has(ModDataComponents.HEAT.get())) return false;
        float t = Heat.of(stack, level);
        Heat.apply(stack, extra(t, Heat.COOL_PER_TICK, ticks), level.getGameTime());
        return true;
    }

    /** Температура после дополнительного остывания под дождём при обычной скорости {@code perTick}. */
    public static float extra(float temperature, float perTick, int ticks) {
        return Math.max(Heat.AMBIENT, temperature - (COOLING - 1) * perTick * ticks);
    }
}
