package com.immersivesmithing.item;

import net.minecraft.core.Holder;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;

/**
 * Кузнечный фартук (слот поножей): при взгляде на горн показывает температуру, топливо и готовность металла.
 * <p>
 * Рисуется GeckoLib ({@code geo/armor/smithing_apron}): всё висит на теле, а не на ногах. Пояс, нагрудник на лямках
 * через плечи, полотно из трёх звеньев, которое гнётся волной при ходьбе, завязки сзади. Инструменты из инвентаря
 * (молот, клещи, щётка, метла) висят на своих петлях и качаются
 * ({@link com.immersivesmithing.client.armor.ApronRenderer}).
 */
public class SmithingApronItem extends ArmorItem implements software.bernie.geckolib.animatable.GeoItem {
    private static final software.bernie.geckolib.animation.RawAnimation SWAY =
            software.bernie.geckolib.animation.RawAnimation.begin().thenLoop("sway");
    private final software.bernie.geckolib.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    public SmithingApronItem(Holder<ArmorMaterial> material, Properties properties) {
        super(material, Type.LEGGINGS, properties);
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
                if (renderer == null) renderer = new com.immersivesmithing.client.armor.ApronRenderer(SmithingApronItem.this);
                return renderer;
            }
        });
    }
}
