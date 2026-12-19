package com.immersivesmithing.item;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * Кованая броня (собирается на верстаке сборки из деталей и обычной кожаной брони или кольчуги). Тяжёлая и средняя немного замедляют:
 * каждая надетая часть — минус {@code speedPenalty} к скорости ходьбы.
 * <p>
 * Отрисовывается GeckoLib: модель, атлас и анимация покачивания на каждый набор «металл_тип»
 * ({@code geo/armor}, {@code textures/armor}, {@code animations/armor}); размах покачивания считается в анимации
 * из переменных движения ({@link com.immersivesmithing.client.armor.ArmorMotion}).
 */
public class SmithedArmorItem extends ArmorItem implements software.bernie.geckolib.animatable.GeoItem {
    private static final software.bernie.geckolib.animation.RawAnimation SWAY =
            software.bernie.geckolib.animation.RawAnimation.begin().thenLoop("sway");
    private final float speedPenalty;
    private ItemAttributeModifiers modifiers;
    private final software.bernie.geckolib.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    public SmithedArmorItem(Holder<ArmorMaterial> material, Type type, Properties properties, float speedPenalty) {
        super(material, type, properties);
        this.speedPenalty = speedPenalty;
    }

    /** Замедление ходьбы за эту часть брони (доля; мифрил — вдвое меньше). */
    public float speedPenalty() {
        return speedPenalty;
    }

    /** Набор брони, к которому относится предмет: «металл_тип» из имени {@code <металл>_<тип>_<часть>}. */
    public String armorSet() {
        String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(this).getPath();
        int last = path.lastIndexOf('_');
        return last > 0 ? path.substring(0, last) : path;
    }

    @Override
    public void registerControllers(software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new software.bernie.geckolib.animation.AnimationController<>(this, "sway", 0,
                state -> state.setAndContinue(SWAY)));
    }

    @Override
    public software.bernie.geckolib.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    @Override
    public void createGeoRenderer(java.util.function.Consumer<software.bernie.geckolib.animatable.client.GeoRenderProvider> consumer) {
        consumer.accept(new software.bernie.geckolib.animatable.client.GeoRenderProvider() {
            private net.minecraft.client.model.HumanoidModel<?> renderer;

            @Override
            public <T extends net.minecraft.world.entity.LivingEntity> net.minecraft.client.model.HumanoidModel<?> getGeoArmorRenderer(
                    @org.jetbrains.annotations.Nullable T entity, net.minecraft.world.item.ItemStack stack,
                    @org.jetbrains.annotations.Nullable net.minecraft.world.entity.EquipmentSlot slot,
                    @org.jetbrains.annotations.Nullable net.minecraft.client.model.HumanoidModel<T> original) {
                if (renderer == null) renderer = new com.immersivesmithing.client.armor.SmithedArmorRenderer(SmithedArmorItem.this);
                return renderer;
            }
        });
    }

    /** Набор «Иней» (2 части): по рыхлому снегу ходят, не проваливаясь (проверяются сапоги). */
    @Override
    public boolean canWalkOnPowderedSnow(net.minecraft.world.item.ItemStack stack, net.minecraft.world.entity.LivingEntity wearer) {
        return com.immersivesmithing.smithing.ArmorSets.has(wearer, com.immersivesmithing.smithing.Tempering.Medium.FROST, 2);
    }

    /** Кожаная подкладка: зачаровываемость +3 (при резонансе с закалкой — +6). */
    @Override
    public int getEnchantmentValue(net.minecraft.world.item.ItemStack stack) {
        int v = super.getEnchantmentValue(stack);
        if (com.immersivesmithing.smithing.Padding.of(stack) == com.immersivesmithing.smithing.Padding.LEATHER) {
            v += com.immersivesmithing.smithing.Padding.LEATHER_ENCHANT * (com.immersivesmithing.smithing.Padding.resonant(stack) ? 2 : 1);
        }
        return v;
    }

    @Override
    public ItemAttributeModifiers getDefaultAttributeModifiers() {
        if (modifiers == null) {
            ItemAttributeModifiers base = super.getDefaultAttributeModifiers();
            modifiers = speedPenalty <= 0 ? base : base.withModifierAdded(Attributes.MOVEMENT_SPEED,
                    new AttributeModifier(ImmersiveSmithing.id("armor_weight_" + getType().getName()), -speedPenalty,
                            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL),
                    EquipmentSlotGroup.bySlot(getEquipmentSlot()));
        }
        return modifiers;
    }
}
