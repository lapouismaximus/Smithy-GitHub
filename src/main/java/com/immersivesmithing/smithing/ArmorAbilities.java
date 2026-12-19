package com.immersivesmithing.smithing;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.network.ModNetwork;
import com.immersivesmithing.smithing.Tempering.Medium;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Способности брони: 4 детали одной жидкости дают одну способность (числа — {@link SetBonus}). Все, кроме Плача
 * Незера, включаются клавишей (V по умолчанию); «Слеза» Плача Незера срабатывает сама вместо смерти.
 * Перезарядки хранятся в постоянных данных игрока (переживают перезаход и смерть).
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class ArmorAbilities {
    private ArmorAbilities() {}

    private static final String READY = ImmersiveSmithing.MODID + ".ability_ready";
    private static final String TOTAL = ImmersiveSmithing.MODID + ".ability_total";
    private static final String TEAR_READY = ImmersiveSmithing.MODID + ".tear_ready";
    private static final String TEAR_TOTAL = ImmersiveSmithing.MODID + ".tear_total";
    /** Слеза потрачена и ждёт сна. */
    private static final String TEAR_SPENT = ImmersiveSmithing.MODID + ".tear_spent";
    /** До какого тика действует включённая способность (для отсчёта на значке). */
    private static final String ACTIVE_END = ImmersiveSmithing.MODID + ".ability_active_end";

    /** Способность с длительностью, которая сейчас действует. */
    private record Active(Medium medium, long end, float strength) {}

    private static final Map<ServerPlayer, Active> ACTIVE = new WeakHashMap<>();

    /** Масляная лужа: где, какого радиуса, до какого времени и чья. */
    private record Puddle(ServerLevel level, Vec3 center, float radius, long end, UUID owner) {}

    private static final List<Puddle> PUDDLES = new ArrayList<>();

    /** Корка на лаве от «Шага по лаве»: позиция → не раньше какого времени снова стать лавой. */
    private static final Map<ServerLevel, Map<BlockPos, Long>> CRUST = new WeakHashMap<>();

    /**
     * Невидимость от брони (Покров тьмы, Шаг в тень, Глубина): эффект без частиц. В отличие от зелья, такая
     * невидимость прячет и кованую броню, а мобы видят игрока как без брони.
     */
    public static boolean cloaked(LivingEntity entity) {
        MobEffectInstance e = entity.getEffect(MobEffects.INVISIBILITY);
        return e != null && !e.isVisible();
    }

    /** Мобы замечают невидимого от брони, будто брони на нём нет (иначе полная броня почти выдаёт). */
    @SubscribeEvent
    public static void onVisibility(net.neoforged.neoforge.event.entity.living.LivingEvent.LivingVisibilityEvent event) {
        LivingEntity e = event.getEntity();
        if (!cloaked(e)) return;
        float cover = Math.max(0.1F, e.getArmorCoverPercentage());
        event.modifyVisibility(0.1F / cover);
    }

    // ---------- Нажатие клавиши ----------

    public static void use(ServerPlayer player) {
        ArmorSets.State state = ArmorSets.of(player);
        Medium m = state.ability();
        if (m == null) {
            bar(player, "message.immersivesmithing.ability.none");
            return;
        }
        if (m == Medium.GHAST_TEAR) {
            bar(player, "message.immersivesmithing.ability.passive");
            return;
        }
        long now = player.level().getGameTime();
        long ready = player.getPersistentData().getLong(READY);
        if (now < ready) {
            bar(player, "message.immersivesmithing.ability.cooldown", (ready - now + 19) / 20);
            return;
        }
        float s = state.strength(m, ArmorSets.ABILITY);
        if (!activate(player, m, s, now)) return;
        int cd = Math.round(SetBonus.cooldown(m, s) * 20);
        player.getPersistentData().putLong(READY, now + cd);
        player.getPersistentData().putInt(TOTAL, cd);
        player.getPersistentData().putLong(ACTIVE_END, now + duration(m, s));
        sync(player);
    }

    /** Сколько тиков действует способность (0 — мгновенная: скачок, рывок). */
    private static int duration(Medium m, float s) {
        float sec = switch (m) {
            case MAGMA -> SetBonus.lavaWalk(s);
            case FROST -> SetBonus.icePath(s);
            case WATER -> SetBonus.shower(s);
            case OIL -> SetBonus.puddle(s);
            case INK -> SetBonus.cloak(s);
            default -> 0;
        };
        return Math.round(sec * 20);
    }

    /** Способность прервалась раньше срока (сняли броню, погиб) — отсчёт на значке убрать. */
    private static void endActive(ServerPlayer p) {
        CompoundTag d = p.getPersistentData();
        if (d.getLong(ACTIVE_END) > p.level().getGameTime()) {
            d.remove(ACTIVE_END);
            sync(p);
        }
    }

    /** Включить способность; false — не получилось (не в воде, некуда прыгнуть), перезарядка не тратится. */
    private static boolean activate(ServerPlayer p, Medium m, float s, long now) {
        ServerLevel level = p.serverLevel();
        switch (m) {
            case MAGMA -> {
                int t = Math.round(SetBonus.lavaWalk(s) * 20);
                ACTIVE.put(p, new Active(m, now + t, s));
                p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, t + 60, 0));
                sound(p, SoundEvents.FIRECHARGE_USE, 0.8F);
                level.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 0.2, p.getZ(), 30, 0.5, 0.1, 0.5, 0.05);
            }
            case FROST -> {
                ACTIVE.put(p, new Active(m, now + Math.round(SetBonus.icePath(s) * 20), s));
                sound(p, SoundEvents.PLAYER_HURT_FREEZE, 1.2F);
                level.sendParticles(ParticleTypes.SNOWFLAKE, p.getX(), p.getY() + 0.5, p.getZ(), 40, 0.6, 0.4, 0.6, 0.05);
            }
            case WATER -> {
                p.clearFire();
                p.setTicksFrozen(0);
                for (MobEffectInstance e : new ArrayList<>(p.getActiveEffects())) {
                    if (e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) p.removeEffect(e.getEffect());
                }
                p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, Math.round(SetBonus.shower(s) * 20), 1));
                sound(p, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.0F);
                level.sendParticles(ParticleTypes.SPLASH, p.getX(), p.getY() + 2.2, p.getZ(), 80, 0.4, 0.2, 0.4, 0.1);
                level.sendParticles(ParticleTypes.FALLING_WATER, p.getX(), p.getY() + 2.2, p.getZ(), 40, 0.4, 0.1, 0.4, 0);
            }
            case OIL -> {
                PUDDLES.add(new Puddle(level, p.position(), SetBonus.puddleRadius(s), now + Math.round(SetBonus.puddle(s) * 20), p.getUUID()));
                sound(p, SoundEvents.BUCKET_EMPTY, 0.6F);
                sound(p, SoundEvents.HONEY_BLOCK_SLIDE, 0.7F);
            }
            case INK -> {
                p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, Math.round(SetBonus.cloak(s) * 20), 0, false, false, true));
                ACTIVE.put(p, new Active(m, now + Math.round(SetBonus.cloak(s) * 20), s));
                loseTargets(p);
                sound(p, SoundEvents.SQUID_SQUIRT, 0.8F);
                level.sendParticles(ParticleTypes.SQUID_INK, p.getX(), p.getY() + 1, p.getZ(), 60, 0.5, 0.8, 0.5, 0.05);
            }
            case CHORUS -> {
                if (!leap(p, SetBonus.leap(s))) {
                    bar(p, "message.immersivesmithing.ability.no_room");
                    return false;
                }
            }
            case SEA_BRINE -> {
                if (!p.isInWater()) {
                    bar(p, "message.immersivesmithing.ability.water_only");
                    return false;
                }
                // под водой скорость гаснет ×0,8 за тик: путь ≈ 5 × начальная скорость
                p.setDeltaMovement(p.getLookAngle().scale(SetBonus.dash(s) / 5.0));
                p.hurtMarked = true;
                sound(p, SoundEvents.DOLPHIN_SPLASH, 1.0F);
                level.sendParticles(ParticleTypes.BUBBLE, p.getX(), p.getY() + 1, p.getZ(), 40, 0.4, 0.6, 0.4, 0.1);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Настой хоруса «Скачок»: туда, куда смотришь. */
    private static boolean leap(ServerPlayer p, float distance) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        Vec3 end = eye.add(look.scale(distance));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 at = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation().subtract(look.scale(0.5));
        // ногами — на опору под точкой (не ниже 6 блоков), иначе туда, куда смотрел
        Vec3 feet = new Vec3(at.x, at.y - p.getEyeHeight() * 0.5, at.z);
        Vec3 found = null;
        for (int up = 0; up <= 2 && found == null; up++) {
            Vec3 c = feet.add(0, up, 0);
            if (!level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(c))) continue;
            Vec3 ground = c;
            for (int i = 0; i < 6; i++) {
                Vec3 lower = ground.add(0, -1, 0);
                if (!level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(lower))) break;
                ground = lower;
            }
            // встать ровно на верх блока
            BlockPos below = BlockPos.containing(ground.x, ground.y - 1, ground.z);
            double top = below.getY() + level.getBlockState(below).getCollisionShape(level, below).max(net.minecraft.core.Direction.Axis.Y);
            if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty() && top <= ground.y + 0.01 && top > ground.y - 1) {
                Vec3 standing = new Vec3(ground.x, top, ground.z);
                if (level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(standing))) ground = standing;
            }
            found = ground;
        }
        if (found == null || found.distanceTo(p.position()) < 1.5) return false;
        Vec3 from = p.position();
        if (p.isPassenger()) p.stopRiding();
        p.teleportTo(found.x, found.y, found.z);
        p.resetFallDistance();
        level.gameEvent(GameEvent.TELEPORT, from, GameEvent.Context.of(p));
        level.playSound(null, from.x, from.y, from.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1, 1);
        level.playSound(null, found.x, found.y, found.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1, 1.2F);
        level.sendParticles(ParticleTypes.PORTAL, from.x, from.y + 1, from.z, 30, 0.3, 0.6, 0.3, 0.3);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, found.x, found.y + 1, found.z, 30, 0.3, 0.6, 0.3, 0.05);
        return true;
    }

    // ---------- Действие способностей с длительностью ----------

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p);
        if (a == null) return;
        if (p.level().getGameTime() >= a.end() || ArmorSets.of(p).ability() != a.medium() || !p.isAlive()) {
            ACTIVE.remove(p);
            endActive(p);
            return;
        }
        switch (a.medium()) {
            case MAGMA -> crust(p);
            case FROST -> freeze(p, SetBonus.icePathRadius(a.strength()));
            case INK -> {
                if (p.tickCount % 5 == 0) loseTargets(p);
            }
            default -> {}
        }
    }

    /** Огненный отвар: лава под ногами и вокруг застывает коркой (магма), пока ты рядом. */
    private static void crust(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        long until = level.getGameTime() + 40;
        Map<BlockPos, Long> map = CRUST.computeIfAbsent(level, l -> new HashMap<>());
        BlockPos feet = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos pos = feet.offset(dx, 0, dz);
                BlockState st = level.getBlockState(pos);
                if (map.containsKey(pos)) {
                    map.put(pos.immutable(), until);
                } else if (st.is(Blocks.LAVA) && st.getFluidState().isSource() && level.getBlockState(pos.above()).isAir()) {
                    level.setBlockAndUpdate(pos, Blocks.MAGMA_BLOCK.defaultBlockState());
                    map.put(pos.immutable(), until);
                }
            }
        }
        // упал в лаву — выталкивает наверх
        if (p.isInLava()) {
            p.setDeltaMovement(p.getDeltaMovement().x, 0.35, p.getDeltaMovement().z);
            p.hurtMarked = true;
        }
    }

    /** Иней: вода вокруг замерзает подтаивающим льдом, как у «Ледохода». */
    private static void freeze(ServerPlayer p, int r) {
        freeze(p, r, -1);
    }

    /** То же; {@code ticks} — через сколько лёд начнёт таять (−1 — как у «Ледохода», 3–6 с). */
    public static void freeze(ServerPlayer p, int r, int ticks) {
        if (!p.onGround()) return;
        ServerLevel level = p.serverLevel();
        BlockPos at = p.blockPosition();
        BlockState ice = Blocks.FROSTED_ICE.defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-r, -1, -r), at.offset(r, -1, r))) {
            if (!pos.closerToCenterThan(p.position(), r + 0.5)) continue;
            if (!level.getBlockState(pos.above()).isAir()) continue;
            BlockState st = level.getBlockState(pos);
            if (st.is(Blocks.WATER) && st.getFluidState().isSource() && ice.canSurvive(level, pos)
                    && level.isUnobstructed(ice, pos, net.minecraft.world.phys.shapes.CollisionContext.empty())) {
                level.setBlockAndUpdate(pos, ice);
                level.scheduleTick(pos, Blocks.FROSTED_ICE, ticks > 0 ? ticks + p.getRandom().nextInt(20)
                        : net.minecraft.util.Mth.nextInt(p.getRandom(), 60, 120));
            }
        }
    }

    /** Тушь: мобы рядом теряют тебя из виду. */
    private static void loseTargets(ServerPlayer p) {
        for (Mob mob : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(24))) {
            if (mob.getTarget() == p) mob.setTarget(null);
        }
    }

    // ---------- Мир: корка на лаве и масляные лужи ----------

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (now % 5 != 0) return;
        Map<BlockPos, Long> crust = CRUST.get(level);
        if (crust != null && !crust.isEmpty()) {
            for (Iterator<Map.Entry<BlockPos, Long>> it = crust.entrySet().iterator(); it.hasNext(); ) {
                var e = it.next();
                if (now < e.getValue()) continue;
                if (level.getBlockState(e.getKey()).is(Blocks.MAGMA_BLOCK)) {
                    level.setBlockAndUpdate(e.getKey(), Blocks.LAVA.defaultBlockState());
                    level.sendParticles(ParticleTypes.LAVA, e.getKey().getX() + 0.5, e.getKey().getY() + 1, e.getKey().getZ() + 0.5, 2, 0.3, 0, 0.3, 0);
                }
                it.remove();
            }
        }
        for (Iterator<Puddle> it = PUDDLES.iterator(); it.hasNext(); ) {
            Puddle pd = it.next();
            if (pd.level() != level) continue;
            if (now >= pd.end()) {
                it.remove();
            } else if (puddleTick(pd, now)) {
                it.remove();
                // лужа сгорела раньше срока — отсчёт у хозяина убрать
                ServerPlayer owner = level.getServer().getPlayerList().getPlayer(pd.owner());
                if (owner != null) endActive(owner);
            }
        }
    }

    /** Масляная лужа раз в 5 тиков; true — сгорела, убрать. */
    private static boolean puddleTick(Puddle pd, long now) {
        ServerLevel level = pd.level();
        Vec3 c = pd.center();
        float r = pd.radius();
        var rnd = level.getRandom();
        for (int i = 0; i < Math.round(r * 4); i++) {
            double a = rnd.nextDouble() * Math.PI * 2, d = Math.sqrt(rnd.nextDouble()) * r;
            level.sendParticles(ParticleTypes.SQUID_INK, c.x + Math.cos(a) * d, c.y + 0.1, c.z + Math.sin(a) * d, 1, 0, 0, 0, 0);
        }
        AABB box = new AABB(c.x - r, c.y - 1, c.z - r, c.x + r, c.y + 2, c.z + r);
        List<LivingEntity> inside = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (e.getUUID().equals(pd.owner()) || e instanceof Player) continue;
            double dx = e.getX() - c.x, dz = e.getZ() - c.z;
            if (dx * dx + dz * dz > r * r) continue;
            inside.add(e);
        }
        boolean burning = false;
        for (LivingEntity e : inside) {
            if (e.isOnFire()) burning = true;
            // вязнут и скользят
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 2, false, false));
            e.setDeltaMovement(e.getDeltaMovement().add((rnd.nextDouble() - 0.5) * 0.25, 0, (rnd.nextDouble() - 0.5) * 0.25));
        }
        if (!burning && now % 10 == 0) {
            int ir = (int) Math.ceil(r);
            BlockPos center = BlockPos.containing(c);
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-ir, -1, -ir), center.offset(ir, 1, ir))) {
                BlockState st = level.getBlockState(pos);
                if (st.is(BlockTags.FIRE) || st.is(Blocks.LAVA) || CampfireBlock.isLitCampfire(st)) {
                    burning = true;
                    break;
                }
            }
        }
        if (!burning) return false;
        // масло вспыхивает: все, кто в луже, горят
        for (LivingEntity e : inside) e.igniteForSeconds(6);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.2F, 0.7F);
        for (int i = 0; i < Math.round(r * 12); i++) {
            double a = rnd.nextDouble() * Math.PI * 2, d = Math.sqrt(rnd.nextDouble()) * r;
            level.sendParticles(ParticleTypes.FLAME, c.x + Math.cos(a) * d, c.y + 0.2, c.z + Math.sin(a) * d, 1, 0, 0.1, 0, 0.03);
        }
        return true;
    }

    // ---------- Плач Незера: «Слеза» вместо смерти ----------

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        ArmorSets.State state = ArmorSets.of(p);
        if (state.ability() != Medium.GHAST_TEAR || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        // потраченная Слеза заряжается заново только сном (onWake)
        if (p.getPersistentData().getBoolean(TEAR_SPENT)) return;
        float s = state.strength(Medium.GHAST_TEAR, ArmorSets.ABILITY);
        event.setCanceled(true);
        p.setHealth(Math.min(p.getMaxHealth(), SetBonus.tearHealth(s) * 2));
        p.removeAllEffects();
        p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1));
        p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1));
        p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 400, 0));
        sound(p, SoundEvents.TOTEM_USE, 1.0F);
        sound(p, SoundEvents.GHAST_HURT, 1.4F);
        p.serverLevel().sendParticles(ParticleTypes.FALLING_OBSIDIAN_TEAR, p.getX(), p.getY() + 2, p.getZ(), 40, 0.5, 0.3, 0.5, 0);
        p.serverLevel().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1, p.getZ(), 60, 0.4, 0.6, 0.4, 0.4);
        p.getPersistentData().putBoolean(TEAR_SPENT, true);
        bar(p, "message.immersivesmithing.ability.tear_saved");
        sync(p);
    }

    /** Выспался в кровати (ночь прошла: всех будят разом, updateLevel = false) — Слеза снова готова. */
    @SubscribeEvent
    public static void onWake(net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.wakeImmediately()
                || event.updateLevel() || !p.getPersistentData().getBoolean(TEAR_SPENT)) return;
        p.getPersistentData().remove(TEAR_SPENT);
        if (ArmorSets.of(p).ability() == Medium.GHAST_TEAR) bar(p, "message.immersivesmithing.ability.tear_recharged");
        sync(p);
    }

    // ---------- Перезарядки: сохранение и отправка клиенту ----------

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag from = event.getOriginal().getPersistentData(), to = event.getEntity().getPersistentData();
        for (String k : new String[]{READY, TOTAL, TEAR_READY, TEAR_TOTAL, TEAR_SPENT}) {
            if (from.contains(k)) to.put(k, from.get(k).copy());
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) ACTIVE.remove(p);
    }

    private static void sync(ServerPlayer p) {
        long now = p.level().getGameTime();
        CompoundTag d = p.getPersistentData();
        // Слеза: -1 — потрачена, ждёт сна
        int a = (int) Math.max(0, d.getLong(READY) - now), t = d.getBoolean(TEAR_SPENT) ? -1 : 0;
        int act = (int) Math.max(0, d.getLong(ACTIVE_END) - now);
        PacketDistributor.sendToPlayer(p, new ModNetwork.Cooldowns(a, d.getInt(TOTAL), t, d.getInt(TEAR_TOTAL), act));
    }

    private static void bar(ServerPlayer p, String key, Object... args) {
        p.displayClientMessage(Component.translatable(key, args), true);
    }

    private static void sound(ServerPlayer p, SoundEvent sound, float pitch) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, 1.0F, pitch);
    }

    /** Перезарядки на клиенте (для индикатора): тиков до готовности и полная длина. Только числа — без клиентских классов. */
    public static final class Client {
        public static int ability, abilityTotal, tear, tearTotal;
        /** Сколько тиков ещё действует включённая способность. */
        public static int active;
        /** Привычка к тяжёлой броне (0..1). */
        public static float habit;

        private Client() {}

        public static void set(ModNetwork.Cooldowns c) {
            ability = c.ability();
            abilityTotal = Math.max(1, c.abilityTotal());
            tear = c.tear();
            tearTotal = Math.max(1, c.tearTotal());
            active = c.active();
        }

        public static void tick() {
            if (ability > 0) ability--;
            if (active > 0) active--;
            if (tear > 0) tear--;
        }
    }
}
