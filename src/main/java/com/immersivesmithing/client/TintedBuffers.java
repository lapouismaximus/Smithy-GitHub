package com.immersivesmithing.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;

/**
 * Обёртка над буферами, умножающая цвет всех вершин на (r, g, b) — так обычная модель предмета
 * (слиток, заготовка, деталь) «раскаляется» без своих текстур.
 */
public record TintedBuffers(MultiBufferSource delegate, float r, float g, float b) implements MultiBufferSource {

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return new Tinted(delegate.getBuffer(type), r, g, b);
    }

    private record Tinted(VertexConsumer delegate, float r, float g, float b) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            delegate.setColor((int) (red * r), (int) (green * g), (int) (blue * b), alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }

        /** Сюда приходят квады моделей предметов (putBulkData). */
        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light,
                              float nx, float ny, float nz) {
            int tinted = FastColor.ARGB32.color(FastColor.ARGB32.alpha(color),
                    (int) (FastColor.ARGB32.red(color) * r),
                    (int) (FastColor.ARGB32.green(color) * g),
                    (int) (FastColor.ARGB32.blue(color) * b));
            delegate.addVertex(x, y, z, tinted, u, v, overlay, light, nx, ny, nz);
        }
    }
}
