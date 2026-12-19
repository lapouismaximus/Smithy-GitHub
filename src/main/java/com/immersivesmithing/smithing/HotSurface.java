package com.immersivesmithing.smithing;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Раскалённый металл на горючем: заготовка (стопкой или брошенная на землю) прожигает то, на чём лежит, — как лава:
 * дерево, шерсть, сено под ней занимаются огнём, дымят и прогорают насквозь. Загорается только этот блок — огонь
 * не ставится, поэтому на соседние он не перекидывается.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class HotSurface {
    /** С какой температуры металл поджигает горючее под собой, °C. */
    public static final float IGNITE = 300.0F;
    /** За сколько тиков блок под раскалённым металлом прогорает (8 с). */
    public static final int BURN_TICKS = 160;
    /** Как часто проверять, тики. */
    public static final int STEP = 5;
    private static final String KEY = ImmersiveSmithing.MODID + ".burn";

    private HotSurface() {}

    /** Горит ли (может гореть) этот блок под металлом. */
    public static boolean flammable(ServerLevel level, BlockPos below) {
        BlockState s = level.getBlockState(below);
        return !s.isAir() && s.isFlammable(level, below, Direction.UP);
    }

    /**
     * Один шаг ({@link #STEP} тиков) прожигания блока below металлом температуры t. Возвращает новое значение
     * счётчика горения (0 — не горит или прогорело).
     */
    public static int step(ServerLevel level, BlockPos below, float t, int burn) {
        if (t < IGNITE || !flammable(level, below)) return 0;
        burn += STEP;
        double x = below.getX() + 0.5, y = below.getY() + 1.0, z = below.getZ() + 0.5;
        // занялось: язычки пламени по верху блока, дым, треск
        level.sendParticles(ParticleTypes.FLAME, x, y + 0.02, z, 2, 0.3, 0.01, 0.3, 0.005);
        level.sendParticles(ParticleTypes.SMOKE, x, y + 0.1, z, 2, 0.25, 0.05, 0.25, 0.01);
        if (burn % 20 < STEP) {
            level.playSound(null, below, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.6F, 0.9F + level.random.nextFloat() * 0.3F);
        }
        if (burn < BURN_TICKS) return burn;
        // прогорело насквозь: блока нет, только дым (огонь не ставим — соседние не займутся)
        level.levelEvent(2001, below, net.minecraft.world.level.block.Block.getId(level.getBlockState(below)));
        level.setBlockAndUpdate(below, Blocks.AIR.defaultBlockState());
        level.playSound(null, below, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8F, 0.8F);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y - 0.5, z, 12, 0.3, 0.3, 0.3, 0.02);
        return 0;
    }

    /** Брошенный на землю раскалённый металл прожигает то, на чём лежит. */
    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity item) || !(item.level() instanceof ServerLevel level)) return;
        if (item.tickCount % STEP != 0 || !item.onGround()) return;
        var stack = item.getItem();
        if (!stack.has(ModDataComponents.HEAT.get())) return;
        var data = item.getPersistentData();
        int burn = step(level, item.getBlockPosBelowThatAffectsMyMovement(), Heat.of(stack, level), data.getInt(KEY));
        if (burn > 0) data.putInt(KEY, burn);
        else data.remove(KEY);
    }
}
