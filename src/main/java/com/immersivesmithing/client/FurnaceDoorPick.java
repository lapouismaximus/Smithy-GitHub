package com.immersivesmithing.client;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.block.MeltingFurnaceBlock;
import com.immersivesmithing.block.entity.MeltingFurnaceBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Открытая дверца плавильной печи торчит перед печью, в соседней клетке. Ванильный луч взгляда проверяет форму блока
 * только в клетках, через которые идёт, — дверца пропускала взгляд и клик сквозь себя, если луч не задевал саму печь.
 * Здесь луч дополнительно проверяется по открытым дверцам рядом: попал в дверцу ближе, чем во что-то другое, —
 * цель взгляда — печь (точка попадания прижата к её клетке, иначе сервер не примет клик).
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID, value = Dist.CLIENT)
public final class FurnaceDoorPick {
    private FurnaceDoorPick() {}

    /** Рамка выделения — по дверце (GameRenderer#pick в начале кадра уже выбрал цель). */
    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        retarget(event.getPartialTick().getGameTimeDeltaPartialTick(true));
    }

    /**
     * Клик: Minecraft#tick заново выбирает цель взгляда прямо перед обработкой клавиш, и подмена из кадра стирается —
     * поэтому цель подменяется ещё раз здесь, перед тем как клик пойдёт в блок.
     */
    @SubscribeEvent
    public static void onClick(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        retarget(1.0F);
    }

    private static void retarget(float partial) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        var level = mc.level;
        if (player == null || level == null || mc.screen != null) return;
        Vec3 eye = player.getEyePosition(partial);
        double reach = player.blockInteractionRange();
        Vec3 end = eye.add(player.getViewVector(partial).scale(reach));
        HitResult current = mc.hitResult;
        double best = current != null && current.getType() != HitResult.Type.MISS
                ? current.getLocation().distanceToSqr(eye) : reach * reach;

        BlockHitResult found = null;
        BlockPos min = BlockPos.containing(Math.min(eye.x, end.x) - 1, Math.min(eye.y, end.y) - 1, Math.min(eye.z, end.z) - 1);
        BlockPos max = BlockPos.containing(Math.max(eye.x, end.x) + 1, Math.max(eye.y, end.y) + 1, Math.max(eye.z, end.z) + 1);
        for (BlockPos p : BlockPos.betweenClosed(min, max)) {
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof MeltingFurnaceBlock) || s.getValue(MeltingFurnaceBlock.HALF) != DoubleBlockHalf.UPPER) continue;
            if (!(level.getBlockEntity(p.below()) instanceof MeltingFurnaceBlockEntity f) || !f.isDoorOpen()) continue;
            BlockHitResult hit = MeltingFurnaceBlock.openDoorShape(s.getValue(MeltingFurnaceBlock.FACING)).clip(eye, end, p);
            if (hit == null) continue;
            double d = hit.getLocation().distanceToSqr(eye);
            if (d >= best) continue;
            best = d;
            // точка — в пределах клетки печи (сервер отвергает клик дальше блока)
            Vec3 l = hit.getLocation();
            Vec3 clamped = new Vec3(clamp(l.x, p.getX()), clamp(l.y, p.getY()), clamp(l.z, p.getZ()));
            found = new BlockHitResult(clamped, hit.getDirection(), p.immutable(), false);
        }
        if (found != null) {
            mc.hitResult = found;
            mc.crosshairPickEntity = null;
        }
    }

    private static double clamp(double v, int cell) {
        return Math.max(cell + 0.001, Math.min(cell + 0.999, v));
    }
}
