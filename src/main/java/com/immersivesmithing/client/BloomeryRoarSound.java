package com.immersivesmithing.client;

import com.immersivesmithing.block.entity.BloomeryTapBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Гул штукофена: низкий непрерывный рокот из шахты. Нарастает плавно с жаром горна (и с тягой мехов), тон чуть
 * поднимается к пределу; гаснет печь — гул стихает. Два слоя: глубокий рокот и низкое гудение пламени.
 */
public class BloomeryRoarSound extends AbstractTickableSoundInstance {
    private static final Map<BloomeryTapBlockEntity, BloomeryRoarSound[]> PLAYING = new WeakHashMap<>();

    private final BloomeryTapBlockEntity tap;
    private final boolean deep;

    private BloomeryRoarSound(BloomeryTapBlockEntity tap, SoundEvent sound, boolean deep) {
        super(sound, SoundSource.BLOCKS, RandomSource.create());
        this.tap = tap;
        this.deep = deep;
        looping = true;
        delay = 0;
        volume = 0.001F;
        pitch = 0.5F;
        attenuation = SoundInstance.Attenuation.LINEAR;
        var c = tap.shaft();
        x = c.getX() + 0.5;
        y = c.getY() + 1.5;
        z = c.getZ() + 0.5;
    }

    /** Сила гула 0..1: с 500 °C растёт плавно (квадратично — сначала едва слышно), мехи добавляют. */
    public static float intensity(BloomeryTapBlockEntity t) {
        if (!t.isLit() || !t.isFormed()) return 0;
        float h = Math.clamp((t.getTemperature() - 500) / (BloomeryTapBlockEntity.BLAZE_BLAST - 500), 0, 1);
        return Math.min(1, h * h * 0.85F + h * 0.25F + t.getAir() * 0.35F * h);
    }

    /** Вызывается из клиентского тика летки: запустить гул, если печь горит, а он ещё не звучит. */
    public static void ensure(BloomeryTapBlockEntity t) {
        if (intensity(t) <= 0.01F) return;
        BloomeryRoarSound[] s = PLAYING.get(t);
        var sm = Minecraft.getInstance().getSoundManager();
        if (s != null && !s[0].isStopped() && sm.isActive(s[0])) return;
        s = new BloomeryRoarSound[]{
                new BloomeryRoarSound(t, net.minecraft.sounds.SoundEvents.AMBIENT_BASALT_DELTAS_LOOP.value(), true),
                new BloomeryRoarSound(t, net.minecraft.sounds.SoundEvents.FIRE_AMBIENT, false)};
        PLAYING.put(t, s);
        for (BloomeryRoarSound r : s) sm.play(r);
    }

    @Override
    public void tick() {
        if (tap.isRemoved() || tap.getLevel() == null) {
            stop();
            return;
        }
        float k = intensity(tap);
        // глубокий слой — основной, громче и раньше; пламя подмешивается к сильному жару
        float target = deep ? 1.6F * k : Math.max(0, k - 0.3F) * 1.4F;
        if (k <= 0) target = 0;
        // меняется плавно — без скачков от синхронизации раз в полсекунды
        volume += (Math.max(0.001F, target) - volume) * 0.03F;
        pitch = deep ? 0.5F + 0.12F * k : 0.5F + 0.05F * k;
        if (k <= 0 && volume < 0.01F) {
            stop();
            PLAYING.remove(tap);
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
