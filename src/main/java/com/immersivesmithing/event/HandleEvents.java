package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.Handles;
import com.immersivesmithing.smithing.ToolQuench;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Бонусы материалов рукояти, которые не выразить атрибутами (см. {@link Handles}). */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class HandleEvents {
    private HandleEvents() {}

    /** Скорость атаки от среды (ифрит — Незер и горение, призмарин — под водой): временный модификатор игрока. */
    private static final ResourceLocation ENV_SPEED = ImmersiveSmithing.id("handle_env_attack_speed");

    /** Ифритовый стержень: в Незере копает быстрее. */
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        ItemStack tool = event.getEntity().getMainHandItem();
        if (Handles.has(tool, Handles.Rod.BLAZE) && ToolQuench.isDigger(tool) && event.getEntity().level().dimension() == Level.NETHER) {
            event.setNewSpeed(event.getNewSpeed() * (1 + Handles.NETHER_SPEED));
        }
        // ламинариевая обмотка на держаке: мокрый хват не скользит
        if (Handles.has(tool, Handles.Wrap.KELP) && !Handles.gripped(tool) && event.getEntity().isInWaterRainOrBubble()) {
            event.setNewSpeed(event.getNewSpeed() * (1 + Handles.TOOL_KELP_SPEED));
        }
    }

    /** Обмотка из кроличьей шкуры: критический удар сильнее. */
    @SubscribeEvent
    public static void onCrit(CriticalHitEvent event) {
        ItemStack w = event.getEntity().getMainHandItem();
        // резонанс туши с кроличьей обмоткой: удар крадучись или в спину — всегда критический, без прыжка
        if (!event.isCriticalHit() && ToolQuench.isWeapon(w) && ToolQuench.inkResonance(w)
                && event.getTarget() instanceof LivingEntity target) {
            Player p = event.getEntity();
            Vec3 toAttacker = p.position().subtract(target.position()).normalize();
            if (p.isCrouching() || target.getLookAngle().dot(toAttacker) < 0) event.setCriticalHit(true);
        }
        if (event.isCriticalHit() && Handles.has(w, Handles.Wrap.RABBIT) && Handles.gripped(w)) {
            event.setDamageMultiplier(event.getDamageMultiplier() * (1 + Handles.RABBIT_CRIT));
        }
    }

    /** Ламинариевая обмотка: под водой и под дождём удар сильнее. */
    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)
                || event.getSource().getDirectEntity() != attacker) return;
        ItemStack w = attacker.getMainHandItem();
        if (Handles.has(w, Handles.Wrap.KELP) && Handles.gripped(w) && attacker.isInWaterRainOrBubble()) {
            event.setAmount(event.getAmount() * (1 + Handles.KELP_DAMAGE));
        }
    }

    /** Вихревой стержень: удар подкидывает стоящую цель примерно на 2 блока — с порывом, как от вихревого заряда. */
    @SubscribeEvent
    public static void onHit(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)
                || event.getSource().getDirectEntity() != attacker || event.getNewDamage() <= 0) return;
        ItemStack w = attacker.getMainHandItem();
        LivingEntity target = event.getEntity();
        if (!Handles.has(w, Handles.Rod.BREEZE) || !ToolQuench.isWeapon(w) || !target.isAlive()
                || !(target.level() instanceof ServerLevel level)) return;
        // только с земли: в воздухе не жонглировать
        if (!target.onGround()) return;
        double resist = target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        double up = Handles.BREEZE_LAUNCH * (1 - Math.min(1, resist));
        if (up <= 0.05) return;
        Vec3 v = target.getDeltaMovement();
        target.setDeltaMovement(v.x, Math.max(v.y, up), v.z);
        target.hurtMarked = true;
        level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, target.getX(), target.getY(), target.getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.WIND_CHARGE_BURST.value(),
                SoundSource.PLAYERS, 0.8F, 1.0F + level.random.nextFloat() * 0.2F);
    }

    /** Ифрит (в Незере или горишь) и призмарин (под водой): оружию быстрее атака. */
    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        Player p = event.getEntity();
        AttributeInstance attr = p.getAttribute(Attributes.ATTACK_SPEED);
        if (attr == null) return;
        ItemStack w = p.getMainHandItem();
        double bonus = 0;
        if (ToolQuench.isWeapon(w)) {
            if (Handles.has(w, Handles.Rod.BLAZE) && (p.level().dimension() == Level.NETHER || p.isOnFire())) bonus += Handles.BLAZE_ATTACK_SPEED;
            if (Handles.has(w, Handles.Rod.PRISMARINE) && p.isEyeInFluid(FluidTags.WATER)) bonus += Handles.PRISMARINE_ATTACK_SPEED;
        }
        AttributeModifier cur = attr.getModifier(ENV_SPEED);
        if (cur != null && cur.amount() == bonus) return;
        if (cur != null) attr.removeModifier(ENV_SPEED);
        if (bonus > 0) attr.addTransientModifier(new AttributeModifier(ENV_SPEED, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
}
