package com.immersivesmithing.station;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.FluxJarBlock;
import com.immersivesmithing.block.MortarBlock;
import com.immersivesmithing.block.entity.MortarBlockEntity;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.smithing.JarPowder;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.station.StationContext;
import com.pockyl.diegesis.api.station.StationLogic;
import com.pockyl.diegesis.api.station.StationType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.List;

/**
 * Станция Diegesis для ступки: ПКМ — камера над чашей. Ингредиенты тянут из панели внизу (из инвентаря и из банок
 * в радиусе {@link #JAR_RADIUS} блоков), пестик водят мышью вверх-вниз; {@link com.immersivesmithing.recipe.MortarRecipes#STROKES}
 * ударов — и всё перетолчено. Порошок забирают в инвентарь или ссыпают в банку рядом.
 */
public final class MortarStation {
    public static final ResourceLocation ID = ImmersiveSmithing.id("mortar");
    /** Банки ищутся в кубе ±3 блока вокруг ступки. */
    public static final int JAR_RADIUS = 3;
    /** Положить ингредиент из инвентаря: {inv}. */
    public static final String ACTION_PLACE = "place";
    /** Взять один порошок из банки рядом: {jar — BlockPos.asLong}. */
    public static final String ACTION_PLACE_JAR = "place_jar";
    /** Ссыпать порошок из ступки в банку: {jar}. */
    public static final String ACTION_POUR = "pour";
    /** Забрать всё из ступки в инвентарь. */
    public static final String ACTION_TAKE = "take";
    /** Пестик ударил в дно. */
    public static final String ACTION_STROKE = "stroke";

    private static StationType type;

    private MortarStation() {}

    public static void register() {
        if (type != null) return;
        type = Diegesis.register(Diegesis.station(ID)
                .block(ModBlocks.MORTAR)
                .scene(ID)
                // ПКМ с чем угодно, кроме блока в руке (банку рядом можно поставить, щёлкнув по ступке)
                // Shift + пустое ведро — набрать масло (MortarOilEvents), сцену не открываем
                .openWhen((player, pos, state) -> !(player.getMainHandItem().getItem()
                        instanceof net.minecraft.world.item.BlockItem)
                        && !(player.isShiftKeyDown() && player.getMainHandItem().is(net.minecraft.world.item.Items.BUCKET)))
                .logic(Logic::new)
                .reach(Stations.REACH)
                .build());
    }

    /** Банка ли в pos и достаточно ли близко к ступке. */
    public static boolean isJarNear(Level level, BlockPos mortar, BlockPos jar) {
        return Math.abs(jar.getX() - mortar.getX()) <= JAR_RADIUS && Math.abs(jar.getY() - mortar.getY()) <= JAR_RADIUS
                && Math.abs(jar.getZ() - mortar.getZ()) <= JAR_RADIUS && level.getBlockState(jar).is(ModBlocks.FLUX_JAR.get());
    }

    /** Разложить по банкам. */
    public static final String ACTION_DISTRIBUTE = "distribute";

    /**
     * Есть ли рядом банка, куда войдёт этот порошок: с таким же порошком (и не полная) или пустая. Нужна кнопке
     * «Разложить по банкам».
     */
    public static boolean hasJarFor(Level level, BlockPos mortar, JarPowder powder) {
        for (BlockPos p : jarsNear(mortar)) {
            BlockState js = level.getBlockState(p);
            if (js.is(ModBlocks.FLUX_JAR.get()) && FluxJarBlock.accepts(js, powder)) return true;
        }
        return false;
    }

    private static Iterable<BlockPos> jarsNear(BlockPos c) {
        return BlockPos.betweenClosed(c.offset(-JAR_RADIUS, -JAR_RADIUS, -JAR_RADIUS), c.offset(JAR_RADIUS, JAR_RADIUS, JAR_RADIUS));
    }

    /**
     * Ссыпать натолчённое по банкам рядом: сначала в банки с тем же порошком (ближние — первыми), потом в пустые.
     * Возвращает, сколько не вошло.
     */
    static int distribute(Level level, BlockPos pos, MortarBlockEntity mortar, JarPowder powder) {
        List<BlockPos> same = new java.util.ArrayList<>(), empty = new java.util.ArrayList<>();
        for (BlockPos p : jarsNear(pos)) {
            BlockState js = level.getBlockState(p);
            if (!js.is(ModBlocks.FLUX_JAR.get()) || !FluxJarBlock.accepts(js, powder)) continue;
            (FluxJarBlock.powder(js) == powder ? same : empty).add(p.immutable());
        }
        java.util.Comparator<BlockPos> near = java.util.Comparator.comparingDouble(p -> p.distSqr(pos));
        same.sort(near);
        empty.sort(near);
        same.addAll(empty);
        for (BlockPos p : same) {
            if (mortar.count() <= 0) break;
            int put = FluxJarBlock.add(level, p, level.getBlockState(p), powder, mortar.count());
            if (put > 0) mortar.shrink(put);
        }
        return mortar.count();
    }

    /** Порошок для банки, если в ступке лежит только он; иначе null. */
    public static JarPowder pourable(MortarBlockEntity mortar) {
        List<ItemStack> c = mortar.getContents();
        return c.size() == 1 ? JarPowder.of(c.get(0)) : null;
    }

    public static class Logic implements StationLogic {
        public Logic(StationContext context) {}

        @Override
        public void onCustomAction(StationContext station, Player player, String action, CompoundTag data) {
            if (!(station.level() instanceof ServerLevel level)) return;
            BlockPos pos = station.pos();
            if (!(level.getBlockEntity(pos) instanceof MortarBlockEntity mortar)) return;
            switch (action) {
                case ACTION_PLACE -> {
                    int inv = data.getInt("inv");
                    if (inv < 0 || inv >= player.getInventory().getContainerSize()) return;
                    ItemStack stack = player.getInventory().getItem(inv);
                    if (stack.isEmpty()) return;
                    if (!mortar.canAdd(stack)) {
                        refuse(player, mortar, stack);
                        return;
                    }
                    // Shift — сколько влезет
                    do {
                        mortar.add(stack);
                        stack.shrink(1);
                    } while (data.getBoolean("all") && !stack.isEmpty() && mortar.canAdd(stack));
                    level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.5F, 1.4F);
                }
                case ACTION_PLACE_JAR -> {
                    BlockPos jar = BlockPos.of(data.getLong("jar"));
                    if (!isJarNear(level, pos, jar)) return;
                    BlockState js = level.getBlockState(jar);
                    JarPowder powder = FluxJarBlock.powder(js);
                    if (powder == null) return;
                    ItemStack one = new ItemStack(powder.item());
                    if (!mortar.canAdd(one)) {
                        refuse(player, mortar, one);
                        return;
                    }
                    do {
                        mortar.add(FluxJarBlock.takeOne(level, jar, js));
                        js = level.getBlockState(jar);
                    } while (data.getBoolean("all") && FluxJarBlock.powder(js) == powder && mortar.canAdd(one));
                }
                case ACTION_DISTRIBUTE -> {
                    JarPowder powder = pourable(mortar);
                    if (powder == null) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.mortar_not_powder"), true);
                        return;
                    }
                    int left = distribute(level, pos, mortar, powder);
                    if (left > 0) player.displayClientMessage(Component.translatable("message.immersivesmithing.jars_full"), true);
                }
                case ACTION_POUR -> {
                    BlockPos jar = BlockPos.of(data.getLong("jar"));
                    if (!isJarNear(level, pos, jar)) return;
                    JarPowder powder = pourable(mortar);
                    if (powder == null) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.mortar_not_powder"), true);
                        return;
                    }
                    BlockState js = level.getBlockState(jar);
                    int put = FluxJarBlock.add(level, jar, js, powder, mortar.count());
                    if (put <= 0) {
                        player.displayClientMessage(Component.translatable(FluxJarBlock.fill(js) >= FluxJarBlock.MAX
                                ? "message.immersivesmithing.jar_full" : "message.immersivesmithing.jar_other"), true);
                        return;
                    }
                    mortar.shrink(put);
                }
                case ACTION_TAKE -> {
                    List<ItemStack> all = mortar.takeAll();
                    if (all.isEmpty()) return;
                    for (ItemStack s : all) ItemHandlerHelper.giveItemToPlayer(player, s);
                    level.playSound(null, pos, SoundEvents.SAND_HIT, SoundSource.BLOCKS, 0.6F, 1.3F);
                }
                case ACTION_STROKE -> {
                    if (mortar.isEmpty()) {
                        level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.4F, 0.7F);
                        return;
                    }
                    ItemStack before = mortar.getContents().get(0).copyWithCount(1);
                    int r = mortar.stroke(level.getGameTime());
                    double x = pos.getX() + 0.5, y = pos.getY() + (MortarBlock.FLOOR + 1.5) / 16.0, z = pos.getZ() + 0.5;
                    // крошки того, что толкут, разлетаются из чаши
                    level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, before), x, y, z,
                            r < 0 ? 3 : 8, 0.08, 0.02, 0.08, 0.06);
                    level.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.6F,
                            0.8F + level.random.nextFloat() * 0.3F);
                    if (r >= 0) level.playSound(null, pos, SoundEvents.SAND_HIT, SoundSource.BLOCKS, 0.5F, 1.2F);
                    if (r == 1) {
                        ItemStack result = mortar.getContents().get(0).copyWithCount(1);
                        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, result), x, y + 0.05, z,
                                16, 0.1, 0.03, 0.1, 0.08);
                        level.playSound(null, pos, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 0.8F, 1.1F);
                    }
                }
                default -> {}
            }
        }

        private static void refuse(Player player, MortarBlockEntity mortar, ItemStack stack) {
            String key = mortar.count() >= com.immersivesmithing.recipe.MortarRecipes.CAPACITY
                    ? "message.immersivesmithing.mortar_full"
                    : !com.immersivesmithing.recipe.MortarRecipes.isIngredient(stack)
                    ? "message.immersivesmithing.mortar_not_ingredient" : "message.immersivesmithing.mortar_mix";
            player.displayClientMessage(Component.translatable(key), true);
        }
    }
}
