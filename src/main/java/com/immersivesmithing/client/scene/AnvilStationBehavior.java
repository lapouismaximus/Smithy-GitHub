package com.immersivesmithing.client.scene;

import com.immersivesmithing.block.entity.SmithingAnvilBlockEntity;
import com.immersivesmithing.registry.ModTags;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.RhythmForging;
import com.immersivesmithing.smithing.VoxelGrid;
import com.immersivesmithing.station.AnvilStation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.pockyl.diegesis.api.client.NodePainter;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.event.SceneEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Клиентская часть сцены наковальни — ковка в ритм (см. {@link RhythmForging}):
 * <ul>
 *   <li>по шкале туда-обратно бегает маркер, проход — секунда; ЛКМ — удар, один за проход;</li>
 *   <li>куда придётся удар, решает сервер: молот сам висит над подсвеченной полосой заготовки и идёт вдоль неё;</li>
 *   <li>зону шкалы (зелёная / жёлтая / красная) клиент отправляет серверу вместе с ударом.</li>
 * </ul>
 * Щётка и веник по-прежнему работают под курсором.
 */
public class AnvilStationBehavior implements StationBehavior {
    private static final float SURFACE = 12.0F;
    /** Размер вокселя и угол сетки в пикселях сцены (см. AnvilGeometry). */
    static final float VPX = (float) (AnvilGeometry.VOXEL * 16), OPX = (float) (AnvilGeometry.ORIGIN * 16);
    /** Длительности фаз удара, сек. */
    private static final float SWING_DOWN = 0.1F, BOUNCE = 0.14F, SWING_UP = 0.24F;
    private static final float SWING_TOTAL = SWING_DOWN + BOUNCE + SWING_UP;
    /**
     * Замах — небольшой: молот не поднимается к камере. В покое он висит сбоку от места удара (REST_OFFSET — смещение
     * бойка REST_OFFSET, пиксели сцены: вправо, чуть выше и от камеры), с него и бьёт — подлетает к точке и опускается.
     */
    private static final float RAISED_ANGLE = 18.0F, RAISED_LIFT = 2.0F;
    private static final Vector3f REST_OFFSET = new Vector3f(-4.0F, 1.0F, 1.5F); // −X — вправо по экрану, +Z — от камеры
    /** Отскок от заготовки: на сколько градусов и пикселей молот подпрыгивает после удара. */
    private static final float BOUNCE_ANGLE = 13.0F, BOUNCE_LIFT = 0.9F;
    /**
     * Где молот «в руке» между ударами (пиксели сцены): правее наковальни (−X — правая сторона
     * экрана) и ближе к камере — в нижнем правом углу кадра, как инструмент в руке.
     */
    private static final Vector3f REST = new Vector3f(5.5F, 15.2F, 4.6F);

    /** Цель удара; sx, sz — в какую сторону от центра вокселя курсор (туда растёт область бойка). */
    public record Target(int x, int z, int height, Direction push, int sx, int sz) {}

    /** Чем работаем в сцене: молот (из руки), щётка или веник (из инвентаря) — панель внизу. */
    public enum Tool {
        HAMMER, BRUSH, BROOM;

        /** Предмет этого инструмента у игрока (рука, затем инвентарь) или пусто. */
        public ItemStack find(LocalPlayer player) {
            return switch (this) {
                case HAMMER -> player.getMainHandItem().is(ModTags.HAMMERS) ? player.getMainHandItem() : ItemStack.EMPTY;
                case BRUSH -> com.immersivesmithing.station.AnvilStationLogic.findInInventory(player,
                        s -> s.is(com.immersivesmithing.registry.ModItems.WIRE_BRUSH.get()));
                case BROOM -> com.immersivesmithing.station.AnvilStationLogic.findInInventory(player,
                        s -> s.getItem() instanceof com.immersivesmithing.item.BroomItem);
            };
        }
    }

    private Tool tool = Tool.HAMMER;
    /** Щётка и веник: как часто проход/взмах (сек) и время с последнего. */
    private static final float BRUSH_INTERVAL = 0.6F, SWEEP_INTERVAL = 0.5F;
    /** Мах веником (один мах на взмах SWEEP_INTERVAL): доля протяжки по поверхности и размах в пикселях сцены. */
    private static final float SWEEP_DRAG = 0.62F, SWEEP_REACH = 2.5F;
    private float sinceUse = 10.0F, sinceFx;
    /** Куда сейчас смотрит веник (пиксели сцены). */
    @Nullable private Vector3f sweepAt;

    @Nullable private static AnvilStationBehavior active;

    private final StationView view;
    private final AnvilOverlay forgingHud = new AnvilOverlay(this, false);
    /** Идёт этап выбора формы (открыт модальный оверлей). */
    private boolean selecting;
    @Nullable private Target target;
    private boolean held;
    private float sinceStrike = 10.0F;
    private float time;

    /** Сглаженная позиция головы молота (пиксели сцены). */
    private final Vector3f hammerPos = new Vector3f(8, 16, 8);
    private boolean hammerPlaced;
    /** Где губки клещей (в клетках сетки): плавно следуют за краевым пикселем металла. */
    private final Vector3f tongsAt = new Vector3f();
    private boolean tongsPlaced;

    // ---- ритм ----
    /** Время шкалы, сек (маркер — {@link RhythmForging#marker}). */
    private float beat;
    /** Проход маркера, в который уже ударили (за проход — один удар). */
    private int spentSweep = Integer.MIN_VALUE;
    /** Чем кончился последний удар (для подсказки под шкалой) и сколько секунд назад. */
    @Nullable private RhythmForging.Zone lastZone;
    private float sinceFeedback = 10.0F;
    /** Куда бьёт молот при промахе (по наковальне рядом с металлом), пиксели сцены. */
    @Nullable private Vector3f missPoint;

    public AnvilStationBehavior(StationView view) {
        this.view = view;
    }

    // ---------- Жизненный цикл ----------

    private final Painter painter = new Painter();

    @Override
    public void onSceneReady(StationView view) {
        view.node(AnvilScene.NODE_FX).ifPresent(node -> node.setPainter(painter));
    }

    /**
     * Инструменты сцены (молот, щётка, веник, клещи с рукой) — из рендерера наковальни, после заготовки.
     * pose — локальные координаты наковальни (доли блока, FACING = NORTH), как у рендерера.
     */
    public static void renderInWorld(net.minecraft.core.BlockPos pos, PoseStack pose, MultiBufferSource buffers, int light) {
        AnvilStationBehavior b = active;
        if (b == null || b.selecting || !b.view.isFocused() || !b.view.pos().equals(pos)) return;
        pose.pushPose();
        pose.scale(1 / 16.0F, 1 / 16.0F, 1 / 16.0F); // дальше — пиксели, как в сцене
        b.painter.paintTools(pose, buffers, light);
        pose.popPose();
    }

    @Override
    public void onOpen(StationView view) {
        // подойти к рабочей (лицевой, длинной) стороне наковальни
        StationApproach.start(view.pos(), view.facing(), net.minecraft.world.phys.Vec3.ZERO);
        held = false;
        hammerPlaced = false;
        tool = Tool.HAMMER;
        active = this;
        SmithingAnvilBlockEntity anvil = anvil();
        // нетронутая заготовка или форма не выбрана — начинаем с выбора формы, иначе — сразу с ковки
        if (anvil == null || !anvil.isModified() || anvil.getTargetRecipe().isEmpty()) openSelection();
        else selecting = false;
    }

    @Override
    public void onClose(StationView view) {
        StationApproach.stop();
        com.immersivesmithing.client.StationPose.sendNone(view.pos());
        held = false;
        target = null;
        selecting = false;
        if (active == this) active = null;
    }

    @Override
    public void frame(StationView view, float delta) {
        time += delta;
        sinceStrike += delta;
        beat += delta;
        sinceFeedback += delta;
        if (selecting) {
            held = false;
            target = null;
            sendPose(false);
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (tool != Tool.HAMMER && (player == null || tool.find(player).isEmpty())) tool = Tool.HAMMER; // кончился
        updateTarget();
        updateHammer(delta);
        updateTongs(delta);
        sendPose(false);
        sinceUse += delta;
        sinceFx += delta;
        switch (tool) {
            case HAMMER -> {} // удар — только по клику, в ритм
            case BRUSH -> frameBrush();
            case BROOM -> frameBroom();
        }
    }

    // ---------- Щётка и веник ----------

    List<Tool> availableTools() {
        LocalPlayer player = Minecraft.getInstance().player;
        List<Tool> out = new ArrayList<>();
        if (player == null) return out;
        for (Tool t : Tool.values()) if (!t.find(player).isEmpty()) out.add(t);
        return out;
    }

    Tool tool() {
        return tool;
    }

    void selectTool(Tool tool) {
        this.tool = tool;
        held = false;
        sinceUse = 10.0F;
    }

    /** Щётка ходит по заготовке под курсором; пока зажата ЛКМ — проходы с мелкими искрами. */
    private void frameBrush() {
        if (!held || target == null) return;
        if (sinceFx >= 0.08F) {
            sinceFx = 0;
            spark(hammerPos, 0.06);
        }
        if (sinceUse >= BRUSH_INTERVAL) {
            sinceUse = 0;
            view.sendAction(AnvilStation.ACTION_BRUSH, new CompoundTag());
        }
    }

    /** Веник метёт поверхность наковальни под курсором; пылит, как дым костра. */
    private void frameBroom() {
        sweepAt = onAnvilSurface(view.cursorOn(SURFACE).orElse(null), sweepAt);
        if (!held) return;
        SmithingAnvilBlockEntity anvil = anvil();
        // чистая наковальня — метёлка ходит, но не пылит
        if (sinceFx >= 0.15F && anvil != null && anvil.getDebris() > 0) {
            sinceFx = 0;
            Vec3 w = view.toWorld(sweepAt.x, sweepAt.y, sweepAt.z);
            var level = view.level();
            level.addAlwaysVisibleParticle(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE, true,
                    w.x + (level.random.nextDouble() - 0.5) * 0.15, w.y + 0.03, w.z + (level.random.nextDouble() - 0.5) * 0.15,
                    (level.random.nextDouble() - 0.5) * 0.03, 0.012, (level.random.nextDouble() - 0.5) * 0.03);
        }
        if (sinceUse >= SWEEP_INTERVAL) {
            sinceUse = 0;
            view.sendAction(AnvilStation.ACTION_SWEEP, new CompoundTag());
        }
    }

    /** Мелкая искорка в точке сцены (пиксели). */
    private void spark(Vector3f at, double speed) {
        Vec3 w = view.toWorld(at.x, at.y, at.z);
        var level = view.level();
        SmithingAnvilBlockEntity anvil = anvil();
        level.addParticle(anvil == null ? com.immersivesmithing.registry.ModParticles.SPARK.get()
                        : com.immersivesmithing.registry.ModParticles.spark(anvil.getAlloy()), w.x, w.y, w.z,
                (level.random.nextDouble() - 0.5) * speed, 0.02 + level.random.nextDouble() * 0.03,
                (level.random.nextDouble() - 0.5) * speed);
    }

    @Override
    public void onEvent(StationView view, SceneEvent event) {
        if (selecting) return;
        if (event instanceof SceneEvent.Stroke stroke && AnvilScene.NODE_WORK.equals(stroke.node())
                && stroke.button() == 0) {
            switch (stroke.phase()) {
                case START -> {
                    held = true;
                    tryStrike();
                }
                case END -> held = false;
                default -> {}
            }
        }
    }

    // ---------- Этапы: выбор формы ↔ ковка ----------

    /** Сцена, открытая сейчас у этого игрока (у клиента она одна). */
    @Nullable
    static AnvilStationBehavior active() {
        return active;
    }

    /** Открыта ли сейчас сцена наковальни (любая). */
    public static boolean isOpen() {
        AnvilStationBehavior b = active;
        return b != null && b.view.isFocused();
    }

    /** Открыта ли сейчас сцена наковальни в этой позиции (выбор формы или ковка). */
    public static boolean isOpenAt(net.minecraft.core.BlockPos pos) {
        AnvilStationBehavior b = active;
        return b != null && b.view.isFocused() && b.view.pos().equals(pos);
    }

    boolean isForging() {
        return !selecting;
    }

    AnvilOverlay hud() {
        return forgingHud;
    }

    /** Назад к выбору формы: модальный оверлей Diegesis, пока он открыт — сцена не бьёт. */
    void openSelection() {
        selecting = true;
        held = false;
        view.showOverlay(new AnvilOverlay(this, true));
    }

    /** Оверлей выбора закрыт (кнопка «Ковать» или Esc) — начинаем ковку. */
    void selectionClosed() {
        if (active != this) return;
        selecting = false;
        hammerPlaced = false;
        sinceStrike = 10.0F;
    }

    void selectTarget(ResourceLocation id) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id.toString());
        view.sendAction(AnvilStation.ACTION_TARGET, tag);
    }

    // ---------- Доступ для оверлея ----------

    @Nullable
    SmithingAnvilBlockEntity anvil() {
        return view.level().getBlockEntity(view.pos()) instanceof SmithingAnvilBlockEntity a ? a : null;
    }

    // ---------- Ритм: для шкалы в оверлее ----------

    float marker() {
        return RhythmForging.marker(beat);
    }

    /** В этот проход маркера уже ударили — ждать следующего. */
    boolean sweepSpent() {
        return RhythmForging.sweep(beat) == spentSweep;
    }

    @Nullable
    RhythmForging.Zone lastZone() {
        return lastZone;
    }

    float sinceFeedback() {
        return sinceFeedback;
    }

    /** Полоса следующего удара: с сервера, а пока он её не прислал — по тем же правилам здесь. */
    int strikeStrip(SmithingAnvilBlockEntity anvil) {
        int strip = anvil.getStrikeStrip();
        if (strip >= 0 || anvil.getMetal() == null) return strip;
        return anvil.getTargetCells().map(c -> com.immersivesmithing.smithing.Stretch.next(anvil.getMetal(), c, -1, 1)[0]).orElse(-1);
    }

    /** {minX, minZ, maxX, maxZ, top} металла в полосе следующего удара, или null. */
    @Nullable
    private int[] stripBounds() {
        SmithingAnvilBlockEntity anvil = anvil();
        com.immersivesmithing.smithing.Metal metal = anvil == null ? null : anvil.getMetal();
        if (metal == null) return null;
        // сварочный пакет: удар всегда в середину пакета — кольцо и молот там
        if (anvil.isPlateForging()) {
            int[] spot = anvil.plateSpot();
            return spot == null ? null : new int[]{spot[0], spot[1], spot[2], spot[3], 1};
        }
        int strip = strikeStrip(anvil);
        if (strip < 0) return null;
        int[] b = {99, 99, -1, -1, 0};
        // сперва металл самой полосы; если в ней пусто (рост идёт из соседней колонки под пятном молота) — металл
        // под всем пятном молота, иначе кольцо и молот пропадали бы на таких ударах
        for (int pass = 0; pass < 2 && b[2] < 0; pass++) {
            for (var p : metal.pixels()) {
                int x = Mth.clamp(p.cellX(), 0, 15), z = Mth.clamp(p.cellZ(), 0, 15);
                boolean in = pass == 0 ? com.immersivesmithing.smithing.Stretch.strip(p) == strip
                        : x >= strip * com.immersivesmithing.smithing.Stretch.STRIP - 1
                        && x <= strip * com.immersivesmithing.smithing.Stretch.STRIP + com.immersivesmithing.smithing.Stretch.STRIP;
                if (!in) continue;
                b[0] = Math.min(b[0], x);
                b[1] = Math.min(b[1], z);
                b[2] = Math.max(b[2], x);
                b[3] = Math.max(b[3], z);
                b[4] = 1; // металл однослойный
            }
        }
        return b[2] < 0 ? null : b;
    }

    // ---------- Поиск цели (щётка — под курсором) ----------

    private void updateTarget() {
        target = null;
        SmithingAnvilBlockEntity anvil = anvil();
        com.immersivesmithing.smithing.Metal metal = anvil == null ? null : anvil.getMetal();
        if (metal == null) return;
        // металл однослойный: курсор на плоскости его верха, клетка под курсором должна быть занята
        Optional<Vector3f> point = view.cursorOn(SURFACE + VPX);
        if (point.isEmpty()) return;
        Vector3f p = point.get();
        float vx = (p.x - OPX) / VPX, vz = (p.z - OPX) / VPX;
        int x = Mth.floor(vx), z = Mth.floor(vz);
        if (!VoxelGrid.inBounds(x, z)) return;
        for (var px : metal.pixels()) {
            if (px.cellX() == x && px.cellZ() == z) {
                float dx = vx - (x + 0.5F), dz = vz - (z + 0.5F);
                target = new Target(x, z, 1, pushDirection(dx, dz), dx >= 0 ? 1 : -1, dz >= 0 ? 1 : -1);
                return;
            }
        }
    }

    /** К какому краю вокселя ближе курсор — туда и толкаем металл. */
    private static Direction pushDirection(float dx, float dz) {
        if (Math.abs(dx) >= Math.abs(dz)) return dx >= 0 ? Direction.EAST : Direction.WEST;
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    // ---------- Удар ----------

    /**
     * ЛКМ молотом: зона, в которой сейчас маркер, уходит на сервер. За один проход маркера — один удар
     * (60 в минуту), повторное нажатие в тот же проход ничего не делает.
     */
    /** Когда последний раз подсказали про окалину (чтобы не мигала на каждый щелчок), мс. */
    private long lastScaledHint;

    private void tryStrike() {
        LocalPlayer player = Minecraft.getInstance().player;
        SmithingAnvilBlockEntity anvil = anvil();
        if (tool != Tool.HAMMER || player == null || anvil == null || anvil.getMetal() == null) return;
        // засыпано окалиной — молот не замахивается (табличка подсказывает подмести)
        if (anvil.getTargetRecipe().isEmpty() || sweepSpent() || anvil.isDirty()) return;
        // заготовка в окалине — молот не опускается на неё: сперва щётка
        if (anvil.getScale() > 0) {
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastScaledHint > 1500) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.immersivesmithing.scaled"), true);
                lastScaledHint = nowMs;
            }
            return;
        }
        ItemStack hammer = player.getMainHandItem();
        if (!hammer.is(ModTags.HAMMERS) || player.getCooldowns().isOnCooldown(hammer.getItem())) return;

        RhythmForging.Zone zone = RhythmForging.zoneAt(marker(), anvil.getForgeTemperature());
        CompoundTag tag = new CompoundTag();
        tag.putInt("zone", zone.ordinal());
        view.sendAction(AnvilStation.ACTION_STRIKE, tag);
        sendPose(true); // другие игроки видят удар в тот же миг
        spentSweep = RhythmForging.sweep(beat);
        sinceStrike = 0;
        lastZone = zone;
        sinceFeedback = 0;
        missPoint = zone == RhythmForging.Zone.RED ? missPoint() : null;
    }

    /** Мимо: по наковальне сбоку от металла полосы (ближе к игроку, если там есть место). */
    @Nullable
    private Vector3f missPoint() {
        int[] b = stripBounds();
        if (b == null) return null;
        float x = OPX + ((b[0] + b[2]) / 2.0F + 0.5F) * VPX;
        float near = OPX + (b[3] + 2.5F) * VPX, far = OPX + (b[1] - 1.5F) * VPX;
        float z = near <= TOP_Z1 ? near : far >= TOP_Z0 ? far : TOP_Z1;
        return new Vector3f(Mth.clamp(x, TOP_X0, TOP_X1), SURFACE, z);
    }


    // ---------- Молот ----------

    /** Рабочая поверхность наковальни, пиксели сцены (FACING = NORTH): X 1..15, Z 4..12. */
    private static final float TOP_X0 = 1.5F, TOP_X1 = 14.5F, TOP_Z0 = 4.5F, TOP_Z1 = 11.5F;

    /** Точка курсора, прижатая к поверхности наковальни; нет курсора — прежняя точка или центр. */
    private static Vector3f onAnvilSurface(@Nullable Vector3f cursor, @Nullable Vector3f previous) {
        if (cursor == null) return previous != null ? new Vector3f(previous) : new Vector3f(8, SURFACE, 8);
        return new Vector3f(Mth.clamp(cursor.x, TOP_X0, TOP_X1), SURFACE, Mth.clamp(cursor.z, TOP_Z0, TOP_Z1));
    }

    /**
     * Поза кузнеца для других игроков: куда бьёт молот (мир) и за что держат клещи; strike — удар.
     * Пока выбирают форму, молот просто занесён над центром наковальни.
     */
    private void sendPose(boolean strike) {
        Vec3 a = view.toWorld(hammerPos.x, hammerPos.y, hammerPos.z);
        Vec3 b = tongsPlaced
                ? view.toWorld(OPX + (tongsAt.x + 0.5F) * VPX, SURFACE + VPX * 0.5F, OPX + (tongsAt.z + 0.5F) * VPX)
                : a;
        com.immersivesmithing.client.StationPose.send(com.immersivesmithing.network.StationPosePacket.ANVIL, view.pos(),
                0, new Vector3f((float) a.x, (float) a.y, (float) a.z), new Vector3f((float) b.x, (float) b.y, (float) b.z),
                strike);
    }

    /** Губки клещей идут за пикселем, за который держат (он тянется вместе с металлом). */
    private void updateTongs(float delta) {
        SmithingAnvilBlockEntity anvil = anvil();
        com.immersivesmithing.smithing.Metal metal = anvil == null ? null : anvil.getMetal();
        if (metal == null) {
            tongsPlaced = false;
            return;
        }
        int id = com.immersivesmithing.smithing.Stretch.holdId(metal, anvil.getTargetCells().orElse(null));
        for (var p : metal.pixels()) {
            if (p.id() != id) continue;
            Vector3f want = new Vector3f(p.x() / (float) com.immersivesmithing.smithing.Metal.SUB, 0,
                    p.z() / (float) com.immersivesmithing.smithing.Metal.SUB);
            if (!tongsPlaced) {
                tongsAt.set(want);
                tongsPlaced = true;
            } else {
                tongsAt.lerp(want, Math.min(1, delta * 10));
            }
            return;
        }
    }

    private void updateHammer(float delta) {
        Vector3f want;
        int[] strip = tool == Tool.HAMMER ? stripBounds() : null;
        if (tool == Tool.HAMMER && missPoint != null && sinceStrike < SWING_TOTAL) {
            want = new Vector3f(missPoint); // промах — по наковальне
        } else if (strip != null) {
            // молот сам ходит над полосой следующего удара
            want = new Vector3f(OPX + ((strip[0] + strip[2]) / 2.0F + 0.5F) * VPX, SURFACE + strip[4] * VPX,
                    OPX + ((strip[1] + strip[3]) / 2.0F + 0.5F) * VPX);
        } else if (target != null) {
            want = new Vector3f(OPX + (target.x() + 0.5F) * VPX, SURFACE + target.height() * VPX,
                    OPX + (target.z() + 0.5F) * VPX);
        } else {
            // не над заготовкой — по поверхности наковальни под курсором; курсор ушёл с неё — остаёмся на краю
            want = onAnvilSurface(view.cursorOn(SURFACE).orElse(null), hammerPlaced ? hammerPos : null);
        }
        if (!hammerPlaced) {
            hammerPos.set(want);
            hammerPlaced = true;
        } else {
            hammerPos.lerp(want, Math.min(1.0F, delta * 20.0F));
        }
    }

    /**
     * Поза молота для текущего момента: {угол замаха, подъём, k}, где k — насколько молот у заготовки
     * (0 — лежит в руке справа, 1 — боёк в точке удара). В покое молот держится сбоку и не закрывает
     * заготовку; к ней он летит только на время удара.
     */
    private float[] hammerPose() {
        float t = sinceStrike;
        float idleBob = Mth.sin(time * 2.5F) * 0.3F;
        if (t < SWING_DOWN) {
            float k = t / SWING_DOWN;
            k = k * k; // ускоряется к удару
            return new float[]{Mth.lerp(k, RAISED_ANGLE, -4.0F), Mth.lerp(k, RAISED_LIFT, 0.0F), k};
        }
        if (t < SWING_DOWN + BOUNCE) {
            // отскок: молот подпрыгивает от металла и снова касается его
            float kb = (t - SWING_DOWN) / BOUNCE;
            float b = Mth.sin(kb * Mth.PI);
            return new float[]{-4.0F + BOUNCE_ANGLE * b, BOUNCE_LIFT * b, 1.0F};
        }
        if (t < SWING_TOTAL) {
            float k = (t - SWING_DOWN - BOUNCE) / SWING_UP;
            k = 1.0F - (1.0F - k) * (1.0F - k); // плавно тормозит на возврате
            return new float[]{Mth.lerp(k, -4.0F, RAISED_ANGLE), Mth.lerp(k, 0.0F, RAISED_LIFT) + idleBob * k, 1.0F - k};
        }
        return new float[]{RAISED_ANGLE, RAISED_LIFT + idleBob, 0.0F};
    }

    // ---------- Отрисовка ----------

    private class Painter implements NodePainter {
        /** Размер предмета-молота в сцене, пиксели (обычный предмет — 16). */
        private static final float SIZE = 5.0F;
        /** Размер клещей в сцене, пиксели. */
        private static final float TONGS_SIZE = 9.0F;
        /** Куда смотрят губки (поворот вокруг вертикали, градусы: 90 — на −X сцены) и подъём ручек. */
        private static final float TONGS_YAW = 115.0F, TONGS_LIFT = 10.0F;

        @Override
        public void paint(PoseStack pose, MultiBufferSource buffers, int light) {
            // Diegesis рисует узлы и в мире, когда сцена не открыта, — молот и рамки нужны только в сцене
            // рамки полосы удара больше нет — куда бить, показывает сам молот над заготовкой;
            // молот / щётка / веник, клещи и рука рисует рендерер наковальни (renderInWorld) — после заготовки,
            // с общей глубиной; слой сцены рисуется раньше, и заготовка перекрывала инструменты
        }

        void paintTools(PoseStack pose, MultiBufferSource buffers, int light) {
            if (tool == Tool.HAMMER) renderRing(pose, buffers);
            if (tool == Tool.HAMMER) renderHammer(pose, buffers, light);
            else renderHandTool(pose, buffers, light);
            renderTongs(pose, buffers, light);
        }

        /** Радиус кольца: самый большой у края шкалы, самый маленький — во всей зелёной зоне (пиксели сцены). */
        private static final float RING_MAX = 3.0F, RING_MIN = 1.0F;

        /**
         * Индикатор удара вместо шкалы: кольцо в плоскости заготовки над полосой следующего удара. Пока маркер идёт
         * к середине, кольцо плавно сужается; в зелёной зоне оно сжато до предела и горит зелёным, в жёлтой — жёлтым,
         * в красной — красным. В этот проход уже ударили — кольцо тусклое; металл остыл или в окалине — серое.
         */
        private void renderRing(PoseStack pose, MultiBufferSource buffers) {
            SmithingAnvilBlockEntity anvil = anvil();
            int[] b = stripBounds();
            // засыпано окалиной — ковать нельзя, индикатора нет (вместо него табличка «подметите», DirtyHint)
            if (anvil == null || b == null || anvil.getTargetRecipe().isEmpty() || anvil.isDirty()) return;
            float temperature = anvil.getForgeTemperature(); // зоны — по шкале своего металла
            float marker = marker();
            float green = RhythmForging.greenHalf(temperature);
            float d = Math.abs(marker - 0.5F);
            float k = Mth.clamp((d - green) / (0.5F - green), 0, 1);
            k = k * k * (3 - 2 * k); // плавно у краёв
            float radius = Mth.lerp(k, RING_MIN, RING_MAX);
            RhythmForging.Zone zone = RhythmForging.zoneAt(marker, temperature);
            boolean live = anvil.canForge() && anvil.getScale() == 0;
            float[] c = !live ? new float[]{0.45F, 0.45F, 0.45F}
                    : switch (zone) {
                        case GREEN -> new float[]{0.25F, 1.0F, 0.3F};
                        case YELLOW -> new float[]{1.0F, 0.8F, 0.2F};
                        case RED -> new float[]{1.0F, 0.3F, 0.22F};
                    };
            float a = sweepSpent() ? 0.25F : zone == RhythmForging.Zone.GREEN && live ? 1.0F : 0.7F;
            float cx = OPX + ((b[0] + b[2]) / 2.0F + 0.5F) * VPX;
            float cz = OPX + ((b[1] + b[3]) / 2.0F + 0.5F) * VPX;
            float y = SURFACE + b[4] * VPX + 0.06F;
            VertexConsumer vc = buffers.getBuffer(com.immersivesmithing.compat.IrisCompat.ringType());
            ringUv = com.immersivesmithing.compat.IrisCompat.shadersOn() ? com.immersivesmithing.compat.IrisCompat.whiteUv() : null;
            PoseStack.Pose p = pose.last();
            boolean glow = zone == RhythmForging.Zone.GREEN && live && !sweepSpent();
            // пиксельная рамка-прицел: четыре уголка толщиной в пиксель сетки, сжимается целыми пикселями
            float h = Math.max(2, Math.round(radius / VPX)) * VPX;
            float tk = VPX * 0.5F, len = Math.max(2 * VPX, Math.round(h * 0.5F / VPX) * VPX);
            // тонкие уголки цвета зоны
            corners(vc, p, cx, cz, h, tk, len, y, c, a);
        }

        /** Четыре уголка квадрата с полустороной h вокруг (cx, cz): плечи длиной len, толщиной tk. */
        private void corners(VertexConsumer vc, PoseStack.Pose p, float cx, float cz, float h, float tk, float len,
                             float y, float[] c, float a) {
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sz = -1; sz <= 1; sz += 2) {
                    float ox = cx + sx * h, oz = cz + sz * h;
                    rect(vc, p, ox, oz, ox - sx * len, oz - sz * tk, y, c, a);           // плечо вдоль X (с углом)
                    rect(vc, p, ox, oz - sz * tk, ox - sx * tk, oz - sz * len, y, c, a); // плечо вдоль Z
                }
            }
        }

        private void rect(VertexConsumer vc, PoseStack.Pose p, float x0, float z0, float x1, float z1, float y,
                          float[] c, float a) {
            float ax = Math.min(x0, x1), bx = Math.max(x0, x1), az = Math.min(z0, z1), bz = Math.max(z0, z1);
            ringQuad(vc, p, ax, az, bx, az, bx, bz, ax, bz, y, c, a);
        }

        /** UV белого текселя для кольца при шейдерах Iris (null — без шейдеров). */
        @Nullable private float[] ringUv;

        /** Четырёхугольник кольца в горизонтальной плоскости, с обеих сторон (без отсечения). */
        private void ringQuad(VertexConsumer vc, PoseStack.Pose p, float x0, float z0, float x1, float z1,
                              float x2, float z2, float x3, float z3, float y, float[] c, float a) {
            float[][] q = {{x0, z0}, {x1, z1}, {x2, z2}, {x3, z3}};
            for (int i = 0; i < 4; i++) {
                com.immersivesmithing.compat.IrisCompat.glowVertex(vc, p, q[i][0], y, q[i][1], c[0], c[1], c[2], a, ringUv);
            }
            for (int i = 3; i >= 0; i--) {
                com.immersivesmithing.compat.IrisCompat.glowVertex(vc, p, q[i][0], y, q[i][1], c[0], c[1], c[2], a, ringUv);
            }
        }

        /**
         * Щётка или веник в правой руке. Щётка — рукоятью к игроку, щетиной вниз на точку под курсором;
         * пока зажата ЛКМ, ходит из стороны в сторону. Веник — ручкой вверх к руке, метёлкой на наковальне,
         * широко метёт.
         */
        private void renderHandTool(PoseStack pose, MultiBufferSource buffers, int light) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) return;
            ItemStack stack = tool.find(mc.player);
            if (stack.isEmpty()) return;
            boolean brush = tool == Tool.BRUSH;
            Vector3f at = brush ? hammerPos : sweepAt;
            if (at == null) at = hammerPos;
            if (brush) {
                float sway = held ? Mth.sin(time * 16.0F) : 0;
                Vector3f contact = new Vector3f(at.x + sway * 1.2F, at.y + 0.15F, at.z);
                // иконка щётки: рукоять (2, 14) → головка (10, 5), щетина — по верхне-левому краю головки
                renderHeld(pose, buffers, light, stack, 6.0F, contact, ip(9, 3), ip(2, 13),
                        new float[]{8, 9}, new float[]{-1, 1},
                        new Vector3f(0.6F, 0, 1), new Vector3f(0, -1, 0), 0, new Vector3f(0.6F, -0.4F, 1));
            } else {
                // мах веником: метёлка тянется по поверхности вправо по экрану (−X), обратно — быстро и над поверхностью.
                // Угол веника постоянный: ручка отклонена назад, от камеры (раньше смотрела на игрока и на махах
                // качалась — длинная ручка влезала в камеру). Метёлка всё время в точке contact, вращения вокруг
                // хвата нет — ворс не отрывается от наковальни при протяжке.
                float stroke = 0, lift = 0;
                if (held) {
                    // фаза — от последнего взмаха: каждый мах совпадает с одним проходом веника
                    float t = Math.min(0.999F, sinceUse / SWEEP_INTERVAL);
                    if (t < SWEEP_DRAG) {
                        float s = t / SWEEP_DRAG;
                        stroke = SWEEP_REACH * (1 - 2 * s * s * (3 - 2 * s));
                    } else {
                        float s = (t - SWEEP_DRAG) / (1 - SWEEP_DRAG);
                        stroke = SWEEP_REACH * (-1 + 2 * s * s * (3 - 2 * s));
                        lift = Mth.sin(s * Mth.PI) * 1.2F;
                    }
                }
                Vector3f contact = new Vector3f(at.x + stroke, at.y + 0.05F + lift, at.z);
                // иконка веника: ручка (2, 13) у руки → метёлка (12, 4) на наковальне; в плоскости — поперёк экрана
                renderHeld(pose, buffers, light, stack, 8.0F, contact, ip(12, 4), ip(2, 13),
                        new float[]{1, 1}, new float[]{1, -1},
                        BROOM_FORWARD, new Vector3f(1, 0, 0), 0,
                        new Vector3f(0.6F, -0.4F, 1));
            }
        }

        /** Направление веника от ручки к метёлке — наклонно, как у щётки: ручка к игроку и вверх, рука тянется вперёд, не к камере. */
        private static final Vector3f BROOM_FORWARD = new Vector3f(0.5F, -0.6F, 1);

        /** Пиксель (u, v) иконки → доли от центра (x вправо, y вверх). */
        private static float[] ip(float u, float v) {
            return new float[]{(u + 0.5F - 8) / 16.0F, (8 - v - 0.5F) / 16.0F};
        }

        /**
         * Предмет в правой руке: точка contactIcon иконки (боёк, щетина, метёлка) — в точке сцены contact,
         * направление иконки forwardIcon (от рукояти к рабочей части) — вдоль forward сцены, второе направление
         * иконки secondIcon — вдоль second (например, «вниз» — боёк и щетина смотрят на металл).
         * Рукоять (gripIcon) держит правая рука, тянущаяся от игрока (toHand). swing — замах вокруг хвата, градусы
         * (положительный поднимает рабочую часть).
         */
        private void renderHeld(PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack, float size,
                                Vector3f contact, float[] contactIcon, float[] gripIcon,
                                float[] forwardIcon, float[] secondIcon, Vector3f forward, Vector3f second,
                                float swing, Vector3f toHand) {
            renderHeld(pose, buffers, light, stack, size, contact, contactIcon, gripIcon, forwardIcon, secondIcon,
                    forward, second, swing, toHand, 16.0F);
        }

        private void renderHeld(PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack, float size,
                                Vector3f contact, float[] contactIcon, float[] gripIcon,
                                float[] forwardIcon, float[] secondIcon, Vector3f forward, Vector3f second,
                                float swing, Vector3f toHand, float armSize) {
            Minecraft mc = Minecraft.getInstance();
            // ортонормированные базисы: иконки (a) и сцены (b), поворот M переводит a → b
            Vector3f a1 = new Vector3f(forwardIcon[0], forwardIcon[1], 0).normalize();
            Vector3f a2 = new Vector3f(secondIcon[0], secondIcon[1], 0);
            a2.sub(new Vector3f(a1).mul(a2.dot(a1))).normalize();
            Vector3f a3 = new Vector3f(a1).cross(a2);
            Vector3f b1 = new Vector3f(forward).normalize();
            Vector3f b2 = new Vector3f(second);
            b2.sub(new Vector3f(b1).mul(b2.dot(b1))).normalize();
            Vector3f b3 = new Vector3f(b1).cross(b2);
            org.joml.Matrix3f a = new org.joml.Matrix3f(a1, a2, a3);
            org.joml.Matrix3f m = new org.joml.Matrix3f(b1, b2, b3).mul(a.transpose(new org.joml.Matrix3f()));
            // где рукоять при таком положении
            Vector3f grip = new Vector3f(gripIcon[0] - contactIcon[0], gripIcon[1] - contactIcon[1], 0).mul(size);
            m.transform(grip);
            grip.add(contact);

            pose.pushPose();
            pose.translate(grip.x, grip.y, grip.z);
            // замах вокруг хвата: поворот вокруг b3 положительным углом опускает рабочую часть — поднимаем отрицательным
            if (swing != 0) pose.mulPose(new org.joml.Quaternionf().rotationAxis(-swing * Mth.DEG_TO_RAD, b3.x, b3.y, b3.z));
            pose.mulPose(new org.joml.Quaternionf().setFromNormalized(m));
            pose.scale(size, size, size);
            pose.translate(-gripIcon[0], -gripIcon[1], 0);
            mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                    pose, buffers, mc.level, 0);
            pose.popPose();
            com.immersivesmithing.client.SceneArms.render(pose, buffers, light, true, grip, toHand, armSize);
        }

        /**
         * Клещи держат металл прямо за край — пиксель, который идёт в крайнюю клетку детали со стороны рукояти;
         * губки плавно следуют за ним, ручки уходят к камере влево, в сторону от молота.
         */
        private void renderTongs(PoseStack pose, MultiBufferSource buffers, int light) {
            Minecraft mc = Minecraft.getInstance();
            SmithingAnvilBlockEntity anvil = anvil();
            if (anvil == null || anvil.getMetal() == null || mc.level == null || !tongsPlaced) return;
            // губки обхватывают крайний пиксель с боков, как тигель: клещи раскрыты ровно на пиксель, плашмя
            float px = OPX + (tongsAt.x + 0.5F) * VPX;
            float py = SURFACE + VPX * 0.5F;
            float pz = OPX + (tongsAt.z + 0.5F) * VPX;
            float k = TONGS_SIZE / 16.0F / com.immersivesmithing.client.TongsCarry.texel(); // пиксель текстуры — как у иконки
            // вперёд (−Z модели, к губкам) — к металлу: на −X сцены, чуть от камеры; ручки к камере и влево
            org.joml.Matrix4f m = new org.joml.Matrix4f().translate(px, py, pz)
                    .rotateY(TONGS_YAW * Mth.DEG_TO_RAD)
                    .rotateX(-TONGS_LIFT * Mth.DEG_TO_RAD) // ручки чуть приподняты — клещи держат на весу
                    .scale(k);
            pose.pushPose();
            pose.mulPose(m);
            Vector3f handles = com.immersivesmithing.client.TongsCarry.renderGripping(pose, buffers, light, VPX * 1.05F / k);
            pose.popPose();
            // левая рука игрока держит клещи за концы ручек (+X сцены — левая сторона экрана, −Z — к камере)
            Vector3f grip = m.transformPosition(handles);
            com.immersivesmithing.client.SceneArms.render(pose, buffers, light, false, grip,
                    new Vector3f(-1.0F, -0.55F, 1.0F), 16.0F);
        }

        private void box(PoseStack pose, VertexConsumer lines, int[] v, float grow, float r, float g, float b, float a) {
            float x0 = OPX + v[0] * VPX, y0 = SURFACE + v[1] * VPX, z0 = OPX + v[2] * VPX;
            float gr = grow * VPX;
            LevelRenderer.renderLineBox(pose, lines,
                    x0 - gr, y0 - gr, z0 - gr,
                    x0 + VPX + gr, y0 + VPX + gr, z0 + VPX + gr,
                    r, g, b, a);
        }

        private void renderHammer(PoseStack pose, MultiBufferSource buffers, int light) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) return;
            ItemStack hammer = mc.player.getMainHandItem();
            if (!hammer.is(ModTags.HAMMERS)) return;

            float[] p = hammerPose();
            // молот в правой руке, как обычный предмет: рукоять уходит к игроку вправо-вниз (не закрывает заготовку),
            // боёк (нижний конец поперечины головки) — над точкой под курсором; удар — замах вокруг хвата и опускание.
            // Иконка молота: рукоять (2, 13) → головка (8, 6), поперечина головки (8, 0) → боёк (13, 8).
            // в покое (k = 0) — сбоку от места удара, к удару (k = 1) — над точкой
            float off = 1 - p[2];
            Vector3f contact = new Vector3f(hammerPos.x + REST_OFFSET.x * off, hammerPos.y + p[1] + REST_OFFSET.y * off,
                    hammerPos.z + REST_OFFSET.z * off);
            // бьёт верхний конец поперечины (8, 0): рабочей стороной к металлу; молот и рука — мельче, чтобы не заслоняли
            renderHeld(pose, buffers, light, hammer, 6.5F, contact, ip(8.5F, 0.5F), ip(2, 13),
                    new float[]{6, 7}, new float[]{-5, 8},
                    new Vector3f(0.6F, 0, 1), new Vector3f(0, -1, 0), p[0], new Vector3f(0.6F, -0.25F, 1), 14.0F);
        }
    }
}
