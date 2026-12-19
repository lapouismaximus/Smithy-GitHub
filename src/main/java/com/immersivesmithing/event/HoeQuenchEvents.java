package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolQuench;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Закалка мотыги: вместо особенностей добычи — фермерские. Срабатывают при вспашке и при сборе урожая
 * (сила — как у остальных эффектов, {@link ToolQuench#strength}). Хорус (добыча в инвентарь) — в {@link QuenchToolEvents}.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class HoeQuenchEvents {
    private HoeQuenchEvents() {}

    /** Идёт вспашка полосой (иней): вложенные вызовы вспашки полосу не продолжают. */
    private static final ThreadLocal<Boolean> STRIP = ThreadLocal.withInitial(() -> false);

    // ---------- Вспашка ----------

    @SubscribeEvent
    public static void onTill(BlockEvent.BlockToolModificationEvent event) {
        if (event.getItemAbility() != ItemAbilities.HOE_TILL) return;
        ItemStack tool = event.getHeldItemStack();
        BlockState out = event.getFinalState();
        if (out == null || !out.is(Blocks.FARMLAND) || !ToolQuench.isHoe(tool) || ToolQuench.media(tool).isEmpty()) return;
        // студёная вода: грядка сразу влажная
        if (ToolQuench.has(tool, Tempering.Medium.WATER)) {
            event.setFinalState(out.setValue(FarmBlock.MOISTURE, FarmBlock.MAX_MOISTURE));
        }
        if (event.isSimulated() || !(event.getLevel() instanceof ServerLevel level)) return;
        // паучий яд: грядку не затоптать (обычная мотыга снимает отметку)
        MarkedBlocks sturdy = sturdy(level);
        if (ToolQuench.fires(tool, Tempering.Medium.SPIDER_VENOM, level.random)) sturdy.add(event.getPos());
        else sturdy.remove(event.getPos());
        // яд + нить: на такой грядке нет вредителей — посевы растут быстрее
        MarkedBlocks clean = MarkedBlocks.of(level, MarkedBlocks.CLEAN_FARMLAND);
        if (ToolQuench.venomResonance(tool)) clean.add(event.getPos());
        else clean.remove(event.getPos());
        // иней: вспахивает полосой вперёд
        float frost = ToolQuench.strength(tool, Tempering.Medium.FROST);
        UseOnContext ctx = event.getContext();
        Player player = ctx.getPlayer();
        if (frost > 0 && !STRIP.get() && player != null) strip(level, player, ctx, event.getPos(), ToolQuench.frostStrip(frost));
        // хорус + вихревой стержень: вспахивает квадрат 3×3
        if (ToolQuench.chorusResonance(tool) && !STRIP.get() && player != null) square(level, player, ctx, event.getPos());
    }

    private static void square(ServerLevel level, Player player, UseOnContext ctx, BlockPos center) {
        ItemStack tool = ctx.getItemInHand();
        STRIP.set(true);
        try {
            for (BlockPos q : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1))) {
                if (tool.isEmpty()) break;
                BlockPos p = q.immutable();
                if (p.equals(center) || !level.getBlockState(p.above()).isAir()) continue;
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(p).add(0, 0.5, 0), Direction.UP, p, false);
                UseOnContext next = new UseOnContext(player, ctx.getHand(), hit);
                BlockState till = level.getBlockState(p).getToolModifiedState(next, ItemAbilities.HOE_TILL, false);
                if (till == null || !till.is(Blocks.FARMLAND)) continue;
                level.setBlock(p, till, 11);
                level.gameEvent(GameEvent.BLOCK_CHANGE, p, GameEvent.Context.of(player, till));
                level.sendParticles(ParticleTypes.GUST, p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5, 1, 0, 0, 0, 0);
                tool.hurtAndBreak(1, player, LivingEntity.getSlotForHand(ctx.getHand()));
            }
        } finally {
            STRIP.set(false);
        }
    }

    private static void strip(ServerLevel level, Player player, UseOnContext ctx, BlockPos start, int count) {
        Direction dir = player.getDirection();
        ItemStack tool = ctx.getItemInHand();
        BlockPos p = start;
        STRIP.set(true);
        try {
            for (int i = 0; i < count && !tool.isEmpty(); i++) {
                p = p.relative(dir);
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(p).add(0, 0.5, 0), Direction.UP, p, false);
                UseOnContext next = new UseOnContext(player, ctx.getHand(), hit);
                BlockState till = level.getBlockState(p).getToolModifiedState(next, ItemAbilities.HOE_TILL, false);
                if (till == null || !till.is(Blocks.FARMLAND)) break;
                level.setBlock(p, till, 11);
                level.gameEvent(GameEvent.BLOCK_CHANGE, p, GameEvent.Context.of(player, till));
                level.sendParticles(ParticleTypes.SNOWFLAKE, p.getX() + 0.5, p.getY() + 1.05, p.getZ() + 0.5, 4, 0.3, 0.02, 0.3, 0.01);
                tool.hurtAndBreak(1, player, LivingEntity.getSlotForHand(ctx.getHand()));
            }
        } finally {
            STRIP.set(false);
        }
    }

    /** Чистая грядка (яд + нить): после роста посев с шансом 25 % подрастает ещё на стадию. */
    @SubscribeEvent
    public static void onCropGrow(net.neoforged.neoforge.event.level.block.CropGrowEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos(), soil = pos.below();
        MarkedBlocks clean = MarkedBlocks.of(level, MarkedBlocks.CLEAN_FARMLAND);
        if (clean.isEmpty() || !clean.has(soil)) return;
        if (!level.getBlockState(soil).is(Blocks.FARMLAND)) {
            clean.remove(soil);
            return;
        }
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof CropBlock crop && !crop.isMaxAge(s) && level.random.nextFloat() < ToolQuench.HOE_CLEAN_GROWTH) {
            level.setBlock(pos, crop.getStateForAge(crop.getAge(s) + 1), 2);
        }
    }

    @SubscribeEvent
    public static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (event.getLevel() instanceof ServerLevel level && sturdy(level).has(event.getPos())) event.setCanceled(true);
    }

    /** Идёт сбор квадратом (хорус + вихрь): соседние кусты квадрат не продолжают. */
    private static final ThreadLocal<Boolean> HARVEST = ThreadLocal.withInitial(() -> false);

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getState().is(Blocks.FARMLAND) && event.getLevel() instanceof ServerLevel level) {
            sturdy(level).remove(event.getPos());
            MarkedBlocks.of(level, MarkedBlocks.CLEAN_FARMLAND).remove(event.getPos());
        }
        // хорус + вихревой стержень: спелый урожай собирается квадратом 3×3 (и каждый куст пересаживается — в onDrops)
        if (HARVEST.get() || !(event.getPlayer() instanceof ServerPlayer sp) || !(event.getLevel() instanceof ServerLevel)) return;
        ItemStack tool = sp.getMainHandItem();
        if (!ToolQuench.isHoe(tool) || !ToolQuench.chorusResonance(tool) || !isCrop(event.getState()) || !ripe(event.getState())) return;
        BlockPos c = event.getPos();
        HARVEST.set(true);
        try {
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-1, 0, -1), c.offset(1, 0, 1))) {
                BlockPos p = q.immutable();
                if (p.equals(c) || sp.getMainHandItem().isEmpty()) continue;
                BlockState s = sp.serverLevel().getBlockState(p);
                if (isCrop(s) && ripe(s) && !(s.getBlock() instanceof DoublePlantBlock)) sp.gameMode.destroyBlock(p);
            }
        } finally {
            HARVEST.set(false);
        }
    }

    // ---------- Сбор урожая ----------

    /** Раньше хоруса: семя для пересадки берётся из добычи до того, как она уйдёт в инвентарь. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDrops(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof Player player)) return;
        ItemStack tool = event.getTool();
        if (!ToolQuench.isHoe(tool) || ToolQuench.media(tool).isEmpty()) return;
        ServerLevel level = event.getLevel();
        BlockState state = event.getState();
        BlockPos pos = event.getPos();
        List<ItemEntity> drops = event.getDrops();
        RandomSource rnd = level.random;
        boolean crop = isCrop(state), ripe = crop && ripe(state);
        boolean kelp = state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT);

        // морская ропа: водоросли, морские огурцы и кораллы — вдвое
        if (isWaterPlant(state) && rnd.nextFloat() < ToolQuench.hoeBrineChance(tool)) {
            for (ItemEntity d : drops) {
                ItemStack st = d.getItem();
                d.setItem(st.copyWithCount(Math.min(st.getMaxStackSize(), st.getCount() * 2)));
            }
        }
        ItemStack seed = crop ? state.getBlock().getCloneItemStack(level, pos, state) : ItemStack.EMPTY;
        if (ripe) {
            // медовуха: спелый урожай подкармливает
            float mead = ToolQuench.strength(tool, Tempering.Medium.MEAD);
            if (mead > 0 && rnd.nextFloat() < ToolQuench.hoeFoodChance(tool, mead)) player.getFoodData().eat(1, 0.0F);
            // тушь: ночью и в темноте — +1 к урожаю
            if (level.getMaxLocalRawBrightness(pos) < 8 && rnd.nextFloat() < ToolQuench.hoeInkChance(tool)) {
                ItemEntity main = mainProduct(drops, seed);
                if (main != null && main.getItem().getCount() < main.getItem().getMaxStackSize()) main.setItem(main.getItem().copyWithCount(main.getItem().getCount() + 1));
            }
            // опалесцирующая тушь: такие же спелые посевы вокруг обводятся контуром
            if (ToolQuench.has(tool, Tempering.Medium.GLOW_INK) && player instanceof ServerPlayer sp) glow(level, sp, pos, state, tool);
        }
        // огненный отвар: урожай с шансом сразу запекается
        if ((crop || kelp) && rnd.nextFloat() < ToolQuench.hoeCookChance(tool)) {
            boolean cooked = false;
            for (ItemEntity drop : drops) {
                ItemStack st = drop.getItem();
                var result = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(st), level)
                        .map(h -> h.value().getResultItem(level.registryAccess())).filter(r -> !r.isEmpty());
                if (result.isPresent()) {
                    ItemStack r = result.get();
                    drop.setItem(r.copyWithCount(Math.min(r.getMaxStackSize(), r.getCount() * st.getCount())));
                    cooked = true;
                }
            }
            if (cooked) {
                Vec3 at = pos.getCenter();
                level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.01);
            }
        }
        // паучий яд: спелый урожай пересаживается из своего же семени и раз удобряется
        if (ripe && !seed.isEmpty() && !(state.getBlock() instanceof DoublePlantBlock)
                && ToolQuench.fires(tool, Tempering.Medium.SPIDER_VENOM, rnd)) {
            replant(level, pos, state, seed, drops, rnd, true);
        }
        // хорус + вихревой стержень: собранный куст пересаживается своим семенем (без удобрения)
        if (ripe && !seed.isEmpty() && !(state.getBlock() instanceof DoublePlantBlock) && ToolQuench.chorusResonance(tool)) {
            replant(level, pos, state, seed, drops, rnd, false);
        }
    }

    private static void replant(ServerLevel level, BlockPos pos, BlockState old, ItemStack seed, List<ItemEntity> drops, RandomSource rnd,
                                boolean bonemeal) {
        BlockState fresh = old.getBlock().defaultBlockState();
        if (old.hasProperty(HorizontalDirectionalBlock.FACING)) fresh = fresh.setValue(HorizontalDirectionalBlock.FACING, old.getValue(HorizontalDirectionalBlock.FACING));
        if (!level.getBlockState(pos).isAir() || !fresh.canSurvive(level, pos)) return;
        ItemEntity src = null;
        for (ItemEntity d : drops) if (ItemStack.isSameItem(d.getItem(), seed)) { src = d; break; }
        if (src == null) return;
        ItemStack rest = src.getItem().copy();
        rest.shrink(1);
        if (rest.isEmpty()) drops.remove(src);
        else src.setItem(rest);
        level.setBlock(pos, fresh, 3);
        if (bonemeal && fresh.getBlock() instanceof BonemealableBlock b && b.isValidBonemealTarget(level, pos, fresh)) {
            b.performBonemeal(level, rnd, pos, fresh);
            level.levelEvent(1505, pos, 15);   // частицы и звук удобрения, как от костной муки
        }
    }

    private static void glow(ServerLevel level, ServerPlayer sp, BlockPos c, BlockState state, ItemStack tool) {
        int r = ToolQuench.glowRadius(tool), ry = Math.min(r, 4);
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -ry, -r), c.offset(r, ry, r))) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() == state.getBlock() && ripe(s)) found.add(p.immutable());
        }
        if (found.isEmpty()) return;
        found.sort(Comparator.comparingDouble(p -> p.distSqr(c)));
        if (found.size() > com.immersivesmithing.network.OreGlowPacket.MAX) found = found.subList(0, com.immersivesmithing.network.OreGlowPacket.MAX);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp, new com.immersivesmithing.network.OreGlowPacket(new ArrayList<>(found),
                Math.round(ToolQuench.GLOW_TICKS * (ToolQuench.glowResonance(tool) ? ToolQuench.GLOW_RESONANCE : 1))));
    }

    /** Главный плод: не семя (пшеница, свёкла); у картофеля и моркови плод и есть семя. */
    private static ItemEntity mainProduct(List<ItemEntity> drops, ItemStack seed) {
        ItemEntity fallback = null;
        for (ItemEntity d : drops) {
            if (seed.isEmpty() || !ItemStack.isSameItem(d.getItem(), seed)) return d;
            if (fallback == null) fallback = d;
        }
        return fallback;
    }

    private static boolean isCrop(BlockState state) {
        var b = state.getBlock();
        return b instanceof CropBlock || b instanceof NetherWartBlock || b instanceof CocoaBlock || state.is(BlockTags.CROPS);
    }

    private static boolean ripe(BlockState state) {
        if (state.getBlock() instanceof CropBlock c) return c.isMaxAge(state);
        for (Property<?> p : state.getProperties()) {
            if (p instanceof IntegerProperty ip && p.getName().equals("age")) {
                int max = 0;
                for (int v : ip.getPossibleValues()) max = Math.max(max, v);
                return state.getValue(ip) >= max;
            }
        }
        return false;
    }

    private static boolean isWaterPlant(BlockState state) {
        return state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT) || state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS)
                || state.is(Blocks.SEA_PICKLE) || state.is(BlockTags.CORALS) || state.is(BlockTags.CORAL_BLOCKS) || state.is(BlockTags.WALL_CORALS);
    }

    /** Грядки, вспаханные мотыгой с паучьим ядом: их не затоптать. */
    private static MarkedBlocks sturdy(ServerLevel level) {
        return MarkedBlocks.of(level, MarkedBlocks.STURDY_FARMLAND);
    }
}
