package com.immersivesmithing.network;

import com.immersivesmithing.ImmersiveSmithing;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * Сервер → клиент: инструмент, закалённый в опалесцирующей туши, добыл руду — такая же руда поблизости (позиции)
 * обводится контуром сквозь стены на ticks тиков (последнюю секунду гаснет). Только тому, кто добывал.
 */
public record OreGlowPacket(List<BlockPos> positions, int ticks) implements CustomPacketPayload {
    public static final Type<OreGlowPacket> TYPE = new Type<>(ImmersiveSmithing.id("ore_glow"));
    public static final StreamCodec<ByteBuf, OreGlowPacket> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(OreGlowPacket.MAX)), OreGlowPacket::positions,
            ByteBufCodecs.VAR_INT, OreGlowPacket::ticks, OreGlowPacket::new);
    /** Больше блоков в одном пакете не шлём. */
    public static final int MAX = 512;

    /** Клиент: что сейчас обведено и до какого тика мира. */
    public static final class Client {
        private Client() {}

        public static List<BlockPos> marks = List.of();
        public static long until;

        public static void set(OreGlowPacket packet, long now) {
            marks = new ArrayList<>(packet.positions());
            until = now + packet.ticks();
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
