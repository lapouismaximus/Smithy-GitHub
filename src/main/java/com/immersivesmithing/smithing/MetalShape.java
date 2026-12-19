package com.immersivesmithing.smithing;

import java.util.Arrays;

/**
 * Металл как сплошной лист: из положений пикселей — какие клетки сетки заняты металлом. Пиксели двигаются
 * по-разному (полоса под молотом быстрее соседних), и между ними могут остаться щели в клетку или торчать
 * отдельные «нитки» — это выглядело как ткань. Поэтому:
 * <ul>
 *   <li>щель в клетку затягивается: пустая клетка с металлом с двух противоположных сторон (внутри формы детали)
 *       или с трёх сторон — заполняется;</li>
 *   <li>обтрёпанные концы убираются: клетка вне формы, у которой рядом по грани не больше одной клетки металла,
 *       не рисуется.</li>
 * </ul>
 * Когда деталь выкована, все пиксели в своих клетках — лист ровно по форме детали.
 */
public final class MetalShape {
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private MetalShape() {}

    /**
     * @param xs, zs положения пикселей (в клетках)
     * @param src    тексель заготовки каждого пикселя (его цвет)
     * @param shape  клетки формы детали (может быть пустым)
     * @return для каждой клетки (x + z·16) — тексель металла в ней или −1, если металла нет
     */
    public static int[] raster(float[] xs, float[] zs, int[] src, boolean[] shape) {
        int[] occ = new int[256];
        Arrays.fill(occ, -1);
        boolean onGrid = true;
        for (int i = 0; i < xs.length; i++) {
            int x = clamp(Math.round(xs[i])), z = clamp(Math.round(zs[i]));
            if (Math.abs(xs[i] - Math.round(xs[i])) > 0.02F || Math.abs(zs[i] - Math.round(zs[i])) > 0.02F) onGrid = false;
            if (occ[x + z * 16] < 0) occ[x + z * 16] = src[i];
        }
        // металл стоит ровно по клеткам (ковка ростом) — лист как есть: пустая клетка формы ещё не выросла
        if (onGrid) return occ;
        // пиксели в пути (металл ложится в форму) — щели затягиваются (дважды — щель в две клетки по диагонали тоже)
        for (int pass = 0; pass < 2; pass++) {
            int[] prev = occ.clone();
            for (int c = 0; c < 256; c++) {
                if (prev[c] >= 0) continue;
                int x = c & 15, z = c >> 4;
                int left = at(prev, x - 1, z), right = at(prev, x + 1, z), up = at(prev, x, z - 1), down = at(prev, x, z + 1);
                int n = (left >= 0 ? 1 : 0) + (right >= 0 ? 1 : 0) + (up >= 0 ? 1 : 0) + (down >= 0 ? 1 : 0);
                boolean opposite = (left >= 0 && right >= 0) || (up >= 0 && down >= 0);
                if (n >= 3 || (opposite && shape[c])) {
                    occ[c] = left >= 0 ? left : right >= 0 ? right : up >= 0 ? up : down;
                }
            }
        }
        // обтрёпанные концы вне формы не рисуются
        for (int pass = 0; pass < 2; pass++) {
            int[] prev = occ.clone();
            for (int c = 0; c < 256; c++) {
                if (prev[c] < 0 || shape[c]) continue;
                int x = c & 15, z = c >> 4, n = 0;
                for (int[] d : DIRS) if (at(prev, x + d[0], z + d[1]) >= 0) n++;
                if (n <= 1) occ[c] = -1;
            }
        }
        return occ;
    }

    /** Лист по точным положениям пикселей металла. */
    public static int[] raster(Metal metal, boolean[] shape) {
        int n = metal.size();
        float[] xs = new float[n], zs = new float[n];
        int[] src = new int[n];
        for (int i = 0; i < n; i++) {
            Metal.Px p = metal.pixels().get(i);
            xs[i] = p.x() / (float) Metal.SUB;
            zs[i] = p.z() / (float) Metal.SUB;
            src[i] = p.src();
        }
        return raster(xs, zs, src, shape);
    }

    private static int at(int[] occ, int x, int z) {
        return x < 0 || x > 15 || z < 0 || z > 15 ? -1 : occ[x + z * 16];
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(15, v));
    }
}
