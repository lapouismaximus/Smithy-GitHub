package com.immersivesmithing.client.scene;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Открыл станцию — кузнец сам подходит к ней шагом и встаёт лицом к блоку (его видят другие игроки, и поза рук
 * у станции выходит правильной). Точка — посреди ближней к игроку стороны блока, вплотную; у наковальни — только
 * с длинных сторон (рабочая поверхность вытянута поперёк FACING). Занятую сторону (стена, блок) пропускаем; если
 * свободных нет — стоим где стояли и только поворачиваемся.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class StationApproach {
    private StationApproach() {}

    /** От центра блока до центра игрока: полблока + полширины игрока + зазор. */
    private static final double STAND = 0.5 + 0.3 + 0.05;
    /** Шаг за тик (обычная ходьба ≈ 0,22) и сколько тиков идём самое большее. */
    private static final double STEP = 0.16;
    private static final int MAX_TICKS = 30;
    /** Поворот за тик, градусы. */
    private static final float TURN = 25;

    @Nullable private static Vec3 target;
    private static Vec3 face = Vec3.ZERO;
    private static int ticks;

    /**
     * Встать к рабочей стороне станции: front — её «лицо» (FACING блока смотрит на того, кто его поставил, и с той же
     * стороны снимает сцена). Если там не встать — к ближней свободной стороне. shift — сдвиг середины станции от
     * центра блока pos (у двухблочного верстака — к середине между половинами).
     */
    public static void start(BlockPos pos, Direction front, Vec3 shift) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        Vec3 c = Vec3.atBottomCenterOf(pos).add(shift);
        face = pos.getCenter().add(shift);
        Vec3 p = player.position();
        Vec3 t = new Vec3(c.x + front.getStepX() * STAND, p.y, c.z + front.getStepZ() * STAND);
        if (player.level().noCollision(player, player.getBoundingBox().move(t.subtract(p)))) {
            target = t;
            ticks = 0;
            return;
        }
        start(pos, null);
        face = pos.getCenter().add(shift);
    }

    /** Встать к блоку pos. sides — с каких сторон можно подходить (null — с любой). */
    public static void start(BlockPos pos, @Nullable Direction[] sides) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        Vec3 c = Vec3.atBottomCenterOf(pos);
        face = pos.getCenter();
        Vec3 p = player.position();
        Direction[] options = sides != null ? sides : Direction.Plane.HORIZONTAL.stream().toArray(Direction[]::new);
        target = null;
        double best = Double.MAX_VALUE;
        for (Direction d : options) {
            Vec3 t = new Vec3(c.x + d.getStepX() * STAND, p.y, c.z + d.getStepZ() * STAND);
            double dist = t.distanceToSqr(p);
            if (dist >= best) continue;
            // встанет ли там игрок (не в стене, не в соседнем блоке)
            if (!player.level().noCollision(player, player.getBoundingBox().move(t.subtract(p)))) continue;
            best = dist;
            target = t;
        }
        ticks = 0;
        if (target == null) target = p; // некуда подойти — только повернуться
    }

    /** Две длинные стороны наковальни: вдоль оси FACING. */
    public static Direction[] alongFacing(Direction facing) {
        return new Direction[]{facing, facing.getOpposite()};
    }

    public static void stop() {
        target = null;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (target == null) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || ++ticks > MAX_TICKS) {
            target = null;
            return;
        }
        Vec3 p = player.position();
        Vec3 d = new Vec3(target.x - p.x, 0, target.z - p.z);
        double len = d.length();
        if (len > 0.02) {
            Vec3 step = len > STEP ? d.scale(STEP / len) : d;
            player.move(MoverType.SELF, step);
        }
        // лицом к блоку: тело и голова
        float yaw = (float) (Mth.atan2(face.z - player.getZ(), face.x - player.getX()) * Mth.RAD_TO_DEG) - 90;
        float turned = Mth.approachDegrees(player.getYRot(), yaw, TURN);
        player.setYRot(turned);
        player.setYHeadRot(turned);
        player.yBodyRot = Mth.approachDegrees(player.yBodyRot, yaw, TURN);
        if (len <= 0.02 && Math.abs(Mth.wrapDegrees(turned - yaw)) < 1) target = null;
    }
}
