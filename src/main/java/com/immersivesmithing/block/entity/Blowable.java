package com.immersivesmithing.block.entity;

import net.minecraft.core.BlockPos;

/** То, во что дуют мехи: кузнечный горн и плавильная печь. */
public interface Blowable {
    /** Можно ли качнуть мехи сейчас (прошла секунда с прошлого качка). */
    boolean canPump();

    /** Качок мехов; false — нечего раздувать (не горит). */
    boolean blow();

    /** Куда показывать пламя от качка. */
    BlockPos blowPos();
}
