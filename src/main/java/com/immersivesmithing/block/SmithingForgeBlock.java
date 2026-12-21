package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.Heat;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Кузнечный горн — здесь металл нагревают перед ковкой.
 * <ul>
 *   <li>ПКМ топливом (уголь, древесный уголь, дрова — любое печное топливо) — подкинуть;</li>
 *   <li>ПКМ слитком или заготовкой — положить на угли (одну штуку);</li>
 *   <li>ПКМ пустыми клещами — зажать раскалённый металл в губках, клещами с металлом — положить его на угли;
 *       пустой рукой — взять только остывший;</li>
 *   <li>ПКМ пустой рукой по пустому горну — сколько осталось топлива.</li>
 * </ul>
 * Горн горит, пока есть топливо (металл можно класть и забирать — он не гаснет). Стоять на горящем горне больно.
 */
public class SmithingForgeBlock extends BaseEntityBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public static final MapCodec<SmithingForgeBlock> CODEC = simpleCodec(SmithingForgeBlock::new);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    /** Корпус до 10/16 и бортик до 14/16 по краям; угли на высоте 11/16. */
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 0, 0, 16, 11, 16),
            Block.box(0, 11, 0, 16, 14, 2),
            Block.box(0, 11, 14, 16, 14, 16),
            Block.box(0, 11, 2, 2, 14, 14),
            Block.box(14, 11, 2, 16, 14, 14));

    public SmithingForgeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false).setValue(Waterlog.WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT, Waterlog.WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
        return Waterlog.place(defaultBlockState(), ctx);
    }

    @Override
    protected net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return Waterlog.fluid(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.core.Direction dir, BlockState neighbor,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        Waterlog.tick(state, level, pos);
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SmithingForgeBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                            BlockEntityType<T> type) {
        return level.isClientSide ? null
                : createTickerHelper(type, ModBlockEntities.SMITHING_FORGE.get(), SmithingForgeBlockEntity::serverTick);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof SmithingForgeBlockEntity forge) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, forge.take());
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    // ---------- Взаимодействие ----------

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SmithingForgeBlockEntity forge)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // Клещи: с металлом в губках — положить на угли, пустыми — взять металл любой температуры
        if (stack.is(ModTags.TONGS)) {
            ItemStack held = SmithingTongsItem.getHeld(stack);
            if (!held.isEmpty()) {
                if (!held.is(ModTags.ANVIL_WORKABLE) && !com.immersivesmithing.smithing.Blanks.isBlank(held) && !held.is(ModItems.WORKPIECE.get()) && !com.immersivesmithing.smithing.ToolParts.isPart(held)
                        && !held.is(ModItems.RAW_CRUCIBLE.get()) && !com.immersivesmithing.smithing.Crucible.is(held)) {
                    // готовый тигель плавит на углях (железо — на пределе горна с мехами); сырой кварцевый обжигают в печи
                    if (!level.isClientSide && SmithingForgeBlockEntity.isRawCrucible(held)) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.use_furnace"), true);
                    }
                    return ItemInteractionResult.FAIL;
                }
                if (!forge.getContent().isEmpty()) {
                    if (!level.isClientSide) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.occupied"), true);
                    }
                    return ItemInteractionResult.sidedSuccess(level.isClientSide);
                }
                if (!level.isClientSide && forge.insert(held)) {
                    held.shrink(1);
                    SmithingTongsItem.setHeld(stack, held);
                    level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 1.0F, 0.8F);
                    if (forge.getFuel() == 0) {
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.no_fuel"), true);
                    }
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (forge.getContent().isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) {
                SmithingTongsItem.setHeld(stack, forge.take());
                level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 1.0F, 0.9F);
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Металл — на угли
        if (stack.is(ModTags.ANVIL_WORKABLE) || com.immersivesmithing.smithing.Blanks.isBlank(stack) || stack.is(ModItems.WORKPIECE.get())
                || com.immersivesmithing.smithing.ToolParts.isPart(stack) || stack.is(ModItems.RAW_CRUCIBLE.get())
                || com.immersivesmithing.smithing.Crucible.is(stack)) {
            if (!forge.getContent().isEmpty()) {
                if (!level.isClientSide) {
                    player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.occupied"), true);
                }
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!level.isClientSide && forge.insert(stack)) {
                stack.shrink(1); // и в креативе: предмет переходит в блок, а не копируется
                level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 1.0F, 0.8F);
                if (forge.getFuel() == 0) {
                    player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.no_fuel"), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Растопка (бумага, палки) — в негорящий горн, перед углём; в горящий палки идут как топливо
        if (stack.is(ModTags.KINDLING) && !forge.isLit()) {
            if (!level.isClientSide) {
                if (forge.addKindling(stack)) {
                    stack.consume(1, player);
                    level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.8F, 0.9F);
                } else {
                    player.displayClientMessage(Component.translatable(forge.isSmoldering()
                            ? "message.immersivesmithing.forge.smoldering"
                            : "message.immersivesmithing.forge.kindling_full"), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Огниво — поджечь растопку (дальше раздувать мехами)
        if (stack.is(net.minecraft.world.item.Items.FLINT_AND_STEEL)) {
            if (!level.isClientSide) {
                SmithingForgeBlockEntity.Ignite r = forge.ignite();
                if ((r == SmithingForgeBlockEntity.Ignite.OK || r == SmithingForgeBlockEntity.Ignite.LIT)
                        && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                    com.immersivesmithing.advancement.SmithingAdvancements.forgeLit(sp);
                }
                switch (r) {
                    case OK -> {
                        level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F,
                                0.9F + level.random.nextFloat() * 0.2F);
                        stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                        player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.ignited",
                                SmithingForgeBlockEntity.PUMPS_TO_LIGHT), true);
                    }
                    case LIT -> {
                        level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
                        stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                    }
                    case BURNING -> player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.already_lit"), true);
                    case NO_KINDLING -> player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.need_kindling",
                            forge.getKindling(), SmithingForgeBlockEntity.KINDLING_NEEDED), true);
                    case NO_FUEL -> player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.no_fuel"), true);
                    case WET -> player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.wet",
                            (forge.getDryTicks() + 19) / 20 / 60, String.format("%02d", (forge.getDryTicks() + 19) / 20 % 60)), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Ифритовый порошок — разжечь уголь сразу, без растопки и мехов
        if (stack.is(net.minecraft.world.item.Items.BLAZE_POWDER)) {
            if (!level.isClientSide) {
                SmithingForgeBlockEntity.Ignite r = forge.igniteNow();
                if (r == SmithingForgeBlockEntity.Ignite.LIT && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                    com.immersivesmithing.advancement.SmithingAdvancements.forgeLit(sp);
                }
                switch (r) {
                    case LIT -> {
                        stack.consume(1, player);
                        level.playSound(null, pos, SoundEvents.BLAZE_SHOOT, SoundSource.BLOCKS, 0.6F, 1.2F);
                    }
                    case BURNING -> player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.already_lit"), true);
                    case NO_FUEL -> player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.no_fuel"), true);
                    case WET -> player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.wet",
                            (forge.getDryTicks() + 19) / 20 / 60, String.format("%02d", (forge.getDryTicks() + 19) / 20 % 60)), true);
                    default -> {}
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        // Топливо: в холодный горн — только на полную растопку (ифритовый уголь — без неё)
        if (SmithingForgeBlockEntity.isFuel(stack) && !forge.canTakeFuel(stack)) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.need_kindling",
                        forge.getKindling(), SmithingForgeBlockEntity.KINDLING_NEEDED), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (SmithingForgeBlockEntity.isFuel(stack)) {
            if (!level.isClientSide) {
                if (forge.addFuel(stack)) {
                    ItemStack remainder = stack.getCraftingRemainingItem();
                    stack.consume(1, player);
                    if (!remainder.isEmpty()) ItemHandlerHelper.giveItemToPlayer(player, remainder);
                    // куски угля с хрустом ссыпаются на угли
                    level.playSound(null, pos, SoundEvents.TUFF_PLACE, SoundSource.BLOCKS, 0.7F, 1.3F + level.random.nextFloat() * 0.2F);
                    level.playSound(null, pos, SoundEvents.GRAVEL_FALL, SoundSource.BLOCKS, 0.4F, 1.5F);
                } else {
                    player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.fuel_full"), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // дрова, доски и прочее печное топливо горну не годятся
        if (SmithingForgeBlockEntity.isWrongFuel(stack)) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.immersivesmithing.forge.only_coal"), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SmithingForgeBlockEntity forge)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;

        if (!forge.getContent().isEmpty()) {
            if (!player.getMainHandItem().isEmpty()) {
                // в руке посторонний предмет (клещи и металл обработаны раньше) — брать нечем, молча
            } else {
                Heat.burnHand(player, forge.getTemperature());
                ItemHandlerHelper.giveItemToPlayer(player, forge.take());
                level.playSound(null, pos, ModSounds.WORKPIECE_TAKE.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
            }
        } else {
            return InteractionResult.PASS; // топливо и прочее показывает кузнечный фартук
        }
        return InteractionResult.CONSUME;
    }

    // ---------- Огонь ----------

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        // горит или разгорается — жжёт, как магма, кратно жару; раскалённый металл на углях — тоже
        if (level.getBlockEntity(pos) instanceof SmithingForgeBlockEntity forge) {
            float t = forge.surfaceTemperature();
            if (!forge.getContent().isEmpty()) t = Math.max(t, forge.getTemperature());
            com.immersivesmithing.smithing.WaterQuench.burnFeet(level, entity, t);
        }
        super.stepOn(level, pos, state, entity);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        double x = pos.getX() + 0.2 + random.nextDouble() * 0.6;
        double y = pos.getY() + 11.5 / 16.0;
        double z = pos.getZ() + 0.2 + random.nextDouble() * 0.6;
        // искорки жара взлетают над углями; с мехами — чаще и выше
        float air = level.getBlockEntity(pos) instanceof SmithingForgeBlockEntity forge ? forge.getAir() : 0;
        float embers = 0.45F + air * 1.2F;
        for (int i = (int) embers + (random.nextFloat() < embers % 1 ? 1 : 0); i > 0; i--) {
            level.addParticle(com.immersivesmithing.registry.ModParticles.EMBER.get(),
                    pos.getX() + 0.2 + random.nextDouble() * 0.6, y + 0.02, pos.getZ() + 0.2 + random.nextDouble() * 0.6,
                    (random.nextDouble() - 0.5) * 0.02, 0.03 + random.nextDouble() * 0.04 + air * 0.04,
                    (random.nextDouble() - 0.5) * 0.02);
        }
        if (random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.SMOKE, x, y + 0.2, z, 0, 0.03, 0);
        }
        // тлеющие угли: мелкие огоньки и искорки из кучи
        if (random.nextInt(2) == 0) {
            level.addParticle(ParticleTypes.SMALL_FLAME, pos.getX() + 0.2 + random.nextDouble() * 0.6, y + 0.03,
                    pos.getZ() + 0.2 + random.nextDouble() * 0.6, 0, 0.004, 0);
        }
        if (random.nextInt(12) == 0) {
            level.playLocalSound(pos.getX() + 0.5, y, pos.getZ() + 0.5, SoundEvents.FURNACE_FIRE_CRACKLE,
                    SoundSource.BLOCKS, 0.8F, 0.9F + random.nextFloat() * 0.2F, false);
        }
    }
}
