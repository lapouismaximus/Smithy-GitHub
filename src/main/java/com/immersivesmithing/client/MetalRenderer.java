package com.immersivesmithing.client;

import com.immersivesmithing.client.render.SmithingAnvilRenderer;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Metal;
import com.immersivesmithing.smithing.MetalShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * Отрисовка однослойного металла ({@link Metal}) в координатах наковальни (доли блока, FACING = NORTH) — одним
 * сплошным листом: из положений пикселей получаются занятые клетки ({@link MetalShape}: щели затянуты,
 * обтрёпанных концов нет), лист рисуется без внутренних граней. Клетки, где металл появляется или уходит,
 * плавно проявляются и тают ({@link Fader}) — форма меняется плавно. Цвет — металл заготовки; текстура детали
 * появляется только у готовой остывшей детали.
 */
public final class MetalRenderer {
    private static final float V = (float) AnvilGeometry.VOXEL;
    private static final float SURFACE = (float) AnvilGeometry.SURFACE_Y;
    private static final float ORIGIN = (float) AnvilGeometry.ORIGIN;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Плавное проявление и таяние клеток листа (хранит наковальня; без него клетки рисуются сразу). */
    public interface Fader {
        /** Непрозрачность каждой клетки сейчас (0..1) по занятым клеткам этого кадра. */
        float[] alphas(int[] occ);

        /** Последний цвет (тексель) клетки — для тающих клеток, где металла уже нет. */
        int[] lastSrc();

        /**
         * Откуда клетка растёт / куда втягивается: индекс в {@link #DIRS} — сторона соседа-родителя, −1 — клетка
         * просто проявляется (прозрачностью). Null — все проявляются.
         */
        @Nullable
        default int[] dirs() {
            return null;
        }
    }

    private MetalRenderer() {}

    /**
     * Тип для непрозрачных пикселей металла. Не «листовой» {@code Sheets.solidBlockSheet()}: тот рисуется в конце
     * кадра, уже после свечения ({@code lightning} — общий буфер, сбрасывается раньше), и закрывал его на гранях —
     * оставалась одна светящаяся обводка. Этот тип — тоже общий буфер: запрос буфера свечения сразу отрисовывает
     * металл, и свечение ложится поверх него по глубине.
     */
    public static net.minecraft.client.renderer.RenderType metalType() {
        return net.minecraft.client.renderer.RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
    }

    /** Спрайт иконки предмета (атлас блоков — там же лежат иконки предметов). */
    public static TextureAtlasSprite icon(Item item, Level level) {
        return Minecraft.getInstance().getItemRenderer().getModel(new ItemStack(item), level, null, 0).getParticleIcon();
    }

    /**
     * @param targets клетки формы (для затягивания щелей и призрака) или null
     * @param pos     где пиксель (в клетках): по умолчанию — его точное положение
     * @param ghost   непрозрачность призрака незаполненных клеток формы (0 — без призрака)
     * @param fader   плавное проявление клеток или null
     */
    public static void render(Metal metal, @Nullable List<Integer> targets, Item material, float temperature,
                              float scale, PoseStack poseStack, MultiBufferSource buffers, int packedLight,
                              Level level, @Nullable Function<Metal.Px, float[]> pos, int ghost, @Nullable Fader fader) {
        render(metal, targets, material, temperature, scale, poseStack, buffers, packedLight, level, pos, ghost, fader, false);
    }

    /**
     * @param underside рисовать и нижнюю грань листа — для металла в клещах (его видно снизу). На наковальне её нет:
     *                  она лежит в плоскости поверхности наковальни и мерцала бы.
     */
    public static void render(Metal metal, @Nullable List<Integer> targets, Item material, float temperature,
                              float scale, PoseStack poseStack, MultiBufferSource buffers, int packedLight,
                              Level level, @Nullable Function<Metal.Px, float[]> pos, int ghost, @Nullable Fader fader,
                              boolean underside) {
        temperature = Heat.visual(material, temperature); // своя шкала каления у мифрила и адамантия
        boolean[] shape = new boolean[256];
        if (targets != null) for (int c : targets) shape[c] = true;
        int n = metal.size();
        float[] xs = new float[n], zs = new float[n];
        int[] src = new int[n];
        for (int i = 0; i < n; i++) {
            Metal.Px p = metal.pixels().get(i);
            float[] at = pos != null ? pos.apply(p) : new float[]{p.x() / (float) Metal.SUB, p.z() / (float) Metal.SUB};
            xs[i] = at[0];
            zs[i] = at[1];
            src[i] = p.src();
        }
        int[] occ = MetalShape.raster(xs, zs, src, shape);
        float[] alpha = fader != null ? fader.alphas(occ) : null;
        int[] last = fader != null ? fader.lastSrc() : null;
        int[] dirs = fader != null ? fader.dirs() : null;
        // клетки, что ещё растут (или втягиваются) из грани соседа: рисуются укороченными, но непрозрачными
        float[][] boxes = new float[256][];
        int[] full = occ.clone();
        for (int c = 0; c < 256; c++) {
            boolean growing = dirs != null && alpha != null && dirs[c] >= 0 && alpha[c] > 0.01F && alpha[c] < 0.99F;
            boxes[c] = box(c, growing ? dirs[c] : -1, growing ? alpha[c] : 1);
            if (growing) full[c] = -1; // соседи рисуют свои грани к растущей клетке — без дыр
        }

        TextureAtlasSprite blank = icon(material, level);
        float[] tint = HeatVisuals.tint(temperature);
        int light = HeatVisuals.light(packedLight, temperature);
        int r = (int) (tint[0] * 255), g = (int) (tint[1] * 255), b = (int) (tint[2] * 255);
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer solid = buffers.getBuffer(metalType());
        VertexConsumer over = buffers.getBuffer(Sheets.translucentCullBlockSheet());
        // раскалённый — ровнее по цвету (старая наработка; на стадии 1 своя текстура остаётся как есть)
        float flatten = HeatVisuals.ENABLED ? HeatVisuals.glow(temperature) * 0.4F : 0;
        // окалина — не отдельный слой поверх: покрытая клетка сама рисуется текселем чешуйки вместо металла (та же
        // геометрия — ни щелей, ни выступов, ни совпадающих плоскостей, которые мерцали бы)
        float[] cover = scale > 0 ? scaleCover(full, scale) : null;
        TextureAtlasSprite flakes = cover != null ? flakeSprite(com.immersivesmithing.smithing.Alloy.metal(material)) : null;
        int[] fc = flakeColor(temperature, com.immersivesmithing.smithing.Alloy.metal(material));
        for (int c = 0; c < 256; c++) {
            float a = alpha != null ? alpha[c] : (occ[c] >= 0 ? 1 : 0);
            if (a <= 0.01F) continue;
            int s = occ[c] >= 0 ? occ[c] : last != null ? last[c] : -1;
            if (s < 0) continue;
            int su = s & 15, sv = s >> 4;
            if (flatten > 0 && hash(c, 7) % 1000 < flatten * 1000) {
                su = 7;
                sv = 8;
            }
            boolean growing = full[c] < 0 && dirs != null && dirs[c] >= 0;
            boolean opaque = growing || (a >= 0.99F && occ[c] >= 0);
            int al = opaque ? 255 : (int) (a * 255);
            VertexConsumer vc = opaque ? solid : over;
            if (scaled(cover, c)) {
                int[] t = flakeTexel(c);
                cell(vc, pose, full, c, boxes[c], flakes, t[0], t[1], fc[0], fc[1], fc[2], al, light);
                if (underside) bottom(vc, pose, boxes[c], flakes, t[0], t[1], fc[0], fc[1], fc[2], al, light);
            } else {
                cell(vc, pose, full, c, boxes[c], blank, su, sv, r, g, b, al, light);
                if (underside) bottom(vc, pose, boxes[c], blank, su, sv, r * 4 / 5, g * 4 / 5, b * 4 / 5, al, light);
            }
        }
        if (ghost > 0 && targets != null) renderGhost(targets, occ, pose, over, ghost);
        renderGlow(full, boxes, alpha, dirs, cover, temperature, poseStack, buffers);
        renderGlow(full, boxes, alpha, dirs, cover, temperature, poseStack, buffers);
        if (underside) renderUndersideGlow(full, cover, temperature, poseStack, buffers);
    }

    /** Нижняя грань клетки (нормаль вниз). */
    private static void bottom(VertexConsumer vc, PoseStack.Pose pose, float[] bx, TextureAtlasSprite sprite,
                               int u, int v, int r, int g, int b, int a, int light) {
        float x0 = bx[0], z0 = bx[1], x1 = bx[2], z1 = bx[3], y = SURFACE;
        float uc = sprite.getU((u + 0.5F) / 16.0F), vc0 = sprite.getV((v + 0.5F) / 16.0F);
        quad(vc, pose, x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1, uc, vc0, r, g, b, a, light, 0, -1, 0);
    }

    /** Свечение на нижней грани листа (металл в клещах), как на верхней. */
    private static void renderUndersideGlow(int[] occ, @Nullable float[] cover, float temperature, PoseStack poseStack,
                                            MultiBufferSource buffers) {
        float a = glowAlpha(temperature);
        if (a <= 0 || com.immersivesmithing.compat.IrisCompat.skipGlow()) return;
        float[] c = Heat.glowColor(temperature);
        boolean shaders = com.immersivesmithing.compat.IrisCompat.shadersOn();
        float[] uv = shaders ? com.immersivesmithing.compat.IrisCompat.whiteUv() : null;
        VertexConsumer vc = buffers.getBuffer(com.immersivesmithing.compat.IrisCompat.glowType());
        PoseStack.Pose pose = poseStack.last();
        float time = (net.minecraft.Util.getMillis() % 1_000_000L) / 1000.0F;
        for (int cell = 0; cell < 256; cell++) {
            if (occ[cell] < 0) continue;
            int cx = cell & 15, cz = cell >> 4;
            float x0 = ORIGIN + cx * V, z0 = ORIGIN + cz * V, x1 = x0 + V, z1 = z0 + V, y = SURFACE;
            float[] k = SmithingAnvilRenderer.glowVariation(cx, 0, cz, 1, time);
            float covered = cover != null ? cover[cell] : 0;
            float ca = a * k[2] * (shaders ? 0.6F : 1.0F) * throughScale(covered);
            if (ca <= 0.003F) continue;
            glowFace(vc, pose, uv, Math.min(1, c[0] * k[0]), Math.min(1, c[1] * k[1]), Math.min(1, c[2] * k[1]), ca,
                    new float[][]{{x0, y, z0}, {x1, y, z0}, {x1, y, z1}, {x0, y, z1}});
        }
    }

    /** Плавный рост: быстро стартует, мягко доходит до полной клетки. */
    private static float ease(float t) {
        float k = 1 - t;
        return 1 - k * k * k;
    }

    /** {x0, z0, x1, z1} клетки; растущая — укорочена со стороны, противоположной родителю. */
    private static float[] box(int c, int dir, float t) {
        float x0 = ORIGIN + (c & 15) * V, z0 = ORIGIN + (c >> 4) * V, x1 = x0 + V, z1 = z0 + V;
        if (dir < 0) return new float[]{x0, z0, x1, z1};
        float len = V * ease(t);
        return switch (dir) {
            case 0 -> new float[]{x1 - len, z0, x1, z1}; // родитель по +X — растёт к −X
            case 1 -> new float[]{x0, z0, x0 + len, z1};
            case 2 -> new float[]{x0, z1 - len, x1, z1};
            default -> new float[]{x0, z0, x1, z0 + len};
        };
    }

    private static int hash(int a, int b) {
        int h = a * 73856093 ^ b * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return h & 0x7FFFFFFF;
    }

    private static boolean filled(int[] occ, int x, int z) {
        return x >= 0 && x <= 15 && z >= 0 && z <= 15 && occ[x + z * 16] >= 0;
    }

    /** Клетка листа: верх и бока там, где рядом нет металла (лист без внутренних граней). */
    private static void cell(VertexConsumer vc, PoseStack.Pose pose, int[] occ, int c, float[] bx,
                             TextureAtlasSprite sprite, int u, int v, int r, int g, int b, int a, int light) {
        int cx = c & 15, cz = c >> 4;
        float x0 = bx[0], z0 = bx[1], x1 = bx[2], z1 = bx[3], y0 = SURFACE, y1 = SURFACE + V;
        top(vc, pose, x0, z0, x1, z1, sprite, u, v, r, g, b, a, light, 0);
        int sr = r * 4 / 5, sg = g * 4 / 5, sb = b * 4 / 5;
        float uc = sprite.getU((u + 0.5F) / 16), vc0 = sprite.getV((v + 0.5F) / 16);
        if (!filled(occ, cx, cz - 1)) quad(vc, pose, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, uc, vc0, sr, sg, sb, a, light, 0, 0, -1);
        if (!filled(occ, cx, cz + 1)) quad(vc, pose, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, uc, vc0, sr, sg, sb, a, light, 0, 0, 1);
        if (!filled(occ, cx - 1, cz)) quad(vc, pose, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, uc, vc0, sr, sg, sb, a, light, -1, 0, 0);
        if (!filled(occ, cx + 1, cz)) quad(vc, pose, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, uc, vc0, sr, sg, sb, a, light, 1, 0, 0);
    }

    /** Верхняя грань клетки: тексель (u, v) спрайта целиком. */
    private static void top(VertexConsumer vc, PoseStack.Pose pose, float x0, float z0, TextureAtlasSprite sprite,
                            int u, int v, int r, int g, int b, int a, int light, float lift) {
        top(vc, pose, x0, z0, x0 + V, z0 + V, sprite, u, v, r, g, b, a, light, lift);
    }

    private static void top(VertexConsumer vc, PoseStack.Pose pose, float x0, float z0, float x1, float z1,
                            TextureAtlasSprite sprite, int u, int v, int r, int g, int b, int a, int light, float lift) {
        float y = SURFACE + V + lift;
        // одна клетка — один тексель: берём его центр (UV по краям на расстоянии подмешивали соседние тексели)
        float u0 = sprite.getU((u + 0.5F) / 16.0F), u1 = u0;
        float v0 = sprite.getV((v + 0.5F) / 16.0F), v1 = v0;
        vertex(vc, pose, x0, y, z0, u0, v0, r, g, b, a, light, 0, 1, 0);
        vertex(vc, pose, x0, y, z1, u0, v1, r, g, b, a, light, 0, 1, 0);
        vertex(vc, pose, x1, y, z1, u1, v1, r, g, b, a, light, 0, 1, 0);
        vertex(vc, pose, x1, y, z0, u1, v0, r, g, b, a, light, 0, 1, 0);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float u, float v, int r, int g, int b, int a, int light, float nx, float ny, float nz) {
        vertex(vc, pose, ax, ay, az, u, v, r, g, b, a, light, nx, ny, nz);
        vertex(vc, pose, bx, by, bz, u, v, r, g, b, a, light, nx, ny, nz);
        vertex(vc, pose, cx, cy, cz, u, v, r, g, b, a, light, nx, ny, nz);
        vertex(vc, pose, dx, dy, dz, u, v, r, g, b, a, light, nx, ny, nz);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                               int r, int g, int b, int a, int light, float nx, float ny, float nz) {
        vc.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }

    // ---------- Окалина ----------

    private static final float[] SCALE_COVERAGE = {0.0F, 0.4F, 0.75F, 1.05F};

    /**
     * Насколько каждая клетка (пиксель) покрыта окалиной, 0..1, при уровне окалины {@code scale} (дробный, 0..3).
     * Очередь появления — пятнами 3×3: чешуйки нарастают связными островками. Общая для заготовки и деталей.
     */
    static float[] scaleCover(int[] occ, float scale) {
        float s = Mth.clamp(scale, 0, SCALE_COVERAGE.length - 1);
        int lo = Math.min((int) s, SCALE_COVERAGE.length - 2);
        float coverage = Mth.lerp(s - lo, SCALE_COVERAGE[lo], SCALE_COVERAGE[lo + 1]);
        float[] cover = new float[256];
        float[] ranks = new float[256];
        float minRank = 2;
        for (int c = 0; c < 256; c++) {
            if (occ[c] < 0) continue;
            int h = hash(c, 31), spot = hash((c & 15) / 3 + (c >> 4) / 3 * 8, 57);
            ranks[c] = 0.7F * (spot & 0xFFFF) / 65536.0F + 0.3F * (h & 0xFFFF) / 65536.0F;
            minRank = Math.min(minRank, ranks[c]);
        }
        // окалина, что уже мешает ковать, видна всегда: хотя бы первая чешуйка проступила целиком
        if (scale >= com.immersivesmithing.smithing.Scale.VISIBLE && minRank <= 1) coverage = Math.max(coverage, minRank + 0.04F);
        for (int c = 0; c < 256; c++) {
            if (occ[c] < 0) continue;
            if (ranks[c] < coverage) cover[c] = Mth.clamp((coverage - ranks[c]) / 0.04F, 0, 1);
        }
        return cover;
    }

    /**
     * Чешуйки окалины — у всех металлов одни, тёмные.
     */
    static TextureAtlasSprite flakeSprite(com.immersivesmithing.smithing.Alloy alloy) {
        return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ImmersiveSmithing.id(
                "block/scale"));
    }

    /** Тексель чешуйки этой клетки (u, v) — у каждой клетки свой постоянный. */
    static int[] flakeTexel(int c) {
        int h = hash(c, 31);
        return new int[]{(h >>> 16) & 15, (h >>> 20) & 15};
    }

    /**
     * Окалина — чешуйки на верхней грани и открытых боках клеток листа (вся видимая поверхность металла). Чешуйки не
     * раскаляются: при любой температуре металла они своего цвета и не светятся (свечение под ними гаснет).
     */
    /** Покрыта ли клетка окалиной (рисуется текселем чешуйки вместо металла). */
    static boolean scaled(@Nullable float[] cover, int c) {
        return cover != null && cover[c] > 0.5F;
    }

    /**
     * Какая доля свечения металла проступает сквозь окалину: чешуйки сами не раскаляются, но жар под коркой виден
     * (1 — без окалины, {@link #GLOW_THROUGH_SCALE} — под сплошной коркой).
     */
    private static final float GLOW_THROUGH_SCALE = 0.45F;

    static float throughScale(float cover) {
        return 1 - (1 - GLOW_THROUGH_SCALE) * cover;
    }

    /** Окалина раскаляется вместе с металлом, но тусклее него: цвет каления × {@link #SCALE_DIM}. */
    private static final float SCALE_DIM = 0.8F;

    /**
     * Во сколько раз чешуйки ярче металла: средняя яркость текстуры окалины / заготовки (scale 48;
     * железо 99, мифрил 28, адамантий 42). На тёмных мифриле и адамантии окалина ярче металла — раскалённой её
     * гасим сильнее, чтобы она была темнее каления металла.
     */
    private static float flakeOverMetal(com.immersivesmithing.smithing.Alloy alloy) {
        return switch (alloy) {
            case IRON -> 48 / 99.0F;
            case MITHRIL -> 48 / 28.0F;
            case ADAMANTIUM -> 48 / 42.0F;
        };
    }

    /**
     * Цвет чешуек (0..255) при этой температуре: холодные — своего цвета, раскалённые — в цвете каления и темнее
     * каления металла: не ярче {@link #SCALE_DIM} от его яркости.
     */
    static int[] flakeColor(float temperature, com.immersivesmithing.smithing.Alloy alloy) {
        float[] tint = HeatVisuals.tint(temperature);
        float hot = Math.min(SCALE_DIM, SCALE_DIM / flakeOverMetal(alloy));
        float dim = Mth.lerp(HeatVisuals.glow(temperature), 1, hot);
        return new int[]{(int) (tint[0] * dim * 255), (int) (tint[1] * dim * 255), (int) (tint[2] * dim * 255)};
    }

    /**
     * Прозрачность свечения раскалённого металла этой температуры. Нарастает по той же кривой, что и цвет
     * каления деталей ({@link Heat#glow}), — у заготовки и у детали свечение разгорается одинаково.
     */
    static float glowAlpha(float temperature) {
        return 0.7F * HeatVisuals.glow(temperature);
    }

    /**
     * Готовая деталь в мире (наковальня, горн, клещи) — одинаково везде: модель предмета своей текстурой, окрашенная
     * в цвет каления, поверх — окалина (те же чешуйки и тот же порядок появления, что у заготовки; не раскаляются) и
     * свечение той же яркости, что у заготовки (под чешуйками гаснет).
     *
     * @param scale дробный уровень окалины (0..3) — в горне он растёт плавно, поэтому передаётся отдельно от предмета
     */
    public static void renderPart(ItemStack stack, float temperature, float scale, PoseStack poseStack,
                                  MultiBufferSource buffers, int packedLight, Level level, int seed) {
        temperature = Heat.visual(stack.getItem(), temperature); // своя шкала каления у мифрила и адамантия
        // текстура — из модели предмета (layer0): у непрокованных пакетов она названа не по предмету (…_rough),
        // и поиск «item/<id>» давал фиолетово-чёрную «нет текстуры»
        TextureAtlasSprite sprite = Minecraft.getInstance().getItemRenderer().getModel(stack, level, null, 0).getParticleIcon();
        int w = sprite.contents().width(), h = sprite.contents().height();
        boolean[] solid = new boolean[256];
        int[] occ = new int[256];
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                solid[u + v * 16] = !sprite.contents().isTransparent(0, u * w / 16, v * h / 16);
                // окалина считается в клетках сетки наковальни: пиксель (u, v) = клетка (15 − u, 15 − v)
                occ[(15 - u) + (15 - v) * 16] = solid[u + v * 16] ? 0 : -1;
            }
        }
        float[] cover = scale > 0.001F ? scaleCover(occ, scale) : null;
        float a = glowAlpha(temperature);

        poseStack.pushPose();
        poseStack.translate(-0.5F, -0.5F, -0.5F); // как ItemRenderer: модель предмета — в кубе 0..1
        PoseStack.Pose pose = poseStack.last();
        // сама деталь — попиксельно в непрозрачном проходе, как металл заготовки. Обычная модель предмета рисуется
        // полупрозрачным типом уже после свечения и закрывала его на лице и изнанке — оставалась одна обводка
        {
            float[] tint = HeatVisuals.tint(temperature);
            int r = (int) (tint[0] * 255), g = (int) (tint[1] * 255), b = (int) (tint[2] * 255);
            int sr = r * 4 / 5, sg = g * 4 / 5, sb = b * 4 / 5;
            int light = HeatVisuals.light(packedLight, temperature);
            VertexConsumer vc = buffers.getBuffer(metalType());
            float zf = 8.5F / 16, zb = 7.5F / 16;
            // полностью раскалённую деталь целиком рисует металл заготовки (renderBlankBase) — своя текстура не нужна
            float heatBase = blankBaseWeight(temperature);
            boolean ownTexture = heatBase < 0.995F;
            if (ownTexture) renderItemPixels(ownTexels(solid), sprite, cover, temperature, packedLight, pose, vc,
                    com.immersivesmithing.smithing.Alloy.of(stack));
            // нагрев — ровно как у заготовки: с калением поверх своей текстуры детали проступает металл заготовки
            // (те же тексели бруска, то же выравнивание цвета), раскалённая деталь неотличима от заготовки
            if (heatBase > 0.003F) renderBlankBase(solid, heatBase, temperature, r, g, b, light, pose, buffers, level);
        }
        renderPixelGlow(solid, cover, temperature, pose, buffers);
        poseStack.popPose();
    }

    /**
     * Свечение плоского предмета толщиной в пиксель (координаты модели предмета: куб 0..1, лицо — z 8,5/16):
     * на лице, изнанке и открытых боках непрозрачных пикселей, у каждого — своё переливание. Под окалиной ({@code cover})
     * — приглушённо. Металл должен быть уже нарисован типом {@link #metalType()}.
     */
    public static void renderPixelGlow(boolean[] solid, @Nullable float[] cover, float temperature, PoseStack.Pose pose,
                                MultiBufferSource buffers) {
        float a = glowAlpha(temperature);
        {
            if (a <= 0.003F || com.immersivesmithing.compat.IrisCompat.skipGlow()) return;
            float[] c = Heat.glowColor(temperature);
            boolean shaders = com.immersivesmithing.compat.IrisCompat.shadersOn();
            float[] uv = shaders ? com.immersivesmithing.compat.IrisCompat.whiteUv() : null;
            VertexConsumer vc = buffers.getBuffer(com.immersivesmithing.compat.IrisCompat.glowType());
            float time = (net.minecraft.Util.getMillis() % 1_000_000L) / 1000.0F;
            for (int v = 0; v < 16; v++) {
                for (int u = 0; u < 16; u++) {
                    if (!solid[u + v * 16]) continue;
                    int cell = (15 - u) + (15 - v) * 16;
                    // квадраты свечения — ровно по пикселю (без запаса по краям): иначе соседние перекрываются
                    // и на стыках свечение складывается в светлую сетку-обводку. Отступ — только наружу по нормали
                    float x0 = u / 16.0F, x1 = (u + 1) / 16.0F, y0 = 1 - (v + 1) / 16.0F, y1 = 1 - v / 16.0F;
                    // над чешуйками (они приподняты на 0,0024) — свечение ещё выше, приглушённое: жар сквозь корку
                    float covered = cover != null ? cover[cell] : 0;
                    // без окалины — ровно на гранях, как у заготовки: любой отступ наружу торчал за край детали
                    // светящейся полоской (металл теперь рисуется до свечения, глубина его и так пропускает)
                    float ge = 0; // окалина — тексель самого пикселя, свечение ложится прямо на его грани
                    float xl = x0 - ge, xr = x1 + ge, yb = y0 - ge, yt = y1 + ge;
                    float gf = 8.5F / 16 + ge, gb = 7.5F / 16 - ge;
                    float sf = 8.5F / 16, sb = 7.5F / 16; // бока — по толщине детали, без заступа на лицо и изнанку
                    // та же вариация, что у клетки заготовки на этом месте
                    float[] k = SmithingAnvilRenderer.glowVariation(cell & 15, 0, cell >> 4, 1, time);
                    float cr = Math.min(1, c[0] * k[0]), cg = Math.min(1, c[1] * k[1]), cb = Math.min(1, c[2] * k[1]);
                    float ca = a * k[2] * (shaders ? 0.6F : 1.0F) * throughScale(covered);
                    if (ca <= 0.003F) continue;
                    // свечение не замыкаем: его грани складываются, и на общих рёбрах выходили белые линии
                    boolean oL = !solidAt(solid, u - 1, v), oR = !solidAt(solid, u + 1, v);
                    boolean oU = !solidAt(solid, u, v - 1), oD = !solidAt(solid, u, v + 1);
                    float fx0 = oL ? xl : x0, fx1 = oR ? xr : x1, fy0 = oD ? yb : y0, fy1 = oU ? yt : y1;
                    glowFace(vc, pose, uv, cr, cg, cb, ca, new float[][]{{x0, y0, gf}, {x1, y0, gf}, {x1, y1, gf}, {x0, y1, gf}});
                    glowFace(vc, pose, uv, cr, cg, cb, ca, new float[][]{{x0, y1, gb}, {x1, y1, gb}, {x1, y0, gb}, {x0, y0, gb}});
                    if (oL) glowFace(vc, pose, uv, cr, cg, cb, ca, new float[][]{{x0, y0, gb}, {x0, y0, gf}, {x0, y1, gf}, {x0, y1, gb}});
                    if (oR) glowFace(vc, pose, uv, cr, cg, cb, ca, new float[][]{{x1, y0, gf}, {x1, y0, gb}, {x1, y1, gb}, {x1, y1, gf}});
                    if (oU) glowFace(vc, pose, uv, cr, cg, cb, ca, new float[][]{{x0, y1, gf}, {x1, y1, gf}, {x1, y1, gb}, {x0, y1, gb}});
                    if (oD) glowFace(vc, pose, uv, cr, cg, cb, ca, new float[][]{{x0, y0, gb}, {x1, y0, gb}, {x1, y0, gf}, {x0, y0, gf}});
                }
            }
        }
    }

    /**
     * Металл заготовки поверх детали: каждый пиксель детали берёт тексель бруска заготовки ({@link Metal#BLANK_ICON}),
     * у раскалённого часть пикселей выравнивается к одному текселю — как в {@link #render}. Непрозрачность — каление
     * (0 — холодная деталь своей текстурой, 1 — цвет как у заготовки той же температуры).
     */
    private static void renderBlankBase(boolean[] solid, float weight, float temperature, int r, int g, int b,
                                        int light, PoseStack.Pose pose, MultiBufferSource buffers, Level level) {
        TextureAtlasSprite blank = icon(com.immersivesmithing.registry.ModItems.IRON_BLANK.get(), level);
        boolean opaque = weight >= 0.995F;
        VertexConsumer vc = buffers.getBuffer(opaque ? metalType() : Sheets.translucentCullBlockSheet());
        int a = opaque ? 255 : (int) (weight * 255);
        int sr = r * 4 / 5, sg = g * 4 / 5, sb = b * 4 / 5;
        float flatten = HeatVisuals.glow(temperature) * 0.4F;
        float e = opaque ? 0 : 0.0005F, zf = 8.5F / 16 + e, zb = 7.5F / 16 - e;
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                if (!solid[u + v * 16]) continue;
                int c = (15 - u) + (15 - v) * 16;
                int h = hash(c, 13);
                int su = BLANK_U0 + h % BLANK_W, sv = BLANK_V0 + (h >>> 8) % BLANK_H;
                if (flatten > 0 && hash(c, 7) % 1000 < flatten * 1000) {
                    su = 7;
                    sv = 8;
                }
                float tu = blank.getU((su + 0.5F) / 16), tv = blank.getV((sv + 0.5F) / 16);
                float[][] t = {{tu, tv}, {tu, tv}, {tu, tv}, {tu, tv}};
                // ровно по пикселю — полупрозрачные квадраты с запасом перекрывались бы на стыках сеткой
                float x0 = u / 16.0F, x1 = (u + 1) / 16.0F, y0 = 1 - (v + 1) / 16.0F, y1 = 1 - v / 16.0F;
                aQuad(vc, pose, new float[][]{{x0, y0, zf}, {x1, y0, zf}, {x1, y1, zf}, {x0, y1, zf}}, t, r, g, b, a, light, 0, 0, 1);
                aQuad(vc, pose, new float[][]{{x0, y1, zb}, {x1, y1, zb}, {x1, y0, zb}, {x0, y0, zb}}, t, r, g, b, a, light, 0, 0, -1);
                // бока — чуть наружу по нормали (поверх своих боков детали), по толщине детали
                float xl = x0 - e, xr = x1 + e, yb = y0 - e, yt = y1 + e, sf = 8.5F / 16, sbk = 7.5F / 16;
                if (!solidAt(solid, u - 1, v)) aQuad(vc, pose, new float[][]{{xl, y0, sbk}, {xl, y0, sf}, {xl, y1, sf}, {xl, y1, sbk}}, t, sr, sg, sb, a, light, -1, 0, 0);
                if (!solidAt(solid, u + 1, v)) aQuad(vc, pose, new float[][]{{xr, y0, sf}, {xr, y0, sbk}, {xr, y1, sbk}, {xr, y1, sf}}, t, sr, sg, sb, a, light, 1, 0, 0);
                if (!solidAt(solid, u, v - 1)) aQuad(vc, pose, new float[][]{{x0, yt, sf}, {x1, yt, sf}, {x1, yt, sbk}, {x0, yt, sbk}}, t, sr, sg, sb, a, light, 0, 1, 0);
                if (!solidAt(solid, u, v + 1)) aQuad(vc, pose, new float[][]{{x0, yb, sbk}, {x1, yb, sbk}, {x1, yb, sf}, {x0, yb, sf}}, t, sr, sg, sb, a, light, 0, -1, 0);
            }
        }
    }

    /** Температура, с которой деталь целиком рисуется металлом заготовки. */
    private static final float BLANK_BASE_FULL = 500.0F;

    /** Доля металла заготовки в цвете детали: 0 у холодной, плавно до 1 к {@link #BLANK_BASE_FULL}. */
    static float blankBaseWeight(float temperature) {
        if (!HeatVisuals.ENABLED) return 0;
        float k = Mth.clamp((temperature - Heat.AMBIENT) / (BLANK_BASE_FULL - Heat.AMBIENT), 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** Брусок заготовки в иконке {@code iron_blank}: пиксели u 6..9, v 5..10 ({@link Metal#BLANK_ICON}). */
    private static final int BLANK_U0 = 6, BLANK_W = 4, BLANK_V0 = 5, BLANK_H = 6;

    private static void aQuad(VertexConsumer vc, PoseStack.Pose pose, float[][] q, float[][] uv, int r, int g, int b,
                              int a, int light, float nx, float ny, float nz) {
        for (int i = 0; i < 4; i++) {
            vertex(vc, pose, q[i][0], q[i][1], q[i][2], uv[i][0], uv[i][1], r, g, b, a, light, nx, ny, nz);
        }
    }

    /** Покрытие окалиной пикселей плоского предмета (пиксель (u, v) = клетка сетки (15 − u, 15 − v)), или null. */
    @Nullable
    public static float[] itemCover(boolean[] solid, float scale) {
        if (scale <= 0.001F) return null;
        int[] occ = new int[256];
        for (int i = 0; i < 256; i++) occ[(15 - (i & 15)) + (15 - (i >> 4)) * 16] = solid[i] ? 0 : -1;
        return scaleCover(occ, scale);
    }

    /** Тексели плоского предмета — каждый пиксель своим текселем (u + v·16), пустые — −1. */
    public static int[] ownTexels(boolean[] solid) {
        int[] src = new int[256];
        for (int i = 0; i < 256; i++) src[i] = solid[i] ? i : -1;
        return src;
    }

    /**
     * Плоский предмет толщиной в пиксель (координаты модели предмета: куб 0..1, лицо — z 8,5/16): лицо, изнанка и
     * открытые бока каждого пикселя. {@code src} — тексель {@code sprite} для пикселя (−1 — пусто). Цвет — каления.
     * Пиксель под окалиной рисуется текселем чешуйки вместо металла — та же геометрия, без слоёв поверх.
     */
    public static void renderItemPixels(int[] src, TextureAtlasSprite sprite, @Nullable float[] cover, float temperature,
                                 int packedLight, PoseStack.Pose pose, VertexConsumer vc,
                                 com.immersivesmithing.smithing.Alloy alloy) {
        float[] tint = HeatVisuals.tint(temperature);
        int r = (int) (tint[0] * 255), g = (int) (tint[1] * 255), b = (int) (tint[2] * 255);
        int[] fc = flakeColor(temperature, alloy);
        int light = HeatVisuals.light(packedLight, temperature);
        TextureAtlasSprite flakes = cover != null ? flakeSprite(alloy) : null;
        float zf = 8.5F / 16, zb = 7.5F / 16;
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                int s = src[u + v * 16];
                if (s < 0) continue;
                float x0 = u / 16.0F, x1 = (u + 1) / 16.0F, y0 = 1 - (v + 1) / 16.0F, y1 = 1 - v / 16.0F;
                int cell = (15 - u) + (15 - v) * 16;
                TextureAtlasSprite tex = sprite;
                int tu = s & 15, tv = s >> 4, cr = r, cg = g, cb = b;
                if (scaled(cover, cell)) {
                    int[] t = flakeTexel(cell);
                    tex = flakes;
                    tu = t[0];
                    tv = t[1];
                    cr = fc[0];
                    cg = fc[1];
                    cb = fc[2];
                }
                // один пиксель — один тексель, его центр (края на расстоянии подмешивали соседние тексели)
                float uc = tex.getU((tu + 0.5F) / 16.0F), vcen = tex.getV((tv + 0.5F) / 16.0F);
                float[][] mid = {{uc, vcen}, {uc, vcen}, {uc, vcen}, {uc, vcen}};
                int sr = cr * 4 / 5, sg = cg * 4 / 5, sb = cb * 4 / 5;
                colQuad(vc, pose, new float[][]{{x0, y0, zf}, {x1, y0, zf}, {x1, y1, zf}, {x0, y1, zf}}, mid, cr, cg, cb, light, 0, 0, 1);
                colQuad(vc, pose, new float[][]{{x0, y1, zb}, {x1, y1, zb}, {x1, y0, zb}, {x0, y0, zb}}, mid, cr, cg, cb, light, 0, 0, -1);
                if (!has(src, u - 1, v)) colQuad(vc, pose, new float[][]{{x0, y0, zb}, {x0, y0, zf}, {x0, y1, zf}, {x0, y1, zb}}, mid, sr, sg, sb, light, -1, 0, 0);
                if (!has(src, u + 1, v)) colQuad(vc, pose, new float[][]{{x1, y0, zf}, {x1, y0, zb}, {x1, y1, zb}, {x1, y1, zf}}, mid, sr, sg, sb, light, 1, 0, 0);
                if (!has(src, u, v - 1)) colQuad(vc, pose, new float[][]{{x0, y1, zf}, {x1, y1, zf}, {x1, y1, zb}, {x0, y1, zb}}, mid, sr, sg, sb, light, 0, 1, 0);
                if (!has(src, u, v + 1)) colQuad(vc, pose, new float[][]{{x0, y0, zb}, {x1, y0, zb}, {x1, y0, zf}, {x0, y0, zf}}, mid, sr, sg, sb, light, 0, -1, 0);
            }
        }
    }

    private static boolean has(int[] src, int u, int v) {
        return u >= 0 && u < 16 && v >= 0 && v < 16 && src[u + v * 16] >= 0;
    }

    private static void colQuad(VertexConsumer vc, PoseStack.Pose pose, float[][] q, float[][] uv, int r, int g, int b,
                                int light, float nx, float ny, float nz) {
        for (int i = 0; i < 4; i++) {
            vertex(vc, pose, q[i][0], q[i][1], q[i][2], uv[i][0], uv[i][1], r, g, b, 255, light, nx, ny, nz);
        }
    }

    private static boolean solidAt(boolean[] solid, int u, int v) {
        return u >= 0 && u < 16 && v >= 0 && v < 16 && solid[u + v * 16];
    }

    // ---------- Призрак формы ----------

    /** Клетки формы, где металла ещё нет, — мигающий белый полупрозрачный «призрак». */
    private static void renderGhost(List<Integer> targets, int[] occ, PoseStack.Pose pose, VertexConsumer vc, int alpha) {
        TextureAtlasSprite white = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(ImmersiveSmithing.id("block/ghost"));
        for (int c : targets) {
            if (occ[c] >= 0) continue;
            top(vc, pose, ORIGIN + (c & 15) * V, ORIGIN + (c >> 4) * V, white, 8, 8, 255, 255, 255, alpha,
                    LightTexture.FULL_BRIGHT, -V + 0.001F);
        }
    }

    // ---------- Свечение ----------

    /** Свечение раскалённого листа: верх и открытые бока клеток, у каждой клетки цвет чуть свой и переливается. */
    private static void renderGlow(int[] occ, float[][] boxes, @Nullable float[] alpha, @Nullable int[] dirs,
                                   @Nullable float[] cover, float temperature, PoseStack poseStack,
                                   MultiBufferSource buffers) {
        // свечение проявляется плавно от нуля (раньше с 350 °C включалось сразу на 0,2 — металл резко краснел)
        float a = glowAlpha(temperature);
        if (a <= 0 || com.immersivesmithing.compat.IrisCompat.skipGlow()) return;
        float[] c = Heat.glowColor(temperature);
        boolean shaders = com.immersivesmithing.compat.IrisCompat.shadersOn();
        float[] uv = shaders ? com.immersivesmithing.compat.IrisCompat.whiteUv() : null;
        VertexConsumer vc = buffers.getBuffer(com.immersivesmithing.compat.IrisCompat.glowType());
        PoseStack.Pose pose = poseStack.last();
        float time = (net.minecraft.Util.getMillis() % 1_000_000L) / 1000.0F;
        for (int cell = 0; cell < 256; cell++) {
            boolean growing = occ[cell] < 0 && dirs != null && dirs[cell] >= 0 && alpha != null && alpha[cell] > 0.01F;
            if (occ[cell] < 0 && !growing) continue;
            int cx = cell & 15, cz = cell >> 4;
            float[] bx = boxes[cell];
            float x0 = bx[0], z0 = bx[1], x1 = bx[2], z1 = bx[3];
            float y0 = SURFACE, y1 = SURFACE + V;
            float[] k = SmithingAnvilRenderer.glowVariation(cx, 0, cz, 1, time);
            float fade = growing ? 1 : alpha != null ? alpha[cell] : 1;
            float cr = Math.min(1, c[0] * k[0]), cg = Math.min(1, c[1] * k[1]), cb = Math.min(1, c[2] * k[1]);
            // жар металла проступает сквозь окалину приглушённо — свечение ложится поверх чешуек (чуть выше них)
            float covered = cover != null ? cover[cell] : 0;
            float ca = a * k[2] * fade * (shaders ? 0.6F : 1.0F) * throughScale(covered);
            if (ca <= 0.003F) continue;
            float l = 0; // окалина — тексель самой клетки, свечение ложится прямо на её грани
            float gy = y1 + l, gx0 = x0 - l, gx1 = x1 + l, gz0 = z0 - l, gz1 = z1 + l;
            // свечение не замыкаем (складывается — на общих рёбрах выходили белые линии); щели закрывают чешуйки
            boolean oXp = !filled(occ, cx + 1, cz), oXm = !filled(occ, cx - 1, cz);
            boolean oZp = !filled(occ, cx, cz + 1), oZm = !filled(occ, cx, cz - 1);
            float tx0 = oXm ? gx0 : x0, tx1 = oXp ? gx1 : x1, tz0 = oZm ? gz0 : z0, tz1 = oZp ? gz1 : z1;
            glowFace(vc, pose, uv, cr, cg, cb, ca, new float[][]{{x0, gy, z0}, {x0, gy, z1}, {x1, gy, z1}, {x1, gy, z0}});
            for (int d = 0; d < 4; d++) {
                if (filled(occ, cx + DIRS[d][0], cz + DIRS[d][1])) continue;
                float[][] f = switch (d) {
                    case 0 -> new float[][]{{x1, y0, z0}, {x1, gy, z0}, {x1, gy, z1}, {x1, y0, z1}};
                    case 1 -> new float[][]{{x0, y0, z1}, {x0, gy, z1}, {x0, gy, z0}, {x0, y0, z0}};
                    case 2 -> new float[][]{{x1, y0, z1}, {x1, gy, z1}, {x0, gy, z1}, {x0, y0, z1}};
                    default -> new float[][]{{x0, y0, z0}, {x0, gy, z0}, {x1, gy, z0}, {x1, y0, z0}};
                };
                glowFace(vc, pose, uv, cr, cg, cb, ca, f);
            }
        }
    }

    private static void glowFace(VertexConsumer vc, PoseStack.Pose pose, @Nullable float[] uv,
                                 float r, float g, float b, float a, float[][] q) {
        for (float[] p : q) com.immersivesmithing.compat.IrisCompat.glowVertex(vc, pose, p[0], p[1], p[2], r, g, b, a, uv);
    }
}
