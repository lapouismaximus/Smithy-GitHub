package com.immersivesmithing.client.particle;

import com.immersivesmithing.block.QuenchTubBlock;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/** Частицы закалочного чана: пузырьки с раскалённой детали и белый пар над поверхностью. */
public final class QuenchParticles {
    private QuenchParticles() {}

    /**
     * Пузырёк: поднимается, чуть виляя, и лопается у поверхности жидкости (ванильный пузырь живёт только в воде,
     * а этот — и в масле).
     */
    public static class Bubble extends TextureSheetParticle {
        private final double surface;

        Bubble(ClientLevel level, double x, double y, double z, double vy, SpriteSet sprites) {
            super(level, x, y, z);
            pickSprite(sprites);
            double top = QuenchTubBlock.SURFACE_Y;
            // пузырьки — цвета жидкости, в которой закаливают (чуть светлее, чтобы читались на её фоне)
            int color = 0xFFFFFF;
            if (level.getBlockEntity(net.minecraft.core.BlockPos.containing(x, y, z))
                    instanceof com.immersivesmithing.block.entity.QuenchTubBlockEntity tub) {
                top = tub.surfaceY(0);
                if (tub.getLiquid() != null) color = tub.getLiquid().color;
            }
            surface = Mth.floor(y) + top - 0.01;
            xd = zd = 0;
            yd = vy;
            gravity = 0;
            hasPhysics = false;
            lifetime = 40;
            quadSize = 0.02F + random.nextFloat() * 0.02F;
            float lift = 0.35F;
            setColor(Mth.lerp(lift, (color >> 16 & 255) / 255F, 1), Mth.lerp(lift, (color >> 8 & 255) / 255F, 1),
                    Mth.lerp(lift, (color & 255) / 255F, 1));
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            if (age++ >= lifetime || y >= surface) {
                remove();
                level.addParticle(ParticleTypes.BUBBLE_POP, x, surface + 0.01, z, 0, 0, 0);
                return;
            }
            yd = Math.min(0.06, yd + 0.003);
            move((random.nextFloat() - 0.5F) * 0.004, yd, (random.nextFloat() - 0.5F) * 0.004);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
        }
    }

    /** Пар: как дым костра, но светлый, мельче и рассеивается быстрее. */
    public static class Steam extends TextureSheetParticle {
        Steam(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
            super(level, x, y, z);
            pickSprite(sprites);
            xd = vx;
            yd = vy;
            zd = vz;
            gravity = -0.0005F;
            friction = 0.96F;
            hasPhysics = false;
            lifetime = 30 + random.nextInt(30);
            quadSize = 0.12F + random.nextFloat() * 0.1F;
            float c = 0.92F + random.nextFloat() * 0.08F;
            setColor(c, c, c);
            alpha = 0.55F;
        }

        @Override
        public void tick() {
            super.tick();
            float t = (float) age / lifetime;
            alpha = 0.55F * (1.0F - t * t);
            quadSize *= 1.012F;
            xd += (random.nextFloat() - 0.5F) * 0.0015;
            zd += (random.nextFloat() - 0.5F) * 0.0015;
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }

    public static class BubbleProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public BubbleProvider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new Bubble(level, x, y, z, vy, sprites);
        }
    }

    public static class SteamProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public SteamProvider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new Steam(level, x, y, z, vx, vy, vz, sprites);
        }
    }
}
