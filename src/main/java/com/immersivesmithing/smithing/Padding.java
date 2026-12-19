package com.immersivesmithing.smithing;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.jetbrains.annotations.Nullable;

/**
 * Подкладка брони: из чего сделана её «одежда» — кольчужные и кожаные части модели (текстура
 * {@code textures/armor/<набор>_<подкладка>.png}). Подкладку делают на верстаке из кожи, кроличьих шкурок или
 * кольчужного полотна; она — основа лёгкой брони и переходит в среднюю и тяжёлую.
 */
public enum Padding implements StringRepresentable {
    LEATHER("leather", "leather"),
    RABBIT("rabbit", "rabbit"),
    IRON_CHAINMAIL("iron_chainmail", "chain_iron"),
    MITHRIL_CHAINMAIL("mithril_chainmail", "chain_mithril"),
    ADAMANTIUM_CHAINMAIL("adamantium_chainmail", "chain_adamantium"),
    PHANTOM("phantom", "phantom"),
    ARMADILLO("armadillo", "armadillo"),
    CLOTH("cloth", "cloth");

    /** Мембрана фантома: на столько меньше урон от падения за часть брони. */
    public static final float PHANTOM_FALL = 0.10F;
    /** Щитки броненосца: на столько меньше урон от снарядов за часть брони. */
    public static final float ARMADILLO_PROJECTILE = 0.10F;

    /** Сколько надето частей брони с этой подкладкой. */
    public int worn(net.minecraft.world.entity.LivingEntity entity) {
        int n = 0;
        for (ItemStack s : entity.getArmorSlots()) if (of(s) == this) n++;
        return n;
    }

    /** Без бонуса — таких подкладок больше нет (кожа даёт зачаровываемость, ткань — тихий шаг). */
    public boolean plain() {
        return false;
    }

    /** Кожа: прибавка к зачаровываемости детали. */
    public static final int LEATHER_ENCHANT = 3;
    /** Ткань: доля шагов, которые не слышит скалк, за часть брони. */
    public static final float CLOTH_QUIET = 0.25F;
    /** Резонанс подкладки с закалкой: сила детали в наборе. Бонус подкладки на такой детали — вдвое. */
    public static final float RESONANCE_STRENGTH = 1.2F;

    /** «Родные» жидкости подкладки — резонанс с закалкой детали. */
    public boolean resonates(@Nullable Tempering.Medium m) {
        if (m == null) return false;
        return switch (this) {
            case LEATHER -> m == Tempering.Medium.OIL || m == Tempering.Medium.MEAD;
            case CLOTH -> m == Tempering.Medium.WATER || m == Tempering.Medium.GLOW_INK;
            case RABBIT -> m == Tempering.Medium.FROST;
            case IRON_CHAINMAIL -> m == Tempering.Medium.MAGMA;
            case MITHRIL_CHAINMAIL -> m == Tempering.Medium.SEA_BRINE;
            case ADAMANTIUM_CHAINMAIL -> m == Tempering.Medium.GHAST_TEAR;
            case PHANTOM -> m == Tempering.Medium.INK || m == Tempering.Medium.CHORUS;
            case ARMADILLO -> m == Tempering.Medium.SPIDER_VENOM || m == Tempering.Medium.SLIME;
        };
    }

    /** Родные жидкости (для подсказки). */
    public java.util.List<Tempering.Medium> resonantLiquids() {
        java.util.List<Tempering.Medium> out = new java.util.ArrayList<>();
        for (Tempering.Medium m : Tempering.Medium.values()) if (resonates(m)) out.add(m);
        return out;
    }

    /** Резонирует ли подкладка этой детали брони с её закалкой. */
    public static boolean resonant(ItemStack armor) {
        Padding p = of(armor);
        return p != null && p.resonates(Tempering.liquidOf(armor));
    }

    /** Сколько надетых деталей с этой подкладкой резонирует с закалкой. */
    public int resonantWorn(net.minecraft.world.entity.LivingEntity entity) {
        int n = 0;
        for (ItemStack s : entity.getArmorSlots()) if (of(s) == this && resonates(Tempering.liquidOf(s))) n++;
        return n;
    }

    /** Вес подкладки на существе: деталь — 1, резонирующая деталь — 2 (бонус подкладки вдвое). */
    public int weight(net.minecraft.world.entity.LivingEntity entity) {
        return worn(entity) + resonantWorn(entity);
    }

    public static final Codec<Padding> CODEC = StringRepresentable.fromEnum(Padding::values);
    public static final StreamCodec<ByteBuf, Padding> STREAM_CODEC = ByteBufCodecs.idMapper(i -> values()[i], Enum::ordinal);

    /** Кроличья подкладка: прибавка к скорости передвижения за часть брони. */
    public static final float RABBIT_SPEED = 0.02F;
    /** Мифриловая кольчуга: прибавка к прочности брони. */
    public static final float MITHRIL_DURABILITY = 0.10F;
    /** Адамантиевая кольчуга: сопротивление отбрасыванию за часть брони. */
    public static final float ADAMANTIUM_KNOCKBACK = 0.05F;

    private final String name;
    /** Суффикс текстуры брони. */
    public final String texture;

    Padding(String name, String texture) {
        this.name = name;
        this.texture = texture;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public String translationKey() {
        return "padding.immersivesmithing." + name;
    }

    public String bonusKey() {
        return "tooltip.immersivesmithing.padding_bonus." + name;
    }

    /** Подкладка какого материала — предмет-подкладка (или ванильная кожаная / кольчужная часть); null — не подкладка. */
    @Nullable
    public static Padding ofBase(ItemStack stack) {
        for (Padding p : values()) {
            for (var item : ModItems.PADDINGS.get(p.ordinal())) if (stack.is(item.get())) return p;
        }
        Padding stored = stack.get(ModDataComponents.ARMOR_PADDING.get());
        if (stored != null) return stored;
        if (stack.getItem() instanceof com.immersivesmithing.item.SmithedArmorItem) return DEFAULT;
        if (stack.getItem() instanceof ArmorItem a) {
            if (a.getMaterial().value() == net.minecraft.world.item.ArmorMaterials.LEATHER.value()) return LEATHER;
            if (a.getMaterial().value() == net.minecraft.world.item.ArmorMaterials.CHAIN.value()) return IRON_CHAINMAIL;
        }
        return null;
    }

    /** Часть брони (0 шлем … 3 сапоги) предмета-подкладки; −1 — не подкладка. */
    public static int pieceOf(ItemStack stack) {
        for (var l : ModItems.PADDINGS) {
            for (int i = 0; i < l.size(); i++) if (stack.is(l.get(i).get())) return i;
        }
        return -1;
    }

    /** Сколько материала уходит на часть: шлем, нагрудник, поножи, сапоги (как на верстаке). */
    public static final int[] PATTERN_COST = {5, 8, 7, 4};
    /** Больше материала к выкройке не кладут. */
    public static final int MAX_MATERIAL = 8;

    /** Часть брони выкройки (0 шлем … 3 сапоги); −1 — не выкройка. */
    public static int patternPiece(ItemStack stack) {
        for (int i = 0; i < ModItems.PADDING_PATTERNS.size(); i++) if (stack.is(ModItems.PADDING_PATTERNS.get(i).get())) return i;
        return -1;
    }

    /** Из чего шьют / плетут подкладку. */
    public net.minecraft.world.item.Item material() {
        return switch (this) {
            case LEATHER -> net.minecraft.world.item.Items.LEATHER;
            case RABBIT -> net.minecraft.world.item.Items.RABBIT_HIDE;
            case IRON_CHAINMAIL -> ModItems.CHAINMAIL_SHEETS.get(0).get();
            case MITHRIL_CHAINMAIL -> ModItems.CHAINMAIL_SHEETS.get(1).get();
            case ADAMANTIUM_CHAINMAIL -> ModItems.CHAINMAIL_SHEETS.get(2).get();
            case PHANTOM -> net.minecraft.world.item.Items.PHANTOM_MEMBRANE;
            case ARMADILLO -> net.minecraft.world.item.Items.ARMADILLO_SCUTE;
            case CLOTH -> net.minecraft.world.item.Items.STRING;
        };
    }

    /** Подкладка из этого материала; null — не материал подкладки. */
    @Nullable
    public static Padding fromMaterial(ItemStack stack) {
        if (stack.isEmpty()) return null;
        for (Padding p : values()) if (stack.is(p.material())) return p;
        return null;
    }

    /** Кольчужное полотно — идёт только на подкладку. */
    public static boolean isSheet(ItemStack stack) {
        Padding p = fromMaterial(stack);
        return p == IRON_CHAINMAIL || p == MITHRIL_CHAINMAIL || p == ADAMANTIUM_CHAINMAIL;
    }

    /** Бумажная выкройка подкладки (любой части). */
    public static boolean isPattern(ItemStack stack) {
        return patternPiece(stack) >= 0;
    }

    /** Броня без подкладки не собирается: кованая броня без отметки (из творческого меню, /give) — с кожаной. */
    public static final Padding DEFAULT = LEATHER;

    /** Подкладка кованой брони (без отметки — {@link #DEFAULT}); null — не кованая броня и без отметки. */
    @Nullable
    public static Padding of(ItemStack armor) {
        Padding stored = armor.get(ModDataComponents.ARMOR_PADDING.get());
        if (stored != null) return stored;
        return armor.getItem() instanceof com.immersivesmithing.item.SmithedArmorItem ? DEFAULT : null;
    }

    /** Подкладка в броне: отметка (вид и бонус) и бонусы — защита, твёрдость, скорость, отбрасывание, прочность. */
    public void applyTo(ItemStack armor) {
        armor.set(ModDataComponents.ARMOR_PADDING.get(), this);
        if (!(armor.getItem() instanceof ArmorItem item)) return;
        EquipmentSlotGroup slot = EquipmentSlotGroup.bySlot(item.getEquipmentSlot());
        String piece = item.getType().getName();
        ItemAttributeModifiers mods = armor.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        switch (this) {
            case RABBIT -> mods = mods.withModifierAdded(Attributes.MOVEMENT_SPEED, new AttributeModifier(
                    ImmersiveSmithing.id("padding_speed_" + piece), RABBIT_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_BASE), slot);
            case IRON_CHAINMAIL, MITHRIL_CHAINMAIL, ADAMANTIUM_CHAINMAIL -> {
                mods = mods.withModifierAdded(Attributes.ARMOR, new AttributeModifier(
                        ImmersiveSmithing.id("padding_armor_" + piece), 1, AttributeModifier.Operation.ADD_VALUE), slot);
                if (this == ADAMANTIUM_CHAINMAIL) {
                    mods = mods.withModifierAdded(Attributes.ARMOR_TOUGHNESS, new AttributeModifier(
                            ImmersiveSmithing.id("padding_toughness_" + piece), 1, AttributeModifier.Operation.ADD_VALUE), slot);
                    mods = mods.withModifierAdded(Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(
                            ImmersiveSmithing.id("padding_knockback_" + piece), ADAMANTIUM_KNOCKBACK, AttributeModifier.Operation.ADD_VALUE), slot);
                }
            }
            default -> {}
        }
        armor.set(DataComponents.ATTRIBUTE_MODIFIERS, mods);
        if (this == MITHRIL_CHAINMAIL && armor.isDamageableItem()) {
            armor.set(DataComponents.MAX_DAMAGE, Math.round(armor.getMaxDamage() * (1 + MITHRIL_DURABILITY)));
        }
    }

    /** Надета ли хоть одна часть брони с кроличьей подкладкой (не мёрзнет в рыхлом снегу). */
    public static boolean wearsRabbit(net.minecraft.world.entity.LivingEntity entity) {
        for (ItemStack s : entity.getArmorSlots()) if (of(s) == RABBIT) return true;
        return false;
    }
}
