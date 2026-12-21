package com.immersivesmithing.block.entity;

import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Стоящий тигель: содержимое ({@link Crucible.Data}) и температура (якорем {@link Heat} — остывает на воздухе
 * без тиков). Поставленный горячим — остывает; расплав в нём застывает ниже {@link Crucible#SOLID_BELOW}.
 */
public class CrucibleBlockEntity extends BlockEntity {
    private Crucible.Data data = Crucible.Data.EMPTY;
    @Nullable private Heat heat;
    /** Только для клиента: насколько открыта крышка (анимация в рендерере). */
    public float lid;
    public long lidNanos;
    /** Клиент: с какой стороны смотрит камера сцены (градусы, кратно 90) — туда, налево от неё, уносят крышку. */
    public float lidYaw;

    public CrucibleBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CRUCIBLE.get(), pos, state);
    }

    /** Кварцевый ли тигель (тот же блок-энтити у обоих). */
    public boolean isQuartz() {
        return getBlockState().is(com.immersivesmithing.registry.ModBlocks.QUARTZ_CRUCIBLE.get());
    }

    public Crucible.Data getData() {
        return level == null ? data : Crucible.settle(data, getTemperature());
    }

    public float getTemperature() {
        return heat == null || level == null ? Heat.AMBIENT : heat.at(level.getGameTime(), Crucible.coolRate(data));
    }

    /** Сколько стенки тигля прогреваются от налитого расплава, тиков. */
    public static final int WALL_HEAT_TICKS = 160;
    /** Налили расплав: с какой температуры и когда начали греться стенки (стенки краснеют не сразу). */
    private float wallFrom = Heat.AMBIENT;
    private long wallStart = Long.MIN_VALUE;

    /**
     * Температура стенок (для вида): после заливки расплава стенки догоняют его жар плавно, за
     * {@link #WALL_HEAT_TICKS}; металл внутри — горячий сразу.
     */
    public float getWallTemperature(float partialTick) {
        float t = getTemperature();
        if (level == null || wallStart == Long.MIN_VALUE || t <= wallFrom) return t;
        float k = (level.getGameTime() - wallStart + partialTick) / WALL_HEAT_TICKS;
        if (k >= 1) return t;
        k = Math.max(0, k);
        k = k * k * (3 - 2 * k);
        return wallFrom + (t - wallFrom) * k;
    }

    /** Температура тигля сейчас (в него налили расплав). */
    public void setTemperature(float t) {
        if (level == null) return;
        wallFrom = getWallTemperature(0);
        wallStart = level.getGameTime();
        heat = new Heat(t, level.getGameTime());
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }

    public void setData(Crucible.Data data) {
        // жар — на «сейчас»: скорость остывания зависит от металла внутри и не должна лечь задним числом
        if (heat != null && level != null) heat = new Heat(getTemperature(), level.getGameTime());
        this.data = data;
        changed();
    }

    /** Тигель как предмет — с содержимым и температурой. */
    public ItemStack toItem() {
        ItemStack out = Crucible.with(new ItemStack(isQuartz() ? ModItems.QUARTZ_CRUCIBLE.get() : ModItems.CRUCIBLE.get()), getData());
        if (level != null) Heat.apply(out, getTemperature(), level.getGameTime());
        return out;
    }

    /** Поставили тигель-предмет: взять его содержимое и температуру. */
    public void fromItem(ItemStack stack) {
        data = Crucible.of(stack);
        heat = level == null ? null : new Heat(Heat.of(stack, level), level.getGameTime());
        changed();
    }

    // ---------- Растрескивание (вода на горячем, расплав мифрила/адамантия в глиняном) ----------

    /** За сколько тиков тигель покрывается трещинами (как блок под киркой) и разваливается. */
    public static final int CRACK_TICKS = 24;
    /** Когда начал трескаться (игровой тик); −1 — цел. Клиент по нему рисует трещины. */
    private long crackStart = -1;

    public boolean isCracking() {
        return crackStart >= 0;
    }

    /** Стадия трещин 0..9 (как у блока под киркой); −1 — цел. */
    public int crackStage(float partialTick) {
        if (crackStart < 0 || level == null) return -1;
        float k = (level.getGameTime() - crackStart + partialTick) / CRACK_TICKS;
        return Math.max(0, Math.min(9, (int) (k * 10)));
    }

    /** Начать трескаться: трещины растут {@link #CRACK_TICKS}, потом тигель разваливается. */
    public void startCrack() {
        if (crackStart >= 0 || level == null) return;
        crackStart = level.getGameTime();
        level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.DECORATED_POT_HIT,
                net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 0.6F);
        changed();
    }

    /** Ход растрескивания; true — тигель развалился (блока больше нет). */
    public boolean tickCrack(net.minecraft.server.level.ServerLevel server) {
        if (crackStart < 0) return false;
        long crack = server.getGameTime() - crackStart;
        if (crack < CRACK_TICKS) {
            if (crack % 6 == 5) server.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.DECORATED_POT_HIT,
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 0.5F + crack / (float) CRACK_TICKS * 0.5F);
            return false;
        }
        BlockState state = getBlockState();
        Crucible.Data d = getData();
        float t = getTemperature();
        // разлом как у сломанного блока: осколки и звук
        server.levelEvent(2001, worldPosition, Block.getId(state));
        server.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.DECORATED_POT_SHATTER,
                net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 0.8F);
        boolean wet = state.hasProperty(com.immersivesmithing.block.Waterlog.WATERLOGGED)
                && state.getValue(com.immersivesmithing.block.Waterlog.WATERLOGGED);
        server.setBlock(worldPosition, wet ? net.minecraft.world.level.block.Blocks.WATER.defaultBlockState()
                : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        // половина содержимого — на землю (в воде — уже остывшая)
        boolean cold = wet || com.immersivesmithing.smithing.WaterQuench.wet(server, worldPosition);
        double x = worldPosition.getX() + 0.5, y = worldPosition.getY() + 0.3, z = worldPosition.getZ() + 0.5;
        for (ItemStack s : Crucible.crackRemains(d)) {
            if (!cold) Heat.apply(s, t, server.getGameTime());
            net.minecraft.world.entity.item.ItemEntity e = new net.minecraft.world.entity.item.ItemEntity(server, x, y, z, s);
            e.setDefaultPickUpDelay();
            server.addFreshEntity(e);
        }
        if (!cold && d.metal() > 0) {
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, x, y, z, 6, 0.15, 0.05, 0.15, 0);
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, x, y, z, 10, 0.15, 0.05, 0.15, 0.02);
        }
        return true;
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // предмет ↔ блок: при установке и при выпадении содержимое и жар переходят компонентами
    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        data = input.getOrDefault(ModDataComponents.CRUCIBLE.get(), Crucible.Data.EMPTY);
        heat = input.get(ModDataComponents.HEAT.get());
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        Crucible.Data d = getData();
        if (!d.isEmpty()) components.set(ModDataComponents.CRUCIBLE.get(), d);
        float t = getTemperature();
        if (level != null && t > Heat.AMBIENT + 5) components.set(ModDataComponents.HEAT.get(), new Heat(t, level.getGameTime()));
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove("Crucible");
        tag.remove("Heat");
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        Crucible.Data.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), data)
                .ifSuccess(t -> tag.put("Crucible", t));
        if (heat != null) Heat.CODEC.encodeStart(NbtOps.INSTANCE, heat).ifSuccess(t -> tag.put("Heat", t));
        if (wallStart != Long.MIN_VALUE) {
            tag.putFloat("WallFrom", wallFrom);
            tag.putLong("WallStart", wallStart);
        }
        // пишется всегда: пустой тег клиент не применяет
        tag.putLong("CrackStart", crackStart);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        data = tag.contains("Crucible")
                ? Crucible.Data.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("Crucible"))
                .result().orElse(Crucible.Data.EMPTY)
                : Crucible.Data.EMPTY;
        heat = tag.contains("Heat") ? Heat.CODEC.parse(NbtOps.INSTANCE, tag.get("Heat")).result().orElse(null) : null;
        wallFrom = tag.contains("WallFrom") ? tag.getFloat("WallFrom") : Heat.AMBIENT;
        wallStart = tag.contains("WallStart") ? tag.getLong("WallStart") : Long.MIN_VALUE;
        crackStart = tag.contains("CrackStart") ? tag.getLong("CrackStart") : -1;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
