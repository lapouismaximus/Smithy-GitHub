package com.immersivesmithing.client.render;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.client.HeatVisuals;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.client.scene.AnvilStationBehavior;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Metal;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Рисует на наковальне: металл заготовки (однослойные пиксели, плавно двигающиеся к своим клеткам формы —
 * {@link MetalRenderer}), призрак формы в сцене, готовую деталь и переход заготовки в неё, мусор.
 */
public class SmithingAnvilRenderer implements BlockEntityRenderer<SmithingAnvilBlockEntity> {
    private static final float SURFACE = (float) AnvilGeometry.SURFACE_Y;

    private final ItemRenderer itemRenderer;

    public SmithingAnvilRenderer(BlockEntityRendererProvider.Context context) {
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(SmithingAnvilBlockEntity anvil, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight, int packedOverlay) {
        Level level = anvil.getLevel();
        if (level == null) return;
        Direction facing = anvil.getFacing();

        poseStack.pushPose();
        poseStack.translate(0.5, 0, 0.5);
        poseStack.mulPose(Axis.YP.rotationDegrees(AnvilGeometry.renderRotationDegrees(facing)));
        poseStack.translate(-0.5, 0, -0.5);

        SmithingAnvilBlockEntity.CompletionFade fade = anvil.getFade();
        if (fade != null && !anvil.getResult().isEmpty()) {
            renderFade(anvil, fade, anvil.getResult(), level, partialTick, poseStack, buffer, packedLight);
        } else if (!anvil.getResult().isEmpty()) {
            renderResult(anvil.getResult(), level, anvil.getBlockPos(), 0, poseStack, buffer, packedLight);
        }

        // осыпавшаяся окалина на рабочей поверхности (X 1..15, Z 4..12 пикселей)
        if (anvil.getDebris() > 0) {
            renderDebris(poseStack, buffer.getBuffer(Sheets.cutoutBlockSheet()), anvil.getBlockPos().asLong(),
                    anvil.getDebris(), Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                            .apply(ImmersiveSmithing.id("block/scale")),
                    1.3F / 16, 14.7F / 16, 4.3F / 16, 11.7F / 16, SURFACE + 0.0006F, packedLight, 235, 1.0F / 64);
        }

        Metal metal = anvil.getMetal();
        if (metal != null && anvil.getMaterial() != null && anvil.isPlateForging()) {
            // сварочный пакет не вытягивают, а проковывают на месте — он лежит своей иконкой, форма не меняется
            renderPacket(anvil, metal, level, poseStack, buffer, packedLight);
        } else if (metal != null && anvil.getMaterial() != null) {
            var recipe = anvil.getTargetRecipe();
            List<Integer> cells = recipe.map(r -> r.value().cells()).orElse(null);
            // призрака формы на наковальне нет — форма проявляется по мере ковки
            int ghost = 0;
            float now = level.getGameTime() + partialTick;
            MetalRenderer.Fader fader = new MetalRenderer.Fader() {
                @Override
                public float[] alphas(int[] occ) {
                    return anvil.fadeCells(occ, now / 20.0F);
                }

                @Override
                public int[] lastSrc() {
                    return anvil.lastCellSrc();
                }

                @Override
                public int[] dirs() {
                    return anvil.cellDirs();
                }
            };
            float temperature = anvil.getTemperature();
            MetalRenderer.render(metal, cells, anvil.getMaterial(), temperature, anvil.getScaleLevel(),
                    poseStack, buffer, packedLight, level, p -> anvil.shownPos(p, now / 20.0F), ghost, fader);
        }
        // инструменты сцены ковки — после металла, чтобы заготовка их не перекрывала
        AnvilStationBehavior.renderInWorld(anvil.getBlockPos(), poseStack, buffer, packedLight);
        poseStack.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(SmithingAnvilBlockEntity anvil) {
        BlockPos pos = anvil.getBlockPos();
        return new AABB(pos).expandTowards(0, 0.5, 0);
    }

    // ---------- Готовая деталь ----------

    /** @param heatBoost сколько градусов добавить к температуре детали (жар перехода «поковка → деталь») */
    private void renderResult(ItemStack stack, Level level, BlockPos pos, float heatBoost, PoseStack poseStack,
                              MultiBufferSource buffer, int light) {
        // деталь лежит ровно там, где её ковали: пиксель (u, v) иконки → клетка (15 − u + dx, 15 − v + dz),
        // dx, dz — сдвиг детали к центру наковальни
        poseStack.pushPose();
        float s = (float) AnvilGeometry.GRID_SCALE;
        int[] shift = com.immersivesmithing.smithing.ToolParts.centerShift(level, stack);
        poseStack.translate(0.5 + shift[0] * AnvilGeometry.VOXEL, SURFACE + s * 0.5 / 16.0, 0.5 + shift[1] * AnvilGeometry.VOXEL);
        poseStack.scale(s, s, s);
        poseStack.mulPose(Axis.YP.rotationDegrees(180)); // +X иконки → −X сетки
        poseStack.mulPose(Axis.XP.rotationDegrees(-90)); // верх иконки → +Z, лицевая сторона → вверх
        MetalRenderer.renderPart(stack, Heat.of(stack, level) + heatBoost, com.immersivesmithing.smithing.Scale.level(stack),
                poseStack, buffer, light, level, (int) pos.asLong());
        poseStack.popPose();
    }

    /**
     * Сварочный пакет на наковальне: иконка пакета (1 пиксель = 1 клетка сетки), серединой видимой части — в
     * середине клеток прокованной пластины (там, куда приходятся удары).
     */
    private void renderPacket(SmithingAnvilBlockEntity anvil, Metal metal, Level level, PoseStack poseStack,
                              MultiBufferSource buffer, int light) {
        ItemStack packet = new ItemStack(anvil.getMaterial());
        int[] d = packetShift(metal, packet);
        int dx = d[0], dz = d[1];
        float s = (float) AnvilGeometry.GRID_SCALE;
        poseStack.pushPose();
        poseStack.translate(0.5 + dx * AnvilGeometry.VOXEL, SURFACE + s * 0.5 / 16.0, 0.5 + dz * AnvilGeometry.VOXEL);
        poseStack.scale(s, s, s);
        poseStack.mulPose(Axis.YP.rotationDegrees(180)); // +X иконки → −X сетки
        poseStack.mulPose(Axis.XP.rotationDegrees(-90)); // верх иконки → +Z, лицевая сторона → вверх
        MetalRenderer.renderPart(packet, anvil.getTemperature(), anvil.getScaleLevel(), poseStack, buffer, light, level,
                (int) anvil.getBlockPos().asLong());
        poseStack.popPose();
    }

    /**
     * Сдвиг иконки пакета по сетке {dx, dz} (целые клетки): пиксель (u, v) иконки ложится на клетку
     * (15 − u + dx, 15 − v + dz); середина видимой части — в середине клеток пластины metal.
     */
    private static int[] packetShift(Metal metal, ItemStack packet) {
        int x0 = 99, z0 = 99, x1 = -1, z1 = -1;
        for (Metal.Px p : metal.pixels()) {
            x0 = Math.min(x0, p.cellX());
            z0 = Math.min(z0, p.cellZ());
            x1 = Math.max(x1, p.cellX());
            z1 = Math.max(z1, p.cellZ());
        }
        float mx = x1 < 0 ? 7.5F : (x0 + x1) / 2.0F, mz = z1 < 0 ? 7.5F : (z0 + z1) / 2.0F;
        float[] b = VesselRenderer.bounds(packet);
        float uc = ((b[0] + b[1]) / 2 + 0.5F) * 16 - 0.5F, vc = (0.5F - (b[2] + b[3]) / 2) * 16 - 0.5F;
        return new int[]{Math.round(mx - (15 - uc)), Math.round(mz - (15 - vc))};
    }

    /** Металл по пикселям иконки пакета, лежащего на сетке со сдвигом packetShift — для волны «пакет → пластина». */
    private static Metal packetMetal(Metal plate, ItemStack packet) {
        int[] d = packetShift(plate, packet);
        List<Integer> cells = new ArrayList<>();
        for (float[] p : VesselRenderer.opaquePixels(packet)) {
            int u = Math.round((p[0] + 0.5F) * 16 - 0.5F), v = Math.round((0.5F - p[1]) * 16 - 0.5F);
            int cx = 15 - u + d[0], cz = 15 - v + d[1];
            if (cx >= 0 && cx < 16 && cz >= 0 && cz < 16) cells.add(cx + cz * 16);
        }
        return cells.isEmpty() ? plate : Metal.fromCells(cells);
    }

    /**
     * Переход «поковка → деталь». Сначала поковка мягко разгорается, затем вдоль неё от края до края проходит
     * раскалённая волна: перед фронтом — металл поковки, за ним — готовая деталь; на самом фронте — яркая
     * бело-жёлтая полоса, с неё сыплются искры. Деталь за волной ещё миг пышет жаром и остывает до своей температуры.
     */
    private void renderFade(SmithingAnvilBlockEntity anvil, SmithingAnvilBlockEntity.CompletionFade fade,
                            ItemStack result, Level level, float partialTick, PoseStack poseStack,
                            MultiBufferSource buffer, int light) {
        float t = Mth.clamp((level.getGameTime() - fade.startTick() + partialTick)
                / SmithingAnvilBlockEntity.FADE_TICKS, 0.0F, 1.0F);
        // прокованный сварочный пакет: перед волной — сам пакет (по пикселям его иконки, как он лежал)
        if (com.immersivesmithing.smithing.Blanks.isUnforgedPlate(fade.material())) {
            fade = new SmithingAnvilBlockEntity.CompletionFade(packetMetal(fade.metal(), new ItemStack(fade.material())),
                    fade.material(), fade.startTick());
        }
        List<Integer> cells = new ArrayList<>();
        int minX = 15, maxX = 0;
        for (Metal.Px p : fade.metal().pixels()) {
            int cx = Mth.clamp(p.cellX(), 0, 15);
            cells.add(cx + Mth.clamp(p.cellZ(), 0, 15) * 16);
            minX = Math.min(minX, cx);
            maxX = Math.max(maxX, cx);
        }
        // разгорание поковки перед волной
        float glowUp = smooth(Mth.clamp(t / WAVE_START, 0, 1));
        // волна: фронт идёт по X от края до края (с запасом, чтобы полоса въезжала и уезжала плавно)
        float w = smooth(Mth.clamp((t - WAVE_START) / (WAVE_END - WAVE_START), 0, 1));
        float front = Mth.lerp(w, minX - BAND, maxX + 1 + BAND);
        float base = Heat.of(result, level);

        // деталь — сразу целиком, под металлом; за волной она ещё раскалена жарче и плавно остывает
        float afterglow = (1 - Mth.clamp((t - WAVE_START) / (1 - WAVE_START), 0, 1));
        renderResult(result, level, BlockPos.ZERO, HeatVisuals.ENABLED ? glowUp * afterglow * 140 : 0, poseStack, buffer, light);

        float[] metalAlpha = new float[16];
        float[] band = new float[16];
        for (int x = 0; x < 16; x++) {
            float centre = x + 0.5F;
            // впереди фронта металл поковки непрозрачен, позади — растаял, открыв деталь
            metalAlpha[x] = smooth(Mth.clamp((centre - front) / 1.2F + 0.5F, 0, 1));
            band[x] = w > 0 && w < 1 ? smooth(Mth.clamp(1 - Math.abs(centre - front) / BAND, 0, 1)) : 0;
        }
        // металл чуть крупнее детали — без мерцания совпадающих граней
        poseStack.pushPose();
        poseStack.translate(0.5, SURFACE, 0.5);
        poseStack.scale(1.004F, 1.02F, 1.004F);
        poseStack.translate(-0.5, -SURFACE, -0.5);
        MetalRenderer.render(fade.metal(), cells, fade.material(), base + (HeatVisuals.ENABLED ? glowUp * 140 : 0), 0,
                poseStack, buffer, light, level, null, 0, columnFader(metalAlpha));
        // полоса на фронте волны: тот же металл, раскалённый добела, поверх
        poseStack.translate(0.5, SURFACE, 0.5);
        poseStack.scale(1.004F, 1.03F, 1.004F);
        poseStack.translate(-0.5, -SURFACE, -0.5);
        // (старая наработка нагрева — по стадиям пока не включена)
        if (HeatVisuals.ENABLED) {
            MetalRenderer.render(fade.metal(), cells, fade.material(), Math.max(base, 1000) + 380, 0,
                    poseStack, buffer, light, level, null, 0, columnFader(band));
        }
        poseStack.popPose();

        if (w > 0 && w < 1) waveSparks(anvil, fade, front, level);
    }

    /** Металл исчезает и проявляется столбцами клеток по X. */
    private static MetalRenderer.Fader columnFader(float[] byX) {
        return new MetalRenderer.Fader() {
            @Override
            public float[] alphas(int[] occ) {
                float[] a = new float[256];
                for (int c = 0; c < 256; c++) a[c] = occ[c] >= 0 ? byX[c & 15] : 0;
                return a;
            }

            @Override
            public int[] lastSrc() {
                return null;
            }
        };
    }

    /** Искры с фронта волны — раз в тик, из клеток металла под полосой. */
    private static void waveSparks(SmithingAnvilBlockEntity anvil, SmithingAnvilBlockEntity.CompletionFade fade,
                                   float front, Level level) {
        long tick = level.getGameTime();
        if (anvil.fadeFxTick == tick) return;
        anvil.fadeFxTick = tick;
        int x = Mth.floor(front);
        List<Integer> zs = new ArrayList<>();
        for (Metal.Px p : fade.metal().pixels()) if (p.cellX() == x) zs.add(Mth.clamp(p.cellZ(), 0, 15));
        if (zs.isEmpty()) return;
        var random = level.getRandom();
        for (int i = 0; i < 2; i++) {
            int z = zs.get(random.nextInt(zs.size()));
            net.minecraft.world.phys.Vec3 at = AnvilGeometry.voxelCenterWorld(anvil.getBlockPos(), anvil.getFacing(), x, 1, z);
            level.addParticle(com.immersivesmithing.registry.ModParticles.spark(anvil.getAlloy()), at.x, at.y, at.z,
                    (random.nextDouble() - 0.5) * 0.08, 0.04 + random.nextDouble() * 0.06, (random.nextDouble() - 0.5) * 0.08);
        }
        if (random.nextInt(4) == 0) {
            int z = zs.get(random.nextInt(zs.size()));
            net.minecraft.world.phys.Vec3 at = AnvilGeometry.voxelCenterWorld(anvil.getBlockPos(), anvil.getFacing(), x, 1, z);
            level.addParticle(com.immersivesmithing.registry.ModParticles.flash(anvil.getAlloy()), at.x, at.y, at.z, 0, 0, 0);
        }
    }

    private static float smooth(float k) {
        return k * k * (3 - 2 * k);
    }

    /** Когда начинается волна (доля перехода) — до неё поковка разгорается; когда фронт доходит до конца. */
    private static final float WAVE_START = 0.22F, WAVE_END = 0.85F;
    /** Полуширина раскалённой полосы на фронте, клеток. */
    private static final float BAND = 2.2F;

    // ---------- Текстура металла (для пыли и старых неровностей на круге) ----------

    record MetalTexture(TextureAtlasSprite sprite, boolean tiled) {}

    static MetalTexture metalTexture(ItemRenderer itemRenderer, Item material, Level level) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(material);
        boolean own = key.getNamespace().equals("minecraft") || key.getNamespace().equals(ImmersiveSmithing.MODID);
        String path = "block/workpiece/" + (own ? "" : key.getNamespace() + "/") + key.getPath();
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(ImmersiveSmithing.id(path));
        if (!sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
            return new MetalTexture(sprite, true);
        }
        return new MetalTexture(itemRenderer.getModel(new ItemStack(material), level, null, 0).getParticleIcon(), false);
    }

    // ---------- Мусор ----------

    /**
     * Мусор на рабочей поверхности — плоские кусочки в пиксель-полпикселя (окалина на наковальне). Положение i-го кусочка задаёт хеш (seed, i). Координаты — доли блока, локально.
     */
    static void renderDebris(PoseStack poseStack, VertexConsumer vc, long seed, int count, TextureAtlasSprite sprite,
                             float x0, float x1, float z0, float z1, float y, int light, int shade) {
        renderDebris(poseStack, vc, seed, count, sprite, x0, x1, z0, z1, y, light, shade, 1.0F / 32);
    }

    /** @param unit размер чешуйки (крупная — вдвое больше), в блоках */
    static void renderDebris(PoseStack poseStack, VertexConsumer vc, long seed, int count, TextureAtlasSprite sprite,
                             float x0, float x1, float z0, float z1, float y, int light, int shade, float unit) {
        PoseStack.Pose pose = poseStack.last();
        for (int i = 0; i < count; i++) {
            long h = flakeHash((int) seed, (int) (seed >>> 32), i, Direction.UP);
            float size = ((h >>> 8 & 3) == 0 ? 2 : 1) * unit;
            float fx = (h & 0xFF) / 255.0F, fz = (h >>> 10 & 0xFF) / 255.0F;
            float x = Mth.lerp(fx, x0, x1 - size), z = Mth.lerp(fz, z0, z1 - size);
            int px = (int) (h >>> 20 & 15), py = (int) (h >>> 24 & 15);
            float u = Mth.lerp((px + 0.5F) / 16f, sprite.getU0(), sprite.getU1());
            float v = Mth.lerp((py + 0.5F) / 16f, sprite.getV0(), sprite.getV1());
            int c = Mth.clamp(shade + (int) (h >>> 28 & 31) - 16, 0, 255);
            float[][] q = {{x, z}, {x, z + size}, {x + size, z + size}, {x + size, z}};
            for (float[] p : q) {
                vc.addVertex(pose, p[0], y, p[1]).setColor(c, c, c, 255).setUv(u, v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
            }
        }
    }

    private static long flakeHash(int x, int y, int z, Direction dir) {
        long h = x * 73856093L ^ y * 19349663L ^ z * 83492791L ^ (dir.ordinal() + 1) * 2654435761L;
        h ^= h >>> 13;
        h *= 0x5bd1e995L;
        h ^= h >>> 15;
        return h & 0x7FFFFFFFFFFFL;
    }

    // ---------- Свечение ----------

    /**
     * Вариация свечения пикселя: {множитель красного, множитель зелёного и синего, множитель прозрачности}.
     * У каждого пикселя своя фаза и скорость — металл слегка переливается.
     */
    public static float[] glowVariation(int x, int y, int z, int face, float time) {
        int h = (x * 73856093) ^ (y * 19349663) ^ (z * 83492791) ^ (face * 0x9E3779B9);
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        float r1 = (h & 0xFF) / 255.0F, r2 = ((h >>> 8) & 0xFF) / 255.0F, r3 = ((h >>> 16) & 0xFF) / 255.0F;
        float wave = Mth.sin(time * (1.2F + r3 * 1.6F) + r1 * Mth.TWO_PI);
        float warm = (r2 - 0.5F) * 0.09F + wave * 0.04F;
        float bright = 1.0F + (r1 - 0.5F) * 0.07F + wave * 0.05F;
        return new float[]{bright * (1 + warm * 0.3F), bright * (1 - warm), 0.94F + wave * 0.06F};
    }
}
