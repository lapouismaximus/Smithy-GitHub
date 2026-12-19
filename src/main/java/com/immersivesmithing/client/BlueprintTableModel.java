package com.immersivesmithing.client;

import com.immersivesmithing.client.render.AssemblyTableRenderer;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.AssemblyTableBlock;
import com.immersivesmithing.client.scene.AssemblyScene;
import com.immersivesmithing.smithing.AnvilGeometry;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Чертежи и декорации верстака сборки — часть модели самого стола (грани в сетке чанка, как столешница): у них то же
 * освещение и затенение, что у блоков. Два чертежа лежат наискось на одном уровне (из нижнего вырезано то, что
 * накрывает верхний); всё, что
 * за передним краем столешницы (Z &lt; 0), отогнуто на 90° и висит отвесно перед передней гранью. Декорации (подсвечник,
 * линейка, циркуль, свитки) — их собственные модели, перенесённые на столешницу.
 */
public final class BlueprintTableModel extends BakedModelWrapper<BakedModel> {
    /** Лист на столе: текстура, середина {x, z} (пиксели основной половины; +X — слева от игрока) и поворот вокруг вертикали. */
    private record Sheet(Material texture, float x, float z, float turn) {}

    /** Слева — меч (снизу), справа — кирка (сверху; заходит на боковую половину). */
    private static final Sheet[] SHEETS = {
            new Sheet(new Material(InventoryMenu.BLOCK_ATLAS, ImmersiveSmithing.id("block/assembly_blueprint_left")), 8.0F, 4.0F, -18.0F),
            new Sheet(new Material(InventoryMenu.BLOCK_ATLAS, ImmersiveSmithing.id("block/assembly_blueprint")), -7.0F, 3.5F, 25.0F)};
    /** Лист в текстуре: s 4..16, t 2..16 (остальное прозрачно). */
    private static final float S0 = 4, S1 = 16, T0 = 2, T1 = 16;
    /** Насколько лист над столешницей и перед передней гранью (чтобы не мерцал), пиксели. */
    private static final float GAP = 0.02F;

    /** Декорация на столе: середина её блока — в точке (x, z) столешницы, масштаб и разворот вокруг вертикали. */
    private record Decor(ModelResourceLocation model, float x, float z, float scale, float spin) {}

    /**
     * Середина свободна под детали; детали на декорации не ложатся (AssemblyTableBlockEntity.DECOR_AREAS). Все предметы —
     * целиком на столешнице (x −16..16, z 0..16) и не заходят друг на друга (проверено по их моделям).
     */
    private static final Decor[] DECOR = {
            // кованый подсвечник со свечами — справа сзади
            new Decor(AssemblyTableRenderer.CANDELABRA, -12.0F, 12.0F, 0.7F, 0),
            // деревянные линейка и циркуль с латунью — у заднего края
            new Decor(AssemblyTableRenderer.RULER, 4.0F, 13.8F, 0.55F, 4),
            new Decor(AssemblyTableRenderer.COMPASS, -4.5F, 13.8F, 0.45F, 90),
            // чернильница с пером — в заднем левом углу, за свитками
            new Decor(AssemblyTableRenderer.INKWELL, 13.6F, 14.0F, 0.5F, 30),
            // свитки вразброс — слева сзади
            new Decor(AssemblyTableRenderer.SCROLLS, 10.8F, 10.0F, 0.55F, -20)};

    private final List<BakedQuad> extra;
    /** Боковая половина пустая: её рисует главная. */
    private final boolean hidden;

    private BlueprintTableModel(BakedModel original, List<BakedQuad> extra, boolean hidden) {
        super(original);
        this.extra = extra;
        this.hidden = hidden;
    }

    /**
     * Обернуть все варианты стола (blockstate: facing, part). Весь стол — обе половины с чертежами и декорациями —
     * рисует главная половина, боковая пустая: свет и затенение у стола одни на весь, без границы посередине.
     */
    public static void wrap(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        Map<String, ModelResourceLocation> ids = new HashMap<>();
        for (ModelResourceLocation id : models.keySet()) {
            if (!id.id().getNamespace().equals(ImmersiveSmithing.MODID) || !id.id().getPath().equals("assembly_table")) continue;
            String v = id.variant();
            if (v.contains("facing=") && v.contains("part=")) ids.put(value(v, "facing") + "|" + value(v, "part"), id);
        }
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            ModelResourceLocation mainId = ids.get(facing.getName() + "|main"), sideId = ids.get(facing.getName() + "|side");
            if (mainId == null || sideId == null) continue;
            BakedModel main = models.get(mainId), side = models.get(sideId);
            List<BakedQuad> all = new ArrayList<>(halfExtras(event, models, facing, false));
            // боковая половина (её модель и её часть чертежей/декораций) — сдвинута туда, где стоит боковой блок
            List<BakedQuad> sideQuads = new ArrayList<>(allQuads(side));
            sideQuads.addAll(halfExtras(event, models, facing, true));
            Direction to = AssemblyTableBlock.sideDir(facing);
            for (BakedQuad q : sideQuads) all.add(shifted(q, to.getStepX(), to.getStepZ()));
            models.put(mainId, new BlueprintTableModel(main, List.copyOf(all), false));
            models.put(sideId, new BlueprintTableModel(side, List.of(), true));
            // иконка предмета — тот же стол, что в мире (обе половины с чертежами и декорациями), повёрнутый на север
            if (facing == Direction.NORTH) {
                ModelResourceLocation itemId = ModelResourceLocation.inventory(ImmersiveSmithing.id("assembly_table"));
                BakedModel item = models.get(itemId);
                if (item != null) {
                    List<BakedQuad> quads = new ArrayList<>(allQuads(main));
                    quads.addAll(all);
                    // стол — от −1 до 1 блока по X; середину — в середину «блока» предмета (как у прежней иконки)
                    List<BakedQuad> centered = new ArrayList<>(quads.size());
                    for (BakedQuad q : quads) centered.add(shiftedHalf(q));
                    models.put(itemId, new TableItem(item, List.copyOf(centered)));
                }
            }
        }
    }

    /** Грань, сдвинутая на полблока по +X. */
    private static BakedQuad shiftedHalf(BakedQuad quad) {
        int[] data = quad.getVertices().clone();
        int stride = data.length / 4;
        for (int i = 0; i < 4; i++) data[i * stride] = Float.floatToRawIntBits(Float.intBitsToFloat(data[i * stride]) + 0.5F);
        return new BakedQuad(data, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(),
                quad.hasAmbientOcclusion());
    }

    /** Модель предмета: грани стола из мира, повороты в руке и в инвентаре — от прежней модели предмета. */
    private static final class TableItem extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> quads;

        TableItem(BakedModel original, List<BakedQuad> quads) {
            super(original);
            this.quads = quads;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                        ModelData data, @Nullable RenderType renderType) {
            return side == null ? quads : List.of();
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
            return side == null ? quads : List.of();
        }

        @Override
        public boolean useAmbientOcclusion() {
            return false;
        }

        /** Прозрачные края чертежей и фитили — вырезом. */
        @Override
        public List<RenderType> getRenderTypes(net.minecraft.world.item.ItemStack stack, boolean fabulous) {
            return List.of(net.minecraft.client.renderer.Sheets.cutoutBlockSheet());
        }
    }

    /** Чертежи и декорации одной половины, в координатах её блока. */
    private static List<BakedQuad> halfExtras(ModelEvent.ModifyBakingResult event, Map<ModelResourceLocation, BakedModel> models,
                                              Direction facing, boolean side) {
        List<BakedQuad> extra = new ArrayList<>();
        for (int i = 0; i < SHEETS.length; i++) {
            extra.addAll(sheetQuads(SHEETS, i, event.getTextureGetter().apply(SHEETS[i].texture()), facing, side));
        }
        for (Decor d : DECOR) {
            // предмет целиком — в той половине, где его середина (боковая — x ≤ 0)
            if ((d.x() < 0) != side) continue;
            BakedModel m = models.get(d.model());
            if (m != null) decorQuads(extra, m, d, facing, side ? 16 : 0);
        }
        return extra;
    }

    /** Все грани модели (и отсекаемые по сторонам — у соседа главной половины они отсекались бы не тем блоком). */
    private static List<BakedQuad> allQuads(BakedModel model) {
        RandomSource rand = RandomSource.create(42L);
        List<BakedQuad> out = new ArrayList<>(model.getQuads(null, null, rand, ModelData.EMPTY, null));
        for (Direction dir : Direction.values()) out.addAll(model.getQuads(null, dir, rand, ModelData.EMPTY, null));
        return out;
    }

    /** Грань, сдвинутая на (dx, 0, dz) блоков. */
    private static BakedQuad shifted(BakedQuad quad, int dx, int dz) {
        int[] data = quad.getVertices().clone();
        int stride = data.length / 4;
        for (int i = 0; i < 4; i++) {
            int o = i * stride;
            data[o] = Float.floatToRawIntBits(Float.intBitsToFloat(data[o]) + dx);
            data[o + 2] = Float.floatToRawIntBits(Float.intBitsToFloat(data[o + 2]) + dz);
        }
        return new BakedQuad(data, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(),
                quad.hasAmbientOcclusion());
    }

    private static String value(String variant, String key) {
        for (String kv : variant.split(",")) {
            if (kv.startsWith(key + "=")) return kv.substring(key.length() + 1);
        }
        return "";
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData data, @Nullable RenderType renderType) {
        if (hidden) return List.of();
        List<BakedQuad> base = super.getQuads(state, side, rand, data, renderType);
        if (side != null || extra.isEmpty()) return base;
        List<BakedQuad> out = new ArrayList<>(base.size() + extra.size());
        out.addAll(base);
        out.addAll(extra);
        return out;
    }

    /** Без мягкого затенения по углам: оно считается от одного блока и за его пределами даёт пятна. */
    @Override
    public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType renderType) {
        return TriState.FALSE;
    }

    /** Прозрачные края чертежей и фитили — вырезом. */
    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        return ChunkRenderTypeSet.of(RenderType.cutout());
    }

    // ---------- чертежи ----------

    /**
     * Грани листа index для половины стола: лежащая часть и отогнутая, повёрнутые, как блок (blockstate y). Листы
     * лежат в одной плоскости: из нижнего вырезано всё, что накрывают листы выше (без перекрытия — без мерцания).
     */
    private static List<BakedQuad> sheetQuads(Sheet[] sheets, int index, TextureAtlasSprite sp, Direction facing, boolean side) {
        List<List<float[]>> pieces = List.of(outline(sheets[index]));
        for (int k = index + 1; k < sheets.length; k++) pieces = subtract(pieces, outline(sheets[k]));
        List<BakedQuad> out = new ArrayList<>();
        for (List<float[]> poly : pieces) {
            // основная половина — x ≥ 0, боковая — x ≤ 0 (она слева, на −X основной)
            poly = clip(poly, 1, 0, 0, !side);
            // за боковым краем стола (x < −16) — отогнуто вниз по боковой грани, как за передним
            List<float[]> inside = clip(poly, 1, 0, EDGE, true), over = clip(poly, 1, 0, EDGE, false);
            emit(out, sp, facing, clip(inside, 0, 1, 0, true), LYING, side ? 16 : 0);
            emit(out, sp, facing, clip(inside, 0, 1, 0, false), FRONT, side ? 16 : 0);
            emit(out, sp, facing, clip(over, 0, 1, 0, true), SIDE, side ? 16 : 0);
        }
        return List.copyOf(out);
    }

    /** Контур листа {s, t, x, z}; обход — s вправо на экране, затем t к игроку. */
    private static List<float[]> outline(Sheet sheet) {
        List<float[]> poly = new ArrayList<>();
        for (float[] c : new float[][]{{S0, T0}, {S1, T0}, {S1, T1}, {S0, T1}}) poly.add(paperPoint(sheet, c[0], c[1]));
        return poly;
    }

    /** Точка листа (s — вправо на экране, t — к игроку, пиксели текстуры) → {s, t, x, z}. */
    private static float[] paperPoint(Sheet sheet, float s, float t) {
        double turn = Math.toRadians(sheet.turn());
        float dx = -(s - 8), dz = -(t - 8); // вправо на экране — −X стола, к игроку — −Z
        float x = sheet.x() + (float) (dx * Math.cos(turn) - dz * Math.sin(turn));
        float z = sheet.z() + (float) (dx * Math.sin(turn) + dz * Math.cos(turn));
        return new float[]{s, t, x, z};
    }

    /** Выпуклые куски pieces минус выпуклый cover: для каждого ребра cover — то, что снаружи него и внутри предыдущих. */
    private static List<List<float[]>> subtract(List<List<float[]>> pieces, List<float[]> cover) {
        float cx = 0, cz = 0;
        for (float[] p : cover) { cx += p[2] / cover.size(); cz += p[3] / cover.size(); }
        List<List<float[]>> out = new ArrayList<>();
        for (List<float[]> piece : pieces) {
            List<float[]> rest = piece;
            for (int i = 0; i < cover.size() && rest.size() >= 3; i++) {
                float[] a = cover.get(i), b = cover.get((i + 1) % cover.size());
                // прямая ребра: nx·x + nz·z + c = 0, положительная сторона — внутрь cover
                float nx = -(b[3] - a[3]), nz = b[2] - a[2], c = -(nx * a[2] + nz * a[3]);
                if (nx * cx + nz * cz + c < 0) { nx = -nx; nz = -nz; c = -c; }
                List<float[]> outside = clip(rest, -nx, -nz, -c, true);
                if (outside.size() >= 3) out.add(outside);
                rest = clip(rest, nx, nz, c, true);
            }
        }
        return out;
    }

    /** Часть многоугольника, где a·x + b·z + c ≥ 0 (keep) или ≤ 0 (!keep). */
    private static List<float[]> clip(List<float[]> poly, float a, float b, float c, boolean keep) {
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < poly.size(); i++) {
            float[] p = poly.get(i), q = poly.get((i + 1) % poly.size());
            float fp = a * p[2] + b * p[3] + c, fq = a * q[2] + b * q[3] + c;
            if (!keep) { fp = -fp; fq = -fq; }
            boolean ip = fp >= 0, iq = fq >= 0;
            if (ip) out.add(p);
            if (ip != iq) {
                float k = fp / (fp - fq);
                float[] m = new float[4];
                for (int j = 0; j < 4; j++) m[j] = p[j] + (q[j] - p[j]) * k;
                out.add(m);
            }
        }
        return out;
    }

    /** Боковой край стола (x основной половины); листы за ним отгибаются вниз. */
    private static final float EDGE = 16;
    /** Часть листа: лежит на столешнице, висит перед передней гранью, висит у боковой грани. */
    private static final int LYING = 0, FRONT = 1, SIDE = 2;

    /** Многоугольник веером (треугольники — четырёхугольники с повторённой вершиной); висящие части — отвесно вниз. */
    private static void emit(List<BakedQuad> out, TextureAtlasSprite sp, Direction facing, List<float[]> poly,
                             int part, float shiftX) {
        if (poly.size() < 3) return;
        float top = AssemblyScene.TOP + GAP;
        float[][] v = new float[poly.size()][];
        for (int i = 0; i < poly.size(); i++) {
            float[] q = poly.get(i);
            float x = q[2] + shiftX, u = sp.getU(q[0] / 16), w = sp.getV(q[1] / 16);
            // отгиб — поворот вокруг ребра стола: обход вершин (и лицевая сторона) сохраняется
            v[i] = switch (part) {
                case FRONT -> new float[]{x, top + q[3], -GAP, u, w};
                case SIDE -> new float[]{-EDGE - GAP + shiftX, top + (q[2] + EDGE), q[3], u, w};
                default -> new float[]{x, top, q[3], u, w};
            };
        }
        Vector3f normal = rotate(facing, part == FRONT ? new Vector3f(0, 0, -1)
                : part == SIDE ? new Vector3f(-1, 0, 0) : new Vector3f(0, 1, 0), false);
        Direction dir = Direction.getNearest(normal.x, normal.y, normal.z);
        for (int i = 1; i + 1 < v.length; i++) {
            QuadBakingVertexConsumer baker = new QuadBakingVertexConsumer();
            baker.setSprite(sp);
            baker.setDirection(dir);
            baker.setShade(true);
            baker.setHasAmbientOcclusion(true);
            baker.setTintIndex(-1);
            // порядок вершин — против часовой, если смотреть на лицевую сторону (обход многоугольника — по часовой)
            float[][] tri = {v[0], v[i + 1], v[i], v[i]};
            for (float[] q : tri) {
                Vector3f p = rotate(facing, new Vector3f(q[0] / 16, q[1] / 16, q[2] / 16), true);
                baker.addVertex(p.x, p.y, p.z).setColor(255, 255, 255, 255).setUv(q[3], q[4]).setUv2(0, 0)
                        .setNormal(normal.x, normal.y, normal.z);
            }
            out.add(baker.bakeQuad());
        }
    }

    // ---------- декорации ----------

    /** Грани модели декорации, перенесённые на столешницу и повёрнутые, как блок; затенение — как у блоков. */
    private static void decorQuads(List<BakedQuad> out, BakedModel model, Decor d, Direction facing, float shiftX) {
        RandomSource rand = RandomSource.create(42L);
        List<BakedQuad> src = new ArrayList<>(model.getQuads(null, null, rand, ModelData.EMPTY, null));
        for (Direction dir : Direction.values()) src.addAll(model.getQuads(null, dir, rand, ModelData.EMPTY, null));
        float spin = (float) Math.toRadians(d.spin()), cos = (float) Math.cos(spin), sin = (float) Math.sin(spin);
        float k = 16 * d.scale();
        for (BakedQuad quad : src) {
            int[] data = quad.getVertices().clone();
            int stride = data.length / 4;
            Vector3f normal = null;
            for (int i = 0; i < 4; i++) {
                int o = i * stride;
                float mx = (Float.intBitsToFloat(data[o]) - 0.5F) * k, my = Float.intBitsToFloat(data[o + 1]) * k,
                        mz = (Float.intBitsToFloat(data[o + 2]) - 0.5F) * k;
                // разворот вокруг вертикали (как Axis.YP.rotation), затем — точка столешницы в пикселях
                float x = d.x() + mx * cos + mz * sin + shiftX, y = AssemblyScene.TOP + my, z = d.z() - mx * sin + mz * cos;
                Vector3f p = rotate(facing, new Vector3f(x / 16, y / 16, z / 16), true);
                data[o] = Float.floatToRawIntBits(p.x);
                data[o + 1] = Float.floatToRawIntBits(p.y);
                data[o + 2] = Float.floatToRawIntBits(p.z);
                // нормаль (упакована байтами в последнем слове вершины)
                int packed = data[o + 7];
                Vector3f n = new Vector3f((byte) packed / 127.0F, (byte) (packed >> 8) / 127.0F, (byte) (packed >> 16) / 127.0F);
                if (n.lengthSquared() < 1.0E-4F) n.set(quad.getDirection().getStepX(), quad.getDirection().getStepY(), quad.getDirection().getStepZ());
                n.set(n.x * cos + n.z * sin, n.y, -n.x * sin + n.z * cos);
                rotate(facing, n, false);
                data[o + 7] = (packed & 0xFF000000) | ((byte) Math.round(n.z * 127) & 0xFF) << 16
                        | ((byte) Math.round(n.y * 127) & 0xFF) << 8 | ((byte) Math.round(n.x * 127) & 0xFF);
                if (normal == null) normal = n;
            }
            Direction dir = normal == null ? quad.getDirection() : Direction.getNearest(normal.x, normal.y, normal.z);
            out.add(new BakedQuad(data, quad.getTintIndex(), dir, quad.getSprite(), quad.isShade(), true));
        }
    }

    /** Локальная система стола → блок (как поворот blockstate): вокруг середины блока, если point. */
    private static Vector3f rotate(Direction facing, Vector3f v, boolean point) {
        float rad = (float) Math.toRadians(AnvilGeometry.renderRotationDegrees(facing));
        if (point) v.sub(0.5F, 0, 0.5F);
        new org.joml.Quaternionf().rotateY(rad).transform(v);
        if (point) v.add(0.5F, 0, 0.5F);
        return v;
    }
}
