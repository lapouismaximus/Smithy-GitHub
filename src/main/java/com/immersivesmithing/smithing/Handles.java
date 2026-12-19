package com.immersivesmithing.smithing;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.util.Unit;
import org.jetbrains.annotations.Nullable;

/**
 * Материалы держака и рукояти меча. Держак — стержень ({@link Rod}); рукоять меча — стержень и обмотка ({@link Wrap}).
 * Материал хранится в детали компонентами handle_rod / grip_wrap (нет компонента — дерево и кожа) и при сборке
 * переходит на инструмент: прочность — в {@link #durability}, атрибуты и огнестойкость — в {@link #applyToTool},
 * остальное (крит, урон под водой, добыча в Незере) — в {@link com.immersivesmithing.event.HandleEvents}.
 */
public final class Handles {
    private Handles() {}

    public enum Rod implements StringRepresentable {
        WOOD, OILED, BONE, BLAZE, BREEZE, PRISMARINE;

        public static final Codec<Rod> CODEC = StringRepresentable.fromEnum(Rod::values);
        public static final StreamCodec<ByteBuf, Rod> STREAM_CODEC =
                ByteBufCodecs.VAR_INT.map(i -> values()[Math.floorMod(i, values().length)], Rod::ordinal);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public enum Wrap implements StringRepresentable {
        LEATHER, STRING, RABBIT, PHANTOM, KELP, SCUTE;

        public static final Codec<Wrap> CODEC = StringRepresentable.fromEnum(Wrap::values);
        public static final StreamCodec<ByteBuf, Wrap> STREAM_CODEC =
                ByteBufCodecs.VAR_INT.map(i -> values()[Math.floorMod(i, values().length)], Wrap::ordinal);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Бонусы материалов, доли. */
    /** Кость лёгкая, но хрупкая: держаку +5 % добычи, рукояти меча +20 % скорости атаки, обоим −20 % прочности. */
    public static final float OILED_DURABILITY = 0.10F, BONE_DURABILITY = -0.20F, BONE_SPEED = 0.05F, BONE_ATTACK_SPEED = 0.20F,
            NETHER_SPEED = 0.10F, BREEZE_ATTACK_SPEED = 0.10F,
            STRING_ATTACK_SPEED = 0.05F, RABBIT_CRIT = 0.15F, PHANTOM_WEAR = 0.15F, KELP_DAMAGE = 0.10F;
    /** Ифрит: оружию +10 % скорости атаки в Незере и когда горишь; призмарин: оружию +20 % под водой. */
    public static final float BLAZE_ATTACK_SPEED = 0.10F, PRISMARINE_ATTACK_SPEED = 0.20F;
    /** Вихревой стержень: удар подкидывает цель (≈ 2 блока). */
    public static final double BREEZE_LAUNCH = 0.62;
    /** Щиток броненосца: +1 блок дальности — оружию до цели, инструменту до блока. */
    public static final float SCUTE_REACH = 1.0F;
    /** Обмотки на держаке инструмента. */
    public static final float TOOL_STRING_SPEED = 0.05F, TOOL_RABBIT_XP = 0.10F, TOOL_KELP_SPEED = 0.10F;
    /** Кроличья обмотка: топору — шанс саженца с бревна живого дерева, лопате — шанс кремня из гравия. */
    public static final float TOOL_RABBIT_SAPLING = 0.10F, TOOL_RABBIT_FLINT = 0.10F;

    /** Какую обмотку даёт предмет; null — не обмотка. */
    @Nullable
    public static Wrap wrapFromItem(ItemStack stack) {
        if (stack.is(net.minecraft.world.item.Items.LEATHER)) return Wrap.LEATHER;
        if (stack.is(net.minecraft.world.item.Items.STRING)) return Wrap.STRING;
        if (stack.is(net.minecraft.world.item.Items.RABBIT_HIDE)) return Wrap.RABBIT;
        if (stack.is(net.minecraft.world.item.Items.PHANTOM_MEMBRANE)) return Wrap.PHANTOM;
        if (stack.is(net.minecraft.world.item.Items.DRIED_KELP)) return Wrap.KELP;
        if (stack.is(net.minecraft.world.item.Items.ARMADILLO_SCUTE)) return Wrap.SCUTE;
        return null;
    }

    /** Метка превью рукояти без обмотки (только для значка на столе сборки, в мир не попадает). */
    private static final int BARE_PREVIEW = 0x15B4E;

    public static ItemStack barePreview(ItemStack grip) {
        grip.set(DataComponents.CUSTOM_MODEL_DATA, new net.minecraft.world.item.component.CustomModelData(BARE_PREVIEW));
        return grip;
    }

    public static boolean isBarePreview(ItemStack stack) {
        var cmd = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return cmd != null && cmd.value() == BARE_PREVIEW;
    }

    /** Какой стержень даёт предмет; null — не стержень. */
    @Nullable
    public static Rod rodFromItem(ItemStack stack) {
        if (stack.is(net.neoforged.neoforge.common.Tags.Items.RODS_WOODEN)) return Rod.WOOD;
        if (stack.is(net.minecraft.world.item.Items.BONE)) return Rod.BONE;
        if (stack.is(net.minecraft.world.item.Items.BLAZE_ROD)) return Rod.BLAZE;
        if (stack.is(net.minecraft.world.item.Items.BREEZE_ROD)) return Rod.BREEZE;
        if (stack.is(net.minecraft.world.item.Items.PRISMARINE_SHARD)) return Rod.PRISMARINE;
        return null;
    }

    /** Инструмент собран с рукоятью меча (а не с держаком) — обмотка даёт боевые бонусы. */
    public static boolean gripped(ItemStack tool) {
        var parts = tool.get(ModDataComponents.ASSEMBLY.get());
        if (parts == null) return false;
        for (ItemStack p : parts.nonEmptyItems()) if (p.is(ModItems.SWORD_GRIP.get())) return true;
        return false;
    }

    public static boolean isHandlePart(ItemStack stack) {
        return stack.is(ModItems.TOOL_HANDLE.get()) || stack.is(ModItems.SWORD_GRIP.get());
    }

    /** Стержень детали или инструмента; null — у инструмента нет (собран не из держака). */
    @Nullable
    public static Rod rodOf(ItemStack stack) {
        Rod rod = stack.get(ModDataComponents.HANDLE_ROD.get());
        return rod != null ? rod : isHandlePart(stack) ? Rod.WOOD : null;
    }

    /** Обмотка рукояти или меча; null — нет. */
    @Nullable
    public static Wrap wrapOf(ItemStack stack) {
        Wrap wrap = stack.get(ModDataComponents.GRIP_WRAP.get());
        return wrap != null ? wrap : stack.is(ModItems.SWORD_GRIP.get()) ? Wrap.LEATHER : null;
    }

    public static boolean has(ItemStack stack, Rod rod) {
        return stack.get(ModDataComponents.HANDLE_ROD.get()) == rod;
    }

    public static boolean has(ItemStack stack, Wrap wrap) {
        return stack.get(ModDataComponents.GRIP_WRAP.get()) == wrap;
    }

    /** Множитель прочности инструмента от держака / рукояти. */
    public static float durability(ItemStack part) {
        float f = 1;
        Rod rod = rodOf(part);
        if (rod == Rod.OILED) f *= 1 + OILED_DURABILITY;
        if (rod == Rod.BONE) f *= 1 + BONE_DURABILITY;
        // изнашивается на 15 % медленнее — то же, что прочности больше в 1 / 0,85 раза
        if (wrapOf(part) == Wrap.PHANTOM) f /= 1 - PHANTOM_WEAR;
        return f;
    }

    /** Перенести материал держака / рукояти на собранный инструмент: компоненты, огнестойкость, атрибуты. */
    public static void applyToTool(ItemStack tool, ItemStack part, ItemStack head) {
        applyToTool(tool, part, head, 0);
    }

    /** @param minorSlime не используется (студень больше не даёт отбрасывания) */
    public static void applyToTool(ItemStack tool, ItemStack part, ItemStack head, double minorSlime) {
        Rod rod = rodOf(part);
        Wrap wrap = part.get(ModDataComponents.GRIP_WRAP.get());
        if (rod == null) return;
        if (rod != Rod.WOOD) tool.set(ModDataComponents.HANDLE_ROD.get(), rod);
        // у инструмента обмотку помним и кожаную — она видна на иконке; у меча кожаная — обычная
        if (wrap != null && (wrap != Wrap.LEATHER || !part.is(ModItems.SWORD_GRIP.get()))) tool.set(ModDataComponents.GRIP_WRAP.get(), wrap);
        if (rod == Rod.BLAZE) tool.set(DataComponents.FIRE_RESISTANT, Unit.INSTANCE);

        ItemAttributeModifiers mods = tool.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        boolean sword = part.is(ModItems.SWORD_GRIP.get());
        double attackSpeed = 0;
        // обмотка держака инструмента — про работу: шнур — скорость добычи (кролик и ламинария — в событиях)
        if (!sword && wrap == Wrap.STRING) mods = add(mods, Attributes.BLOCK_BREAK_SPEED, "string_speed", TOOL_STRING_SPEED,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        // щиток: +1 блок дальности — у меча до цели, у инструмента до блока
        // резонанс с закалкой в студне — ещё +0,5 блока (у мотыги резонанс другой — прочность, при сборке)
        boolean slimeRes = Tempering.of(head) == Tempering.Medium.SLIME && !ToolQuench.isHoe(tool);
        if (wrap == Wrap.SCUTE) mods = add(mods, sword ? Attributes.ENTITY_INTERACTION_RANGE : Attributes.BLOCK_INTERACTION_RANGE,
                "scute_reach", SCUTE_REACH + (slimeRes ? ToolQuench.SLIME_REACH : 0), AttributeModifier.Operation.ADD_VALUE);
        switch (rod) {
            case BONE -> {
                if (sword) attackSpeed += BONE_ATTACK_SPEED;
                else mods = add(mods, Attributes.BLOCK_BREAK_SPEED, "bone_speed", BONE_SPEED,
                        AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
            }
            // подкидывание цели — в HandleEvents
            case BREEZE -> attackSpeed += BREEZE_ATTACK_SPEED;
            // под водой копает как на суше: 0,2 → 1,0 (скорость атаки под водой — в HandleEvents)
            case PRISMARINE -> mods = add(mods, Attributes.SUBMERGED_MINING_SPEED, "prismarine_mining", 4,
                    AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
            default -> {}
        }
        if (sword && wrap == Wrap.STRING) attackSpeed += STRING_ATTACK_SPEED;
        if (attackSpeed > 0) mods = add(mods, Attributes.ATTACK_SPEED, "grip_attack_speed", attackSpeed,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        tool.set(DataComponents.ATTRIBUTE_MODIFIERS, mods);
    }

    private static ItemAttributeModifiers add(ItemAttributeModifiers mods, Holder<Attribute> attribute, String name,
                                              double amount, AttributeModifier.Operation op) {
        return mods.withModifierAdded(attribute, new AttributeModifier(ImmersiveSmithing.id("handle_" + name), amount, op),
                EquipmentSlotGroup.MAINHAND);
    }

    /** Ключ строки бонуса в подсказке; null — без бонуса. */
    @Nullable
    public static String bonusKey(Rod rod) {
        return rod == Rod.WOOD ? null : "tooltip.immersivesmithing.rod_bonus." + rod.getSerializedName();
    }

    /** tool — обмотка на держаке инструмента (у неё свои бонусы). */
    @Nullable
    public static String bonusKey(Wrap wrap, boolean tool) {
        return wrap == Wrap.LEATHER ? null
                : "tooltip.immersivesmithing." + (tool ? "wrap_bonus_tool." : "wrap_bonus.") + wrap.getSerializedName();
    }

    /**
     * Ключ бонуса обмотки на собранном инструменте: у кроличьей шкуры он свой у кирки, топора, лопаты и мотыги
     * (у держака без инструмента — общий, {@link #bonusKey(Wrap, boolean)}).
     */
    @Nullable
    public static String bonusKeyOnTool(Wrap wrap, ItemStack tool) {
        if (wrap != Wrap.RABBIT) return bonusKey(wrap, true);
        String kind = ToolQuench.isHoe(tool) ? "hoe" : ToolQuench.isShovel(tool) ? "shovel"
                : ToolQuench.isAxe(tool) ? "axe" : "pickaxe";
        return "tooltip.immersivesmithing.wrap_bonus_tool.rabbit_" + kind;
    }
}
