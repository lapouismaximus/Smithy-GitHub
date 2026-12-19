package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.SmithingAnvilBlock;
import com.immersivesmithing.block.SmithingForgeBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ImmersiveSmithing.MODID);

    public static final DeferredBlock<SmithingAnvilBlock> SMITHING_ANVIL = BLOCKS.register("smithing_anvil",
            () -> new SmithingAnvilBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .requiresCorrectToolForDrops()
                    .strength(5.0F, 1200.0F)
                    .sound(SoundType.ANVIL)
                    .lightLevel(state -> state.getValue(SmithingAnvilBlock.GLOW))
                    .pushReaction(PushReaction.BLOCK)
                    .noOcclusion()));

    public static final DeferredBlock<SmithingForgeBlock> SMITHING_FORGE = BLOCKS.register("smithing_forge",
            () -> new SmithingForgeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(3.5F)
                    .sound(SoundType.STONE)
                    .lightLevel(state -> state.getValue(SmithingForgeBlock.LIT) ? 13 : 0)
                    .noOcclusion()));

    public static final DeferredBlock<com.immersivesmithing.block.SandBarrelBlock> QUENCH_BARREL = BLOCKS.register("quench_barrel",
            () -> new com.immersivesmithing.block.SandBarrelBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(2.5F)
                    .sound(SoundType.WOOD)
                    .ignitedByLava()
                    .noOcclusion()));

    public static final DeferredBlock<com.immersivesmithing.block.BellowsBlock> BELLOWS = BLOCKS.register("bellows",
            () -> new com.immersivesmithing.block.BellowsBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(1.5F)
                    .sound(SoundType.WOOD)
                    .ignitedByLava()
                    .noOcclusion()));

    public static final DeferredBlock<com.immersivesmithing.block.AssemblyTableBlock> ASSEMBLY_TABLE = BLOCKS.register("assembly_table",
            () -> new com.immersivesmithing.block.AssemblyTableBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(2.5F)
                    .sound(SoundType.WOOD)
                    // свечи подсвечника: светят обе половины одинаково — иначе с шейдерами по середине стола видна граница
                    .lightLevel(s -> 12)
                    .ignitedByLava()
                    .pushReaction(PushReaction.BLOCK)
                    .noOcclusion()));

    /** Закалочный чан 14 × 8 × 8 пикселей с водой или маслом. */
    public static final DeferredBlock<com.immersivesmithing.block.QuenchTubBlock> QUENCH_TUB = BLOCKS.register("quench_tub",
            () -> new com.immersivesmithing.block.QuenchTubBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(2.0F)
                    .sound(SoundType.WOOD)
                    .ignitedByLava()
                    .noOcclusion()));

    /** Стеклянная банка для порошков (бура, огненный порошок, пыль из ступки) — до 16 штук одного вида. */
    public static final DeferredBlock<com.immersivesmithing.block.FluxJarBlock> FLUX_JAR = BLOCKS.register("flux_jar",
            () -> new com.immersivesmithing.block.FluxJarBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.NONE)
                    .strength(0.3F)
                    .sound(SoundType.GLASS)
                    .pushReaction(PushReaction.DESTROY)
                    .noOcclusion()));

    /** Каменная ступка с пестиком — размером с котелок. */
    public static final DeferredBlock<com.immersivesmithing.block.MortarBlock> MORTAR = BLOCKS.register("mortar",
            () -> new com.immersivesmithing.block.MortarBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(1.5F)
                    .sound(SoundType.STONE)
                    .pushReaction(PushReaction.DESTROY)
                    .noOcclusion()));

    /** Мифриловая руда — как алмазная: железная кирка, редкая, глубоко. */
    public static final DeferredBlock<net.minecraft.world.level.block.DropExperienceBlock> MITHRIL_ORE = BLOCKS.register("mithril_ore",
            () -> new net.minecraft.world.level.block.DropExperienceBlock(net.minecraft.util.valueproviders.UniformInt.of(3, 7),
                    BlockBehaviour.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.DIAMOND_ORE)));
    public static final DeferredBlock<net.minecraft.world.level.block.DropExperienceBlock> DEEPSLATE_MITHRIL_ORE = BLOCKS.register("deepslate_mithril_ore",
            () -> new net.minecraft.world.level.block.DropExperienceBlock(net.minecraft.util.valueproviders.UniformInt.of(3, 7),
                    BlockBehaviour.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.DEEPSLATE_DIAMOND_ORE)));

    /** Тигель — керамический, меньше ступки; в нём плавят порошки в горне (несут клещами). */
    public static final DeferredBlock<com.immersivesmithing.block.CrucibleBlock> CRUCIBLE = BLOCKS.register("crucible",
            () -> new com.immersivesmithing.block.CrucibleBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_ORANGE)
                    .strength(0.8F)
                    .sound(SoundType.DECORATED_POT)
                    .pushReaction(PushReaction.DESTROY)
                    .noOcclusion()));

    /** Кварцевый тигель — белый, выдерживает жар ифритового угля: только в нём плавится адамантий. */
    public static final DeferredBlock<com.immersivesmithing.block.CrucibleBlock> QUARTZ_CRUCIBLE = BLOCKS.register("quartz_crucible",
            () -> new com.immersivesmithing.block.CrucibleBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.QUARTZ)
                    .strength(0.8F)
                    .sound(SoundType.DECORATED_POT)
                    .pushReaction(PushReaction.DESTROY)
                    .noOcclusion()));

    /** Плавильная печь из огнеупорного кирпича (2 блока): топка и камера для тигля. */
    public static final DeferredBlock<com.immersivesmithing.block.MeltingFurnaceBlock> MELTING_FURNACE = BLOCKS.register("melting_furnace",
            () -> new com.immersivesmithing.block.MeltingFurnaceBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SAND)
                    .strength(3.0F, 6.0F)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE)
                    .pushReaction(PushReaction.BLOCK)
                    .lightLevel(s -> s.getValue(com.immersivesmithing.block.MeltingFurnaceBlock.LIT) ? 11 : 0)
                    .noOcclusion()));

    /** Литейная подставка со встроенной формой: тигель наклоняется и льёт расплав в отпечаток в песке под собой. */
    public static final DeferredBlock<com.immersivesmithing.block.CastingStandBlock> CASTING_STAND = BLOCKS.register("casting_stand",
            () -> new com.immersivesmithing.block.CastingStandBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.5F)
                    .sound(SoundType.METAL)
                    .pushReaction(PushReaction.BLOCK)
                    .noOcclusion()));

    /** Подставка для остывания слитков и заготовок — плита из серого кирпича. */
    public static final DeferredBlock<com.immersivesmithing.block.CoolingRackBlock> COOLING_RACK = BLOCKS.register("cooling_rack",
            () -> new com.immersivesmithing.block.CoolingRackBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(2.0F, 6.0F)
                    .sound(SoundType.STONE)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()));

    /** Штукофен: огнеупорная кладка шахты, летка (сердце печи) и фурма (к ней — мехи). */
    public static final DeferredBlock<net.minecraft.world.level.block.Block> FIREBRICK_MASONRY = BLOCKS.register("firebrick_masonry",
            () -> new net.minecraft.world.level.block.Block(BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(2.5F, 8.0F)
                    .sound(SoundType.STONE).requiresCorrectToolForDrops()));
    /** Стенка из огнеупорного кирпича — по вертикальным рёбрам шахты штукофена (скругляет её). */
    public static final DeferredBlock<net.minecraft.world.level.block.WallBlock> FIREBRICK_WALL = BLOCKS.register("firebrick_wall",
            () -> new net.minecraft.world.level.block.WallBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                    .strength(2.5F, 8.0F).sound(SoundType.STONE).requiresCorrectToolForDrops().forceSolidOn()));
    public static final DeferredBlock<com.immersivesmithing.block.BloomeryTapBlock> BLOOMERY_TAP = BLOCKS.register("bloomery_tap",
            () -> new com.immersivesmithing.block.BloomeryTapBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                    .strength(3.0F, 8.0F).sound(SoundType.STONE).requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(com.immersivesmithing.block.BloomeryTapBlock.LIT) ? 9 : 0)));
    public static final DeferredBlock<com.immersivesmithing.block.BloomeryTuyereBlock> BLOOMERY_TUYERE = BLOCKS.register("bloomery_tuyere",
            () -> new com.immersivesmithing.block.BloomeryTuyereBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                    .strength(3.0F, 8.0F).sound(SoundType.STONE).requiresCorrectToolForDrops()));

    /** Стопка заготовок — ставится Shift + ПКМ заготовкой, своего предмета у неё нет. */
    public static final DeferredBlock<com.immersivesmithing.block.BlankStackBlock> BLANK_STACK = BLOCKS.register("blank_stack",
            () -> new com.immersivesmithing.block.BlankStackBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(0.5F)
                    .sound(SoundType.METAL)
                    .pushReaction(PushReaction.DESTROY)
                    .noOcclusion()));

    /** Доска для инструментов — на стену, 4 крючка. */
    public static final DeferredBlock<com.immersivesmithing.block.ToolRackBlock> TOOL_RACK = BLOCKS.register("tool_rack",
            () -> new com.immersivesmithing.block.ToolRackBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(1.5F)
                    .sound(SoundType.WOOD)
                    .ignitedByLava()
                    .noOcclusion()));

    private ModBlocks() {}
}
