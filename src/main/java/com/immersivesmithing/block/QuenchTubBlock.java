package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.MetalVesselBlockEntity;
import com.immersivesmithing.block.entity.QuenchTubBlockEntity;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Tempering;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidUtil;
import org.jetbrains.annotations.Nullable;

/**
 * Закалочный чан — вытянутая деревянная лохань 14 × 8 пикселей высотой 8, посередине блока. Наполняется ведром
 * воды или масла (своё «Ведро масла» или ведро «масляной» жидкости другого мода), вычерпывается пустым ведром.
 * ПКМ клещами с горячей деталью — положить на дно (650..750 °C — настоящая закалка, холоднее — поверхностная); Shift + ПКМ — достать.
 */
public class QuenchTubBlock extends MetalVesselBlock {
    public static final MapCodec<QuenchTubBlock> CODEC = simpleCodec(QuenchTubBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    /** Дно детали и поверхность полного чана, доли блока (уровень жидкости — {@link QuenchTubBlockEntity#surfaceY}). */
    public static final double ITEM_Y = 1.0 / 16.0, SURFACE_Y = QuenchTubBlockEntity.FULL_Y;

    private static final VoxelShape SHAPE_X = Shapes.join(Block.box(1, 0, 4, 15, 8, 12),
            Block.box(2, 1, 5, 14, 8, 11), BooleanOp.ONLY_FIRST);
    private static final VoxelShape SHAPE_Z = Shapes.join(Block.box(4, 0, 1, 12, 8, 15),
            Block.box(5, 1, 2, 11, 8, 14), BooleanOp.ONLY_FIRST);

    public QuenchTubBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(Waterlog.WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, Waterlog.WATERLOGGED);
    }

    /** Чан стоит поперёк взгляда — длинной стороной к игроку. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return Waterlog.place(defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()), context);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /** Длинная сторона вдоль оси X (смотрит на север или юг). */
    public static boolean alongX(BlockState state) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return alongX(state) ? SHAPE_X : SHAPE_Z;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new QuenchTubBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                            BlockEntityType<T> type) {
        return level.isClientSide
                ? createTickerHelper(type, ModBlockEntities.QUENCH_TUB.get(), QuenchTubBlockEntity::clientTick)
                : createTickerHelper(type, ModBlockEntities.QUENCH_TUB.get(), QuenchTubBlockEntity::serverTick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof QuenchTubBlockEntity tub)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        Tempering.Medium liquid = tub.getLiquid();
        boolean busy = !tub.isEmpty();
        // наполнить пустой чан (или долить воду в начатую)
        Tempering.Medium fill = stack.is(Items.WATER_BUCKET) ? Tempering.Medium.WATER : isOilBucket(stack) ? Tempering.Medium.OIL
                : stack.is(ModItems.QUENCH_BUCKET.get()) ? stack.get(com.immersivesmithing.registry.ModDataComponents.BUCKET_LIQUID.get()) : null;
        if (fill != null && !busy && (liquid == null || (liquid == fill && tub.getUses() < QuenchTubBlockEntity.FULL))) {
            if (!level.isClientSide) {
                ItemStack empty = stack.getCraftingRemainingItem();
                if (empty.isEmpty()) empty = new ItemStack(Items.BUCKET);
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, empty));
                tub.fill(fill);
                level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, fill == Tempering.Medium.OIL ? 0.8F : 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.is(Items.BUCKET) && liquid != null && !busy) {
            // вычерпать: полный чан — в ведро (вода, масло или ведро приготовленной жидкости), неполный просто выливается
            if (!level.isClientSide) {
                boolean full = tub.getUses() >= QuenchTubBlockEntity.FULL;
                if (full) {
                    ItemStack filled = liquid == Tempering.Medium.WATER ? new ItemStack(Items.WATER_BUCKET)
                            : liquid == Tempering.Medium.OIL ? new ItemStack(ModItems.OIL_BUCKET.get())
                            : ModItems.quenchBucket(liquid);
                    player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, filled));
                }
                tub.drain();
                level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // приготовить жидкость: компонент в полный чан воды
        Tempering.Medium into = Tempering.Medium.fromAdditive(stack);
        if (into != null) {
            String refusal = liquid != Tempering.Medium.WATER ? "message.immersivesmithing.mix_needs_water"
                    : tub.getUses() < QuenchTubBlockEntity.FULL ? "message.immersivesmithing.mix_needs_full"
                    : busy ? "message.immersivesmithing.mix_busy" : null;
            if (refusal != null) {
                if (!level.isClientSide) player.displayClientMessage(net.minecraft.network.chat.Component.translatable(refusal), true);
                return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!level.isClientSide) {
                ItemStack remainder = stack.getCraftingRemainingItem();
                if (stack.is(Items.HONEY_BOTTLE)) remainder = new ItemStack(Items.GLASS_BOTTLE);
                if (stack.is(Items.POWDER_SNOW_BUCKET)) remainder = new ItemStack(Items.BUCKET);
                if (remainder.isEmpty()) {
                    stack.consume(1, player);
                } else {
                    player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, remainder));
                }
                tub.mix(into);
                level.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.8F, 0.9F + level.random.nextFloat() * 0.2F);
                level.playSound(null, pos, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.3F, 1.4F);
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return useMetal(stack, state, level, pos, player, hand);
    }

    /** Своё ведро масла или ведро любой «масляной» жидкости из других модов (растительное масло, нефть и т. п.). */
    private static boolean isOilBucket(ItemStack stack) {
        if (stack.is(ModItems.OIL_BUCKET.get())) return true;
        return FluidUtil.getFluidContained(stack)
                .filter(fluid -> fluid.getAmount() >= 1000)
                .map(fluid -> BuiltInRegistries.FLUID.getKey(fluid.getFluid()).getPath().contains("oil"))
                .orElse(false);
    }

    @Override
    protected @Nullable String refusal(Level level, BlockPos pos, BlockState state, ItemStack part, float temperature) {
        if (!(level.getBlockEntity(pos) instanceof QuenchTubBlockEntity tub) || !tub.hasLiquid()) {
            return "message.immersivesmithing.tub_empty";
        }
        if (Tempering.isTempered(part)) return "message.immersivesmithing.quench_done";
        // непрокованную сборную пластину сперва куют, закаливают уже прокованную
        if (Tempering.isLayeredPlate(part)) return "message.immersivesmithing.quench_layered";
        if (tub.getLiquid().nobleOnly && com.immersivesmithing.smithing.Alloy.of(part) == com.immersivesmithing.smithing.Alloy.IRON) {
            return "message.immersivesmithing.quench_noble_only";
        }
        if (temperature < com.immersivesmithing.smithing.Heat.HOT_TO_TOUCH) return "message.immersivesmithing.quench_cold";
        return null;
    }

    @Override
    protected @Nullable net.minecraft.network.chat.Component takenMessage(MetalVesselBlockEntity vessel, ItemStack taken,
                                                                         boolean early) {
        if (com.immersivesmithing.smithing.Scrap.is(taken)) {
            return net.minecraft.network.chat.Component.translatable("hud.immersivesmithing.tub.cracked");
        }
        if (Tempering.isTempered(taken)) {
            return net.minecraft.network.chat.Component.translatable(
                    "hud.immersivesmithing.temper." + Tempering.GRADE_NAMES[Tempering.grade(taken)]);
        }
        return net.minecraft.network.chat.Component.translatable(early
                ? "message.immersivesmithing.quench_interrupted" : "hud.immersivesmithing.tub.overheated");
    }

    @Override
    protected void insert(Level level, BlockPos pos, BlockState state, MetalVesselBlockEntity vessel, ItemStack part,
                          float temperature, Player player) {
        QuenchTubBlockEntity tub = (QuenchTubBlockEntity) vessel;
        tub.put(part, temperature, tub.getLiquid());
        level.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.9F, 0.9F);
        level.playSound(null, pos, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.4F, 1.2F);
        if (level instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + SURFACE_Y + 0.05, pos.getZ() + 0.5,
                    8, 0.15, 0.0, 0.15, 0.0);
        }
    }
}
