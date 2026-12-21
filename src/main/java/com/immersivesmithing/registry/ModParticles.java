package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, ImmersiveSmithing.MODID);

    /** Жёлтая искра: летит, падает, вытягивается по скорости, остывает до оранжевого. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SPARK =
            PARTICLE_TYPES.register("spark", () -> new SimpleParticleType(false) {});

    /** Короткая вспышка в точке удара. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SPARK_FLASH =
            PARTICLE_TYPES.register("spark_flash", () -> new SimpleParticleType(false) {});

    /** Искры и вспышка мифрила — белые, как у титана. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SPARK_MITHRIL =
            PARTICLE_TYPES.register("spark_mithril", () -> new SimpleParticleType(false) {});
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SPARK_FLASH_MITHRIL =
            PARTICLE_TYPES.register("spark_flash_mithril", () -> new SimpleParticleType(false) {});

    /** Искры и вспышка адамантия — сине-зелёные. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SPARK_ADAMANTIUM =
            PARTICLE_TYPES.register("spark_adamantium", () -> new SimpleParticleType(false) {});
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SPARK_FLASH_ADAMANTIUM =
            PARTICLE_TYPES.register("spark_flash_adamantium", () -> new SimpleParticleType(false) {});

    /** Искры ковки этого металла: железо — жёлто-оранжевые, мифрил — белые, адамантий — сине-зелёные. */
    /** Чешуйка окалины: отлетает от места удара, ложится плашмя на наковальню и остывает. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SCALE_FLAKE =
            PARTICLE_TYPES.register("scale_flake", () -> new SimpleParticleType(false) {});

    public static SimpleParticleType spark(com.immersivesmithing.smithing.Alloy alloy) {
        return switch (alloy) {
            case MITHRIL -> SPARK_MITHRIL.get();
            case ADAMANTIUM -> SPARK_ADAMANTIUM.get();
            default -> SPARK.get();
        };
    }

    /** Вспышка удара этого металла. */
    public static SimpleParticleType flash(com.immersivesmithing.smithing.Alloy alloy) {
        return switch (alloy) {
            case MITHRIL -> SPARK_FLASH_MITHRIL.get();
            case ADAMANTIUM -> SPARK_FLASH_ADAMANTIUM.get();
            default -> SPARK_FLASH.get();
        };
    }

    /** Пузырёк с раскалённой детали в закалочном чане: поднимается и лопается у поверхности. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> QUENCH_BUBBLE =
            PARTICLE_TYPES.register("quench_bubble", () -> new SimpleParticleType(false) {});

    /** Белый пар над закалочным чаном — как дым костра, только светлее. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> QUENCH_STEAM =
            PARTICLE_TYPES.register("quench_steam", () -> new SimpleParticleType(true) {});

    /** Искорка жара: взлетает над углями горна, печи и штукофена, покачивается, остывает до красного и гаснет. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> EMBER =
            PARTICLE_TYPES.register("ember", () -> new SimpleParticleType(false) {});

    private ModParticles() {}
}
