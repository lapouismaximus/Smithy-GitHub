package com.immersivesmithing.smithing;

import com.immersivesmithing.registry.ModDataComponents;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Температура металла. Хранится «якорем» — температура {@code temperature} в игровой тик {@code time};
 * текущая считается по формуле остывания, поэтому предметы и блоки не нужно обновлять каждый тик.
 * Используется как компонент предмета (горячий слиток / заготовка / деталь) и внутри наковальни и горна.
 */
public record Heat(float temperature, long time) {
    public static final Codec<Heat> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("temperature").forGetter(Heat::temperature),
            Codec.LONG.fieldOf("time").forGetter(Heat::time)
    ).apply(i, Heat::new));

    public static final StreamCodec<ByteBuf, Heat> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, Heat::temperature,
            ByteBufCodecs.VAR_LONG, Heat::time,
            Heat::new);

    /** Комнатная температура, °C. */
    public static final float AMBIENT = 20.0F;
    /** Предел нагрева в горне, °C. */
    public static final float MAX = 1400.0F;
    /** Нагрев в горящем горне, °C за тик (≈ 30 °C/с: от холодного до белого каления ~45 с). */
    public static final float HEAT_PER_TICK = 1.5F;
    /** Остывание на воздухе / наковальне, °C за тик (≈ 8 °C/с: от 1300 до 700 — около 75 с). */
    public static final float COOL_PER_TICK = 0.4F;
    /**
     * Остывание в горне (погас или мехи перестали дуть и металл горячее предела), °C за тик (≈ 3 °C/с) —
     * угли держат жар, металл остывает втрое медленнее, чем на воздухе.
     */
    public static final float FORGE_COOL_PER_TICK = 0.15F;
    /** Остывание на наковальне, °C за тик (≈ 5,6 °C/с) — чуть медленнее, чем на воздухе: от 1000 до 700 — ~54 с. */
    public static final float ANVIL_COOL_PER_TICK = 0.28F;
    /** Выше этой температуры голой рукой брать горячо — обжигает, °C. */
    public static final float HOT_TO_TOUCH = 100.0F;
    /**
     * В кузнечных перчатках (слот нагрудника) — до этой температуры (оранжевое каление), °C: металл и тигель можно
     * брать рукой без вреда. Горячее — обжигает даже в перчатках; без ожога — клещами.
     */
    public static final float GLOVES_TO_TOUCH = 900.0F;

    /** До какой температуры этот игрок берёт металл рукой без ожога: голой — {@link #HOT_TO_TOUCH}, в перчатках — выше. */
    public static float touchLimit(@org.jetbrains.annotations.Nullable net.minecraft.world.entity.player.Player player) {
        return wearsGloves(player) ? GLOVES_TO_TOUCH : HOT_TO_TOUCH;
    }

    /**
     * Взять рукой предмет этой температуры: брать можно всё, но горячее предела игрока ({@link #touchLimit}) обжигает
     * руку — урон и шипение. Сервер. true — обожгло.
     */
    public static boolean burnHand(net.minecraft.world.entity.player.Player player, float temperature) {
        if (player.level().isClientSide || temperature < touchLimit(player)) return false;
        // чем горячее сверх предела, тем больнее: 2..6 (1..3 сердца)
        float over = (temperature - touchLimit(player)) / 300.0F;
        player.hurt(player.damageSources().hotFloor(), Math.min(6.0F, 2.0F + 2.0F * over));
        player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 1.6F);
        return true;
    }

    /** Подсказка при наведении: «очень горячий» — обожжёт этого игрока, «горячий» — тёплый, но взять можно. */
    @org.jetbrains.annotations.Nullable
    public static Component touchHint(@org.jetbrains.annotations.Nullable net.minecraft.world.entity.player.Player player,
                                      float temperature) {
        if (temperature >= touchLimit(player)) return Component.translatable("hud.immersivesmithing.very_hot").withColor(0xFFFF5533);
        if (temperature >= HOT_TO_TOUCH) return Component.translatable("hud.immersivesmithing.hot").withColor(0xFFFFAA33);
        return null;
    }

    /**
     * Надеты кузнечные перчатки (слот нагрудника). Кузнечные бонусы — у них: металл до {@link #GLOVES_TO_TOUCH}
     * рукой, дождь не остужает горячий металл в инвентаре, отжиг в песочной бочке вдвое быстрее.
     */
    public static boolean wearsGloves(@org.jetbrains.annotations.Nullable net.minecraft.world.entity.LivingEntity entity) {
        return entity != null && entity.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)
                .is(com.immersivesmithing.registry.ModItems.SMITHING_GLOVES.get());
    }

    /**
     * Пороги ковки: от FORGE_1 металл куётся (зелёная зона узкая), к FORGE_4 (оптимум) зелёная зона шире всего,
     * дальше — снова чуть уже. Горн без мехов как раз догревает до оптимума.
     */
    public static final float FORGE_4 = 1000.0F, FORGE_1 = 700.0F;
    /** Предел горна без обдува и с обдувом мехами, °C. */
    public static final float FORGE_BASE = 1000.0F, FORGE_BLAST = MAX;
    /** С какой температуры закаливают, °C. */
    public static final float WORK = 700.0F;

    /**
     * Металл в горне идёт к пределу cap: греется до него, а если горячее (мехи перестали дуть) — остывает до него.
     */
    public float towards(long now, float cap) {
        return towards(now, cap, HEAT_PER_TICK);
    }

    /** То же, но с заданной скоростью нагрева (мехи раздувают угли — металл греется быстрее), °C за тик. */
    public float towards(long now, float cap, float heatPerTick) {
        long dt = Math.max(0, now - time);
        if (temperature <= cap) return Math.min(cap, temperature + heatPerTick * dt);
        return Math.max(cap, temperature - FORGE_COOL_PER_TICK * dt);
    }

    /** Остывание на наковальне — немного медленнее, чем на воздухе. */
    public float onAnvilAt(long now) {
        return Math.max(AMBIENT, temperature - ANVIL_COOL_PER_TICK * Math.max(0, now - time));
    }

    /** Остывание в погасшем горне — медленнее, чем на воздухе. */
    public float inForgeAt(long now) {
        return Math.max(AMBIENT, temperature - FORGE_COOL_PER_TICK * Math.max(0, now - time));
    }

    /** Текущая температура остывающего металла. */
    public float at(long now) {
        return at(now, COOL_PER_TICK);
    }

    /** То же с заданной скоростью остывания, °C за тик (тигель держит тепло дольше металла). */
    public float at(long now, float coolPerTick) {
        return Math.max(AMBIENT, temperature - coolPerTick * Math.max(0, now - time));
    }

    // ---------- Предметы ----------

    public static float of(ItemStack stack, Level level) {
        Heat heat = stack.get(ModDataComponents.HEAT.get());
        if (heat == null) return AMBIENT;
        // тигель — толстая керамика с расплавом: остывает медленно
        return Crucible.is(stack) ? heat.at(level.getGameTime(), Crucible.coolRate(Crucible.of(stack))) : heat.at(level.getGameTime());
    }

    /**
     * Температура «на вид» — для цвета каления: у мифрила и адамантия шкала растянута до их температуры плавления
     * ({@link Alloy#visualScale}), так что они краснеют и желтеют при своих температурах. Остальным — как есть.
     */
    public static float visual(net.minecraft.world.item.Item item, float temperature) {
        // слитки, заготовки, лом, детали и инструменты — по своему металлу
        return AMBIENT + (temperature - AMBIENT) * Alloy.metal(item).visualScale();
    }

    /** Ставит температуру на предмет; холодному металлу компонент не нужен (иначе он не стакается). */
    public static ItemStack apply(ItemStack stack, float temperature, long now) {
        if (temperature <= AMBIENT + 5.0F) stack.remove(ModDataComponents.HEAT.get());
        else stack.set(ModDataComponents.HEAT.get(), new Heat(temperature, now));
        return stack;
    }

    // ---------- Ковкость и вид ----------

    /** Цвет металла меняется по всей шкале: от комнатной температуры до предела горна (1400 °C). */
    private static final float GLOW_FROM = AMBIENT, GLOW_FULL = MAX;

    /**
     * Насколько металл светится: 0 — не светится, 1 — полностью цвет каления. Растёт плавно (smoothstep)
     * от {@link #GLOW_FROM} до {@link #GLOW_FULL}: нагрев виден с самого начала, без скачка цвета.
     */
    public static float glow(float temperature) {
        float k = Mth.clamp((temperature - GLOW_FROM) / (GLOW_FULL - GLOW_FROM), 0.0F, 1.0F);
        return k * k * (3 - 2 * k);
    }

    /**
     * Освещение раскалённого металла: к свету места примешивается собственное свечение, плавно по {@link #glow}
     * (раньше на 450 °C свет резко переключался на полную яркость — металл «вспыхивал»).
     */
    public static int light(int packedLight, float temperature) {
        int own = Math.round(glow(temperature) * 15.0F);
        int block = Math.max((packedLight & 0xFFFF) >> 4, own);
        int sky = Math.max((packedLight >> 20) & 0xF, own);
        return block << 4 | sky << 20;
    }

    /**
     * Цвет каления (RGB 0..1), плавный градиент от комнатной температуры до 1400 °C: тёплый тёмный → бурый →
     * тёмно-красный → красный → оранжевый → жёлтый → почти белый.
     */
    public static float[] glowColor(float temperature) {
        float[][] stops = {
                {AMBIENT, 0.62F, 0.52F, 0.46F},
                {300, 0.50F, 0.30F, 0.22F},
                {500, 0.55F, 0.12F, 0.06F},
                {700, 0.88F, 0.18F, 0.06F},
                {900, 1.00F, 0.45F, 0.11F},
                {1100, 1.00F, 0.72F, 0.24F},
                {1250, 1.00F, 0.88F, 0.45F},
                {1400, 1.00F, 0.97F, 0.78F}};
        if (temperature <= stops[0][0]) return new float[]{stops[0][1], stops[0][2], stops[0][3]};
        for (int i = 1; i < stops.length; i++) {
            if (temperature <= stops[i][0]) {
                float k = (temperature - stops[i - 1][0]) / (stops[i][0] - stops[i - 1][0]);
                return new float[]{
                        Mth.lerp(k, stops[i - 1][1], stops[i][1]),
                        Mth.lerp(k, stops[i - 1][2], stops[i][2]),
                        Mth.lerp(k, stops[i - 1][3], stops[i][3])};
            }
        }
        float[] last = stops[stops.length - 1];
        return new float[]{last[1], last[2], last[3]};
    }

    /** Множитель цвета вершин для металла этой температуры: белый (как есть) → цвет каления. */
    public static float[] tint(float temperature) {
        float g = glow(temperature);
        float[] c = glowColor(temperature);
        return new float[]{Mth.lerp(g, 1, c[0]), Mth.lerp(g, 1, c[1]), Mth.lerp(g, 1, c[2])};
    }

    /**
     * Насколько сильно светится ореол вокруг металла (0..1). В отличие от {@link #glow} растёт до самого
     * белого каления, поэтому жёлтый металл светится ярче оранжевого, а не «выцветает».
     */
    public static float halo(float temperature) {
        return Mth.clamp((temperature - 350.0F) / (MAX - 350.0F), 0.0F, 1.0F);
    }

    /** Уровень света, который даёт раскалённый металл (0..13). */
    public static int lightLevel(float temperature) {
        return Math.round(halo(temperature) * 13.0F);
    }

    public static int rgb(float temperature) {
        float[] c = temperature < 450 ? new float[]{0.75F, 0.75F, 0.8F} : glowColor(temperature);
        return ((int) (c[0] * 255) << 16) | ((int) (c[1] * 255) << 8) | (int) (c[2] * 255);
    }

    /** Название стадии каления для подсказок. */
    public static Component stage(float temperature) {
        String key;
        if (temperature >= 1250) key = "white";
        else if (temperature >= 1100) key = "yellow";
        else if (temperature >= 900) key = "orange";
        else if (temperature >= WORK) key = "red";
        else if (temperature >= 450) key = "dark_red";
        else if (temperature >= HOT_TO_TOUCH) key = "hot";
        else key = "cold";
        return Component.translatable("heat.immersivesmithing." + key);
    }
}
