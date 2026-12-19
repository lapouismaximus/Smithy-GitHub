package com.immersivesmithing.smithing;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModDataComponents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.ArrayList;
import java.util.List;

/**
 * Сборка из недоделанных деталей: нешлифованные и незакалённые навершия и части тоже собираются, но инструмент
 * слабее. Рабочая часть бьёт по прочности, урону и скорости добычи; гарда, навершие меча и клин — только по прочности.
 * Штрафы складываются (нешлифованная и незакалённая рабочая часть — оба).
 */
public final class Crude {
    private Crude() {}

    /** Нешлифованная рабочая часть: урон, скорость добычи, скорость атаки (доли); прочность не страдает. */
    public static final float ROUGH_DAMAGE = 0.15F, ROUGH_SPEED = 0.20F, ROUGH_ATTACK_SPEED = 0.10F;
    /** Незакалённая рабочая часть: прочность, урон, скорость добычи. */
    public static final float RAW_DURABILITY = 0.15F, RAW_DAMAGE = 0.10F, RAW_SPEED = 0.10F;
    /** Гарда, навершие меча, клин: нешлифованные — скорость атаки, незакалённые — прочность. */
    public static final float MINOR_ROUGH_ATTACK_SPEED = 0.03F, MINOR_RAW_DURABILITY = 0.03F;

    /** Штрафы деталей: {прочность, урон, скорость добычи, скорость атаки} — доли, на сколько меньше. */
    public static float[] penalty(Iterable<ItemStack> parts) {
        float dur = 0, dmg = 0, speed = 0, attack = 0;
        for (ItemStack s : parts) {
            ToolParts.Role role = ToolParts.role(s);
            if (role == null) continue;
            boolean rough = ToolParts.isRough(s), raw = !Tempering.isTempered(s);
            if (role == ToolParts.Role.WORKING) {
                if (rough) {
                    dmg += ROUGH_DAMAGE;
                    speed += ROUGH_SPEED;
                    attack += ROUGH_ATTACK_SPEED;
                }
                if (raw) {
                    dur += RAW_DURABILITY;
                    dmg += RAW_DAMAGE;
                    speed += RAW_SPEED;
                }
            } else if (ToolParts.isMinor(role)) {
                if (rough) attack += MINOR_ROUGH_ATTACK_SPEED;
                if (raw) dur += MINOR_RAW_DURABILITY;
            }
        }
        return new float[]{Math.min(0.9F, dur), Math.min(0.9F, dmg), Math.min(0.9F, speed), Math.min(0.9F, attack)};
    }

    /** Множитель прочности от недоделанных деталей. */
    public static float durability(Iterable<ItemStack> parts) {
        return 1 - penalty(parts)[0];
    }

    /** Урон и скорость добычи собранного инструмента — модификаторы атрибутов (поверх уже заданных). */
    public static void applyToTool(ItemStack tool, Iterable<ItemStack> parts, boolean weapon) {
        float[] p = penalty(parts);
        if (p[1] <= 0 && p[2] <= 0 && p[3] <= 0) return;
        ItemAttributeModifiers mods = tool.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        if (p[1] > 0) {
            mods = mods.withModifierAdded(Attributes.ATTACK_DAMAGE, new AttributeModifier(ImmersiveSmithing.id("crude_damage"),
                    -p[1], AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.MAINHAND);
        }
        if (p[2] > 0 && !weapon) {
            mods = mods.withModifierAdded(Attributes.BLOCK_BREAK_SPEED, new AttributeModifier(ImmersiveSmithing.id("crude_speed"),
                    -p[2], AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.MAINHAND);
        }
        if (p[3] > 0) {
            mods = mods.withModifierAdded(Attributes.ATTACK_SPEED, new AttributeModifier(ImmersiveSmithing.id("crude_attack_speed"),
                    -p[3], AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.MAINHAND);
        }
        tool.set(DataComponents.ATTRIBUTE_MODIFIERS, mods);
    }

    // ---------- Броня ----------

    /** Нешлифованная пластина: на столько меньше прочность и защита брони (за каждую из двух пластин). */
    public static final float ROUGH_PLATE = 0.10F;

    /**
     * Штраф брони (доля прочности и защиты) по деталям сборки {основа, пластина, пластина}: за нешлифованные пластины;
     * у усиления (основа — кованая броня) — пополам со штрафом основы, как и закалка.
     */
    public static float armorPenalty(List<ItemStack> stored) {
        if (stored.size() < 3) return 0;
        ItemStack base = stored.get(0);
        float pen = 0;
        for (int i = 1; i < 3; i++) if (ToolParts.isRough(stored.get(i))) pen += ROUGH_PLATE;
        if (base.getItem() instanceof com.immersivesmithing.item.SmithedArmorItem) {
            ItemContainerContents inner = base.get(ModDataComponents.ASSEMBLY.get());
            List<ItemStack> prev = new ArrayList<>();
            if (inner != null) inner.stream().forEach(prev::add);
            pen = (pen + armorPenalty(prev)) / 2;
        }
        return Math.min(0.9F, pen);
    }

    /** Меньше защита собранной брони (прочность — при сборке, вместе с закалкой). */
    public static void applyToArmor(ItemStack armor, float penalty) {
        if (penalty <= 0 || !(armor.getItem() instanceof net.minecraft.world.item.ArmorItem item)) return;
        ItemAttributeModifiers mods = armor.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        mods = mods.withModifierAdded(Attributes.ARMOR, new AttributeModifier(ImmersiveSmithing.id("crude_armor_" + item.getType().getName()),
                -item.getDefense() * penalty, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.bySlot(item.getEquipmentSlot()));
        // грубые пластины тяжелее и цепляются — медленнее ходьба
        mods = mods.withModifierAdded(Attributes.MOVEMENT_SPEED, new AttributeModifier(ImmersiveSmithing.id("crude_speed_" + item.getType().getName()),
                -armorSpeed(penalty), AttributeModifier.Operation.ADD_MULTIPLIED_BASE), EquipmentSlotGroup.bySlot(item.getEquipmentSlot()));
        armor.set(DataComponents.ATTRIBUTE_MODIFIERS, mods);
    }

    /** Нешлифованная пластина: на столько медленнее ходьба (за каждую пластину, у каждой части брони). */
    public static final float ROUGH_PLATE_SPEED = 0.02F;

    /** Штраф скорости передвижения по штрафу брони (доля). */
    public static float armorSpeed(float penalty) {
        return penalty / ROUGH_PLATE * ROUGH_PLATE_SPEED;
    }

    private static List<Component> describeArmor(ItemStack stack, List<ItemStack> stored) {
        List<Component> out = new ArrayList<>();
        float pen = armorPenalty(stored);
        if (pen <= 0) return out;
        out.add(Component.translatable("tooltip.immersivesmithing.crude.plates").withColor(0xE08A6A));
        out.add(line("armor", pen));
        out.add(line("move", armorSpeed(pen)));
        return out;
    }

    /** Строки подсказки (с Shift): у детали — что будет при сборке, у инструмента — какие штрафы уже есть. */
    public static List<Component> describe(ItemStack stack) {
        List<Component> out = new ArrayList<>();
        ItemContainerContents assembly = stack.get(ModDataComponents.ASSEMBLY.get());
        if (assembly != null) {
            if (stack.getItem() instanceof net.minecraft.world.item.ArmorItem) {
                List<ItemStack> stored = new ArrayList<>();
                assembly.stream().forEach(stored::add);
                return describeArmor(stack, stored);
            }
            List<ItemStack> parts = new ArrayList<>();
            assembly.nonEmptyItems().forEach(parts::add);
            boolean rough = false, raw = false;
            for (ItemStack s : parts) {
                ToolParts.Role role = ToolParts.role(s);
                if (role == ToolParts.Role.WORKING || (role != null && ToolParts.isMinor(role))) {
                    rough |= ToolParts.isRough(s);
                    raw |= !Tempering.isTempered(s);
                }
            }
            float[] p = penalty(parts);
            if (p[0] <= 0 && p[1] <= 0 && p[2] <= 0 && p[3] <= 0) return out;
            String what = rough && raw ? "both" : rough ? "rough" : "raw";
            out.add(Component.translatable("tooltip.immersivesmithing.crude." + what).withColor(0xE08A6A));
            if (p[0] > 0) out.add(line("durability", p[0]));
            if (p[1] > 0) out.add(line("damage", p[1]));
            if (p[2] > 0 && !ToolQuench.isWeapon(stack)) out.add(line("speed", p[2]));
            if (p[3] > 0) out.add(line("attack_speed", p[3]));
            return out;
        }
        ToolParts.Role role = ToolParts.role(stack);
        if (role == ToolParts.Role.PLATE) {
            if (ToolParts.isRough(stack)) out.add(Component.translatable("tooltip.immersivesmithing.crude.part_plate").withColor(0xE08A6A));
            return out;
        }
        if (role != ToolParts.Role.WORKING && (role == null || !ToolParts.isMinor(role))) return out;
        boolean rough = ToolParts.isRough(stack), raw = !Tempering.isTempered(stack);
        if (rough || raw) {
            out.add(Component.translatable("tooltip.immersivesmithing.crude.part_" + (rough && raw ? "both" : rough ? "rough" : "raw"))
                    .withColor(0xE08A6A));
        }
        return out;
    }

    private static Component line(String what, float amount) {
        return Component.literal("  ").append(Component.translatable("tooltip.immersivesmithing.crude." + what,
                Math.round(amount * 100))).withColor(0xE08A6A);
    }
}
