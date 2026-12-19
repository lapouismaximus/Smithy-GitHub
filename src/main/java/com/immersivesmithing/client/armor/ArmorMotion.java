package com.immersivesmithing.client.armor;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.loading.math.MolangQueries;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Переменные Molang для покачивания кованой брони (их читают анимации {@code animations/armor/*.animation.json};
 * GeckoLib пересчитывает выражения ключевых кадров каждый кадр). Берутся из сущности, которая носит броню: у брони
 * в GeckoLib анимируемый объект — предмет, поэтому стандартные запросы сущности ({@code query.ground_speed}) не работают.
 * <p>
 * Висящие части (ткань, ремни, подвесные пластины) ведут себя как маятник на пружине: на каждого носителя считается
 * отставание подола — при разгоне он отстаёт назад, при торможении уходит вперёд, на поворотах отлетает наружу,
 * при падении задирается вверх. Шаг даёт качание в такт ногам.
 * <ul>
 *   <li>{@code v.ism_move} — темп шага 0..1 (0 — стоит, ~1 — бег);</li>
 *   <li>{@code v.ism_gait} — фаза шага в градусах (синус от неё качает в такт шагам);</li>
 *   <li>{@code v.ism_swing} — отклонение подола назад, градусы (вперёд — отрицательное);</li>
 *   <li>{@code v.ism_side} — отклонение подола вправо от носителя, градусы;</li>
 *   <li>{@code v.ism_lift} — подъём подола от вертикального движения, градусы;</li>
 *   <li>{@code v.ism_swing1..3}, {@code v.ism_side1..3}, {@code v.ism_lift1..3} — те же, запаздывающие на 2, 4 и 6 тиков
 *       (для нижних костей цепочки: плюмаж, хвост);</li>
 *   <li>{@code v.ism_crouch} — 1 при приседе.</li>
 * </ul>
 */
public final class ArmorMotion {
    private static final Map<Entity, Sway> STATES = new WeakHashMap<>();

    private ArmorMotion() {}

    public static void register() {
        MolangQueries.<Object>setActorVariable("variable.ism_move", actor -> {
            LivingEntity e = living(actor);
            return e == null ? 0 : Mth.clamp(e.walkAnimation.speed(partial(actor)), 0, 1.2);
        });
        MolangQueries.<Object>setActorVariable("variable.ism_gait", actor -> {
            LivingEntity e = living(actor);
            // ноги в HumanoidModel качаются как cos(position * 0.6662): переводим аргумент в градусы
            return e == null ? 0 : e.walkAnimation.position(partial(actor)) * 0.6662 * Mth.RAD_TO_DEG;
        });
        MolangQueries.<Object>setActorVariable("variable.ism_swing", actor -> {
            Sway s = sway(actor);
            return s == null ? 0 : Mth.lerp(partial(actor), s.pSwing, s.swing);
        });
        MolangQueries.<Object>setActorVariable("variable.ism_side", actor -> {
            Sway s = sway(actor);
            return s == null ? 0 : Mth.lerp(partial(actor), s.pSide, s.side);
        });
        MolangQueries.<Object>setActorVariable("variable.ism_lift", actor -> {
            Sway s = sway(actor);
            return s == null ? 0 : Mth.lerp(partial(actor), s.pLift, s.lift);
        });
        // the same, delayed by 2, 4 and 6 ticks: lower bones of a hanging chain (plume, tail) follow the upper ones
        // late, so a wave runs down it instead of the whole chain swinging stiffly
        for (int d = 1; d <= 3; d++) {
            final int ticks = 2 * d;
            MolangQueries.<Object>setActorVariable("variable.ism_swing" + d, actor -> {
                Sway s = sway(actor);
                return s == null ? 0 : s.delayed(s.hSwing, ticks, partial(actor));
            });
            MolangQueries.<Object>setActorVariable("variable.ism_side" + d, actor -> {
                Sway s = sway(actor);
                return s == null ? 0 : s.delayed(s.hSide, ticks, partial(actor));
            });
            MolangQueries.<Object>setActorVariable("variable.ism_lift" + d, actor -> {
                Sway s = sway(actor);
                return s == null ? 0 : s.delayed(s.hLift, ticks, partial(actor));
            });
        }
        MolangQueries.<Object>setActorVariable("variable.ism_crouch", actor -> {
            Entity e = entity(actor);
            return e != null && e.isCrouching() ? 1 : 0;
        });
    }

    /** Пружинный маятник подола одного носителя; шаг симуляции — один игровой тик, между тиками — интерполяция. */
    private static final class Sway {
        static final int HIST = 10;
        int tick = Integer.MIN_VALUE;
        double vf, vs, vy;
        double swing, swingV, side, sideV, lift, liftV;
        double pSwing, pSide, pLift;
        final double[] hSwing = new double[HIST], hSide = new double[HIST], hLift = new double[HIST];
        int head;   // next slot to write; the latest tick is at head - 1

        /** Value from {@code ticks} ticks ago, interpolated between ticks like the live values. */
        double delayed(double[] h, int ticks, float partial) {
            int cur = Math.floorMod(head - 1 - ticks, HIST), prev = Math.floorMod(head - 2 - ticks, HIST);
            return Mth.lerp(partial, h[prev], h[cur]);
        }

        void step(LivingEntity e) {
            double yaw = Math.toRadians(e.yBodyRot);
            double dx = e.getX() - e.xo, dz = e.getZ() - e.zo, dy = e.getY() - e.yo;
            double f = -Math.sin(yaw) * dx + Math.cos(yaw) * dz;    // вперёд, блоков за тик
            double s = Math.cos(yaw) * dx + Math.sin(yaw) * dz;     // влево
            if (Math.abs(f) > 2 || Math.abs(s) > 2 || Math.abs(dy) > 2) { f = s = dy = 0; }   // телепорт
            double af = f - vf, as = s - vs, ay = dy - vy;
            vf = f; vs = s; vy = dy;
            double turn = Mth.wrapDegrees(e.yBodyRot - e.yBodyRotO);   // вправо — положительный
            pSwing = swing; pSide = side; pLift = lift;
            swingV += (Mth.clamp(f * 60, -20, 30) - swing) * 0.16 + af * 160;
            swingV *= 0.74;
            swing = Mth.clamp(swing + swingV, -35, 50);
            sideV += (Mth.clamp(s * 60 - turn * 0.5, -25, 25) - side) * 0.16 + as * 160;
            sideV *= 0.74;
            side = Mth.clamp(side + sideV, -35, 35);
            liftV += (Mth.clamp(-dy * 60, -8, 40) - lift) * 0.2 - ay * 120;
            liftV *= 0.7;
            lift = Mth.clamp(lift + liftV, -12, 45);
            hSwing[head] = swing; hSide[head] = side; hLift[head] = lift;
            head = (head + 1) % HIST;
        }
    }

    private static Sway sway(MolangQueries.Actor<?> actor) {
        LivingEntity e = living(actor);
        if (e == null) return null;
        Sway s = STATES.computeIfAbsent(e, k -> new Sway());
        int now = e.tickCount;
        if (s.tick == Integer.MIN_VALUE || now - s.tick > 40 || now < s.tick) s.tick = now - 1;   // новый или давно не виден
        while (s.tick < now) { s.step(e); s.tick++; }
        return s;
    }

    private static float partial(MolangQueries.Actor<?> actor) {
        return actor.animationState().getPartialTick();
    }

    private static Entity entity(MolangQueries.Actor<?> actor) {
        if (actor == null || actor.animationState() == null) return null;
        return actor.animationState().getData(DataTickets.ENTITY);
    }

    private static LivingEntity living(MolangQueries.Actor<?> actor) {
        return entity(actor) instanceof LivingEntity living ? living : null;
    }
}
