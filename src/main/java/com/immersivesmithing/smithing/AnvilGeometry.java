package com.immersivesmithing.smithing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;


/**
 * Перевод между мировыми координатами и локальной сеткой наковальни + поиск вокселя под взглядом.
 * Локальная система совпадает с мировой при FACING = NORTH; для других сторон
 * сетка повёрнута вокруг центра блока так же, как модель (blockstate y = 90 * steps).
 */
public final class AnvilGeometry {
    /** Высота рабочей поверхности (низ нулевого слоя), в долях блока. */
    public static final double SURFACE_Y = 12.0 / 16.0;
    /**
     * Размер вокселя — полпикселя: сетка 16×16 занимает квадрат 8×8 пикселей в центре блока
     * (4..12 по X и Z) и целиком помещается на рабочей поверхности наковальни (X 1..15, Z 4..12).
     */
    public static final double VOXEL = 1.0 / 32.0;
    /** Угол сетки (x = 0, z = 0) в долях блока. */
    public static final double ORIGIN = 0.5 - VoxelGrid.SIZE * VOXEL / 2.0;
    /** Во сколько раз сетка меньше блока (для отрисовки готовой детали 1 пиксель = 1 воксель). */
    public static final double GRID_SCALE = VoxelGrid.SIZE * VOXEL;
    private static final Vec3 CENTER = new Vec3(0.5, 0, 0.5);

    private AnvilGeometry() {}

    /** Сколько поворотов на 90° по часовой (вид сверху) от NORTH. */
    public static int rotationSteps(Direction facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /** Угол для PoseStack (Axis.YP), переводящий локальные координаты в мировые. */
    public static float renderRotationDegrees(Direction facing) {
        return -90f * rotationSteps(facing);
    }

    private static float radians(Direction facing, boolean toLocal) {
        float deg = 90f * rotationSteps(facing);
        return (float) Math.toRadians(toLocal ? deg : -deg);
    }

    public static Vec3 localToWorld(Vec3 local, Direction facing) {
        return local.subtract(CENTER).yRot(radians(facing, false)).add(CENTER);
    }

    /** Центр вокселя в мировых координатах (для частиц). */
    public static Vec3 voxelCenterWorld(BlockPos pos, Direction facing, int x, int y, int z) {
        Vec3 local = new Vec3(ORIGIN + (x + 0.5) * VOXEL, SURFACE_Y + (y + 0.5) * VOXEL, ORIGIN + (z + 0.5) * VOXEL);
        return localToWorld(local, facing).add(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Локальный бокс столбца (x, z) высотой h. */
    public static AABB columnBox(int x, int z, int h) {
        return new AABB(ORIGIN + x * VOXEL, SURFACE_Y, ORIGIN + z * VOXEL,
                ORIGIN + (x + 1) * VOXEL, SURFACE_Y + h * VOXEL, ORIGIN + (z + 1) * VOXEL);
    }

    /** Поворачивает локальный бокс в мировую ориентацию (относительно угла блока). */
    public static AABB localBoxToWorld(AABB box, Direction facing) {
        Vec3 a = localToWorld(new Vec3(box.minX, box.minY, box.minZ), facing);
        Vec3 b = localToWorld(new Vec3(box.maxX, box.maxY, box.maxZ), facing);
        return new AABB(a, b);
    }

    private static int clamp(int v, int size) {
        return Math.max(0, Math.min(size - 1, v));
    }
}
