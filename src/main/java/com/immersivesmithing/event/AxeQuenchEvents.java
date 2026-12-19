package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolQuench;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Закалка топора как инструмента — лесные эффекты вместо рудных (удар — как у меча, {@link QuenchToolEvents}):
 * <ul>
 *   <li>огненный отвар — срубленное бревно с шансом выходит древесным углём;</li>
 *   <li>медовуха — бревно с шансом роняет яблоко;</li>
 *   <li>опалесцирующая тушь — «Светящаяся жилка»: дерево валится целиком (присев — одно бревно), и «Звёздная
 *       древесина»: бревно с шансом вдвойне, ночью — опыт;</li>
 *   <li>паучий яд — листва срубленного дерева сразу опадает;</li>
 *   <li>иней — улей и пчелиное гнездо рубятся, пчёлы не злятся.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class AxeQuenchEvents {
    private AxeQuenchEvents() {}

    /** Листву проверяем через столько тиков после рубки (дальность листвы пересчитывается по тику на шаг). */
    private static final int[] LEAF_CHECKS = {4, 10, 20, 35};
    /** В каком радиусе от срубленного бревна ищем опавшую листву, блоков. */
    private static final int LEAF_RADIUS = 7;
    /** Пчёл успокаиваем столько тиков после рубки улья, в таком радиусе. */
    private static final int CALM_TICKS = 60, CALM_RADIUS = 16;

    /** Идёт повал дерева: вложенные срубы не валят дерево заново. */
    private static final ThreadLocal<Boolean> FELLING = ThreadLocal.withInitial(() -> false);

    private record Pending(BlockPos pos, long at) {}

    private static final Map<ServerLevel, List<Pending>> LEAVES = new WeakHashMap<>();
    private static final Map<ServerLevel, List<Pending>> BEES = new WeakHashMap<>();

    private static boolean isAxeWith(ItemStack tool) {
        return ToolQuench.isAxe(tool) && !ToolQuench.media(tool).isEmpty();
    }

    // ---------- Срубленное: уголь, яблоко, вдвойне, опыт ----------

    /** Раньше хоруса: добыча меняется до того, как уйдёт в инвентарь. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDrops(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof Player)) return;
        ItemStack tool = event.getTool();
        boolean rabbit = ToolQuench.isAxe(tool) && com.immersivesmithing.smithing.Handles.has(tool,
                com.immersivesmithing.smithing.Handles.Wrap.RABBIT);
        if (!(isAxeWith(tool) || rabbit) || !event.getState().is(BlockTags.LOGS)) return;
        ServerLevel level = event.getLevel();
        Vec3 at = event.getPos().getCenter();
        List<ItemEntity> drops = event.getDrops();
        // вдвойне, яблоко, саженец и опыт — только с живого дерева (ствол с природной листвой): иначе поставленные
        // брёвна рубили бы снова и снова ради лишнего
        boolean tree = FELLING.get() || naturalTree(level, event.getPos());
        // кроличья обмотка на держаке: бревно с шансом роняет саженец своей породы
        if (tree && rabbit && level.random.nextFloat() < com.immersivesmithing.smithing.Handles.TOOL_RABBIT_SAPLING) {
            ItemStack sapling = saplingFor(event.getState());
            if (!sapling.isEmpty()) {
                ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, sapling);
                e.setDefaultPickUpDelay();
                drops.add(e);
            }
        }
        // опалесцирующая тушь: бревно с шансом вдвойне
        if (tree && ToolQuench.has(tool, Tempering.Medium.GLOW_INK) && level.random.nextFloat() < ToolQuench.axeStarChance(tool)) {
            for (ItemEntity drop : drops) {
                ItemStack st = drop.getItem();
                if (st.is(ItemTags.LOGS)) drop.setItem(st.copyWithCount(Math.min(st.getMaxStackSize(), st.getCount() * 2)));
            }
            level.sendParticles(ParticleTypes.WAX_ON, at.x, at.y, at.z, 6, 0.3, 0.3, 0.3, 0.02);
        }
        // огненный отвар: бревно сразу выходит древесным углём (стебли Незера не горят — их не трогаем)
        if (ToolQuench.has(tool, Tempering.Medium.MAGMA) && level.random.nextFloat() < ToolQuench.axeCharcoalChance(tool)) {
            boolean burnt = false;
            for (ItemEntity drop : drops) {
                ItemStack st = drop.getItem();
                if (st.is(ItemTags.LOGS_THAT_BURN)) {
                    drop.setItem(new ItemStack(Items.CHARCOAL, st.getCount()));
                    burnt = true;
                }
            }
            if (burnt) level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.01);
        }
        // медовуха: бревно с шансом роняет яблоко
        if (tree && ToolQuench.has(tool, Tempering.Medium.MEAD) && level.random.nextFloat() < ToolQuench.axeAppleChance(tool)) {
            // резонанс с кожаной обмоткой (шанс уже ×1,5): изредка яблоко золотое
            boolean golden = ToolQuench.meadResonance(tool) && level.random.nextFloat() < ToolQuench.AXE_GOLDEN_APPLE;
            ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(golden ? Items.GOLDEN_APPLE : Items.APPLE));
            e.setDefaultPickUpDelay();
            drops.add(e);
        }
        // опалесцирующая тушь: ночью бревно даёт опыт
        if (tree && ToolQuench.has(tool, Tempering.Medium.GLOW_INK) && level.isNight()) {
            float xp = ToolQuench.axeNightXp(tool);
            int add = (int) xp + (level.random.nextFloat() < xp - (int) xp ? 1 : 0);
            if (add > 0) event.setDroppedExperience(event.getDroppedExperience() + add);
        }
    }

    /** Саженец породы бревна: дуб — oak_sapling, мангр — пропагула; нет такого предмета — пусто. */
    private static ItemStack saplingFor(BlockState log) {
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(log.getBlock());
        String path = id.getPath();
        if (path.startsWith("stripped_")) path = path.substring("stripped_".length());
        if (path.endsWith("_log")) path = path.substring(0, path.length() - 4);
        else if (path.endsWith("_wood")) path = path.substring(0, path.length() - 5);
        else return ItemStack.EMPTY;
        String name = path.equals("mangrove") ? "mangrove_propagule" : path + "_sapling";
        return net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getOptional(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(id.getNamespace(), name))
                .map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    /**
     * Бревно ли это живого дерева: по связанным брёвнам (26 соседей, до 64 брёвен) рядом находится природная
     * (не поставленная игроком) листва. Само срубленное место уже пустое — смотрим от его соседей.
     */
    private static boolean naturalTree(ServerLevel level, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        int logs = 0;
        while (!queue.isEmpty() && logs < 64) {
            BlockPos p = queue.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = p.offset(dx, dy, dz);
                if (!seen.add(n)) continue;
                BlockState s = level.getBlockState(n);
                if (s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT)) return true;
                if (s.is(BlockTags.LOGS)) {
                    logs++;
                    queue.add(n);
                }
            }
        }
        return false;
    }

    // ---------- Повал дерева, листва, пчёлы ----------

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getPlayer() instanceof ServerPlayer player)) return;
        ItemStack tool = player.getMainHandItem();
        if (!isAxeWith(tool)) return;
        BlockPos pos = event.getPos();
        BlockState state = event.getState();
        if (state.is(BlockTags.LOGS)) {
            // паучий яд: листва срубленного дерева опадает сразу
            if (!FELLING.get() && ToolQuench.fires(tool, Tempering.Medium.SPIDER_VENOM, level.random)) {
                LEAVES.computeIfAbsent(level, l -> new ArrayList<>()).add(new Pending(pos.immutable(), level.getGameTime()));
            }
            // опалесцирующая тушь: дерево валится целиком (присев — только это бревно)
            if (!FELLING.get() && !player.isShiftKeyDown() && ToolQuench.fires(tool, Tempering.Medium.GLOW_INK, level.random)) {
                fell(level, player, pos, state, ToolQuench.axeFellLimit(tool));
            }
        }
        // иней: улей и гнездо рубятся, пчёлы не злятся
        if (state.is(BlockTags.BEEHIVES) && ToolQuench.fires(tool, Tempering.Medium.FROST, level.random)) {
            BEES.computeIfAbsent(level, l -> new ArrayList<>()).add(new Pending(pos.immutable(), level.getGameTime()));
        }
    }

    /**
     * Валит дерево: все связанные с бревном брёвна выше и вровень с ним (по 26 соседям), не больше limit. Дерево —
     * только живое: рядом со стволом должна быть природная листва, иначе это постройка, и её не трогаем. Каждое
     * бревно рубится как обычно (добыча, износ, эффекты), пока цел топор.
     */
    private static void fell(ServerLevel level, ServerPlayer player, BlockPos start, BlockState startState, int limit) {
        List<BlockPos> logs = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        boolean natural = false;
        while (!queue.isEmpty() && logs.size() < limit) {
            BlockPos p = queue.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                BlockPos n = p.offset(dx, dy, dz);
                if (n.getY() < start.getY() || !seen.add(n)) continue;
                BlockState s = level.getBlockState(n);
                if (s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT)) natural = true;
                if (s.is(BlockTags.LOGS) && logs.size() < limit) {
                    logs.add(n);
                    queue.add(n);
                }
            }
        }
        if (!natural || logs.isEmpty()) return;
        FELLING.set(true);
        try {
            for (BlockPos p : logs) {
                ItemStack tool = player.getMainHandItem();
                if (!ToolQuench.isAxe(tool)) break;   // топор сломался
                if (!level.getBlockState(p).is(BlockTags.LOGS)) continue;
                Vec3 c = p.getCenter();
                level.sendParticles(ParticleTypes.GLOW, c.x, c.y, c.z, 3, 0.3, 0.3, 0.3, 0.01);
                player.gameMode.destroyBlock(p);
            }
        } finally {
            FELLING.set(false);
        }
        // вслед за стволом опадает и листва
        LEAVES.computeIfAbsent(level, l -> new ArrayList<>()).add(new Pending(start.immutable(), level.getGameTime()));
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        List<Pending> leaves = LEAVES.get(level);
        if (leaves != null && !leaves.isEmpty()) {
            for (Iterator<Pending> it = leaves.iterator(); it.hasNext(); ) {
                Pending p = it.next();
                long age = now - p.at();
                for (int check : LEAF_CHECKS) if (age == check) dropLeaves(level, p.pos());
                if (age >= LEAF_CHECKS[LEAF_CHECKS.length - 1]) it.remove();
            }
        }
        List<Pending> bees = BEES.get(level);
        if (bees != null && !bees.isEmpty()) {
            for (Iterator<Pending> it = bees.iterator(); it.hasNext(); ) {
                Pending p = it.next();
                if (now - p.at() > CALM_TICKS) {
                    it.remove();
                    continue;
                }
                for (Bee bee : level.getEntitiesOfClass(Bee.class, new AABB(p.pos()).inflate(CALM_RADIUS))) {
                    if (bee.isAngry() || bee.getTarget() != null) {
                        bee.stopBeingAngry();
                        bee.setTarget(null);
                    }
                }
            }
        }
    }

    /** Природная листва вокруг, оставшаяся без ствола (дальность 7), опадает сразу — с обычной добычей. */
    private static void dropLeaves(ServerLevel level, BlockPos center) {
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-LEAF_RADIUS, -2, -LEAF_RADIUS),
                center.offset(LEAF_RADIUS, 40, LEAF_RADIUS))) {
            BlockState s = level.getBlockState(p);
            if (!s.is(BlockTags.LEAVES) || !s.hasProperty(LeavesBlock.PERSISTENT) || !s.hasProperty(LeavesBlock.DISTANCE)) continue;
            if (s.getValue(LeavesBlock.PERSISTENT) || s.getValue(LeavesBlock.DISTANCE) < LeavesBlock.DECAY_DISTANCE) continue;
            level.destroyBlock(p, true);
        }
    }
}
