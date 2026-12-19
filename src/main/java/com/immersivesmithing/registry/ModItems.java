package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.item.SmithingHammerItem;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.item.WorkpieceItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ImmersiveSmithing.MODID);

    public static final DeferredItem<BlockItem> SMITHING_ANVIL = ITEMS.registerSimpleBlockItem(ModBlocks.SMITHING_ANVIL);
    public static final DeferredItem<BlockItem> SMITHING_FORGE = ITEMS.registerSimpleBlockItem(ModBlocks.SMITHING_FORGE);

    public static final DeferredItem<SmithingHammerItem> SMITHING_HAMMER = ITEMS.register("smithing_hammer",
            () -> new SmithingHammerItem(new Item.Properties().durability(250)));

    public static final DeferredItem<SmithingTongsItem> SMITHING_TONGS = ITEMS.register("smithing_tongs",
            () -> new SmithingTongsItem(new Item.Properties().durability(500)));

    /** Металлическая щётка — снимает окалину с заготовки на наковальне. */
    public static final DeferredItem<com.immersivesmithing.item.WireBrushItem> WIRE_BRUSH = ITEMS.register("wire_brush",
            () -> new com.immersivesmithing.item.WireBrushItem(new Item.Properties().durability(128)));

    /** Недокованная заготовка (появляется, если снять с наковальни уже изменённый металл). */
    public static final DeferredItem<WorkpieceItem> WORKPIECE = ITEMS.register("workpiece",
            () -> new WorkpieceItem(new Item.Properties().stacksTo(1)));

    /** Кузнечная заготовка: брусок с хвостовиком, из неё на наковальне куётся любая деталь. */
    public static final DeferredItem<Item> IRON_BLANK = ITEMS.registerSimpleItem("iron_blank");
    /** Маленькая заготовка 2 × 2 — только на гарду и навершие меча. */
    public static final DeferredItem<Item> SMALL_IRON_BLANK = ITEMS.registerSimpleItem("small_iron_blank");
    /** Заготовки из мифрила и адамантия — отливают в форму (по отпечатку железной заготовки). */
    public static final DeferredItem<Item> MITHRIL_BLANK = ITEMS.registerSimpleItem("mithril_blank");
    public static final DeferredItem<Item> SMALL_MITHRIL_BLANK = ITEMS.registerSimpleItem("small_mithril_blank");
    public static final DeferredItem<Item> ADAMANTIUM_BLANK = ITEMS.registerSimpleItem("adamantium_blank");
    public static final DeferredItem<Item> SMALL_ADAMANTIUM_BLANK = ITEMS.registerSimpleItem("small_adamantium_blank");
    /** Большие заготовки — из двух слитков; из них куются детали брони. */
    public static final DeferredItem<Item> LARGE_IRON_BLANK = ITEMS.registerSimpleItem("large_iron_blank");
    public static final DeferredItem<Item> LARGE_MITHRIL_BLANK = ITEMS.registerSimpleItem("large_mithril_blank");
    public static final DeferredItem<Item> LARGE_ADAMANTIUM_BLANK = ITEMS.registerSimpleItem("large_adamantium_blank");
    /**
     * Деревянные формы заготовок (из обтёсанного бревна на камнерезе): точь-в-точь заготовки по форме, ими делают
     * отпечаток в песке литейной подставки.
     */
    public static final DeferredItem<Item> SMALL_BLANK_FORM = ITEMS.registerSimpleItem("small_blank_form");
    public static final DeferredItem<Item> BLANK_FORM = ITEMS.registerSimpleItem("blank_form");
    public static final DeferredItem<Item> LARGE_BLANK_FORM = ITEMS.registerSimpleItem("large_blank_form");
    /** Пыль железной руды (сырое железо в ступке): с угольной пылью поровну плавится в тигле в железо. */
    public static final DeferredItem<Item> IRON_ORE_DUST = ITEMS.registerSimpleItem("iron_ore_dust");
    /** Металлическая пыль со шлифовки полировальным камнем (4 штуки — слиток в тигле). */
    public static final DeferredItem<Item> MITHRIL_DUST = ITEMS.registerSimpleItem("mithril_dust");
    public static final DeferredItem<Item> ADAMANTIUM_DUST = ITEMS.registerSimpleItem("adamantium_dust");

    /** Ведро масла для закалочной бочки (масло из других модов тоже подходит). */
    public static final DeferredItem<Item> OIL_BUCKET = ITEMS.register("oil_bucket",
            () -> new Item(new Item.Properties().stacksTo(1).craftRemainder(net.minecraft.world.item.Items.BUCKET)));
    /** Ведро приготовленной закалочной жидкости (какой — компонент bucket_liquid); выливается только в закалочный чан. */
    public static final DeferredItem<Item> QUENCH_BUCKET = ITEMS.register("quench_bucket",
            () -> new Item(new Item.Properties().stacksTo(1).craftRemainder(net.minecraft.world.item.Items.BUCKET)) {
                @Override
                public net.minecraft.network.chat.Component getName(net.minecraft.world.item.ItemStack stack) {
                    var liquid = stack.get(ModDataComponents.BUCKET_LIQUID.get());
                    return liquid == null ? super.getName(stack)
                            : net.minecraft.network.chat.Component.translatable("item.immersivesmithing.quench_bucket.of",
                                    net.minecraft.network.chat.Component.translatable(liquid.translationKey()));
                }
            });

    public static net.minecraft.world.item.ItemStack quenchBucket(com.immersivesmithing.smithing.Tempering.Medium liquid) {
        net.minecraft.world.item.ItemStack s = new net.minecraft.world.item.ItemStack(QUENCH_BUCKET.get());
        s.set(ModDataComponents.BUCKET_LIQUID.get(), liquid);
        return s;
    }

    public static final DeferredItem<BlockItem> QUENCH_BARREL = ITEMS.registerSimpleBlockItem(ModBlocks.QUENCH_BARREL);
    public static final DeferredItem<BlockItem> QUENCH_TUB = ITEMS.registerSimpleBlockItem(ModBlocks.QUENCH_TUB);

    // ---------- Выкованные металлические части инструментов ----------
    // Деталь выходит с наковальни нешлифованной (тёмный необработанный металл), её шлифуют, закаливают и собирают.

    public static final DeferredItem<Item> IRON_PICKAXE_HEAD = ITEMS.registerSimpleItem("iron_pickaxe_head");
    public static final DeferredItem<Item> IRON_AXE_HEAD = ITEMS.registerSimpleItem("iron_axe_head");
    public static final DeferredItem<Item> IRON_SHOVEL_HEAD = ITEMS.registerSimpleItem("iron_shovel_head");
    public static final DeferredItem<Item> IRON_HOE_HEAD = ITEMS.registerSimpleItem("iron_hoe_head");
    public static final DeferredItem<Item> IRON_SWORD_BLADE = ITEMS.registerSimpleItem("iron_sword_blade");

    // Навершия без хвостовика, но ещё не отшлифованные: тёмный необработанный металл.
    // Шлифовка полировальным камнем превращает их в обычные навершия.
    public static final DeferredItem<Item> IRON_PICKAXE_HEAD_ROUGH = ITEMS.registerSimpleItem("iron_pickaxe_head_rough");
    public static final DeferredItem<Item> IRON_AXE_HEAD_ROUGH = ITEMS.registerSimpleItem("iron_axe_head_rough");
    public static final DeferredItem<Item> IRON_SHOVEL_HEAD_ROUGH = ITEMS.registerSimpleItem("iron_shovel_head_rough");
    public static final DeferredItem<Item> IRON_HOE_HEAD_ROUGH = ITEMS.registerSimpleItem("iron_hoe_head_rough");
    public static final DeferredItem<Item> IRON_SWORD_BLADE_ROUGH = ITEMS.registerSimpleItem("iron_sword_blade_rough");

    // ---------- Остальные части инструментов (сборка на верстаке) ----------
    // Металлические — куются на наковальне, как навершия (с хвостовиком → нешлифованная → шлифованная).
    public static final DeferredItem<Item> IRON_SWORD_GUARD_ROUGH = ITEMS.registerSimpleItem("iron_sword_guard_rough");
    public static final DeferredItem<Item> IRON_SWORD_POMMEL_ROUGH = ITEMS.registerSimpleItem("iron_sword_pommel_rough");
    public static final DeferredItem<Item> IRON_TOOL_WEDGE_ROUGH = ITEMS.registerSimpleItem("iron_tool_wedge_rough");
    public static final DeferredItem<Item> IRON_SWORD_GUARD = ITEMS.registerSimpleItem("iron_sword_guard");
    public static final DeferredItem<Item> IRON_SWORD_POMMEL = ITEMS.registerSimpleItem("iron_sword_pommel");
    public static final DeferredItem<Item> IRON_TOOL_WEDGE = ITEMS.registerSimpleItem("iron_tool_wedge");
    /** Лом: во что превращается прогоревшая в горне или треснувшая при закалке деталь (см. Scrap). */
    public static final DeferredItem<Item> IRON_SCRAP = ITEMS.registerSimpleItem("iron_scrap");
    public static final DeferredItem<Item> MITHRIL_SCRAP = ITEMS.registerSimpleItem("mithril_scrap");
    public static final DeferredItem<Item> ADAMANTIUM_SCRAP = ITEMS.registerSimpleItem("adamantium_scrap");
    /** Деревянные части — крафтятся на верстаке: держак инструмента и рукоять меча. */
    public static final DeferredItem<Item> TOOL_HANDLE = ITEMS.registerSimpleItem("tool_handle");
    public static final DeferredItem<Item> SWORD_GRIP = ITEMS.registerSimpleItem("sword_grip");

    /** Кузнечные мехи — ставятся вплотную к горну, ПКМ — обдув (горн жарче: 900 → 1400 °C). */
    public static final DeferredItem<BlockItem> BELLOWS = ITEMS.registerSimpleBlockItem(ModBlocks.BELLOWS);
    /** Верстак сборки инструментов (2 × 1 блока). */
    public static final DeferredItem<BlockItem> ASSEMBLY_TABLE = ITEMS.registerSimpleBlockItem(ModBlocks.ASSEMBLY_TABLE);

    /** Полировальный камень — ручная шлифовка навершия (камень в одной руке, деталь в другой). */
    public static final DeferredItem<com.immersivesmithing.item.PolishingStoneItem> POLISHING_STONE = ITEMS.register("polishing_stone",
            () -> new com.immersivesmithing.item.PolishingStoneItem(new Item.Properties().durability(16)));


    /**
     * Ремонтные наборы: по одному на металл ({@code iron_repair_kit}, {@code mithril_repair_kit},
     * {@code adamantium_repair_kit}). Чинят на столе сборки.
     */
    public static final List<DeferredItem<com.immersivesmithing.item.RepairKitItem>> REPAIR_KITS = repairKits();

    private static List<DeferredItem<com.immersivesmithing.item.RepairKitItem>> repairKits() {
        List<DeferredItem<com.immersivesmithing.item.RepairKitItem>> l = new java.util.ArrayList<>();
        for (String metal : new String[]{"iron", "mithril", "adamantium"}) {
            l.add(ITEMS.register(metal + "_repair_kit", () -> {
                var alloy = com.immersivesmithing.smithing.Alloy.valueOf(metal.toUpperCase(java.util.Locale.ROOT));
                Item.Properties props = new Item.Properties();
                if (alloy == com.immersivesmithing.smithing.Alloy.ADAMANTIUM) props.fireResistant();
                return new com.immersivesmithing.item.RepairKitItem(alloy, props);
            }));
        }
        return List.copyOf(l);
    }

    /** Веник — сметает окалину с наковальни. */
    public static final DeferredItem<com.immersivesmithing.item.BroomItem> BROOM = ITEMS.register("broom",
            () -> new com.immersivesmithing.item.BroomItem(new Item.Properties().durability(96)));

    /** Бура — флюс: посыпанный горячий металл не покрывается окалиной в горне ещё минуту ({@link com.immersivesmithing.smithing.Flux}). */
    public static final DeferredItem<Item> BORAX = ITEMS.registerSimpleItem("borax");

    /** Банка: ставится блоком, порошок хранит в себе (компонент состояния блока). */
    public static final DeferredItem<BlockItem> FLUX_JAR = ITEMS.registerSimpleBlockItem(ModBlocks.FLUX_JAR);

    /** Порошки из ступки. */
    public static final DeferredItem<Item> DIAMOND_DUST = ITEMS.registerSimpleItem("diamond_dust");
    public static final DeferredItem<Item> PRISMARINE_DUST = ITEMS.registerSimpleItem("prismarine_dust");
    /** Обсидиановая пыль (обсидиан из ступки) — модификатор мифриловой композитной пластины. */
    public static final DeferredItem<Item> OBSIDIAN_DUST = ITEMS.registerSimpleItem("obsidian_dust");
    /** Аметистовая пыль (осколок аметиста из ступки) — модификатор железной композитной пластины. */
    public static final DeferredItem<Item> AMETHYST_DUST = ITEMS.registerSimpleItem("amethyst_dust");

    /** Мифрил: руда (блоки и добытый кусок), пыль руды из ступки, угольная пыль, слиток. */
    public static final DeferredItem<BlockItem> MITHRIL_ORE = ITEMS.registerSimpleBlockItem(ModBlocks.MITHRIL_ORE);
    public static final DeferredItem<BlockItem> DEEPSLATE_MITHRIL_ORE = ITEMS.registerSimpleBlockItem(ModBlocks.DEEPSLATE_MITHRIL_ORE);
    public static final DeferredItem<Item> RAW_MITHRIL = ITEMS.registerSimpleItem("raw_mithril");
    public static final DeferredItem<Item> MITHRIL_ORE_DUST = ITEMS.registerSimpleItem("mithril_ore_dust");
    public static final DeferredItem<Item> COAL_DUST = ITEMS.registerSimpleItem("coal_dust");
    public static final DeferredItem<Item> MITHRIL_INGOT = ITEMS.registerSimpleItem("mithril_ingot");
    /** Адамантий — сплав в тигле (алмазная пыль + 2 слитка мифрила + призмариновая пыль, 2400 °C). */
    public static final DeferredItem<Item> ADAMANTIUM_INGOT = ITEMS.registerSimpleItem("adamantium_ingot");
    /**
     * Ифритовый уголь — запечён в тигле (2 угольной пыли + 2 огненного порошка). Горит вдвое дольше угля; горн на нём
     * держит 1400 °C, с мехами — до 1800 °C ({@link com.immersivesmithing.block.entity.SmithingForgeBlockEntity}).
     */
    public static final DeferredItem<Item> BLAZE_COAL = ITEMS.register("blaze_coal", () -> new Item(new Item.Properties()) {
        @Override
        public int getBurnTime(ItemStack stack, @org.jetbrains.annotations.Nullable net.minecraft.world.item.crafting.RecipeType<?> type) {
            return 3200;
        }
    });

    /** Тигель: ставится блоком, порошки и металл внутри хранит компонентом {@link ModDataComponents#CRUCIBLE}. */
    public static final DeferredItem<BlockItem> CRUCIBLE = ITEMS.registerSimpleBlockItem(ModBlocks.CRUCIBLE,
            new Item.Properties().stacksTo(1));
    /** Плавильная печь и огнеупорный кирпич (кварцевая глина, обожжённая в печи). */
    public static final DeferredItem<BlockItem> MELTING_FURNACE = ITEMS.registerSimpleBlockItem(ModBlocks.MELTING_FURNACE);
    public static final DeferredItem<Item> FIREBRICK = ITEMS.registerSimpleItem("firebrick");
    /** Штукофен: огнеупорная кладка, фурма (летку не крафтят — её выбивает молоток в собранной печи). */
    public static final DeferredItem<BlockItem> FIREBRICK_MASONRY = ITEMS.registerSimpleBlockItem(ModBlocks.FIREBRICK_MASONRY);
    public static final DeferredItem<BlockItem> FIREBRICK_WALL = ITEMS.registerSimpleBlockItem(ModBlocks.FIREBRICK_WALL);
    // фурма штукофена — без предмета: её пробивают в гладком камне подставки мехи (BellowsBlock)
    /** Кварц: пыль из ступки, кварцевая глина (пыль + комок глины в ступке), сырой тигель из неё (обжигают в горне). */
    public static final DeferredItem<Item> QUARTZ_DUST = ITEMS.registerSimpleItem("quartz_dust");
    public static final DeferredItem<Item> QUARTZ_CLAY = ITEMS.registerSimpleItem("quartz_clay");
    public static final DeferredItem<Item> RAW_QUARTZ_CRUCIBLE = ITEMS.registerSimpleItem("raw_quartz_crucible",
            new Item.Properties().stacksTo(16));
    /** Сырой глиняный тигель (чаша из 5 комков глины) — обжигают в горне на 1000 °C. */
    public static final DeferredItem<Item> RAW_CRUCIBLE = ITEMS.registerSimpleItem("raw_crucible",
            new Item.Properties().stacksTo(16));
    /** Кварцевый тигель — то же, что тигель, но выдерживает жар ифритового угля (адамантий). */
    public static final DeferredItem<BlockItem> QUARTZ_CRUCIBLE = ITEMS.registerSimpleBlockItem(ModBlocks.QUARTZ_CRUCIBLE,
            new Item.Properties().stacksTo(1));
    public static final DeferredItem<BlockItem> CASTING_STAND = ITEMS.registerSimpleBlockItem(ModBlocks.CASTING_STAND);
    public static final DeferredItem<BlockItem> COOLING_RACK = ITEMS.registerSimpleBlockItem(ModBlocks.COOLING_RACK);
    public static final DeferredItem<BlockItem> TOOL_RACK = ITEMS.registerSimpleBlockItem(ModBlocks.TOOL_RACK);

    /** Ступка с пестиком: ставится блоком, в ней толкут ингредиенты (сцена {@link com.immersivesmithing.station.MortarStation}). */
    public static final DeferredItem<BlockItem> MORTAR = ITEMS.registerSimpleBlockItem(ModBlocks.MORTAR);

    /** Кузнечный фартук (слот поножей): при взгляде на горн показывает температуру, топливо и готовность металла. */
    public static final DeferredItem<com.immersivesmithing.item.SmithingApronItem> SMITHING_APRON = ITEMS.register("smithing_apron",
            () -> new com.immersivesmithing.item.SmithingApronItem(ModArmorMaterials.SMITHING_APRON,
                    new Item.Properties().durability(net.minecraft.world.item.ArmorItem.Type.LEGGINGS.getDurability(10))));

    /** Кузнечные перчатки (слот нагрудника), кожа и железо: металл до {@link com.immersivesmithing.smithing.Heat#GLOVES_TO_TOUCH} берут рукой. */
    /** Кузнечные книги по металлам: железо (основы, выдаётся при первом входе), мифрил, адамантий. */
    public static final DeferredItem<com.immersivesmithing.item.GuideBookItem> SMITHING_GUIDE = ITEMS.register("smithing_guide",
            () -> new com.immersivesmithing.item.GuideBookItem(com.immersivesmithing.item.GuideBookItem.BOOK, new Item.Properties().stacksTo(1)));
    public static final DeferredItem<com.immersivesmithing.item.GuideBookItem> MITHRIL_GUIDE = ITEMS.register("mithril_guide",
            () -> new com.immersivesmithing.item.GuideBookItem(com.immersivesmithing.item.GuideBookItem.MITHRIL_BOOK, new Item.Properties().stacksTo(1)));
    public static final DeferredItem<com.immersivesmithing.item.GuideBookItem> ADAMANTIUM_GUIDE = ITEMS.register("adamantium_guide",
            () -> new com.immersivesmithing.item.GuideBookItem(com.immersivesmithing.item.GuideBookItem.ADAMANTIUM_BOOK, new Item.Properties().stacksTo(1).fireResistant()));

    public static final DeferredItem<net.minecraft.world.item.ArmorItem> SMITHING_GLOVES = ITEMS.register("smithing_gloves",
            () -> new net.minecraft.world.item.ArmorItem(ModArmorMaterials.SMITHING_GLOVES, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE,
                    new Item.Properties().durability(net.minecraft.world.item.ArmorItem.Type.CHESTPLATE.getDurability(10))));

    // ---------- Мифриловые и адамантиевые детали и инструменты ----------

    /** Виды деталей — в порядке железных списков: 0..4 — рабочие части, 5 — гарда, 6 — навершие меча, 7 — клин. */
    public static final String[] PART_TYPES = {"pickaxe_head", "axe_head", "shovel_head", "hoe_head", "sword_blade",
            "sword_guard", "sword_pommel", "tool_wedge"};
    /** Детали металла ({@code <металл>_<вид>}, нешлифованные — с {@code _rough}), в порядке {@link #PART_TYPES}. */
    public static final List<DeferredItem<Item>> MITHRIL_PARTS = parts("mithril", false);
    public static final List<DeferredItem<Item>> MITHRIL_ROUGH_PARTS = parts("mithril", true);
    public static final List<DeferredItem<Item>> ADAMANTIUM_PARTS = parts("adamantium", false);
    public static final List<DeferredItem<Item>> ADAMANTIUM_ROUGH_PARTS = parts("adamantium", true);

    /** Инструменты — собираются только на верстаке сборки: мифрил — между железом и алмазом, адамантий — выше незерита. */
    public static final DeferredItem<Item> MITHRIL_PICKAXE = ITEMS.register("mithril_pickaxe", () -> new net.minecraft.world.item.PickaxeItem(
            ModTiers.MITHRIL, new Item.Properties().attributes(net.minecraft.world.item.PickaxeItem.createAttributes(ModTiers.MITHRIL, 1.0F, -2.8F))));
    public static final DeferredItem<Item> MITHRIL_AXE = ITEMS.register("mithril_axe", () -> new net.minecraft.world.item.AxeItem(
            ModTiers.MITHRIL, new Item.Properties().attributes(net.minecraft.world.item.AxeItem.createAttributes(ModTiers.MITHRIL, 5.5F, -3.0F))));
    public static final DeferredItem<Item> MITHRIL_SHOVEL = ITEMS.register("mithril_shovel", () -> new net.minecraft.world.item.ShovelItem(
            ModTiers.MITHRIL, new Item.Properties().attributes(net.minecraft.world.item.ShovelItem.createAttributes(ModTiers.MITHRIL, 1.5F, -3.0F))));
    public static final DeferredItem<Item> MITHRIL_HOE = ITEMS.register("mithril_hoe", () -> new net.minecraft.world.item.HoeItem(
            ModTiers.MITHRIL, new Item.Properties().attributes(net.minecraft.world.item.HoeItem.createAttributes(ModTiers.MITHRIL, -2.5F, -0.5F))));
    public static final DeferredItem<Item> MITHRIL_SWORD = ITEMS.register("mithril_sword", () -> new net.minecraft.world.item.SwordItem(
            ModTiers.MITHRIL, new Item.Properties().attributes(net.minecraft.world.item.SwordItem.createAttributes(ModTiers.MITHRIL, 3, -2.4F))));
    public static final DeferredItem<Item> ADAMANTIUM_PICKAXE = ITEMS.register("adamantium_pickaxe", () -> new net.minecraft.world.item.PickaxeItem(
            ModTiers.ADAMANTIUM, new Item.Properties().fireResistant().attributes(net.minecraft.world.item.PickaxeItem.createAttributes(ModTiers.ADAMANTIUM, 1.0F, -2.8F))));
    public static final DeferredItem<Item> ADAMANTIUM_AXE = ITEMS.register("adamantium_axe", () -> new net.minecraft.world.item.AxeItem(
            ModTiers.ADAMANTIUM, new Item.Properties().fireResistant().attributes(net.minecraft.world.item.AxeItem.createAttributes(ModTiers.ADAMANTIUM, 5.0F, -3.0F))));
    public static final DeferredItem<Item> ADAMANTIUM_SHOVEL = ITEMS.register("adamantium_shovel", () -> new net.minecraft.world.item.ShovelItem(
            ModTiers.ADAMANTIUM, new Item.Properties().fireResistant().attributes(net.minecraft.world.item.ShovelItem.createAttributes(ModTiers.ADAMANTIUM, 1.5F, -3.0F))));
    public static final DeferredItem<Item> ADAMANTIUM_HOE = ITEMS.register("adamantium_hoe", () -> new net.minecraft.world.item.HoeItem(
            ModTiers.ADAMANTIUM, new Item.Properties().fireResistant().attributes(net.minecraft.world.item.HoeItem.createAttributes(ModTiers.ADAMANTIUM, -4.0F, 0.0F))));
    public static final DeferredItem<Item> ADAMANTIUM_SWORD = ITEMS.register("adamantium_sword", () -> new net.minecraft.world.item.SwordItem(
            ModTiers.ADAMANTIUM, new Item.Properties().fireResistant().attributes(net.minecraft.world.item.SwordItem.createAttributes(ModTiers.ADAMANTIUM, 3, -2.4F))));
    /** Инструменты металла в порядке рабочих частей (кирка, топор, лопата, мотыга, меч). */
    public static final List<DeferredItem<Item>> MITHRIL_TOOLS = List.of(MITHRIL_PICKAXE, MITHRIL_AXE, MITHRIL_SHOVEL, MITHRIL_HOE, MITHRIL_SWORD);
    public static final List<DeferredItem<Item>> ADAMANTIUM_TOOLS = List.of(ADAMANTIUM_PICKAXE, ADAMANTIUM_AXE, ADAMANTIUM_SHOVEL,
            ADAMANTIUM_HOE, ADAMANTIUM_SWORD);

    private static List<DeferredItem<Item>> parts(String metal, boolean rough) {
        List<DeferredItem<Item>> out = new java.util.ArrayList<>();
        for (String type : PART_TYPES) out.add(ITEMS.registerSimpleItem(metal + "_" + type + (rough ? "_rough" : "")));
        return List.copyOf(out);
    }

    @SafeVarargs
    private static List<DeferredItem<Item>> concat(List<DeferredItem<Item>>... lists) {
        List<DeferredItem<Item>> out = new java.util.ArrayList<>();
        for (List<DeferredItem<Item>> l : lists) out.addAll(l);
        return List.copyOf(out);
    }

    /** Железные шлифованные детали в порядке {@link #PART_TYPES}. */
    public static final List<DeferredItem<Item>> IRON_PARTS = List.of(
            IRON_PICKAXE_HEAD, IRON_AXE_HEAD, IRON_SHOVEL_HEAD, IRON_HOE_HEAD, IRON_SWORD_BLADE,
            IRON_SWORD_GUARD, IRON_SWORD_POMMEL, IRON_TOOL_WEDGE);
    public static final List<DeferredItem<Item>> IRON_ROUGH_PARTS = List.of(
            IRON_PICKAXE_HEAD_ROUGH, IRON_AXE_HEAD_ROUGH, IRON_SHOVEL_HEAD_ROUGH, IRON_HOE_HEAD_ROUGH,
            IRON_SWORD_BLADE_ROUGH, IRON_SWORD_GUARD_ROUGH, IRON_SWORD_POMMEL_ROUGH, IRON_TOOL_WEDGE_ROUGH);
    // ---------- Броня ----------

    /** Части брони: шлем, нагрудник, поножи, сапоги (как {@code ArmorItem.Type} без BODY). */
    public static final String[] ARMOR_PIECES = {"helmet", "chestplate", "leggings", "boots"};
    /**
     * Броневые пластины, по ступеням: обычная (куётся из большой заготовки), усиленная (две обычные + флюс на столе
     * сборки, затем проковка на наковальне), композитная (две усиленные + модификатор на столе, затем проковка).
     * Лёгкая броня = подкладка + 2 обычные, средняя = лёгкая + 2 усиленные, тяжёлая = средняя + 2 композитные.
     */
    public static final String[] ARMOR_PART_TYPES = {"armor_plate", "reinforced_plate", "composite_plate"};
    public static final int PLATE = 0, REINFORCED = 1, COMPOSITE = 2;
    /** Тип брони: лёгкая, средняя, тяжёлая. */
    public static final String[] ARMOR_TIERS = {"light", "medium", "heavy"};
    public static final String[] METALS = {"iron", "mithril", "adamantium"};

    /**
     * Сборные пластины, ещё не прокованные: [металл] → {усиленная, композитная}. Собираются на столе сборки (две пластины
     * + флюс / две усиленные + модификатор), куются на наковальне как заготовка — выходит прокованная нешлифованная.
     * Непрокованную ни шлифовать, ни ставить в броню нельзя.
     */
    public static final List<List<DeferredItem<Item>>> UNFORGED_PLATES = unforgedPlates();

    private static List<List<DeferredItem<Item>>> unforgedPlates() {
        List<List<DeferredItem<Item>>> out = new java.util.ArrayList<>();
        for (String metal : METALS) {
            out.add(List.of(ITEMS.registerSimpleItem(metal + "_reinforced_plate_unforged"),
                    ITEMS.registerSimpleItem(metal + "_composite_plate_unforged")));
        }
        return List.copyOf(out);
    }

    /** Кольчужное полотно: [металл] — куётся на наковальне из средней заготовки, идёт на кольчужные подкладки. */
    public static final List<DeferredItem<Item>> CHAINMAIL_SHEETS = chainmailSheets();

    private static List<DeferredItem<Item>> chainmailSheets() {
        List<DeferredItem<Item>> out = new java.util.ArrayList<>();
        for (String metal : METALS) out.add(ITEMS.registerSimpleItem(metal + "_chainmail_sheet"));
        return List.copyOf(out);
    }

    /**
     * Подкладки брони: [материал ({@link com.immersivesmithing.smithing.Padding})][часть (0 шлем … 3 сапоги)].
     * Основа лёгкой брони; материал подкладки меняет вид кольчужных и кожаных частей брони и даёт свой бонус.
     */
    public static final List<List<DeferredItem<Item>>> PADDINGS = paddings();

    /**
     * Бумажные выкройки подкладки — своя на каждую часть ({@code padding_pattern_helmet} … в порядке {@link #ARMOR_PIECES}):
     * на столе сборки выкройка + материал (сколько нужно на эту часть) = подкладка; выкройка остаётся на столе.
     */
    public static final List<DeferredItem<Item>> PADDING_PATTERNS = paddingPatterns();

    private static List<DeferredItem<Item>> paddingPatterns() {
        List<DeferredItem<Item>> out = new java.util.ArrayList<>();
        for (String piece : ARMOR_PIECES) {
            out.add(ITEMS.registerItem("padding_pattern_" + piece, Item::new, new Item.Properties().stacksTo(1)));
        }
        return List.copyOf(out);
    }

    private static List<List<DeferredItem<Item>>> paddings() {
        List<List<DeferredItem<Item>>> out = new java.util.ArrayList<>();
        for (com.immersivesmithing.smithing.Padding pad : com.immersivesmithing.smithing.Padding.values()) {
            List<DeferredItem<Item>> l = new java.util.ArrayList<>();
            for (String piece : ARMOR_PIECES) {
                l.add(ITEMS.registerItem(pad.getSerializedName() + "_padding_" + piece, Item::new, new Item.Properties().stacksTo(1)));
            }
            out.add(List.copyOf(l));
        }
        return List.copyOf(out);
    }

    /** Непрокованная сборная пластина металла m ступени k ({@link #REINFORCED} или {@link #COMPOSITE}). */
    public static Item unforged(int m, int k) {
        return UNFORGED_PLATES.get(m).get(k == COMPOSITE ? 1 : 0).get();
    }

    /** Шлифованная пластина металла m (0 железо, 1 мифрил, 2 адамантий) ступени k ({@link #PLATE} …). */
    public static Item armorPart(int m, int k) {
        return ARMOR_PARTS.get(m).get(k).get();
    }

    /** Пластины брони: [металл] → 3 шт. в порядке {@link #ARMOR_PART_TYPES}. */
    public static final List<List<DeferredItem<Item>>> ARMOR_PARTS = armorParts(false);
    public static final List<List<DeferredItem<Item>>> ARMOR_ROUGH_PARTS = armorParts(true);
    /** Броня: [металл][тип][часть]. */
    public static final List<DeferredItem<Item>> ARMOR = armor();

    private static List<List<DeferredItem<Item>>> armorParts(boolean rough) {
        List<List<DeferredItem<Item>>> out = new java.util.ArrayList<>();
        for (String metal : METALS) {
            List<DeferredItem<Item>> l = new java.util.ArrayList<>();
            for (String type : ARMOR_PART_TYPES) l.add(ITEMS.registerSimpleItem(metal + "_" + type + (rough ? "_rough" : "")));
            out.add(List.copyOf(l));
        }
        return List.copyOf(out);
    }

    private static List<DeferredItem<Item>> armor() {
        List<DeferredItem<Item>> l = new java.util.ArrayList<>();
        net.minecraft.world.item.ArmorItem.Type[] types = {net.minecraft.world.item.ArmorItem.Type.HELMET,
                net.minecraft.world.item.ArmorItem.Type.CHESTPLATE, net.minecraft.world.item.ArmorItem.Type.LEGGINGS,
                net.minecraft.world.item.ArmorItem.Type.BOOTS};
        for (int m = 0; m < METALS.length; m++) {
            for (int t = 0; t < ARMOR_TIERS.length; t++) {
                for (int p = 0; p < types.length; p++) {
                    final int mm = m, tt = t;
                    final net.minecraft.world.item.ArmorItem.Type type = types[p];
                    l.add(ITEMS.register(METALS[m] + "_" + ARMOR_TIERS[t] + "_" + ARMOR_PIECES[p], () -> {
                        Item.Properties props = new Item.Properties()
                                .durability(type.getDurability(ModArmorMaterials.durability(mm, tt)));
                        if (mm == 2) props.fireResistant();
                        return new com.immersivesmithing.item.SmithedArmorItem(ModArmorMaterials.get(mm, tt), type, props,
                                ModArmorMaterials.speedPenalty(mm, tt));
                    }));
                }
            }
        }
        return List.copyOf(l);
    }

    /** Броня металла m, типа t (0 лёгкая … 2 тяжёлая), части p (0 шлем … 3 сапоги). */
    public static Item armor(int m, int t, int p) {
        return ARMOR.get((m * ARMOR_TIERS.length + t) * ARMOR_PIECES.length + p).get();
    }

    private static List<DeferredItem<Item>> flat(List<List<DeferredItem<Item>>> lists) {
        List<DeferredItem<Item>> out = new java.util.ArrayList<>();
        for (List<DeferredItem<Item>> l : lists) out.addAll(l);
        return out;
    }

    /** Сколько в начале {@link #TOOL_PARTS} деталей инструментов (дальше — детали брони). */
    public static final int TOOL_PART_COUNT = 3 * PART_TYPES.length;
    /**
     * Отшлифованные (готовые) детали всех металлов: железо, мифрил, адамантий — по {@link #PART_TYPES} каждый, затем
     * детали брони — по {@link #ARMOR_PART_TYPES} на металл.
     */
    public static final List<DeferredItem<Item>> TOOL_PARTS = concat(IRON_PARTS, MITHRIL_PARTS, ADAMANTIUM_PARTS, flat(ARMOR_PARTS));
    /** Нешлифованные детали — в том же порядке, что и TOOL_PARTS. */
    public static final List<DeferredItem<Item>> ROUGH_PARTS = concat(IRON_ROUGH_PARTS, MITHRIL_ROUGH_PARTS, ADAMANTIUM_ROUGH_PARTS,
            flat(ARMOR_ROUGH_PARTS));

    private ModItems() {}
}
