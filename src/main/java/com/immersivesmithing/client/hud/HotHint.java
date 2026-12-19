package com.immersivesmithing.client.hud;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.MeltingFurnaceBlock;
import com.immersivesmithing.block.entity.BlankStackBlockEntity;
import com.immersivesmithing.block.entity.CastingStandBlockEntity;
import com.immersivesmithing.block.entity.CoolingRackBlockEntity;
import com.immersivesmithing.block.entity.CrucibleBlockEntity;
import com.immersivesmithing.block.entity.MetalVesselBlockEntity;
import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.block.entity.SmithingForgeBlockEntity;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Риск ожога у металла (или тигля), на который смотришь: «Горячий» — взять рукой можно, «Очень горячий» — обожжёт
 * руку (голую — с 100 °C, в перчатках — выше оранжевого каления). Строкой в табличках фартука ({@link #line}).
 */
public final class HotHint {
    private HotHint() {}

    /** Строка риска ожога для блока; null — брать нечего или не горячо. */
    @org.jetbrains.annotations.Nullable
    public static Component line(Minecraft mc, BlockPos pos) {
        if (mc.level == null || mc.player == null) return null;
        return Heat.touchHint(mc.player, temperature(mc, pos));
    }

    /** Добавить строку ожога после заголовка таблички (если горячо). */
    public static void insert(Minecraft mc, BlockPos pos, java.util.List<Component> lines) {
        Component hot = line(mc, pos);
        if (hot != null) lines.add(Math.min(1, lines.size()), hot);
    }
    /** Температура того, что можно взять рукой с этого блока; комнатная — если брать нечего. */
    private static float temperature(Minecraft mc, BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        if (state.getBlock() instanceof MeltingFurnaceBlock) {
            var f = MeltingFurnaceBlock.furnace(mc.level, pos, state);
            return f == null || f.getContent().isEmpty() || !f.isDoorOpen() ? Heat.AMBIENT : f.getContentTemp();
        }
        BlockEntity be = mc.level.getBlockEntity(pos);
        if (be instanceof SmithingForgeBlockEntity f) return f.getContent().isEmpty() ? Heat.AMBIENT : f.getTemperature();
        if (be instanceof SmithingAnvilBlockEntity a) return a.isEmpty() ? Heat.AMBIENT : a.getTemperature();
        if (be instanceof CrucibleBlockEntity c) return c.getTemperature();
        if (be instanceof MetalVesselBlockEntity v) return v.isEmpty() ? Heat.AMBIENT : v.getTemperature();
        if (be instanceof CoolingRackBlockEntity r) return r.hottest();
        if (be instanceof BlankStackBlockEntity b) return b.hottest();
        if (be instanceof CastingStandBlockEntity s) {
            float t = s.getCrucible().isEmpty() ? Heat.AMBIENT : s.getTemperature();
            return s.hasMetal() ? Math.max(t, s.getMoldTemperature()) : t;
        }
        return Heat.AMBIENT;
    }
}
