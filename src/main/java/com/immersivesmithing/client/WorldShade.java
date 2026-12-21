package com.immersivesmithing.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * Затенение «как у блоков» для того, что рисует рендерер блока-сущности (предметы на подставке для остывания, песок и
 * детали в бочке): мягкая тень у стен и в углах (ambient occlusion — та же формула, что у верхней грани блока) по
 * каждой вершине. Свечение раскалённого металла не затеняется.
 */
public final class WorldShade {
    private WorldShade() {}

    /** Затенение в точке, заданной в долях блока от его угла (x, y, z). */
    public interface Field {
        float at(float x, float y, float z);
    }

    /**
     * Ambient occlusion верхней грани на уровне блока {@code above} (над поверхностью): по углам — как у ванили
     * (среднее «тени» самой клетки, двух соседей по сторонам и диагонального; если оба соседа глухие — диагональ не видна).
     * Возвращает {x−z−, x+z−, x−z+, x+z+}.
     */
    public static float[] topCorners(Level level, BlockPos above) {
        float s0 = shade(level, above);
        float[] c = new float[4];
        for (int i = 0; i < 4; i++) {
            int dx = (i & 1) == 0 ? -1 : 1, dz = (i & 2) == 0 ? -1 : 1;
            float a = shade(level, above.offset(dx, 0, 0)), b = shade(level, above.offset(0, 0, dz));
            float d = a < 1 && b < 1 ? a : shade(level, above.offset(dx, 0, dz));
            c[i] = (s0 + a + b + d) / 4;
        }
        return c;
    }

    /** Плавно между углами (как сглаженное освещение у блока). */
    public static float bilinear(float[] c, float fx, float fz) {
        fx = Mth.clamp(fx, 0, 1);
        fz = Mth.clamp(fz, 0, 1);
        return Mth.lerp(fz, Mth.lerp(fx, c[0], c[1]), Mth.lerp(fx, c[2], c[3]));
    }

    private static float shade(Level level, BlockPos p) {
        return level.getBlockState(p).getShadeBrightness(level, p);
    }

    /**
     * Буферы, в которых цвет каждой вершины умножается на затенение в её точке (в долях блока {@code pos}). Буфер
     * свечения ({@link com.immersivesmithing.compat.IrisCompat#glowType()}) — без изменений. {@code glow} 0..1 — насколько
     * сам предмет светится (раскалён): тень на нём слабеет.
     */
    public static MultiBufferSource wrap(MultiBufferSource buffers, BlockPos pos, Field field, float glow) {
        var cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        float ox = (float) (pos.getX() - cam.x), oy = (float) (pos.getY() - cam.y), oz = (float) (pos.getZ() - cam.z);
        var glowType = com.immersivesmithing.compat.IrisCompat.glowType();
        float keep = Mth.clamp(glow, 0, 1);
        return type -> type == glowType ? buffers.getBuffer(type)
                : new Shaded(buffers.getBuffer(type), field, ox, oy, oz, keep);
    }

    /** Вершины — уже в координатах относительно камеры (поза рендерера блока-сущности). */
    private static final class Shaded implements VertexConsumer {
        private final VertexConsumer out;
        private final Field field;
        private final float ox, oy, oz, keep;
        private float m = 1;

        Shaded(VertexConsumer out, Field field, float ox, float oy, float oz, float keep) {
            this.out = out;
            this.field = field;
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
            this.keep = keep;
        }

        private float mul(float x, float y, float z) {
            float s = field.at(x - ox, y - oy, z - oz);
            return s + (1 - s) * keep;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            m = mul(x, y, z);
            out.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            out.setColor((int) (r * m), (int) (g * m), (int) (b * m), a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            out.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            out.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            out.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            out.setNormal(x, y, z);
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light,
                              float nx, float ny, float nz) {
            float k = mul(x, y, z);
            int a = color >>> 24, r = (int) ((color >> 16 & 255) * k), g = (int) ((color >> 8 & 255) * k), b = (int) ((color & 255) * k);
            out.addVertex(x, y, z, a << 24 | r << 16 | g << 8 | b, u, v, overlay, light, nx, ny, nz);
        }
    }
}
