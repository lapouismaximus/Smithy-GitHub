package com.immersivesmithing.block.entity;

import com.immersivesmithing.block.BloomeryTapBlock;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModBlocks;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Alloy;
import com.immersivesmithing.smithing.Bloomery;
import com.immersivesmithing.smithing.Crucible;
import com.immersivesmithing.smithing.Heat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Штукофен (хранит всё — летка): шахта 3 × 3 × 4 из огнеупорной кладки, летка внизу посередине передней стенки,
 * в нижнем ряду можно ставить фурмы (к ним — мехи). Внутри шахты — пустой столб: сверху (колошник) в него бросают
 * топливо и шихту, они падают на под. Шихта — те же рецепты, что в тигле, только до 8 слитков ({@link Bloomery}).
 * Горн печи греется к пределу топлива (уголь / ифритовый уголь, мехами — выше), набрал температуру рецепта — шихта за
 * {@link Bloomery#MELT_TICKS} плавится в расплав (или запекается в ифритовый уголь). Расплав держится жидким, пока
 * горн не остынет ниже застывания металла; выпускают его через летку — в ковш или тигель.
 */
public class BloomeryTapBlockEntity extends BlockEntity implements Blowable {
    /** Запас топлива, тики (32 угля, уголь в шахте тлеет вдвое дольше, чем в печи). */
    public static final int MAX_FUEL = 1600 * 32 * SmithingForgeBlockEntity.COAL_BURN_MULT;
    /** Пределы горна: уголь / ифритовый уголь, мехами — выше (как у плавильной печи). */
    public static final float COAL_BASE = 1400, COAL_BLAST = 2000, BLAZE_BASE = 2000, BLAZE_BLAST = 2600;
    /** Горн разогревается медленнее плавильной печи — масса больше; мехи — до ×4. */
    public static final float HEAT_UP = 0.4F, COOL_LIT = 0.25F, COOL_OUT = 0.06F;
    public static final float AIR_PER_PUMP = 0.35F;
    public static final int AIR_FADE_TICKS = 140, PUMP_COOLDOWN = 20;
    /** Ожог внутри горящей шахты: 4 + 1 за каждые 200 °C жара (на 1400 °C — 11, полдюжины сердец); и горит 8 с. */
    public static final float INSIDE_DAMAGE = 4, INSIDE_PER = 200;
    public static final int INSIDE_FIRE_SECONDS = 8;

    private boolean formed, lit;
    private int fuel, blazeFuel;
    private float air, temp = Heat.AMBIENT;
    private long lastPump = -100;
    /** Шихта на поду. */
    private final List<ItemStack> charge = new ArrayList<>();
    private int melt;
    /** Расплав в горне, половин слитка, и его металл. */
    private int molten;
    private Alloy alloy = Alloy.IRON;
    /** Запечённый ифритовый уголь — ждёт, пока заберут через летку. */
    private int baked;

    public BloomeryTapBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BLOOMERY_TAP.get(), pos, state);
    }

    // ---------- Строение ----------

    private Direction facing() {
        return getBlockState().getValue(BloomeryTapBlock.FACING);
    }

    /** Середина шахты на уровне пода (за леткой). */
    public BlockPos shaft() {
        return worldPosition.relative(facing().getOpposite());
    }

    /** Входит ли блок в подставку этой печи (кроме середины) — там стоят фурмы. */
    public boolean inRing(BlockPos p) {
        BlockPos c = shaft();
        return p.getY() == c.getY() - 1 && Math.abs(p.getX() - c.getX()) <= 1 && Math.abs(p.getZ() - c.getZ()) <= 1 && !p.equals(c);
    }

    /** Собрана ли печь: 4 ряда по 8 блоков огнеупорной кладки вокруг пустого столба; в нижнем ряду — летка и фурмы. */
    public boolean checkStructure() {
        return level != null && structureAt(level, shaft(), worldPosition);
    }

    /**
     * Стоит ли вокруг столба c (середина шахты на уровне пода) готовый штукофен. skip — место летки (его не проверяют);
     * null — летки ещё нет, там тоже должна быть кладка (сборка молотком).
     */
    public static boolean structureAt(Level level, BlockPos c, @Nullable BlockPos skip) {
        // подставка — 3 × 3 из гладкого камня, сверху — кольцо из плит гладкого камня (посередине — колошник)
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockState base = level.getBlockState(c.offset(dx, -1, dz));
            // в подставке (кроме середины) можно ставить фурмы — к ним мехи, прямо с земли
            boolean tuyere = (dx != 0 || dz != 0) && base.is(ModBlocks.BLOOMERY_TUYERE.get());
            if (!tuyere && !base.is(net.minecraft.world.level.block.Blocks.SMOOTH_STONE)) return false;
            BlockPos top = c.offset(dx, 4, dz);
            BlockState ts = level.getBlockState(top);
            if (dx == 0 && dz == 0) {
                if (!ts.getCollisionShape(level, top).isEmpty()) return false;
            } else if (!ts.is(net.minecraft.world.level.block.Blocks.SMOOTH_STONE_SLAB)) return false;
        }
        for (int dy = 0; dy < 4; dy++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos p = c.offset(dx, dy, dz);
            BlockState s = level.getBlockState(p);
            if (dx == 0 && dz == 0) {
                if (!s.getCollisionShape(level, p).isEmpty()) return false; // шахта должна быть пустой
                continue;
            }
            if (p.equals(skip)) continue;
            // по вертикальным рёбрам — стенки из огнеупорного кирпича (шахта скруглена), можно и кладку
            boolean corner = dx != 0 && dz != 0;
            if (corner && s.is(ModBlocks.FIREBRICK_WALL.get())) continue;
            if (!s.is(ModBlocks.FIREBRICK_MASONRY.get())) return false;
        }
        return true;
    }

    public boolean isFormed() {
        return formed;
    }

    /** Только что собрана молотком — печь готова сразу. */
    public void markFormed() {
        formed = true;
        sync();
    }

    /** Что лежит в печи — высыпается, когда летку ломают или печь разбирают (расплав и топливо пропадают). */
    public List<ItemStack> contents() {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : charge) out.add(s.copy());
        if (baked > 0) out.add(new ItemStack(ModItems.BLAZE_COAL.get(), baked));
        return out;
    }

    // ---------- Чтение ----------

    public boolean isLit() {
        return lit;
    }

    public int getFuel() {
        return fuel;
    }

    /** Чем топили в последний раз — его и видно кусками на поду. */
    private ItemStack fuelItem = new ItemStack(net.minecraft.world.item.Items.COAL);

    public ItemStack getFuelItem() {
        return fuelItem;
    }

    /** Кусков топлива на поду: кусок — один положенный уголь (32 — полный запас, 2 слоя по 4 × 4). */
    public static final int MAX_PIECES = 32;

    public int getFuelPieces() {
        int per = SmithingForgeBlockEntity.FUEL_PER_PIECE;
        return Math.min(MAX_PIECES, (fuel + per - 1) / per);
    }

    /** Сколько ещё гореть топливу, тиков (без мехов). */
    public int getBurnLeft() {
        return fuel;
    }

    /** Входит ли блок в эту печь (подставка, шахта, кольцо плит). */
    public boolean contains(BlockPos p) {
        BlockPos c = shaft();
        return Math.abs(p.getX() - c.getX()) <= 1 && Math.abs(p.getZ() - c.getZ()) <= 1 && p.getY() >= c.getY() - 1 && p.getY() <= c.getY() + 4;
    }

    /** Собранный штукофен, в который входит блок pos (для подсказки фартука); null — нет. */
    @Nullable
    public static BloomeryTapBlockEntity find(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof BloomeryTapBlockEntity t) return t;
        BlockState s = level.getBlockState(pos);
        if (!s.is(ModBlocks.FIREBRICK_MASONRY.get()) && !s.is(ModBlocks.FIREBRICK_WALL.get()) && !s.is(ModBlocks.BLOOMERY_TUYERE.get())
                && !s.is(net.minecraft.world.level.block.Blocks.SMOOTH_STONE) && !s.is(net.minecraft.world.level.block.Blocks.SMOOTH_STONE_SLAB)) return null;
        for (int dy = -4; dy <= 1; dy++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (level.getBlockEntity(pos.offset(dx, dy, dz)) instanceof BloomeryTapBlockEntity t && t.isFormed() && t.contains(pos)) return t;
        }
        return null;
    }

    public boolean isBlazing() {
        return blazeFuel > 0;
    }

    public float getTemperature() {
        return temp;
    }

    public float getAir() {
        return air;
    }

    public List<ItemStack> getCharge() {
        return charge;
    }

    public int getMolten() {
        return molten;
    }

    public Alloy getAlloy() {
        return alloy;
    }

    public int getBaked() {
        return baked;
    }

    public float getMeltProgress() {
        Bloomery.Result r = Bloomery.recipe(charge);
        if (r == null) return 0;
        int total = r.kind() == Bloomery.Kind.BLAZE_COAL ? Bloomery.BAKE_TICKS : Bloomery.MELT_TICKS;
        return Math.min(1, melt / (float) total);
    }

    /** Расплав жидкий (горн не остыл ниже застывания). */
    public boolean isLiquid() {
        return molten > 0 && temp >= alloy.solidBelow;
    }

    public float getCap() {
        if (!lit) return Heat.AMBIENT;
        float base = isBlazing() ? BLAZE_BASE : COAL_BASE, blast = isBlazing() ? BLAZE_BLAST : COAL_BLAST;
        return base + (blast - base) * Math.min(1.0F, air / 0.8F);
    }

    // ---------- Мехи (через фурмы) ----------

    @Override
    public boolean canPump() {
        return level != null && level.getGameTime() - lastPump >= PUMP_COOLDOWN;
    }

    @Override
    public boolean blow() {
        if (level == null || !lit || !canPump()) return false;
        lastPump = level.getGameTime();
        air = Math.min(1.0F, air + AIR_PER_PUMP);
        sync();
        return true;
    }

    @Override
    public BlockPos blowPos() {
        return shaft();
    }

    // ---------- Действия ----------

    /** Разжечь; null — разгорелся, иначе ключ сообщения. */
    @Nullable
    public String ignite() {
        if (lit) return "already_lit";
        if (fuel <= 0) return "no_fuel";
        lit = true;
        setLitState(true);
        sync();
        return null;
    }

    private void setLitState(boolean on) {
        if (level == null) return;
        BlockState s = getBlockState();
        if (s.getValue(BloomeryTapBlock.LIT) != on) level.setBlock(worldPosition, s.setValue(BloomeryTapBlock.LIT, on), Block.UPDATE_ALL);
    }

    /** Штукофен, как горн и печь, топят только углём: каменным, древесным или ифритовым. */
    private static boolean isFuel(ItemStack stack) {
        return SmithingForgeBlockEntity.isFuel(stack);
    }

    /**
     * Положить одну штуку: топливо — в запас, остальное — в шихту, если всё вместе ещё может сложиться в рецепт.
     * null — взято, иначе ключ сообщения ("not_charge" — предмет вообще не для печи).
     */
    @Nullable
    public String insert(ItemStack stack) {
        if (stack.isEmpty()) return "not_charge";
        if (isFuel(stack)) {
            int burn = stack.getBurnTime(RecipeType.SMELTING) * SmithingForgeBlockEntity.COAL_BURN_MULT;
            if (fuel + burn > MAX_FUEL) return "fuel_full";
            fuel += burn;
            if (stack.is(ModItems.BLAZE_COAL.get())) blazeFuel += burn;
            fuelItem = stack.copyWithCount(1);
            sync();
            return null;
        }
        if (SmithingForgeBlockEntity.isWrongFuel(stack)) return "only_coal";
        if (!Bloomery.canAdd(charge, stack)) {
            // сам по себе годится для шихты — значит, не сходится с тем, что уже лежит (или горн полон)
            return Bloomery.canAdd(List.of(), stack) ? "charge_mismatch" : "not_charge";
        }
        ItemStack one = stack.copyWithCount(1);
        one.remove(com.immersivesmithing.registry.ModDataComponents.HEAT.get());
        for (ItemStack s : charge) {
            if (ItemStack.isSameItemSameComponents(s, one)) {
                s.grow(1);
                melt = 0;
                sync();
                return null;
            }
        }
        charge.add(one);
        melt = 0;
        sync();
        return null;
    }

    /**
     * Выпустить расплав через летку в ковш или тигель (не больше capHalves в нём всего). null — налито, иначе ключ
     * сообщения.
     */
    @Nullable
    public String tapInto(ItemStack container, int capHalves) {
        if (level == null) return "empty";
        if (molten <= 0) return "empty";
        if (!isLiquid()) return "solid";
        Crucible.Data d = Crucible.settle(Crucible.of(container), Heat.of(container, level));
        if (!d.powders().isEmpty()) return "container_dirty";
        if (d.metal() > 0 && d.alloy() != alloy) return "container_other";
        int room = capHalves - d.metal();
        if (room <= 0) return "container_full";
        int take = Math.min(room, molten);
        Crucible.Data filled = new Crucible.Data(List.of(), d.metal() + take, true, 0, alloy);
        Crucible.with(container, filled);
        Heat.apply(container, temp, level.getGameTime());
        molten -= take;
        level.playSound(null, worldPosition, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 1.0F, 0.8F);
        level.playSound(null, worldPosition, SoundEvents.BUCKET_FILL_LAVA, SoundSource.BLOCKS, 0.8F, 0.9F);
        Direction f = facing();
        double x = worldPosition.getX() + 0.5 + f.getStepX() * 0.55, y = worldPosition.getY() + 0.3,
                z = worldPosition.getZ() + 0.5 + f.getStepZ() * 0.55;
        if (level instanceof ServerLevel server) server.sendParticles(ParticleTypes.LAVA, x, y, z, 6, 0.1, 0.05, 0.1, 0);
        sync();
        // глиняный тигель от расплава мифрила/адамантия трескается: половина — ломом под ноги
        if (Crucible.cracksOnPour(Crucible.isQuartz(container), alloy, level.getRandom())) {
            // тигель в руках/клещах — разлетается осколками, как сломанный предмет
            if (level instanceof ServerLevel server) server.sendParticles(new net.minecraft.core.particles.ItemParticleOption(
                    ParticleTypes.ITEM, container.copyWithCount(1)), x, y, z, 14, 0.15, 0.1, 0.15, 0.08);
            container.setCount(0);
            crack(level, x, y, z, filled, temp);
            return "crucible_cracked";
        }
        return null;
    }

    /** Глиняный тигель треснул от налитого расплава: звук, дым и половина содержимого (раскалённой) на землю. */
    private static void crack(Level level, double x, double y, double z, Crucible.Data data, float temperature) {
        level.playSound(null, x, y, z, SoundEvents.DECORATED_POT_SHATTER, SoundSource.BLOCKS, 1.0F, 0.8F);
        if (level instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, 12, 0.15, 0.05, 0.15, 0.02);
            server.sendParticles(ParticleTypes.LAVA, x, y, z, 6, 0.15, 0.05, 0.15, 0);
        }
        for (ItemStack s : Crucible.crackRemains(data)) {
            Heat.apply(s, temperature, level.getGameTime());
            ItemEntity e = new ItemEntity(level, x, y, z, s);
            e.setDefaultPickUpDelay();
            level.addFreshEntity(e);
        }
    }

    /** Тигель перед леткой треснет, когда кончится струя (решено при выпуске). */
    private boolean crackPending;

    /** Выпуск через носик летки: когда начался (струя рисуется {@link #POUR_TICKS} тиков), каким металлом и жаром. */
    public static final int POUR_TICKS = 30;
    private long pourStart = -1000;
    private Alloy pourAlloy = Alloy.IRON;
    private float pourTemp;

    /** Ход выпуска 0..1, −1 — не льётся (для струи). */
    public float pourProgress(float partialTick) {
        if (level == null) return -1;
        float t = (level.getGameTime() + partialTick - pourStart) / POUR_TICKS;
        return t < 0 || t >= 1 ? -1 : t;
    }

    public Alloy getPourAlloy() {
        return pourAlloy;
    }

    public float getPourTemp() {
        return pourTemp;
    }

    /**
     * Выпустить расплав через носик летки в тигель перед ней (на блок ниже — печь на подставке; до 2 слитков в тигле
     * всего). null — налито, иначе ключ сообщения.
     */
    @Nullable
    public String tapIntoCrucible() {
        if (level == null || molten <= 0) return "empty";
        if (!isLiquid()) return "solid";
        if (pourProgress(0) >= 0) return null; // ещё льётся
        if (!(level.getBlockEntity(crucibleSpot()) instanceof CrucibleBlockEntity crucible)) return "no_crucible";
        Crucible.Data d = Crucible.settle(crucible.getData(), crucible.getTemperature());
        if (!d.powders().isEmpty()) return "container_dirty";
        if (d.metal() > 0 && d.alloy() != alloy) return "container_other";
        int room = 2 * Crucible.HALVES - d.metal();
        if (room <= 0) return "container_full";
        int take = Math.min(room, molten);
        crucible.setData(new Crucible.Data(List.of(), d.metal() + take, true, 0, alloy));
        crucible.setTemperature(temp);
        molten -= take;
        pourStart = level.getGameTime();
        pourAlloy = alloy;
        pourTemp = temp;
        // глиняный тигель от мифрила/адамантия треснет, когда струя кончится
        crackPending = Crucible.cracksOnPour(crucible.isQuartz(), alloy, level.getRandom());
        level.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY_LAVA, SoundSource.BLOCKS, 0.8F, 1.0F);
        level.playSound(null, worldPosition, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.8F, 0.8F);
        sync();
        return null;
    }

    /** Куда ставят тигель: перед леткой, на блок ниже (печь стоит на подставке) — под кончик носика. */
    public BlockPos crucibleSpot() {
        return worldPosition.relative(facing()).below();
    }

    /** Забрать запечённый ифритовый уголь. */
    public ItemStack takeBaked() {
        if (baked <= 0) return ItemStack.EMPTY;
        ItemStack out = new ItemStack(ModItems.BLAZE_COAL.get(), baked);
        baked = 0;
        sync();
        return out;
    }

    /** Коротко — что в печи (для сообщения без фартука). */
    public Component status() {
        MutableComponent c = Component.translatable(lit ? "message.immersivesmithing.bloomery.status_lit"
                : "message.immersivesmithing.bloomery.status_out");
        if (molten > 0) c.append(" · ").append(Component.translatable("message.immersivesmithing.bloomery.status_molten",
                Component.translatable("hud.immersivesmithing.part.material." + alloy.id()), Crucible.ingotsText(molten)));
        if (!charge.isEmpty()) c.append(" · ").append(Component.translatable(Bloomery.recipe(charge) != null
                ? "message.immersivesmithing.bloomery.status_charge_ready" : "message.immersivesmithing.bloomery.status_charge_wait"));
        return c;
    }

    // ---------- Тик ----------

    public static void serverTick(Level level, BlockPos pos, BlockState state, BloomeryTapBlockEntity b) {
        long now = level.getGameTime();
        if (b.crackPending && b.pourProgress(0) < 0) {
            b.crackPending = false;
            BlockPos spot = b.crucibleSpot();
            // трещины растут по тиглю, потом он разваливается (CrucibleBlockEntity#tickCrack)
            if (level.getBlockEntity(spot) instanceof CrucibleBlockEntity crucible && !crucible.isQuartz()) crucible.startCrack();
            b.setChanged();
        }
        if (now % 20 == 0) {
            BlockPos c = b.shaft();
            // разобрали — летка с носиком снова становится простой кладкой, содержимое высыпается
            if (level.hasChunksAt(c.offset(-1, -1, -1), c.offset(1, 4, 1)) && !b.checkStructure()) {
                level.setBlock(pos, ModBlocks.FIREBRICK_MASONRY.get().defaultBlockState(), Block.UPDATE_ALL);
                return;
            }
            if (!b.formed) b.markFormed();
        }
        if (!b.formed) return;
        // колошник: всё, что бросили сверху в шахту, падает на под — топливо в запас, годное — в шихту
        if (now % 5 == 0) b.absorbFromShaft();
        if (b.lit && now % 10 == 0) {
            BlockPos c = b.shaft();
            // вода (источник или течение) сверху в шахту — горн тухнет (топливо цело, разжечь заново)
            for (int dy = 0; dy <= 4; dy++) {
                if (level.getFluidState(c.above(dy)).is(net.minecraft.tags.FluidTags.WATER)) {
                    b.lit = false;
                    b.air = 0;
                    b.setLitState(false);
                    level.playSound(null, c, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0F, 0.7F);
                    if (level instanceof net.minecraft.server.level.ServerLevel server) server.sendParticles(
                            net.minecraft.core.particles.ParticleTypes.CLOUD, c.getX() + 0.5, c.getY() + 0.6, c.getZ() + 0.5, 20, 0.25, 0.4, 0.25, 0.03);
                    b.sync();
                    break;
                }
            }
        }
        // кто попал внутрь горящей шахты — сильный ожог и горит
        if (b.lit && now % 10 == 0) {
            BlockPos c = b.shaft();
            var box = new net.minecraft.world.phys.AABB(c.getX(), c.getY(), c.getZ(), c.getX() + 1, c.getY() + 4.5, c.getZ() + 1);
            for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box)) {
                if (e.fireImmune()) continue;
                e.hurt(level.damageSources().inFire(), INSIDE_DAMAGE + b.temp / INSIDE_PER);
                e.igniteForSeconds(INSIDE_FIRE_SECONDS);
            }
        }
        // топливо: ифритовый уголь горит первым; мехи раздувают — горит быстрее
        if (b.lit) {
            if (b.fuel > 0) {
                b.fuel--;
                if (b.blazeFuel > 0) b.blazeFuel--;
                if (b.air > 0 && b.fuel > 0 && level.random.nextFloat() < b.air * 1.5F) b.fuel--;
                b.blazeFuel = Math.min(b.blazeFuel, b.fuel);
            }
            if (b.fuel <= 0) {
                b.lit = false;
                b.air = 0;
                b.setLitState(false);
                b.sync();
            }
        }
        b.air = Math.max(0, b.air - 1.0F / AIR_FADE_TICKS);
        // горн идёт к пределу: греется медленно (мехами — до ×4), остывает ещё медленнее
        float cap = b.getCap();
        if (b.temp < cap) b.temp = Math.min(cap, b.temp + HEAT_UP * (1 + 3.0F * b.air));
        else if (b.temp > cap) b.temp = Math.max(cap, b.temp - (b.lit ? COOL_LIT : COOL_OUT));
        // плавка / запекание шихты
        Bloomery.Result r = Bloomery.recipe(b.charge);
        if (r == null) {
            b.melt = 0;
        } else if (b.temp >= r.temperature() - 0.5F && b.fits(r)) {
            int total = r.kind() == Bloomery.Kind.BLAZE_COAL ? Bloomery.BAKE_TICKS : Bloomery.MELT_TICKS;
            // запекание жарче идёт быстрее (как в тигле)
            int rate = r.kind() == Bloomery.Kind.BLAZE_COAL ? Math.round(Math.min(4, 1 + (b.temp - Crucible.BAKE_TEMP) / 200)) : 1;
            b.melt += rate;
            if (b.melt >= total) {
                if (r.molten()) {
                    b.molten += r.amount();
                    b.alloy = r.alloy();
                } else {
                    b.baked += r.amount();
                }
                b.charge.clear();
                b.melt = 0;
                level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 1.0F, 0.7F);
                level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.6F, 0.6F);
                b.sync();
            }
        }
        // бульканье расплава (пламя, дым и искры из колошника — на клиенте, clientTick)
        if (b.isLiquid() && now % 30 == 0) level.playSound(null, b.shaft(), SoundEvents.LAVA_AMBIENT, SoundSource.BLOCKS, 0.5F, 0.8F);
        if (now % 10 == 0 && (b.lit || b.temp > Heat.AMBIENT + 0.5F)) b.sync();
    }

    /**
     * Колошник: чем жарче горн, тем выше вздымается пламя и гуще дым; от сильного жара (и под мехами) летят искры.
     * Жар 400 °C → 0, предел ифритового угля под мехами → 1.
     */
    public static void clientTick(Level level, BlockPos pos, BlockState state, BloomeryTapBlockEntity b) {
        if (!b.formed || !b.lit) return;
        var r = level.random;
        float h = Math.clamp((b.temp - 400) / (BLAZE_BLAST - 400), 0, 1);
        float air = b.air;
        BlockPos c = b.shaft();
        // шахта — столб 1 × 1 от пода (над углями) до колошника (верх плит — 4,5 блока над подом)
        double x = c.getX() + 0.5, z = c.getZ() + 0.5;
        double bed = c.getY() + 0.1 + 0.06 * ((b.getFuelPieces() + 15) / 16), y = c.getY() + 4.45;
        // пламя: языки от углей по всей шахте — с жаром взлетают всё выше, на пределе вырываются из колошника
        double reach = 0.6 + 3.9 * h + 0.8 * air;
        int flames = (int) (1 + h * 5 + air * 3 + r.nextFloat());
        for (int i = 0; i < flames; i++) {
            double fy = bed + Math.pow(r.nextFloat(), 1.6) * reach;
            level.addParticle(ParticleTypes.FLAME, x + (r.nextFloat() - 0.5) * 0.8, fy, z + (r.nextFloat() - 0.5) * 0.8,
                    (r.nextFloat() - 0.5) * 0.01, 0.02 + 0.08 * h + 0.06 * air + r.nextFloat() * 0.03, (r.nextFloat() - 0.5) * 0.01);
        }
        // дым: поднимается со всей глубины шахты и валит из колошника; с жаром — гуще и выше,
        // совсем раскалённый горн дымит сигнальным столбом
        if (r.nextFloat() < 0.35F + 0.5F * h) {
            double sy = bed + 0.5 + r.nextFloat() * (y - bed - 0.5);
            level.addParticle(ParticleTypes.SMOKE, x + (r.nextFloat() - 0.5) * 0.7, sy, z + (r.nextFloat() - 0.5) * 0.7,
                    0, 0.05 + 0.08 * h, 0);
        }
        if (r.nextFloat() < 0.25F + 0.5F * h) {
            boolean signal = h > 0.55F && r.nextFloat() < h - 0.4F;
            level.addAlwaysVisibleParticle(signal ? ParticleTypes.CAMPFIRE_SIGNAL_SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE, true,
                    x + (r.nextFloat() - 0.5) * 0.5, y - r.nextFloat() * 2.5, z + (r.nextFloat() - 0.5) * 0.5,
                    (r.nextFloat() - 0.5) * 0.01, 0.04 + 0.06 * h, (r.nextFloat() - 0.5) * 0.01);
        }
        if (r.nextFloat() < 0.1F + 0.3F * h) {
            level.addParticle(ParticleTypes.LARGE_SMOKE, x + (r.nextFloat() - 0.5) * 0.6, bed + 1 + r.nextFloat() * (y - bed - 0.7),
                    z + (r.nextFloat() - 0.5) * 0.6, 0, 0.05 + 0.1 * h, 0);
        }
        // гул: раскалённая печь на тяге гудит низко и ровно — внахлёст, чтобы не было пауз; громче с жаром и мехами
        if (level.getGameTime() % 10 == 0) com.immersivesmithing.client.BloomeryRoarSound.ensure(b);
        // искорки жара: взлетают по шахте и вылетают из колошника — от жара и от каждого качка мехов
        float sparks = 0.3F + Math.max(0, h - 0.25F) * 0.8F + air * 0.9F;
        int n = (int) sparks + (r.nextFloat() < sparks % 1 ? 1 : 0);
        for (int i = 0; i < n; i++) {
            // со всей глубины шахты: снизу — от углей, выше — уже летящие к колошнику
            double sy = bed + r.nextFloat() * (y + 0.1 - bed);
            double spread = sy < y - 0.1 ? 0.06 : 0.18; // в шахте стенки не дают разлетаться
            level.addParticle(com.immersivesmithing.registry.ModParticles.EMBER.get(),
                    x + (r.nextFloat() - 0.5) * 0.6, sy, z + (r.nextFloat() - 0.5) * 0.6,
                    (r.nextFloat() - 0.5) * spread * 0.5, 0.06 + 0.08 * h + r.nextFloat() * 0.05, (r.nextFloat() - 0.5) * spread * 0.5);
        }
    }

    /** Поместится ли то, что выйдет: расплав того же металла в пределах горна; ифритовый уголь — пока прежний не забрали. */
    private boolean fits(Bloomery.Result r) {
        if (!r.molten()) return baked == 0;
        return (molten == 0 || alloy == r.alloy()) && molten + r.amount() <= Bloomery.CAPACITY_HALVES;
    }

    private void absorbFromShaft() {
        if (level == null) return;
        BlockPos c = shaft();
        AABB box = new AABB(c.getX() + 0.05, c.getY(), c.getZ() + 0.05, c.getX() + 0.95, c.getY() + 6, c.getZ() + 0.95);
        boolean changed = false;
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box)) {
            ItemStack s = e.getItem();
            // только то, что уже упало на под (не пролетающее мимо)
            if (e.getY() > c.getY() + 1.2) continue;
            while (!s.isEmpty() && insert(s) == null) {
                s.shrink(1);
                changed = true;
            }
            if (s.isEmpty()) e.discard();
            else e.setItem(s);
        }
        if (changed) level.playSound(null, c, SoundEvents.GRAVEL_FALL, SoundSource.BLOCKS, 0.4F, 1.4F);
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ---------- Сохранение ----------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("Formed", formed);
        tag.putBoolean("Lit", lit);
        tag.putInt("Fuel", fuel);
        tag.putInt("BlazeFuel", blazeFuel);
        tag.put("FuelItem", fuelItem.save(registries));
        tag.putFloat("Air", air);
        tag.putFloat("Temp", temp);
        tag.putLong("LastPump", lastPump);
        ListTag list = new ListTag();
        for (ItemStack s : charge) list.add(s.save(registries));
        tag.put("Charge", list);
        tag.putInt("Melt", melt);
        tag.putInt("Molten", molten);
        tag.putString("Alloy", alloy.id());
        tag.putInt("Baked", baked);
        tag.putLong("PourStart", pourStart);
        tag.putString("PourAlloy", pourAlloy.id());
        tag.putFloat("PourTemp", pourTemp);
        tag.putBoolean("CrackPending", crackPending);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        formed = tag.getBoolean("Formed");
        lit = tag.getBoolean("Lit");
        fuel = tag.getInt("Fuel");
        blazeFuel = tag.getInt("BlazeFuel");
        ItemStack fi = tag.contains("FuelItem") ? ItemStack.parseOptional(registries, tag.getCompound("FuelItem")) : ItemStack.EMPTY;
        fuelItem = fi.isEmpty() ? new ItemStack(net.minecraft.world.item.Items.COAL) : fi;
        air = tag.getFloat("Air");
        temp = tag.contains("Temp") ? tag.getFloat("Temp") : Heat.AMBIENT;
        lastPump = tag.contains("LastPump") ? tag.getLong("LastPump") : -100;
        charge.clear();
        for (Tag t : tag.getList("Charge", Tag.TAG_COMPOUND)) {
            ItemStack s = ItemStack.parseOptional(registries, (CompoundTag) t);
            if (!s.isEmpty()) charge.add(s);
        }
        melt = tag.getInt("Melt");
        molten = tag.getInt("Molten");
        alloy = Alloy.byId(tag.getString("Alloy"));
        baked = tag.getInt("Baked");
        pourStart = tag.contains("PourStart") ? tag.getLong("PourStart") : -1000;
        pourAlloy = Alloy.byId(tag.getString("PourAlloy"));
        pourTemp = tag.getFloat("PourTemp");
        crackPending = tag.getBoolean("CrackPending");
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
