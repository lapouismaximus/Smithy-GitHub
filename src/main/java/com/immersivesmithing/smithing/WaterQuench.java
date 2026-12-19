package com.immersivesmithing.smithing;

import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Горячий металл в воде вне чана: игрок зашёл в воду с ним (в инвентаре, в руках, в клещах), его бросили в воду,
 * вода налилась или натекла на место, где он лежит (подставка для остывания, горн, наковальня и т. п.). Готовая
 * деталь закаливается в воде по тем же правилам, что в чане (ступень — по температуре в момент погружения, может
 * треснуть в лом); остальной металл просто сразу остывает. Горячий тигель в воде трескается
 * ({@link #CLAY_BREAK} / {@link #QUARTZ_BREAK}) и теряет половину содержимого, а уцелевший — резко остывает,
 * расплав в нём застывает.
 */
public final class WaterQuench {
    /** С какой температуры металл считается горячим (рукой уже не взять), °C. */
    public static final float HOT = Heat.HOT_TO_TOUCH;
    /** Шанс, что горячий тигель в воде треснет: глиняный и кварцевый. */
    public static final float CLAY_BREAK = 0.75F, QUARTZ_BREAK = 0.50F;

    private WaterQuench() {}

    /** Мочит ли вода это место: вода в самом блоке (затоплен) или течёт на него сверху. */
    public static boolean wet(Level level, BlockPos pos) {
        return level.getFluidState(pos).is(FluidTags.WATER) || level.getFluidState(pos.above()).is(FluidTags.WATER);
    }

    /** Горячий ли предмет (сам металл, тигель или то, что зажато в клещах). */
    public static boolean hot(ItemStack stack, Level level) {
        if (stack.isEmpty()) return false;
        if (stack.is(ModTags.TONGS)) return hot(SmithingTongsItem.getHeld(stack), level);
        return stack.has(ModDataComponents.HEAT.get()) && Heat.of(stack, level) >= HOT;
    }

    /** Можно ли закалить деталь в этой жидкости (как в чане: готовая, ещё не закалённая, не сборная пластина). */
    public static boolean canTemper(ItemStack part, Tempering.Medium medium) {
        if (!ToolParts.isPart(part) || !ToolParts.isFinished(part) || Tempering.isTempered(part)) return false;
        if (Tempering.isLayeredPlate(part)) return false;
        return !medium.nobleOnly || Alloy.of(part) != Alloy.IRON;
    }

    /**
     * Окунуть стопку в жидкость. null — ничего не изменилось (не горячее). Иначе — что стало: первый — на место
     * стопки (может быть пустым — тигель треснул), остальные — лишнее (у части стопки исход другой), их кладут рядом.
     * Треснувший тигель высыпает половину содержимого в точке at.
     */
    @Nullable
    public static List<ItemStack> douse(ServerLevel level, ItemStack stack, Tempering.Medium medium, Vec3 at) {
        if (stack.isEmpty()) return null;
        if (stack.is(ModTags.TONGS)) {
            ItemStack held = SmithingTongsItem.getHeld(stack);
            List<ItemStack> r = douse(level, held, medium, at);
            if (r == null) return null;
            ItemStack tongs = stack.copy();
            SmithingTongsItem.setHeld(tongs, r.get(0));
            List<ItemStack> out = new ArrayList<>();
            out.add(tongs);
            out.addAll(r.subList(1, r.size()));
            return out;
        }
        if (!stack.has(ModDataComponents.HEAT.get())) return null;
        float t = Heat.of(stack, level);
        List<ItemStack> out = new ArrayList<>();
        if (t < HOT) {
            // тёплое — просто остыло, без шипения
            ItemStack cold = stack.copy();
            cold.remove(ModDataComponents.HEAT.get());
            out.add(cold);
            return out;
        }
        fx(level, at, t);
        if (Crucible.is(stack)) {
            out.add(crucible(level, stack.copy(), at));
            return out;
        }
        for (int i = 0; i < stack.getCount(); i++) {
            ItemStack one = quenchOne(stack.copyWithCount(1), t, medium, level.random);
            boolean merged = false;
            for (ItemStack o : out) {
                if (ItemStack.isSameItemSameComponents(o, one) && o.getCount() < o.getMaxStackSize()) {
                    o.grow(one.getCount());
                    merged = true;
                    break;
                }
            }
            if (!merged) out.add(one);
        }
        return out;
    }

    /** Одна деталь (заготовка, слиток…) температуры t в жидкости — что от неё осталось (уже холодное). */
    public static ItemStack quenchOne(ItemStack one, float t, Tempering.Medium medium, RandomSource random) {
        ItemStack r = one.copy();
        r.remove(ModDataComponents.HEAT.get());
        if (!canTemper(r, medium)) return r;
        Alloy alloy = Alloy.of(r);
        int anneal = Math.max(Annealing.BAD, Annealing.of(r));
        if (t < alloy.quenchMin()) return Tempering.temper(r, medium, Tempering.SURFACE); // холоднее окна — поверхностная
        if (random.nextFloat() < Tempering.crackChance(anneal, medium, t, alloy)) return Scrap.cracked(r);
        if (t > alloy.quenchMax()) return r; // перегрета — не засчитана, просто остыла
        return Tempering.temper(r, medium, Tempering.rollGrade(anneal, random));
    }

    /**
     * Горячий тигель в воде: трескается с шансом {@link #CLAY_BREAK} / {@link #QUARTZ_BREAK} — пустой результат,
     * половина содержимого высыпается в at; уцелел — резко остыл, расплав застыл.
     */
    public static ItemStack crucible(ServerLevel level, ItemStack crucible, Vec3 at) {
        Crucible.Data data = Crucible.of(crucible);
        float chance = Crucible.isQuartz(crucible) ? QUARTZ_BREAK : CLAY_BREAK;
        if (level.random.nextFloat() < chance) {
            spill(level, data, at);
            level.playSound(null, BlockPos.containing(at), SoundEvents.DECORATED_POT_SHATTER, SoundSource.BLOCKS, 1.0F, 0.9F);
            level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, crucible.copyWithCount(1)),
                    at.x, at.y + 0.2, at.z, 12, 0.15, 0.1, 0.15, 0.08);
            return ItemStack.EMPTY;
        }
        crucible.remove(ModDataComponents.HEAT.get());
        return Crucible.with(crucible, new Crucible.Data(data.powders(), data.metal(), false, 0, data.alloy()));
    }

    /** Половина содержимого треснувшего тигля: металл — ломом (лом — половина слитка), порошки — по половине. */
    private static void spill(ServerLevel level, Crucible.Data data, Vec3 at) {
        List<ItemStack> drops = new ArrayList<>();
        int scrap = data.metal() / 2;
        if (scrap > 0) drops.add(new ItemStack(Scrap.of(data.alloy()), scrap));
        for (ItemStack p : data.powders()) {
            int n = p.getCount() / 2;
            if (n > 0) drops.add(p.copyWithCount(n));
        }
        for (ItemStack d : drops) {
            ItemEntity e = new ItemEntity(level, at.x, at.y + 0.2, at.z, d);
            e.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.15, 0.2, (level.random.nextDouble() - 0.5) * 0.15);
            level.addFreshEntity(e);
        }
    }

    /** Шипение и пар: чем горячее, тем гуще. */
    public static void fx(ServerLevel level, Vec3 at, float t) {
        BlockPos pos = BlockPos.containing(at);
        level.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.6F + Math.min(0.6F, t / 2000), 0.9F + level.random.nextFloat() * 0.3F);
        int n = 4 + Math.min(16, (int) (t / 100));
        level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, n, 0.2, 0.1, 0.2, 0.02);
        level.sendParticles(ParticleTypes.BUBBLE, at.x, at.y, at.z, n, 0.2, 0.1, 0.2, 0.05);
    }

    // ---------- Ожоги ----------

    /**
     * Урон от раскалённого (как от магмы, но кратно жару): 1 при {@link #BURN_REF} °C, прямо пропорционально
     * температуре, не меньше 0,5.
     */
    public static final float BURN_REF = 500.0F;

    public static float burn(float temperature) {
        return Math.max(0.5F, temperature / BURN_REF);
    }

    /** Обжечь стоящего на раскалённом (как магма: кто ступает осторожно или не горит — цел). */
    public static void burnFeet(Level level, net.minecraft.world.entity.Entity entity, float temperature) {
        if (level.isClientSide || temperature < HOT || entity.isSteppingCarefully() || entity.fireImmune()
                || !(entity instanceof net.minecraft.world.entity.LivingEntity)) return;
        entity.hurt(level.damageSources().hotFloor(), burn(temperature));
    }

    /** Обжечь касанием (тигель на полу): как магма, но осторожный шаг не спасает. */
    public static void burnTouch(Level level, net.minecraft.world.entity.Entity entity, float temperature) {
        if (level.isClientSide || temperature < HOT || entity.fireImmune()
                || !(entity instanceof net.minecraft.world.entity.LivingEntity)) return;
        entity.hurt(level.damageSources().hotFloor(), burn(temperature));
    }
}
