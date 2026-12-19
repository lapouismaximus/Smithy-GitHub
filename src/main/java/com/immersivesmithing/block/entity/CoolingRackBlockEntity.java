package com.immersivesmithing.block.entity;

import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Подставка для остывания: плита разбита на 4 четверти (место i: половина по X — i % 2, по Z — i / 2). Предмет
 * занимает свою четверть; клинок — половину плиты вдоль Z (хранится в передней четверти i = 0 / 1, задняя i + 2
 * занята им). Металл остывает на ней как на воздухе — его температура хранится на самом предмете ({@link Heat}).
 */
public class CoolingRackBlockEntity extends BlockEntity {
    public static final int SLOTS = 4;
    private final ItemStack[] slots = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
    /** Для предмета в месте i уже бросали жребий на трещину от холода (один раз за то, что лежит). */
    private final boolean[] chilled = new boolean[SLOTS];

    public CoolingRackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COOLING_RACK.get(), pos, state);
    }

    /** Клинок — длинный, занимает половину плиты (две четверти вдоль Z). */
    public static boolean isLong(ItemStack stack) {
        return com.immersivesmithing.smithing.ToolParts.isBlade(stack);
    }

    /** Чей предмет лежит в четверти q (её место или место клинка, который её накрывает); −1 — свободна. */
    public int owner(int q) {
        if (!slots[q].isEmpty()) return q;
        if (q >= 2 && isLong(slots[q - 2])) return q - 2;
        return -1;
    }

    /** Место, куда ляжет предмет, если класть в четверть q: клинок — в переднюю четверть своей половины. */
    public static int slotFor(int q, ItemStack stack) {
        return isLong(stack) ? q % 2 : q;
    }

    /** Поместится ли предмет в четверть q (клинку нужна вся половина). */
    public boolean canPut(int q, ItemStack stack) {
        if (!isLong(stack)) return owner(q) < 0;
        int base = q % 2;
        return owner(base) < 0 && owner(base + 2) < 0;
    }

    public ItemStack get(int slot) {
        return slots[slot];
    }

    public void put(int slot, ItemStack stack) {
        slots[slot] = stack.copyWithCount(1);
        chilled[slot] = false;
        sync();
    }

    public ItemStack take(int slot) {
        ItemStack out = slots[slot];
        slots[slot] = ItemStack.EMPTY;
        chilled[slot] = false;
        sync();
        return out;
    }

    public float temperature(int slot) {
        return slots[slot].isEmpty() || level == null ? Heat.AMBIENT : Heat.of(slots[slot], level);
    }

    public boolean isEmpty() {
        for (ItemStack s : slots) if (!s.isEmpty()) return false;
        return true;
    }

    /** Как часто досчитывать холод снизу и проверять воду, тики. */
    private static final int STEP = 10;

    /**
     * Насколько быстрее остывает металл на подставке от холодного блока под ней: снег — на 25 %, лёд — на 50 %, синий
     * лёд — на 75 %. Блок не тратится; убрали — ускорение пропало.
     */
    public static float coldBonus(BlockState below) {
        if (below.is(net.minecraft.world.level.block.Blocks.BLUE_ICE)) return 0.75F;
        if (below.is(net.minecraft.world.level.block.Blocks.ICE)) return 0.50F;
        if (below.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK)) return 0.25F;
        return 0;
    }

    /**
     * Шанс, что раскалённый металл треснет от холода снизу: снег — 10 %, лёд — 20 %, синий лёд — 30 %. Жребий —
     * один раз на предмет, когда он раскалён (от {@link #CRACK_FROM}) и под подставкой холодный блок.
     */
    public static float crackChance(BlockState below) {
        if (below.is(net.minecraft.world.level.block.Blocks.BLUE_ICE)) return 0.30F;
        if (below.is(net.minecraft.world.level.block.Blocks.ICE)) return 0.20F;
        if (below.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK)) return 0.10F;
        return 0;
    }

    /** С какой температуры металл может треснуть от холода снизу (раскалённый — без перчаток в руки не взять). */
    public static final float CRACK_FROM = 400.0F;

    /** Самая горячая вещь на подставке. */
    public float hottest() {
        float t = Heat.AMBIENT;
        for (int i = 0; i < SLOTS; i++) t = Math.max(t, temperature(i));
        return t;
    }

    public static void serverTick(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, CoolingRackBlockEntity rack) {
        if (level.getGameTime() % STEP != 0 || rack.isEmpty() || !(level instanceof net.minecraft.server.level.ServerLevel server)) return;
        long now = level.getGameTime();
        boolean changed = false;
        // вода налилась или натекла — горячее закаливается / остывает, как в воде
        if (com.immersivesmithing.smithing.WaterQuench.wet(level, pos)) {
            for (int i = 0; i < SLOTS; i++) {
                var r = com.immersivesmithing.smithing.WaterQuench.douse(server, rack.slots[i],
                        com.immersivesmithing.smithing.Tempering.Medium.WATER, net.minecraft.world.phys.Vec3.atCenterOf(pos));
                if (r == null) continue;
                rack.slots[i] = r.get(0).isEmpty() ? ItemStack.EMPTY : r.get(0).copyWithCount(1);
                for (int k = 1; k < r.size(); k++) {
                    net.minecraft.world.Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, r.get(k));
                }
                changed = true;
            }
        }
        // холод снизу: металл остывает быстрее, а раскалённый может треснуть
        BlockState below = level.getBlockState(pos.below());
        float bonus = coldBonus(below);
        if (bonus > 0) {
            float crack = crackChance(below);
            for (int i = 0; i < SLOTS; i++) {
                ItemStack s = rack.slots[i];
                if (s.isEmpty() || !s.has(com.immersivesmithing.registry.ModDataComponents.HEAT.get())) continue;
                float t = Heat.of(s, level);
                boolean metal = !com.immersivesmithing.smithing.Crucible.is(s) && !com.immersivesmithing.smithing.Scrap.is(s);
                if (metal && !rack.chilled[i] && t >= CRACK_FROM) {
                    rack.chilled[i] = true;
                    changed = true;
                    if (level.random.nextFloat() < crack) {
                        ItemStack scrap = com.immersivesmithing.smithing.Scrap.cracked(s);
                        Heat.apply(scrap, t, now);
                        rack.slots[i] = scrap;
                        net.minecraft.world.phys.Vec3 at = net.minecraft.world.phys.Vec3.atCenterOf(pos);
                        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.DECORATED_POT_SHATTER,
                                net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 0.9F);
                        server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, at.x, at.y + 0.1, at.z,
                                8, 0.2, 0.05, 0.2, 0.01);
                        continue;
                    }
                }
                float rate = com.immersivesmithing.smithing.Crucible.is(s)
                        ? com.immersivesmithing.smithing.Crucible.coolRate(com.immersivesmithing.smithing.Crucible.of(s)) : Heat.COOL_PER_TICK;
                Heat.apply(s, Math.max(Heat.AMBIENT, t - rate * bonus * STEP), now);
                changed = true;
            }
        }
        if (changed) rack.sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("HasContent", true); // пустой тег клиент не применяет — флаг пишется всегда
        for (int i = 0; i < SLOTS; i++) {
            if (!slots[i].isEmpty()) tag.put("Slot" + i, slots[i].save(registries));
            if (chilled[i]) tag.putBoolean("Chilled" + i, true);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (int i = 0; i < SLOTS; i++) {
            slots[i] = tag.contains("Slot" + i) ? ItemStack.parseOptional(registries, tag.getCompound("Slot" + i)) : ItemStack.EMPTY;
            chilled[i] = tag.getBoolean("Chilled" + i);
        }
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
