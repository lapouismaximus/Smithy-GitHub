package com.immersivesmithing.client.render;

import com.immersivesmithing.client.HeatVisuals;
import com.immersivesmithing.client.ShadedModel;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Общий рендер тигля — в стоящем блоке, в горне, на литейной подставке и в клещах: модель тигля (раскаляется, как
 * кладка печи, {@link HeatVisuals#brickTint}), на дне — порошки плашмя, поверх — металл. Жидкий металл — переливающаяся текстура расплава (узор лавы)
 * своего цвета, остывая, он тускнеет по той же шкале каления, что и все горячие предметы; застывший — металл.
 * Координаты — пиксели блока (тигель X/Z 4..12, дно внутри — Y 2, верх стенок — Y 7.5, крышка — до Y 9).
 */
public final class CrucibleVisuals {
    public static final ModelResourceLocation MODEL = ModelResourceLocation.standalone(ImmersiveSmithing.id("block/crucible"));
    public static final ModelResourceLocation LID_MODEL = ModelResourceLocation.standalone(ImmersiveSmithing.id("block/crucible_lid"));
    /** Кварцевый тигель — та же модель с белыми текстурами. */
    public static final ModelResourceLocation QUARTZ_MODEL = ModelResourceLocation.standalone(ImmersiveSmithing.id("block/quartz_crucible"));
    public static final ModelResourceLocation QUARTZ_LID_MODEL = ModelResourceLocation.standalone(ImmersiveSmithing.id("block/quartz_crucible_lid"));
    /** Сырые (необожжённые) тигли из сырой глины, с крышкой: кварцевый и глиняный. */
    public static final ModelResourceLocation RAW_MODEL = ModelResourceLocation.standalone(ImmersiveSmithing.id("block/raw_quartz_crucible"));
    public static final ModelResourceLocation RAW_CLAY_MODEL = ModelResourceLocation.standalone(ImmersiveSmithing.id("block/raw_crucible"));

    /** Сырой тигель (в клещах): накал — по его собственной температуре. */
    public static void renderRaw(PoseStack pose, MultiBufferSource buffers, int light, ItemStack raw) {
        renderRaw(pose, buffers, light, raw, temperatureOf(raw));
    }

    /** Сырой тигель на обжиге (в горне, в печи): стенки раскаляются, как кладка печи. */
    public static void renderRaw(PoseStack pose, MultiBufferSource buffers, int light, ItemStack raw, float temperature) {
        model(pose, buffers, raw.is(com.immersivesmithing.registry.ModItems.RAW_QUARTZ_CRUCIBLE.get()) ? RAW_MODEL : RAW_CLAY_MODEL,
                HeatVisuals.crucibleTint(temperature), HeatVisuals.crucibleLight(light, temperature));
    }

    /** Сколько идёт волна обжига «сырой → обожжённый», тиков. */
    public static final int FIRING_WAVE_TICKS = 30;
    /** Высота раскалённой полосы на фронте волны, пиксели; верх тигля с крышкой — Y 9. */
    private static final float FIRING_BAND = 1.2F, FIRING_TOP = 9.5F;
    private static final float[] FIRING_HOT = {1.0F, 0.92F, 0.62F};

    /**
     * Сырой тигель становится обожжённым волной снизу вверх (как поковка — деталью на наковальне): ниже фронта —
     * уже обожжённый (с крышкой), выше — ещё сырой, на фронте — раскалённая добела полоса. progress 0..1.
     */
    public static void renderFiring(PoseStack pose, MultiBufferSource buffers, int light, boolean quartz, float temperature,
                                    float progress) {
        float k = Mth.clamp(progress, 0, 1);
        k = k * k * (3 - 2 * k);
        float front = Mth.lerp(k, -FIRING_BAND, FIRING_TOP + FIRING_BAND);
        org.joml.Matrix4f inv = new org.joml.Matrix4f(pose.last().pose()).invert();
        float[] tint = HeatVisuals.crucibleTint(temperature);
        int lit = HeatVisuals.crucibleLight(light, temperature);
        ItemStack raw = new ItemStack(quartz ? com.immersivesmithing.registry.ModItems.RAW_QUARTZ_CRUCIBLE.get()
                : com.immersivesmithing.registry.ModItems.RAW_CRUCIBLE.get());
        // выше фронта — сырой
        MultiBufferSource above = type -> new YClip(buffers.getBuffer(type), inv, front, Float.MAX_VALUE);
        model(above, pose, raw.is(com.immersivesmithing.registry.ModItems.RAW_QUARTZ_CRUCIBLE.get()) ? RAW_MODEL : RAW_CLAY_MODEL, tint, lit);
        // ниже полосы — обожжённый с крышкой
        MultiBufferSource below = type -> new YClip(buffers.getBuffer(type), inv, -Float.MAX_VALUE, front - FIRING_BAND);
        model(below, pose, quartz ? QUARTZ_MODEL : MODEL, tint, lit);
        model(below, pose, quartz ? QUARTZ_LID_MODEL : LID_MODEL, tint, lit);
        // полоса на фронте — обожжённый, раскалённый добела
        MultiBufferSource band = type -> new YClip(buffers.getBuffer(type), inv, front - FIRING_BAND, front);
        int full = net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
        model(band, pose, quartz ? QUARTZ_MODEL : MODEL, FIRING_HOT, full);
        model(band, pose, quartz ? QUARTZ_LID_MODEL : LID_MODEL, FIRING_HOT, full);
    }

    private static void model(MultiBufferSource buffers, PoseStack pose, ModelResourceLocation id, float[] tint, int light) {
        model(pose, buffers, id, tint, light);
    }

    /**
     * Обрезка граней модели по высоте: оставляет часть между lo и hi (пиксели сцены, до масштаба модели). Грани модели
     * тигля — прямоугольники с вертикальными и горизонтальными рёбрами: вершина за границей сдвигается вдоль своего
     * вертикального ребра до неё (с пересчётом UV), горизонтальная грань за границей выбрасывается целиком.
     */
    private static final class YClip implements VertexConsumer {
        private final VertexConsumer out;
        private final org.joml.Matrix4f inv;
        private final float lo, hi;
        private final float[][] f = new float[4][8]; // x y z u v nx ny nz
        private final int[][] n = new int[4][3];     // color overlay light
        private int count;
        private final org.joml.Vector3f tmp = new org.joml.Vector3f();

        YClip(VertexConsumer out, org.joml.Matrix4f inv, float lo, float hi) {
            this.out = out;
            this.inv = inv;
            this.lo = lo;
            this.hi = hi;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light,
                              float nx, float ny, float nz) {
            float[] a = f[count];
            a[0] = x; a[1] = y; a[2] = z; a[3] = u; a[4] = v; a[5] = nx; a[6] = ny; a[7] = nz;
            n[count][0] = color; n[count][1] = overlay; n[count][2] = light;
            if (++count == 4) flush();
        }

        // по шагам (на случай, если кто-то пишет вершину не одним вызовом)
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            f[count][0] = x; f[count][1] = y; f[count][2] = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            n[count][0] = a << 24 | r << 16 | g << 8 | b;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            f[count][3] = u; f[count][4] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            n[count][1] = u & 0xFFFF | v << 16;
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            n[count][2] = u & 0xFFFF | v << 16;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            f[count][5] = x; f[count][6] = y; f[count][7] = z;
            if (++count == 4) flush();
            return this;
        }

        private float sceneY(float[] a) {
            inv.transformPosition(a[0], a[1], a[2], tmp);
            return tmp.y;
        }

        private void flush() {
            count = 0;
            float[] ys = new float[4];
            float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                ys[i] = sceneY(f[i]);
                min = Math.min(min, ys[i]);
                max = Math.max(max, ys[i]);
            }
            if (max < lo || min > hi) return;
            if (max - min < 1e-4F) {
                emitAll(f);
                return;
            }
            if (min >= lo && max <= hi) {
                emitAll(f);
                return;
            }
            float[][] c = new float[4][];
            for (int i = 0; i < 4; i++) {
                c[i] = f[i].clone();
                float y = ys[i];
                if (y >= lo && y <= hi) continue;
                // сосед по вертикальному ребру — тот, у кого высота отличается сильнее
                int a = (i + 1) % 4, b = (i + 3) % 4;
                int j = Math.abs(ys[a] - y) > Math.abs(ys[b] - y) ? a : b;
                float target = y > hi ? hi : lo, t = (target - y) / (ys[j] - y);
                if (Float.isNaN(t) || Float.isInfinite(t)) continue;
                for (int k = 0; k < 5; k++) c[i][k] = f[i][k] + (f[j][k] - f[i][k]) * t;
            }
            emitAll(c);
        }

        private void emitAll(float[][] v) {
            for (int i = 0; i < 4; i++) {
                float[] a = v[i];
                out.addVertex(a[0], a[1], a[2], n[i][0], a[3], a[4], n[i][1], n[i][2], a[5], a[6], a[7]);
            }
        }
    }

    /** Температура тигля-предмета (по его нагреву); не греется — комнатная. */
    private static float temperatureOf(ItemStack stack) {
        var level = Minecraft.getInstance().level;
        return level == null || !stack.has(com.immersivesmithing.registry.ModDataComponents.HEAT.get()) ? Heat.AMBIENT
                : Heat.of(stack, level);
    }
    public static final ResourceLocation MOLTEN = ImmersiveSmithing.id("block/molten_mithril");
    public static final float IN0 = 5.0F, IN1 = 11.0F, FLOOR = 2.0F, TOP = 7.5F, OUT0 = 4.0F, OUT1 = 12.0F;
    /** Носик посередине переднего края (−Z): жёлоб X 7..9 с дном на Y 6.5, кончик — Z 2.5. */
    public static final float SPOUT_Y = 6.5F, SPOUT_Z = 2.5F;
    /** Высота металла на слиток, пиксели. */
    public static final float PER_INGOT = 2.0F;

    private CrucibleVisuals() {}

    /** Тигель с крышкой. */
    public static void render(PoseStack pose, MultiBufferSource buffers, int light, Crucible.Data data, float temperature,
                              boolean quartz) {
        render(pose, buffers, light, data, temperature, quartz, true);
    }

    /** Тигель в пикселях блока: pose уже масштабирован в пиксели (1/16), начало — угол блока. */
    public static void render(PoseStack pose, MultiBufferSource buffers, int light, Crucible.Data data, float temperature,
                              boolean quartz, boolean withLid) {
        render(pose, buffers, light, data, temperature, quartz, withLid, true);
    }

    /** withMetal = false — без металла (на подставке его рисуют отдельно — поверхностью, горизонтальной при наклоне). */
    public static void render(PoseStack pose, MultiBufferSource buffers, int light, Crucible.Data data, float temperature,
                              boolean quartz, boolean withLid, boolean withMetal) {
        render(pose, buffers, light, data, temperature, temperature, quartz, withLid, withMetal);
    }

    /** wallTemperature — жар стенок и крышки (после заливки расплава они прогреваются не сразу). */
    public static void render(PoseStack pose, MultiBufferSource buffers, int light, Crucible.Data data, float temperature,
                              float wallTemperature, boolean quartz, boolean withLid, boolean withMetal) {
        Minecraft mc = Minecraft.getInstance();
        // стенки и крышка раскаляются, как кладка печи: тёмно-красные, к 1000 °C — ярко-красные с оранжевым
        model(pose, buffers, quartz ? QUARTZ_MODEL : MODEL, HeatVisuals.crucibleTint(wallTemperature), HeatVisuals.crucibleLight(light, wallTemperature));
        if (withLid) renderLid(pose, buffers, light, quartz, wallTemperature);

        // порошки на дне
        float[][] spots = {{6.6F, 6.6F}, {9.4F, 9.4F}, {9.4F, 6.6F}, {6.6F, 9.4F}};
        int spot = 0;
        for (ItemStack s : data.powders()) {
            for (int i = 0; i < s.getCount() && spot < spots.length; i++, spot++) {
                pose.pushPose();
                pose.translate(spots[spot][0], FLOOR + 0.05F + spot * 0.02F, spots[spot][1]);
                pose.mulPose(Axis.YP.rotationDegrees(spot * 67.0F));
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                pose.scale(3.4F, 3.4F, 3.4F);
                mc.getItemRenderer().renderStatic(s, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                        pose, buffers, mc.level, 0);
                pose.popPose();
            }
        }
        // металл
        if (withMetal && data.metal() > 0) {
            float top = FLOOR + data.metal() * PER_INGOT / Crucible.HALVES;
            boolean liquid = Crucible.isLiquid(data, temperature);
            box(pose, metalBuffer(buffers), liquid ? sprite(MOLTEN) : sprite(data.alloy().metalTexture()), IN0, FLOOR, IN0, IN1, top, IN1,
                    liquid ? moltenTint(data.alloy(), temperature) : HeatVisuals.tint(Heat.visual(data.alloy().ingot(), temperature)),
                    liquid ? moltenLight(light, temperature) : HeatVisuals.light(light, Heat.visual(data.alloy().ingot(), temperature)));
            if (liquid) bubbles(pose, metalBuffer(buffers), IN0, IN0, IN1, IN1, top, withLid ? TOP - 0.1F : TOP + 2,
                    moltenTint(data.alloy(), temperature), moltenLight(light, temperature), data.metal());
        }
    }

    /** Сколько пузырьков одновременно может быть на расплаве и как долго живёт каждый, секунды. */
    private static final int BUBBLES = 5;
    private static final float BUBBLE_PERIOD = 1.3F;

    /**
     * Пузырьки на расплаве — как у магмы под водой, но цвета металла (ярче поверхности): всплывают куполом, растут и
     * лопаются брызгами. Прямоугольник поверхности x0..x1, z0..z1 на высоте y (пиксели), выше ceiling не поднимаются.
     */
    public static void bubbles(PoseStack pose, VertexConsumer vc, float x0, float z0, float x1, float z1, float y,
                               float ceiling, float[] tint, int light, long seed) {
        TextureAtlasSprite sp = sprite(MOLTEN);
        float[] c = {Math.min(1, tint[0] * 1.2F + 0.08F), Math.min(1, tint[1] * 1.2F + 0.08F), Math.min(1, tint[2] * 1.2F + 0.08F)};
        float time = (net.minecraft.Util.getMillis() % 3_600_000L) / 1000.0F;
        for (int i = 0; i < BUBBLES; i++) {
            float shifted = time + i * BUBBLE_PERIOD / BUBBLES;
            long cycle = (long) Math.floor(shifted / BUBBLE_PERIOD);
            float ph = (shifted % BUBBLE_PERIOD) / BUBBLE_PERIOD;
            java.util.Random r = new java.util.Random(seed * 341_873L + cycle * 7919L + i * 131L);
            if (r.nextFloat() < 0.15F) continue; // иногда пауза
            float bx = x0 + 1.0F + r.nextFloat() * (x1 - x0 - 2.0F), bz = z0 + 1.0F + r.nextFloat() * (z1 - z0 - 2.0F);
            int tu = r.nextInt(16), tv = r.nextInt(16);
            if (ph < 0.75F) {
                // всплывает и растёт куполом
                float g = ph / 0.75F;
                float half = 0.25F + 0.35F * g;
                float h = Math.min(y + half * (0.6F + 0.8F * g), ceiling);
                if (h > y) boxUv(pose, vc, sp, bx - half, y - 0.05F, bz - half, bx + half, h, bz + half, c, light, tu, tv);
            } else if (ph < 0.95F) {
                // лопнул: четыре капли разлетаются и падают
                float a = (ph - 0.75F) / 0.2F;
                for (int k = 0; k < 4; k++) {
                    double ang = Math.PI / 2 * k + r.nextFloat() * 0.8;
                    float d = 1.3F * a;
                    float dy = y + 0.9F * a - 1.4F * a * a + 0.1F;
                    if (dy < y || dy + 0.25F > ceiling) continue;
                    float dx = bx + (float) Math.cos(ang) * d, dz = bz + (float) Math.sin(ang) * d;
                    if (dx < x0 || dx > x1 || dz < z0 || dz > z1) continue;
                    boxUv(pose, vc, sp, dx - 0.125F, dy, dz - 0.125F, dx + 0.125F, dy + 0.25F, dz + 0.125F, c, light, tu, tv);
                }
            }
        }
    }

    /** Одна крышка (её модель — X/Z 3.75..12.25, Y 7.5..9). */
    public static void renderLid(PoseStack pose, MultiBufferSource buffers, int light, boolean quartz) {
        renderLid(pose, buffers, light, quartz, Heat.AMBIENT);
    }

    /** Крышка, раскалённая вместе с тиглем. */
    public static void renderLid(PoseStack pose, MultiBufferSource buffers, int light, boolean quartz, float temperature) {
        model(pose, buffers, quartz ? QUARTZ_LID_MODEL : LID_MODEL, HeatVisuals.crucibleTint(temperature),
                HeatVisuals.crucibleLight(light, temperature));
    }

    private static final float[] WHITE = {1, 1, 1};

    private static final net.minecraft.core.Direction[] DIRECTIONS = {net.minecraft.core.Direction.DOWN, net.minecraft.core.Direction.UP,
            net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST,
            net.minecraft.core.Direction.EAST, null};

    /** Рисуется стоящий в мире тигель ({@link CrucibleRenderer}): модель — с ванильным затенением граней. */
    static boolean worldShade;

    private static void model(PoseStack pose, MultiBufferSource buffers, ModelResourceLocation id, float[] tint, int light) {
        Minecraft mc = Minecraft.getInstance();
        pose.pushPose();
        pose.scale(16, 16, 16);
        // ModelBlockRenderer#renderModel красит только грани с tintindex — у модели тигля их нет, и цвет нагрева
        // терялся; грани кладутся сами, цвет — на все
        var model = mc.getModelManager().getModel(id);
        if (worldShade) {
            // стоящий в мире тигель — затенение граней, как у блоков вокруг
            ShadedModel.render(pose.last(), buffers, model, tint[0], tint[1], tint[2], light);
            pose.popPose();
            return;
        }
        var vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        var random = net.minecraft.util.RandomSource.create();
        for (net.minecraft.core.Direction d : DIRECTIONS) {
            random.setSeed(42L);
            for (var quad : model.getQuads(null, d, random, ModelData.EMPTY, RenderType.cutout())) {
                vc.putBulkData(pose.last(), quad, tint[0], tint[1], tint[2], 1.0F, light, OverlayTexture.NO_OVERLAY);
            }
        }
        pose.popPose();
    }

    public static TextureAtlasSprite sprite(ResourceLocation id) {
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(id);
    }

    /**
     * Цвет расплава: горячий — сияет своим бледно-голубым, остывая к застыванию — переходит в обычный цвет каления
     * (как у всех остывающих предметов).
     */
    public static float[] moltenTint(com.immersivesmithing.smithing.Alloy alloy, float temperature) {
        float[] heat = HeatVisuals.tint(temperature);
        float[] glow = alloy.glow;
        // от застывания до плавления (+100) сияние своего цвета нарастает
        float k = Mth.clamp((temperature - alloy.solidBelow) / (alloy.meltTemp + 100 - alloy.solidBelow), 0, 1);
        float m = 0.35F + 0.5F * k;
        return new float[]{Mth.lerp(m, heat[0], glow[0]), Mth.lerp(m, heat[1], glow[1]), Mth.lerp(m, heat[2], glow[2])};
    }

    /** Расплав светится сам — как раскалённый металл не ниже жёлтого каления. */
    public static int moltenLight(int light, float temperature) {
        return HeatVisuals.light(light, Math.max(temperature, 1250.0F));
    }

    /** Буфер для брусков металла: атлас блоков, без отсечения граней (порядок обхода не важен). */
    public static VertexConsumer metalBuffer(MultiBufferSource buffers) {
        return buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
    }

    /** Брусок металла с текстурой sp, окрашенный tint (по текселю на пиксель). */
    public static void box(PoseStack pose, VertexConsumer vc, TextureAtlasSprite sp, float x0, float y0, float z0,
                           float x1, float y1, float z1, float[] tint, int light) {
        boxUv(pose, vc, sp, x0, y0, z0, x1, y1, z1, tint, light, -1, -1);
    }

    /**
     * То же; если tu ≥ 0 — все грани одним текселем (tu, tv) спрайта (пиксель иконки слитка в форме).
     */
    public static void boxUv(PoseStack pose, VertexConsumer vc, TextureAtlasSprite sp, float x0, float y0, float z0,
                             float x1, float y1, float z1, float[] tint, int light, int tu, int tv) {
        PoseStack.Pose p = pose.last();
        float r = tint[0], g = tint[1], b = tint[2];
        float ua, ub, va, vb, sa, sb;
        if (tu >= 0) {
            ua = sp.getU((tu + 0.2F) / 16.0F);
            ub = sp.getU((tu + 0.8F) / 16.0F);
            va = sp.getV((tv + 0.2F) / 16.0F);
            vb = sp.getV((tv + 0.8F) / 16.0F);
            sa = va;
            sb = vb;
        } else {
            ua = sp.getU(frac(x0) / 16.0F);
            ub = sp.getU(Math.min(16, frac(x0) + (x1 - x0)) / 16.0F);
            va = sp.getV(frac(z0) / 16.0F);
            vb = sp.getV(Math.min(16, frac(z0) + (z1 - z0)) / 16.0F);
            sa = sp.getV(0);
            sb = sp.getV(Math.min(16, y1 - y0) / 16.0F);
        }
        // UV привязаны к координатам (U — X, V — Z, по текселю на пиксель) без зеркаления: соседние бруски
        // продолжают узор друг друга (раньше в клетках по полпикселя узор отражался и крошился на пятна 0,5 × 0,5)
        // верх и низ: a = (x0, z0) → (ua, va)
        quad(vc, p, r, g, b, light, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, ua, vb, ub, va);
        quad(vc, p, r, g, b, light, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, ua, va, ub, vb);
        // бока: по горизонтали — та же ось, что у верха; по вертикали — сверху вниз
        quad(vc, p, r, g, b, light, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, ua, sa, ub, sb);
        quad(vc, p, r, g, b, light, 0, 0, 1, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, ub, sa, ua, sb);
        quad(vc, p, r, g, b, light, -1, 0, 0, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, vb, sa, va, sb);
        quad(vc, p, r, g, b, light, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, va, sa, vb, sb);
    }

    /** Только верхняя грань — поверхность металла (без боков: они совпали бы со стенками песка и мерцали). */
    public static void top(PoseStack pose, VertexConsumer vc, TextureAtlasSprite sp, float x0, float z0, float x1, float z1,
                           float y, float[] tint, int light, int tu, int tv) {
        float ua, ub, va, vb;
        if (tu >= 0) {
            ua = sp.getU((tu + 0.2F) / 16.0F);
            ub = sp.getU((tu + 0.8F) / 16.0F);
            va = sp.getV((tv + 0.2F) / 16.0F);
            vb = sp.getV((tv + 0.8F) / 16.0F);
        } else {
            ua = sp.getU(frac(x0) / 16.0F);
            ub = sp.getU(Math.min(16, frac(x0) + (x1 - x0)) / 16.0F);
            va = sp.getV(frac(z0) / 16.0F);
            vb = sp.getV(Math.min(16, frac(z0) + (z1 - z0)) / 16.0F);
        }
        quad(vc, pose.last(), tint[0], tint[1], tint[2], light, 0, 1, 0, x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0,
                ua, vb, ub, va);
    }

    /** Вершина с готовыми UV (для струи). */
    public static void vertex(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float[] tint, float u, float v,
                              int light, float nx, float ny, float nz) {
        vert(vc, p, x, y, z, tint[0], tint[1], tint[2], u, v, light, nx, ny, nz);
    }

    private static float frac(float v) {
        float f = v % 16;
        return f < 0 ? f + 16 : f;
    }

    /** Четырёхугольник a-b-c-d: a — (u0, v1), b — (u0, v0), c — (u1, v0), d — (u1, v1). UV уже в атласе. */
    private static void quad(VertexConsumer vc, PoseStack.Pose p, float r, float g, float b, int light,
                             float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float u0, float v0, float u1, float v1) {
        vert(vc, p, ax, ay, az, r, g, b, u0, v1, light, nx, ny, nz);
        vert(vc, p, bx, by, bz, r, g, b, u0, v0, light, nx, ny, nz);
        vert(vc, p, cx, cy, cz, r, g, b, u1, v0, light, nx, ny, nz);
        vert(vc, p, dx, dy, dz, r, g, b, u1, v1, light, nx, ny, nz);
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float r, float g, float b,
                             float u, float v, int light, float nx, float ny, float nz) {
        vc.addVertex(p, x, y, z).setColor(r, g, b, 1.0F).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, nx, ny, nz);
    }
}
