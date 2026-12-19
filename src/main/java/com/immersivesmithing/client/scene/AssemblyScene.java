package com.immersivesmithing.client.scene;

import com.immersivesmithing.station.AssemblyStation;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.scene.Box;
import com.pockyl.diegesis.api.scene.CameraRig;
import com.pockyl.diegesis.api.scene.GainOptions;
import com.pockyl.diegesis.api.scene.InterfaceOptions;
import com.pockyl.diegesis.api.scene.NodeDefinition;
import com.pockyl.diegesis.api.scene.SceneDefinition;
import org.joml.Vector3f;

/**
 * Сцена верстака сборки. Координаты — пиксели главной половины стола, фронт (сторона игрока) — −Z;
 * вторая половина — справа на экране (X −16..0). Столешница — Y 16. Области стола (см. {@link #zones}):
 * слева направо на экране — рабочая часть, клин / гарда, держак / рукоять, навершие меча.
 */
public final class AssemblyScene {
    public static final String NODE_TABLE = "table";
    public static final float TOP = 16.0F;
    /**
     * Раскладка стола — где какая область, по тому, что собирают: меч (широкий клинок, гарда, рукоять, узкое навершие),
     * инструмент (навершие, клин, держак) или ровно четыре места (броня, пластины, держаки и рукояти).
     */
    public enum Layout { SWORD, TOOL, EVEN, ARMOR }

    /** Области стола {x0, z0, x1, z1} в пикселях сцены, по номеру зоны — для каждой раскладки. */
    private static final float[][] SWORD_ZONES = {
            {1.0F, 2.0F, 15.0F, 14.0F},
            {-4.5F, 4.0F, 0.5F, 12.0F},
            {-12.0F, 3.0F, -5.0F, 13.0F},
            {-15.5F, 5.0F, -12.5F, 11.0F}};
    private static final float[][] TOOL_ZONES = {
            {4.0F, 2.0F, 15.0F, 14.0F},
            {-3.5F, 4.0F, 3.0F, 12.0F},
            {-15.0F, 2.0F, -4.5F, 14.0F},
            {100F, 100F, 100F, 100F}}; // у инструмента четвёртой детали нет
    /** Держаки и рукояти: два места у самой середины стола (крайние в этой раскладке не используются). */
    private static final float[][] EVEN_ZONES = {
            {100F, 100F, 100F, 100F},
            {0.0F, 3.0F, 6.0F, 13.0F},
            {-6.0F, 3.0F, 0.0F, 13.0F},
            {6.0F, 3.0F, 12.0F, 13.0F}};
    /**
     * Броня и пластины: три места — слева пластина, посередине основа брони или флюс / модификатор (зоны 0 и 2 —
     * одно и то же место, вместе они не лежат), справа вторая пластина.
     */
    private static final float[][] ARMOR_ZONES = {
            {-4.5F, 3.0F, 4.5F, 13.0F},
            {6.0F, 3.0F, 15.0F, 13.0F},
            {-4.5F, 3.0F, 4.5F, 13.0F},
            {-15.0F, 3.0F, -6.0F, 13.0F}};
    /** Размер иконки детали на столе, пиксели (у ровной раскладки — обычный, как брошенный предмет). */
    // все детали — в том же масштабе, что на наковальне (пиксель иконки = полпикселя блока)
    private static final float[] SWORD_ICON = {8.0F, 8.0F, 8.0F, 8.0F};
    private static final float[] TOOL_ICON = {8.0F, 8.0F, 8.0F, 8.0F};
    /** Средний слот стола — собранный предмет {x0, z0, x1, z1} и размер его иконки. */
    public static final float[] RESULT_ZONE = {-7.5F, 1.5F, 7.5F, 14.5F};
    /** Обычный размер предмета (как брошенный на землю или на наковальне): пиксель иконки = полпикселя блока. */
    public static final float RESULT_ICON = 8.0F;
    public static final float NATURAL_ICON = 8.0F;
    public static final int ZONE_COUNT = 4;

    public static float[][] zones(Layout layout) {
        return switch (layout) {
            case SWORD -> SWORD_ZONES;
            case TOOL -> TOOL_ZONES;
            case EVEN -> EVEN_ZONES;
            case ARMOR -> ARMOR_ZONES;
        };
    }

    /** Раскладка по тому, что лежит (или только что лежало — анимация), а на пустом столе — по тому, что тянут. */
    public static Layout layout(com.immersivesmithing.block.entity.AssemblyTableBlockEntity table,
                                net.minecraft.world.item.ItemStack dragged) {
        for (int z = 0; z < ZONE_COUNT; z++) {
            net.minecraft.world.item.ItemStack s = table.get(z);
            if (!s.isEmpty()) return layoutOf(s, z);
        }
        for (int z = 0; z < ZONE_COUNT; z++) {
            net.minecraft.world.item.ItemStack s = table.ghost(z);
            if (!s.isEmpty()) return layoutOf(s, z);
        }
        return dragged.isEmpty() ? Layout.SWORD : layoutOf(dragged, -1);
    }

    private static Layout layoutOf(net.minecraft.world.item.ItemStack stack, int zone) {
        var role = com.immersivesmithing.smithing.ToolParts.role(stack);
        if (role == null) return Layout.SWORD;
        if (com.immersivesmithing.smithing.ToolParts.isArmorSystem(role)) return Layout.ARMOR;
        if (com.immersivesmithing.block.entity.AssemblyTableBlockEntity.isHandleCraft(role, zone)) return Layout.EVEN;
        return switch (role) {
            case GUARD, GRIP, POMMEL -> Layout.SWORD;
            case WORKING -> com.immersivesmithing.smithing.ToolParts.isBlade(stack) ? Layout.SWORD : Layout.TOOL;
            default -> Layout.TOOL;
        };
    }

    /** Где лежит деталь области: куда её бросили, а если не бросали — середина её места по раскладке. */
    public static float[] pos(com.immersivesmithing.block.entity.AssemblyTableBlockEntity table, Layout layout, int zone) {
        float[] s = table.spot(zone);
        return s != null ? s : centre(layout, zone);
    }

    /** Где предмет лежит на самом деле — после столкновений ({@link TableCollision}): ни в ком и ни в чём. */
    public static float[] resolved(com.immersivesmithing.block.entity.AssemblyTableBlockEntity table, Layout layout, int zone) {
        float[][] all = TableCollision.resolve(table, layout);
        float[] p = zone >= 0 && zone < all.length ? all[zone] : null;
        return p != null ? p : pos(table, layout, zone);
    }

    /** Предмет под точкой (по его непрозрачным пикселям, с запасом в пиксель; середина — {@code ZONE_COUNT}), −1 — нет. */
    public static int partAt(com.immersivesmithing.block.entity.AssemblyTableBlockEntity table, Layout layout, float x, float z) {
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int zone = 0; zone <= ZONE_COUNT; zone++) {
            net.minecraft.world.item.ItemStack s = table.get(zone);
            if (s.isEmpty()) continue;
            float[] p = resolved(table, layout, zone);
            float size = iconSize(layout, zone);
            boolean[] m = TableCollision.mask(s);
            // пиксель иконки под точкой (и соседние — пальцу нужен запас)
            float fu = (p[0] - x) * 16 / size + 8, fv = 8 - (z - p[1]) * 16 / size;
            for (int v = (int) Math.floor(fv) - 2; v <= (int) Math.floor(fv) + 2; v++) {
                for (int u = (int) Math.floor(fu) - 2; u <= (int) Math.floor(fu) + 2; u++) {
                    if (u < 0 || u > 15 || v < 0 || v > 15 || !m[u + v * 16]) continue;
                    float d = (u + 0.5F - fu) * (u + 0.5F - fu) + (v + 0.5F - fv) * (v + 0.5F - fv);
                    if (d < bestD) {
                        bestD = d;
                        best = zone;
                    }
                }
            }
        }
        return best;
    }

    /**
     * Как деталь лежит, если упала на другие (физика стопки): {высота над столешницей, наклон вокруг X, вокруг Z}.
     * Лежит поверх тех, что легли раньше и накрыты её значком; толщина плоской детали — 1/16 значка;
     * чуть съезжает со склона — наклон от середины опоры к своей середине.
     */
    public static float[] rest(com.immersivesmithing.block.entity.AssemblyTableBlockEntity table, Layout layout, int zone) {
        // предметы больше не ложатся друг на друга — стол раздвигает их (TableCollision); стопки нет
        if (true) return new float[3];
        float[] p = pos(table, layout, zone);
        float size = iconSize(layout, zone);
        float height = 0, tiltX = 0, tiltZ = 0;
        for (int other = 0; other < ZONE_COUNT; other++) {
            if (other == zone || table.get(other).isEmpty() || table.order(other) >= table.order(zone)) continue;
            float[] q = pos(table, layout, other);
            float reach = (size + iconSize(layout, other)) * 0.35F;
            float dx = p[0] - q[0], dz = p[1] - q[1];
            float dist = (float) Math.sqrt(dx * dx + dz * dz);
            if (dist >= reach) continue;
            float top = rest(table, layout, other)[0] + iconSize(layout, other) / 16.0F + 0.05F;
            if (top > height) {
                height = top;
                // чем ближе к краю опоры, тем круче наклон (до ~12°)
                float k = 12.0F * Math.min(1, dist / Math.max(0.01F, reach));
                tiltX = dist > 0.01F ? dz / dist * k : 0;
                tiltZ = dist > 0.01F ? -dx / dist * k : 0;
            }
        }
        return new float[]{height, tiltX, tiltZ};
    }

    /** Середина области стола (зона или {@code ZONE_COUNT} — средний слот): {x, z}. */
    public static float[] centre(Layout layout, int zone) {
        float[] r = zone >= 0 && zone < ZONE_COUNT ? zones(layout)[zone] : RESULT_ZONE;
        return new float[]{(r[0] + r[2]) / 2, (r[1] + r[3]) / 2};
    }

    /** Размер иконки в области стола. */
    public static float iconSize(Layout layout, int zone) {
        if (zone < 0 || zone >= ZONE_COUNT) return RESULT_ICON;
        return switch (layout) {
            case SWORD -> SWORD_ICON[zone];
            case TOOL -> TOOL_ICON[zone];
            case EVEN, ARMOR -> NATURAL_ICON;
        };
    }

    private AssemblyScene() {}

    /**
     * Область под точкой с учётом того, что лежит и что кладут: у брони середина — общее место основы (0) и добавки (2):
     * для флюса / модификатора или если там уже лежит добавка — это зона 2.
     */
    public static int zoneAt(Layout layout, float x, float z, com.immersivesmithing.block.entity.AssemblyTableBlockEntity table,
                             net.minecraft.world.item.ItemStack dragged) {
        int zone = zoneAt(layout, x, z);
        if (layout == Layout.ARMOR && zone == 0) {
            boolean additive = !dragged.isEmpty()
                    ? com.immersivesmithing.smithing.ToolParts.role(dragged) == com.immersivesmithing.smithing.ToolParts.Role.ADDITIVE
                    : table.get(0).isEmpty() && !table.get(2).isEmpty();
            if (additive) return 2;
        }
        return zone;
    }

    /** Номер области под точкой сцены, −1 — мимо. */
    public static int zoneAt(Layout layout, float x, float z) {
        float[][] zs = zones(layout);
        for (int i = 0; i < zs.length; i++) {
            float[] r = zs[i];
            if (x >= r[0] && x <= r[2] && z >= r[1] && z <= r[3]) return i;
        }
        return -1;
    }

    public static void register() {
        SceneDefinition scene = SceneDefinition.builder()
                // камера спереди и сверху над серединой стола (стык двух половин — X 0); сцена всегда
                // привязана к главной половине, с какой стороны ни открой
                .camera(CameraRig.of(new Vector3f(0, 37, -9), new Vector3f(0, 16, 8)).withNeighbors(com.pockyl.diegesis.api.scene.CameraNeighbors.NONE))
                .workPlane(20)
                .gains(GainOptions.OFF)
                .putAway(false)
                .ui(InterfaceOptions.DEFAULT.toBuilder()
                        .hidePlayer(true)
                        .hoverOutline(false, 0xFFFFFFFF)
                        .shadows(false, 0)
                        .build())
                .node(NodeDefinition.builder(NODE_TABLE)
                        .at(0, 16, 8)
                        .collider(new Box(new Vector3f(-16, -1, -8), new Vector3f(16, 2, 8)))
                        .notPickable()
                        .build())
                .build();
        DiegesisClient.registerScene(AssemblyStation.ID, scene);
        DiegesisClient.registerBehavior(AssemblyStation.ID, AssemblyStationBehavior::new);
    }
}
