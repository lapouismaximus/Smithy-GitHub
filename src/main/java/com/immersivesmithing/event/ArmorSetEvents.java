package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.ArmorSets;
import com.immersivesmithing.smithing.SetBonus;
import com.immersivesmithing.smithing.Tempering.Medium;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Пассивные бонусы наборов закалённой брони за 2 и 3 детали одной жидкости (числа — {@link SetBonus}, сила —
 * {@link ArmorSets}). Способности за 4 детали и свойства пар — отдельно.
 */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class ArmorSetEvents {
    private ArmorSetEvents() {}

    private static float s2(LivingEntity e, Medium m) {
        return ArmorSets.strength(e, m, ArmorSets.FIRST);
    }

    private static float s3(LivingEntity e, Medium m) {
        return ArmorSets.strength(e, m, ArmorSets.SECOND);
    }

    // ---------- Каждый тик игрока ----------

    private static final ResourceLocation ICE_SPEED = ImmersiveSmithing.id("set_frost_ice_speed");
    private static final ResourceLocation PAD_SPEED = ImmersiveSmithing.id("padding_resonance_speed");
    private static final ResourceLocation PAD_ARMOR = ImmersiveSmithing.id("padding_resonance_armor");
    private static final ResourceLocation PAD_TOUGH = ImmersiveSmithing.id("padding_resonance_toughness");
    private static final ResourceLocation PAD_KB = ImmersiveSmithing.id("padding_resonance_knockback");
    private static final ResourceLocation OILED = ImmersiveSmithing.id("set_oil_speed");
    private static final ResourceLocation OILED_WEIGHT = ImmersiveSmithing.id("set_oil_weight");

    /** Привычка к тяжёлой броне (0..1) в постоянных данных игрока. */
    public static final String HABIT = ImmersiveSmithing.MODID + ".armor_habit";
    private static final ResourceLocation HABIT_ID = ImmersiveSmithing.id("armor_habit");
    /** Полная привычка — за 2 часа в замедляющей броне; уходит целиком за 4 часа без неё. */
    private static final float HABIT_GAIN_TICKS = 2 * 60 * 60 * 20, HABIT_LOSS_TICKS = 4 * 60 * 60 * 20;
    /** Полная привычка снимает половину замедления. */
    public static final float HABIT_MAX = 0.5F;
    /** Последнее отправленное клиенту значение привычки. */
    private static final Map<Player, Float> HABIT_SENT = new WeakHashMap<>();

    /** Привычка переживает смерть. */
    @SubscribeEvent
    public static void onClone(net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone event) {
        var from = event.getOriginal().getPersistentData();
        if (from.contains(HABIT)) event.getEntity().getPersistentData().putFloat(HABIT, from.getFloat(HABIT));
        HABIT_SENT.remove(event.getEntity());
    }
    private static final ResourceLocation SWIM =ImmersiveSmithing.id("set_brine_swim");
    private static final ResourceLocation OXYGEN = ImmersiveSmithing.id("set_brine_oxygen");
    private static final ResourceLocation HEALTH = ImmersiveSmithing.id("set_ghast_health");

    /** Студёная вода (2): прежний уровень истощения — прибавку с прошлого тика уменьшаем. */
    private static final Map<Player, Float> LAST_EXHAUSTION = new WeakHashMap<>();
    /** Длительность ночного зрения от Туши: обновляется каждые 5 тиков. */
    private static final int NIGHT_VISION_TICKS = 220;

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) return;

        // Студёная вода (2) «Свежесть»: голод расходуется медленнее
        float water2 = s2(player, Medium.WATER);
        var food = player.getFoodData();
        float exh = food.getExhaustionLevel();
        Float last = LAST_EXHAUSTION.get(player);
        if (water2 > 0 && last != null && exh > last) {
            exh = last + (exh - last) * (1 - SetBonus.hunger(water2));
            food.setExhaustion(exh);
        }
        LAST_EXHAUSTION.put(player, exh);

        // Студёная вода (3) «Холодная кожа»: горение гаснет быстрее
        float water3 = s3(player, Medium.WATER);
        if (water3 > 0 && !player.isInLava()) {
            int limit = Math.round(SetBonus.fireOut(water3) * 20);
            if (player.getRemainingFireTicks() > limit) player.setRemainingFireTicks(limit);
        }

        // Плач Незера (2) «Слёзы гаста»: при здоровье ниже 30 % — 1 ❤ раз в несколько секунд
        float ghast2 = s2(player, Medium.GHAST_TEAR);
        if (ghast2 > 0 && player.isAlive()) {
            int period = Math.max(20, Math.round(SetBonus.tearsPeriod(ghast2) * 20));
            if (player.tickCount % period == 0 && player.getHealth() < player.getMaxHealth() * SetBonus.TEARS_BELOW) {
                player.heal(2);
            }
        }

        if (player.tickCount % 5 != 0) return;
        // Тушь (2): ночное зрение, пока надет набор (больше 10 с — чтобы экран не мигал)
        MobEffectInstance nv = player.getEffect(MobEffects.NIGHT_VISION);
        boolean ours = nv != null && nv.isAmbient() && !nv.isVisible() && nv.getDuration() <= NIGHT_VISION_TICKS;
        // ...и пара «Фонарь глубин» (Опалесцирующая тушь + Морская ропа) — под водой
        if (s2(player, Medium.INK) > 0
                || (player.isUnderWater() && ArmorSets.of(player).pair() == com.immersivesmithing.smithing.ArmorPair.DEEP_LANTERN)) {
            if (nv == null || ours) player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, NIGHT_VISION_TICKS, 0, true, false, true));
        } else if (ours) {
            player.removeEffect(MobEffects.NIGHT_VISION);
        }
        // постоянные прибавки — через атрибуты (снимаются, когда набор сняли)
        float frost2 = s2(player, Medium.FROST);
        attr(player, Attributes.MOVEMENT_SPEED, ICE_SPEED, frost2 > 0 && onIceOrSnow(player) ? SetBonus.iceSpeed(frost2) : 0,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        // Иней (2): не мёрзнет (ходить по рыхлому снегу — SmithedArmorItem.canWalkOnPowderedSnow)
        if (frost2 > 0 && player.getTicksFrozen() > 0) player.setTicksFrozen(0);

        // резонанс подкладки с закалкой: бонус подкладки на такой детали — вдвое (вторая половина — здесь)
        int rabbitR = com.immersivesmithing.smithing.Padding.RABBIT.resonantWorn(player);
        int ironR = com.immersivesmithing.smithing.Padding.IRON_CHAINMAIL.resonantWorn(player);
        int mithR = com.immersivesmithing.smithing.Padding.MITHRIL_CHAINMAIL.resonantWorn(player);
        int adamR = com.immersivesmithing.smithing.Padding.ADAMANTIUM_CHAINMAIL.resonantWorn(player);
        attr(player, Attributes.MOVEMENT_SPEED, PAD_SPEED, rabbitR * com.immersivesmithing.smithing.Padding.RABBIT_SPEED,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        attr(player, Attributes.ARMOR, PAD_ARMOR, ironR + mithR + adamR, AttributeModifier.Operation.ADD_VALUE);
        attr(player, Attributes.ARMOR_TOUGHNESS, PAD_TOUGH, adamR, AttributeModifier.Operation.ADD_VALUE);
        attr(player, Attributes.KNOCKBACK_RESISTANCE, PAD_KB, adamR * com.immersivesmithing.smithing.Padding.ADAMANTIUM_KNOCKBACK,
                AttributeModifier.Operation.ADD_VALUE);

        // Тёмное масло (2) «Смазка»: смазанные сочленения — быстрее ходишь
        // сначала полностью снимает замедление от брони, что останется от силы — прибавка к скорости
        float oil2 = s2(player, Medium.OIL);
        double keep = 1, weight = 0;
        for (net.minecraft.world.item.ItemStack s : player.getArmorSlots()) {
            if (s.getItem() instanceof com.immersivesmithing.item.SmithedArmorItem armor) {
                keep *= 1 - armor.speedPenalty();
                weight += armor.speedPenalty();
            }
        }
        attr(player, Attributes.MOVEMENT_SPEED, OILED_WEIGHT, oil2 > 0 && keep < 1 ? 1 / keep - 1 : 0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        attr(player, Attributes.MOVEMENT_SPEED, OILED, oil2 > 0 ? Math.max(0, SetBonus.oiled(oil2) - weight) : 0,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE);

        // Привычка: пока носишь замедляющую броню, к ней привыкаешь (замедление до вдвое меньше);
        // без неё привычка постепенно уходит. Со «Смазкой» замедления и так нет — привычка только копится.
        var data = player.getPersistentData();
        float habit = data.getFloat(HABIT);
        boolean slowed = keep < 1;
        habit = slowed ? Math.min(1, habit + 5.0F / HABIT_GAIN_TICKS) : Math.max(0, habit - 5.0F / HABIT_LOSS_TICKS);
        data.putFloat(HABIT, habit);
        double habitComp = 0;
        if (slowed && oil2 <= 0 && habit > 0) {
            double eased = 1 - (1 - keep) * (1 - HABIT_MAX * habit);
            habitComp = eased / keep - 1;
        }
        attr(player, Attributes.MOVEMENT_SPEED, HABIT_ID, habitComp, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
            Float sent = HABIT_SENT.get(player);
            if (sent == null || Math.abs(sent - habit) >= 0.01F || (habit == 0) != (sent == 0)) {
                HABIT_SENT.put(player, habit);
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp, new com.immersivesmithing.network.ModNetwork.Habit(habit));
            }
        }

        float brine2 = s2(player, Medium.SEA_BRINE);
        attr(player, net.neoforged.neoforge.common.NeoForgeMod.SWIM_SPEED, SWIM, brine2 > 0 ? SetBonus.swim(brine2) : 0,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        // Морская ропа (3) «Жабры»: бонус кислорода b — воздух тратится в (1 + b) раз медленнее
        float brine3 = s3(player, Medium.SEA_BRINE);
        attr(player, Attributes.OXYGEN_BONUS, OXYGEN, brine3 > 0 ? SetBonus.gills(brine3) : 0, AttributeModifier.Operation.ADD_VALUE);

        float ghast3 = s3(player, Medium.GHAST_TEAR);
        attr(player, Attributes.MAX_HEALTH, HEALTH, ghast3 > 0 ? SetBonus.fortitude(ghast3) * 2 : 0, AttributeModifier.Operation.ADD_VALUE);
        if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
    }

    private static boolean onIceOrSnow(Player player) {
        BlockState under = player.getBlockStateOn();
        BlockState at = player.level().getBlockState(player.blockPosition());
        return under.is(BlockTags.ICE) || under.is(Blocks.SNOW_BLOCK) || under.is(Blocks.POWDER_SNOW) || under.is(Blocks.SNOW)
                || at.is(Blocks.SNOW) || at.is(Blocks.POWDER_SNOW);
    }

    private static void attr(Player player, Holder<Attribute> attribute, ResourceLocation id, double amount,
                             AttributeModifier.Operation op) {
        AttributeInstance a = player.getAttribute(attribute);
        if (a == null) return;
        if (amount <= 0) {
            if (a.getModifier(id) != null) a.removeModifier(id);
            return;
        }
        AttributeModifier old = a.getModifier(id);
        if (old != null && old.amount() == amount) return;
        a.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
    }

    /** Темно: мало света вокруг. */
    private static boolean dark(Player player) {
        return player.level().getMaxLocalRawBrightness(player.blockPosition()) <= 7;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ArmorSets.invalidate(event.getEntity());
        LAST_EXHAUSTION.remove(event.getEntity());
        HABIT_SENT.remove(event.getEntity());
    }

    /** Броня сменилась — набор пересчитается при следующем запросе. */
    @SubscribeEvent
    public static void onEquipment(net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent event) {
        if (event.getSlot().isArmor()) ArmorSets.invalidate(event.getEntity());
    }

    /** Отладка: {@code /immersivesmithing sets} — что даёт надетая броня. */
    @SubscribeEvent
    public static void onCommands(net.neoforged.neoforge.event.RegisterCommandsEvent event) {
        event.getDispatcher().register(net.minecraft.commands.Commands.literal(ImmersiveSmithing.MODID)
                .then(net.minecraft.commands.Commands.literal("sets").executes(ctx -> {
                    Player player = ctx.getSource().getPlayerOrException();
                    ArmorSets.invalidate(player);
                    ArmorSets.State s = ArmorSets.of(player);
                    var src = ctx.getSource();
                    if (s.sets().isEmpty()) {
                        src.sendSuccess(() -> net.minecraft.network.chat.Component.translatable("command.immersivesmithing.sets.none"), false);
                        return 0;
                    }
                    s.sets().forEach((m, e) -> src.sendSuccess(() -> net.minecraft.network.chat.Component.translatable(
                            "command.immersivesmithing.sets.entry", net.minecraft.network.chat.Component.translatable(m.translationKey()),
                            e.pieces(), String.format(java.util.Locale.ROOT, "%.2f", e.strength())), false));
                    if (s.hasPair()) src.sendSuccess(() -> net.minecraft.network.chat.Component.translatable("command.immersivesmithing.sets.pair",
                            net.minecraft.network.chat.Component.translatable(s.pairA().translationKey()),
                            net.minecraft.network.chat.Component.translatable(s.pairB().translationKey())), false);
                    if (s.ability() != null) src.sendSuccess(() -> net.minecraft.network.chat.Component.translatable("command.immersivesmithing.sets.ability",
                            net.minecraft.network.chat.Component.translatable(s.ability().translationKey())), false);
                    return s.sets().size();
                })));
    }

    // ---------- Урон ----------

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        DamageSource source = event.getSource();
        if (victim.level().isClientSide) return;
        if (victim instanceof Player player) {
            // Настой хоруса (3) «Шаг за спину»: после удара или выстрела — за спину нападавшему (с перезарядкой)
            float chorus3 = s3(player, Medium.CHORUS);
            if (chorus3 > 0 && source.getEntity() instanceof LivingEntity attacker && attacker != player && attacker.isAlive()) {
                long now = player.level().getGameTime();
                Long ready = STEP_READY.get(player);
                if ((ready == null || now >= ready) && stepBehind(player, attacker)) {
                    STEP_READY.put(player, now + Math.round(SetBonus.stepBehind(chorus3) * 20));
                }
            }
            // Огненный отвар (2) «Огнеупорность»: меньше урона от огня и лавы
            float magma2 = s2(player, Medium.MAGMA);
            if (magma2 > 0 && source.is(DamageTypeTags.IS_FIRE)) {
                event.setAmount(event.getAmount() * (1 - SetBonus.fireResist(magma2)));
            }
            // ближний бой по игроку
            if (source.getEntity() instanceof LivingEntity attacker && source.getDirectEntity() == attacker && attacker != player) {
                // Тёмное масло (3) «Скользкий»: удар соскальзывает по смазанной броне
                float oil3 = s3(player, Medium.OIL);
                if (oil3 > 0 && player.getRandom().nextFloat() < SetBonus.glance(oil3)) {
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.HONEY_BLOCK_SLIDE,
                            SoundSource.PLAYERS, 1.0F, 1.4F);
                    event.setCanceled(true);
                    return;
                }
                // Огненный отвар (3) «Пылающая броня»: бьющий загорается
                float magma3 = s3(player, Medium.MAGMA);
                if (magma3 > 0) attacker.igniteForSeconds(SetBonus.burnAttacker(magma3));
                // Иней (3) «Изморозь»: бьющий замедляется
                float frost3 = s3(player, Medium.FROST);
                if (frost3 > 0) {
                    attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                            Math.round(SetBonus.chillAttacker(frost3) * 20), 1), player);
                }
            }
        }
        // Тушь (3) «Удар из тени»: больше урона по мобу, который на тебя не нацелен
        if (source.getEntity() instanceof Player attacker && source.getDirectEntity() == attacker
                && victim instanceof Mob mob && mob.getTarget() != attacker) {
            float ink3 = s3(attacker, Medium.INK);
            if (ink3 > 0) event.setAmount(event.getAmount() * (1 + SetBonus.shadowStrike(ink3)));
        }
    }

    /** Настой хоруса (3): когда снова можно шагнуть за спину, игровое время. */
    private static final Map<Player, Long> STEP_READY = new WeakHashMap<>();

    /**
     * Перенести игрока за спину нападавшему (на 1,5 блока позади, лицом к его спине). Если там тесно или нет опоры —
     * не переносит.
     */
    private static boolean stepBehind(Player player, LivingEntity attacker) {
        if (attacker.level() != player.level() || attacker.distanceTo(player) > SetBonus.STEP_BEHIND_RANGE) return false;
        float yaw = attacker.getYRot();
        Vec3 back = Vec3.directionFromRotation(0, yaw).scale(-(attacker.getBbWidth() / 2 + 1.0));
        Vec3 to = attacker.position().add(back.x, 0, back.z);
        net.minecraft.world.phys.AABB box = player.getDimensions(player.getPose()).makeBoundingBox(to);
        if (!player.level().noCollision(player, box)) return false;
        net.minecraft.core.BlockPos below = net.minecraft.core.BlockPos.containing(to.x, to.y - 0.1, to.z);
        if (player.level().getBlockState(below).getCollisionShape(player.level(), below).isEmpty()) return false;
        Vec3 from = player.position();
        if (player.isPassenger()) player.stopRiding();
        player.teleportTo((net.minecraft.server.level.ServerLevel) player.level(), to.x, to.y, to.z,
                java.util.Set.of(), yaw, 0);
        player.resetFallDistance();
        player.level().gameEvent(GameEvent.TELEPORT, from, GameEvent.Context.of(player));
        player.level().playSound(null, from.x, from.y, from.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1, 1);
        player.level().playSound(null, to.x, to.y, to.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1, 1.3F);
        ((net.minecraft.server.level.ServerLevel) player.level()).sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL,
                to.x, to.y + 1, to.z, 24, 0.3, 0.6, 0.3, 0.4);
        return true;
    }

    // ---------- Заметность ----------

    @SubscribeEvent
    public static void onVisibility(LivingEvent.LivingVisibilityEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        // Тушь (2) «Сумрак»: в темноте — ещё меньше
        float ink2 = s2(player, Medium.INK);
        if (ink2 > 0 && dark(player)) event.modifyVisibility(1 - SetBonus.dusk(ink2));
    }

    // ---------- Скалк ----------

    /** Тушь (3): скалк не слышит игрока совсем — ни одна его вибрация не доходит. Ткань — часть шагов. */
    @SubscribeEvent
    public static void onGameEvent(VanillaGameEvent event) {
        if (!(event.getCause() instanceof Player player) || player.level().isClientSide) return;
        var e = event.getVanillaEvent();
        if (e.is(net.minecraft.tags.GameEventTags.VIBRATIONS) && s3(player, Medium.INK) > 0) {
            event.setCanceled(true);
            return;
        }
        // тканевая подкладка: часть шагов скалк не слышит (резонирующая деталь — вдвое)
        if (e.is(GameEvent.STEP.key()) || e.is(GameEvent.SWIM.key()) || e.is(GameEvent.SPLASH.key()) || e.is(GameEvent.HIT_GROUND.key())) {
            int cloth = com.immersivesmithing.smithing.Padding.CLOTH.weight(player);
            if (cloth > 0 && player.getRandom().nextFloat() < cloth * com.immersivesmithing.smithing.Padding.CLOTH_QUIET) {
                event.setCanceled(true);
            }
        }
    }

    // ---------- Энд ----------

    /** Настой хоруса (2): эндермен не злится, когда на него смотрят. */
    @SubscribeEvent
    public static void onEndermanAnger(net.neoforged.neoforge.event.entity.living.EnderManAngerEvent event) {
        if (s2(event.getPlayer(), Medium.CHORUS) > 0) event.setCanceled(true);
    }

    /** Настой хоруса (2): эндер-жемчуг не ранит. */
    @SubscribeEvent
    public static void onPearl(net.neoforged.neoforge.event.entity.EntityTeleportEvent.EnderPearl event) {
        if (s2(event.getPlayer(), Medium.CHORUS) > 0) event.setAttackDamage(0);
    }

    // ---------- Еда ----------

    @SubscribeEvent
    public static void onEat(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) return;
        // Настой хоруса (2) «Привычка к Энду»: перезарядка плода короче (обычно 1 с)
        float chorus2 = s2(player, Medium.CHORUS);
        if (chorus2 > 0 && event.getItem().is(Items.CHORUS_FRUIT)) {
            player.getCooldowns().addCooldown(Items.CHORUS_FRUIT, Math.max(1, Math.round(20 * (1 - SetBonus.chorusCooldown(chorus2)))));
        }
    }
}
