package com.immersivesmithing.block;

import com.immersivesmithing.block.entity.MetalVesselBlockEntity;
import com.immersivesmithing.block.entity.SandBarrelBlockEntity;
import com.immersivesmithing.registry.ModSounds;
import com.immersivesmithing.smithing.Annealing;
import com.immersivesmithing.smithing.Tempering;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Бочка для отжига — деревянная бочка без крышки. ПКМ песком — засыпать песок; ПКМ клещами с деталью — воткнуть
 * её в песок (торчит кончик), Shift + ПКМ — достать. Деталь лежит 10 минут ({@link SandBarrelBlockEntity}).
 * Пустую от детали бочку можно опорожнить лопатой.
 */
public class SandBarrelBlock extends MetalVesselBlock {
    public static final MapCodec<SandBarrelBlock> CODEC = simpleCodec(SandBarrelBlock::new);
    public static final BooleanProperty SAND = BooleanProperty.create("sand");

    /** Чем засыпана бочка: песок, красный песок или песок душ (адамантий отжигается только в песке душ). */
    public enum Kind implements net.minecraft.util.StringRepresentable {
        SAND("sand"), RED_SAND("red_sand"), SOUL_SAND("soul_sand");

        private final String name;

        Kind(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        /** Что вернёт лопата. */
        public net.minecraft.world.item.Item item() {
            return this == RED_SAND ? Items.RED_SAND : this == SOUL_SAND ? Items.SOUL_SAND : Items.SAND;
        }

        @Nullable
        static Kind of(ItemStack stack) {
            if (stack.is(Items.SOUL_SAND)) return SOUL_SAND;
            if (stack.is(Items.RED_SAND)) return RED_SAND;
            return stack.is(ItemTags.SAND) ? SAND : null;
        }
    }

    public static final net.minecraft.world.level.block.state.properties.EnumProperty<Kind> KIND =
            net.minecraft.world.level.block.state.properties.EnumProperty.create("kind", Kind.class);

    /** Стенки и дно толщиной в пиксель; с песком — до уровня песка. */
    private static final VoxelShape SHAPE = Shapes.join(Shapes.block(), Block.box(1, 1, 1, 15, 16, 15), BooleanOp.ONLY_FIRST);
    private static final VoxelShape SHAPE_SAND = Shapes.join(Shapes.block(), Block.box(1, 13, 1, 15, 16, 15), BooleanOp.ONLY_FIRST);
    /** Поверхность песка, доли блока. */
    public static final double SAND_Y = 13.0 / 16.0;

    public SandBarrelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(SAND, false).setValue(KIND, Kind.SAND).setValue(Waterlog.WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SAND, KIND, Waterlog.WATERLOGGED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(SAND) ? SHAPE_SAND : SHAPE;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SandBarrelBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        boolean sand = state.getValue(SAND);
        // засыпать песок
        Kind kind = Kind.of(stack);
        if (!sand && kind != null) {
            if (!level.isClientSide) {
                stack.consume(1, player);
                level.setBlockAndUpdate(pos, state.setValue(SAND, true).setValue(KIND, kind));
                level.playSound(null, pos, kind == Kind.SOUL_SAND ? SoundEvents.SOUL_SAND_PLACE : SoundEvents.SAND_PLACE,
                        SoundSource.BLOCKS, 1.0F, 0.9F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        // высыпать песок лопатой (если в нём ничего нет)
        if (sand && stack.canPerformAction(ItemAbilities.SHOVEL_DIG)
                && level.getBlockEntity(pos) instanceof MetalVesselBlockEntity vessel && vessel.isEmpty()) {
            if (!level.isClientSide) {
                level.setBlockAndUpdate(pos, state.setValue(SAND, false));
                Kind was = state.getValue(KIND);
                ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(was.item()));
                level.playSound(null, pos, was == Kind.SOUL_SAND ? SoundEvents.SOUL_SAND_BREAK : SoundEvents.SAND_BREAK,
                        SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return useMetal(stack, state, level, pos, player, hand);
    }

    @Override
    protected @Nullable String refusal(Level level, BlockPos pos, BlockState state, ItemStack part, float temperature) {
        if (!state.getValue(SAND)) return "message.immersivesmithing.barrel_no_sand";
        if (Tempering.isTempered(part)) return "message.immersivesmithing.quench_done";
        if (com.immersivesmithing.smithing.Alloy.of(part) == com.immersivesmithing.smithing.Alloy.ADAMANTIUM
                && state.getValue(KIND) != Kind.SOUL_SAND) {
            return "message.immersivesmithing.anneal_soul_sand_only";
        }
        return null;
    }

    @Override
    protected void insert(Level level, BlockPos pos, BlockState state, MetalVesselBlockEntity vessel, ItemStack part,
                          float temperature, Player player) {
        // кузнечные перчатки: отжиг за минуту вместо двух — проверяется, когда деталь кладут
        boolean fast = com.immersivesmithing.smithing.Heat.wearsGloves(player);
        vessel.put(part, temperature, fast ? Annealing.GLOVES_SPEED : 1);
        level.playSound(null, pos, SoundEvents.SAND_PLACE, SoundSource.BLOCKS, 0.8F, 0.7F);
        level.playSound(null, pos, ModSounds.WORKPIECE_PLACE.get(), SoundSource.BLOCKS, 0.6F, 0.8F);
    }

    @Override
    protected @Nullable Component takenMessage(MetalVesselBlockEntity vessel, ItemStack taken, boolean early) {
        if (early) return Component.translatable("message.immersivesmithing.anneal_interrupted");
        int grade = Annealing.of(taken);
        return grade < 0 ? Component.translatable("hud.immersivesmithing.anneal.failed")
                : Component.translatable("hud.immersivesmithing.anneal." + Annealing.NAMES[grade]);
    }
}
