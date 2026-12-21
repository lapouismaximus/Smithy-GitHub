package com.immersivesmithing.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * Искорка жара над углями (как на баннере): квадратик вылетает вверх, покачивается в потоке горячего воздуха,
 * остывает — бело-жёлтая → жёлтая → оранжевая → тёмно-красная, — уменьшается и гаснет. Светится в темноте.
 */
public class EmberParticle extends TextureSheetParticle {
    private static final int FULL_BRIGHT = 0xF000F0;

    private final float baseSize, heat0, wobbleAmp, wobbleFreq, phase;

    protected EmberParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z);
        pickSprite(sprites);
        xd = vx;
        // всегда вверх: горячий воздух несёт искру, даже если случайная скорость смотрела вниз
        yd = Math.max(Math.abs(vy), 0.03) + random.nextFloat() * 0.02;
        zd = vz;
        lifetime = 20 + random.nextInt(28);
        gravity = -0.02F;   // лёгкая тяга вверх
        friction = 0.95F;
        hasPhysics = true;
        setSize(0.02F, 0.02F);
        // от полупикселя до пикселя с небольшим
        baseSize = (0.55F + 0.25F * random.nextInt(4)) / 32.0F;
        heat0 = 0.85F + random.nextFloat() * 0.2F;
        wobbleAmp = 0.0015F + random.nextFloat() * 0.002F;
        wobbleFreq = 0.2F + random.nextFloat() * 0.25F;
        phase = random.nextFloat() * Mth.TWO_PI;
        update();
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return FULL_BRIGHT;
    }

    @Override
    public void tick() {
        super.tick();
        if (removed) return;
        // покачивание в потоке
        xd += Mth.sin(age * wobbleFreq + phase) * wobbleAmp;
        zd += Mth.cos(age * wobbleFreq * 0.8F + phase) * wobbleAmp;
        // легла или упёрлась — быстро догорает
        if (onGround && age < lifetime - 3) age += 2;
        update();
    }

    private void update() {
        float t = Mth.clamp((float) age / lifetime, 0, 1);
        float h = heat0 * (float) Math.pow(1 - t, 0.9);
        float r, g, b;
        if (h > 0.75F) {
            float k = (h - 0.75F) / 0.3F;
            r = 1; g = Mth.lerp(k, 0.85F, 0.97F); b = Mth.lerp(k, 0.35F, 0.72F);
        } else if (h > 0.45F) {
            float k = (h - 0.45F) / 0.3F;
            r = 1; g = Mth.lerp(k, 0.5F, 0.85F); b = Mth.lerp(k, 0.1F, 0.35F);
        } else {
            float k = h / 0.45F;
            r = Mth.lerp(k, 0.6F, 1); g = Mth.lerp(k, 0.12F, 0.5F); b = Mth.lerp(k, 0.04F, 0.1F);
        }
        setColor(r, g, b);
        alpha = t > 0.7F ? 1 - (t - 0.7F) / 0.3F : 1;
        quadSize = baseSize * (0.45F + 0.55F * (1 - t));
    }

    // ровного цвета — середина текстуры искры
    @Override
    protected float getU0() {
        return Mth.lerp(0.45F, sprite.getU0(), sprite.getU1());
    }

    @Override
    protected float getU1() {
        return Mth.lerp(0.55F, sprite.getU0(), sprite.getU1());
    }

    @Override
    protected float getV0() {
        return Mth.lerp(0.45F, sprite.getV0(), sprite.getV1());
    }

    @Override
    protected float getV1() {
        return Mth.lerp(0.55F, sprite.getV0(), sprite.getV1());
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new EmberParticle(level, x, y, z, vx, vy, vz, sprites);
        }
    }
}
