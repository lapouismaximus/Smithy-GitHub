package com.immersivesmithing.block.entity;

import com.immersivesmithing.block.MeltingFurnaceBlock;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Плавильная печь (нижняя часть хранит всё): топка с топливом и закрытая камера с дверцей, в камере — один тигель
 * (или сырой тигель на обжиг). Важна температура <b>камеры</b>: она медленно разогревается к пределу топки и медленно
 * остывает (кладка держит жар); тигель внутри догоняет камеру. Пределы: уголь — {@link #COAL_BASE}, ифритовый уголь
 * (горит первым) — {@link #BLAZE_BASE}; мехами — до {@link #COAL_BLAST} / {@link #BLAZE_BLAST}. Открытая дверца выпускает жар ({@link #DOOR_LOSS}).
 * Мехи — как у горна ({@link Blowable}).
 */
public class MeltingFurnaceBlockEntity extends BlockEntity implements Blowable {
    public static final int MAX_FUEL = 1600 * 32 * SmithingForgeBlockEntity.COAL_BURN_MULT;
    /** Уголь: 1400 °C, мехами до 2000 °C; ифритовый уголь (горит первым): 2000 °C, мехами до 2600 °C. */
    public static final float COAL_BASE = 1400, COAL_BLAST = 2000, BLAZE_BASE = 2000, BLAZE_BLAST = 2600;
    /** Открытая дверца выпускает жар: предел камеры ниже на столько. */
    public static final float DOOR_LOSS = 600;
    /** Разогрев камеры, °C за тик (без мехов: от холодной до 1400 — около 2 мин; мехи — до ×2,5). */
    public static final float HEAT_UP = 0.6F;
    /** Остывание камеры: горит, но горячее предела (мехи перестали) / погасла, дверца закрыта / дверца открыта. */
    public static final float COOL_LIT = 0.3F, COOL_CLOSED = 0.08F, COOL_OPEN = 0.5F;
    /** Тигель внутри догоняет камеру, °C за тик. */
    public static final float CONTENT_RATE = 2.0F;
    public static final float AIR_PER_PUMP = 0.35F;
    public static final int AIR_FADE_TICKS = 140, PUMP_COOLDOWN = 20;

    private int fuel, blazeFuel;
    private boolean lit, door;
    private float air;
    private long lastPump = -100;
    private float chamber = Heat.AMBIENT;
    private ItemStack content = ItemStack.EMPTY;
    private float contentTemp = Heat.AMBIENT;
    private int fireTicks, crackTicks;
    /** Тик, когда сырой тигель обжёгся (с него — волна «сырой → обожжённый»); −1 — не было. */
    private long firedAt = -1;
    /** Только для клиента: насколько открыта дверца (анимация). */
    public float doorAnim;
    public long doorNanos;

    public MeltingFurnaceBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MELTING_FURNACE.get(), pos, state);
    }

    // ---------------- чтение ----------------

    public boolean isLit() {
        return lit;
    }

    public boolean isDoorOpen() {
        return door;
    }

    public int getFuel() {
        return fuel;
    }

    public boolean isBlazing() {
        return blazeFuel > 0;
    }

    public float getChamber() {
        return chamber;
    }

    public ItemStack getContent() {
        return content;
    }

    public float getContentTemp() {
        return contentTemp;
    }

    public float getAir() {
        return air;
    }

    public long getFiredAt() {
        return firedAt;
    }

    public float getFireProgress() {
        return fireTicks / (float) SmithingForgeBlockEntity.FIRE_TICKS;
    }

    /** Предел, к которому идёт камера сейчас. */
    public float getCap() {
        if (!lit) return Heat.AMBIENT;
        float base = isBlazing() ? BLAZE_BASE : COAL_BASE, blast = isBlazing() ? BLAZE_BLAST : COAL_BLAST;
        float cap = base + (blast - base) * Math.min(1.0F, air / 0.8F);
        return door ? Math.max(Heat.AMBIENT, cap - DOOR_LOSS) : cap;
    }

    // ---------------- действия ----------------

    @Override
    public BlockPos blowPos() {
        return worldPosition;
    }

    @Override
    public boolean canPump() {
        return level != null && level.getGameTime() - lastPump >= PUMP_COOLDOWN;
    }

    @Override
    public boolean blow() {
        if (level == null || !canPump()) return false;
        // розжиг — как у горна: тлеющую растопку раздувают, после PUMPS_TO_LIGHT качков печь загорается
        if (isSmoldering()) {
            lastPump = level.getGameTime();
            pumps++;
            smolderTicks = SmithingForgeBlockEntity.SMOLDER_TICKS;
            smoke(10);
            if (pumps >= SmithingForgeBlockEntity.PUMPS_TO_LIGHT) lightUp();
            sync();
            return true;
        }
        if (!lit) return false;
        lastPump = level.getGameTime();
        air = Math.min(1.0F, air + AIR_PER_PUMP);
        sync();
        return true;
    }

    /** Печь, как и горн, топят только углём: каменным, древесным или ифритовым. */
    public static boolean isFuel(ItemStack stack) {
        return SmithingForgeBlockEntity.isFuel(stack);
    }

    // ---------------- розжиг (как у горна) ----------------

    /** Растопка в топке (бумага, палки), тлеет ещё столько тиков, сколько раз раздули. */
    private final java.util.List<ItemStack> kindlingItems = new java.util.ArrayList<>();
    private int smolderTicks, pumps;

    public int getKindling() {
        return kindlingItems.size();
    }

    public java.util.List<ItemStack> getKindlingItems() {
        return kindlingItems;
    }

    public boolean isSmoldering() {
        return smolderTicks > 0;
    }

    public int getSmolderTicks() {
        return smolderTicks;
    }

    public int getPumps() {
        return pumps;
    }

    /** Положить растопку: только в негорящую топку, до {@link SmithingForgeBlockEntity#KINDLING_NEEDED} штук. */
    public boolean addKindling(ItemStack stack) {
        if (lit || isSmoldering() || getKindling() >= SmithingForgeBlockEntity.KINDLING_NEEDED) return false;
        kindlingItems.add(stack.copyWithCount(1));
        sync();
        return true;
    }

    /** Уголь: в горящую топку — всегда, в холодную — только на полную растопку. */
    public boolean canTakeFuel() {
        return lit || getKindling() >= SmithingForgeBlockEntity.KINDLING_NEEDED;
    }

    public boolean canTakeFuel(ItemStack stack) {
        return canTakeFuel() || (!isSmoldering() && stack.is(ModItems.BLAZE_COAL.get()));
    }

    /** Чем топили в последний раз — его и видно кусками в топке. */
    private ItemStack fuelItem = new ItemStack(net.minecraft.world.item.Items.COAL);

    public ItemStack getFuelItem() {
        return fuelItem;
    }

    /** Сколько кусков топлива видно в топке: кусок — один положенный уголь; полная топка — 32 угля, 4 слоя по 2 × 4. */
    public static final int MAX_PIECES = 32;

    public int getFuelPieces() {
        int per = SmithingForgeBlockEntity.FUEL_PER_PIECE;
        return Math.min(MAX_PIECES, (fuel + per - 1) / per);
    }

    public boolean addFuel(ItemStack stack) {
        if (!isFuel(stack)) return false;
        int burn = stack.getBurnTime(RecipeType.SMELTING) * SmithingForgeBlockEntity.COAL_BURN_MULT;
        if (burn <= 0 || fuel + burn > MAX_FUEL) return false;
        fuel += burn;
        if (stack.is(ModItems.BLAZE_COAL.get())) blazeFuel += burn;
        fuelItem = stack.copyWithCount(1);
        sync();
        return true;
    }

    /** Разжечь сразу: ифритовым порошком или огнивом по ифритовому углю. */
    public SmithingForgeBlockEntity.Ignite igniteNow() {
        if (lit || isSmoldering()) return SmithingForgeBlockEntity.Ignite.BURNING;
        if (fuel <= 0) return SmithingForgeBlockEntity.Ignite.NO_FUEL;
        lightUp();
        return SmithingForgeBlockEntity.Ignite.LIT;
    }

    /** Поджечь растопку огнивом (нужны растопка и уголь): она тлеет, пока её не раздуют мехами. */
    public SmithingForgeBlockEntity.Ignite ignite() {
        if (lit || isSmoldering()) return SmithingForgeBlockEntity.Ignite.BURNING;
        if (isBlazing()) return igniteNow();
        if (getKindling() < SmithingForgeBlockEntity.KINDLING_NEEDED) return SmithingForgeBlockEntity.Ignite.NO_KINDLING;
        if (fuel <= 0) return SmithingForgeBlockEntity.Ignite.NO_FUEL;
        smolderTicks = SmithingForgeBlockEntity.SMOLDER_TICKS;
        pumps = 0;
        sync();
        return SmithingForgeBlockEntity.Ignite.OK;
    }

    /** Растопка разгорелась: она сгорела, дальше горит уголь. */
    private void lightUp() {
        smolderTicks = 0;
        pumps = 0;
        kindlingItems.clear();
        setLit(true);
        if (level != null) level.playSound(null, worldPosition, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.8F, 0.9F);
    }

    /** Дым из топки (у дверцы снизу) — растопка тлеет. */
    private void smoke(int count) {
        if (!(level instanceof ServerLevel server)) return;
        var dir = getBlockState().getValue(MeltingFurnaceBlock.FACING);
        double k = 7.5 / 16.0;
        server.sendParticles(ParticleTypes.SMOKE, worldPosition.getX() + 0.5 + dir.getStepX() * k, worldPosition.getY() + 0.3,
                worldPosition.getZ() + 0.5 + dir.getStepZ() * k, count, 0.12, 0.04, 0.12, 0.01);
    }

    public void toggleDoor() {
        door = !door;
        if (level != null) {
            level.playSound(null, worldPosition.above(), door ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                    SoundSource.BLOCKS, 0.7F, 0.8F);
        }
        sync();
    }

    /** Можно ли поставить в камеру: тигель или сырой тигель на обжиг. */
    public static boolean accepts(ItemStack stack) {
        return Crucible.is(stack) || SmithingForgeBlockEntity.isRawCrucible(stack);
    }

    public boolean insert(ItemStack stack) {
        if (!content.isEmpty() || level == null || !accepts(stack)) return false;
        contentTemp = Heat.of(stack, level);
        content = stack.copyWithCount(1);
        content.remove(ModDataComponents.HEAT.get());
        fireTicks = 0;
        crackTicks = 0;
        sync();
        return true;
    }

    public ItemStack take() {
        if (content.isEmpty() || level == null) return ItemStack.EMPTY;
        ItemStack out = Heat.apply(content.copy(), contentTemp, level.getGameTime());
        content = ItemStack.EMPTY;
        contentTemp = Heat.AMBIENT;
        fireTicks = 0;
        crackTicks = 0;
        sync();
        return out;
    }

    private void setLit(boolean on) {
        lit = on;
        if (level != null) {
            BlockState s = getBlockState();
            if (s.getValue(MeltingFurnaceBlock.LIT) != on) level.setBlock(worldPosition, s.setValue(MeltingFurnaceBlock.LIT, on), Block.UPDATE_ALL);
        }
        sync();
    }

    // ---------------- тик ----------------

    public static void serverTick(Level level, BlockPos pos, BlockState state, MeltingFurnaceBlockEntity f) {
        long now = level.getGameTime();
        // вода снизу (в топке или вплотную к ней) — печь тухнет, тлеющая растопка размокает
        if (now % 10 == 0 && (f.lit || f.isSmoldering()) && com.immersivesmithing.block.MeltingFurnaceBlock.flooded(level, pos)) {
            f.air = 0;
            f.smolderTicks = 0;
            f.pumps = 0;
            f.kindlingItems.clear();
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0F, 0.8F);
            if (level instanceof net.minecraft.server.level.ServerLevel server) server.sendParticles(
                    net.minecraft.core.particles.ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 12, 0.3, 0.2, 0.3, 0.03);
            if (f.lit) f.setLit(false);
            else f.sync();
        }
        // розжиг: подожжённая растопка тлеет и дымит; не раздули вовремя — гаснет, растопка сгорела
        if (f.isSmoldering()) {
            if (now % 4 == 0) f.smoke(1);
            if (--f.smolderTicks <= 0) {
                f.smolderTicks = 0;
                f.pumps = 0;
                f.kindlingItems.clear();
                level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.3F, 1.2F);
                f.sync();
            } else if (now % 20 == 0) {
                f.sync();
            }
        }
        // топливо: ифритовый уголь горит первым; мехи раздувают — горит быстрее
        if (f.lit) {
            if (f.fuel > 0) {
                f.fuel--;
                if (f.blazeFuel > 0) f.blazeFuel--;
                if (f.air > 0 && f.fuel > 0 && level.random.nextFloat() < f.air * 1.5F) f.fuel--;
                f.blazeFuel = Math.min(f.blazeFuel, f.fuel);
            }
            if (f.fuel <= 0) {
                f.air = 0;
                f.setLit(false);
            }
        }
        f.air = Math.max(0, f.air - 1.0F / AIR_FADE_TICKS);

        // камера идёт к пределу: греется медленно, остывает ещё медленнее; открытая дверца выпускает жар
        float cap = f.getCap();
        if (f.chamber < cap) {
            f.chamber = Math.min(cap, f.chamber + HEAT_UP * (1 + 3.0F * f.air) * (f.door ? 0.5F : 1));
        } else if (f.chamber > cap) {
            f.chamber = Math.max(cap, f.chamber - (f.lit ? COOL_LIT : f.door ? COOL_OPEN : COOL_CLOSED));
        }
        if (f.door && f.lit) f.chamber = Math.max(Heat.AMBIENT, f.chamber - 0.25F);

        // тигель внутри догоняет камеру
        if (!f.content.isEmpty()) {
            float d = f.chamber - f.contentTemp;
            f.contentTemp += Math.max(-CONTENT_RATE, Math.min(CONTENT_RATE, d));
            f.tickContent(level, pos, now);
        }

        // дым из трубы
        if (f.lit && now % 8 == 0 && level instanceof ServerLevel server) {
            var dir = state.getValue(MeltingFurnaceBlock.FACING);
            double k = 4 / 16.0; // труба — ближе к задней стенке
            server.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.getX() + 0.5 - dir.getStepX() * k,
                    pos.getY() + 2.7, pos.getZ() + 0.5 - dir.getStepZ() * k, 1, 0.05, 0.05, 0.05, 0.01);
        }
        if (now % 10 == 0 && (f.lit || f.chamber > Heat.AMBIENT + 0.5F || !f.content.isEmpty())) f.sync();
    }

    private void tickContent(Level level, BlockPos pos, long now) {
        // обжиг сырого тигля
        if (SmithingForgeBlockEntity.isRawCrucible(content)) {
            if (contentTemp >= SmithingForgeBlockEntity.fireTemp(content) - 0.5F) {
                if (++fireTicks >= SmithingForgeBlockEntity.FIRE_TICKS) {
                    content = SmithingForgeBlockEntity.fired(content);
                    firedAt = level.getGameTime();
                    fireTicks = 0;
                    level.playSound(null, pos.above(), SoundEvents.DECORATED_POT_PLACE, SoundSource.BLOCKS, 0.8F, 1.4F);
                    sync();
                }
            } else {
                fireTicks = 0;
            }
            return;
        }
        if (!Crucible.is(content)) return;
        boolean quartz = Crucible.isQuartz(content);
        // глиняный тигель трескается от жара ифритового угля
        if (!quartz && contentTemp >= Crucible.CLAY_CRACK) {
            crackTicks++;
            if (crackTicks % 20 == 10) {
                level.playSound(null, pos.above(), SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.5F, 1.2F);
            }
            if (crackTicks >= Crucible.CRACK_TICKS) {
                content = ItemStack.EMPTY;
                crackTicks = 0;
                level.playSound(null, pos.above(), SoundEvents.DECORATED_POT_SHATTER, SoundSource.BLOCKS, 1.0F, 0.8F);
                if (level instanceof ServerLevel server) {
                    server.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 1.4, pos.getZ() + 0.5,
                            12, 0.15, 0.05, 0.15, 0.02);
                }
                sync();
                return;
            }
        } else {
            crackTicks = 0;
        }
        Crucible.Data before = Crucible.of(content);
        Crucible.Data after = Crucible.tickInForge(before, contentTemp, quartz);
        if (!after.equals(before)) {
            Crucible.with(content, after);
            boolean changed = after.metal() > before.metal() || after.molten() != before.molten()
                    || !ItemStack.listMatches(after.powders(), before.powders());
            if (changed) {
                level.playSound(null, pos.above(), SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.8F, 0.9F);
                sync();
            }
        }
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Fuel", fuel);
        tag.putInt("BlazeFuel", blazeFuel);
        tag.putBoolean("Lit", lit);
        tag.putBoolean("Door", door);
        tag.putFloat("Air", air);
        tag.putFloat("Chamber", chamber);
        tag.putBoolean("HasContent", !content.isEmpty());
        if (!content.isEmpty()) tag.put("Content", content.save(registries));
        tag.putFloat("ContentTemp", contentTemp);
        tag.putInt("Fire", fireTicks);
        tag.putLong("FiredAt", firedAt);
        tag.putInt("Crack", crackTicks);
        net.minecraft.nbt.ListTag kindling = new net.minecraft.nbt.ListTag();
        for (ItemStack s : kindlingItems) kindling.add(s.save(registries));
        tag.put("Kindling", kindling);
        tag.putInt("Smolder", smolderTicks);
        tag.putInt("Pumps", pumps);
        tag.putString("FuelItem", net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(fuelItem.getItem()).toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        fuel = tag.getInt("Fuel");
        blazeFuel = tag.getInt("BlazeFuel");
        lit = tag.getBoolean("Lit");
        door = tag.getBoolean("Door");
        air = tag.getFloat("Air");
        chamber = tag.contains("Chamber") ? tag.getFloat("Chamber") : Heat.AMBIENT;
        content = tag.contains("Content") ? ItemStack.parseOptional(registries, tag.getCompound("Content")) : ItemStack.EMPTY;
        contentTemp = tag.contains("ContentTemp") ? tag.getFloat("ContentTemp") : Heat.AMBIENT;
        fireTicks = tag.getInt("Fire");
        firedAt = tag.contains("FiredAt") ? tag.getLong("FiredAt") : -1;
        crackTicks = tag.getInt("Crack");
        kindlingItems.clear();
        for (net.minecraft.nbt.Tag t : tag.getList("Kindling", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            ItemStack s = ItemStack.parseOptional(registries, (CompoundTag) t);
            if (!s.isEmpty()) kindlingItems.add(s);
        }
        smolderTicks = tag.getInt("Smolder");
        pumps = tag.getInt("Pumps");
        if (tag.contains("FuelItem")) {
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(tag.getString("FuelItem")));
            fuelItem = new ItemStack(item == net.minecraft.world.item.Items.AIR ? net.minecraft.world.item.Items.COAL : item);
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
