package com.immersivesmithing.smithing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Воксельная сетка заготовки: 16×16 клеток, до 6 слоёв.
 * Координаты локальные для наковальни: x — вдоль длинной оси, z — поперёк, y — слой (0 — нижний).
 * Металл подчиняется «гравитации»: в каждом столбце воксели лежат сплошняком снизу,
 * поэтому все операции работают с верхушкой столбца.
 */
public final class VoxelGrid {
    public static final int SIZE = 16;
    public static final int HEIGHT = 6;
    private static final int VOLUME = SIZE * SIZE * HEIGHT;
    private static final int BYTES = VOLUME / 8;

    public static final Codec<VoxelGrid> CODEC = Codec.BYTE_BUFFER.comapFlatMap(buffer -> {
        byte[] data = new byte[buffer.remaining()];
        buffer.duplicate().get(data);
        return data.length == BYTES
                ? DataResult.success(new VoxelGrid(data))
                : DataResult.error(() -> "Voxel grid must be " + BYTES + " bytes, got " + data.length);
    }, grid -> ByteBuffer.wrap(grid.toBytes()));

    public static final StreamCodec<ByteBuf, VoxelGrid> STREAM_CODEC =
            ByteBufCodecs.byteArray(BYTES).map(VoxelGrid::fromBytes, VoxelGrid::toBytes);

    /** Формат шаблона в JSON рецептов: список слоёв снизу вверх, каждый — список строк, '#' = металл. */
    public static final Codec<VoxelGrid> PATTERN_CODEC =
            Codec.STRING.listOf().listOf().comapFlatMap(VoxelGrid::parsePattern, VoxelGrid::toPattern);

    private final byte[] bits;

    public VoxelGrid() {
        this.bits = new byte[BYTES];
    }

    private VoxelGrid(byte[] bits) {
        this.bits = bits;
    }

    public static VoxelGrid fromBytes(byte[] data) {
        if (data.length != BYTES) {
            throw new IllegalArgumentException("Voxel grid must be " + BYTES + " bytes, got " + data.length);
        }
        return new VoxelGrid(data.clone());
    }

    public byte[] toBytes() {
        return bits.clone();
    }

    public VoxelGrid copy() {
        return new VoxelGrid(bits.clone());
    }

    // ---------- Доступ ----------

    public static boolean inBounds(int x, int z) {
        return x >= 0 && x < SIZE && z >= 0 && z < SIZE;
    }

    public static boolean inBounds(int x, int y, int z) {
        return inBounds(x, z) && y >= 0 && y < HEIGHT;
    }

    private static int index(int x, int y, int z) {
        return (y * SIZE + z) * SIZE + x;
    }

    public boolean get(int x, int y, int z) {
        if (!inBounds(x, y, z)) return false;
        int i = index(x, y, z);
        return (bits[i >> 3] & (1 << (i & 7))) != 0;
    }

    public void set(int x, int y, int z, boolean value) {
        int i = index(x, y, z);
        if (value) bits[i >> 3] |= (byte) (1 << (i & 7));
        else bits[i >> 3] &= (byte) ~(1 << (i & 7));
    }

    /** Высота столбца = номер самого верхнего занятого слоя + 1 (0 — пусто). */
    public int height(int x, int z) {
        if (!inBounds(x, z)) return 0;
        for (int y = HEIGHT - 1; y >= 0; y--) {
            if (get(x, y, z)) return y + 1;
        }
        return 0;
    }

    public int count() {
        int n = 0;
        for (byte b : bits) n += Integer.bitCount(b & 0xFF);
        return n;
    }

    public boolean isEmpty() {
        for (byte b : bits) if (b != 0) return false;
        return true;
    }

    // ---------- Шаблоны ----------

    /** Шаблон меньше 16×16 центрируется на сетке; шаблон 16×16 ложится как есть (строка = z, символ = x). */
    private static DataResult<VoxelGrid> parsePattern(List<List<String>> layers) {
        if (layers.isEmpty() || layers.size() > HEIGHT) {
            return DataResult.error(() -> "Pattern must have 1.." + HEIGHT + " layers, got " + layers.size());
        }
        int depth = 0;
        int width = 0;
        for (List<String> layer : layers) {
            depth = Math.max(depth, layer.size());
            for (String row : layer) width = Math.max(width, row.length());
        }
        if (width > SIZE || depth > SIZE) {
            int w = width, d = depth;
            return DataResult.error(() -> "Pattern is " + w + "x" + d + ", max is " + SIZE + "x" + SIZE);
        }
        int x0 = (SIZE - width) / 2;
        int z0 = (SIZE - depth) / 2;
        VoxelGrid grid = new VoxelGrid();
        for (int y = 0; y < layers.size(); y++) {
            List<String> layer = layers.get(y);
            for (int z = 0; z < layer.size(); z++) {
                String row = layer.get(z);
                for (int x = 0; x < row.length(); x++) {
                    if (row.charAt(x) == '#') grid.set(x0 + x, y, z0 + z, true);
                }
            }
        }
        // Металл не может висеть в воздухе
        for (int y = 1; y < HEIGHT; y++) {
            for (int z = 0; z < SIZE; z++) {
                for (int x = 0; x < SIZE; x++) {
                    if (grid.get(x, y, z) && !grid.get(x, y - 1, z)) {
                        int fx = x - x0, fy = y, fz = z - z0;
                        return DataResult.error(() -> "Floating voxel in pattern at layer " + fy + ", row " + fz + ", column " + fx);
                    }
                }
            }
        }
        return DataResult.success(grid);
    }

    private List<List<String>> toPattern() {
        int top = 0;
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) top = Math.max(top, height(x, z));
        List<List<String>> layers = new ArrayList<>();
        for (int y = 0; y < Math.max(top, 1); y++) {
            List<String> rows = new ArrayList<>();
            for (int z = 0; z < SIZE; z++) {
                StringBuilder sb = new StringBuilder(SIZE);
                for (int x = 0; x < SIZE; x++) sb.append(get(x, y, z) ? '#' : ' ');
                rows.add(sb.toString());
            }
            layers.add(rows);
        }
        return layers;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof VoxelGrid other && Arrays.equals(bits, other.bits));
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(bits);
    }
}
