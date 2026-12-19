package com.immersivesmithing.block;

import com.immersivesmithing.smithing.ToolParts;
import net.minecraft.world.item.Items;
import com.immersivesmithing.item.WireBrushItem;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import org.joml.Vector3f;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity.StrikeResult;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.recipe.AnvilForgingRecipe;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Heat;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import com.immersivesmithing.registry.ModParticles;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import com.immersivesmithing.registry.ModBlockEntities;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Кузнечная наковальня.
 * <ul>
 *   <li>ПКМ слитком — положить металл (ещё слитки того же металла докладываются сверху);</li>
 *   <li>ПКМ молотом — удар по вокселю под прицелом в текущем режиме молота;</li>
 *   <li>ПКМ пустой рукой или клещами — забрать заготовку / готовую деталь.</li>
 * </ul>
 */
public class SmithingAnvilBlock extends BaseEntityBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public static final MapCodec<SmithingAnvilBlock> CODEC = simpleCodec(SmithingAnvilBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** Свет от раскалённого металла на наковальне (0..15), обновляется по мере остывания. */
    public static final IntegerProperty GLOW = IntegerProperty.create("glow", 0, 15);

    /** Длинная ось вдоль X (FACING north/south). */
    private static final VoxelShape SHAPE_X = Shapes.or(
            Block.box(2, 0, 4, 14, 4, 12),
            Block.box(5, 4, 6, 11, 8, 10),
            Block.box(1, 8, 4, 15, 12, 12));
    /** Длинная ось вдоль Z (FACING east/west). */
    private static final VoxelShape SHAPE_Z = Shapes.or(
            Block.box(4, 0, 2, 12, 4, 14),
            Block.box(6, 4, 5, 10, 8, 11),
            Block.box(4, 8, 1, 12, 12, 15));

    /** Задержка между ударами молота, в тиках. */
    private static final int HAMMER_COOLDOWN_TICKS = 6;

    public SmithingAnvilBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(GLOW, 0)
                .setValue(Waterlog.WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    // ---------- Состояние и форма ----------

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, GLOW, Waterlog.WATERLOGGED);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return Waterlog.place(defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()), context);
    }

    @Override
    protected net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return Waterlog.fluid(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        Waterlog.tick(state, level, pos);
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    /** Наступил на наковальню с раскалённым металлом — жжёт, как магма, кратно жару. */
    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.Entity entity) {
        if (level.getBlockEntity(pos) instanceof SmithingAnvilBlockEntity anvil && !anvil.isEmpty()) {
            com.immersivesmithing.smithing.WaterQuench.burnFeet(level, entity, anvil.getTemperature());
        }
        super.stepOn(level, pos, state, entity);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    private static VoxelShape baseShape(BlockState state) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? SHAPE_X : SHAPE_Z;
    }

    /** Форма для выделения и кликов включает воксели заготовки — так по ним можно попасть. */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape base = baseShape(state);
        if (level.getBlockEntity(pos) instanceof SmithingAnvilBlockEntity anvil && anvil.hasWorkpiece()) {
            return anvil.fullShape(base);
        }
        return base;
    }

    /** Коллизия — только сама наковальня, заготовка не мешает ходить. */
    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return baseShape(state);
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ---------- BlockEntity ----------

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SmithingAnvilBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                            BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.SMITHING_ANVIL.get(), SmithingAnvilBlockEntity::serverTick);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof SmithingAnvilBlockEntity anvil) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, anvil.takeContents());
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    // ---------- Взаимодействие ----------

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SmithingAnvilBlockEntity anvil)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        // веник обрабатывает клик сам (BroomItem#useOn)
        if (stack.getItem() instanceof com.immersivesmithing.item.BroomItem) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        // бура: горячий (от 650 °C) чистый металл посыпают — минуту в горне он не покрывается окалиной
        if (stack.is(ModItems.BORAX.get())) {
            if (anvil.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) sprinkleBorax(anvil, (ServerLevel) level, pos, player, stack);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // огненный порошок: флюс лучше буры — выжигает окалину и подогревает металл
        if (stack.is(net.minecraft.world.item.Items.BLAZE_POWDER)) {
            if (anvil.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) sprinkleBlaze(anvil, (ServerLevel) level, pos, player, stack);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // засыпана окалиной — ковать нельзя (класть металл, бить), пока не подметут; чистить щёткой можно всегда,
        // забрать металл пустыми клещами тоже
        boolean work = stack.is(ModTags.HAMMERS)
                || stack.is(ModTags.ANVIL_WORKABLE) || stack.is(ModItems.WORKPIECE.get()) || isPlaceable(stack)
                || (stack.is(ModTags.TONGS) && SmithingTongsItem.isHolding(stack));
        if (work && anvil.isDirty()) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.immersivesmithing.anvil_dirty"), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Молот: обычный ПКМ открывает сцену ковки (Diegesis, см. AnvilStation).
        // Сюда доходим, когда сцена не открылась — например, при Shift + ПКМ: быстрый удар по взгляду.
        if (stack.is(ModTags.HAMMERS)) {
            if (!anvil.hasWorkpiece()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            // куют только в сцене (обычный ПКМ молотом) — там шкала ритма
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.immersivesmithing.forge_in_scene"), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Металлическая щётка: проход снимает слой окалины
        if (stack.is(ModItems.WIRE_BRUSH.get())) {
            if (anvil.getScale() <= 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (player.getCooldowns().isOnCooldown(stack.getItem())) return ItemInteractionResult.CONSUME;
            if (!level.isClientSide) brush(anvil, (ServerLevel) level, pos, player, stack, hand);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Клещи: с металлом в губках — положить на наковальню, пустыми — зажать то, что на ней лежит
        if (stack.is(ModTags.TONGS)) {
            ItemStack held = SmithingTongsItem.getHeld(stack);
            if (!held.isEmpty()) {
                if (held.is(ModItems.WORKPIECE.get())) {
                    if (!anvil.isEmpty()) return ItemInteractionResult.FAIL;
                    if (!level.isClientSide && anvil.loadWorkpiece(held)) {
                        SmithingTongsItem.setHeld(stack, ItemStack.EMPTY);
                        level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
                        announceTarget(player, anvil.getTargetRecipe(), anvil);
                    }
                    return ItemInteractionResult.sidedSuccess(level.isClientSide);
                }
                if (isPlaceable(held)) {
                    if (!level.isClientSide && anvil.placePart(held)) {
                        SmithingTongsItem.setHeld(stack, ItemStack.EMPTY);
                        level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
                    }
                    return ItemInteractionResult.sidedSuccess(level.isClientSide);
                }
                if (held.is(ModTags.ANVIL_WORKABLE)) {
                    if (!anvil.canAcceptIngot(held)) return ItemInteractionResult.FAIL;
                    if (!level.isClientSide) {
                        boolean first = !anvil.hasWorkpiece();
                        anvil.addIngot(held);
                        held.shrink(1);
                        SmithingTongsItem.setHeld(stack, held);
                        level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
                        if (first) announceTarget(player, anvil.getTargetRecipe(), anvil);
                    }
                    return ItemInteractionResult.sidedSuccess(level.isClientSide);
                }
                return ItemInteractionResult.FAIL;
            }
            if (anvil.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) {
                SmithingTongsItem.setHeld(stack, anvil.takeContents());
                level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Положить деталь рукой (остывшую; горячую — клещами)
        if (isPlaceable(stack)) {
            if (!anvil.isEmpty()) return ItemInteractionResult.FAIL;
            if (!level.isClientSide && anvil.placePart(stack)) {
                stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
                level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Вернуть недокованную заготовку
        if (stack.is(ModItems.WORKPIECE.get())) {
            if (!anvil.isEmpty()) return ItemInteractionResult.FAIL;
            if (!level.isClientSide && anvil.loadWorkpiece(stack)) {
                stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
                level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
                announceTarget(player, anvil.getTargetRecipe(), anvil);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Положить / доложить слиток
        if (stack.is(ModTags.ANVIL_WORKABLE)) {
            if (!anvil.canAcceptIngot(stack)) return ItemInteractionResult.FAIL;
            if (!level.isClientSide) {
                boolean first = !anvil.hasWorkpiece();
                anvil.addIngot(stack);
                stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
                level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
                if (first) announceTarget(player, anvil.getTargetRecipe(), anvil);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /** Что кладётся на наковальню, как готовая деталь: детали и лом (лом не куют — сцена для него не откроется). */
    private static boolean isPlaceable(ItemStack stack) {
        return ToolParts.isPart(stack) || com.immersivesmithing.smithing.Scrap.is(stack);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SmithingAnvilBlockEntity anvil)) {
            return InteractionResult.PASS;
        }
        // Шаблон выбирается только в оверлее сцены ковки (ПКМ молотом). Пустой рукой — забрать; горячее — только клещами.
        // Сюда приходят и клики с посторонним предметом в руке (ванильный «PASS_TO_DEFAULT») — брать нечем.
        if (!anvil.isEmpty() && !player.getMainHandItem().isEmpty()) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!anvil.isEmpty()) {
            if (!level.isClientSide) {
                Heat.burnHand(player, anvil.getTemperature());
                take(anvil, level, pos, player);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    // ---------- Логика ----------

    /** Проход щёткой: слой окалины долой, хлопья окалины сыплются с заготовки. */
    private static void brush(SmithingAnvilBlockEntity anvil, ServerLevel level, BlockPos pos, Player player,
                              ItemStack brush, InteractionHand hand) {
        int left = anvil.brush();
        anvil.addDebris(4); // счищенная окалина ложится на наковальню
        level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 1.0F,
                0.8F + level.random.nextFloat() * 0.3F);
        Vec3 at = Vec3.atLowerCornerOf(pos).add(0.5, AnvilGeometry.SURFACE_Y + AnvilGeometry.VOXEL * 2, 0.5);
        level.sendParticles(new DustParticleOptions(new Vector3f(0.16F, 0.13F, 0.11F), 0.8F),
                at.x, at.y, at.z, 14, 0.12, 0.02, 0.06, 0.02);
        level.sendParticles(ParticleTypes.ASH, at.x, at.y, at.z, 6, 0.12, 0.02, 0.06, 0.0);
        brush.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
        player.getCooldowns().addCooldown(brush.getItem(), WireBrushItem.COOLDOWN_TICKS);
        if (left == 0) {
            level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 0.6F, 1.6F);
            player.displayClientMessage(Component.translatable("message.immersivesmithing.scale_cleaned"), true);
        }
    }

    /**
     * Проход щёткой из сцены ковки (щётка берётся из инвентаря): слой окалины долой, мелкие искры и окалина
     * разлетаются, счищенное ложится на наковальню.
     */
    public static void sceneBrush(SmithingAnvilBlockEntity anvil, ServerLevel level, BlockPos pos, Player player,
                                  ItemStack brush) {
        if (anvil.getScale() <= 0) return;
        // чистить щёткой можно и на грязной наковальне (ковать на ней нельзя — это проверяет удар молотом)
        int left = anvil.brush();
        anvil.addDebris(4);
        level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 1.0F,
                0.8F + level.random.nextFloat() * 0.3F);
        Vec3 at = Vec3.atLowerCornerOf(pos).add(0.5, AnvilGeometry.SURFACE_Y + AnvilGeometry.VOXEL * 2, 0.5);
        level.sendParticles(ModParticles.spark(anvil.getAlloy()), at.x, at.y, at.z, 8, 0.1, 0.01, 0.05, 0.06);
        level.sendParticles(new DustParticleOptions(new Vector3f(0.16F, 0.13F, 0.11F), 0.6F),
                at.x, at.y, at.z, 10, 0.12, 0.02, 0.06, 0.02);
        brush.hurtAndBreak(1, level, player instanceof net.minecraft.server.level.ServerPlayer sp ? sp : null, item -> {});
        player.getCooldowns().addCooldown(brush.getItem(), WireBrushItem.COOLDOWN_TICKS);
        if (left == 0) {
            level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 0.6F, 1.6F);
            player.displayClientMessage(Component.translatable("message.immersivesmithing.scale_cleaned"), true);
        }
    }

    /**
     * Посыпать бурой металл на наковальне: только горячий (от {@link com.immersivesmithing.smithing.Flux#MIN_TEMPERATURE})
     * и чистый — окалину сначала счищают щёткой. Тратит одну буру (кроме творческого режима).
     */
    private static void sprinkleBorax(SmithingAnvilBlockEntity anvil, ServerLevel level, BlockPos pos, Player player,
                                      ItemStack borax) {
        if (anvil.getTemperature() < com.immersivesmithing.smithing.Flux.MIN_TEMPERATURE) {
            player.displayClientMessage(Component.translatable("message.immersivesmithing.borax_cold",
                    Math.round(com.immersivesmithing.smithing.Flux.MIN_TEMPERATURE)), true);
            return;
        }
        if (anvil.getScaleLevel() > 0.001F) {
            player.displayClientMessage(Component.translatable("message.immersivesmithing.borax_scaled"), true);
            return;
        }
        anvil.applyFlux();
        if (!player.getAbilities().instabuild) borax.shrink(1);
        level.playSound(null, pos, SoundEvents.SAND_PLACE, SoundSource.PLAYERS, 0.7F, 1.4F + level.random.nextFloat() * 0.2F);
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.25F, 1.8F);
        Vec3 at = Vec3.atLowerCornerOf(pos).add(0.5, AnvilGeometry.SURFACE_Y + AnvilGeometry.VOXEL * 2, 0.5);
        level.sendParticles(new DustParticleOptions(new Vector3f(0.95F, 0.95F, 0.92F), 0.7F),
                at.x, at.y + 0.05, at.z, 16, 0.12, 0.04, 0.08, 0.02);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, at.x, at.y, at.z, 3, 0.08, 0.01, 0.05, 0.01);
        player.displayClientMessage(Component.translatable("message.immersivesmithing.borax_applied"), true);
    }

    /**
     * Посыпать огненным порошком: как бура, но окалину счищать не надо — порошок вспыхивает и выжигает её, а заодно
     * подогревает металл. Горячий нужен так же (от {@link com.immersivesmithing.smithing.Flux#MIN_TEMPERATURE}).
     */
    private static void sprinkleBlaze(SmithingAnvilBlockEntity anvil, ServerLevel level, BlockPos pos, Player player,
                                      ItemStack powder) {
        if (anvil.getTemperature() < com.immersivesmithing.smithing.Flux.MIN_TEMPERATURE) {
            player.displayClientMessage(Component.translatable("message.immersivesmithing.borax_cold",
                    Math.round(com.immersivesmithing.smithing.Flux.MIN_TEMPERATURE)), true);
            return;
        }
        boolean scaled = anvil.getScaleLevel() > 0.001F;
        anvil.blazeFlux();
        if (scaled) anvil.addDebris(4);   // выгоревшая окалина осыпается на наковальню
        if (!player.getAbilities().instabuild) powder.shrink(1);
        level.playSound(null, pos, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.5F, 1.4F + level.random.nextFloat() * 0.2F);
        level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.4F, 1.6F);
        Vec3 at = Vec3.atLowerCornerOf(pos).add(0.5, AnvilGeometry.SURFACE_Y + AnvilGeometry.VOXEL * 2, 0.5);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, at.x, at.y + 0.02, at.z, 14, 0.12, 0.02, 0.08, 0.02);
        level.sendParticles(ModParticles.spark(anvil.getAlloy()), at.x, at.y, at.z, 10, 0.1, 0.01, 0.06, 0.08);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, at.x, at.y, at.z, 4, 0.08, 0.01, 0.05, 0.01);
        player.displayClientMessage(Component.translatable(scaled ? "message.immersivesmithing.blaze_burned"
                : "message.immersivesmithing.blaze_applied"), true);
    }

    /** Взмах веником из сцены ковки: сметает несколько кусочков окалины с наковальни. */
    public static void sceneSweep(SmithingAnvilBlockEntity anvil, ServerLevel level, BlockPos pos, Player player,
                                  ItemStack broom) {
        if (anvil.getDebris() <= 0) return;
        int left = anvil.sweep(3);
        level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 1.0F,
                0.9F + level.random.nextFloat() * 0.2F);
        broom.hurtAndBreak(1, level, player instanceof net.minecraft.server.level.ServerPlayer sp ? sp : null, item -> {});
        player.getCooldowns().addCooldown(broom.getItem(), 8);
        if (left == 0) {
            level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 0.6F, 1.5F);
            player.displayClientMessage(Component.translatable("message.immersivesmithing.swept"), true);
        }
    }

    private static void take(SmithingAnvilBlockEntity anvil, Level level, BlockPos pos, Player player) {
        ItemHandlerHelper.giveItemToPlayer(player, anvil.takeContents());
        level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
    }

    private static void announceTarget(Player player, Optional<RecipeHolder<AnvilForgingRecipe>> target,
                                       SmithingAnvilBlockEntity anvil) {
        // шаблон видно в сцене ковки — сообщаем только, если из металла ничего нельзя выковать
        // форма по умолчанию не выбрана — это нормально; сообщаем, только если выковать нечего вовсе
        if (anvil.availableRecipes().isEmpty()) {
            player.displayClientMessage(Component.translatable("message.immersivesmithing.no_recipes"), true);
        }
    }

    /**
     * Удар молота в ритм (из сцены Diegesis): меняет сетку по зоне шкалы, играет звук, сыплет искрами,
     * тратит прочность и ставит задержку.
     */
    public static StrikeResult performStrike(SmithingAnvilBlockEntity anvil, ServerLevel level, BlockPos pos,
                                             Player player, ItemStack hammer, InteractionHand hand,
                                             com.immersivesmithing.smithing.RhythmForging.Zone zone) {
        if (anvil.getMetal() == null) return StrikeResult.NO_EFFECT;
        if (anvil.isDirty()) {
            // окалина засыпала наковальню — сначала подмести
            player.displayClientMessage(Component.translatable("message.immersivesmithing.anvil_dirty"), true);
            player.getCooldowns().addCooldown(hammer.getItem(), HAMMER_COOLDOWN_TICKS);
            return StrikeResult.NO_EFFECT;
        }
        Direction facing = anvil.getFacing();
        Vec3 at = strikePoint(anvil, pos, facing);
        com.immersivesmithing.smithing.Alloy alloy = anvil.getAlloy();   // до удара: после завершения металла на наковальне нет

        StrikeResult result = anvil.strike(zone, level.random);
        if (result == StrikeResult.MISSED) {
            // мимо заготовки — звонко по наковальне, молот всё равно изнашивается
            level.playSound(null, pos, ModSounds.ANVIL_HIT.get(), SoundSource.BLOCKS, 0.6F,
                    1.45F + (level.random.nextFloat() - 0.5F) * 0.1F);
            level.sendParticles(ModParticles.spark(alloy), at.x, at.y, at.z, 2, 0.02, 0.0, 0.02, 0.08);
            hammer.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            player.getCooldowns().addCooldown(hammer.getItem(), HAMMER_COOLDOWN_TICKS);
            return result;
        }
        if (result == StrikeResult.SCALED) {
            // окалина: молот глухо стучит по корке, пока её не счистят щёткой
            level.playSound(null, pos, ModSounds.ANVIL_HIT.get(), SoundSource.BLOCKS, 0.4F, 0.7F + (level.random.nextFloat() - 0.5F) * 0.06F);
            player.displayClientMessage(Component.translatable("message.immersivesmithing.scaled"), true);
            player.getCooldowns().addCooldown(hammer.getItem(), HAMMER_COOLDOWN_TICKS);
            return result;
        }
        if (result == StrikeResult.TOO_COLD) {
            // холодный металл: глухой стук, без искр
            level.playSound(null, pos, ModSounds.ANVIL_HIT.get(), SoundSource.BLOCKS, 0.4F, 0.6F + (level.random.nextFloat() - 0.5F) * 0.06F);
            player.displayClientMessage(Component.translatable("message.immersivesmithing.too_cold"), true);
            player.getCooldowns().addCooldown(hammer.getItem(), HAMMER_COOLDOWN_TICKS);
            return result;
        }

        // точный удар звенит чисто, кривой — глуше
        float pitch = (result == StrikeResult.BENT ? 0.82F : 1.0F) + (level.random.nextFloat() - 0.5F) * 0.08F;
        float volume = result == StrikeResult.NO_EFFECT ? 0.5F : 1.0F;
        level.playSound(null, pos, ModSounds.ANVIL_HIT.get(), SoundSource.BLOCKS, volume, pitch);

        // от раскалённого металла при ударе отлетают чешуйки окалины — копятся на наковальне
        if (com.immersivesmithing.smithing.Scale.HIT_DEBRIS && result != StrikeResult.NO_EFFECT && level.random.nextFloat() < 0.4F) anvil.addDebris(1);
        int sparks = result == StrikeResult.NO_EFFECT ? 4 : 10 + level.random.nextInt(7);
        // первые удары по заготовке — самые искристые: с неё слетает корка
        int early = result == StrikeResult.NO_EFFECT || result == StrikeResult.COMPLETED ? 0 : Math.max(0, 6 - anvil.getHits());
        sparks += early * 5;
        level.sendParticles(ModParticles.flash(alloy), at.x, at.y, at.z, 1, 0, 0, 0, 0);
        // искры — веером во все стороны от места удара, низко над наковальней
        for (int i = 0; i < sparks; i++) {
            double a = level.random.nextDouble() * Math.PI * 2;
            double s = (0.12 + level.random.nextDouble() * 0.16) * (1 + early * 0.05);
            level.sendParticles(ModParticles.spark(alloy), at.x, at.y, at.z, 0,
                    Math.cos(a) * s, level.random.nextDouble() * 0.08, Math.sin(a) * s, 1.0);
        }
        // чешуйки окалины разлетаются от места удара по наковальне и остывают на ней
        if (result != StrikeResult.NO_EFFECT) {
            int flakes = level.random.nextInt(3) == 0 ? 2 : 1;
            level.sendParticles(ModParticles.SCALE_FLAKE.get(), at.x, at.y, at.z, flakes, 0.01, 0.0, 0.01, 0);
        }

        if (result == StrikeResult.COMPLETED) {
            level.playSound(null, pos, ModSounds.WORKPIECE_COMPLETE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
            level.sendParticles(ModParticles.spark(alloy),
                    pos.getX() + 0.5, pos.getY() + AnvilGeometry.SURFACE_Y + 0.08, pos.getZ() + 0.5,
                    40, 0.18, 0.02, 0.18, 0.2);
            player.displayClientMessage(Component.translatable("message.immersivesmithing.completed",
                    anvil.getResult().getHoverName()), true);
        }

        hammer.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
        player.getCooldowns().addCooldown(hammer.getItem(), HAMMER_COOLDOWN_TICKS);
        return result;
    }

    /** Где приходится удар: середина металла в полосе следующего удара, сверху. */
    private static Vec3 strikePoint(SmithingAnvilBlockEntity anvil, BlockPos pos, Direction facing) {
        // сборная пластина — удар в середину участка, что сейчас под молотом
        int[] spot = anvil.plateSpot();
        if (spot != null) {
            return AnvilGeometry.voxelCenterWorld(pos, facing, (spot[0] + spot[2] + 1) / 2, 0, (spot[1] + spot[3] + 1) / 2)
                    .add(0, AnvilGeometry.VOXEL * 0.5, 0);
        }
        com.immersivesmithing.smithing.Metal metal = anvil.getMetal();
        int strip = anvil.getStrikeStrip();
        float sumX = 0, sumZ = 0;
        int n = 0;
        if (metal != null && strip >= 0) {
            for (var p : metal.pixels()) {
                if (com.immersivesmithing.smithing.Stretch.strip(p) != strip) continue;
                sumX += p.x() / (float) com.immersivesmithing.smithing.Metal.SUB;
                sumZ += p.z() / (float) com.immersivesmithing.smithing.Metal.SUB;
                n++;
            }
        }
        if (n == 0) return Vec3.atLowerCornerOf(pos).add(0.5, AnvilGeometry.SURFACE_Y + AnvilGeometry.VOXEL, 0.5);
        return AnvilGeometry.voxelCenterWorld(pos, facing, Math.round(sumX / n), 0, Math.round(sumZ / n))
                .add(0, AnvilGeometry.VOXEL * 0.5, 0);
    }
}
