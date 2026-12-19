package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ImmersiveSmithing.MODID);

    @SuppressWarnings("DataFlowIssue") // build(null) — стандартная практика, DataFixer модам не нужен
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SmithingAnvilBlockEntity>> SMITHING_ANVIL =
            BLOCK_ENTITY_TYPES.register("smithing_anvil",
                    () -> BlockEntityType.Builder.of(SmithingAnvilBlockEntity::new, ModBlocks.SMITHING_ANVIL.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SmithingForgeBlockEntity>> SMITHING_FORGE =
            BLOCK_ENTITY_TYPES.register("smithing_forge",
                    () -> BlockEntityType.Builder.of(SmithingForgeBlockEntity::new, ModBlocks.SMITHING_FORGE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.AssemblyTableBlockEntity>> ASSEMBLY_TABLE =
            BLOCK_ENTITY_TYPES.register("assembly_table",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.AssemblyTableBlockEntity::new,
                            ModBlocks.ASSEMBLY_TABLE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.BellowsBlockEntity>> BELLOWS =
            BLOCK_ENTITY_TYPES.register("bellows",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.BellowsBlockEntity::new,
                            ModBlocks.BELLOWS.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.SandBarrelBlockEntity>> SAND_BARREL =
            BLOCK_ENTITY_TYPES.register("sand_barrel",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.SandBarrelBlockEntity::new,
                            ModBlocks.QUENCH_BARREL.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.QuenchTubBlockEntity>> QUENCH_TUB =
            BLOCK_ENTITY_TYPES.register("quench_tub",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.QuenchTubBlockEntity::new,
                            ModBlocks.QUENCH_TUB.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.MortarBlockEntity>> MORTAR =
            BLOCK_ENTITY_TYPES.register("mortar",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.MortarBlockEntity::new,
                            ModBlocks.MORTAR.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.CrucibleBlockEntity>> CRUCIBLE =
            BLOCK_ENTITY_TYPES.register("crucible",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.CrucibleBlockEntity::new,
                            ModBlocks.CRUCIBLE.get(), ModBlocks.QUARTZ_CRUCIBLE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.ToolRackBlockEntity>> TOOL_RACK =
            BLOCK_ENTITY_TYPES.register("tool_rack",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.ToolRackBlockEntity::new,
                            ModBlocks.TOOL_RACK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.BlankStackBlockEntity>> BLANK_STACK =
            BLOCK_ENTITY_TYPES.register("blank_stack",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.BlankStackBlockEntity::new,
                            ModBlocks.BLANK_STACK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.CoolingRackBlockEntity>> COOLING_RACK =
            BLOCK_ENTITY_TYPES.register("cooling_rack",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.CoolingRackBlockEntity::new,
                            ModBlocks.COOLING_RACK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.CastingStandBlockEntity>> CASTING_STAND =
            BLOCK_ENTITY_TYPES.register("casting_stand",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.CastingStandBlockEntity::new,
                            ModBlocks.CASTING_STAND.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.MeltingFurnaceBlockEntity>> MELTING_FURNACE =
            BLOCK_ENTITY_TYPES.register("melting_furnace",
                    () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.MeltingFurnaceBlockEntity::new,
                            ModBlocks.MELTING_FURNACE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.BloomeryTapBlockEntity>> BLOOMERY_TAP =
            BLOCK_ENTITY_TYPES.register("bloomery_tap", () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.BloomeryTapBlockEntity::new,
                    ModBlocks.BLOOMERY_TAP.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.immersivesmithing.block.entity.BloomeryTuyereBlockEntity>> BLOOMERY_TUYERE =
            BLOCK_ENTITY_TYPES.register("bloomery_tuyere", () -> BlockEntityType.Builder.of(com.immersivesmithing.block.entity.BloomeryTuyereBlockEntity::new,
                    ModBlocks.BLOOMERY_TUYERE.get()).build(null));

    private ModBlockEntities() {}
}
