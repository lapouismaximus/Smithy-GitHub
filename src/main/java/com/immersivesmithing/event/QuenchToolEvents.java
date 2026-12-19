package com.immersivesmithing.event;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.Handles;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolQuench;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;

/** Эффекты закалки рабочей части у инструментов и оружия ({@link ToolQuench}). */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class QuenchToolEvents {
    private QuenchToolEvents() {}

    /** Оружие атакующего, если он бьёт сам (не снарядом) и оно закалено. */
    @Nullable
    private static ItemStack weapon(net.minecraft.world.damagesource.DamageSource source) {
        if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) return null;
        ItemStack w = attacker.getMainHandItem();
        return ToolQuench.isWeapon(w) && !ToolQuench.media(w).isEmpty() ? w : null;
    }

    // ---------- Оружие ----------
    // Каждая жидкость инструмента — со своей силой: рабочая часть по ступени закалки, гарда / навершие / клин по ¼.

    @SubscribeEvent
    public static void onIncoming(LivingIncomingDamageEvent event) {
        ItemStack w = weapon(event.getSource());
        if (w == null) return;
        LivingEntity target = event.getEntity();
        LivingEntity attacker = (LivingEntity) event.getSource().getEntity();
        for (var e : ToolQuench.media(w).entrySet()) {
        float s = e.getValue();
        switch (e.getKey()) {
            case SEA_BRINE -> {
                // под водой: бьющий или цель с головой в воде
                if (attacker.isEyeInFluid(FluidTags.WATER) || target.isEyeInFluid(FluidTags.WATER)) {
                    float r = ToolQuench.brineResonance(w) ? ToolQuench.BRINE_RESONANCE : 1;
                    event.setAmount(event.getAmount() + ToolQuench.BRINE_DAMAGE * s * r);
                }
            }
            case INK -> {
                // крадучись или в спину
                Vec3 toAttacker = attacker.position().subtract(target.position()).normalize();
                if (attacker.isCrouching() || target.getLookAngle().dot(toAttacker) < 0) {
                    event.setAmount(event.getAmount() * (1 + ToolQuench.INK_DAMAGE * s));
                }
            }
            case SPIDER_VENOM -> {
                if (target.getType().is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)) {
                    event.setAmount(event.getAmount() + ToolQuench.VENOM_DAMAGE * s);
                }
            }
            case CHORUS -> {
                float pierce = ToolQuench.pierce(w);
                event.addReductionModifier(DamageContainer.Reduction.ARMOR, (c, reduction) -> reduction * (1 - pierce));
            }
            default -> {}
        }
        }
    }

    @SubscribeEvent
    public static void onHit(LivingDamageEvent.Post event) {
        ItemStack w = weapon(event.getSource());
        if (w == null || event.getNewDamage() <= 0 || event.getEntity().level().isClientSide) return;
        LivingEntity target = event.getEntity();
        for (var e : ToolQuench.media(w).entrySet()) {
        float s = e.getValue();
        switch (e.getKey()) {
            case FROST -> target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    Math.round(ToolQuench.FROST_SLOW_TICKS * s), 0));
            case MAGMA -> target.igniteForTicks(Math.round(ToolQuench.MAGMA_FIRE_TICKS * s
                    * (ToolQuench.magmaResonance(w) ? 2 : 1)));
            case GLOW_INK -> target.addEffect(new MobEffectInstance(MobEffects.GLOWING, Math.round(ToolQuench.GLOW_TICKS * s
                    * (ToolQuench.glowResonance(w) ? ToolQuench.GLOW_RESONANCE : 1)), 0));
            case SPIDER_VENOM -> target.addEffect(new MobEffectInstance(MobEffects.POISON, Math.round(ToolQuench.VENOM_TICKS * s
                    * (ToolQuench.venomResonance(w) ? ToolQuench.VENOM_RESONANCE : 1)), 0));
            // медовуха: вампиризм — часть нанесённого урона возвращается здоровьем
            case MEAD -> {
                LivingEntity attacker = (LivingEntity) event.getSource().getEntity();
                if (attacker != null && attacker.isAlive()) attacker.heal(ToolQuench.meadSteal(w, s, event.getNewDamage()));
            }
            default -> {}
        }
        }
    }

    // ---------- Инструмент ----------

    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        ItemStack tool = player.getMainHandItem();
        var media = ToolQuench.media(tool);
        if (media.isEmpty() || ToolQuench.isHoe(tool)) return;   // у мотыги свои, фермерские (HoeQuenchEvents)
        BlockState state = event.getState();
        float speed = event.getNewSpeed();
        for (var e : media.entrySet()) {
        float s = e.getValue();
        switch (e.getKey()) {
            case SEA_BRINE -> {
                if (player.isEyeInFluid(FluidTags.WATER)) {
                    float r = ToolQuench.brineResonance(tool) ? ToolQuench.BRINE_RESONANCE : 1;
                    speed *= 1 + ToolQuench.BRINE_MINING * s * r;
                }
            }
            case INK -> {
                // резонанс с кроличьей обмоткой: в темноте ещё в 1,5 раза быстрее
                if (player.level().getMaxLocalRawBrightness(player.blockPosition()) < 7)
                    speed *= 1 + ToolQuench.INK_MINING * s * (ToolQuench.inkResonance(tool) ? ToolQuench.INK_RESONANCE : 1);
            }
            case SPIDER_VENOM -> {
                // «Едкая кромка»: яд разъедает породу — камень, сланец, туф и прочий базовый камень копаются быстрее
                // у лопаты яд держит песок (ShovelQuenchEvents)
                // у топора яд свой — сбивает листву (AxeQuenchEvents)
                if (state.is(BlockTags.BASE_STONE_OVERWORLD) && !ToolQuench.isShovel(tool) && !ToolQuench.isAxe(tool)) speed *= 1 + ToolQuench.VENOM_MINING * s;
            }
            default -> {}
        }
        }
        event.setNewSpeed(speed);
    }

    /** Идёт выемка 3×3 (яд + нить): соседние блоки квадрат не продолжают. */
    private static final ThreadLocal<Boolean> VEIN = ThreadLocal.withInitial(() -> false);

    private static boolean softRock(BlockState s) {
        return s.is(Blocks.DEEPSLATE) || s.is(Blocks.TUFF);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        Player player = event.getPlayer();
        ItemStack tool = player.getMainHandItem();
        if (!ToolQuench.isDigger(tool) || ToolQuench.isHoe(tool) || !(event.getLevel() instanceof ServerLevel level)) return;
        // у лопаты медовуха, отвар и опалесцирующая тушь свои (ShovelQuenchEvents)
        boolean shovel = ToolQuench.isShovel(tool);
        // у топора медовуха своя — яблоко из листвы (AxeQuenchEvents)
        float mead = ToolQuench.isAxe(tool) ? 0 : ToolQuench.strength(tool, Tempering.Medium.MEAD);
        if (mead > 0 && !shovel && event.getState().is(Tags.Blocks.ORES) && level.random.nextFloat() < ToolQuench.meadFoodChance(mead)) {
            // добытая руда подкармливает: единица сытости; резонанс с кожаной обмоткой — ещё и насыщение
            player.getFoodData().eat(1, ToolQuench.meadResonance(tool) ? ToolQuench.MEAD_ORE_SATURATION : 0.0F);
        }
        // у топора иней, медовуха и опалесцирующая тушь свои (AxeQuenchEvents)
        boolean axe = ToolQuench.isAxe(tool);
        // паучий яд + нить у кирки: глубинный сланец и туф выедаются квадратом 3×3 поперёк взгляда
        if (!shovel && !axe && !VEIN.get() && ToolQuench.venomResonance(tool) && softRock(event.getState())
                && player instanceof net.minecraft.server.level.ServerPlayer sp) {
            Direction face = player.pick(player.blockInteractionRange(), 1.0F, false) instanceof net.minecraft.world.phys.BlockHitResult bh
                    ? bh.getDirection() : Direction.orderedByNearest(player)[0].getOpposite();
            Direction.Axis axis = face.getAxis();
            BlockPos c = event.getPos();
            VEIN.set(true);
            try {
                for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                    if (a == 0 && b == 0 || sp.getMainHandItem().isEmpty()) continue;
                    BlockPos p = switch (axis) {
                        case X -> c.offset(0, a, b);
                        case Y -> c.offset(a, 0, b);
                        case Z -> c.offset(a, b, 0);
                    };
                    if (softRock(level.getBlockState(p))) sp.gameMode.destroyBlock(p);
                }
            } finally {
                VEIN.set(false);
            }
        }
        float frost = ToolQuench.strength(tool, Tempering.Medium.FROST);
        if (frost > 0 && !axe) {
            // холодная кромка: лава вокруг добытого блока застывает — источник в обсидиан, течение в булыжник
            int r = ToolQuench.frostRadius(frost);
            BlockPos c = event.getPos();
            boolean cooled = false;
            for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
                var fluid = level.getFluidState(p);
                if (!fluid.is(FluidTags.LAVA) || !(level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)) continue;
                level.setBlockAndUpdate(p, fluid.isSource() ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState());
                level.levelEvent(1501, p, 0);   // шипение и дымок, как при встрече лавы с водой
                cooled = true;
            }
            if (cooled) level.playSound(null, c, net.minecraft.sounds.SoundEvents.LAVA_EXTINGUISH, net.minecraft.sounds.SoundSource.BLOCKS, 0.6F, 1.2F);
        }
        if (ToolQuench.has(tool, Tempering.Medium.GLOW_INK) && !shovel && !axe && event.getState().is(Tags.Blocks.ORES)) {
            // такая же руда поблизости обводится контуром сквозь стены — у того, кто добывал (ближние — первыми)
            int r = ToolQuench.glowRadius(tool);
            BlockPos c = event.getPos();
            java.util.List<BlockPos> found = new java.util.ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
                if (p.equals(c) || level.getBlockState(p).getBlock() != event.getState().getBlock()) continue;
                found.add(p.immutable());
            }
            if (!found.isEmpty() && event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer sp) {
                found.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(c)));
                if (found.size() > com.immersivesmithing.network.OreGlowPacket.MAX) {
                    found = found.subList(0, com.immersivesmithing.network.OreGlowPacket.MAX);
                }
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                        new com.immersivesmithing.network.OreGlowPacket(new java.util.ArrayList<>(found),
                        Math.round(ToolQuench.GLOW_TICKS * (ToolQuench.glowResonance(tool) ? ToolQuench.GLOW_RESONANCE : 1))));
            }
        }
    }

    @SubscribeEvent
    public static void onDrops(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof Player player)) return;
        ItemStack tool = event.getTool();
        ServerLevel level = event.getLevel();
        boolean ore = event.getState().is(Tags.Blocks.ORES);
        // обмотка из кроличьей шкуры на держаке — у каждого инструмента своё (топор — саженец, в AxeQuenchEvents):
        // кирка — опыт с руды, мотыга — опыт с любого блока (скалк), лопата — кремень из гравия
        if (Handles.has(tool, Handles.Wrap.RABBIT) && !Handles.gripped(tool)) {
            boolean hoe = ToolQuench.isHoe(tool), shovel = ToolQuench.isShovel(tool), axe = ToolQuench.isAxe(tool);
            boolean xp = hoe || (ore && !shovel && !axe);
            if (xp && event.getDroppedExperience() > 0) {
                float extra = event.getDroppedExperience() * Handles.TOOL_RABBIT_XP;
                int add = (int) extra + (level.random.nextFloat() < extra - (int) extra ? 1 : 0);
                event.setDroppedExperience(event.getDroppedExperience() + add);
            }
            if (shovel && event.getState().is(net.minecraft.world.level.block.Blocks.GRAVEL)
                    && level.random.nextFloat() < Handles.TOOL_RABBIT_FLINT) {
                var at = event.getPos().getCenter();
                ItemEntity flint = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(net.minecraft.world.item.Items.FLINT));
                flint.setDefaultPickUpDelay();
                event.getDrops().add(flint);
            }
        }
        if (!ToolQuench.isDigger(tool)) return;
        float magma = ToolQuench.strength(tool, Tempering.Medium.MAGMA);
        // руду переплавляет только кирка: у топора отвар свой — бревно в уголь
        if (magma > 0 && ore && !ToolQuench.isHoe(tool) && !ToolQuench.isShovel(tool) && !ToolQuench.isAxe(tool)) {
            float chance = ToolQuench.MAGMA_SMELT * magma
                    * (ToolQuench.magmaResonance(tool) && level.dimension() == Level.NETHER ? 2 : 1);
            if (level.random.nextFloat() < chance) {
                for (ItemEntity drop : event.getDrops()) {
                    ItemStack st = drop.getItem();
                    level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(st), level)
                            .map(h -> h.value().getResultItem(level.registryAccess()))
                            .filter(r -> !r.isEmpty())
                            .ifPresent(r -> drop.setItem(r.copyWithCount(Math.min(r.getMaxStackSize(), r.getCount() * st.getCount()))));
                }
                Vec3 at = event.getPos().getCenter();
                level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.01);
            }
        }
        if (ToolQuench.fires(tool, Tempering.Medium.CHORUS, level.random)) {
            // добыча и опыт — сразу в инвентарь; что не влезло — к ногам (от мелких деталей — с шансом по их силе)
            for (Iterator<ItemEntity> it = event.getDrops().iterator(); it.hasNext(); ) {
                ItemEntity drop = it.next();
                ItemStack st = drop.getItem().copy();
                player.getInventory().add(st);
                if (st.isEmpty()) it.remove();
                else {
                    drop.setItem(st);
                    drop.setPos(player.getX(), player.getY(), player.getZ());
                }
            }
            if (event.getDroppedExperience() > 0) {
                // резонанс с вихревым стержнем: опыта на четверть больше
                int xp = event.getDroppedExperience();
                if (ToolQuench.chorusResonance(tool)) {
                    float extra = xp * ToolQuench.CHORUS_XP_RESONANCE;
                    xp += (int) extra + (level.random.nextFloat() < extra - (int) extra ? 1 : 0);
                }
                player.giveExperiencePoints(xp);
                event.setDroppedExperience(0);
            }
        }
    }

    // ---------- Кроличья подкладка: не мёрзнет в рыхлом снегу ----------

    @SubscribeEvent
    public static void onPaddingTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        if (player.getTicksFrozen() > 0 && com.immersivesmithing.smithing.Padding.wearsRabbit(player)) player.setTicksFrozen(0);
    }

    // ---------- Подкладки: мембрана фантома — мягче падение, щитки броненосца — держат снаряды ----------

    @SubscribeEvent
    public static void onPaddingDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        var entity = event.getEntity();
        var src = event.getSource();
        if (src.is(net.minecraft.tags.DamageTypeTags.IS_FALL)) {
            int n = com.immersivesmithing.smithing.Padding.PHANTOM.weight(entity);
            if (n > 0) event.setAmount(event.getAmount() * Math.max(0.2F, 1 - com.immersivesmithing.smithing.Padding.PHANTOM_FALL * n));
        } else if (src.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) {
            int n = com.immersivesmithing.smithing.Padding.ARMADILLO.weight(entity);
            if (n > 0) event.setAmount(event.getAmount() * Math.max(0.2F, 1 - com.immersivesmithing.smithing.Padding.ARMADILLO_PROJECTILE * n));
        }
    }

    // ---------- Плач Незера: сам чинится ----------

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || player.tickCount % 20 != 0) return;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isDamaged()) continue;
            float tear = ToolQuench.strength(st, Tempering.Medium.GHAST_TEAR);
            if (tear > 0 && player.getRandom().nextFloat() < tear / ToolQuench.GHAST_REPAIR_SECONDS) {
                st.setDamageValue(st.getDamageValue() - 1);
            }
        }
    }
}
