package com.immersivesmithing.client.hud;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Строка топлива — одна на всех станциях: «Горит: уголь, 32» / «Не горит: ифритовый уголь, 8». */
public final class FuelLine {
    private FuelLine() {}

    public static MutableComponent of(boolean lit, boolean blaze, int pieces) {
        Component fuel = Component.translatable(blaze ? "hud.immersivesmithing.fuel.blaze" : "hud.immersivesmithing.fuel.coal");
        return Component.translatable(lit ? "hud.immersivesmithing.fuel.lit" : "hud.immersivesmithing.fuel.unlit", fuel, pieces)
                .withColor(lit ? 0xFFFFAA33 : 0xFFAAAAAA);
    }
}
