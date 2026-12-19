package com.immersivesmithing.client.render;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.client.HeatVisuals;
import com.immersivesmithing.block.CastingStandBlock;
import com.immersivesmithing.block.entity.CastingStandBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Metal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * Форма, встроенная в литейную подставку: песок в рамке ровным слоем, отпечаток слитка — по непрозрачным пикселям
 * его иконки (16 × 16 иконки → 8 × 8 пикселей песка, обычный масштаб предмета) на полпикселя глубже. Металл заполняет
 * отпечаток, поднимаясь по мере заливки: жидкий — переливающийся расплав, застывший — пиксели текстуры слитка,
 * остывающие по шкале каления. Координаты — пиксели подставки (перед — Z 0).
 */
final class CastingMoldVisuals {
    /** Маски отпечатков по предмету (true — пиксель отпечатка; [v][u]). */
    private static final Map<Item, boolean[][]> MASKS = new HashMap<>();
    static final float ICON_SIZE = 8.0F;

    /**
     * Куда в отпечатке целится струя: середина пикселя отпечатка, ближайшего к точке (x, z) подставки; {x, z}.
     * Нет отпечатка — сама точка.
     */
    static float[] aim(CastingStandBlockEntity stand, float x, float z) {
        Item imprint = stand.getImprint();
        if (imprint == null) return new float[]{x, z};
        boolean[][] m = mask(imprint);
        float size = ICON_SIZE / 16.0F, ix0 = 8 - ICON_SIZE / 2, iz0 = CastingStandBlock.IMPRINT_Z - ICON_SIZE / 2;
        float[] best = {x, z};
        float bestD = Float.MAX_VALUE;
        for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) {
            if (!m[v][u]) continue;
            // не у самого края отпечатка: пиксель, у которого есть соседи, — струя целиком внутри очертаний
            int n = 0;
            if (u > 0 && m[v][u - 1]) n++;
            if (u < 15 && m[v][u + 1]) n++;
            if (v > 0 && m[v - 1][u]) n++;
            if (v < 15 && m[v + 1][u]) n++;
            float cx = ix0 + (15 - u + 0.5F) * size, cz = iz0 + (15 - v + 0.5F) * size;
            float d = (cx - x) * (cx - x) + (cz - z) * (cz - z) + (n < 4 ? 4 : 0);
            if (d < bestD) {
                bestD = d;
                best = new float[]{cx, cz};
            }
        }
        return best;
    }

    private CastingMoldVisuals() {}

    static void render(CastingStandBlockEntity stand, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!stand.hasSand()) return;
        Minecraft mc = Minecraft.getInstance();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        TextureAtlasSprite sand = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(stand.getSand().texture());
        Item imprint = stand.getImprint();
        boolean[][] mask = imprint == null ? null : mask(imprint);
        float ix0 = 8 - ICON_SIZE / 2, iz0 = CastingStandBlock.IMPRINT_Z - ICON_SIZE / 2, size = ICON_SIZE / 16.0F;
        float ix1 = ix0 + ICON_SIZE, iz1 = iz0 + ICON_SIZE;
        float top = CastingStandBlock.SAND_TOP, low = top - CastingStandBlock.DEPTH, floor = CastingStandBlock.SAND_FLOOR;
        float x0 = CastingStandBlock.SAND_X0, x1 = CastingStandBlock.SAND_X1, z0 = CastingStandBlock.SAND_Z0, z1 = CastingStandBlock.SAND_Z1;
        float[] w = {1, 1, 1};
        // ровный песок вокруг отпечатка
        if (iz0 > z0) sandBox(pose, vc, sand, x0, floor, z0, x1, top, iz0, w, light);
        if (z1 > iz1) sandBox(pose, vc, sand, x0, floor, iz1, x1, top, z1, w, light);
        if (ix0 > x0) sandBox(pose, vc, sand, x0, floor, iz0, ix0, top, iz1, w, light);
        if (x1 > ix1) sandBox(pose, vc, sand, ix1, floor, iz0, x1, top, iz1, w, light);

        float fill = stand.fill(partialTick), temp = stand.getMoldTemperature();
        var alloy = stand.getMoldAlloy();
        float[] moltenTint = CrucibleVisuals.moltenTint(alloy, temp);
        int moltenLight = CrucibleVisuals.moltenLight(light, temp);
        // застывание — волна по отпечатку (как проявление детали на наковальне): впереди фронта расплав, позади —
        // отливка; на фронте — раскалённая добела полоса, с неё сыплются искры
        float sp = stand.solidifyProgress(partialTick);
        int minU = 15, maxU = 0;
        if (mask != null) for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) if (mask[v][u]) {
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
        }
        float wave = sp <= 0 ? 0 : sp >= 1 ? 1 : sp * sp * (3 - 2 * sp);
        float front = sp < 0 ? -100 : Mth.lerp(wave, minU - BAND, maxU + 1 + BAND);
        if (sp > 0 && sp < 1 && mask != null) sparks(stand, mask, front);
        TextureAtlasSprite molten = CrucibleVisuals.sprite(CrucibleVisuals.MOLTEN);
        VertexConsumer mvc = fill > 0 ? CrucibleVisuals.metalBuffer(buffers) : null;
        // клетка (u, v) иконки → песок: u вдоль X (слева направо, если смотреть спереди), v — от дальнего края к ближнему
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                boolean dent = mask != null && mask[v][u];
                float cx0 = ix0 + (15 - u) * size, cz0 = iz0 + (15 - v) * size;
                sandBox(pose, vc, sand, cx0, floor, cz0, cx0 + size, dent ? low : top, cz0 + size, w, light);
                // жидкий металл — переливающаяся поверхность; застывшую часть рисует MetalRenderer (ниже)
                if (dent && mvc != null && solidAlpha(u, front) < 0.99F) {
                    float y1 = low + 0.03F + CastingStandBlock.DEPTH * fill * 0.9F; // не вровень с дном отпечатка
                    CrucibleVisuals.top(pose, mvc, molten, cx0, cz0, cx0 + size, cz0 + size, y1, moltenTint, moltenLight, -1, -1);
                }
            }
        }
        // застывшая отливка — тем же рендером металла, что в горне и на наковальне: своя текстура в цвете каления,
        // пиксели светятся и переливаются. Сетка наковальни (воксель — полпикселя, X 4..12) совпадает с отпечатком:
        // сдвиг по Z и высоте — к дну отпечатка
        if (mask != null && fill >= 1 && sp > 0) {
            Item castItem = alloy.cast(stand.getCasting());
            Metal metal = castMetal(stand.getImprint(), mask);
            float fr = front;
            MetalRenderer.Fader fader = sp >= 1 ? null : columnFader(c -> solidAlpha(15 - (c & 15), fr));
            pose.pushPose();
            pose.scale(16, 16, 16);
            pose.translate(0, low / 16.0 - AnvilGeometry.SURFACE_Y, (iz0 - 4) / 16.0);
            MetalRenderer.render(metal, null, castItem, temp, 0, pose, buffers, light, mc.level, null, 0, fader);
            // раскалённая добела полоса на фронте волны — тот же металл поверх, чуть крупнее
            if (sp < 1 && HeatVisuals.ENABLED) {
                float scale = alloy.visualScale();
                float bandVisual = Math.max(com.immersivesmithing.smithing.Heat.visual(castItem, temp), 1000) + 380;
                float bandTemp = com.immersivesmithing.smithing.Heat.AMBIENT
                        + (bandVisual - com.immersivesmithing.smithing.Heat.AMBIENT) / scale;
                pose.translate(0.5, AnvilGeometry.SURFACE_Y, 0.5);
                pose.scale(1.004F, 1.03F, 1.004F);
                pose.translate(-0.5, -AnvilGeometry.SURFACE_Y, -0.5);
                MetalRenderer.render(metal, null, castItem, bandTemp, 0, pose, buffers, light, mc.level, null, 0,
                        columnFader(c -> bandAlpha(15 - (c & 15), fr)));
            }
            pose.popPose();
        }
    }

    /** Насколько клетка столбца u уже застыла (волна идёт по u). */
    private static float solidAlpha(int u, float front) {
        float k = Mth.clamp((front - (u + 0.5F)) / 1.2F + 0.5F, 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** Яркость раскалённой полосы в столбце u. */
    private static float bandAlpha(int u, float front) {
        float k = Mth.clamp(1 - Math.abs(u + 0.5F - front) / BAND, 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** Проявление клеток по столбцам (как волна на наковальне). */
    private static MetalRenderer.Fader columnFader(java.util.function.IntToDoubleFunction alphaOfCell) {
        return new MetalRenderer.Fader() {
            @Override
            public float[] alphas(int[] occ) {
                float[] a = new float[256];
                for (int c = 0; c < 256; c++) a[c] = occ[c] >= 0 ? (float) alphaOfCell.applyAsDouble(c) : 0;
                return a;
            }

            @Override
            public int[] lastSrc() {
                return null;
            }
        };
    }

    /** Металл отливки по пикселям отпечатка: заготовка — её брусок, слиток — пиксели иконки. */
    private static final Map<Item, com.immersivesmithing.smithing.Metal> METALS = new HashMap<>();

    private static com.immersivesmithing.smithing.Metal castMetal(Item imprint, boolean[][] mask) {
        if (com.immersivesmithing.smithing.Blanks.isBlank(imprint)) return com.immersivesmithing.smithing.Metal.blank(imprint);
        return METALS.computeIfAbsent(imprint, it -> {
            java.util.List<com.immersivesmithing.smithing.Metal.Px> px = new java.util.ArrayList<>();
            int id = 0;
            for (int v = 0; v < 16; v++) {
                for (int u = 0; u < 16; u++) {
                    if (mask[v][u]) px.add(new com.immersivesmithing.smithing.Metal.Px(id++,
                            (15 - u) * com.immersivesmithing.smithing.Metal.SUB, (15 - v) * com.immersivesmithing.smithing.Metal.SUB,
                            u + v * 16, 0));
                }
            }
            return new com.immersivesmithing.smithing.Metal(px);
        });
    }

    /** Полуширина раскалённой полосы на фронте застывания, клеток иконки. */
    private static final float BAND = 2.2F;

    /** Искры с фронта волны — раз в тик, из клеток отпечатка под полосой (как на наковальне). */
    private static void sparks(CastingStandBlockEntity stand, boolean[][] mask, float front) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || stand.fxTick == mc.level.getGameTime()) return;
        stand.fxTick = mc.level.getGameTime();
        int u = Mth.floor(front);
        if (u < 0 || u > 15) return;
        java.util.List<Integer> vs = new java.util.ArrayList<>();
        for (int v = 0; v < 16; v++) if (mask[v][u]) vs.add(v);
        if (vs.isEmpty()) return;
        var random = mc.level.getRandom();
        var facing = stand.getBlockState().getValue(CastingStandBlock.FACING);
        float size = ICON_SIZE / 16.0F, ix0 = 8 - ICON_SIZE / 2, iz0 = CastingStandBlock.IMPRINT_Z - ICON_SIZE / 2;
        for (int i = 0; i < 2; i++) {
            int v = vs.get(random.nextInt(vs.size()));
            float lx = ix0 + (15 - u + 0.5F) * size, lz = iz0 + (15 - v + 0.5F) * size;
            net.minecraft.world.phys.Vec3 at = com.immersivesmithing.smithing.AnvilGeometry.localToWorld(
                    new net.minecraft.world.phys.Vec3(lx / 16, (CastingStandBlock.SAND_TOP + CastingStandBlock.BASE) / 16, lz / 16), facing)
                    .add(stand.getBlockPos().getX(), stand.getBlockPos().getY(), stand.getBlockPos().getZ());
            mc.level.addParticle(com.immersivesmithing.registry.ModParticles.SPARK.get(), at.x, at.y, at.z,
                    (random.nextDouble() - 0.5) * 0.06, 0.03 + random.nextDouble() * 0.05, (random.nextDouble() - 0.5) * 0.06);
        }
        if (random.nextInt(4) == 0) {
            int v = vs.get(random.nextInt(vs.size()));
            float lx = ix0 + (15 - u + 0.5F) * size, lz = iz0 + (15 - v + 0.5F) * size;
            net.minecraft.world.phys.Vec3 at = com.immersivesmithing.smithing.AnvilGeometry.localToWorld(
                    new net.minecraft.world.phys.Vec3(lx / 16, (CastingStandBlock.SAND_TOP + CastingStandBlock.BASE) / 16, lz / 16), facing)
                    .add(stand.getBlockPos().getX(), stand.getBlockPos().getY(), stand.getBlockPos().getZ());
            mc.level.addParticle(com.immersivesmithing.registry.ModParticles.SPARK_FLASH.get(), at.x, at.y, at.z, 0, 0, 0);
        }
    }

    /** Брусок песка с текстурой песка (по 1 текселю на пиксель). */
    private static void sandBox(PoseStack pose, VertexConsumer vc, TextureAtlasSprite sp, float x0, float y0, float z0,
                                float x1, float y1, float z1, float[] tint, int light) {
        PoseStack.Pose p = pose.last();
        float u0 = sp.getU((x0 % 16) / 16.0F), u1 = sp.getU(Math.min(1, (x0 % 16 + (x1 - x0)) / 16.0F));
        float v0 = sp.getV((z0 % 16) / 16.0F), v1 = sp.getV(Math.min(1, (z0 % 16 + (z1 - z0)) / 16.0F));
        float r = tint[0], g = tint[1], b = tint[2];
        vert(vc, p, x0, y1, z0, r, g, b, u0, v0, light, 0, 1, 0);
        vert(vc, p, x0, y1, z1, r, g, b, u0, v1, light, 0, 1, 0);
        vert(vc, p, x1, y1, z1, r, g, b, u1, v1, light, 0, 1, 0);
        vert(vc, p, x1, y1, z0, r, g, b, u1, v0, light, 0, 1, 0);
        float sv0 = sp.getV(0), sv1 = sp.getV((y1 - y0) / 16.0F);
        vert(vc, p, x0, y0, z0, r, g, b, u0, sv1, light, 0, 0, -1);
        vert(vc, p, x0, y1, z0, r, g, b, u0, sv0, light, 0, 0, -1);
        vert(vc, p, x1, y1, z0, r, g, b, u1, sv0, light, 0, 0, -1);
        vert(vc, p, x1, y0, z0, r, g, b, u1, sv1, light, 0, 0, -1);
        vert(vc, p, x0, y0, z1, r, g, b, u0, sv1, light, 0, 0, 1);
        vert(vc, p, x0, y1, z1, r, g, b, u0, sv0, light, 0, 0, 1);
        vert(vc, p, x1, y1, z1, r, g, b, u1, sv0, light, 0, 0, 1);
        vert(vc, p, x1, y0, z1, r, g, b, u1, sv1, light, 0, 0, 1);
        vert(vc, p, x0, y0, z0, r, g, b, v0, sv1, light, -1, 0, 0);
        vert(vc, p, x0, y1, z0, r, g, b, v0, sv0, light, -1, 0, 0);
        vert(vc, p, x0, y1, z1, r, g, b, v1, sv0, light, -1, 0, 0);
        vert(vc, p, x0, y0, z1, r, g, b, v1, sv1, light, -1, 0, 0);
        vert(vc, p, x1, y0, z0, r, g, b, v0, sv1, light, 1, 0, 0);
        vert(vc, p, x1, y1, z0, r, g, b, v0, sv0, light, 1, 0, 0);
        vert(vc, p, x1, y1, z1, r, g, b, v1, sv0, light, 1, 0, 0);
        vert(vc, p, x1, y0, z1, r, g, b, v1, sv1, light, 1, 0, 0);
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float r, float g, float b,
                             float u, float v, int light, float nx, float ny, float nz) {
        vc.addVertex(p, x, y, z).setColor(r, g, b, 1.0F).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, nx, ny, nz);
    }

    /**
     * Пиксели отпечатка (по 16 × 16 иконки): у заготовки — её брусок из {@link com.immersivesmithing.smithing.Metal#blank}
     * (в том же масштабе и положении, что на наковальне), у остальных — непрозрачные пиксели иконки предмета.
     */
    static boolean[][] mask(Item item) {
        return MASKS.computeIfAbsent(item, it -> {
            if (com.immersivesmithing.smithing.Blanks.isBlank(it)) {
                boolean[][] m = new boolean[16][16];
                for (var p : com.immersivesmithing.smithing.Metal.blank(it).pixels()) m[p.src() / 16][p.src() % 16] = true;
                return m;
            }
            Minecraft mc = Minecraft.getInstance();
            TextureAtlasSprite sprite = mc.getItemRenderer().getModel(new ItemStack(it), mc.level, null, 0).getParticleIcon();
            int w = sprite.contents().width(), h = sprite.contents().height();
            boolean[][] m = new boolean[16][16];
            for (int v = 0; v < 16; v++) {
                for (int u = 0; u < 16; u++) m[v][u] = !sprite.contents().isTransparent(0, u * w / 16, v * h / 16);
            }
            return m;
        });
    }
}
