package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Звуковые события мода. Сами файлы описаны в assets/immersivesmithing/sounds.json —
 * пока они ссылаются на ванильные звуки, позже заменяются своими .ogg без правки кода.
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, ImmersiveSmithing.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> ANVIL_HIT = register("anvil_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> WORKPIECE_PLACE = register("workpiece_place");
    public static final DeferredHolder<SoundEvent, SoundEvent> WORKPIECE_TAKE = register("workpiece_take");
    public static final DeferredHolder<SoundEvent, SoundEvent> WORKPIECE_COMPLETE = register("workpiece_complete");
    /** Металл о полировальный камень (ручная шлифовка). */
    public static final DeferredHolder<SoundEvent, SoundEvent> POLISH = register("polish");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(ImmersiveSmithing.id(name)));
    }

    private ModSounds() {}
}
