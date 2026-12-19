package com.immersivesmithing.client.render;

import java.util.ArrayList;
import java.util.List;

/**
 * Геометрия разливки на литейной подставке — в разрезе по оси наклона (Y, Z пиксели подставки). Внутренность тигля —
 * прямоугольник Z {@link #Z0}..{@link #Z1}, Y {@link #Y0}..{@link #Y1}, поворачивается вокруг оси (PIVOT) на угол
 * θ (верх уходит к +Z, к форме). Расплав — площадь сечения: его поверхность всегда горизонтальна, а уровень такой,
 * чтобы площадь под ним в повёрнутом прямоугольнике равнялась объёму металла. Металл переливается через край носика
 * ({@link #LIP_Y}, {@link #LIP_Z}), когда уровень доходит до него.
 */
final class PourGeometry {
    static final float PIVOT_Y = CastingStandRenderer.PIVOT_Y, PIVOT_Z = CastingStandRenderer.PIVOT_Z;
    /** Внутренность тигля на подставке (тигель стоит Z 1..9 носиком к +Z, дно Y 9). */
    static final float Z0 = 2, Z1 = 8, Y0 = 11, Y1 = 16.5F;
    /** Край носика изнутри (низ выреза в задней стенке) и кончик носика. */
    static final float LIP_Y = 15.5F, LIP_Z = 8, TIP_Y = 15.5F, TIP_Z = 10.5F;
    /** Площадь сечения расплава на половину слитка: ширина 6 × половина высоты {@link CrucibleVisuals#PER_INGOT}. */
    static final float PER_HALF = (Z1 - Z0) * CrucibleVisuals.PER_INGOT / 2;
    /** Пустой тигель (последний слиток) доливают с запасом — наклон чуть дальше, чем «уровень у края». */
    static final float EMPTY_EXTRA = 8;
    private static final float MAX_ANGLE = 100;

    private PourGeometry() {}

    /** Точка (y, z) после поворота на θ градусов вокруг оси. */
    static float[] rotate(float y, float z, float deg) {
        double a = Math.toRadians(deg), ry = y - PIVOT_Y, rz = z - PIVOT_Z;
        return new float[]{(float) (PIVOT_Y + ry * Math.cos(a) - rz * Math.sin(a)),
                (float) (PIVOT_Z + ry * Math.sin(a) + rz * Math.cos(a))};
    }

    private static List<float[]> box(float deg) {
        List<float[]> p = new ArrayList<>(4);
        p.add(rotate(Y0, Z0, deg));
        p.add(rotate(Y0, Z1, deg));
        p.add(rotate(Y1, Z1, deg));
        p.add(rotate(Y1, Z0, deg));
        return p;
    }

    /** Часть многоугольника ниже уровня h. */
    private static List<float[]> clip(List<float[]> poly, float h) {
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < poly.size(); i++) {
            float[] a = poly.get(i), b = poly.get((i + 1) % poly.size());
            boolean ia = a[0] <= h, ib = b[0] <= h;
            if (ia) out.add(a);
            if (ia != ib) {
                float t = (h - a[0]) / (b[0] - a[0]);
                out.add(new float[]{h, a[1] + (b[1] - a[1]) * t});
            }
        }
        return out;
    }

    private static float area(List<float[]> poly) {
        float s = 0;
        for (int i = 0; i < poly.size(); i++) {
            float[] a = poly.get(i), b = poly.get((i + 1) % poly.size());
            s += a[1] * b[0] - b[1] * a[0];
        }
        return Math.abs(s) / 2;
    }

    static float lipY(float deg) {
        return rotate(LIP_Y, LIP_Z, deg)[0];
    }

    /** Сколько расплава (площадь) помещается при наклоне θ, не переливаясь через носик. */
    static float capacity(float deg) {
        return area(clip(box(deg), lipY(deg)));
    }

    /** Угол, при котором расплав объёма amount доходит до носика (вместимость падает с наклоном). */
    static float angleFor(float amount) {
        if (amount >= capacity(0)) return 0;
        float lo = 0, hi = MAX_ANGLE;
        for (int i = 0; i < 30; i++) {
            float mid = (lo + hi) / 2;
            if (capacity(mid) > amount) lo = mid;
            else hi = mid;
        }
        return amount <= 0.01F ? Math.min(MAX_ANGLE, hi + EMPTY_EXTRA) : hi;
    }

    /**
     * Поверхность расплава объёма amount при наклоне θ: {уровень Y, Z от, Z до}; null — пусто. Уровень не выше носика
     * (лишнее в этот момент как раз выливается).
     */
    static float[] surface(float deg, float amount) {
        if (amount <= 0.01F) return null;
        List<float[]> poly = box(deg);
        float lo = Float.MAX_VALUE;
        for (float[] p : poly) lo = Math.min(lo, p[0]);
        float hi = lipY(deg);
        if (hi <= lo) return null;
        if (area(clip(poly, hi)) > amount) {
            for (int i = 0; i < 30; i++) {
                float mid = (lo + hi) / 2;
                if (area(clip(poly, mid)) < amount) lo = mid;
                else hi = mid;
            }
        }
        float h = hi, za = Float.MAX_VALUE, zb = -Float.MAX_VALUE;
        for (float[] p : clip(poly, h)) {
            if (Math.abs(p[0] - h) < 1e-3F) {
                za = Math.min(za, p[1]);
                zb = Math.max(zb, p[1]);
            }
        }
        return za < zb ? new float[]{h, za, zb} : null;
    }
}
