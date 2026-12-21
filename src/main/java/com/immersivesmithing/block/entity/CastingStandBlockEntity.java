package com.immersivesmithing.block.entity;

import com.immersivesmithing.block.CastingStandBlock;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Литейная подставка со встроенной литейной формой. Держит тигель (предметом, с температурой); под ним, на
 * основании за тиглем (у заднего края блока), — деревянная рамка формы: в неё засыпают песок, слитком делают
 * отпечаток. Разливка — {@link #POUR_TICKS} тиков: тигель наклоняется назад, пока расплав не дойдёт до носика
 * ({@link #TILT_TICKS}), расплав льётся в отпечаток, а тигель наклоняется дальше ({@link #FLOW_TICKS}), потом
 * возвращается. За одну разливку — один слиток.
 * <p>
 * Металл в форме ничего не тикает: заполнение и остывание считаются от момента заливки ({@link #COOL_PER_TICK}).
 */
public class CastingStandBlockEntity extends BlockEntity {
    public static final int TILT_TICKS = 15, FLOW_TICKS = 30, POUR_TICKS = TILT_TICKS * 2 + FLOW_TICKS;
    /** Остывание металла в форме, °C за тик (≈ 30 °C/с: от 1300 до затвердевания — ~10 с). */
    public static final float COOL_PER_TICK = 1.5F;

    private ItemStack crucible = ItemStack.EMPTY;
    private long pourStart = -1;
    // форма
    /** Чем засыпана форма; null — пусто. */
    @Nullable private com.immersivesmithing.smithing.MoldSand sand;
    @Nullable private ResourceLocation imprint;
    /** Сколько металла (половин слитка) ушло в последнюю заливку — для анимации наклона. */
    private int pourCost = Crucible.HALVES;
    private boolean hasMetal;
    private long fillStart, fillTicks = 1;
    private float pourTemp;
    /** Какой металл залит в форму. */
    private com.immersivesmithing.smithing.Alloy pourAlloy = com.immersivesmithing.smithing.Alloy.MITHRIL;

    public CastingStandBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CASTING_STAND.get(), pos, state);
    }

    // ---------------- тигель ----------------

    public ItemStack getCrucible() {
        return crucible;
    }

    public float getTemperature() {
        return crucible.isEmpty() || level == null ? Heat.AMBIENT : Heat.of(crucible, level);
    }

    public Crucible.Data getData() {
        return Crucible.settle(Crucible.of(crucible), getTemperature());
    }

    public boolean isPouring() {
        return pourStart >= 0 && level != null && level.getGameTime() - pourStart < POUR_TICKS;
    }

    public void put(ItemStack stack) {
        crucible = stack.copyWithCount(1);
        changed();
    }

    public ItemStack take() {
        ItemStack out = crucible;
        if (!out.isEmpty()) {
            if (level != null) Crucible.with(out, getData(), level);
            else Crucible.with(out, getData());
        }
        crucible = ItemStack.EMPTY;
        changed();
        return out;
    }

    /** Сколько тиков идёт разливка; −1 — не идёт. Угол наклона по фазам считает рендерер (зависит от уровня металла). */
    public float pourTime(float partialTick) {
        if (pourStart < 0 || level == null) return -1;
        float t = level.getGameTime() + partialTick - pourStart;
        return t <= 0 || t >= POUR_TICKS ? -1 : t;
    }

    /** Сколько металла ушло в последнюю заливку, половин слитка. */
    public int getPourCost() {
        return pourCost;
    }

    /** Вид отпечатка в форме (по предмету, которым вдавили). */
    public com.immersivesmithing.smithing.Alloy.Casting getCasting() {
        Item item = getImprint();
        return item == null ? com.immersivesmithing.smithing.Alloy.Casting.INGOT : com.immersivesmithing.smithing.Alloy.Casting.of(item);
    }

    /** Начать разливку в форму: снять с тигля столько металла, сколько уходит на отпечаток. */
    public void startPour() {
        if (level == null) return;
        long now = level.getGameTime();
        float temp = getTemperature();
        pourAlloy = getData().alloy();
        pourCost = getCasting().halves;
        Crucible.with(crucible, Crucible.pour(getData(), pourCost), level);
        pourStart = now;
        hasMetal = true;
        fillStart = now + TILT_TICKS;
        fillTicks = FLOW_TICKS;
        pourTemp = temp;
        level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.3F, 0.6F);
        changed();
    }

    /**
     * Только для окна JEI (подставка не в мире): разливка в отпечаток imprint, начатая в тик start, — без звуков,
     * сохранения и синхронизации. Тигель — с тем, что в нём останется после разливки.
     */
    public void preview(com.immersivesmithing.smithing.MoldSand sand, Item imprint, ItemStack crucible, long start,
                        float pourTemp, com.immersivesmithing.smithing.Alloy alloy) {
        this.sand = sand;
        this.imprint = BuiltInRegistries.ITEM.getKey(imprint);
        this.crucible = crucible;
        this.pourStart = start;
        this.pourCost = getCasting().halves;
        this.hasMetal = true;
        this.fillStart = start + TILT_TICKS;
        this.fillTicks = FLOW_TICKS;
        this.pourTemp = pourTemp;
        this.pourAlloy = alloy;
    }

    // ---------------- форма ----------------

    public boolean hasSand() {
        return sand != null;
    }

    @Nullable
    public com.immersivesmithing.smithing.MoldSand getSand() {
        return sand;
    }

    /** Чей отпечаток в песке (предмет-слиток); null — песок ровный. */
    @Nullable
    public Item getImprint() {
        return imprint == null ? null : BuiltInRegistries.ITEM.getOptional(imprint).orElse(null);
    }

    public boolean hasMetal() {
        return hasMetal;
    }

    /** Можно ли заливать: песок с отпечатком и пусто. */
    public boolean canPour() {
        return sand != null && imprint != null && !hasMetal;
    }

    public void setSand(@Nullable com.immersivesmithing.smithing.MoldSand sand) {
        this.sand = sand;
        if (sand == null) imprint = null;
        changed();
    }

    public void imprint(Item item) {
        imprint = BuiltInRegistries.ITEM.getKey(item);
        changed();
    }

    /** Веником по песку — отпечаток стёрт, песок ровный. */
    public void clearImprint() {
        imprint = null;
        changed();
    }

    /** Насколько отпечаток заполнен, 0..1. */
    public float fill(float partialTick) {
        if (!hasMetal || level == null) return 0;
        return Math.max(0, Math.min(1, (level.getGameTime() + partialTick - fillStart) / fillTicks));
    }

    /** Металл в форме. */
    public com.immersivesmithing.smithing.Alloy getMoldAlloy() {
        return pourAlloy;
    }

    /** Температура металла в форме. */
    public float getMoldTemperature() {
        if (!hasMetal || level == null) return Heat.AMBIENT;
        long full = fillStart + fillTicks;
        return Math.max(Heat.AMBIENT, pourTemp - COOL_PER_TICK * Math.max(0, level.getGameTime() - full));
    }

    /** Застывание — волна по отпечатку, как проявление детали на наковальне, тиков. */
    public static final int SOLIDIFY_TICKS = 40;
    /** Только для клиента: тик, в который последний раз сыпали искры с фронта волны. */
    public long fxTick;

    /** Тик, когда металл в форме остыл до застывания (с него идёт волна застывания). */
    public long solidifyTick() {
        long full = fillStart + fillTicks;
        return full + (long) Math.ceil(Math.max(0, pourTemp - pourAlloy.solidBelow) / COOL_PER_TICK);
    }

    /** Ход волны застывания: <0 — ещё жидкий, 0..1 — идёт, 1 — застыл. */
    public float solidifyProgress(float partialTick) {
        if (!hasMetal || level == null) return -1;
        return Math.min(1, (level.getGameTime() + partialTick - solidifyTick()) / SOLIDIFY_TICKS);
    }

    /** Отливка готова: отпечаток полон, металл затвердел и волна застывания прошла. */
    public boolean isSolid() {
        return hasMetal && fill(0) >= 1 && solidifyProgress(0) >= 1;
    }

    /** Вынуть отливку — слиток или заготовку (с её температурой); отпечаток в песке остаётся — лей снова. */
    public ItemStack takeIngot() {
        if (!isSolid() || level == null) return ItemStack.EMPTY;
        ItemStack out = Heat.apply(new ItemStack(pourAlloy.cast(getCasting())), getMoldTemperature(), level.getGameTime());
        hasMetal = false;
        changed();
        return out;
    }

    /** Вода на подставке: горячий тигель трескается или резко остывает, отливка в форме сразу застывает и остывает. */
    private void douse(ServerLevel server, BlockPos pos) {
        long now = server.getGameTime();
        net.minecraft.world.phys.Vec3 at = net.minecraft.world.phys.Vec3.atBottomCenterOf(pos).add(0, 0.6, 0);
        boolean changed = false;
        if (!crucible.isEmpty() && pourStart < 0 && getTemperature() >= com.immersivesmithing.smithing.WaterQuench.HOT) {
            com.immersivesmithing.smithing.WaterQuench.fx(server, at, getTemperature());
            crucible = com.immersivesmithing.smithing.WaterQuench.crucible(server, take(), at);
            changed = true;
        }
        if (hasMetal && fill(0) >= 1 && getMoldTemperature() >= com.immersivesmithing.smithing.WaterQuench.HOT) {
            com.immersivesmithing.smithing.WaterQuench.fx(server, at.add(0, -0.3, 0), getMoldTemperature());
            // будто отливка уже давно остыла: застывание прошло, температура — комнатная
            fillStart = now - fillTicks - (long) Math.ceil((pourTemp - Heat.AMBIENT) / COOL_PER_TICK) - 1;
            changed = true;
        }
        if (changed) changed();
    }

    /** Самое горячее на подставке (тигель или отливка в форме) — для ожогов. */
    public float hottest() {
        return Math.max(getTemperature(), getMoldTemperature());
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CastingStandBlockEntity stand) {
        if (level.getGameTime() % 10 == 0 && level instanceof ServerLevel server
                && com.immersivesmithing.smithing.WaterQuench.wet(level, pos)) stand.douse(server, pos);
        // расплав в тигле булькает только пока льют
        if (!stand.crucible.isEmpty() && stand.pourStart >= 0) Crucible.bubble(level, pos, stand.getData(), stand.getTemperature());
        // металл в форме застывает — шипит
        if (stand.hasMetal && level.getGameTime() == stand.solidifyTick()) {
            level.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 1.2F);
        }
        if (stand.pourStart < 0) return;
        long t = level.getGameTime() - stand.pourStart;
        if (t >= POUR_TICKS) {
            stand.pourStart = -1;
            stand.changed();
            return;
        }
        if (t >= TILT_TICKS && t <= TILT_TICKS + FLOW_TICKS && level instanceof ServerLevel server) {
            // шипит и дымит там, где струя падает в отпечаток
            var dir = state.getValue(CastingStandBlock.FACING);
            double k = (8 - CastingStandBlock.IMPRINT_Z) / 16.0;
            double x = pos.getX() + 0.5 + dir.getStepX() * k, z = pos.getZ() + 0.5 + dir.getStepZ() * k;
            double y = pos.getY() + (CastingStandBlock.SAND_TOP + CastingStandBlock.BASE) / 16.0;
            if (t % 4 == 0) server.sendParticles(ParticleTypes.SMOKE, x, y + 0.05, z, 1, 0.03, 0.02, 0.03, 0.01);
            if (t % 3 == 0) server.sendParticles(ParticleTypes.LAVA, x, y, z, 1, 0.02, 0.0, 0.02, 0.0);
            if (t % 10 == 0) level.playSound(null, pos, SoundEvents.LAVA_AMBIENT, SoundSource.BLOCKS, 0.6F, 1.4F);
            if (t == TILT_TICKS + FLOW_TICKS) level.playSound(null, pos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.6F);
        }
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // флаг пишется всегда: пустой тег клиент не применяет — снятый тигель оставался бы на подставке у клиента
        tag.putBoolean("HasCrucible", !crucible.isEmpty());
        if (!crucible.isEmpty()) tag.put("Crucible", crucible.save(registries));
        if (pourStart >= 0) tag.putLong("PourStart", pourStart);
        if (sand != null) tag.putString("SandType", sand.id());
        tag.putInt("PourCost", pourCost);
        if (imprint != null) tag.putString("Imprint", imprint.toString());
        if (hasMetal) {
            tag.putLong("FillStart", fillStart);
            tag.putLong("FillTicks", fillTicks);
            tag.putFloat("PourTemp", pourTemp);
            tag.putString("PourAlloy", pourAlloy.id());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        crucible = tag.contains("Crucible") ? ItemStack.parseOptional(registries, tag.getCompound("Crucible")) : ItemStack.EMPTY;
        pourStart = tag.contains("PourStart") ? tag.getLong("PourStart") : -1;
        sand = tag.contains("SandType") ? com.immersivesmithing.smithing.MoldSand.byId(tag.getString("SandType"))
                : tag.getBoolean("Sand") ? com.immersivesmithing.smithing.MoldSand.SAND : null;
        pourCost = tag.contains("PourCost") ? tag.getInt("PourCost") : Crucible.HALVES;
        imprint = tag.contains("Imprint") ? ResourceLocation.tryParse(tag.getString("Imprint")) : null;
        hasMetal = tag.contains("FillStart");
        fillStart = tag.getLong("FillStart");
        fillTicks = Math.max(1, tag.getLong("FillTicks"));
        pourTemp = tag.getFloat("PourTemp");
        pourAlloy = com.immersivesmithing.smithing.Alloy.byId(tag.getString("PourAlloy"));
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
