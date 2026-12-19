package com.immersivesmithing.smithing;

import com.immersivesmithing.recipe.AnvilForgingRecipe;
import java.util.ArrayList;
import java.util.List;

/**
 * Ковка ростом: заготовка (брусок, см. {@link Metal#BLANK_ICON}) лежит в центре наковальни, форма детали — тоже по
 * центру (см. {@link AnvilForgingRecipe#cells}). Выбор формы металл не двигает: его деформируют удары.
 *
 * <ul>
 *   <li>Точный удар по полосе (2 клетки по X) — {@link #GROW_PER_HIT} действия: сперва пиксели полосы за краями
 *       формы втягиваются в соседей (самые дальние первыми), остальное — рост новых пикселей в клетках формы,
 *       соседних по грани с металлом этой полосы. Новый пиксель берёт цвет того, из которого вырос.</li>
 *   <li>Жёлтый удар: откатывает рост — пропадают {@link #GROW_PER_HIT} самых новых пикселя (исходные пиксели
 *       заготовки не трогаются). Новые пиксели всегда растут из старых, поэтому самые новые — всегда «листья»:
 *       металл не рвётся.</li>
 * </ul>
 * Количество металла не сохраняется: деталь из одной заготовки получается любого размера. Плавная анимация роста
 * и отката — на клиенте (клетка выдвигается из грани родителя, см. MetalRenderer).
 */
public final class Stretch {
    public static final int STRIP = 2, STRIPS = VoxelGrid.SIZE / STRIP;
    /** Сколько пикселей вырастает за точный удар (и откатывается за жёлтый). */
    public static final int GROW_PER_HIT = 2;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private Stretch() {}

    /** Клетки формы (x + z·16) по шаблону. */
    public static List<Integer> cells(VoxelGrid pattern) {
        List<Integer> out = new ArrayList<>();
        for (int z = 0; z < VoxelGrid.SIZE; z++) {
            for (int x = 0; x < VoxelGrid.SIZE; x++) if (pattern.height(x, z) > 0) out.add(x + z * 16);
        }
        return out;
    }

    // ---------- Клетки ----------

    private static int clamp(int v) {
        return Math.max(0, Math.min(15, v));
    }

    /** Клетка, в которой пиксель (по ближайшей). */
    public static int cellOf(Metal.Px p) {
        return clamp(p.cellX()) + clamp(p.cellZ()) * 16;
    }

    private static boolean[] shapeOf(List<Integer> targets) {
        boolean[] shape = new boolean[256];
        for (int c : targets) shape[c] = true;
        return shape;
    }

    /** Пиксель металла в каждой клетке (индекс в {@link Metal#pixels()}), −1 — пусто. */
    private static int[] occupancy(Metal m) {
        int[] occ = new int[256];
        java.util.Arrays.fill(occ, -1);
        for (int i = 0; i < m.size(); i++) {
            int c = cellOf(m.pixels().get(i));
            if (occ[c] < 0) occ[c] = i;
        }
        return occ;
    }

    private static int neighbor(int c, int d) {
        int nx = (c & 15) + DIRS[d][0], nz = (c >> 4) + DIRS[d][1];
        return VoxelGrid.inBounds(nx, nz) ? nx + nz * 16 : -1;
    }

    public static int strip(Metal.Px p) {
        return Math.max(0, Math.min(STRIPS - 1, p.cellX() / STRIP));
    }

    /** Металл ровно по клеткам: пиксели встают в ближайшие клетки, два пикселя в одной клетке сливаются. */
    public static Metal normalize(Metal m) {
        boolean[] taken = new boolean[256];
        List<Metal.Px> out = new ArrayList<>(m.size());
        boolean changed = false;
        for (Metal.Px p : m.pixels()) {
            int c = cellOf(p);
            if (taken[c]) {
                changed = true;
                continue;
            }
            taken[c] = true;
            int x = (c & 15) * Metal.SUB, z = (c >> 4) * Metal.SUB;
            if (x != p.x() || z != p.z()) changed = true;
            out.add(p.moved(x, z));
        }
        return changed ? new Metal(out) : m;
    }

    private static int dist2(int a, int b) {
        int dx = (a & 15) - (b & 15), dz = (a >> 4) - (b >> 4);
        return dx * dx + dz * dz;
    }

    /** Свободные клетки формы, соседние по грани с металлом. */
    private static List<Integer> frontier(Metal m, boolean[] shape, int[] occ) {
        List<Integer> out = new ArrayList<>();
        for (int c = 0; c < 256; c++) {
            if (!shape[c] || occ[c] >= 0) continue;
            for (int d = 0; d < 4; d++) {
                int n = neighbor(c, d);
                if (n >= 0 && occ[n] >= 0) {
                    out.add(c);
                    break;
                }
            }
        }
        if (out.isEmpty() && !m.isEmpty()) {
            // форма из нескольких кусков: следующий кусок начинается с ближайшей к металлу клетки
            int best = -1, bestD = Integer.MAX_VALUE;
            for (int c = 0; c < 256; c++) {
                if (!shape[c] || occ[c] >= 0) continue;
                for (Metal.Px p : m.pixels()) {
                    int d = dist2(c, cellOf(p));
                    if (d < bestD) {
                        bestD = d;
                        best = c;
                    }
                }
            }
            if (best >= 0) out.add(best);
        }
        return out;
    }

    /**
     * Пиксель металла под молотом, из которого может вырасти клетка f; −1 — нет. Пятно молота шире полосы на колонку
     * с каждой стороны: плечо детали в 2 пикселя на стыке полос вытягивается целиком, без выемок в 2 пикселя у края.
     */
    private static int parentInStrip(int f, int strip, int[] occ, Metal m) {
        for (int d = 0; d < 4; d++) {
            int n = neighbor(f, d);
            if (n >= 0 && occ[n] >= 0 && underHammer(n, strip)) return occ[n];
        }
        return -1;
    }

    /** Клетка под пятном молота: колонки полосы и по одной соседней с каждой стороны. */
    private static boolean underHammer(int c, int strip) {
        int x = c & 15;
        return x >= strip * STRIP - 1 && x <= strip * STRIP + STRIP;
    }

    /** Ближайший к клетке пиксель (для кусков формы, не связанных с металлом). */
    private static int nearestPixel(int f, Metal m) {
        int best = 0, bestD = Integer.MAX_VALUE;
        for (int i = 0; i < m.size(); i++) {
            int d = dist2(f, cellOf(m.pixels().get(i)));
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static boolean touchesMetal(int f, int[] occ) {
        for (int d = 0; d < 4; d++) {
            int n = neighbor(f, d);
            if (n >= 0 && occ[n] >= 0) return true;
        }
        return false;
    }

    // ---------- Полосы ----------

    /** Есть ли в полосе работа для точного удара: есть куда расти из металла полосы или металл вне формы. */
    private static boolean hasWork(Metal m, boolean[] shape, int[] occ, List<Integer> front, int strip) {
        for (Metal.Px p : m.pixels()) if (strip(p) == strip && !shape[cellOf(p)]) return true;
        for (int f : front) {
            if (parentInStrip(f, strip, occ, m) >= 0) return true;
            // клетка отдельного куска формы — работа там, где ближайший металл
            if (!touchesMetal(f, occ) && strip(m.pixels().get(nearestPixel(f, m))) == strip) return true;
        }
        return false;
    }

    public static boolean done(Metal m, List<Integer> targets) {
        boolean[] shape = shapeOf(targets);
        int[] occ = occupancy(m);
        for (int c : targets) if (occ[c] < 0) return false;
        for (Metal.Px p : m.pixels()) if (!shape[cellOf(p)]) return false;
        return true;
    }

    /**
     * Следующая полоса после удара по strip в направлении dir: дальше по ходу, иначе разворот, иначе та же.
     * @return {полоса, направление}; полоса −1 — работы нет
     */
    public static int[] next(Metal m, List<Integer> targets, int strip, int dir) {
        boolean[] shape = shapeOf(targets);
        int[] occ = occupancy(m);
        List<Integer> front = frontier(m, shape, occ);
        if (strip < 0) {
            for (int s = 0; s < STRIPS; s++) if (hasWork(m, shape, occ, front, s)) return new int[]{s, 1};
            return new int[]{finishing(m, targets), 1};
        }
        for (int s = strip + dir; s >= 0 && s < STRIPS; s += dir) if (hasWork(m, shape, occ, front, s)) return new int[]{s, dir};
        for (int s = strip - dir; s >= 0 && s < STRIPS; s -= dir) if (hasWork(m, shape, occ, front, s)) return new int[]{s, -dir};
        return hasWork(m, shape, occ, front, strip) ? new int[]{strip, dir} : new int[]{finishing(m, targets), dir};
    }

    /**
     * Форма заполнена, но удара ещё не было (деталь не больше заготовки) — завершающий удар по середине металла;
     * иначе −1.
     */
    private static int finishing(Metal m, List<Integer> targets) {
        if (m.isEmpty() || !done(m, targets)) return -1;
        int[] strips = m.pixels().stream().mapToInt(Stretch::strip).sorted().toArray();
        return strips[strips.length / 2]; // полоса, где металл точно есть
    }

    // ---------- Удары ----------

    /** Итог точного удара: новый металл и сколько пикселей вне формы слилось (срублено). */
    public record Result(Metal metal, int merged) {}

    /**
     * Точный удар по полосе ({@link #GROW_PER_HIT} действий): сначала пиксели полосы за краями формы (форму сменили
     * посреди ковки) по одному втягиваются в соседей — самые дальние от формы первыми; оставшиеся действия —
     * рост новых пикселей внутри формы. Если в форме нет ни пикселя, первым делом металл врастает в неё.
     */
    public static Result green(Metal metal, List<Integer> targets, int strip) {
        Metal m = normalize(metal);
        boolean[] shape = shapeOf(targets);
        List<Metal.Px> out = new ArrayList<>(m.size() + GROW_PER_HIT);
        boolean anyInside = false;
        for (Metal.Px p : m.pixels()) {
            out.add(strip(p) == strip ? p.work() : p);
            if (shape[cellOf(p)]) anyInside = true;
        }
        int budget = GROW_PER_HIT, merged = 0;
        int[] id = {m.nextId()};
        // в форме пусто — сперва врасти в неё, иначе откат съел бы весь металл
        if (!anyInside && growOne(out, shape, strip, id)) budget--;

        int[] distToShape = distanceToShape(targets);
        while (budget > 0 && out.size() > 1) {
            // лишнее срубается горизонтально: сперва целиком самый дальний от формы ряд (по всей ширине, не только
            // под молотом), потом следующий — без вертикальных вырезок
            // ряд тем раньше, чем дальше он от середины формы по Z (порядок рядов постоянный — ряд уходит целиком)
            float midZ = 0;
            for (int t : targets) midZ += t >> 4;
            midZ /= Math.max(1, targets.size());
            int[] rowDist = new int[16];
            for (int z = 0; z < 16; z++) rowDist[z] = Math.round(Math.abs(z - midZ) * 2);
            int far = -1;
            for (int i = 0; i < out.size(); i++) {
                Metal.Px p = out.get(i);
                if (shape[cellOf(p)]) continue;
                if (far < 0 || trimFirst(p, out.get(far), rowDist, distToShape)) far = i;
            }
            if (far < 0) break;
            // металл не пропадает: выдавленный пиксель вылазит с другой стороны — вырастает в свободной клетке формы
            out.remove(far);
            merged++;
            budget--;
            if (!growOne(out, shape, strip, id)) {
                for (int s = 0; s < STRIPS; s++) if (s != strip && growOne(out, shape, s, id)) break;
            }
        }
        while (budget > 0 && growOne(out, shape, strip, id)) budget--;
        return new Result(new Metal(out), merged);
    }

    /** Срубать ли p раньше q: дальний ряд, потом дальше от формы, потом дальше от середины ряда, потом новее. */
    private static boolean trimFirst(Metal.Px p, Metal.Px q, int[] rowDist, int[] distToShape) {
        int a = cellOf(p), b = cellOf(q);
        if (rowDist[a >> 4] != rowDist[b >> 4]) return rowDist[a >> 4] > rowDist[b >> 4];
        if ((a >> 4) != (b >> 4)) return (a >> 4) < (b >> 4);
        if (distToShape[a] != distToShape[b]) return distToShape[a] > distToShape[b];
        return p.id() > q.id();
    }

    /** Для каждой клетки — квадрат расстояния до ближайшей клетки формы. */
    private static int[] distanceToShape(List<Integer> targets) {
        int[] d = new int[256];
        for (int c = 0; c < 256; c++) {
            int best = Integer.MAX_VALUE;
            for (int t : targets) best = Math.min(best, dist2(c, t));
            d[c] = best;
        }
        return d;
    }

    /**
     * Слои формы для роста волной: шаги по клеткам формы (по граням) от клетки формы, ближайшей к середине металла.
     * Клетки других кусков формы — дальше всех.
     */
    private static int[] waveDepth(Metal m, boolean[] shape) {
        int[] depth = new int[256];
        java.util.Arrays.fill(depth, 999);
        float cx = 0, cz = 0;
        for (Metal.Px p : m.pixels()) {
            cx += p.cellX();
            cz += p.cellZ();
        }
        cx /= m.size();
        cz /= m.size();
        int seed = -1;
        float best = Float.MAX_VALUE;
        for (int c = 0; c < 256; c++) {
            if (!shape[c]) continue;
            float d = ((c & 15) - cx) * ((c & 15) - cx) + ((c >> 4) - cz) * ((c >> 4) - cz);
            if (d < best) {
                best = d;
                seed = c;
            }
        }
        if (seed < 0) return depth;
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        depth[seed] = 0;
        queue.add(seed);
        while (!queue.isEmpty()) {
            int c = queue.poll();
            for (int d = 0; d < 4; d++) {
                int n = neighbor(c, d);
                if (n >= 0 && shape[n] && depth[n] > depth[c] + 1) {
                    depth[n] = depth[c] + 1;
                    queue.add(n);
                }
            }
        }
        return depth;
    }

    /** Вырастить один пиксель из металла полосы в клетку формы; false — расти некуда. */
    private static boolean growOne(List<Metal.Px> out, boolean[] shape, int strip, int[] id) {
        Metal cur = new Metal(out);
        if (cur.isEmpty()) return false;
        int[] occ = occupancy(cur);
        int[] depth = waveDepth(cur, shape);
        int bestCell = -1, bestParent = -1;
        long bestScore = Long.MIN_VALUE;
        for (int f : frontier(cur, shape, occ)) {
            int parent = parentInStrip(f, strip, occ, cur);
            if (parent < 0) {
                if (touchesMetal(f, occ)) continue;
                parent = nearestPixel(f, cur);
                if (strip(cur.pixels().get(parent)) != strip) continue;
            }
            // компактный рост ровным фронтом: сперва клетки, у которых больше соседей-металла по граням, потом —
            // и по углам (заполняется место рядом с уже выросшим, а не тянется столбик в 1 пиксель), потом ближе к
            // центру полосы
            int neighbors = 0, diagonal = 0;
            for (int d = 0; d < 4; d++) {
                int n = neighbor(f, d);
                if (n >= 0 && occ[n] >= 0) neighbors++;
            }
            int fx = f & 15, fz = f >> 4;
            for (int[] dd : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                int nx = fx + dd[0], nz = fz + dd[1];
                if (VoxelGrid.inBounds(nx, nz) && occ[nx + nz * 16] >= 0) diagonal++;
            }
            // волна: сперва ближний к середине металла слой формы во всю ширину, потом следующий — без столбиков и выемок
            long score = -(long) depth[f] * 100000L + neighbors * 1000 + diagonal * 300
                    - Math.abs(fx * 2 + 1 - (strip * STRIP + 1) * 2) * 10 - fz;
            if (score > bestScore) {
                bestScore = score;
                bestCell = f;
                bestParent = parent;
            }
        }
        if (bestCell < 0) return false;
        Metal.Px from = cur.pixels().get(bestParent);
        out.add(new Metal.Px(id[0]++, (bestCell & 15) * Metal.SUB, (bestCell >> 4) * Metal.SUB, from.src(), from.worked()));
        return true;
    }

    /**
     * Удар в жёлтую зону: рост откатывается — пропадают {@link #GROW_PER_HIT} самых новых пикселя. Пиксели
     * исходной заготовки (номера меньше {@code base} — её размера) не пропадают никогда.
     */
    public static Metal yellow(Metal m, int base) {
        List<Metal.Px> out = new ArrayList<>(m.pixels());
        for (int k = 0; k < GROW_PER_HIT; k++) {
            int newest = -1;
            for (int i = 0; i < out.size(); i++) {
                if (out.get(i).id() >= base && (newest < 0 || out.get(i).id() > out.get(newest).id())) newest = i;
            }
            if (newest < 0) break;
            out.remove(newest);
        }
        return out.size() == m.size() ? m : new Metal(out);
    }

    // ---------- Прогресс и клещи ----------

    /**
     * Насколько выкована деталь, 0..1: сколько работы сделано от исходной заготовки. Работа — незаполненные клетки
     * формы плюс металл за её краями (каждый такой пиксель — одно действие удара).
     */
    public static float progress(Metal m, List<Integer> targets, Metal blank) {
        if (targets.isEmpty()) return 1;
        int start = work(blank, targets);
        if (start <= 0) return done(m, targets) ? 1 : 0;
        return Math.max(0, Math.min(1, 1 - work(m, targets) / (float) start));
    }

    private static int work(Metal m, List<Integer> targets) {
        boolean[] shape = shapeOf(targets);
        int[] occ = occupancy(m);
        int w = 0;
        for (int c : targets) if (occ[c] < 0) w++;
        for (Metal.Px p : m.pixels()) if (!shape[cellOf(p)]) w++;
        return w;
    }

    /** Клетка формы, за которую держат клещи: крайняя к рукояти (наибольшее x − z, ближний угол наковальни). */
    public static int holdCell(List<Integer> cells) {
        int best = cells.isEmpty() ? 0 : cells.get(0), bestScore = Integer.MIN_VALUE;
        for (int c : cells) {
            int score = ((c & 15) - (c >> 4)) * 32 + (c & 15);
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return best;
    }

    /**
     * Номер пикселя, за который держат клещи: без формы — крайний пиксель заготовки (наибольшее x − z),
     * с формой — ближайший к клетке {@link #holdCell}.
     */
    public static int holdId(Metal m, List<Integer> targets) {
        if (m.isEmpty()) return -1;
        if (targets == null || targets.isEmpty()) {
            Metal.Px best = m.pixels().get(0);
            int bestScore = Integer.MIN_VALUE;
            for (Metal.Px p : m.pixels()) {
                int score = (p.x() - p.z()) * 32 + p.x();
                if (score > bestScore) {
                    bestScore = score;
                    best = p;
                }
            }
            return best.id();
        }
        return m.pixels().get(nearestPixel(holdCell(targets), m)).id();
    }
}
