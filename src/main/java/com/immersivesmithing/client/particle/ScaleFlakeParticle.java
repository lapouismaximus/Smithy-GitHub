package com.immersivesmithing.client.particle;

import com.immersivesmithing.client.MetalRenderer;
import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.smithing.Heat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Чешуйка окалины от удара молота: плоский кусочек металла меньше пикселя заготовки. Отлетает недалеко от места
 * удара, кувыркаясь, и ложится плашмя на наковальню. Выглядит как сама заготовка — тексель её металла в цвете
 * каления и со свечением, — только остывает быстро, затем тает.
 */
public class ScaleFlakeParticle extends Particle {
    /** За сколько тиков чешуйка остывает от температуры заготовки до комнатной. */
    private static final int COOL_TICKS = 30;

    /** Частицы на атласе блоков (там текстуры металла), с прозрачностью. */
    private static final ParticleRenderType BLOCK_TRANSLUCENT = new ParticleRenderType() {
        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textures) {
            RenderSystem.depthMask(true);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override
        public String toString() {
            return "immersivesmithing:block_translucent";
        }
    };

    private final float yaw, spin, tiltAxis, size;
    private float tilt, tiltO;
    /** Температура при отрыве (видимая шкала металла). */
    private final float startTemp;
    /** Тексель металла заготовки и белый тексель свечения. */
    private final float u0, v0, u1, v1, gu, gv;
    /** Наковальня, с которой отлетела (для посадки на заготовку); легла ли. */
    @org.jetbrains.annotations.Nullable private final BlockPos anvilPos;
    private boolean resting;

    protected ScaleFlakeParticle(ClientLevel level, double x, double y, double z, double vx, double vz) {
        super(level, x, y, z);
        // недалеко от места удара — остаются на наковальне
        double a = random.nextDouble() * Math.PI * 2, s = 0.012 + random.nextDouble() * 0.025;
        xd = Math.cos(a) * s + vx * 0.1;
        zd = Math.sin(a) * s + vz * 0.1;
        yd = 0.04 + random.nextDouble() * 0.04;
        gravity = 1.0F;
        friction = 0.92F;
        hasPhysics = true;
        setSize(0.01F, 0.01F); // коробка — точка: ложится ровно на поверхность, а не на край
        lifetime = 60 + random.nextInt(30);
        // пиксель заготовки — 1/32 блока; чешуйка — половина-две трети его
        size = (random.nextInt(3) == 0 ? 1.4F : 1.0F) / 128.0F;
        yaw = random.nextFloat() * Mth.TWO_PI;
        spin = (random.nextFloat() - 0.5F) * 1.4F;
        tiltAxis = random.nextFloat() * Mth.TWO_PI;

        // металл и жар заготовки — с наковальни под местом удара
        Item material = com.immersivesmithing.registry.ModItems.IRON_BLANK.get();
        float temp = 900;
        BlockPos at = BlockPos.containing(x, y, z);
        BlockPos found = null;
        for (int i = 0; i < 2; i++, at = at.below()) {
            if (level.getBlockEntity(at) instanceof SmithingAnvilBlockEntity anvil) {
                if (anvil.getMaterial() != null) material = anvil.getMaterial();
                temp = anvil.getTemperature();
                found = at;
                break;
            }
        }
        anvilPos = found;
        startTemp = Heat.visual(material, temp);
        TextureAtlasSprite sp = MetalRenderer.icon(material, level);
        // тексель из середины иконки (по краям прозрачно)
        int px = 5 + random.nextInt(6), py = 5 + random.nextInt(6);
        u0 = sp.getU(px / 16.0F);
        u1 = sp.getU((px + 1) / 16.0F);
        v0 = sp.getV(py / 16.0F);
        v1 = sp.getV((py + 1) / 16.0F);
        TextureAtlasSprite white = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(ImmersiveSmithing.id("block/ghost"));
        gu = white.getU(0.5F);
        gv = white.getV(0.5F);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return BLOCK_TRANSLUCENT;
    }

    /** Температура сейчас: быстро падает к комнатной (сначала быстрее, как остывает тонкий металл). */
    private float temperature(float partialTick) {
        float k = 1 - Mth.clamp((age + partialTick) / COOL_TICKS, 0, 1);
        return Heat.AMBIENT + (startTemp - Heat.AMBIENT) * k * k;
    }

    @Override
    public void tick() {
        if (resting) {
            // лежит: никуда не движется (иначе гравитация протащила бы её сквозь заготовку на наковальню)
            xo = x;
            yo = y;
            zo = z;
            if (age++ >= lifetime) remove();
            return;
        }
        super.tick();
        tiltO = tilt;
        landOnWorkpiece();
        if (onGround) {
            // легла: плашмя, не скользит
            xd = 0;
            yd = 0;
            zd = 0;
            tilt = 0;
            tiltO = 0;
            resting = true;
        } else {
            tilt += spin;
        }
    }

    /**
     * Коллизия частицы знает только саму наковальню — заготовки в ней нет, и чешуйка падала сквозь металл на
     * поверхность под ним, где её не видно. Здесь — та же форма, что для выделения (наковальня с вокселями
     * заготовки): если за этот тик чешуйка пересекла верх металла, ложится на него.
     */
    private void landOnWorkpiece() {
        if (anvilPos == null || y >= yo || removed) return;
        net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(anvilPos).getShape(level, anvilPos);
        if (shape.isEmpty()) return;
        net.minecraft.world.phys.BlockHitResult hit = shape.clip(new Vec3(xo, yo, zo), new Vec3(x, y, z), anvilPos);
        if (hit == null || hit.getDirection() != net.minecraft.core.Direction.UP) return;
        Vec3 p = hit.getLocation();
        if (p.y <= y + 1.0E-4) return; // упала туда же, куда и так легла
        setPos(p.x, p.y, p.z);
        onGround = true;
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        Vec3 cam = camera.getPosition();
        float px = (float) (Mth.lerp(partialTick, xo, x) - cam.x);
        float py = (float) (Mth.lerp(partialTick, yo, y) - cam.y) + 0.002F; // чуть над поверхностью — без мерцания
        float pz = (float) (Mth.lerp(partialTick, zo, z) - cam.z);
        float t = (age + partialTick) / lifetime;
        float fade = t > 0.8F ? 1 - (t - 0.8F) / 0.2F : 1;
        float temp = temperature(partialTick);

        // плоская чешуйка: в полёте кувыркается вокруг своей оси, на наковальне лежит плашмя
        Quaternionf q = new Quaternionf().rotationY(yaw)
                .rotateAxis(Mth.lerp(partialTick, tiltO, tilt), Mth.cos(tiltAxis), 0, Mth.sin(tiltAxis));
        int light = Heat.light(getLightColor(partialTick), temp);
        // металл в цвете каления (как заготовка)
        float[] tint = Heat.tint(temp);
        quad(buffer, q, px, py, pz, 0, u0, v0, u1, v1, tint[0], tint[1], tint[2], fade, light);
        // свечение поверх — как у заготовки
        float glow = 0.7F * Heat.glow(temp);
        if (glow > 0.01F) {
            float[] c = Heat.glowColor(temp);
            quad(buffer, q, px, py, pz, 0.0006F, gu, gv, gu, gv, c[0], c[1], c[2], glow * fade, 0xF000F0);
        }
    }

    private void quad(VertexConsumer buffer, Quaternionf q, float px, float py, float pz, float lift, float ua, float va,
                      float ub, float vb, float r, float g, float b, float a, int light) {
        float s = size;
        Vector3f[] c = {new Vector3f(-s, lift, -s), new Vector3f(-s, lift, s), new Vector3f(s, lift, s), new Vector3f(s, lift, -s)};
        float[][] uv = {{ua, va}, {ua, vb}, {ub, vb}, {ub, va}};
        for (Vector3f v : c) q.transform(v).add(px, py, pz);
        // с обеих сторон
        for (int i = 0; i < 4; i++) vertex(buffer, c[i], uv[i], r, g, b, a, light);
        for (int i = 3; i >= 0; i--) vertex(buffer, c[i], uv[i], r, g, b, a, light);
    }

    private static void vertex(VertexConsumer buffer, Vector3f p, float[] uv, float r, float g, float b, float a, int light) {
        buffer.addVertex(p.x, p.y, p.z).setUv(uv[0], uv[1]).setColor(r, g, b, a).setLight(light);
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            // чуть над верхом металла: луч посадки начинается над гранью, а не на ней
            return new ScaleFlakeParticle(level, x, y + 0.01, z, vx, vz);
        }
    }
}
