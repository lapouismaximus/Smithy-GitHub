package com.immersivesmithing.client.scene;

import com.immersivesmithing.block.entity.AssemblyTableBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * Столкновения на верстаке сборки: предметы на столе не входят ни друг в друга, ни в декорации (подсвечник, линейка,
 * циркуль, нитки). Каждый предмет занимает свои непрозрачные пиксели иконки; предмет, легший позже, сдвигается
 * к ближайшему свободному месту (раньше легшие лежат, где лежали). Считается на клиенте — по текстурам — и кэшируется,
 * пока на столе ничего не поменялось.
 */
public final class TableCollision {
    private TableCollision() {}

    /** Чем занят стол на самом деле (пиксели сцены {x0, z0, x1, z1}) — модели декораций, а не зоны с запасом. */
    private static final float[][] DECOR = {
            {-15.0F, 9.0F, -9.0F, 15.0F},   // подсвечник
            {-0.8F, 12.4F, 8.8F, 15.2F},    // линейка
            {-7.4F, 13.1F, -1.6F, 14.5F},   // циркуль
            {12.1F, 12.5F, 15.3F, 15.5F},   // чернильница с пером (в углу за свитками)
            {7.1F, 6.0F, 15.3F, 13.7F}};    // свитки

    /** Непрозрачные пиксели иконки 16 × 16. */
    private static final Map<Item, boolean[]> MASKS = new HashMap<>();

    static boolean[] mask(ItemStack stack) {
        return MASKS.computeIfAbsent(stack.getItem(), item -> {
            boolean[] m = new boolean[256];
            var mc = Minecraft.getInstance();
            var sprite = mc.getItemRenderer().getModel(new ItemStack(item), mc.level, null, 0).getParticleIcon();
            int w = sprite.contents().width(), h = sprite.contents().height();
            boolean any = false;
            for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) {
                m[u + v * 16] = !sprite.contents().isTransparent(0, u * w / 16, v * h / 16);
                any |= m[u + v * 16];
            }
            if (!any) for (int v = 4; v < 12; v++) for (int u = 4; u < 12; u++) m[u + v * 16] = true;
            return m;
        });
    }

    /** Середина пикселя (u, v) иконки, лежащей серединой в (x, z), размером size: {x, z} сцены. */
    private static float px(float x, float size, int u) {
        return x - (u + 0.5F - 8) * size / 16; // +X иконки → −X сцены
    }

    private static float pz(float z, float size, int v) {
        return z + (8 - v - 0.5F) * size / 16; // верх иконки — от игрока
    }

    /** Пересекаются ли два предмета (по пикселям, с небольшим зазором). */
    static boolean overlaps(boolean[] a, float ax, float az, float as, boolean[] b, float bx, float bz, float bs) {
        float ha = as / 32, hb = bs / 32, reach = ha + hb - 0.05F;
        // грубо — по описанным квадратам
        if (Math.abs(ax - bx) > (as + bs) / 2 || Math.abs(az - bz) > (as + bs) / 2) return false;
        for (int i = 0; i < 256; i++) {
            if (!a[i]) continue;
            float x = px(ax, as, i % 16), z = pz(az, as, i / 16);
            // пиксели b, чьи квадраты могут задеть этот
            float fu = (bx - x) * 16 / bs + 8 - 0.5F, fv = 8 - 0.5F - (z - bz) * 16 / bs;
            int u0 = (int) Math.floor(fu - 1), v0 = (int) Math.floor(fv - 1);
            for (int v = v0; v <= v0 + 3; v++) for (int u = u0; u <= u0 + 3; u++) {
                if (u < 0 || u > 15 || v < 0 || v > 15 || !b[u + v * 16]) continue;
                if (Math.abs(px(bx, bs, u) - x) < reach && Math.abs(pz(bz, bs, v) - z) < reach) return true;
            }
        }
        return false;
    }

    /** Не задевает ли предмет декорации и не свисает ли за край столешницы. */
    static boolean freeOfDecor(boolean[] m, float x, float z, float size) {
        for (int i = 0; i < 256; i++) {
            if (!m[i]) continue;
            float cx = px(x, size, i % 16), cz = pz(z, size, i / 16), h = size / 32;
            if (cx - h < -16 || cx + h > 16 || cz - h < 0.2F || cz + h > 16) return false;
            for (float[] d : DECOR) {
                if (cx + h > d[0] && cx - h < d[2] && cz + h > d[1] && cz - h < d[3]) return false;
            }
        }
        return true;
    }

    private record Cache(String key, float[][] pos) {}

    private static final Map<AssemblyTableBlockEntity, Cache> CACHE = new java.util.WeakHashMap<>();

    /**
     * Где лежат предметы на самом деле (зоны 0..3 и середина {@link AssemblyTableBlockEntity#RESULT}): {x, z}
     * или null — пусто. Порядок — как легли; каждый следующий — в ближайшее свободное место от того, куда его положили.
     */
    public static float[][] resolve(AssemblyTableBlockEntity table, AssemblyScene.Layout layout) {
        int n = AssemblyTableBlockEntity.ZONES + 1;
        StringBuilder key = new StringBuilder(layout.name());
        float[][] want = new float[n][];
        for (int zone = 0; zone < n; zone++) {
            ItemStack s = table.get(zone);
            if (s.isEmpty()) {
                key.append("|-");
                continue;
            }
            want[zone] = AssemblyScene.pos(table, layout, zone);
            key.append('|').append(s.getItem()).append(':').append(want[zone][0]).append(',').append(want[zone][1])
                    .append('#').append(table.order(zone));
        }
        String k = key.toString();
        Cache c = CACHE.get(table);
        if (c != null && c.key.equals(k)) return c.pos;

        Integer[] byOrder = new Integer[n];
        for (int i = 0; i < n; i++) byOrder[i] = i;
        java.util.Arrays.sort(byOrder, (a, b) -> Long.compare(table.order(a), table.order(b)));
        float[][] out = new float[n][];
        for (int zone : byOrder) {
            if (want[zone] == null) continue;
            ItemStack s = table.get(zone);
            boolean[] m = mask(s);
            float size = AssemblyScene.iconSize(layout, zone);
            out[zone] = nearestFree(m, size, want[zone][0], want[zone][1], table, layout, out);
        }
        CACHE.put(table, new Cache(k, out));
        return out;
    }

    /** Ближайшая к (x, z) точка, где предмет никого не задевает (по спирали шагом в полпикселя). */
    private static float[] nearestFree(boolean[] m, float size, float x, float z, AssemblyTableBlockEntity table,
                                       AssemblyScene.Layout layout, float[][] placed) {
        if (fits(m, size, x, z, table, layout, placed)) return new float[]{x, z};
        for (float r = 0.5F; r <= 24; r += 0.5F) {
            int steps = Math.max(8, (int) (r * 6));
            float[] best = null;
            float bestD = Float.MAX_VALUE;
            for (int i = 0; i < steps; i++) {
                double a = i * Math.PI * 2 / steps;
                float cx = x + (float) Math.cos(a) * r, cz = z + (float) Math.sin(a) * r;
                if (!fits(m, size, cx, cz, table, layout, placed)) continue;
                float d = (cx - x) * (cx - x) + (cz - z) * (cz - z);
                if (d < bestD) {
                    bestD = d;
                    best = new float[]{cx, cz};
                }
            }
            if (best != null) return best;
        }
        return new float[]{x, z}; // места нет совсем — как положили
    }

    private static boolean fits(boolean[] m, float size, float x, float z, AssemblyTableBlockEntity table,
                                AssemblyScene.Layout layout, float[][] placed) {
        if (!freeOfDecor(m, x, z, size)) return false;
        for (int other = 0; other < placed.length; other++) {
            if (placed[other] == null) continue;
            if (overlaps(m, x, z, size, mask(table.get(other)), placed[other][0], placed[other][1],
                    AssemblyScene.iconSize(layout, other))) return false;
        }
        return true;
    }
}
