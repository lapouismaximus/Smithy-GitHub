package com.immersivesmithing.compat.jei;

import com.immersivesmithing.block.entity.MeltingFurnaceBlockEntity;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.client.hud.HeatBar;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Где и на чём греть до нужной температуры — подпись под шкалой в окнах JEI: самое простое топливо, которого хватает
 * (уголь → уголь с мехами → ифритовый уголь → ифритовый с мехами).
 */
final class JeiFuel {
    private JeiFuel() {}

    private static final String[] FUEL = {"coal", "coal_bellows", "blaze", "blaze_bellows"};

    /** Горн: «Горн: уголь» и т. п. — первое топливо, что даёт не меньше need. */
    static Component forge(float need) {
        float[] reach = {Heat.FORGE_BASE, Heat.FORGE_BLAST, SmithingForgeBlockEntity.BLAZE_BASE, SmithingForgeBlockEntity.BLAZE_BLAST};
        return Component.translatable("jei.immersivesmithing.place.forge", fuel(reach, need));
    }

    /** Плавильная печь. */
    static Component furnace(float need) {
        float[] reach = {MeltingFurnaceBlockEntity.COAL_BASE, MeltingFurnaceBlockEntity.COAL_BLAST,
                MeltingFurnaceBlockEntity.BLAZE_BASE, MeltingFurnaceBlockEntity.BLAZE_BLAST};
        return Component.translatable("jei.immersivesmithing.place.furnace", fuel(reach, need));
    }

    private static Component fuel(float[] reach, float need) {
        for (int i = 0; i < reach.length; i++) {
            if (reach[i] >= need - 0.5F) return Component.translatable("jei.immersivesmithing.fuel." + FUEL[i]);
        }
        return Component.translatable("jei.immersivesmithing.fuel." + FUEL[FUEL.length - 1]);
    }

    /** Шкала без подписи справа: заполнена до t, отметки marks. */
    static void bar(GuiGraphics g, int x, int y, HeatBar.Spec base) {
        HeatBar.draw(g, net.minecraft.client.Minecraft.getInstance().font, x, y,
                new HeatBar.Spec(base.t(), base.top(), base.scale(), base.marks(), null, base.focusFrom(), base.focusTo()));
    }

    /** Шкала печи (до 2600 °C) с зелёной скобкой от need до верха. */
    static void furnaceBar(GuiGraphics g, int x, int y, float need) {
        bar(g, x, y, HeatBar.furnace(need, List.of(new HeatBar.Mark(need, 2600.0F, HeatBar.FORGE))));
    }
}
