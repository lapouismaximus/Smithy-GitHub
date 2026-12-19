package com.immersivesmithing.client;

import com.immersivesmithing.client.render.CrucibleVisuals;
import com.immersivesmithing.client.armor.GlovesRenderer;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.item.SmithingTongsItem;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.TwoHanded;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Тигель в клещах несут двумя руками: клещи раскрыты (две половинки — ручка с губкой с другой стороны, как у
 * ножниц — развёрнуты вокруг шарнира, пикселя (10, 6) текстуры), лежат плашмя на уровне рук губками вперёд, по ручке
 * в каждой руке; губки обхватывают подставку тигля (сужение 7 × 7 под плитой дна). Клещи — объёмная иконка своей
 * текстуры {@code item/smithing_tongs}: пиксель — брусок; где половинки перекрываются, металл перекрывает дерево,
 * пиксель шарнира — общий и стоит ровно. Тигель — в натуральную величину.
 * <p>
 * Координаты «рамки» — пиксели мира (1/16 блока): клещи в плоскости y = 0, вперёд — −Z, начало — середина между
 * хватами ручек.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class TongsCarry {
    private TongsCarry() {}

    private static final ResourceLocation TEXTURE = ImmersiveSmithing.id("item/smithing_tongs");
    private static final ResourceLocation TEXTURE_FILE = ImmersiveSmithing.id("textures/item/smithing_tongs.png");
    /** Пиксель текстуры клещей — столько пикселей мира. */
    private static final float S = 1.25F;
    /** Насколько каждая половинка развёрнута от шарнира, градусы. */
    private static final float OPEN = 42.0F;
    /** Шарнир — пиксель (10, 6) текстуры. */
    private static final int PIVOT_U = 10, PIVOT_V = 6;
    /** Тигель вдоль губок: от середины губок к кончикам, пиксели мира (подобрано: укус в подставку ≤ ½ пикселя). */
    private static final float CRUCIBLE_DZ = -2.75F;
    /** Низ тигля относительно плоскости клещей: губки (толщиной S) — на высоте подставки (0..1,5). */
    private static final float CRUCIBLE_Y = -0.75F;
    /** Хваты: в 2 пикселях текстуры от конца каждой ручки. */
    private static final float[][] GRIPS = {{3.4F, 11.4F, 3, 11}, {5.4F, 13.2F, 5, 13}};

    private static final float SQ = (float) Math.sqrt(2);
    private static final float PA = ((PIVOT_U + 0.5F - 8) - (PIVOT_V + 0.5F - 8)) / SQ;
    private static final float PC = ((PIVOT_U + 0.5F - 8) + (PIVOT_V + 0.5F - 8)) / SQ;
    private static final float CUT = 0.5F / SQ;

    /** Брусок пикселя: 4 угла {x, z} по кругу, тексель (u, v), металл ли, растяжение по краям. */
    private record Voxel(float[][] corners, int u, int v, boolean metal, int side, float cx, float cz) {}

    private static List<Voxel> voxels;
    /** Середина подставки тигля {x, z} в рамке; разнос хватов (половина), пиксели мира. */
    private static float crucibleX, crucibleZ, gripHalf;

    // ---------- Кто несёт ----------

    /** Тигель в руках держат за боковые стенки: кулак (4 пикселя) — вплотную к стенке (стенки — ±4 от середины). */
    private static final float POT_HALF = 6.0F;
    /** Высота, на которой руки держат стенки тигля (середина стенки — 2..7,5). */
    private static final float POT_GRIP_Y = 4.75F;

    /**
     * Ноша сущности. Пока её рисуют от третьего лица, предмет из руки на время снят (чтобы ванильный слой не рисовал
     * его в руке) — тогда ноша берётся из запомненного.
     */
    public static TwoHanded.Kind kindFor(LivingEntity entity) {
        if (entity != null && entity == hiddenFor) return TwoHanded.of(hidden);
        return TwoHanded.of(entity);
    }

    /** Насколько руки сведены внутрь (радианы; меньше нуля — разведены), чтобы кисти пришлись на ручки или стенки. */
    public static float handYaw(TwoHanded.Kind kind) {
        build();
        float half = kind == TwoHanded.Kind.POT ? POT_HALF : gripHalf;
        // кисть — в 10 пикселях от плеча (плечо — в 5 пикселях от середины тела)
        return (float) Math.asin(Mth.clamp((5 - half) / 9.85F, -1, 1));
    }

    // ---------- Геометрия ----------

    private static float[] axes(float u, float v) {
        float a = u - 8, b = v - 8;
        return new float[]{(a - b) / SQ, (a + b) / SQ};
    }

    private static int armOf(int u, int v) {
        if (u == PIVOT_U && v == PIVOT_V) return 0;
        float[] x = axes(u + 0.5F, v + 0.5F);
        if (x[0] < PA) return x[1] < CUT ? -1 : 1;
        return x[1] > CUT ? -1 : 1;
    }

    /** Точка текстуры (u, v) на половинке side (0 — не поворачивать) → {x, z} рамки (до сдвига к хватам). */
    private static float[] toFrame(float u, float v, int side, float open) {
        float[] x = axes(u, v);
        float along = x[0], across = x[1];
        if (side != 0) {
            double phi = Math.toRadians(-side * open);
            float dl = along - PA, dc = across - PC;
            along = PA + (float) (dl * Math.cos(phi) - dc * Math.sin(phi));
            across = PC + (float) (dl * Math.sin(phi) + dc * Math.cos(phi));
        }
        return new float[]{across * S, -along * S};
    }

    private static boolean inQuad(float x, float z, float[][] cs) {
        int sg = 0;
        for (int i = 0; i < 4; i++) {
            float[] a = cs[i], b = cs[(i + 1) % 4];
            float cr = (b[0] - a[0]) * (z - a[1]) - (b[1] - a[1]) * (x - a[0]);
            if (Math.abs(cr) < 1e-6F) continue;
            int sn = cr > 0 ? 1 : -1;
            if (sg == 0) sg = sn;
            else if (sn != sg) return false;
        }
        return true;
    }

    /** Накрыт ли брусок другим (середина или середины пути к углам — внутри другого). */
    private static boolean covered(Voxel v, Voxel other) {
        if (inQuad(v.cx, v.cz, other.corners)) return true;
        for (float[] c : v.corners) if (inQuad((v.cx + c[0]) / 2, (v.cz + c[1]) / 2, other.corners)) return true;
        return false;
    }

    private static synchronized void build() {
        if (voxels != null) return;
        Model m = model(Math.round(OPEN));
        voxels = m.voxels;
        gripHalf = m.gripHalf;
        crucibleX = m.crucibleX;
        crucibleZ = m.crucibleZ;
    }

    /**
     * Клещи, раскрытые на угол open: бруски, разнос хватов, где тигель; tipX, tipZ — середина между губками у
     * самых кончиков, tipGap — просвет между ними там (пиксели мира).
     */
    private record Model(List<Voxel> voxels, float gripHalf, float crucibleX, float crucibleZ,
                         float tipX, float tipZ, float tipGap) {}

    private static final java.util.Map<Integer, Model> MODELS = new java.util.HashMap<>();
    private static int[] rgba;

    private static synchronized Model model(int open) {
        return MODELS.computeIfAbsent(open, TongsCarry::make);
    }

    private static Model make(int openDeg) {
        float open = openDeg;
        if (rgba == null) {
            rgba = new int[256];
            try (var in = Minecraft.getInstance().getResourceManager().open(TEXTURE_FILE); NativeImage img = NativeImage.read(in)) {
                for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) rgba[u + v * 16] = img.getPixelRGBA(u * img.getWidth() / 16, v * img.getHeight() / 16);
            } catch (Exception e) {
                ImmersiveSmithing.LOGGER.warn("Tongs texture not readable for the carry model", e);
            }
        }
        List<Voxel> all = new ArrayList<>();
        for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) {
            int c = rgba[u + v * 16];
            if ((c >>> 24) < 10) continue;
            int r = c & 255, g = c >> 8 & 255, b = c >> 16 & 255; // NativeImage — ABGR
            boolean metal = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 25;
            int side = armOf(u, v);
            float[][] cs;
            if (side == 0) {
                // шарнир — общий, стоит ровно (повёрнут на 45° к сетке текстуры)
                float[] m = toFrame(u + 0.5F, v + 0.5F, 0, open);
                float h = S / 2;
                cs = new float[][]{{m[0] - h, m[1] - h}, {m[0] + h, m[1] - h}, {m[0] + h, m[1] + h}, {m[0] - h, m[1] + h}};
            } else {
                cs = new float[][]{toFrame(u, v, side, open), toFrame(u + 1, v, side, open),
                        toFrame(u + 1, v + 1, side, open), toFrame(u, v + 1, side, open)};
            }
            float cx = (cs[0][0] + cs[1][0] + cs[2][0] + cs[3][0]) / 4, cz = (cs[0][1] + cs[1][1] + cs[2][1] + cs[3][1]) / 4;
            all.add(new Voxel(cs, u, v, metal, side, cx, cz));
        }
        // перекрытия у шарнира: шарнир накрывает всё; из двух половинок металл перекрывает дерево, одинаковые — половинка −1
        List<Voxel> kept = new ArrayList<>();
        for (Voxel vx : all) {
            boolean hidden = false;
            if (vx.side != 0) {
                for (Voxel o : all) {
                    if (o == vx || Math.abs(o.cx - vx.cx) > 2 * S || Math.abs(o.cz - vx.cz) > 2 * S) continue;
                    boolean wins = o.side == 0 || (o.side == -vx.side
                            && ((o.metal && !vx.metal) || (o.metal == vx.metal && vx.side == 1)));
                    if (wins && covered(vx, o)) {
                        hidden = true;
                        break;
                    }
                }
            }
            if (!hidden) kept.add(vx);
        }
        // хваты и сдвиг рамки: начало — середина между хватами
        float[] ga = toFrame(GRIPS[0][0], GRIPS[0][1], armOf((int) GRIPS[0][2], (int) GRIPS[0][3]), open);
        float[] gb = toFrame(GRIPS[1][0], GRIPS[1][1], armOf((int) GRIPS[1][2], (int) GRIPS[1][3]), open);
        float ox = (ga[0] + gb[0]) / 2, oz = (ga[1] + gb[1]) / 2;
        float gripHalf = Math.abs(ga[0] - gb[0]) / 2;
        List<Voxel> shifted = new ArrayList<>();
        for (Voxel vx : kept) {
            float[][] cs = new float[4][];
            for (int i = 0; i < 4; i++) cs[i] = new float[]{vx.corners[i][0] - ox, vx.corners[i][1] - oz};
            shifted.add(new Voxel(cs, vx.u, vx.v, vx.metal, vx.side, vx.cx - ox, vx.cz - oz));
        }
        // тигель: посередине губок по глубине (со сдвигом к кончикам), по ширине — посередине между их внутренними краями
        float mz = 0;
        int n = 0;
        List<float[]> jaw = new ArrayList<>();
        for (Voxel vx : shifted) {
            if (vx.side == 0 || axes(vx.u + 0.5F, vx.v + 0.5F)[0] <= PA + 1) continue;
            for (float[] c : vx.corners) {
                jaw.add(new float[]{c[0], c[1], vx.side});
                mz += c[1];
                n++;
            }
        }
        float crucibleZ = (n > 0 ? mz / n : -20) + CRUCIBLE_DZ;
        float[] cr = between(jaw, crucibleZ, 3.5F);
        // кончики губок: самая дальняя вперёд точка, середина просвета — на полпикселя текстуры глубже
        float minZ = 1e9F;
        for (float[] q : jaw) minZ = Math.min(minZ, q[1]);
        float tipZ = minZ + S * 0.6F;
        float[] tip = between(jaw, tipZ, S * 0.5F);
        return new Model(shifted, gripHalf, cr[0], crucibleZ, tip[0], tipZ, tip[1]);
    }

    /** Середина и ширина просвета между губками на глубине z (точки в полосе ±window): {x, просвет}. */
    private static float[] between(List<float[]> jaw, float z, float window) {
        float inL = -1e9F, inR = 1e9F;
        for (float[] q : jaw) {
            if (q[1] < z - window || q[1] > z + window) continue;
            if (q[2] > 0) inL = Math.max(inL, q[0]);
            else inR = Math.min(inR, q[0]);
        }
        if (inL < -1e8F || inR > 1e8F) return new float[]{0, 0};
        return new float[]{(inL + inR) / 2, inR - inL};
    }

    /** Пиксель текстуры клещей — столько пикселей мира у модели раскрытых клещей. */
    public static float texel() {
        return S;
    }

    /**
     * Клещи, раскрытые ровно настолько, чтобы губки обхватили предмет шириной gap (пиксели мира) у самых
     * кончиков. pose — пиксели мира, начало — середина между кончиками губок, вперёд (к губкам) — −Z, клещи
     * плашмя в плоскости y = 0. Возвращает, где хват ручек: {x, y, z} в той же рамке.
     */
    public static Vector3f renderGripping(PoseStack pose, MultiBufferSource buffers, int light, float gap) {
        Model m = model(0);
        for (int a = 0; a <= 45 && m.tipGap < gap; a++) m = model(a);
        pose.pushPose();
        pose.translate(-m.tipX, 0, -m.tipZ);
        renderVoxels(pose, buffers, light, m.voxels);
        pose.popPose();
        return new Vector3f(-m.tipX, 0, -m.tipZ); // хваты — начало модели
    }

    private static void renderVoxels(PoseStack pose, MultiBufferSource buffers, int light, List<Voxel> list) {
        TextureAtlasSprite sp = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(TEXTURE);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        PoseStack.Pose p = pose.last();
        for (Voxel vx : list) {
            // металл чуть больше дерева: на краях перекрытия сверху всегда металл
            float grow = vx.metal ? 0.03F : 0;
            float[][] cs = new float[4][];
            for (int i = 0; i < 4; i++) {
                float dx = vx.corners[i][0] - vx.cx, dz = vx.corners[i][1] - vx.cz;
                float ln = (float) Math.sqrt(dx * dx + dz * dz), k = ln > 0 ? (ln + grow) / ln : 1;
                cs[i] = new float[]{vx.cx + dx * k, vx.cz + dz * k};
            }
            box(vc, p, sp, cs, -S / 2 - grow, S / 2 + grow, vx.u, vx.v, light);
        }
    }

    // ---------- Отрисовка рамки ----------

    /**
     * Ноша в рамке: pose — в пикселях мира, начало — середина между кистями, вперёд — −Z. Клещи с тиглем на губках
     * или тигель, который держат за боковые стенки.
     */
    public static void renderFrame(PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack) {
        build();
        Minecraft mc = Minecraft.getInstance();
        if (TwoHanded.of(stack) == TwoHanded.Kind.POT) {
            pose.pushPose();
            pose.translate(-8, -POT_GRIP_Y, -8);
            renderPot(pose, buffers, light, stack);
            pose.popPose();
            return;
        }
        ItemStack tongs = stack;
        renderVoxels(pose, buffers, light, voxels);
        ItemStack held = SmithingTongsItem.getHeld(tongs);
        if (held.isEmpty() || mc.level == null) return;
        pose.pushPose();
        pose.translate(crucibleX - 8, CRUCIBLE_Y, crucibleZ - 8); // модель тигля — X/Z 0..16, подставка — от 0
        renderPot(pose, buffers, light, held);
        pose.popPose();
    }

    /** Тигель с крышкой, носиком вперёд (pose — угол его блока, пиксели). */
    private static void renderPot(PoseStack pose, MultiBufferSource buffers, int light, ItemStack pot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (SmithingForgeBlockEntity.isRawCrucible(pot)) {
            CrucibleVisuals.renderRaw(pose, buffers, light, pot);
        } else {
            float t = Heat.of(pot, mc.level);
            CrucibleVisuals.render(pose, buffers, light, Crucible.settle(Crucible.of(pot), t), t, Crucible.isQuartz(pot));
        }
    }

    /** Брусок пикселя клещей: верх, низ и четыре бока, все грани — тем же текселем (u, v). */
    private static void box(VertexConsumer vc, PoseStack.Pose p, TextureAtlasSprite sp, float[][] cs, float y0, float y1,
                            int u, int v, int light) {
        float u0 = sp.getU((u + 0.15F) / 16), u1 = sp.getU((u + 0.85F) / 16), v0 = sp.getV((v + 0.15F) / 16), v1 = sp.getV((v + 0.85F) / 16);
        quad(vc, p, cs[0][0], y1, cs[0][1], cs[1][0], y1, cs[1][1], cs[2][0], y1, cs[2][1], cs[3][0], y1, cs[3][1], 0, 1, 0, u0, v0, u1, v1, light);
        quad(vc, p, cs[3][0], y0, cs[3][1], cs[2][0], y0, cs[2][1], cs[1][0], y0, cs[1][1], cs[0][0], y0, cs[0][1], 0, -1, 0, u0, v0, u1, v1, light);
        for (int i = 0; i < 4; i++) {
            float[] a = cs[i], b = cs[(i + 1) % 4];
            float nx = b[1] - a[1], nz = -(b[0] - a[0]), ln = (float) Math.sqrt(nx * nx + nz * nz);
            if (ln < 1e-6F) continue;
            nx /= ln;
            nz /= ln;
            // наружу — от середины бруска
            float mx = (a[0] + b[0]) / 2 - (cs[0][0] + cs[2][0]) / 2, mz = (a[1] + b[1]) / 2 - (cs[0][1] + cs[2][1]) / 2;
            if (nx * mx + nz * mz < 0) {
                nx = -nx;
                nz = -nz;
            }
            quad(vc, p, a[0], y0, a[1], b[0], y0, b[1], b[0], y1, b[1], a[0], y1, a[1], nx, 0, nz, u0, v0, u1, v1, light);
        }
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose p, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz,
                             float u0, float v0, float u1, float v1, int light) {
        vert(vc, p, ax, ay, az, u0, v1, nx, ny, nz, light);
        vert(vc, p, bx, by, bz, u1, v1, nx, ny, nz, light);
        vert(vc, p, cx, cy, cz, u1, v0, nx, ny, nz, light);
        vert(vc, p, dx, dy, dz, u0, v0, nx, ny, nz, light);
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float u, float v, float nx, float ny,
                             float nz, int light) {
        vc.addVertex(p, x, y, z).setColor(1.0F, 1.0F, 1.0F, 1.0F).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, nx, ny, nz);
    }

    // ---------- От третьего лица ----------

    /** Плечо — на высоте 22 пикселей, кисть — в 10 пикселях от плеча; руки вытянуты вперёд (поза TongsCarryPose). */
    public static final float ARM_PITCH = -1.4F;

    /** Снятая на время отрисовки игрока ноша (ванильный слой «предмет в руке» её не рисует) и чья она. */
    private static ItemStack hidden = ItemStack.EMPTY;
    private static LivingEntity hiddenFor;

    /** Поза рук уже выбрана (по предмету в руке) — теперь предмет снимаем, чтобы слой руки его не рисовал. */
    @SubscribeEvent
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        var player = event.getEntity();
        if (TwoHanded.of(player) == TwoHanded.Kind.NONE) return;
        hidden = player.getMainHandItem();
        hiddenFor = player;
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Post event) {
        var player = event.getEntity();
        if (player != hiddenFor) return;
        ItemStack stack = hidden;
        // вернуть предмет в руку
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stack);
        hidden = ItemStack.EMPTY;
        hiddenFor = null;
        TwoHanded.Kind kind = TwoHanded.of(stack);
        float pt = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        float body = Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot);
        // кисть при позе рук: вниз на 10·cos, вперёд на 10·sin (по наклону руки)
        float down = (float) (10 * Math.cos(ARM_PITCH)), fwd = (float) (-10 * Math.sin(ARM_PITCH) * Math.cos(handYaw(kind)));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - body));
        if (player.isCrouching()) pose.translate(0, -0.2, 0);
        pose.translate(0, (22 - down) / 16.0, -fwd / 16.0);
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
        renderFrame(pose, event.getMultiBufferSource(), event.getPackedLight(), stack);
        pose.popPose();
    }

    // ---------- От первого лица ----------

    /** Как смотрит камера на клещи (на превью — сверху под 27°): клещи ниже глаз и впереди, пиксели мира. */
    private static final float VIEW_PITCH = 27.0F, EYE_DROP = 9.5F, EYE_AHEAD = 6.5F;
    /** Плечо относительно хватов (пиксели мира), длина руки до кулака. */
    private static final float SHOULDER_X = 6.0F, SHOULDER_UP = 2.0F, SHOULDER_BACK = 8.0F, REACH = 9.0F;

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        // в сцене наковальни молот, клещи и руки рисует сама сцена — ванильный предмет в руке на замахе лезет в камеру
        if (com.immersivesmithing.client.scene.AnvilStationBehavior.isOpen()) {
            event.setCanceled(true);
            return;
        }
        TwoHanded.Kind kind = TwoHanded.of(mc.player);
        if (mc.player == null || kind == TwoHanded.Kind.NONE) return;
        event.setCanceled(true); // обе руки заняты клещами — рисуем их сами, вторая рука ничего не держит
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        build();
        pose.pushPose();
        // переключились на тигель — он поднимается снизу, как обычный предмет (ванильный сдвиг −0,6 × прогресс)
        // пока ваниль опускает прежний предмет (в событии — ещё он), тигель ждёт внизу: только подъём, без опускания
        float equip = ItemStack.isSameItem(event.getItemStack(), mc.player.getMainHandItem()) ? event.getEquipProgress() : 1;
        pose.translate(0, -0.6F * equip * (2 - equip), 0);
        pose.mulPose(Axis.XP.rotationDegrees(VIEW_PITCH));
        pose.translate(0, -EYE_DROP / 16.0, -EYE_AHEAD / 16.0);
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F);
        renderFrame(pose, buffers, light, mc.player.getMainHandItem());
        // руки: от плеча к своей ручке, кулак — на хвате
        float half = kind == TwoHanded.Kind.POT ? POT_HALF : gripHalf;
        for (int s = -1; s <= 1; s += 2) renderArm(pose, buffers, light, mc.player, s, half);
        pose.popPose();
    }

    /** Рука игрока (с рукавом) от плеча к хвату на стороне s (−1 — слева, +1 — справа). */
    private static void renderArm(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, int s,
                                  float half) {
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return;
        PlayerModel<AbstractClientPlayer> model = renderer.getModel();
        Vector3f grip = new Vector3f(s * half, 0, 0);
        Vector3f shoulder = new Vector3f(s * SHOULDER_X, SHOULDER_UP, SHOULDER_BACK);
        Vector3f dir = new Vector3f(grip).sub(shoulder).normalize();
        Vector3f from = new Vector3f(grip).sub(new Vector3f(dir).mul(REACH));
        ModelPart arm = s > 0 ? model.rightArm : model.leftArm;
        ModelPart sleeve = s > 0 ? model.rightSleeve : model.leftSleeve;
        PartPose armPose = arm.storePose(), sleevePose = sleeve.storePose();
        arm.loadPose(PartPose.ZERO);
        sleeve.loadPose(PartPose.ZERO);
        pose.pushPose();
        pose.translate(from.x, from.y, from.z);
        // ось руки модели (+Y вниз по руке после зеркала) — по направлению к хвату
        pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, -1, 0), dir));
        pose.scale(16, 16, 16);
        pose.scale(-1, -1, 1);
        ResourceLocation skin = player.getSkin().texture();
        arm.render(pose, buffers.getBuffer(RenderType.entitySolid(skin)), light, OverlayTexture.NO_OVERLAY);
        if (player.isModelPartShown(s > 0 ? net.minecraft.world.entity.player.PlayerModelPart.RIGHT_SLEEVE
                : net.minecraft.world.entity.player.PlayerModelPart.LEFT_SLEEVE)) {
            sleeve.render(pose, buffers.getBuffer(RenderType.entityTranslucent(skin)), light, OverlayTexture.NO_OVERLAY);
        }
        if (GlovesRenderer.worn(player)) GlovesRenderer.renderOn(pose, buffers, light, arm, s > 0);
        pose.popPose();
        arm.loadPose(armPose);
        sleeve.loadPose(sleevePose);
    }
}
