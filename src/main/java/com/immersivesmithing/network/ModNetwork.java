package com.immersivesmithing.network;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.ArmorAbilities;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Пакеты мода: способность брони (клавиша V) и её перезарядка. */
@EventBusSubscriber(modid = ImmersiveSmithing.MODID)
public final class ModNetwork {
    private ModNetwork() {}

    /** Клиент → сервер: нажата клавиша способности брони. */
    public record UseAbility() implements CustomPacketPayload {
        public static final UseAbility INSTANCE = new UseAbility();
        public static final Type<UseAbility> TYPE = new Type<>(ImmersiveSmithing.id("use_ability"));
        public static final StreamCodec<ByteBuf, UseAbility> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Сервер → клиент: сколько тиков осталось до готовности способности на V и «Слезы» Плача Незера,
     * и полная перезарядка (для полоски).
     */
    /** active — сколько тиков ещё действует включённая способность (0 — не действует). */
    public record Cooldowns(int ability, int abilityTotal, int tear, int tearTotal, int active) implements CustomPacketPayload {
        public static final Type<Cooldowns> TYPE = new Type<>(ImmersiveSmithing.id("ability_cooldowns"));
        public static final StreamCodec<ByteBuf, Cooldowns> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Cooldowns::ability, ByteBufCodecs.VAR_INT, Cooldowns::abilityTotal,
                ByteBufCodecs.VAR_INT, Cooldowns::tear, ByteBufCodecs.VAR_INT, Cooldowns::tearTotal,
                ByteBufCodecs.VAR_INT, Cooldowns::active, Cooldowns::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Сервер → клиент: привычка к тяжёлой броне (0..1) — для подсказки. */
    public record Habit(float value) implements CustomPacketPayload {
        public static final Type<Habit> TYPE = new Type<>(ImmersiveSmithing.id("armor_habit"));
        public static final StreamCodec<ByteBuf, Habit> CODEC = ByteBufCodecs.FLOAT.map(Habit::new, Habit::value);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(UseAbility.TYPE, UseAbility.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) ArmorAbilities.use(player);
        }));
        r.playToClient(Cooldowns.TYPE, Cooldowns.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> ArmorAbilities.Client.set(payload)));
        r.playToClient(Habit.TYPE, Habit.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> ArmorAbilities.Client.habit = payload.value()));
        r.playToClient(OreGlowPacket.TYPE, OreGlowPacket.CODEC, (payload, ctx) -> ctx.enqueueWork(
                () -> OreGlowPacket.Client.set(payload, ctx.player().level().getGameTime())));
        r.playBidirectional(StationPosePacket.TYPE, StationPosePacket.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.flow().isServerbound()) {
                if (ctx.player() instanceof ServerPlayer player) StationPosePacket.relay(payload, player);
            } else {
                StationPosePacket.Client.receive(payload);
            }
        }));
    }
}
