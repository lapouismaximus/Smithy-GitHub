package com.immersivesmithing.block.entity;

import com.immersivesmithing.block.SmithingForgeBlock;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Scale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Кузнечный горн: одна ячейка под металл (слиток или заготовка) и запас топлива в тиках горения.
 * Горит, пока есть топливо (с металлом и без), — металл на углях нагревается до {@link Heat#MAX},
 * иначе остывает. Температура хранится «якорем» и пересчитывается по времени, как у предметов.
 */
public class SmithingForgeBlockEntity extends BlockEntity implements Blowable {
    @Override
    public BlockPos blowPos() {
        return worldPosition;
    }

    /** Уголь в горне тлеет дольше, чем в печи. */
    public static final int COAL_BURN_MULT = 2;
    /** Максимум топлива, тики (= 32 угля — 2 полных слоя на дне горна). */
    public static final int MAX_FUEL = 1600 * 32 * COAL_BURN_MULT;

    private ItemStack content = ItemStack.EMPTY;
    private Heat heat = new Heat(Heat.AMBIENT, 0);
    private int fuel;
    private boolean lit;
    /** Чем топили в последний раз — его и видно кучкой на углях. */
    private ItemStack fuelItem = new ItemStack(Items.COAL);
    /**
     * Сколько из топлива — ифритовый уголь (тики). Пока он горит, горн жарче: без мехов держит
     * {@link #BLAZE_BASE}, с мехами — до {@link #BLAZE_BLAST}.
     */
    private int blazeFuel;
    /** Обжиг сырого тигля: сколько тиков он уже на температуре обжига ({@link #fireTemp}). */
    private int fireTicks;
    /** Тик, когда сырой тигель обжёгся (с него — волна «сырой → обожжённый»); −1 — не было. */
    private long firedAt = -1;

    public long getFiredAt() {
        return firedAt;
    }
    public static final int FIRE_TICKS = 30 * 20;

    /** Сырой тигель: глиняный обжигают на 1000 °C, кварцевый — на 1800 °C (ифритовый уголь). */
    public static boolean isRawCrucible(ItemStack stack) {
        return stack.is(com.immersivesmithing.registry.ModItems.RAW_CRUCIBLE.get())
                || stack.is(com.immersivesmithing.registry.ModItems.RAW_QUARTZ_CRUCIBLE.get());
    }

    /** Температура обжига сырого тигля. */
    public static float fireTemp(ItemStack raw) {
        return raw.is(com.immersivesmithing.registry.ModItems.RAW_QUARTZ_CRUCIBLE.get()) ? 1800.0F : 1000.0F;
    }

    /** Во что обжигается. */
    public static ItemStack fired(ItemStack raw) {
        return new ItemStack(raw.is(com.immersivesmithing.registry.ModItems.RAW_QUARTZ_CRUCIBLE.get())
                ? com.immersivesmithing.registry.ModItems.QUARTZ_CRUCIBLE.get() : com.immersivesmithing.registry.ModItems.CRUCIBLE.get());
    }

    /** Доля обжига сырого тигля, 0..1 (для подсказок). */
    public float getFireProgress() {
        return fireTicks / (float) FIRE_TICKS;
    }
    public static final float BLAZE_BASE = 1400.0F, BLAZE_BLAST = 1800.0F;

    /** Горит ли сейчас ифритовый уголь. */
    public boolean isBlazing() {
        return blazeFuel > 0;
    }

    // ---------- Розжиг ----------

    /** Сколько растопки нужно, штук (бумага и палки в любом сочетании). */
    public static final int KINDLING_NEEDED = 4;
    /** Сколько раз раздуть мехами подожжённую растопку, чтобы горн загорелся. */
    public static final int PUMPS_TO_LIGHT = 10;
    /** Сколько тлеет подожжённая растопка без мехов, прежде чем погаснуть (10 с). */
    public static final int SMOLDER_TICKS = 200;
    /** Сколько сохнут угли, залитые дождём (5 мин), — до этого не поджечь. */
    public static final int DRY_AFTER_RAIN = 20 * 60 * 5;

    /** Растопка на дне горна, штук. */
    private final java.util.List<ItemStack> kindlingItems = new java.util.ArrayList<>();
    /** Подожжённая растопка тлеет ещё столько тиков (0 — не тлеет). */
    private int smolderTicks;
    /** Сколько раз уже раздули тлеющую растопку. */
    private int pumps;
    /** Угли сырые после дождя — сохнут ещё столько тиков (без дождя). */
    private int dryTicks;

    public int getKindling() {
        return kindlingItems.size();
    }

    /** Что лежит растопкой (для отрисовки на дне горна). */
    public java.util.List<ItemStack> getKindlingItems() {
        return kindlingItems;
    }

    public boolean isSmoldering() {
        return smolderTicks > 0;
    }

    public int getPumps() {
        return pumps;
    }

    public int getSmolderTicks() {
        return smolderTicks;
    }

    /** Сколько ещё сохнуть углям (клиент досчитывает от синхронизации, пока дождя нет). */
    public int getDryTicks() {
        return dryTicks;
    }

    /** Положить растопку: только в негорящий горн, до {@link #KINDLING_NEEDED} штук. */
    public boolean addKindling(ItemStack stack) {
        if (lit || isSmoldering() || getKindling() >= KINDLING_NEEDED) return false;
        kindlingItems.add(stack.copyWithCount(1));
        sync();
        return true;
    }

    /** Можно ли сейчас насыпать уголь: в горящий горн — всегда, в холодный — только на полную растопку. */
    public boolean canTakeFuel() {
        return lit || getKindling() >= KINDLING_NEEDED;
    }

    /** Ифритовый уголь кладут и в холодный горн — растопка ему не нужна. */
    public boolean canTakeFuel(ItemStack stack) {
        return canTakeFuel() || (!isSmoldering() && stack.is(com.immersivesmithing.registry.ModItems.BLAZE_COAL.get()));
    }

    /** Разжечь сразу, без растопки и мехов: ифритовым порошком или огнивом по ифритовому углю. */
    public Ignite igniteNow() {
        if (lit || isSmoldering()) return Ignite.BURNING;
        if (doused) return Ignite.WET;
        if (fuel <= 0) return Ignite.NO_FUEL;
        if (level != null) lightUp(level.getGameTime());
        sync();
        return Ignite.LIT;
    }

    public enum Ignite { OK, LIT, BURNING, NO_KINDLING, NO_FUEL, WET }

    /** Поджечь растопку огнивом: она тлеет, пока её не раздуют мехами {@link #PUMPS_TO_LIGHT} раз. */
    public Ignite ignite() {
        if (lit || isSmoldering()) return Ignite.BURNING;
        if (doused) return Ignite.WET;
        if (isBlazing()) return igniteNow();
        if (getKindling() < KINDLING_NEEDED) return Ignite.NO_KINDLING;
        if (fuel <= 0) return Ignite.NO_FUEL;
        smolderTicks = SMOLDER_TICKS;
        pumps = 0;
        sync();
        return Ignite.OK;
    }

    /** Растопка разгорелась — горн горит: растопка сгорела, дальше горит уголь. */
    private void lightUp(long now) {
        heat = new Heat(getTemperature(), now);
        lit = true;
        smolderTicks = 0;
        pumps = 0;
        kindlingItems.clear();
        if (level != null) {
            level.setBlock(worldPosition, getBlockState().setValue(SmithingForgeBlock.LIT, true), Block.UPDATE_ALL);
            level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.FIRECHARGE_USE,
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 0.9F);
        }
    }

    /** Дым, как от костра, — над растопкой, пока её раздувают. */
    private void smoke(int count) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel server)) return;
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE,
                worldPosition.getX() + 0.5, worldPosition.getY() + 0.85, worldPosition.getZ() + 0.5,
                count, 0.2, 0.05, 0.2, 0.01);
    }

    public SmithingForgeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SMITHING_FORGE.get(), pos, state);
    }

    // ---------- Чтение ----------

    public ItemStack getContent() {
        return content;
    }

    public int getFuel() {
        return fuel;
    }

    /**
     * Топливо прямо сейчас. Сервер присылает его не каждый тик, а раз в сгоревший кусок, поэтому клиент
     * досчитывает расход от момента синхронизации (для таймера на фартуке).
     */
    public int getFuelNow() {
        if (level == null || !level.isClientSide || !lit || fuel <= 0) return fuel;
        return (int) Math.max(0, fuel - Math.max(0, level.getGameTime() - syncTime));
    }

    /** Игровой тик, на который пришло значение fuel (только на клиенте). */
    private long syncTime;

    // ---------- Дождь ----------

    /** Намокание углей под дождём (0..1): горн слабеет, на 1 — гаснет (топливо цело). */
    private float wet;
    /** Намокание, по которому посчитан «якорь» температуры (как обдув). */
    private float anchorWet;
    /** Угли залиты дождём — горн не горит, пока не подсохнут. */
    private boolean doused;
    /** За сколько тиков дождя угли намокают полностью (30 с). */
    public static final int WET_TICKS = 600;
    /** За сколько тиков без дождя полностью подсыхают (20 с). */
    public static final int DRY_TICKS = 400;
    /** Насколько падает предел нагрева к полному намоканию. */
    private static final float WET_CAP_LOSS = 0.15F;

    // ---------- Жар углей ----------

    /** Угли погасшего горна остывают медленно, °C за тик (≈ 0,6 °C/с), под дождём — быстрее (≈ 1,6 °C/с). */
    public static final float COAL_COOL_PER_TICK = 0.03F, COAL_COOL_RAIN_PER_TICK = 0.08F;
    /** Жар углей на момент coalTime (пока горн горит — не нужен: угли держат предел нагрева). */
    private float coalTemp = Heat.AMBIENT;
    private long coalTime;

    /** Жар углей погасшего горна сейчас. */
    public float coalAt(long now) {
        float rate = doused ? COAL_COOL_RAIN_PER_TICK : COAL_COOL_PER_TICK;
        return Math.max(Heat.AMBIENT, coalTemp - rate * Math.max(0, now - coalTime));
    }

    /** Зафиксировать жар углей сейчас (меняется скорость остывания — залило дождём или подсохли). */
    private void reanchorCoal(long now) {
        coalTemp = coalAt(now);
        coalTime = now;
    }

    public float getWet() {
        return anchorWet;
    }

    public boolean isDoused() {
        return doused;
    }

    // ---------- Мехи ----------

    /**
     * Обдув (0..1): каждый качок мехов добавляет {@link #AIR_PER_PUMP}, дальше он плавно спадает за
     * {@link #AIR_FADE_TICKS}. От него плавно растут предел нагрева (900 → 1400 °C) и скорость нагрева (×1 → ×2,5).
     */
    private float air;
    public static final float AIR_PER_PUMP = 0.35F;
    public static final int AIR_FADE_TICKS = 140;
    /** Мехи качают не чаще раза в секунду. */
    public static final int PUMP_COOLDOWN = 20;
    private long lastPump = -100;
    /** Обдув, по которому посчитан текущий «якорь» температуры (клиент считает по нему до следующей синхронизации). */
    private float anchorAir;

    /** Качок мехов: горн жарче. false — горн не горит (нечего раздувать) или мехи ещё не распрямились. */
    @Override
    public boolean blow() {
        if (level == null) return false;
        long now = level.getGameTime();
        // розжиг: тлеющую растопку раздувают — после PUMPS_TO_LIGHT качков горн загорается
        if (isSmoldering()) {
            if (now - lastPump < PUMP_COOLDOWN) return false;
            lastPump = now;
            pumps++;
            smolderTicks = SMOLDER_TICKS;
            smoke(16);
            if (pumps >= PUMPS_TO_LIGHT) lightUp(now);
            sync();
            return true;
        }
        if (!lit || fuel <= 0 || doused) return false;
        if (now - lastPump < PUMP_COOLDOWN) return false;
        lastPump = now;
        air = Math.min(1.0F, air + AIR_PER_PUMP);
        reanchor(now);
        return true;
    }

    /**
     * Насколько ярче рисовать металл от мехов (0..1): вспышка сразу после качка (быстро нарастает и за ~1,2 с
     * спадает) плюс немного — от текущего обдува. Только для отрисовки.
     */
    /**
     * Стадия 3 нагрева — вспышка от поддува мехами (0..1, только для вида): с каждым качком плавно нарастает
     * (~0,3 с) и плавно гаснет обратно (~1,5 с). Только на момент поддува — от накопленного воздуха не держится.
     */
    public float getPuffGlow(float partialTick) {
        if (level == null || content.isEmpty()) return 0;
        float t = level.getGameTime() + partialTick - lastPump;
        float k = t < 0 ? 0 : t < PUFF_RISE ? t / PUFF_RISE : Math.max(0, 1 - (t - PUFF_RISE) / PUFF_FALL);
        return k * k * (3 - 2 * k);
    }

    private static final float PUFF_RISE = 6, PUFF_FALL = 30;

    /** Можно ли качнуть мехи сейчас (прошла секунда с прошлого качка). */
    @Override
    public boolean canPump() {
        return level != null && level.getGameTime() - lastPump >= PUMP_COOLDOWN;
    }

    /** Обдув сейчас, 0..1. */
    public float getAir() {
        return anchorAir;
    }

    /**
     * Предел нагрева прямо сейчас: 1000 °C, с мехами — до 1400 °C. Полный предел — уже от 80 % обдува: если качать
     * мехи каждую секунду, горн держит 1400 °C.
     */
    public float getCap() {
        // уголь: 1000 / 1400 °C (железо, мифрил); ифритовый уголь: 1400 / 1800 °C (мифрил, адамантий; железо прогорает)
        float base = isBlazing() ? BLAZE_BASE : Heat.FORGE_BASE, blast = isBlazing() ? BLAZE_BLAST : Heat.FORGE_BLAST;
        float cap = base + (blast - base) * Math.min(1.0F, anchorAir / 0.8F);
        // под дождём угли намокают — горн слабеет (к полному намоканию предел падает на 60 %, затем гаснет)
        return Heat.AMBIENT + (cap - Heat.AMBIENT) * (1 - WET_CAP_LOSS * anchorWet);
    }

    /** Жар рабочей поверхности, на которую можно наступить: горит — предел нагрева, разгорается — тлеющая растопка. */
    public float surfaceTemperature() {
        if (lit && !doused) return getCap();
        if (isSmoldering()) return SMOLDER_SURFACE;
        return Heat.AMBIENT;
    }

    /** Жар тлеющей растопки под ногами, °C. */
    private static final float SMOLDER_SURFACE = 250.0F;

    /** Скорость нагрева: с обдувом угли жарче — до ×4. */
    public float getHeatRate() {
        return Heat.HEAT_PER_TICK * (1 + 3.0F * anchorAir) * (1 - 0.5F * anchorWet);
    }

    /** Зафиксировать температуру сейчас и дальше считать её по новому обдуву. */
    private void reanchor(long now) {
        heat = new Heat(getTemperature(), now);
        anchorAir = air;
        anchorWet = wet;
        sync();
    }

    // ---------- Разрушение от перегрева ----------

    /** Через сколько тиков на пределе нагрева ({@link Heat#MAX}) металл в горне разрушается (10 с). */
    public static final int BURN_AFTER = 200;
    /** Сколько тиков металл уже держится на пределе нагрева. */
    private int overheatTicks;

    /** Для панели фартука: сколько металл перегрет (клиент досчитывает от синхронизации). */
    public int getOverheatTicks() {
        if (overheatTicks <= 0) return 0;
        if (level != null && level.isClientSide && lit && getTemperature() >= burnTemperature()) {
            return overheatTicks + (int) Math.max(0, level.getGameTime() - syncTime);
        }
        return overheatTicks;
    }

    /** Разрушается любой металл в горне: заготовка, поковка и все детали. */
    private boolean canBurn() {
        return isClayCrucible() || com.immersivesmithing.smithing.Blanks.isBlank(content)
                || content.is(com.immersivesmithing.registry.ModTags.ANVIL_WORKABLE)
                || content.has(ModDataComponents.WORKPIECE.get())
                || com.immersivesmithing.smithing.ToolParts.isPart(content)
                || com.immersivesmithing.smithing.Scrap.is(content);
    }

    /**
     * Металл разрушился от перегрева — на углях остаётся раскалённый лом (температура та же).
     * Лом, перегретый ещё раз, прогорает совсем — исчезает с углей.
     */
    /** Глиняный тигель — трескается выше {@link com.immersivesmithing.smithing.Crucible#CLAY_CRACK}. */
    private boolean isClayCrucible() {
        return com.immersivesmithing.smithing.Crucible.is(content) && !com.immersivesmithing.smithing.Crucible.isQuartz(content);
    }

    /** С какой температуры то, что в горне, разрушается: металл — на пределе мехов, глиняный тигель — с 1800 °C. */
    public float burnTemperature() {
        if (isClayCrucible()) return com.immersivesmithing.smithing.Crucible.CLAY_CRACK;
        // железо прогорает на 1400 °C, мифрил — на 1800 °C (ифритовый уголь с мехами), адамантий в горне не прогорает
        return com.immersivesmithing.smithing.Alloy.of(content).burnTemp;
    }

    private void burntOut(Level level, BlockPos pos) {
        double cx = pos.getX() + 0.5, cy = pos.getY() + 0.8, cz = pos.getZ() + 0.5;
        if (isClayCrucible()) {
            // глиняный тигель треснул от жара ифритового угля — сгорел вместе с содержимым
            content = ItemStack.EMPTY;
            overheatTicks = 0;
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.DECORATED_POT_SHATTER,
                    net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 0.8F);
            if (level instanceof net.minecraft.server.level.ServerLevel server) {
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, cx, cy, cz, 12, 0.15, 0.05, 0.15, 0.02);
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, cx, cy, cz, 6, 0.15, 0.05, 0.15, 0);
            }
            sync();
            return;
        }
        content = com.immersivesmithing.smithing.Scrap.is(content) ? ItemStack.EMPTY
                : com.immersivesmithing.smithing.Scrap.burnt(content); // прогорело насквозь; мелочь — без следа
        overheatTicks = 0;
        scaleTicks = 0;
        fluxTicks = 0;
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 0.6F);
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, cx, cy, cz, 12, 0.15, 0.05, 0.15, 0.02);
        }
        sync();
    }

    /** Перегретый металл шипит и плюётся искрами — предупреждение, пока он не разрушился. */
    private void overheatFx(Level level, BlockPos pos) {
        double cx = pos.getX() + 0.5, cy = pos.getY() + 0.8, cz = pos.getZ() + 0.5;
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.LAVA_POP,
                net.minecraft.sounds.SoundSource.BLOCKS, 0.5F, 1.2F + level.random.nextFloat() * 0.3F);
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, cx, cy, cz, 1, 0.1, 0.02, 0.1, 0);
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, cx, cy, cz, 3, 0.1, 0.02, 0.1, 0.01);
        }
    }

    /**
     * Нарощенная окалина в «тиках при 1400 °C»: каждый тик в горне прибавляет {@link Scale#rate} — чем горячее,
     * тем быстрее (слой — {@link Scale#TICKS_PER_LAYER}).
     */
    private float scaleTicks;
    /** Окалина на момент последней синхронизации — клиент досчитывает рост от неё. */
    private long scaleSyncTick;

    /** Защита бурой на металле в горне, тиков: пока она есть, окалина не нарастает (тратится, только когда наросла бы). */
    private int fluxTicks;

    /** Защита бурой, тиков горна (для подсказок). */
    public int getFlux() {
        return fluxTicks;
    }

    /** Условия для окалины есть (горит, металл горячий, корка не сплошная) — без учёта буры. */
    private boolean scaleCould() {
        return lit && fuel > 0 && Scale.canForm(content) && scaleTicks < Scale.MAX * Scale.TICKS_PER_LAYER
                && getTemperature() >= Scale.formsAt(content);
    }

    /** Нарастает ли окалина прямо сейчас (бура не даёт). */
    private boolean scaleGrows() {
        return fluxTicks <= 0 && scaleCould();
    }

    /**
     * Окалина для отрисовки — непрерывно (0..{@link Scale#MAX}), чтобы чешуйки проступали по одной, а не слоями.
     * Клиент досчитывает рост от момента синхронизации (сервер шлёт её раз в секунду, пока она растёт).
     */
    public float getScaleLevel() {
        float ticks = scaleTicks;
        if (level != null && level.isClientSide && scaleGrows()) {
            ticks += Math.max(0, level.getGameTime() - syncTime) * Scale.rate(content, getTemperature());
        }
        return Math.min(Scale.MAX, ticks / Scale.TICKS_PER_LAYER);
    }

    public boolean isLit() {
        return lit;
    }

    public ItemStack getFuelItem() {
        return fuelItem;
    }

    /** Сколько кусков топлива лежит в горне (для отрисовки): кусок — один положенный уголь (догорающий — ещё виден);
     *  полный горн — 32 угля, 2 слоя по 4 × 4. */
    public static final int MAX_PIECES = 32;
    public static final int FUEL_PER_PIECE = 1600 * COAL_BURN_MULT;

    public int getFuelPieces() {
        return Math.min(MAX_PIECES, (fuel + FUEL_PER_PIECE - 1) / FUEL_PER_PIECE);
    }

    public float getTemperature() {
        if (content.isEmpty() || level == null) return Heat.AMBIENT;
        long now = level.getGameTime();
        if (lit) return heat.towards(now, getCap(), getHeatRate());
        // погасший горн: металл держит жар вместе с углями — горячее углей остывает до них, дальше остывает
        // вместе с ними; холоднее углей — не остывает, пока угли не станут холоднее него (но и не греется)
        return Math.max(heat.inForgeAt(now), Math.min(heat.temperature(), coalAt(now)));
    }

    // ---------- Действия ----------

    /** Подкинуть одну единицу топлива; false — не топливо или горн полон. */
    public boolean addFuel(ItemStack stack) {
        if (!isFuel(stack)) return false;
        int burn = stack.getBurnTime(RecipeType.SMELTING) * COAL_BURN_MULT;
        if (burn <= 0 || fuel + burn > MAX_FUEL) return false;
        boolean blaze = stack.is(com.immersivesmithing.registry.ModItems.BLAZE_COAL.get());
        // ифритовый уголь поднимает предел — температуру фиксируем по старому пределу
        if (blaze && !isBlazing() && level != null) reanchor(level.getGameTime());
        fuel += burn;
        if (blaze) blazeFuel += burn;
        fuelItem = stack.copyWithCount(1);
        sync();
        return true;
    }

    /** Горн топят только углём: каменным, древесным или ифритовым. */
    public static boolean isFuel(ItemStack stack) {
        return stack.is(Items.COAL) || stack.is(Items.CHARCOAL)
                || stack.is(com.immersivesmithing.registry.ModItems.BLAZE_COAL.get());
    }

    /** Горит в печи, но в горн не годится — дрова, доски и прочее. */
    public static boolean isWrongFuel(ItemStack stack) {
        return !isFuel(stack) && stack.getBurnTime(RecipeType.SMELTING) > 0;
    }

    /** Положить один слиток / заготовку (со своей температурой). */
    public boolean insert(ItemStack stack) {
        if (!content.isEmpty() || level == null) return false;
        float temperature = Heat.of(stack, level);
        content = stack.copyWithCount(1);
        content.remove(ModDataComponents.HEAT.get());
        scaleTicks = Scale.level(content) * Scale.TICKS_PER_LAYER; // уже нарощенная окалина остаётся
        fluxTicks = com.immersivesmithing.smithing.Flux.of(content); // и защита бурой
        content.remove(ModDataComponents.FLUX.get());
        heat = new Heat(temperature, level.getGameTime());
        sync();
        return true;
    }

    /** Достать металл; температура уходит вместе с предметом. */
    public ItemStack take() {
        if (content.isEmpty() || level == null) return ItemStack.EMPTY;
        ItemStack out = Heat.apply(content.copy(), getTemperature(), level.getGameTime());
        // окалина уходит ровно такой, какой видна в горне (и начатый слой тоже)
        Scale.applyLevel(out, Math.min(Scale.MAX, scaleTicks / (float) Scale.TICKS_PER_LAYER));
        com.immersivesmithing.smithing.Flux.apply(out, fluxTicks); // остаток защиты бурой
        content = ItemStack.EMPTY;
        scaleTicks = 0;
        fluxTicks = 0;
        overheatTicks = 0;
        heat = new Heat(Heat.AMBIENT, level.getGameTime());
        sync();
        return out;
    }

    // ---------- Тик ----------

    public static void serverTick(Level level, BlockPos pos, BlockState state, SmithingForgeBlockEntity forge) {
        long now = level.getGameTime();
        boolean raining = com.immersivesmithing.smithing.Rain.at(level, pos.above());
        // вода (источник или течение) на горн сверху или в нём — заливает сразу, как ливень; дальше сохнет, как после дождя
        boolean flooded = com.immersivesmithing.smithing.WaterQuench.wet(level, pos);
        if (flooded) {
            raining = true;
            if (forge.lit) forge.wet = 1;
            // раскалённый металл в горне — закалка / остывание в воде
            if (!forge.content.isEmpty() && forge.getTemperature() >= com.immersivesmithing.smithing.WaterQuench.HOT
                    && level instanceof net.minecraft.server.level.ServerLevel server) {
                ItemStack hot = forge.take();
                var r = com.immersivesmithing.smithing.WaterQuench.douse(server, hot,
                        com.immersivesmithing.smithing.Tempering.Medium.WATER, net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0, 0.4, 0));
                if (r != null) {
                    if (!r.get(0).isEmpty()) forge.insert(r.get(0));
                    for (int k = 1; k < r.size(); k++) net.minecraft.world.Containers.dropItemStack(level,
                            pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, r.get(k));
                } else {
                    forge.insert(hot);
                }
            }
        }
        // дождь на горящий горн: угли намокают — горн слабеет и за WET_TICKS гаснет (топливо цело)
        float wetBefore = forge.wet;
        if (forge.lit && raining) forge.wet = Math.min(1, forge.wet + 1.0F / WET_TICKS);
        else if (forge.lit) forge.wet = Math.max(0, forge.wet - 1.0F / DRY_TICKS);
        boolean soak = forge.lit ? forge.wet >= 1
                // негорящий (и тлеющий) горн дождь мочит сразу — растопку, угли
                : raining && (forge.fuel > 0 || forge.getKindling() > 0 || forge.isSmoldering());
        if (soak && (!forge.doused || forge.lit || forge.isSmoldering() || forge.getKindling() > 0)) {
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                    net.minecraft.sounds.SoundSource.BLOCKS, forge.lit ? 0.9F : 0.4F, 0.8F);
            if (!forge.lit) forge.reanchorCoal(now); // угли мокнут — остывают быстрее
            forge.doused = true;
            forge.dryTicks = DRY_AFTER_RAIN;
            forge.kindlingItems.clear();          // растопка размокла — розжиг заново
            forge.smolderTicks = 0;
            forge.pumps = 0;
            forge.wet = 1;
            forge.sync();
        }
        // залитые угли сохнут DRY_AFTER_RAIN без дождя — потом горн можно разжечь заново
        if (forge.doused && !forge.lit) {
            if (raining) {
                forge.dryTicks = DRY_AFTER_RAIN;
            } else if (--forge.dryTicks <= 0) {
                forge.dryTicks = 0;
                forge.reanchorCoal(now);
                forge.doused = false;
                forge.wet = 0;
                forge.reanchor(now);
            } else if (now % 20 == 0) {
                forge.sync();
            }
        }
        if (forge.wet != wetBefore && (now % 10 == 0 || forge.wet == 0 || forge.wet == 1)) forge.reanchor(now);
        // шипение капель на горящих углях
        if (raining && forge.lit && now % 20 == 0 && level instanceof net.minecraft.server.level.ServerLevel server) {
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.9,
                    pos.getZ() + 0.5, 2, 0.25, 0.02, 0.25, 0.01);
            if (level.random.nextInt(3) == 0) level.playSound(null, pos, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                    net.minecraft.sounds.SoundSource.BLOCKS, 0.15F, 1.6F + level.random.nextFloat() * 0.3F);
        }
        // розжиг: подожжённая растопка тлеет и дымит; не раздули вовремя — гаснет, растопка сгорела
        if (forge.isSmoldering()) {
            if (now % 4 == 0) forge.smoke(2);
            if (--forge.smolderTicks <= 0) {
                forge.smolderTicks = 0;
                forge.pumps = 0;
                forge.kindlingItems.clear();
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                        net.minecraft.sounds.SoundSource.BLOCKS, 0.3F, 1.2F);
                forge.sync();
            } else if (now % 20 == 0) {
                forge.sync();
            }
        }
        // горн горит, пока его разожгли, есть уголь и он не залит, — и с металлом, и без него
        boolean burn = forge.lit && forge.fuel > 0 && !forge.doused;
        if (burn) forge.fuel--;
        if (forge.blazeFuel > forge.fuel || (burn && forge.blazeFuel > 0)) {
            // ифритовый уголь горит первым; прогорел — предел нагрева падает (фиксируем температуру по старому)
            int left = Math.min(forge.fuel, forge.blazeFuel - (burn ? 1 : 0));
            if (left <= 0) forge.reanchor(now);
            forge.blazeFuel = Math.max(0, left);
        }
        // мехи: обдув плавно спадает; пока он есть, угли горят быстрее. Предел и скорость нагрева пересчитываются
        // раз в полсекунды — так температура меняется плавно, а клиенту не нужно слать пакет каждый тик
        if (forge.air > 0) {
            if (!burn) forge.air = 0;
            else forge.air = Math.max(0, forge.air - 1.0F / AIR_FADE_TICKS);
            if (burn && forge.fuel > 0 && level.random.nextFloat() < forge.air * 1.5F) forge.fuel--;
            if (level.getGameTime() % 10 == 0 || forge.air == 0) forge.reanchor(level.getGameTime());
        }
        // раскалённый металл в горне постепенно покрывается окалиной — слой за TICKS_PER_LAYER
        // (только заготовки и поковки — готовые детали не чистят щёткой)
        // с 850 °C, тем быстрее, чем горячее металл; клиенту — раз в секунду, чтобы чешуйки росли без скачков
        // бура: пока защита есть, окалина не нарастает; защита тратится, только когда окалина наросла бы
        if (forge.fluxTicks > 0 && forge.scaleCould()) {
            forge.fluxTicks--;
            if (forge.fluxTicks == 0 || level.getGameTime() % 20 == 0) forge.sync();
        } else if (forge.scaleGrows()) {
            forge.scaleTicks = Math.min(Scale.MAX * Scale.TICKS_PER_LAYER,
                    forge.scaleTicks + Scale.rate(forge.content, forge.getTemperature()));
            if (level.getGameTime() - forge.scaleSyncTick >= 20) {
                forge.scaleSyncTick = level.getGameTime();
                Scale.applyLevel(forge.content, forge.scaleTicks / Scale.TICKS_PER_LAYER);
                forge.sync();
            }
        }
        // перегрели отожжённую деталь (железо — выше 800 °C, мифрил — 1100, адамантий — 1500) — отжиг слетает
        if (level.getGameTime() % 10 == 0 && !forge.content.isEmpty()
                && com.immersivesmithing.smithing.Annealing.of(forge.content) >= 0
                && forge.getTemperature() > com.immersivesmithing.smithing.Alloy.of(forge.content).annealLostAbove()) {
            com.immersivesmithing.smithing.Annealing.apply(forge.content, com.immersivesmithing.smithing.Annealing.FAILED);
            forge.sync();
        }
        // сырой тигель обжигается: FIRE_TICKS на температуре обжига и выше — готовый тигель
        if (isRawCrucible(forge.content)) {
            if (forge.getTemperature() >= fireTemp(forge.content) - 0.5F) {
                if (++forge.fireTicks >= FIRE_TICKS) {
                    forge.content = fired(forge.content);
                    forge.firedAt = level.getGameTime();
                    forge.fireTicks = 0;
                    level.playSound(null, pos, net.minecraft.sounds.SoundEvents.DECORATED_POT_PLACE,
                            net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 1.4F);
                    forge.sync();
                } else if (now % 20 == 0) {
                    forge.sync();
                }
            } else if (forge.fireTicks > 0) {
                forge.fireTicks = 0;
                forge.sync();
            }
        } else if (forge.fireTicks > 0) {
            forge.fireTicks = 0;
        }
        // тигель: рецепты плавки и запекания (Crucible.Recipe); остыл ниже застывания — расплав застыл
        if (com.immersivesmithing.smithing.Crucible.is(forge.content)) {
            var before = com.immersivesmithing.smithing.Crucible.of(forge.content);
            var after = com.immersivesmithing.smithing.Crucible.tickInForge(before, forge.getTemperature(),
                    com.immersivesmithing.smithing.Crucible.isQuartz(forge.content), true); // горн: железо — с 1400 °C
            if (!after.equals(before)) {
                com.immersivesmithing.smithing.Crucible.with(forge.content, after);
                boolean melted = after.metal() > before.metal() || after.molten() != before.molten()
                        || !ItemStack.listMatches(after.powders(), before.powders());
                if (melted) level.playSound(null, pos, net.minecraft.sounds.SoundEvents.LAVA_POP,
                        net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 0.9F);
                if (melted || after.melt() == 0 || now % 20 == 0) forge.sync();
            }
        }
        // металл, раздутый мехами до 1400 °C, через BURN_AFTER тиков разрушается (исчезает)
        if (burn && forge.canBurn() && forge.getTemperature() >= forge.burnTemperature()) {
            forge.overheatTicks++;
            if (forge.overheatTicks == 1) {
                // жар начала разрушения: закалка и отжиг с детали сходят
                boolean tempered = com.immersivesmithing.smithing.Tempering.reset(forge.content);
                boolean annealed = forge.content.remove(com.immersivesmithing.registry.ModDataComponents.ANNEAL.get()) != null;
                if (tempered || annealed) {
                    level.playSound(null, pos, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                            net.minecraft.sounds.SoundSource.BLOCKS, 0.5F, 0.6F);
                }
                forge.sync(); // клиенту — начать отсчёт
            }
            if (forge.overheatTicks % 20 == 10) forge.overheatFx(level, pos);
            if (forge.overheatTicks >= BURN_AFTER) forge.burntOut(level, pos);
        } else if (forge.overheatTicks > 0) {
            forge.overheatTicks = 0;
            forge.sync();
        }
        // куча топлива тает — когда сгорает очередной кусок, обновляем клиент
        if (burn && forge.fuel % FUEL_PER_PIECE == 0) forge.sync();
        if (forge.lit && !burn) {
            // горн гаснет: угли ещё держат жар — с предела нагрева медленно остывают
            forge.coalTemp = forge.getCap();
            forge.coalTime = level.getGameTime();
        }
        if (burn != forge.lit) {
            // фиксируем температуру в момент смены режима: дальше она либо растёт, либо падает
            forge.heat = new Heat(forge.getTemperature(), level.getGameTime());
            forge.lit = burn;
            level.setBlock(pos, state.setValue(SmithingForgeBlock.LIT, burn), Block.UPDATE_ALL);
            forge.sync();
        } else if (burn && level.getGameTime() % 40 == 0) {
            forge.setChanged();
        }
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ---------- Сохранение ----------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Content", content.saveOptional(registries));
        tag.putFloat("T", heat.temperature());
        tag.putLong("Time", heat.time());
        tag.putInt("Fuel", fuel);
        tag.putInt("BlazeFuel", blazeFuel);
        tag.putInt("Fire", fireTicks);
        tag.putLong("FiredAt", firedAt);
        tag.putBoolean("Lit", lit);
        tag.putString("FuelItem", BuiltInRegistries.ITEM.getKey(fuelItem.getItem()).toString());
        if (level != null) tag.putLong("SyncTime", level.getGameTime());
        tag.putFloat("ScaleTicks", scaleTicks);
        tag.putInt("Flux", fluxTicks);
        tag.putInt("Overheat", overheatTicks);
        tag.putFloat("Air", air);
        tag.putFloat("AnchorAir", anchorAir);
        tag.putFloat("Wet", wet);
        tag.putFloat("AnchorWet", anchorWet);
        tag.putBoolean("Doused", doused);
        net.minecraft.nbt.ListTag kindlingTag = new net.minecraft.nbt.ListTag();
        for (ItemStack k : kindlingItems) kindlingTag.add(net.minecraft.nbt.StringTag.valueOf(BuiltInRegistries.ITEM.getKey(k.getItem()).toString()));
        tag.put("Kindling", kindlingTag);
        tag.putInt("Smolder", smolderTicks);
        tag.putInt("Pumps", pumps);
        tag.putInt("Dry", dryTicks);
        tag.putFloat("CoalT", coalTemp);
        tag.putLong("CoalTime", coalTime);
        tag.putLong("LastPump", lastPump);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        content = ItemStack.parseOptional(registries, tag.getCompound("Content"));
        heat = tag.contains("T") ? new Heat(tag.getFloat("T"), tag.getLong("Time")) : new Heat(Heat.AMBIENT, 0);
        fuel = tag.getInt("Fuel");
        blazeFuel = tag.getInt("BlazeFuel");
        fireTicks = tag.getInt("Fire");
        firedAt = tag.contains("FiredAt") ? tag.getLong("FiredAt") : -1;
        lit = tag.getBoolean("Lit");
        syncTime = tag.getLong("SyncTime");
        // старые сохранения без счётчика: берём окалину, уже лежащую на металле
        overheatTicks = tag.getInt("Overheat");
        air = tag.getFloat("Air");
        anchorAir = tag.getFloat("AnchorAir");
        wet = tag.getFloat("Wet");
        anchorWet = tag.getFloat("AnchorWet");
        doused = tag.getBoolean("Doused");
        kindlingItems.clear();
        for (net.minecraft.nbt.Tag k : tag.getList("Kindling", net.minecraft.nbt.Tag.TAG_STRING)) {
            BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.tryParse(k.getAsString()))
                    .ifPresent(item -> kindlingItems.add(new ItemStack(item)));
        }
        smolderTicks = tag.getInt("Smolder");
        pumps = tag.getInt("Pumps");
        dryTicks = tag.getInt("Dry");
        coalTemp = tag.contains("CoalT") ? tag.getFloat("CoalT") : Heat.AMBIENT;
        coalTime = tag.getLong("CoalTime");
        lastPump = tag.contains("LastPump") ? tag.getLong("LastPump") : -100;
        fluxTicks = tag.getInt("Flux");
        scaleTicks = tag.contains("ScaleTicks") ? tag.getFloat("ScaleTicks") : Scale.level(content) * Scale.TICKS_PER_LAYER;
        if (tag.contains("FuelItem")) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(tag.getString("FuelItem")));
            fuelItem = new ItemStack(item == Items.AIR ? Items.COAL : item);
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
