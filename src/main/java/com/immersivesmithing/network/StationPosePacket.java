package com.immersivesmithing.network;

import com.immersivesmithing.ImmersiveSmithing;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Поза кузнеца за станцией — чтобы другие игроки видели, как он работает (сам он в это время в камере сцены).
 * Клиент кузнеца → сервер (entity = 0) → игрокам, которые его видят (entity — его id).
 * <ul>
 *   <li>{@link #MORTAR}: lift — подъём пестика 0..1 (пестик в ступке pos ходит вверх-вниз, рука за ним);</li>
 *   <li>{@link #ANVIL}: a — куда бьёт молот, b — за что держат клещи (мировые координаты); strike — удар
 *       (в тот же миг, что и в сцене: молот летит вниз, отскакивает и снова поднимается).</li>
 * </ul>
 * {@link #NONE} — сцену закрыли.
 */
public record StationPosePacket(int entity, byte kind, BlockPos pos, float lift, Vector3f a, Vector3f b, boolean strike)
        implements CustomPacketPayload {
    public static final byte NONE = 0, MORTAR = 1, ANVIL = 2;

    public static final Type<StationPosePacket> TYPE = new Type<>(ImmersiveSmithing.id("station_pose"));
    public static final StreamCodec<FriendlyByteBuf, StationPosePacket> CODEC =
            StreamCodec.ofMember(StationPosePacket::write, StationPosePacket::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entity);
        buf.writeByte(kind);
        buf.writeBlockPos(pos);
        buf.writeFloat(lift);
        buf.writeVector3f(a);
        buf.writeVector3f(b);
        buf.writeBoolean(strike);
    }

    private static StationPosePacket read(FriendlyByteBuf buf) {
        return new StationPosePacket(buf.readVarInt(), buf.readByte(), buf.readBlockPos(), buf.readFloat(),
                buf.readVector3f(), buf.readVector3f(), buf.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Сервер: проверить (станция рядом с игроком) и разослать тем, кто его видит. */
    static void relay(StationPosePacket p, ServerPlayer player) {
        if (p.kind != NONE) {
            double reach = 8 * 8;
            if (p.kind != MORTAR && p.kind != ANVIL) return;
            if (player.distanceToSqr(p.pos.getCenter()) > reach) return;
            if (p.kind == ANVIL && (player.distanceToSqr(p.a.x, p.a.y, p.a.z) > reach
                    || player.distanceToSqr(p.b.x, p.b.y, p.b.z) > reach)) return;
        }
        float lift = Math.max(0, Math.min(1, p.lift));
        PacketDistributor.sendToPlayersTrackingEntity(player,
                new StationPosePacket(player.getId(), p.kind, p.pos, lift, p.a, p.b, p.strike));
    }

    // ---------- клиент ----------

    /**
     * Клиент: позы других игроков (по id сущности). Без обновлений дольше {@link #TIMEOUT_MS} поза снимается —
     * игрок ушёл из виду или вышел. Здесь нет клиентских классов — только данные и время.
     */
    public static final class Client {
        private Client() {}

        public static final long TIMEOUT_MS = 2000;

        public static final class State {
            public byte kind;
            public BlockPos pos = BlockPos.ZERO;
            public float lift;
            public final Vector3f a = new Vector3f(), b = new Vector3f();
            /** Сглаженные (для отрисовки) подъём пестика и точки. */
            public float shownLift;
            public final Vector3f shownA = new Vector3f(), shownB = new Vector3f();
            private boolean placed;
            private long shownAt;
            public long updatedAt;
            /** Когда были последний и предпоследний удары, мс (−1 — не было). */
            public long strikeAt = -1, prevStrikeAt = -1;

            /** Подтянуть показываемые значения к пришедшим (по времени кадра — сколько раз ни зови). */
            public void smooth(long now) {
                if (!placed) {
                    shownLift = lift;
                    shownA.set(a);
                    shownB.set(b);
                    placed = true;
                } else {
                    float k = Math.min(1, (now - shownAt) / 1000.0F * 18);
                    shownLift += (lift - shownLift) * k;
                    shownA.lerp(a, k);
                    shownB.lerp(b, k);
                }
                shownAt = now;
            }
        }

        private static final Map<Integer, State> STATES = new HashMap<>();

        public static void receive(StationPosePacket p) {
            apply(p.entity, p.kind, p.pos, p.lift, p.a, p.b, p.strike);
        }

        /** Поза пришла (пакетом или, в отладке, от себя самого). */
        public static void apply(int entity, byte kind, BlockPos pos, float lift, Vector3f a, Vector3f b, boolean strike) {
            long now = System.currentTimeMillis();
            if (kind == NONE) {
                STATES.remove(entity);
                return;
            }
            State s = STATES.get(entity);
            if (s == null || s.kind != kind || !s.pos.equals(pos)) {
                s = new State();
                STATES.put(entity, s);
            }
            s.kind = kind;
            s.pos = pos;
            s.lift = lift;
            s.a.set(a);
            s.b.set(b);
            s.updatedAt = now;
            if (strike) {
                s.prevStrikeAt = s.strikeAt;
                s.strikeAt = now;
            }
        }

        /** Отладка (dev): поставить позу вручную, как будто она пришла пакетом; null — снять. */
        public static State debugPut(int entity, State s) {
            if (s == null) STATES.remove(entity);
            else STATES.put(entity, s);
            return s;
        }

        /** Поза игрока с этим id или null. */
        public static State get(int entity) {
            State s = STATES.get(entity);
            if (s != null && System.currentTimeMillis() - s.updatedAt > TIMEOUT_MS) {
                STATES.remove(entity);
                return null;
            }
            return s;
        }

        /** Кто-то (не мы) толчёт в этой ступке — его поза, иначе null. */
        public static State mortarAt(BlockPos pos) {
            long now = System.currentTimeMillis();
            for (Iterator<State> it = STATES.values().iterator(); it.hasNext(); ) {
                State s = it.next();
                if (now - s.updatedAt > TIMEOUT_MS) {
                    it.remove();
                    continue;
                }
                if (s.kind == MORTAR && s.pos.equals(pos)) return s;
            }
            return null;
        }

        /** Вышли из мира — забыть всех. */
        public static void clear() {
            STATES.clear();
        }

        // ---- отправка своей позы (с клиента кузнеца) ----

        private static long sentAt;
        private static byte sentKind;
        private static float sentLift;
        private static final Vector3f sentA = new Vector3f(), sentB = new Vector3f();

        /**
         * Что отдать серверу: не чаще 10 раз в секунду и только если поза заметно поменялась (раз в полсекунды —
         * всё равно, чтобы у других не истекла); удар и закрытие — сразу. Возвращает пакет или null.
         */
        public static StationPosePacket outgoing(byte kind, BlockPos pos, float lift, Vector3f a, Vector3f b,
                                                 boolean strike) {
            long now = System.currentTimeMillis();
            boolean changed = kind != sentKind || Math.abs(lift - sentLift) > 0.02F
                    || a.distanceSquared(sentA) > 0.0004F || b.distanceSquared(sentB) > 0.0004F;
            boolean due = strike || kind != sentKind || (changed && now - sentAt >= 100) || now - sentAt >= 500;
            if (!due || (kind == NONE && sentKind == NONE)) return null;
            sentAt = now;
            sentKind = kind;
            sentLift = lift;
            sentA.set(a);
            sentB.set(b);
            return new StationPosePacket(0, kind, pos, lift, new Vector3f(a), new Vector3f(b), strike);
        }
    }
}
