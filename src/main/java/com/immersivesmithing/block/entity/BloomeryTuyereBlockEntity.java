package com.immersivesmithing.block.entity;

import com.immersivesmithing.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Фурма в подставке штукофена: мехи дуют в неё — воздух снизу уходит в горн печи. */
public class BloomeryTuyereBlockEntity extends BlockEntity implements Blowable {
    public BloomeryTuyereBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BLOOMERY_TUYERE.get(), pos, state);
    }

    /** Летка штукофена, в нижний ряд которого встроена эта фурма. */
    @Nullable
    private BloomeryTapBlockEntity tap() {
        if (level == null) return null;
        // летка — на блок выше фурмы (фурмы — в подставке из гладкого камня)
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (level.getBlockEntity(worldPosition.offset(dx, 1, dz)) instanceof BloomeryTapBlockEntity t && t.isFormed()
                    && t.inRing(worldPosition)) return t;
        }
        return null;
    }

    @Override
    public boolean canPump() {
        BloomeryTapBlockEntity t = tap();
        return t != null && t.canPump();
    }

    @Override
    public boolean blow() {
        BloomeryTapBlockEntity t = tap();
        return t != null && t.blow();
    }

    @Override
    public BlockPos blowPos() {
        BloomeryTapBlockEntity t = tap();
        return t != null ? t.blowPos() : worldPosition;
    }
}
