package com.immersivesmithing.block.entity;

import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Заготовки на блоке — до {@link #PILES} стопок, по одной в каждой четверти (как на подставке для остывания): обычные
 * лежат стопкой, маленькие — кучкой насыпью. В каждой четверти — один вид (снизу вверх), каждая заготовка хранит свою
 * температуру: горячую можно положить клещами, остывает она как на воздухе.
 * Четверть: X — 0 / 1 (меньший / больший), Z — + 0 / 2.
 */
public class BlankStackBlockEntity extends BlockEntity {
    public static final int PILES = 4;
    /** Сколько заготовок в одной четверти. */
    public static final int MAX = 8;
    @SuppressWarnings("unchecked")
    private final List<ItemStack>[] piles = new List[]{new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()};

    public BlankStackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BLANK_STACK.get(), pos, state);
    }

    public int count(int q) {
        return piles[q].size();
    }

    /** Всего заготовок на блоке. */
    public int total() {
        int n = 0;
        for (List<ItemStack> p : piles) n += p.size();
        return n;
    }

    /** Самая высокая стопка. */
    public int tallest() {
        int n = 0;
        for (List<ItemStack> p : piles) n = Math.max(n, p.size());
        return n;
    }

    public ItemStack get(int q, int i) {
        return piles[q].get(i);
    }

    /** Вид заготовок в четверти (пусто — четверть свободна). */
    public ItemStack kind(int q) {
        return piles[q].isEmpty() ? ItemStack.EMPTY : piles[q].get(0);
    }

    public boolean accepts(int q, ItemStack stack) {
        return piles[q].size() < MAX && (piles[q].isEmpty() || stack.is(piles[q].get(0).getItem()));
    }

    /** Куда положить: четверть под курсором, если подходит, иначе первая подходящая (сначала с тем же видом); −1 — некуда. */
    public int placeTarget(int preferred, ItemStack stack) {
        if (accepts(preferred, stack)) return preferred;
        for (int q = 0; q < PILES; q++) if (!piles[q].isEmpty() && accepts(q, stack)) return q;
        for (int q = 0; q < PILES; q++) if (accepts(q, stack)) return q;
        return -1;
    }

    /** Откуда снять: четверть под курсором, если в ней что-то есть, иначе первая непустая; −1 — пусто. */
    public int takeTarget(int preferred) {
        if (!piles[preferred].isEmpty()) return preferred;
        for (int q = 0; q < PILES; q++) if (!piles[q].isEmpty()) return q;
        return -1;
    }

    public void add(int q, ItemStack stack) {
        piles[q].add(stack.copyWithCount(1));
        sync();
    }

    public ItemStack takeTop(int q) {
        if (piles[q].isEmpty()) return ItemStack.EMPTY;
        ItemStack out = piles[q].remove(piles[q].size() - 1);
        sync();
        return out;
    }

    public float temperature(int q, int i) {
        return level == null ? Heat.AMBIENT : Heat.of(piles[q].get(i), level);
    }

    /** Самая горячая заготовка на блоке. */
    public float hottest() {
        float t = Heat.AMBIENT;
        for (int q = 0; q < PILES; q++) for (int i = 0; i < piles[q].size(); i++) t = Math.max(t, temperature(q, i));
        return t;
    }

    /** Самая горячая заготовка в четверти. */
    public float hottest(int q) {
        float t = Heat.AMBIENT;
        for (int i = 0; i < piles[q].size(); i++) t = Math.max(t, temperature(q, i));
        return t;
    }

    /** Все заготовки (копия списка). */
    public List<ItemStack> all() {
        List<ItemStack> out = new ArrayList<>();
        for (List<ItemStack> p : piles) out.addAll(p);
        return out;
    }

    public void clear() {
        for (List<ItemStack> p : piles) p.clear();
        sync();
    }

    /** Сколько тиков горит блок под заготовками (раскалённая заготовка на горючем, см. HotSurface). */
    private int burn;

    public static void serverTick(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, BlankStackBlockEntity be) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel server) || be.total() == 0
                || level.getGameTime() % com.immersivesmithing.smithing.HotSurface.STEP != 0) return;
        // вода на заготовках — горячие сразу остывают (закаливать заготовку нечего)
        if (com.immersivesmithing.smithing.WaterQuench.wet(level, pos)) {
            boolean changed = false;
            for (List<ItemStack> pile : be.piles) {
                for (int i = 0; i < pile.size(); i++) {
                    var r = com.immersivesmithing.smithing.WaterQuench.douse(server, pile.get(i),
                            com.immersivesmithing.smithing.Tempering.Medium.WATER, net.minecraft.world.phys.Vec3.atCenterOf(pos));
                    if (r != null && !r.get(0).isEmpty()) {
                        pile.set(i, r.get(0).copyWithCount(1));
                        changed = true;
                    }
                }
            }
            if (changed) be.sync();
        }
        // горят нижние заготовки — они лежат прямо на блоке
        float bottom = Heat.AMBIENT;
        for (int q = 0; q < PILES; q++) if (!be.piles[q].isEmpty()) bottom = Math.max(bottom, be.temperature(q, 0));
        be.burn = com.immersivesmithing.smithing.HotSurface.step(server, pos.below(), bottom, be.burn);
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("HasContent", true); // пустой тег клиент не применяет — флаг пишется всегда
        for (int q = 0; q < PILES; q++) {
            ListTag list = new ListTag();
            for (ItemStack s : piles[q]) list.add(s.save(registries));
            tag.put("Pile" + q, list);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (int q = 0; q < PILES; q++) {
            piles[q].clear();
            for (Tag t : tag.getList("Pile" + q, Tag.TAG_COMPOUND)) {
                ItemStack s = ItemStack.parseOptional(registries, (CompoundTag) t);
                if (!s.isEmpty()) piles[q].add(s);
            }
        }
        // старые миры: одна стопка посередине — в первую четверть
        for (Tag t : tag.getList("Blanks", Tag.TAG_COMPOUND)) {
            ItemStack s = ItemStack.parseOptional(registries, (CompoundTag) t);
            if (!s.isEmpty()) piles[0].add(s);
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
