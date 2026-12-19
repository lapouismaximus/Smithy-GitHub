package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolQuench;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.List;

/**
 * Закалка лопаты: у огненного отвара, медовухи, опалесцирующей туши и паучьего яда — свои эффекты вместо рудных.
 * Остальные жидкости работают как у любого инструмента ({@link QuenchToolEvents}).
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class ShovelQuenchEvents {
    private ShovelQuenchEvents() {}

    private static final ItemStack[] ROOTS = {new ItemStack(Items.POTATO), new ItemStack(Items.CARROT), new ItemStack(Items.BEETROOT)};
    /** Выше по столбу песок не держим. */
    private static final int HOLD_HEIGHT = 64;
    /** Тропинки обновляются раз в столько тиков и только рядом с игроками. */
    private static final int PATH_PERIOD = 10, PATH_RANGE = 48;

    // ---------- Выкопанное: переплавка и корнеплоды ----------

    /** Раньше хоруса: добыча меняется до того, как уйдёт в инвентарь. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDrops(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof Player)) return;
        ItemStack tool = event.getTool();
        if (!ToolQuench.isShovel(tool) || ToolQuench.media(tool).isEmpty()) return;
        ServerLevel level = event.getLevel();
        BlockPos pos = event.getPos();
        List<ItemEntity> drops = event.getDrops();
        // огненный отвар: выкопанное сразу переплавляется (песок — в стекло, глина — в кирпичи)
        if (level.random.nextFloat() < ToolQuench.shovelSmeltChance(tool)) {
            boolean smelted = false;
            for (ItemEntity drop : drops) {
                ItemStack st = drop.getItem();
                var result = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(st), level)
                        .map(h -> h.value().getResultItem(level.registryAccess())).filter(r -> !r.isEmpty());
                if (result.isPresent()) {
                    ItemStack r = result.get();
                    drop.setItem(r.copyWithCount(Math.min(r.getMaxStackSize(), r.getCount() * st.getCount())));
                    smelted = true;
                }
            }
            if (smelted) {
                Vec3 at = pos.getCenter();
                level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.01);
            }
        }
        // медовуха: из земли с шансом выкапывается корнеплод
        if (event.getState().is(BlockTags.DIRT) && level.random.nextFloat() < ToolQuench.shovelRootChance(tool)) {
            ItemStack root = ROOTS[level.random.nextInt(ROOTS.length)].copy();
            Vec3 at = pos.getCenter();
            ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, root);
            e.setDefaultPickUpDelay();
            drops.add(e);
        }
        // медовуха + кожаная обмотка: копка земли подкармливает — шанс единицы сытости, как у кирки с рудой
        if (ToolQuench.meadResonance(tool) && event.getState().is(BlockTags.DIRT) && event.getBreaker() instanceof Player player
                && level.random.nextFloat() < ToolQuench.meadFoodChance(ToolQuench.strength(tool, Tempering.Medium.MEAD))) {
            player.getFoodData().eat(1, 0.0F);
        }
    }
    /** Рыхлое, что лопата с ядом и нитью выедает квадратом 3×3. */
    private static boolean loose(BlockState s) {
        return !s.is(Blocks.SUSPICIOUS_SAND) && (s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.MUD));
    }

    /** Идёт выемка 3×3: соседние блоки квадрат не продолжают. */
    private static final ThreadLocal<Boolean> SQUARE = ThreadLocal.withInitial(() -> false);

    /** Паучий яд + нить: песок, гравий, глина и грязь копаются квадратом 3×3 поперёк взгляда. */
    @SubscribeEvent
    public static void onBreakSquare(BlockEvent.BreakEvent event) {
        if (SQUARE.get() || !(event.getPlayer() instanceof ServerPlayer sp) || !(event.getLevel() instanceof ServerLevel level)) return;
        ItemStack tool = sp.getMainHandItem();
        if (!ToolQuench.isShovel(tool) || !ToolQuench.venomResonance(tool) || !loose(event.getState())) return;
        net.minecraft.core.Direction face = sp.pick(sp.blockInteractionRange(), 1.0F, false) instanceof net.minecraft.world.phys.BlockHitResult bh
                ? bh.getDirection() : net.minecraft.core.Direction.UP;
        BlockPos c = event.getPos();
        SQUARE.set(true);
        try {
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0 || sp.getMainHandItem().isEmpty()) continue;
                BlockPos p = switch (face.getAxis()) {
                    case X -> c.offset(0, a, b);
                    case Y -> c.offset(a, 0, b);
                    case Z -> c.offset(a, b, 0);
                };
                if (loose(level.getBlockState(p))) sp.gameMode.destroyBlock(p);
            }
        } finally {
            SQUARE.set(false);
        }
    }

    // ---------- Паучий яд: песок и гравий над выкопанным блоком не осыпаются ----------

    private static MarkedBlocks held(ServerLevel level) {
        return MarkedBlocks.of(level, MarkedBlocks.HELD_SAND);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        MarkedBlocks held = held(level);
        held.remove(pos);   // выкопали сам удержанный блок — отметка больше не нужна
        ItemStack tool = event.getPlayer().getMainHandItem();
        if (!ToolQuench.isShovel(tool) || !ToolQuench.fires(tool, Tempering.Medium.SPIDER_VENOM, level.random)) return;
        BlockPos p = pos.above();
        for (int i = 0; i < HOLD_HEIGHT && level.getBlockState(p).getBlock() instanceof FallingBlock; i++, p = p.above()) {
            held.add(p);
        }
    }

    /**
     * Удержанный блок начал падать: падающий блок не появляется, блок встаёт на место (без обновления соседей),
     * а его запланированная проверка падения снимается — иначе он пытался бы упасть каждые два тика.
     */
    @SubscribeEvent
    public static void onFall(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getEntity() instanceof FallingBlockEntity falling)
                || !(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = falling.blockPosition();
        if (!held(level).has(pos) || !level.getBlockState(pos).canBeReplaced()) return;
        event.setCanceled(true);
        level.setBlock(pos, falling.getBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.getBlockTicks().clearArea(new BoundingBox(pos));
    }

    // ---------- Опалесцирующая тушь: тропинка светится и мерцает ----------

    private static MarkedBlocks paths(ServerLevel level) {
        return MarkedBlocks.of(level, MarkedBlocks.GLOW_PATH);
    }

    @SubscribeEvent
    public static void onFlatten(BlockEvent.BlockToolModificationEvent event) {
        if (event.getItemAbility() != ItemAbilities.SHOVEL_FLATTEN || event.isSimulated()) return;
        BlockState out = event.getFinalState();
        ItemStack tool = event.getHeldItemStack();
        if (out == null || !out.is(Blocks.DIRT_PATH) || !ToolQuench.isShovel(tool)
                || !(event.getLevel() instanceof ServerLevel level)) return;
        // свет над тропинкой ставит обход ниже: сейчас лопата ещё проверяет, что над блоком пусто
        if (ToolQuench.fires(tool, Tempering.Medium.GLOW_INK, level.random)) paths(level).add(event.getPos());
        else paths(level).remove(event.getPos());
        // резонанс с перепонкой фантома: по такой тропинке идёшь быстрее
        if (ToolQuench.glowResonance(tool)) MarkedBlocks.of(level, MarkedBlocks.FAST_PATH).add(event.getPos());
        else MarkedBlocks.of(level, MarkedBlocks.FAST_PATH).remove(event.getPos());
    }

    private static final net.minecraft.resources.ResourceLocation PATH_SPEED = com.immersivesmithing.ImmersiveSmithing.id("fast_path_speed");

    /** Быстрая тропинка (опалесцирующая тушь + перепонка фантома): пока стоишь на ней — +20 % скорости. */
    @SubscribeEvent
    public static void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 5 != 0) return;
        var attr = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        ServerLevel level = player.serverLevel();
        BlockPos on = player.getOnPos();
        MarkedBlocks fast = MarkedBlocks.of(level, MarkedBlocks.FAST_PATH);
        boolean onPath = false;
        if (!fast.isEmpty() && fast.has(on)) {
            if (level.getBlockState(on).is(Blocks.DIRT_PATH)) onPath = true;
            else fast.remove(on);   // тропинку сломали или вскопали
        }
        boolean has = attr.hasModifier(PATH_SPEED);
        if (onPath && !has) attr.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(PATH_SPEED,
                ToolQuench.GLOW_PATH_SPEED, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else if (!onPath && has) attr.removeModifier(PATH_SPEED);
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % PATH_PERIOD != 0) return;
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) return;
        MarkedBlocks paths = paths(level);
        if (paths.isEmpty()) return;
        for (long l : paths.snapshot()) {
            BlockPos p = BlockPos.of(l);
            if (!level.isLoaded(p) || !near(players, p)) continue;
            BlockPos above = p.above();
            BlockState aboveState = level.getBlockState(above);
            boolean ourLight = aboveState.is(Blocks.LIGHT) && aboveState.getValue(LightBlock.LEVEL) == ToolQuench.GLOW_PATH_LIGHT;
            if (!level.getBlockState(p).is(Blocks.DIRT_PATH)) {
                // тропинку сломали или вскопали — гасим
                paths.remove(p);
                if (ourLight) level.removeBlock(above, false);
                continue;
            }
            if (aboveState.isAir()) level.setBlock(above, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, ToolQuench.GLOW_PATH_LIGHT), 3);
            if (level.random.nextFloat() < 0.5F) {
                // мятные искры, примерно каждая третья — золотистая
                var particle = level.random.nextInt(3) == 0 ? ParticleTypes.WAX_ON : ParticleTypes.GLOW;
                level.sendParticles(particle, p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5, 1, 0.3, 0.15, 0.3, 0.01);
            }
        }
    }

    private static boolean near(List<ServerPlayer> players, BlockPos p) {
        for (ServerPlayer pl : players) if (pl.blockPosition().distSqr(p) < PATH_RANGE * PATH_RANGE) return true;
        return false;
    }
}
