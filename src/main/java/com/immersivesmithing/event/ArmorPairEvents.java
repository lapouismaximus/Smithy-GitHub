package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.ArmorAbilities;
import com.immersivesmithing.smithing.ArmorPair;
import com.immersivesmithing.smithing.ArmorSets;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/** Свойства пар жидкостей (2 + 2 благородные детали), см. {@link ArmorPair}. */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class ArmorPairEvents {
    private ArmorPairEvents() {}

    private static float pair(LivingEntity e, ArmorPair p) {
        return ArmorSets.of(e).pair(p);
    }

    /** Перезарядки облаков пара и чернил: когда снова можно. */
    private static final Map<Player, Long> STEAM_READY = new WeakHashMap<>(), DEPTH_READY = new WeakHashMap<>();
    private static final String UNDERSIDE_READY = ImmersiveSmithing.MODID + ".underside_ready";
    private static final int INVIS_TICKS = 220;

    // ---------- Тик ----------

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        ArmorSets.State st = ArmorSets.of(p);
        ArmorPair pair = st.pair();

        // Глубина: под водой невидим (держим эффект, снимаем, когда вынырнул или пару сняли)
        MobEffectInstance inv = p.getEffect(MobEffects.INVISIBILITY);
        boolean ours = inv != null && inv.isAmbient() && !inv.isVisible() && inv.getDuration() <= INVIS_TICKS;
        if (pair == ArmorPair.DEPTH && p.isUnderWater()) {
            if (p.tickCount % 5 == 0 && (inv == null || ours)) {
                p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, INVIS_TICKS, 0, true, false, true));
            }
        } else if (ours) {
            p.removeEffect(MobEffects.INVISIBILITY);
        }
        if (pair == null) return;
        float s = st.pairStrength();
        switch (pair) {
            case SEA_TEARS -> {
                // лечение в воде и под дождём; в воде броня чинится
                int heal = Math.max(20, Math.round(ArmorPair.seaTearsHeal(s) * 20));
                if (p.isInWaterOrRain() && p.tickCount % heal == 0 && p.getHealth() < p.getMaxHealth()) p.heal(2);
                int fix = Math.max(20, Math.round(ArmorPair.seaTearsRepair(s) * 20));
                if (p.isInWater() && p.tickCount % fix == 0) {
                    for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                        ItemStack armor = p.getItemBySlot(slot);
                        if (armor.isDamaged()) armor.setDamageValue(armor.getDamageValue() - 1);
                    }
                }
            }
            case ICY_SEA -> ArmorAbilities.freeze(p, 1, Math.round(ArmorPair.icySea(s) * 20));
            case MULLED -> {
                if (p.getTicksFrozen() > 0) p.setTicksFrozen(0);
            }
            case IMMUNITY -> {
                if (p.hasEffect(MobEffects.POISON)) p.removeEffect(MobEffects.POISON);
            }
            case PENUMBRA -> {
                if (p.tickCount % 20 == 0) glowAround(p, ArmorPair.penumbra(s), 30);
            }
            case DEEP_LANTERN -> {
                if (p.tickCount % 20 == 0 && p.isUnderWater()) glowAround(p, ArmorPair.deepLantern(s), 30);
            }
            case AURORA -> {
                long now = p.level().getGameTime();
                if (p.tickCount % 10 == 0 && now >= AURORA_READY.getOrDefault(p, 0L)
                        && p.level().getMaxLocalRawBrightness(p.blockPosition()) <= 7 && aurora(p, ArmorPair.auroraRadius(s))) {
                    AURORA_READY.put(p, now + Math.round(ArmorPair.auroraCooldown(s) * 20));
                }
            }
            default -> {}
        }
    }

    /** Студень + Плач Незера: сопротивление отбрасыванию (снимается вместе с парой). */
    private static final net.minecraft.resources.ResourceLocation SPRINGY_KB = ImmersiveSmithing.id("pair_springy_knockback");
    private static final Map<Player, Long> AURORA_READY = new WeakHashMap<>();

    @SubscribeEvent
    public static void onAttributeTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.tickCount % 10 != 0) return;
        var a = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
        if (a == null) return;
        float s = pair(p, ArmorPair.SPRINGY);
        double amount = s > 0 ? ArmorPair.springyKnockback(s) : 0;
        var old = a.getModifier(SPRINGY_KB);
        if (amount <= 0) {
            if (old != null) a.removeModifier(SPRINGY_KB);
        } else if (old == null || old.amount() != amount) {
            a.addOrUpdateTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(SPRINGY_KB, amount,
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        }
    }

    /** Подсветить мобов вокруг. */
    private static void glowAround(ServerPlayer p, float radius, int ticks) {
        for (Mob mob : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(radius))) {
            if (mob.distanceTo(p) <= radius) mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, ticks, 0, true, false));
        }
    }

    /** Северное сияние: вспышка — мобы рядом подсвечены и замедлены; false — некого, перезарядка не тратится. */
    private static boolean aurora(ServerPlayer p, float radius) {
        boolean any = false;
        for (Mob mob : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(radius))) {
            if (mob.distanceTo(p) > radius || !(mob instanceof net.minecraft.world.entity.monster.Enemy)) continue;
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 160, 0), p);
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1), p);
            any = true;
        }
        if (!any) return false;
        ServerLevel level = (ServerLevel) p.level();
        level.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 2.5, p.getZ(), Math.round(radius * 8), radius / 2, 0.4, radius / 2, 0.02);
        level.sendParticles(ParticleTypes.GLOW, p.getX(), p.getY() + 1, p.getZ(), 30, radius / 3, 0.6, radius / 3, 0.02);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, 1.4F);
        return true;
    }

    // ---------- Падение ----------

    /** Студень + Настой хоруса: падение с высоты — без урона, подбрасывает (присев — просто мягко). */
    @SubscribeEvent
    public static void onFall(net.neoforged.neoforge.event.entity.living.LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        float s = pair(p, ArmorPair.RUBBER_STEP);
        if (s <= 0 || event.getDistance() <= ArmorPair.RUBBER_MIN_FALL) return;
        event.setCanceled(true);
        if (p.isShiftKeyDown()) return;
        double h = event.getDistance() * ArmorPair.rubberBounce(s);
        double vy = Math.min(2.5, Math.sqrt(2 * 0.08 * h) * 1.1);
        p.setDeltaMovement(p.getDeltaMovement().x, vy, p.getDeltaMovement().z);
        p.hurtMarked = true;
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SLIME_JUMP, SoundSource.PLAYERS, 1, 1);
    }

    // ---------- Еда ----------

    @SubscribeEvent
    public static void onEat(net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var food = event.getItem().getFoodProperties(p);
        if (food == null) return;
        ArmorSets.State st = ArmorSets.of(p);
        ArmorPair pair = st.pair();
        float s = st.pairStrength();
        if (pair == ArmorPair.MORS) {
            var data = p.getFoodData();
            data.setSaturation(Math.min(data.getFoodLevel(), data.getSaturationLevel() + food.saturation() * ArmorPair.mors(s)));
        } else if (pair == ArmorPair.MULLED) {
            p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, Math.round(ArmorPair.mulled(s) * 20), 0));
        } else if (pair == ArmorPair.HONEY_HEAL) {
            p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, Math.round(ArmorPair.honeyHeal(s) * 20), 1));
        }
    }

    // ---------- Урон ----------

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        DamageSource source = event.getSource();
        if (victim.level().isClientSide) return;
        if (victim instanceof ServerPlayer p) {
            ArmorSets.State st = ArmorSets.of(p);
            ArmorPair pair = st.pair();
            float s = st.pairStrength();
            long now = p.level().getGameTime();
            if (pair == ArmorPair.OBSIDIAN && source.is(DamageTypeTags.IS_EXPLOSION)) {
                event.setAmount(event.getAmount() * (1 - ArmorPair.obsidian(s)));
            } else if (pair == ArmorPair.STEAM && now >= STEAM_READY.getOrDefault(p, 0L)) {
                STEAM_READY.put(p, now + Math.round(ArmorPair.steamCooldown(s) * 20));
                steam(p, ArmorPair.steamRadius(s), Math.round(ArmorPair.steamBlind(s) * 20));
            } else if (pair == ArmorPair.DEPTH && source.getEntity() instanceof LivingEntity attacker && attacker != p
                    && now >= DEPTH_READY.getOrDefault(p, 0L)) {
                DEPTH_READY.put(p, now + Math.round(ArmorPair.depthCooldown(s) * 20));
                int t = Math.round(ArmorPair.depthBlind(s) * 20);
                attacker.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, t, 0), p);
                if (attacker instanceof Mob mob && mob.getTarget() == p) mob.setTarget(null);
                ((ServerLevel) p.level()).sendParticles(ParticleTypes.SQUID_INK, p.getX(), p.getY() + 1, p.getZ(), 60, 0.6, 0.6, 0.6, 0.05);
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 1, 0.8F);
            }
            // Упругость: мягче падение
            if (pair == ArmorPair.SPRINGY && source.is(DamageTypeTags.IS_FALL)) {
                event.setAmount(event.getAmount() * (1 - ArmorPair.springyFall(s)));
            }
            // ближний бой по игроку: Отталкивание и Отравленная смазка
            if ((pair == ArmorPair.REPEL || pair == ArmorPair.TOXIC_OIL) && source.getEntity() instanceof LivingEntity attacker
                    && source.getDirectEntity() == attacker && attacker != p) {
                if (pair == ArmorPair.REPEL) {
                    attacker.knockback(ArmorPair.repel(s), p.getX() - attacker.getX(), p.getZ() - attacker.getZ());
                    attacker.hurtMarked = true;
                    p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SLIME_BLOCK_HIT, SoundSource.PLAYERS, 1, 0.9F);
                } else {
                    attacker.addEffect(new MobEffectInstance(MobEffects.POISON, Math.round(ArmorPair.toxicOil(s) * 20), 0), p);
                }
            }
        }
        if (source.getEntity() instanceof Player attacker && source.getDirectEntity() == attacker && victim != attacker) {
            ArmorSets.State st = ArmorSets.of(attacker);
            ArmorPair pair = st.pair();
            float s = st.pairStrength();
            // Горящее масло: по горящему — сильнее
            if (pair == ArmorPair.BURNING_OIL && victim.isOnFire()) {
                event.setAmount(event.getAmount() * (1 + ArmorPair.burningOil(s)));
            }
            // Тишь: удар в спину
            if (pair == ArmorPair.HUSH && behind(victim, attacker)) {
                event.setAmount(event.getAmount() * (1 + ArmorPair.hush(s)));
            }
            // Чёрная вдова: удар в спину отравляет
            if (pair == ArmorPair.WIDOW && behind(victim, attacker)) {
                victim.addEffect(new MobEffectInstance(MobEffects.POISON, Math.round(ArmorPair.widow(s) * 20), 0), attacker);
            }
        }
    }

    /** Бьющий — за спиной у цели (позади линии её плеч). */
    private static boolean behind(LivingEntity victim, LivingEntity attacker) {
        Vec3 facing = Vec3.directionFromRotation(0, victim.yBodyRot);
        Vec3 to = attacker.position().subtract(victim.position()).multiply(1, 0, 1);
        return to.lengthSqr() > 1e-4 && facing.dot(to.normalize()) < -0.2;
    }

    /** Пар: облако вокруг, мобы в нём слепнут и теряют цель. */
    private static void steam(ServerPlayer p, float radius, int ticks) {
        ServerLevel level = (ServerLevel) p.level();
        for (Mob mob : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(radius))) {
            if (mob.distanceTo(p) > radius) continue;
            mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0), p);
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 0), p);
            if (mob.getTarget() == p) mob.setTarget(null);
        }
        level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 1, p.getZ(), Math.round(radius * 25), radius / 2, 0.6, radius / 2, 0.02);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1, 0.7F);
    }

    // ---------- Эффекты ----------

    private static boolean reapplying;

    /** Эмульсия: вредные эффекты на игроке короче. */
    @SubscribeEvent
    public static void onEffect(MobEffectEvent.Applicable event) {
        if (reapplying || !(event.getEntity() instanceof Player p) || p.level().isClientSide) return;
        MobEffectInstance e = event.getEffectInstance();
        if (e == null || e.isInfiniteDuration() || e.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) return;
        ArmorSets.State st = ArmorSets.of(p);
        ArmorPair pair = st.pair();
        float s = st.pairStrength();
        float cut;
        if (pair == ArmorPair.IMMUNITY && e.getEffect() == MobEffects.POISON) {
            // Иммунитет: яд не действует
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            return;
        } else if (pair == ArmorPair.IMMUNITY && e.getEffect() == MobEffects.WITHER) {
            cut = ArmorPair.immunityWither(s);
        } else if (pair == ArmorPair.EMULSION) {
            cut = ArmorPair.emulsion(s);
        } else {
            return;
        }
        if (e.getDuration() < 20) return;
        event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        reapplying = true;
        try {
            p.addEffect(new MobEffectInstance(e.getEffect(), Math.max(1, Math.round(e.getDuration() * (1 - cut))),
                    e.getAmplifier(), e.isAmbient(), e.isVisible(), e.showIcon()), event.getEffectSource());
        } finally {
            reapplying = false;
        }
    }

    // ---------- Телепорты ----------

    @SubscribeEvent
    public static void onPearl(EntityTeleportEvent.EnderPearl event) {
        // Резиновый шаг: жемчуг не ранит
        if (pair(event.getPlayer(), ArmorPair.RUBBER_STEP) > 0) event.setAttackDamage(0);
        afterTeleport(event.getPlayer(), new Vec3(event.getTargetX(), event.getTargetY(), event.getTargetZ()));
    }

    @SubscribeEvent
    public static void onChorus(EntityTeleportEvent.ChorusFruit event) {
        if (event.getEntityLiving() instanceof Player p) afterTeleport(p, new Vec3(event.getTargetX(), event.getTargetY(), event.getTargetZ()));
    }

    private static void afterTeleport(Player p, Vec3 to) {
        if (p.level().isClientSide) return;
        ArmorSets.State st = ArmorSets.of(p);
        float s = st.pairStrength();
        if (st.pair() == ArmorPair.SHADOW_STEP) {
            p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, Math.round(ArmorPair.shadowStep(s) * 20), 0, false, false, true));
        } else if (st.pair() == ArmorPair.NORTH_WIND) {
            float r = ArmorPair.northWindRadius(s);
            int t = Math.round(ArmorPair.northWind(s) * 20);
            ServerLevel level = (ServerLevel) p.level();
            for (Mob mob : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(to, to).inflate(r))) {
                if (mob.position().distanceTo(to) > r) continue;
                mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, t, 3), p);
                mob.setTicksFrozen(Math.max(mob.getTicksFrozen(), mob.getTicksRequiredToFreeze() + t));
            }
            level.sendParticles(ParticleTypes.SNOWFLAKE, to.x, to.y + 1, to.z, Math.round(r * 20), r / 2, 0.5, r / 2, 0.05);
            level.playSound(null, to.x, to.y, to.z, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 1, 0.8F);
        }
    }

    // ---------- Смерть и тотем ----------

    /** Феникс: сработал тотем бессмертия — огненный взрыв вокруг. */
    @SubscribeEvent
    public static void onTotem(LivingUseTotemEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        float s = pair(p, ArmorPair.PHOENIX);
        if (s <= 0) return;
        float r = ArmorPair.phoenixRadius(s), dmg = ArmorPair.phoenixDamage(s);
        ServerLevel level = p.serverLevel();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r))) {
            if (e == p || e.distanceTo(p) > r) continue;
            e.hurt(level.damageSources().explosion(p, p), dmg);
            e.igniteForSeconds(5);
        }
        level.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 1, p.getZ(), Math.round(r * 30), r / 2, 0.5, r / 2, 0.15);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, p.getX(), p.getY() + 1, p.getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1, 1.2F);
    }

    /** Изнанка: смертельный удар — телепорт в сторону вместо смерти (с долгой перезарядкой). */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.isCanceled()) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        float s = pair(p, ArmorPair.UNDERSIDE);
        if (s <= 0) return;
        long now = p.level().getGameTime();
        if (now < p.getPersistentData().getLong(UNDERSIDE_READY)) return;
        float range = ArmorPair.undersideRange(s);
        Vec3 from = p.position();
        boolean moved = false;
        for (int i = 0; i < 24 && !moved; i++) {
            double x = p.getX() + (p.getRandom().nextDouble() - 0.5) * 2 * range;
            double y = p.getY() + (p.getRandom().nextInt(9) - 4);
            double z = p.getZ() + (p.getRandom().nextDouble() - 0.5) * 2 * range;
            if (Vec3.atLowerCornerOf(net.minecraft.core.BlockPos.containing(x, y, z)).distanceTo(from) < range / 3) continue;
            moved = p.randomTeleport(x, y, z, true);
        }
        if (!moved) return;
        event.setCanceled(true);
        p.setHealth(4);
        p.clearFire();
        p.resetFallDistance();
        p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1));
        p.getPersistentData().putLong(UNDERSIDE_READY, now + Math.round(ArmorPair.undersideCooldown(s) * 60 * 20));
        ServerLevel level = p.serverLevel();
        level.sendParticles(ParticleTypes.PORTAL, from.x, from.y + 1, from.z, 60, 0.4, 0.8, 0.4, 0.5);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1, 0.6F);
        level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1, 0.8F);
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.immersivesmithing.pair.underside_saved"), true);
    }

    @SubscribeEvent
    public static void onClone(net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone event) {
        var from = event.getOriginal().getPersistentData();
        if (from.contains(UNDERSIDE_READY)) event.getEntity().getPersistentData().putLong(UNDERSIDE_READY, from.getLong(UNDERSIDE_READY));
    }
}
