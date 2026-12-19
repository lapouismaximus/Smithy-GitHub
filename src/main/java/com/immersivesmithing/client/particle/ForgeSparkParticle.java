package com.immersivesmithing.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Кузнечная искра. Светится в темноте, летит вверх-в стороны, падает и чуть отскакивает,
 * рисуется вытянутой чёрточкой вдоль скорости. Цвет: бело-жёлтый → жёлтый → оранжевый.
 * Вариант flash — короткая яркая вспышка в точке удара.
 */
public class ForgeSparkParticle extends TextureSheetParticle {
    private static final int FULL_BRIGHT = 0xF000F0;

    /**
     * Цвета искры по металлу: вспышка, затем три точки остывания (вылет → треть жизни → конец), RGB.
     * Железо — бело-жёлтый → жёлтый → оранжевый; мифрил — белый, как у титана, чуть голубеет к концу;
     * адамантий — бирюзово-белый → сине-зелёный → глубокий морской.
     */
    public enum Palette {
        // все металлы — жёлтые искры (так попросил автор): ярко-жёлтая → жёлтая → оранжевая к концу
        IRON(new float[]{1.0F, 0.96F, 0.6F}, new float[]{1.0F, 0.95F, 0.45F}, new float[]{1.0F, 0.82F, 0.18F}, new float[]{1.0F, 0.5F, 0.06F}),
        MITHRIL(IRON),
        ADAMANTIUM(IRON);

        Palette(Palette same) {
            this(same.flash, same.start, same.mid, same.end);
        }

        final float[] flash, start, mid, end;

        Palette(float[] flash, float[] start, float[] mid, float[] end) {
            this.flash = flash;
            this.start = start;
            this.mid = mid;
            this.end = end;
        }
    }

    private final boolean flash;
    private final float baseSize;
    private final Palette palette;

    protected ForgeSparkParticle(ClientLevel level, double x, double y, double z,
                                 double vx, double vy, double vz, SpriteSet sprites, boolean flash, Palette palette) {
        super(level, x, y, z);
        this.flash = flash;
        this.palette = palette;
        pickSprite(sprites);
        if (flash) {
            xd = yd = zd = 0;
            lifetime = 3;
            gravity = 0;
            hasPhysics = false;
            baseSize = 0.10F + random.nextFloat() * 0.04F;
        } else {
            // искры всегда вылетают вверх, даже если случайная скорость смотрела вниз
            xd = vx;
            yd = Math.abs(vy) + 0.03 + random.nextFloat() * 0.05;
            zd = vz;
            lifetime = 8 + random.nextInt(12);
            gravity = 0.9F;
            friction = 0.94F;
            hasPhysics = true;
            setSize(0.01F, 0.01F);
            // толщина чёрточки — полпикселя наковальни
            baseSize = (random.nextInt(4) == 0 ? 1.3F : 1.0F) / 128.0F;
        }
        quadSize = baseSize;
        setColorForAge();
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return FULL_BRIGHT;
    }

    /** Доля скорости, которая остаётся после рикошета: от пола (по вертикали) и от стенок. */
    private static final double BOUNCE_FLOOR = 0.5, BOUNCE_WALL = 0.55, REST_SPEED = 0.015;

    @Override
    public void tick() {
        super.tick();
        // каждый удар о поверхность выжигает искру: на земле гаснет быстрее
        if (!flash && onGround && age < lifetime - 4) age += 1;
        setColorForAge();
    }

    /**
     * Искра рикошетит: по оси, где упёрлась в блок (наковальню, пол, стенку), скорость разворачивается и теряет часть
     * силы, вдоль поверхности чуть разлетается в стороны. Совсем слабая — ложится и тлеет.
     */
    @Override
    public void move(double dx, double dy, double dz) {
        if (flash || !hasPhysics) {
            super.move(dx, dy, dz);
            return;
        }
        Vec3 want = new Vec3(dx, dy, dz);
        Vec3 got = net.minecraft.world.entity.Entity.collideBoundingBox(null, want, getBoundingBox(), level, java.util.List.of());
        setBoundingBox(getBoundingBox().move(got));
        setLocationFromBoundingbox();
        boolean hitX = Math.abs(got.x - dx) > 1e-7, hitY = Math.abs(got.y - dy) > 1e-7, hitZ = Math.abs(got.z - dz) > 1e-7;
        onGround = hitY && dy < 0;
        if (hitY) {
            yd = -yd * BOUNCE_FLOOR;
            if (Math.abs(yd) < REST_SPEED) {
                yd = 0;   // лежит и тлеет
            } else {
                // отскок от наковальни — немного вбок, как от неровной поверхности
                xd = xd * 0.8 + (random.nextFloat() - 0.5F) * 0.02;
                zd = zd * 0.8 + (random.nextFloat() - 0.5F) * 0.02;
            }
        }
        if (hitX) xd = -xd * BOUNCE_WALL;
        if (hitZ) zd = -zd * BOUNCE_WALL;
    }

    private void setColorForAge() {
        float t = Mth.clamp((float) age / lifetime, 0, 1);
        if (flash) {
            setColor(palette.flash[0], palette.flash[1], palette.flash[2]);
            alpha = 1.0F - t * 0.7F;
            quadSize = baseSize * (1.0F + t * 0.6F);
            return;
        }
        // вылет → треть жизни → конец
        float[] a, c;
        float k;
        if (t < 0.35F) {
            a = palette.start;
            c = palette.mid;
            k = t / 0.35F;
        } else {
            a = palette.mid;
            c = palette.end;
            k = (t - 0.35F) / 0.65F;
        }
        setColor(Mth.lerp(k, a[0], c[0]), Mth.lerp(k, a[1], c[1]), Mth.lerp(k, a[2], c[2]));
        alpha = t > 0.75F ? 1.0F - (t - 0.75F) / 0.25F : 1.0F;
        quadSize = baseSize;
    }

    /** Искра — тонкая светящаяся чёрточка вдоль полёта (след за ней), повёрнутая плоскостью к камере. */
    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        if (flash) {
            super.render(buffer, camera, partialTick);
            return;
        }
        Vec3 cam = camera.getPosition();
        Vector3f head = new Vector3f((float) (Mth.lerp(partialTick, xo, x) - cam.x),
                (float) (Mth.lerp(partialTick, yo, y) - cam.y), (float) (Mth.lerp(partialTick, zo, z) - cam.z));
        // след — на 1.5 тика полёта назад, не короче толщины (лежащая искра — точка)
        Vector3f dir = new Vector3f((float) xd, (float) yd, (float) zd).mul(1.5F);
        if (dir.length() < quadSize * 2) dir.set(0, quadSize * 2, 0);
        Vector3f tail = new Vector3f(head).sub(dir);
        Vector3f side = new Vector3f(dir).cross(head);
        if (side.lengthSquared() < 1e-12F) side.set(quadSize, 0, 0);
        else side.normalize(quadSize);
        float u0 = getU0(), u1 = getU1(), v0 = getV0(), v1 = getV1();
        int light = getLightColor(partialTick);
        Vector3f[] p = {new Vector3f(tail).sub(side), new Vector3f(tail).add(side), new Vector3f(head).add(side),
                new Vector3f(head).sub(side)};
        // хвост тусклее головы
        float[] a = {alpha * 0.35F, alpha * 0.35F, alpha, alpha};
        float[][] uv = {{u0, v1}, {u1, v1}, {u1, v0}, {u0, v0}};
        for (int i = 0; i < 4; i++) buffer.addVertex(p[i].x, p[i].y, p[i].z).setUv(uv[i][0], uv[i][1]).setColor(rCol, gCol, bCol, a[i]).setLight(light);
        for (int i = 3; i >= 0; i--) buffer.addVertex(p[i].x, p[i].y, p[i].z).setUv(uv[i][0], uv[i][1]).setColor(rCol, gCol, bCol, a[i]).setLight(light);
    }

    // искра — ровного цвета (середина текстуры, без деталей)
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
        private final boolean flash;
        private final Palette palette;

        public Provider(SpriteSet sprites, boolean flash) {
            this(sprites, flash, Palette.IRON);
        }

        public Provider(SpriteSet sprites, boolean flash, Palette palette) {
            this.sprites = sprites;
            this.flash = flash;
            this.palette = palette;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new ForgeSparkParticle(level, x, y, z, vx, vy, vz, sprites, flash, palette);
        }
    }
}
