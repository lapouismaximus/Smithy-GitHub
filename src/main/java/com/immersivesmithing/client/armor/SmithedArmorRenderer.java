package com.immersivesmithing.client.armor;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.item.SmithedArmorItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Кованая броня через GeckoLib: одна модель, атлас и анимация на набор «металл_тип» (все четыре части в одной модели,
 * GeckoLib показывает кости своего слота). Детали поножей, висящие на теле (набедренные щитки, пояс), лежат в дочерних
 * костях тела с именем {@code legs_*} и видны только со слотом поножей; остальные дочерние кости тела — с нагрудником.
 */
public class SmithedArmorRenderer extends GeoArmorRenderer<SmithedArmorItem> {
    public SmithedArmorRenderer(SmithedArmorItem item) {
        super(new SetModel(item.armorSet()));
        // у адамантия руны светятся (маска свечения <атлас>_glowmask.png)
        // маска свечения — по текстуре подкладки, без цвета закалки (у собранной на лету текстуры своей маски нет)
        if (item.armorSet().startsWith("adamantium")) addRenderLayer(new AutoGlowingGeoLayer<>(this) {
            @Override
            protected ResourceLocation getTextureResource(SmithedArmorItem animatable) {
                return paddedTexture(animatable);
            }

            /**
             * Под шейдерпаком полупрозрачный слой свечения GeckoLib помечает светящейся всю броню (пак пишет
             * «свечение» и для прозрачных пикселей слоя) — там руны рисуем с отсечением прозрачного: светятся
             * только они.
             */
            @Override
            protected net.minecraft.client.renderer.RenderType getRenderType(SmithedArmorItem animatable,
                                                                             @org.jetbrains.annotations.Nullable net.minecraft.client.renderer.MultiBufferSource bufferSource) {
                var type = super.getRenderType(animatable, bufferSource); // заодно создаёт текстуру свечения
                if (type == null || !com.immersivesmithing.compat.IrisCompat.shadersOn()) return type;
                return net.minecraft.client.renderer.RenderType.entityCutoutNoCull(
                        software.bernie.geckolib.cache.texture.AutoGlowingTexture.getEmissiveResource(getTextureResource(animatable)));
            }

            @Override
            public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, SmithedArmorItem animatable,
                               software.bernie.geckolib.cache.object.BakedGeoModel bakedModel,
                               @org.jetbrains.annotations.Nullable net.minecraft.client.renderer.RenderType renderType,
                               net.minecraft.client.renderer.MultiBufferSource bufferSource,
                               @org.jetbrains.annotations.Nullable com.mojang.blaze3d.vertex.VertexConsumer buffer,
                               float partialTick, int packedLight, int packedOverlay) {
                // в карте теней руны не нужны (тень и так от брони)
                if (com.immersivesmithing.compat.IrisCompat.shadowPass()) return;
                super.render(poseStack, animatable, bakedModel, renderType, bufferSource, buffer, partialTick, packedLight, packedOverlay);
            }
        });
    }

    /**
     * Текстура: по подкладке (кольчужные и кожаные части — из её материала) и по закалке (металл — в цвете жидкости,
     * см. {@link TemperedArmorTextures}).
     */
    @Override
    public ResourceLocation getTextureLocation(SmithedArmorItem animatable) {
        ResourceLocation padded = paddedTexture(animatable);
        var stack = getCurrentStack();
        var medium = stack == null ? null : TemperedArmorTextures.medium(stack);
        return medium == null ? padded : TemperedArmorTextures.get(padded, animatable.armorSet(), medium);
    }

    /** Текстура по подкладке (без подкладки — исходная текстура набора). */
    private ResourceLocation paddedTexture(SmithedArmorItem animatable) {
        ResourceLocation base = super.getTextureLocation(animatable);
        var stack = getCurrentStack();
        var pad = stack == null ? null : com.immersivesmithing.smithing.Padding.of(stack);
        if (pad == null) return base;
        return base.withPath(base.getPath().replace(".png", "_" + pad.texture + ".png"));
    }

    /** Мембрана фантома в текстуре полупрозрачная — такую броню рисуем с прозрачностью; остальную — как обычно. */
    @Override
    public net.minecraft.client.renderer.RenderType getRenderType(SmithedArmorItem animatable, ResourceLocation texture,
                                                                  @org.jetbrains.annotations.Nullable net.minecraft.client.renderer.MultiBufferSource bufferSource,
                                                                  float partialTick) {
        var stack = getCurrentStack();
        if (stack != null && com.immersivesmithing.smithing.Padding.of(stack) == com.immersivesmithing.smithing.Padding.PHANTOM) {
            return net.minecraft.client.renderer.RenderType.entityTranslucent(texture);
        }
        return super.getRenderType(animatable, texture, bufferSource, partialTick);
    }

    @Override
    protected void applyBoneVisibilityBySlot(EquipmentSlot slot) {
        super.applyBoneVisibilityBySlot(slot);
        // невидимость от брони прячет и саму броню
        if (getCurrentEntity() instanceof net.minecraft.world.entity.LivingEntity living
                && com.immersivesmithing.smithing.ArmorAbilities.cloaked(living)) {
            setAllVisible(false);
            return;
        }
        if (this.body == null) return;
        boolean legs = slot == EquipmentSlot.LEGS, chest = slot == EquipmentSlot.CHEST;
        // поножи тоже рисуются на теле (пояс, набедренники): ванильный слой включает для них часть «тело»
        if (legs) setBoneVisible(this.body, ((HumanoidModel<?>) this).body.visible);
        for (GeoBone child : this.body.getChildBones()) {
            boolean legsPart = child.getName().startsWith("legs_");
            child.setHidden(!((legs && legsPart) || (chest && !legsPart)));
        }
    }

    /** Модель набора: geo/armor/&lt;набор&gt;.geo.json, textures/armor/&lt;набор&gt;.png, animations/armor/&lt;набор&gt;.animation.json. */
    private static final class SetModel extends GeoModel<SmithedArmorItem> {
        private final ResourceLocation model, texture, animation;

        SetModel(String set) {
            this.model = ImmersiveSmithing.id("geo/armor/" + set + ".geo.json");
            this.texture = ImmersiveSmithing.id("textures/armor/" + set + ".png");
            this.animation = ImmersiveSmithing.id("animations/armor/" + set + ".animation.json");
        }

        @Override
        public ResourceLocation getModelResource(SmithedArmorItem animatable) {
            return model;
        }

        @Override
        public ResourceLocation getTextureResource(SmithedArmorItem animatable) {
            return texture;
        }

        @Override
        public ResourceLocation getAnimationResource(SmithedArmorItem animatable) {
            return animation;
        }
    }
}
