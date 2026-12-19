package com.immersivesmithing.compat;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/**
 * Совместимость с Iris (шейдеры) без жёсткой зависимости — через рефлексию его публичного API
 * ({@code net.irisshaders.iris.api.v0.IrisApi}). Пока шейдерпак включён, аддитивное свечение
 * ({@link RenderType#lightning()}) многие паки рисуют чёрным или вовсе не рисуют, поэтому свечение раскалённого
 * металла и кольцо ритма переходят на полупрозрачный «светящийся» тип сущностей — его Iris передаёт шейдеру как
 * самосветящийся. Без Iris или без шейдерпака всё рисуется как раньше.
 */
public final class IrisCompat {
    private static final boolean LOADED = ModList.get() != null && ModList.get().isLoaded("iris");
    private static Object api;
    private static Method inUse;
    private static Method shadowPass;
    private static boolean failed;

    private IrisCompat() {}

    /** Включён ли сейчас шейдерпак Iris. */
    public static boolean shadersOn() {
        if (!LOADED || failed) return false;
        try {
            if (api == null) {
                Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                api = c.getMethod("getInstance").invoke(null);
                inUse = c.getMethod("isShaderPackInUse");
                shadowPass = c.getMethod("isRenderingShadowPass");
            }
            return (boolean) inUse.invoke(api);
        } catch (Throwable t) {
            failed = true; // другая версия API — просто без особого режима
            return false;
        }
    }

    /**
     * Идёт ли сейчас теневой проход шейдерпака (Iris рисует мир ещё раз с позиции солнца в карту теней).
     * Свечение — полупрозрачные пластины над металлом: в карте теней они дали бы тень и тёмные пятна на самом
     * металле, поэтому в этом проходе его не рисуют ({@link #skipGlow}).
     */
    public static boolean shadowPass() {
        if (!shadersOn() || shadowPass == null) return false;
        try {
            return (boolean) shadowPass.invoke(api);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Самая малая прозрачность свечения под шейдерами — чуть выше порога отсечения паков. */
    private static final float SHADER_MIN_ALPHA = 0.12F;

    /** Не рисовать свечение в этом проходе (теневой проход шейдерпака). */
    public static boolean skipGlow() {
        return shadowPass();
    }

    /**
     * Тип для свечения (вершины: позиция + цвет, без текстуры): обычно — аддитивный lightning; с шейдерами —
     * полупрозрачный самосветящийся тип сущностей. Вызывающий передаёт UV белого пикселя ({@link #whiteUv}).
     */
    public static RenderType glowType() {
        return shadersOn() ? RenderType.entityTranslucentEmissive(InventoryMenu.BLOCK_ATLAS) : RenderType.lightning();
    }

    /**
     * Тип для индикатора удара (рамки над заготовкой). Под шейдерами — полупрозрачный тип сущностей, который пишет
     * глубину: эмиссивный её не пишет, и свечение металла в том же пакете, отсортированное «ближе» тонких плеч
     * рамки, закрашивало её клетками. С глубиной свечение (оно ниже рамки) её не перекрывает, а молот, клещи и
     * веник над ней — перекрывают. Формат вершин тот же, что у {@link #glowType()} ({@link #glowVertex}).
     */
    public static RenderType ringType() {
        return shadersOn() ? RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS) : RenderType.lightning();
    }

    /**
     * Вершина свечения в нужном формате: для lightning — позиция и цвет; для типа сущностей при шейдерах —
     * ещё UV белого текселя, оверлей, полный свет и нормаль.
     */
    public static void glowVertex(com.mojang.blaze3d.vertex.VertexConsumer vc, com.mojang.blaze3d.vertex.PoseStack.Pose pose,
                                  float x, float y, float z, float r, float g, float b, float a,
                                  @org.jetbrains.annotations.Nullable float[] uv) {
        if (uv != null && a < SHADER_MIN_ALPHA) {
            // шейдерпаки отбрасывают почти прозрачное (порог ~0,1), а самосвечение берут по цвету: слабое свечение
            // пропадало целиком, а на пороге каждый пиксель вспыхивал сразу ярко. Ниже порога слабость — в цвете
            // (цвет × прозрачность тот же), так что жар разгорается плавно
            float k = a / SHADER_MIN_ALPHA;
            r *= k;
            g *= k;
            b *= k;
            a = SHADER_MIN_ALPHA;
        }
        var v = vc.addVertex(pose, x, y, z).setColor(r, g, b, a);
        if (uv != null) {
            v.setUv(uv[0], uv[1]).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                    .setLight(net.minecraft.client.renderer.LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
        }
    }

    /** UV белого текселя атласа блоков (для свечения через текстурный тип при шейдерах). */
    public static float[] whiteUv() {
        var sprite = net.minecraft.client.Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(net.minecraft.resources.ResourceLocation.withDefaultNamespace("block/white_concrete"));
        return new float[]{(sprite.getU0() + sprite.getU1()) / 2, (sprite.getV0() + sprite.getV1()) / 2};
    }
}
