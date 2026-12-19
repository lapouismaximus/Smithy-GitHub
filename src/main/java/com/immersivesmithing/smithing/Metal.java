package com.immersivesmithing.smithing;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Металл на наковальне — один слой «пикселей». У каждого пикселя:
 * <ul>
 *   <li>{@code id} — постоянный номер (по нему клиент плавно ведёт пиксель от старого места к новому);</li>
 *   <li>{@code x, z} — положение в шестнадцатых долях клетки сетки (клетка = полпикселя блока, сетка 16×16):
 *       пиксели двигаются плавно, не только по целым клеткам;</li>
 *   <li>{@code src} — тексель исходной заготовки (u + v·16), из которого пиксель пришёл — его цвет;</li>
 *   <li>{@code worked} — сколько раз по нему точно ударили (цвет плавно переходит к цвету детали).</li>
 * </ul>
 * Клетка (x, z) сетки = пиксель (15 − x, 15 − z) иконки — как в шаблонах рецептов.
 */
public final class Metal {
    /** Долей клетки в единице положения. */
    public static final int SUB = 16;
    /** Предел положения (16 клеток). */
    public static final int MAX_POS = VoxelGrid.SIZE * SUB - SUB;

    public record Px(int id, int x, int z, int src, int worked) {
        /** Клетка, в которой пиксель сейчас (по ближайшей). */
        public int cellX() {
            return Math.round(x / (float) SUB);
        }

        public int cellZ() {
            return Math.round(z / (float) SUB);
        }

        Px moved(int nx, int nz) {
            return new Px(id, clampPos(nx), clampPos(nz), src, worked);
        }

        Px work() {
            return new Px(id, x, z, src, Math.min(255, worked + 1));
        }
    }

    private final List<Px> pixels;

    public Metal(List<Px> pixels) {
        this.pixels = List.copyOf(pixels);
    }

    public List<Px> pixels() {
        return pixels;
    }

    public int size() {
        return pixels.size();
    }

    public boolean isEmpty() {
        return pixels.isEmpty();
    }

    static int clampPos(int v) {
        return Math.max(0, Math.min(MAX_POS, v));
    }

    /** Свободный номер для нового пикселя. */
    int nextId() {
        int max = -1;
        for (Px p : pixels) max = Math.max(max, p.id());
        return max + 1;
    }

    // ---------- Заготовка ----------

    /**
     * Кузнечная заготовка — пиксели её иконки ({@code textures/item/iron_blank.png}), 1:1. Если перерисуешь
     * иконку — эти строки надо перестроить (u — символ, v — строка). Сейчас — брусок 4 × 6 в центре
     * (u 6..9, v 5..10): из него при ковке вырастает вся деталь (см. {@link Stretch}).
     */
    public static final String[] BLANK_ICON = {
            "                ",
            "                ",
            "                ",
            "                ",
            "                ",
            "      ####      ",
            "      ####      ",
            "      ####      ",
            "      ####      ",
            "      ####      ",
            "      ####      ",
            "                ",
            "                ",
            "                ",
            "                ",
            "                "};

    /**
     * Маленькая кузнечная заготовка — брусок 2 × 2 (u 7..8, v 7..8 иконки {@code textures/item/small_iron_blank.png}):
     * из неё куются только гарда и навершие меча.
     */
    public static final String[] SMALL_BLANK_ICON = {
            "                ",
            "                ",
            "                ",
            "                ",
            "                ",
            "                ",
            "                ",
            "       ##       ",
            "       ##       ",
            "                ",
            "                ",
            "                ",
            "                ",
            "                ",
            "                ",
            "                "};

    /**
     * Большая заготовка — брусок 6 × 8 (u 5..10, v 4..11 иконки {@code textures/item/large_*_blank.png}), вдвое больше
     * металла обычной: из неё куются детали брони.
     */
    public static final String[] LARGE_BLANK_ICON = {
            "                ",
            "                ",
            "                ",
            "                ",
            "     ######     ",
            "     ######     ",
            "     ######     ",
            "     ######     ",
            "     ######     ",
            "     ######     ",
            "     ######     ",
            "     ######     ",
            "                ",
            "                ",
            "                ",
            "                "};

    /**
     * Непрокованная сборная пластина — две пластины стопкой с флюсом или модификатором: брусок 8 × 8 (u 4..11, v 4..11).
     * Проковывается в усиленную или композитную пластину.
     */
    public static final String[] PACKET_ICON = {
            "                ",
            "                ",
            "                ",
            "                ",
            "    ########    ",
            "    ########    ",
            "    ########    ",
            "    ########    ",
            "    ########    ",
            "    ########    ",
            "    ########    ",
            "    ########    ",
            "                ",
            "                ",
            "                ",
            "                "};

    private static Metal blank, smallBlank, largeBlank, packet;

    /** Металл обычной заготовки (брусок 2 × 4). */
    public static Metal blank() {
        if (blank == null) blank = fromIcon(BLANK_ICON);
        return blank;
    }

    /** Металл заготовки из этого предмета: маленькая — 2 × 2, остальные — 2 × 4. */
    public static Metal blank(@org.jetbrains.annotations.Nullable net.minecraft.world.item.Item material) {
        if (material != null && Blanks.isSmall(material)) {
            if (smallBlank == null) smallBlank = fromIcon(SMALL_BLANK_ICON);
            return smallBlank;
        }
        if (material != null && Blanks.isUnforgedPlate(material)) {
            if (packet == null) packet = fromIcon(PACKET_ICON);
            return packet;
        }
        if (material != null && Blanks.isLarge(material)) {
            if (largeBlank == null) largeBlank = fromIcon(LARGE_BLANK_ICON);
            return largeBlank;
        }
        return blank();
    }

    /** Металл ровно по клеткам формы (x + z·16) — сборная пластина ложится на наковальню уже пластиной. */
    public static Metal fromCells(List<Integer> cells) {
        List<Px> out = new ArrayList<>();
        int id = 0;
        for (int c : cells) {
            int cx = c & 15, cz = c >> 4;
            out.add(new Px(id++, cx * SUB, cz * SUB, (15 - cx) + (15 - cz) * 16, 0));
        }
        return new Metal(out);
    }

    private static Metal fromIcon(String[] icon) {
        List<Px> out = new ArrayList<>();
        int id = 0;
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                if (icon[v].charAt(u) != '#') continue;
                out.add(new Px(id++, (15 - u) * SUB, (15 - v) * SUB, u + v * 16, 0));
            }
        }
        return new Metal(out);
    }

    // ---------- Сохранение: по 2 int на пиксель ----------

    public int[] pack() {
        int[] out = new int[pixels.size() * 2];
        for (int i = 0; i < pixels.size(); i++) {
            Px p = pixels.get(i);
            out[i * 2] = (p.x() & 0x3FF) | (p.z() & 0x3FF) << 10 | (p.id() & 0x3FF) << 20;
            out[i * 2 + 1] = (p.src() & 0xFF) | (p.worked() & 0xFF) << 8;
        }
        return out;
    }

    public static Metal unpack(int[] data) {
        List<Px> out = new ArrayList<>(data.length / 2);
        for (int i = 0; i + 1 < data.length; i += 2) {
            int a = data[i], b = data[i + 1];
            out.add(new Px((a >> 20) & 0x3FF, clampPos(a & 0x3FF), clampPos((a >> 10) & 0x3FF), b & 0xFF, (b >> 8) & 0xFF));
        }
        return new Metal(out);
    }

    public static final Codec<Metal> CODEC = Codec.INT.listOf().xmap(
            list -> unpack(list.stream().mapToInt(Integer::intValue).toArray()),
            m -> Arrays.stream(m.pack()).boxed().toList());

    public static final StreamCodec<ByteBuf, Metal> STREAM_CODEC = ByteBufCodecs.INT.apply(ByteBufCodecs.list()).map(
            list -> unpack(list.stream().mapToInt(Integer::intValue).toArray()),
            m -> Arrays.stream(m.pack()).boxed().toList());

    @Override
    public boolean equals(Object o) {
        return o instanceof Metal m && pixels.equals(m.pixels);
    }

    @Override
    public int hashCode() {
        return pixels.hashCode();
    }
}
