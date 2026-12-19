package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.List;

public final class ModArmorMaterials {
    public static final DeferredRegister<ArmorMaterial> ARMOR_MATERIALS =
            DeferredRegister.create(Registries.ARMOR_MATERIAL, ImmersiveSmithing.MODID);

    /**
     * Кожаный кузнечный фартук. Текстура на игроке —
     * {@code textures/models/armor/smithing_apron_layer_2.png} (раскладка как у ванильных поножей).
     */
    public static final DeferredHolder<ArmorMaterial, ArmorMaterial> SMITHING_APRON = ARMOR_MATERIALS.register("smithing_apron",
            () -> {
                EnumMap<ArmorItem.Type, Integer> defense = new EnumMap<>(ArmorItem.Type.class);
                for (ArmorItem.Type type : ArmorItem.Type.values()) defense.put(type, type == ArmorItem.Type.LEGGINGS ? 2 : 1);
                return new ArmorMaterial(defense, 12, SoundEvents.ARMOR_EQUIP_LEATHER,
                        () -> Ingredient.of(Items.LEATHER),
                        List.of(new ArmorMaterial.Layer(ImmersiveSmithing.id("smithing_apron"))), 0.0F, 0.0F);
            });

    /**
     * Кузнечные перчатки (слот нагрудника): кожа с железными накладками. На игроке рисуются только кисти и
     * предплечья ({@code textures/models/armor/smithing_gloves_layer_1.png}).
     */
    public static final DeferredHolder<ArmorMaterial, ArmorMaterial> SMITHING_GLOVES = ARMOR_MATERIALS.register("smithing_gloves",
            () -> {
                EnumMap<ArmorItem.Type, Integer> defense = new EnumMap<>(ArmorItem.Type.class);
                for (ArmorItem.Type type : ArmorItem.Type.values()) defense.put(type, 1);
                return new ArmorMaterial(defense, 10, SoundEvents.ARMOR_EQUIP_LEATHER,
                        () -> Ingredient.of(Items.LEATHER),
                        List.of(new ArmorMaterial.Layer(ImmersiveSmithing.id("smithing_gloves"))), 0.0F, 0.0F);
            });

    // ---------- Кованая броня: металл × тип ----------

    /**
     * Защита [металл][тип] = {шлем, нагрудник, поножи, сапоги}; для сравнения ванилла: железо 2/6/5/2, алмаз 3/8/6/3
     * (+2 твёрдости), незерит 3/8/6/3 (+3 твёрдости, +0,1 к отбрасыванию).
     */
    /*
     * Баланс (design/quench_balance.xlsx): любой мифриловый набор сильнее любого железного, любой адамантиевый —
     * любого мифрилового; внутри металла лёгкая < средняя < тяжёлая. Защита набора: железо 12/16/20,
     * мифрил 21/23/25, адамантий 26/28/30.
     */
    private static final int[][][] DEFENSE = {
            {{2, 4, 4, 2}, {2, 6, 5, 3}, {3, 7, 6, 4}},
            {{3, 8, 6, 4}, {4, 8, 7, 4}, {4, 9, 8, 4}},
            {{4, 9, 8, 5}, {5, 10, 8, 5}, {5, 11, 9, 5}}};
    private static final float[][] TOUGHNESS = {{0, 0, 1}, {2, 2.5F, 3}, {3.5F, 4, 4.5F}};
    private static final float[][] KNOCKBACK = {{0, 0, 0}, {0, 0.05F, 0.05F}, {0.1F, 0.1F, 0.15F}};
    private static final int[] ENCHANT = {9, 20, 15};
    /** Множитель прочности [металл][тир] (ванилла: железо 15, алмаз 33, незерит 37). */
    private static final int[][] DURABILITY = {{14, 18, 22}, {30, 34, 38}, {45, 52, 60}};
    /** Замедление ходьбы за каждую надетую часть: лёгкая — нет, средняя — 1,5 %, тяжёлая — 3 %. */
    public static final float[] SPEED_PENALTY = {0.0F, 0.015F, 0.03F};
    /** Множитель замедления по металлу: мифрил лёгкий — вдвое меньше; железо и адамантий — как есть. */
    public static final float[] SPEED_PENALTY_METAL = {1.0F, 0.5F, 1.0F};

    /** Замедление за часть брони этого металла (0..2) и тира (0..2). */
    public static float speedPenalty(int metal, int tier) {
        return SPEED_PENALTY[tier] * SPEED_PENALTY_METAL[metal];
    }

    /** Слой кольчужных рукавов средней брони (текстура подменяется в SmithedArmorItem.getArmorTexture). */
    public static final net.minecraft.resources.ResourceLocation CHAIN_SLEEVES = ImmersiveSmithing.id("chain_sleeves");

    private static final java.util.List<DeferredHolder<ArmorMaterial, ArmorMaterial>> SMITHED = smithed();

    private static java.util.List<DeferredHolder<ArmorMaterial, ArmorMaterial>> smithed() {
        String[] metals = {"iron", "mithril", "adamantium"}, tiers = {"light", "medium", "heavy"};
        java.util.List<DeferredHolder<ArmorMaterial, ArmorMaterial>> out = new java.util.ArrayList<>();
        for (int m = 0; m < 3; m++) {
            for (int t = 0; t < 3; t++) {
                final int mm = m, tt = t;
                String name = metals[m] + "_" + tiers[t];
                out.add(ARMOR_MATERIALS.register(name, () -> {
                    EnumMap<ArmorItem.Type, Integer> defense = new EnumMap<>(ArmorItem.Type.class);
                    ArmorItem.Type[] types = {ArmorItem.Type.HELMET, ArmorItem.Type.CHESTPLATE, ArmorItem.Type.LEGGINGS, ArmorItem.Type.BOOTS};
                    for (int p = 0; p < 4; p++) defense.put(types[p], DEFENSE[mm][tt][p]);
                    defense.put(ArmorItem.Type.BODY, DEFENSE[mm][tt][1]);
                    var sound = mm == 0 ? SoundEvents.ARMOR_EQUIP_IRON : mm == 1 ? SoundEvents.ARMOR_EQUIP_DIAMOND : SoundEvents.ARMOR_EQUIP_NETHERITE;
                    return new ArmorMaterial(defense, ENCHANT[mm], sound,
                            () -> Ingredient.of(mm == 0 ? Items.IRON_INGOT : mm == 1 ? ModItems.MITHRIL_INGOT.get() : ModItems.ADAMANTIUM_INGOT.get()),
                            // подкладка (кожаная броня или кольчуга) нужна для сборки, но на теле не рисуется.
                            // Снизу вверх: тёмный поддоспешник в цветах металла (чтобы кожа игрока не проглядывала),
                            // у средней — кольчужные рукава (SmithedArmorItem.getArmorTexture), сверху металл
                            tt == 1 ? List.of(new ArmorMaterial.Layer(ImmersiveSmithing.id(metals[mm] + "_padding")),
                                              new ArmorMaterial.Layer(CHAIN_SLEEVES), new ArmorMaterial.Layer(ImmersiveSmithing.id(name)))
                                    : List.of(new ArmorMaterial.Layer(ImmersiveSmithing.id(metals[mm] + "_padding")),
                                              new ArmorMaterial.Layer(ImmersiveSmithing.id(name))),
                            TOUGHNESS[mm][tt], KNOCKBACK[mm][tt]);
                }));
            }
        }
        return out;
    }

    public static DeferredHolder<ArmorMaterial, ArmorMaterial> get(int metal, int tier) {
        return SMITHED.get(metal * 3 + tier);
    }

    public static int durability(int metal, int tier) {
        return DURABILITY[metal][tier];
    }

    private ModArmorMaterials() {}
}
