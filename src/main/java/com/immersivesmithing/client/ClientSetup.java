package com.immersivesmithing.client;

import com.immersivesmithing.client.hud.ApronOverlay;
import com.immersivesmithing.client.hud.VesselHint;
import com.immersivesmithing.client.hud.JarHint;
import com.immersivesmithing.client.hud.DirtyHint;
import com.immersivesmithing.client.hud.CastingHint;
import com.immersivesmithing.client.item.TongsSlotDecorator;
import com.immersivesmithing.client.item.HeatSlotDecorator;
import com.immersivesmithing.client.item.ModularToolModels;
import com.immersivesmithing.client.item.TongsItemRenderer;
import com.immersivesmithing.client.item.WorkpieceItemRenderer;
import com.immersivesmithing.client.item.PartItemRenderer;
import com.immersivesmithing.client.item.BlankItemRenderer;
import com.immersivesmithing.client.render.VesselRenderer;
import com.immersivesmithing.client.render.ToolRackRenderer;
import com.immersivesmithing.client.render.SmithingForgeRenderer;
import com.immersivesmithing.client.render.SmithingAnvilRenderer;
import com.immersivesmithing.client.render.MortarRenderer;
import com.immersivesmithing.client.render.MeltingFurnaceRenderer;
import com.immersivesmithing.client.render.CrucibleVisuals;
import com.immersivesmithing.client.render.CrucibleRenderer;
import com.immersivesmithing.client.render.CoolingRackRenderer;
import com.immersivesmithing.client.render.CastingStandRenderer;
import com.immersivesmithing.client.render.BloomeryRenderer;
import com.immersivesmithing.client.render.BlankStackRenderer;
import com.immersivesmithing.client.render.BellowsRenderer;
import com.immersivesmithing.client.render.AssemblyTableRenderer;
import com.immersivesmithing.client.armor.GlovesRenderer;
import com.immersivesmithing.client.armor.ArmorMotion;
import com.immersivesmithing.client.armor.TemperedArmorTextures;
import com.immersivesmithing.client.particle.QuenchParticles;
import com.immersivesmithing.client.particle.ScaleFlakeParticle;
import com.immersivesmithing.client.particle.ForgeSparkParticle;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.client.scene.AnvilScene;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModParticles;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import com.immersivesmithing.registry.ModItems;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/** Клиентские события шины мода. */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class ClientSetup {
    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            AnvilScene.register();
            com.immersivesmithing.client.scene.AssemblyScene.register();
            com.immersivesmithing.client.scene.MortarScene.register();
            com.immersivesmithing.client.scene.CrucibleScene.register();
            ArmorMotion.register();   // переменные Molang для покачивания кованой брони
            // банка в инвентаре — так же заполнена, как стоящая (0..1 — доля порошка; powder — вид порошка / 10)
            net.minecraft.client.renderer.item.ItemProperties.register(ModItems.FLUX_JAR.get(),
                    com.immersivesmithing.ImmersiveSmithing.id("fill"), (stack, level, entity, seed) ->
                            com.immersivesmithing.block.FluxJarBlock.contents(stack)
                                    / (float) com.immersivesmithing.block.FluxJarBlock.MAX);
            net.minecraft.client.renderer.item.ItemProperties.register(ModItems.FLUX_JAR.get(),
                    com.immersivesmithing.ImmersiveSmithing.id("powder"), (stack, level, entity, seed) -> {
                        var p = com.immersivesmithing.block.FluxJarBlock.powder(stack);
                        return p == null ? 0 : p.ordinal() / 10.0F;
                    });
            // держак и рукоять — иконка по материалу (у держака — стержень × 7 + обмотка (0 — без неё);
            // у рукояти — стержень × 6 + обмотка), / 100
            net.minecraft.client.renderer.item.ItemProperties.register(ModItems.TOOL_HANDLE.get(),
                    com.immersivesmithing.ImmersiveSmithing.id("material"), (stack, level, entity, seed) -> {
                        var wrap = stack.get(com.immersivesmithing.registry.ModDataComponents.GRIP_WRAP.get());
                        return (com.immersivesmithing.smithing.Handles.rodOf(stack).ordinal() * 7
                                + (wrap == null ? 0 : wrap.ordinal() + 1)) / 100.0F;
                    });
            net.minecraft.client.renderer.item.ItemProperties.register(ModItems.SWORD_GRIP.get(),
                    com.immersivesmithing.ImmersiveSmithing.id("material"), (stack, level, entity, seed) -> {
                        int rod = com.immersivesmithing.smithing.Handles.rodOf(stack).ordinal();
                        // превью на столе сборки, пока обмотки нет: голый стержень (0,40 + стержень)
                        if (com.immersivesmithing.smithing.Handles.isBarePreview(stack)) return (40 + rod) / 100.0F;
                        return (rod * 6 + com.immersivesmithing.smithing.Handles.wrapOf(stack).ordinal()) / 100.0F;
                    });
            // иконки достижений: горящий горн, бочка с песком — по компоненту block_state предмета
            net.minecraft.client.renderer.item.ItemProperties.register(ModItems.SMITHING_FORGE.get(),
                    com.immersivesmithing.ImmersiveSmithing.id("lit"), (stack, level, entity, seed) -> blockStateFlag(stack, "lit"));
            net.minecraft.client.renderer.item.ItemProperties.register(ModItems.QUENCH_BARREL.get(),
                    com.immersivesmithing.ImmersiveSmithing.id("sand"), (stack, level, entity, seed) -> blockStateFlag(stack, "sand"));
            // деталь в окалине или горячая рисуется попиксельно (PartItemRenderer)
            for (var list : java.util.List.of(ModItems.ROUGH_PARTS, ModItems.TOOL_PARTS)) {
                for (var item : list) {
                    net.minecraft.client.renderer.item.ItemProperties.register(item.get(), PartItemRenderer.ALTERED,
                            (stack, level, entity, seed) -> PartItemRenderer.isAltered(stack) ? 1.0F : 0.0F);
                }
            }
        });
    }

    /** 1, если в компоненте block_state предмета свойство {@code name} = true. */
    private static float blockStateFlag(net.minecraft.world.item.ItemStack stack, String name) {
        var props = stack.get(net.minecraft.core.component.DataComponents.BLOCK_STATE);
        return props != null && "true".equals(props.properties().get(name)) ? 1.0F : 0.0F;
    }

    /** Инструменты с верстака сборки — иконка из деталей (стержень, обмотка, гарда, навершие). */
    @SubscribeEvent
    public static void modularTools(ModelEvent.ModifyBakingResult event) {
        ModularToolModels.wrap(event);
        BlueprintTableModel.wrap(event);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.SMITHING_ANVIL.get(), SmithingAnvilRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.SMITHING_FORGE.get(), SmithingForgeRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.ASSEMBLY_TABLE.get(), AssemblyTableRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.BELLOWS.get(), BellowsRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.SAND_BARREL.get(), VesselRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.QUENCH_TUB.get(), VesselRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.MORTAR.get(), MortarRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CRUCIBLE.get(), CrucibleRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.BLOOMERY_TAP.get(), BloomeryRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.MELTING_FURNACE.get(), MeltingFurnaceRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CASTING_STAND.get(), CastingStandRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.COOLING_RACK.get(), CoolingRackRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.BLANK_STACK.get(), BlankStackRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.TOOL_RACK.get(), ToolRackRenderer::new);
    }

    /** Панель фартука при взгляде на горн — над прицелом. */
    @SubscribeEvent
    public static void registerGuiLayers(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) {
        event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR, ApronOverlay.ID,
                ApronOverlay::render);
        event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR, DirtyHint.ID,
                DirtyHint::renderLayer);
        event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR, JarHint.ID,
                JarHint::renderLayer);
        event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR, CastingHint.ID,
                CastingHint::renderLayer);
        event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR, VesselHint.ID,
                VesselHint::renderLayer);
        // риск ожога («Горячий» / «Очень горячий») — строкой в табличках фартука (HotHint.line), отдельного слоя нет
    }

    /** Ведро закалочной жидкости: слой 1 (жидкость) — в цвет жидкости. */
    @SubscribeEvent
    public static void registerItemColors(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Item event) {
        event.register((stack, tint) -> {
            if (tint != 1) return -1;
            var liquid = stack.get(com.immersivesmithing.registry.ModDataComponents.BUCKET_LIQUID.get());
            return liquid == null ? -1 : 0xFF000000 | liquid.color;
        }, ModItems.QUENCH_BUCKET.get());
    }

    /** Стадия 2 нагрева: горячие предметы в инвентаре — цвет каления и переливание (любые предметы с температурой). */
    @SubscribeEvent
    public static void registerItemDecorations(net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent event) {
        for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            event.register(item, HeatSlotDecorator.INSTANCE);
            event.register(item, TongsSlotDecorator.INSTANCE);   // сам проверяет тег клещей
        }
    }

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.SPARK.get(), sprites -> new ForgeSparkParticle.Provider(sprites, false));
        event.registerSpriteSet(ModParticles.SPARK_FLASH.get(), sprites -> new ForgeSparkParticle.Provider(sprites, true));
        event.registerSpriteSet(ModParticles.SPARK_MITHRIL.get(),
                sprites -> new ForgeSparkParticle.Provider(sprites, false, ForgeSparkParticle.Palette.MITHRIL));
        event.registerSpriteSet(ModParticles.SPARK_FLASH_MITHRIL.get(),
                sprites -> new ForgeSparkParticle.Provider(sprites, true, ForgeSparkParticle.Palette.MITHRIL));
        event.registerSpriteSet(ModParticles.SPARK_ADAMANTIUM.get(),
                sprites -> new ForgeSparkParticle.Provider(sprites, false, ForgeSparkParticle.Palette.ADAMANTIUM));
        event.registerSpriteSet(ModParticles.SPARK_FLASH_ADAMANTIUM.get(),
                sprites -> new ForgeSparkParticle.Provider(sprites, true, ForgeSparkParticle.Palette.ADAMANTIUM));
        event.registerSpriteSet(ModParticles.SCALE_FLAKE.get(), ScaleFlakeParticle.Provider::new);
        event.registerSpriteSet(ModParticles.EMBER.get(), com.immersivesmithing.client.particle.EmberParticle.Provider::new);
        event.registerSpriteSet(ModParticles.QUENCH_BUBBLE.get(), QuenchParticles.BubbleProvider::new);
        event.registerSpriteSet(ModParticles.QUENCH_STEAM.get(), QuenchParticles.SteamProvider::new);
    }

    /** Отдельная плоская модель клещей — её рисует TongsItemRenderer под металлом в губках. */
    @SubscribeEvent
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        event.register(TongsItemRenderer.BASE_MODEL);
        event.register(BellowsRenderer.TOP_MODEL);
        event.register(BellowsRenderer.LEATHER_MODEL);
        event.register(BellowsRenderer.CONNECTOR_MODEL);
        event.register(MortarRenderer.PESTLE_MODEL);
        // декорации стола сборки
        event.register(AssemblyTableRenderer.CANDELABRA);
        event.register(AssemblyTableRenderer.RULER);
        event.register(AssemblyTableRenderer.COMPASS);
        event.register(AssemblyTableRenderer.SCROLLS);
        event.register(AssemblyTableRenderer.INKWELL);
        event.register(CrucibleVisuals.MODEL);
        event.register(CrucibleVisuals.LID_MODEL);
        event.register(CrucibleVisuals.QUARTZ_MODEL);
        event.register(CrucibleVisuals.QUARTZ_LID_MODEL);
        event.register(CrucibleVisuals.RAW_MODEL);
        event.register(CrucibleVisuals.RAW_CLAY_MODEL);
        event.register(MeltingFurnaceRenderer.DOOR_MODEL);
        event.register(CastingStandRenderer.CRADLE_MODEL);
    }

    /** Ресурсы перезагрузили — закалённые текстуры брони собрать заново. */
    @SubscribeEvent
    public static void reloadListeners(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager ->
                { TemperedArmorTextures.clear(); });
    }

    /**
     * Встроенный ресурспак «16x Armor» (resourcepacks/armor_16x в jar): броня в ванильных 16x-пикселях. Выключен по
     * умолчанию — включается в «Пакетах ресурсов».
     */
    @SubscribeEvent
    public static void packFinders(net.neoforged.neoforge.event.AddPackFindersEvent event) {
        if (event.getPackType() != net.minecraft.server.packs.PackType.CLIENT_RESOURCES) return;
        event.addPackFinders(ImmersiveSmithing.id("resourcepacks/armor_16x"), net.minecraft.server.packs.PackType.CLIENT_RESOURCES,
                net.minecraft.network.chat.Component.translatable("pack.immersivesmithing.armor_16x"),
                // «встроенный», но сам не включается (false — не добавлять автоматически)
                net.minecraft.server.packs.repository.PackSource.create(name -> net.minecraft.network.chat.Component.translatable(
                        "pack.nameAndSource", name, net.minecraft.network.chat.Component.translatable("pack.source.builtin"))
                        .withStyle(net.minecraft.ChatFormatting.GRAY), false),
                false, net.minecraft.server.packs.repository.Pack.Position.TOP);
    }

    @SubscribeEvent
    public static void registerItemExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(GlovesRenderer.extensions(), ModItems.SMITHING_GLOVES.get());
        // кованая броня рисуется GeckoLib (SmithedArmorItem.createGeoRenderer), своих расширений ей не нужно
        // детали: прогоревшие и в окалине — попиксельно (модель-переопределение «altered» — builtin/entity)
        event.registerItem(new IClientItemExtensions() {
            private PartItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new PartItemRenderer();
                return renderer;
            }

            @Override
            public boolean applyForgeHandTransform(com.mojang.blaze3d.vertex.PoseStack poseStack,
                                                   net.minecraft.client.player.LocalPlayer player,
                                                   net.minecraft.world.entity.HumanoidArm arm, ItemStack itemInHand,
                                                   float partialTick, float equipProcess, float swingProcess) {
                polishedHandTransform(poseStack, player, arm, itemInHand, partialTick);
                return false;
            }

            // деталь, которую шлифуют камнем из другой руки: от третьего лица рука тоже сведена к груди
            @Override
            public net.minecraft.client.model.HumanoidModel.ArmPose getArmPose(net.minecraft.world.entity.LivingEntity entity,
                                                                              net.minecraft.world.InteractionHand hand, ItemStack stack) {
                return entity.isUsingItem() && entity.getUsedItemHand() != hand
                        && entity.getUseItem().is(ModItems.POLISHING_STONE.get())
                        && com.immersivesmithing.item.PolishingStoneItem.canPolish(stack) ? PolishPose.pose() : null;
            }
        }, java.util.stream.Stream.of(ModItems.ROUGH_PARTS, ModItems.TOOL_PARTS)
                .flatMap(java.util.List::stream).map(net.neoforged.neoforge.registries.DeferredItem::get)
                .toArray(net.minecraft.world.item.Item[]::new));

        // заготовки-бруски — везде той же объёмной моделью, что на наковальне (с нагревом)
        event.registerItem(new IClientItemExtensions() {
            private BlankItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new BlankItemRenderer();
                return renderer;
            }
        }, java.util.stream.Stream.concat(java.util.Arrays.stream(com.immersivesmithing.smithing.Blanks.all()),
                com.immersivesmithing.smithing.Blanks.forms().stream()).toArray(net.minecraft.world.item.Item[]::new));

        // поковка — из своих пикселей, той формой, что выросла на наковальне
        event.registerItem(new IClientItemExtensions() {
            private WorkpieceItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new WorkpieceItemRenderer();
                return renderer;
            }
        }, ModItems.WORKPIECE.get());

        event.registerItem(new IClientItemExtensions() {
            private TongsItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new TongsItemRenderer();
                return renderer;
            }

            // тигель в клещах несут двумя руками
            @Override
            public net.minecraft.client.model.HumanoidModel.ArmPose getArmPose(net.minecraft.world.entity.LivingEntity entity,
                                                                              net.minecraft.world.InteractionHand hand, ItemStack stack) {
                return hand == net.minecraft.world.InteractionHand.MAIN_HAND && com.immersivesmithing.smithing.TwoHanded.of(stack)
                        != com.immersivesmithing.smithing.TwoHanded.Kind.NONE ? TongsCarryPose.pose() : null;
            }
        }, ModItems.SMITHING_TONGS.get());

        // тигель в руках — тоже двумя руками, за боковые стенки
        event.registerItem(new IClientItemExtensions() {
            @Override
            public net.minecraft.client.model.HumanoidModel.ArmPose getArmPose(net.minecraft.world.entity.LivingEntity entity,
                                                                              net.minecraft.world.InteractionHand hand, ItemStack stack) {
                return hand == net.minecraft.world.InteractionHand.MAIN_HAND ? TongsCarryPose.pose() : null;
            }
        }, ModItems.CRUCIBLE.get(), ModItems.QUARTZ_CRUCIBLE.get(), ModItems.RAW_CRUCIBLE.get(), ModItems.RAW_QUARTZ_CRUCIBLE.get());

        // Полировальный камень: рука с камнем ходит к центру и трёт деталь туда-обратно
        event.registerItem(new IClientItemExtensions() {
            @Override
            public boolean applyForgeHandTransform(com.mojang.blaze3d.vertex.PoseStack poseStack,
                                                   net.minecraft.client.player.LocalPlayer player,
                                                   net.minecraft.world.entity.HumanoidArm arm, ItemStack itemInHand,
                                                   float partialTick, float equipProcess, float swingProcess) {
                if (!player.isUsingItem() || player.getUseItem() != itemInHand) return false;
                float k = polishBlend(player, partialTick);
                float side = arm == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
                // камень ложится на крайние пиксели детали в другой руке и ходит вдоль её кромки
                ItemStack part = com.immersivesmithing.item.PolishingStoneItem.partFor(player, player.getUsedItemHand());
                poseStack.mulPose(stonePose(player, side, part, k, partialTick));
                poseStack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(side * STONE_TILT * k));
                return false;
            }

            // от третьего лица (и для других игроков): руки сведены и трут деталь
            @Override
            public net.minecraft.client.model.HumanoidModel.ArmPose getArmPose(net.minecraft.world.entity.LivingEntity entity,
                                                                              net.minecraft.world.InteractionHand hand, ItemStack stack) {
                return entity.isUsingItem() && entity.getUsedItemHand() == hand && entity.getUseItem() == stack
                        && !com.immersivesmithing.item.PolishingStoneItem.partFor(entity, hand).isEmpty()
                        ? PolishPose.pose() : null;
            }
        }, ModItems.POLISHING_STONE.get());

    }

    private static final float STONE_TILT = 35.0F, PART_TILT = -15.0F, DEG = (float) Math.PI / 180;

    /** Сдвиг детали в руке, пока её шлифуют: к центру экрана и чуть подрагивает. */
    private static org.joml.Vector3f partShift(float side, float k, float phase) {
        float shake = net.minecraft.util.Mth.sin(phase + 1.3F) * 0.02F * k;
        return new org.joml.Vector3f(side * -0.40F * k + shake, 0.04F * k, -0.04F * k);
    }

    /**
     * Где на экране (в пространстве камеры) точка (x, y) плоской иконки в руке: свой сдвиг и наклон,
     * ванильный сдвиг руки и вид предмета от первого лица (item/generated).
     */
    private static org.joml.Vector3f handPoint(float side, org.joml.Vector3f shift, float tiltDeg, float x, float y) {
        org.joml.Matrix4f m = new org.joml.Matrix4f().translation(shift).rotateZ(tiltDeg * DEG)
                .translate(side * 0.56F, -0.52F, -0.72F)
                .translate(side * 1.13F / 16, 3.2F / 16, 1.13F / 16)
                .rotateXYZ(0, side * -90 * DEG, side * 25 * DEG).scale(0.68F).translate(-0.5F, -0.5F, -0.5F);
        return m.transformPosition(new org.joml.Vector3f(x, y, 0.5F));
    }

    /** Верхняя кромка иконки детали (по столбцам — самый верхний непрозрачный пиксель) около её высшей точки. */
    private static final java.util.Map<net.minecraft.world.item.Item, float[][]> EDGES = new java.util.HashMap<>();

    private static float[][] edge(ItemStack part) {
        return EDGES.computeIfAbsent(part.getItem(), item -> {
            net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
            var sprite = net.minecraft.client.Minecraft.getInstance().getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                    .apply(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath()));
            int w = sprite.contents().width(), h = sprite.contents().height();
            int[] top = new int[16];
            int best = -1;
            for (int u = 0; u < 16; u++) {
                top[u] = -1;
                for (int v = 0; v < 16; v++) {
                    if (!sprite.contents().isTransparent(0, u * w / 16, v * h / 16)) { top[u] = v; break; }
                }
                if (top[u] >= 0 && (best < 0 || top[u] < top[best])) best = u;
            }
            if (best < 0) return new float[][]{{8, 8}};
            java.util.List<float[]> pts = new java.util.ArrayList<>();
            for (int u = Math.max(0, best - 3); u <= Math.min(15, best + 3); u++) {
                if (top[u] >= 0) pts.add(new float[]{u, top[u]});
            }
            return pts.toArray(new float[0][]);
        });
    }

    /**
     * Поза руки с камнем (в пространстве камеры, до ванильного положения руки): камень ложится плашмя на грань детали
     * во второй руке — центром на её кромку, на отступе к глазу — и ходит туда-обратно вдоль кромки, повторяя её
     * очертания. Обе иконки в руках видны почти ребром и уходят вглубь кадра: камень, просто подведённый к кромке,
     * проходил сквозь деталь, поэтому его плоскость поворачивается параллельно плоскости детали.
     */
    static org.joml.Matrix4f stonePose(net.minecraft.client.player.LocalPlayer player, float side, ItemStack part, float k,
                                       float partialTick) {
        if (part.isEmpty() || k <= 0) return new org.joml.Matrix4f();
        float phase = polishPhase(player, partialTick);
        float[][] pts = edge(part);
        float t = (0.5F + 0.5F * net.minecraft.util.Mth.sin(phase)) * (pts.length - 1);
        int i = Math.min(pts.length - 1, (int) t);
        float f = t - i;
        float[] a = pts[i], b = pts[Math.min(pts.length - 1, i + 1)];
        float u = a[0] + (b[0] - a[0]) * f, v = a[1] + (b[1] - a[1]) * f;
        float partSide = -side;
        org.joml.Vector3f pShift = partShift(partSide, k, phase), zero = new org.joml.Vector3f();
        float pTilt = partSide * PART_TILT * k, sTilt = side * STONE_TILT * k;
        org.joml.Vector3f target = handPoint(partSide, pShift, pTilt, (u + 0.5F) / 16, 1 - (v + 0.5F) / 16);
        org.joml.Vector3f n = planeNormal(partSide, pShift, pTilt);
        org.joml.Vector3f s0 = handPoint(side, zero, sTilt, 0.5F, 0.5F);
        org.joml.Vector3f ns = planeNormal(side, zero, sTilt);
        // плоскость камня — параллельно плоскости детали (ближайшим поворотом, ~20°: камень не переворачивается);
        // центр — над точкой кромки на отступе к глазу
        org.joml.Quaternionf q = new org.joml.Quaternionf().rotationTo(ns, ns.dot(n) < 0 ? new org.joml.Vector3f(n).negate() : n);
        org.joml.Quaternionf qk = new org.joml.Quaternionf().slerp(q, k);
        org.joml.Vector3f goal = new org.joml.Vector3f(n).mul(STONE_CLEARANCE).add(target);
        org.joml.Vector3f c = goal.mul(k).add(new org.joml.Vector3f(s0).mul(1 - k)).sub(qk.transform(new org.joml.Vector3f(s0)));
        return new org.joml.Matrix4f().translation(c).rotate(qk);
    }

    /** Нормаль плоскости иконки в руке (в пространстве камеры), повёрнутая к глазу (он в начале координат). */
    private static org.joml.Vector3f planeNormal(float side, org.joml.Vector3f shift, float tiltDeg) {
        org.joml.Vector3f p0 = handPoint(side, shift, tiltDeg, 0.5F, 0.5F);
        org.joml.Vector3f n = handPoint(side, shift, tiltDeg, 1, 0.5F).sub(p0)
                .cross(handPoint(side, shift, tiltDeg, 0.5F, 1).sub(p0)).normalize();
        if (n.dot(new org.joml.Vector3f(p0).negate()) < 0) n.negate();
        return n;
    }
    /** Отступ камня от плоскости детали: полтолщины детали и камня (по пикселю × 0,68) и запас. */
    private static final float STONE_CLEARANCE = 0.68F / 16 + 0.01F;


    /** Навершие во второй руке, пока его шлифуют камнем: подносится к центру и чуть подрагивает. */
    static void polishedHandTransform(com.mojang.blaze3d.vertex.PoseStack poseStack,
                                      net.minecraft.client.player.LocalPlayer player,
                                      net.minecraft.world.entity.HumanoidArm arm, ItemStack itemInHand, float partialTick) {
        if (!com.immersivesmithing.smithing.ToolParts.isRough(itemInHand) || !player.isUsingItem()
                || !player.getUseItem().is(ModItems.POLISHING_STONE.get()) || player.getUseItem() == itemInHand) {
            return;
        }
        float k = polishBlend(player, partialTick);
        float side = arm == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : -1;
        org.joml.Vector3f s = partShift(side, k, polishPhase(player, partialTick));
        poseStack.translate(s.x, s.y, s.z);
        poseStack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(side * PART_TILT * k));
    }

    /** Сколько тиков уже трут камнем. */
    private static float polishUsed(net.minecraft.client.player.LocalPlayer player, float partialTick) {
        return com.immersivesmithing.item.PolishingStoneItem.POLISH_TICKS - player.getUseItemRemainingTicks() + partialTick;
    }

    /** Фаза трения (радианы). */
    private static float polishPhase(net.minecraft.client.player.LocalPlayer player, float partialTick) {
        return polishUsed(player, partialTick) / com.immersivesmithing.item.PolishingStoneItem.RUB_PERIOD
                * net.minecraft.util.Mth.TWO_PI;
    }

    /** Плавный подвод рук к центру за первые 4 тика. */
    private static float polishBlend(net.minecraft.client.player.LocalPlayer player, float partialTick) {
        return net.minecraft.util.Mth.clamp(polishUsed(player, partialTick) / 4.0F, 0.0F, 1.0F);
    }

    private ClientSetup() {}
}
