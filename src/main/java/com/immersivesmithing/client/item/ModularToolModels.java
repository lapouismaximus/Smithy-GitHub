package com.immersivesmithing.client.item;

import com.immersivesmithing.client.armor.TemperedArmorTextures;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Alloy;
import com.immersivesmithing.smithing.Handles;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolParts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.UnbakedGeometryHelper;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Модульные иконки инструментов со стола сборки: иконка собирается из слоёв деталей — держак (стержень), обмотка,
 * шлифованное навершие; у меча — клинок, гарда, рукоять, навершие меча (каждое своего металла). Слои — текстуры
 * {@code item/modular/*}: шлифованные детали, сдвинутые на место навершия на иконке инструмента. Иконка строится
 * попиксельно: каждый пиксель берётся у верхней детали в этом месте, нижние под ней вычитаются — детали не
 * накладываются друг на друга, бока объёмной иконки идут по краю общей формы.
 * <p>
 * Закалённый металл — в цвет своей жидкости: рабочая часть — жидкостью инструмента, гарда и навершие меча — своей.
 * Так же перекрашиваются и сами детали инструментов (рабочие части, гарды, навершия меча, клинья) — шлифованные
 * и нешлифованные (у нешлифованных палитра темнее).
 */
public final class ModularToolModels {
    private ModularToolModels() {}

    private static final String[] TYPES = {"pickaxe", "axe", "shovel", "hoe", "sword"};
    private static final int SWORD = 4;
    /** Насколько цвет закалки на иконке инструмента сильнее, чем на броне: иконка мелкая, цвет должен читаться. */
    private static final float TEMPER_BOOST = 1.6F;
    /** Закалочный цвет нешлифованной детали — темнее: под окалиной он тусклый. */
    private static final float ROUGH_DARK = 0.65F;

    /**
     * Слой иконки: текстура; жидкость закалки (null — не перекрашивать); текстура, по чьей средней яркости приводится
     * цвет (у нешлифованной — шлифованная); нешлифованная ли (темнее); адамантий (темнее тон); маска металла
     * (null — металл весь слой; иначе в цвет закалки только её непрозрачные пиксели — у брони кожа, латунь и ткань
     * остаются своими).
     */
    private record Layer(ResourceLocation sprite, @Nullable Tempering.Medium medium, ResourceLocation meanSprite,
                         boolean rough, boolean adamantium, @Nullable ResourceLocation mask) {
        Layer(ResourceLocation sprite, @Nullable Tempering.Medium medium, ResourceLocation meanSprite, boolean rough, boolean adamantium) {
            this(sprite, medium, meanSprite, rough, adamantium, null);
        }

        static Layer plain(ResourceLocation sprite) {
            return new Layer(sprite, null, sprite, false, false);
        }
    }

    /** Подменить модели инструментов и деталей обёртками, которые собирают иконку попиксельно. */
    public static void wrap(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        Item[] iron = {Items.IRON_PICKAXE, Items.IRON_AXE, Items.IRON_SHOVEL, Items.IRON_HOE, Items.IRON_SWORD};
        for (int type = 0; type < TYPES.length; type++) {
            wrapItem(models, iron[type], type, Alloy.IRON);
            if (type < ModItems.MITHRIL_TOOLS.size()) wrapItem(models, ModItems.MITHRIL_TOOLS.get(type).get(), type, Alloy.MITHRIL);
            if (type < ModItems.ADAMANTIUM_TOOLS.size()) wrapItem(models, ModItems.ADAMANTIUM_TOOLS.get(type).get(), type, Alloy.ADAMANTIUM);
        }
        // детали инструментов (без пластин брони)
        for (var list : List.of(ModItems.TOOL_PARTS, ModItems.ROUGH_PARTS)) {
            for (int i = 0; i < ModItems.TOOL_PART_COUNT && i < list.size(); i++) {
                ModelResourceLocation id = ModelResourceLocation.inventory(BuiltInRegistries.ITEM.getKey(list.get(i).get()));
                BakedModel model = models.get(id);
                if (model != null) models.put(id, new PartModel(model));
            }
        }
        // иконки брони: закалённая — металл (по маске item/mask/<броня>) в цвет жидкости
        for (var armor : ModItems.ARMOR) {
            ModelResourceLocation id = ModelResourceLocation.inventory(BuiltInRegistries.ITEM.getKey(armor.get()));
            BakedModel model = models.get(id);
            if (model != null) models.put(id, new ArmorModel(model));
        }
    }

    private static void wrapItem(Map<ModelResourceLocation, BakedModel> models, Item item, int type, Alloy metal) {
        ModelResourceLocation id = ModelResourceLocation.inventory(BuiltInRegistries.ITEM.getKey(item));
        BakedModel model = models.get(id);
        if (model != null) models.put(id, new Modular(model, type, metal));
    }

    @Nullable
    private static Tempering.Medium tone(@Nullable Tempering.Medium medium) {
        return TemperedArmorTextures.hasTone(medium) ? medium : null;
    }

    private static ResourceLocation modular(String name) {
        return ImmersiveSmithing.id("item/modular/" + name);
    }

    /** Слой детали меча / рабочей части: нешлифованная — {name}_rough, яркость — по шлифованной. */
    private static Layer metalLayer(String name, boolean rough, @Nullable Tempering.Medium medium, Alloy metal) {
        return new Layer(modular(name + (rough ? "_rough" : "")), tone(medium), modular(name), rough, metal == Alloy.ADAMANTIUM);
    }

    /** Слои иконки этого инструмента; пусто — обычная иконка. */
    private static List<Layer> layers(ItemStack stack, int type, Alloy metal) {
        List<Layer> out = new ArrayList<>();
        // железные с верстака — ванильная иконка; мифриловые и адамантиевые — всегда из деталей (своей текстуры нет)
        if (!stack.has(ModDataComponents.ASSEMBLY.get()) && metal == Alloy.IRON) return out;
        Handles.Rod rod = stack.get(ModDataComponents.HANDLE_ROD.get());
        Handles.Wrap wrap = stack.get(ModDataComponents.GRIP_WRAP.get());
        String t = TYPES[type];
        String r = (rod != null ? rod : Handles.Rod.WOOD).getSerializedName();
        // нешлифованные детали — своим тёмным слоем ({слой}_rough); гарда и навершие меча — в цвет своей закалки
        boolean head = false, guardRough = false, pommelRough = false;
        Alloy guard = metal, pommel = metal;
        Tempering.Medium guardMedium = null, pommelMedium = null;
        var assembly = stack.getOrDefault(ModDataComponents.ASSEMBLY.get(), net.minecraft.world.item.component.ItemContainerContents.EMPTY);
        for (ItemStack p : assembly.nonEmptyItems()) {
            ToolParts.Role role = ToolParts.role(p);
            boolean rough = ToolParts.isRough(p);
            if (role == ToolParts.Role.WORKING) head = rough;
            if (role == ToolParts.Role.GUARD) {
                guard = Alloy.of(p);
                guardRough = rough;
                guardMedium = Tempering.of(p);
            }
            if (role == ToolParts.Role.POMMEL) {
                pommel = Alloy.of(p);
                pommelRough = rough;
                pommelMedium = Tempering.of(p);
            }
        }
        Tempering.Medium medium = Tempering.of(stack);
        if (type == SWORD) {
            // клинок, гарда, навершие, рукоять сверху (стержень и обмотка — она у меча всегда есть):
            // конец рукояти перекрывает верхний правый пиксель навершия
            out.add(metalLayer("sword_blade_" + metal.id(), head, medium, metal));
            out.add(metalLayer("sword_guard_" + guard.id(), guardRough, guardMedium, guard));
            out.add(metalLayer("sword_pommel_" + pommel.id(), pommelRough, pommelMedium, pommel));
            out.add(Layer.plain(modular("sword_rod_" + r)));
            out.add(Layer.plain(modular("sword_wrap_" + (wrap != null ? wrap : Handles.Wrap.LEATHER).getSerializedName())));
        } else {
            // держак, обмотка, навершие сверху (оно обхватывает держак)
            out.add(Layer.plain(modular(t + "_rod_" + r)));
            if (wrap != null) out.add(Layer.plain(modular(t + "_wrap_" + wrap.getSerializedName())));
            out.add(metalLayer(t + "_head_" + metal.id(), head, medium, metal));
        }
        return out;
    }

    private static final class Modular extends BakedModelWrapper<BakedModel> {
        private final int type;
        private final Alloy metal;
        private final Map<List<Layer>, BakedModel> cache = new ConcurrentHashMap<>();

        Modular(BakedModel original, int type, Alloy metal) {
            super(original);
            this.type = type;
            this.metal = metal;
        }

        /** Обёртка возвращает себя (иначе после поворота для руки / инвентаря рисовалась бы исходная модель). */
        @Override
        public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context,
                                         com.mojang.blaze3d.vertex.PoseStack pose, boolean leftHand) {
            originalModel.applyTransform(context, pose, leftHand);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            List<Layer> layers = layers(stack, type, metal);
            if (layers.isEmpty()) return originalModel.getRenderPasses(stack, fabulous);
            return List.of(cache.computeIfAbsent(layers, k -> new Composed(originalModel, k)));
        }
    }

    /** Деталь инструмента: закалённая — попиксельно в цвет своей жидкости, иначе — своей обычной моделью. */
    private static final class PartModel extends BakedModelWrapper<BakedModel> {
        private final Map<Layer, BakedModel> cache = new ConcurrentHashMap<>();

        PartModel(BakedModel original) {
            super(original);
        }

        @Override
        public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context,
                                         com.mojang.blaze3d.vertex.PoseStack pose, boolean leftHand) {
            originalModel.applyTransform(context, pose, leftHand);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            Tempering.Medium medium = tone(Tempering.of(stack));
            if (medium == null) return originalModel.getRenderPasses(stack, fabulous);
            boolean rough = ToolParts.isRough(stack);
            ResourceLocation own = itemSprite(stack);
            ResourceLocation polished = rough ? itemSprite(ToolParts.polishedView(stack)) : own;
            Layer layer = new Layer(own, medium, polished, rough, Alloy.of(stack) == Alloy.ADAMANTIUM);
            return List.of(cache.computeIfAbsent(layer, k -> new Composed(originalModel, List.of(k))));
        }

        private static ResourceLocation itemSprite(ItemStack stack) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            return ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath());
        }
    }

    /**
     * Иконка брони: закалённая — пиксели металла (маска {@code item/mask/<броня>}) в цвет жидкости, которой закалено
     * больше всего пластин (как текстура на теле, {@link TemperedArmorTextures#medium}); кожа, латунь, ткань — свои.
     */
    private static final class ArmorModel extends BakedModelWrapper<BakedModel> {
        private final Map<Layer, BakedModel> cache = new ConcurrentHashMap<>();

        ArmorModel(BakedModel original) {
            super(original);
        }

        @Override
        public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context,
                                         com.mojang.blaze3d.vertex.PoseStack pose, boolean leftHand) {
            originalModel.applyTransform(context, pose, leftHand);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            Tempering.Medium medium = tone(TemperedArmorTextures.medium(stack));
            if (medium == null) return originalModel.getRenderPasses(stack, fabulous);
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            ResourceLocation own = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath());
            ResourceLocation mask = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/mask/" + id.getPath());
            Layer layer = new Layer(own, medium, own, false, id.getPath().startsWith("adamantium"), mask);
            return List.of(cache.computeIfAbsent(layer, k -> new Composed(originalModel, List.of(k))));
        }
    }

    /** Иконка из слоёв, закалённые слои — в цвет жидкости. */
    private static final class Composed extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> extra = new ArrayList<>();

        /**
         * Закалённый слой: его пиксели перекрашиваются в цвет закалки, как металл брони
         * ({@link TemperedArmorTextures#tint}) — пиксель рисуется белым текселем с цветом в вершинах. Нешлифованный —
         * яркость сравнивается со шлифованной (цвет ложится темнее, тусклым налётом под окалиной) и ещё темнее.
         */
        Composed(BakedModel original, List<Layer> layers) {
            super(original);
            var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
            int count = layers.size();
            TextureAtlasSprite[] sprites = new TextureAtlasSprite[count];
            for (int i = 0; i < count; i++) sprites[i] = atlas.apply(layers.get(i).sprite());
            TextureAtlasSprite white = atlas.apply(ImmersiveSmithing.id("block/ghost"));
            // маски металла (нет маски — металл весь слой)
            SpriteContents[] masks = new SpriteContents[count];
            for (int i = 0; i < count; i++) {
                if (layers.get(i).mask() != null) masks[i] = atlas.apply(layers.get(i).mask()).contents();
            }
            // каждый пиксель — только от верхней детали в этом месте: нижние под ней вычитаются (не накладываются)
            int[][] owner = new int[16][16];
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    owner[x][y] = -1;
                    for (int i = count - 1; i >= 0; i--) {
                        if (solid(sprites[i].contents(), x, y)) {
                            owner[x][y] = i;
                            break;
                        }
                    }
                }
            }
            // средняя яркость видимого металла каждого закалённого слоя — к ней приводится цвет жидкости
            double[] mean = new double[count];
            for (int i = 0; i < count; i++) {
                if (layers.get(i).medium() == null) continue;
                SpriteContents m = atlas.apply(layers.get(i).meanSprite()).contents();
                double n = 0;
                for (int x = 0; x < 16; x++) {
                    for (int y = 0; y < 16; y++) {
                        if (owner[x][y] != i || !solid(m, x, y) || !metal(masks[i], x, y)) continue;
                        float s = strength(masks[i], x, y);
                        mean[i] += TemperedArmorTextures.luminance(pixel(m, x, y)) * s;
                        n += s;
                    }
                }
                mean[i] = n > 0 ? mean[i] / n : 0;
            }
            // объёмная иконка, как у обычных предметов: лицо и изнанка каждого пикселя, бока — по краю общей формы
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    int o = owner[x][y];
                    if (o < 0) continue;
                    Layer layer = layers.get(o);
                    SpriteContents own = sprites[o].contents();
                    boolean tinted = layer.medium() != null && mean[o] > 0 && metal(masks[o], x, y);
                    TextureAtlasSprite sprite = tinted ? white : sprites[o];
                    // закалённый пиксель: белый тексель, цвет — в вершинах (ABGR, как читает putBulkData)
                    int color = -1;
                    if (tinted) {
                        // броня (с маской) — тем же оттенком, что на теле; инструменты — ярче
                        float boost = layer.mask() != null ? strength(masks[o], x, y) : TEMPER_BOOST;
                        color = TemperedArmorTextures.tint(pixel(own, x, y), mean[o], layer.medium(), layer.adamantium(), boost) | 0xFF000000;
                        if (layer.rough()) color = darken(color, ROUGH_DARK);
                    }
                    float[] uv = tinted ? new float[]{7, 7, 8, 8} : texel(own, x, y);
                    java.util.Map<Direction, net.minecraft.client.renderer.block.model.BlockElementFace> faces = new java.util.EnumMap<>(Direction.class);
                    faces.put(Direction.SOUTH, face(uv));
                    faces.put(Direction.NORTH, face(tinted ? uv : new float[]{uv[2], uv[1], uv[0], uv[3]}));
                    if (x == 0 || owner[x - 1][y] < 0) faces.put(Direction.WEST, face(uv));
                    if (x == 15 || owner[x + 1][y] < 0) faces.put(Direction.EAST, face(uv));
                    if (y == 0 || owner[x][y - 1] < 0) faces.put(Direction.UP, face(uv));
                    if (y == 15 || owner[x][y + 1] < 0) faces.put(Direction.DOWN, face(uv));
                    var element = new net.minecraft.client.renderer.block.model.BlockElement(
                            new Vector3f(x, 15 - y, 7.5F), new Vector3f(x + 1, 16 - y, 8.5F), faces, null, true);
                    for (var e : faces.entrySet()) {
                        BakedQuad quad = UnbakedGeometryHelper.bakeElementFace(element, e.getValue(), sprite, e.getKey(),
                                net.minecraft.client.resources.model.BlockModelRotation.X0_Y0);
                        if (color != -1) {
                            int[] v = quad.getVertices();
                            int stride = v.length / 4;
                            for (int i = 0; i < 4; i++) v[i * stride + 3] = color; // цвет — 4-е число вершины (BLOCK)
                        }
                        extra.add(quad);
                    }
                }
            }
        }

        /** Пиксель (x, y) иконки 16×16 в текстуре любого размера. */
        private static int px(SpriteContents c, int x) {
            return x * c.width() / 16;
        }

        private static int py(SpriteContents c, int y) {
            return y * c.height() / 16;
        }

        /** Сила закалки пикселя по альфе маски (нет маски — полная). */
        private static float strength(@Nullable SpriteContents mask, int x, int y) {
            return mask == null ? 1.0F : TemperedArmorTextures.strength(pixel(mask, x, y));
        }

        /** Металл ли пиксель по маске (нет маски — весь слой металл). */
        private static boolean metal(@Nullable SpriteContents mask, int x, int y) {
            return mask == null || solid(mask, x, y);
        }

        private static boolean solid(SpriteContents c, int x, int y) {
            return !c.isTransparent(0, px(c, x), py(c, y));
        }

        private static int pixel(SpriteContents c, int x, int y) {
            return c.getOriginalImage().getPixelRGBA(px(c, x), py(c, y));
        }

        /** UV пикселя (x, y) иконки, в шестнадцатых спрайта (UV лица элемента всегда 0..16). */
        private static float[] texel(SpriteContents c, int x, int y) {
            float sx = 16.0F / c.width(), sy = 16.0F / c.height();
            int tx = px(c, x), ty = py(c, y);
            return new float[]{tx * sx, ty * sy, (tx + 1) * sx, (ty + 1) * sy};
        }

        /** Темнее цвет ABGR (альфа та же). */
        private static int darken(int abgr, float f) {
            int r = Math.round((abgr & 255) * f), g = Math.round(((abgr >> 8) & 255) * f), b = Math.round(((abgr >> 16) & 255) * f);
            return (abgr & 0xFF000000) | (b << 16) | (g << 8) | r;
        }

        private static net.minecraft.client.renderer.block.model.BlockElementFace face(float[] uv) {
            return new net.minecraft.client.renderer.block.model.BlockElementFace(null, -1, "",
                    new net.minecraft.client.renderer.block.model.BlockFaceUV(uv, 0));
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
            // иконка целиком из слоёв — обычную текстуру не рисуем
            return side == null ? extra : List.of();
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                        ModelData data, @Nullable RenderType renderType) {
            return getQuads(state, side, rand);
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return List.of(this);
        }

        @Override
        public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context,
                                         com.mojang.blaze3d.vertex.PoseStack pose, boolean leftHand) {
            originalModel.applyTransform(context, pose, leftHand);
            return this;
        }
    }
}
