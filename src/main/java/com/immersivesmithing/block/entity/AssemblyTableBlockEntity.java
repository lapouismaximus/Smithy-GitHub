package com.immersivesmithing.block.entity;

import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModItems;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Scale;
import com.immersivesmithing.smithing.Tempering;
import com.immersivesmithing.smithing.ToolParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Верстак сборки: 4 области стола —
 * 0 рабочая часть (навершие / клинок), 1 клин / гарда, 2 держак / рукоять, 3 навершие меча (только у меча).
 * Инструмент (кирка, топор, лопата, мотыга) = навершие + клин + держак; меч = клинок + гарда + рукоять + навершие.
 * Закалка рабочей части даёт +30 % прочности, гарды и навершия меча — по +5 %, всё складывается.
 * Прогоревший металл, заточки и износ рабочей части тоже учитываются. Инструмент помнит свои детали —
 * его можно разобрать обратно на этом же столе (рабочая часть уносит износ, её чинят на наковальне).
 */
public class AssemblyTableBlockEntity extends BlockEntity {
    public static final int ZONES = 4;
    /** Слот посередине стола: собранный предмет (или инструмент, положенный разобрать). */
    public static final int RESULT = ZONES;
    /** Анимация сборки / разборки, тики. */
    public static final int ANIM_TICKS = 24;
    public static final int ANIM_NONE = 0, ANIM_ASSEMBLE = 1, ANIM_DISASSEMBLE = 2;

    private final NonNullList<ItemStack> parts = NonNullList.withSize(ZONES, ItemStack.EMPTY);
    private ItemStack result = ItemStack.EMPTY;
    /** Что анимируется: при сборке — детали, слетающиеся к середине (по зонам); при разборке — инструмент (RESULT). */
    private final NonNullList<ItemStack> ghosts = NonNullList.withSize(ZONES + 1, ItemStack.EMPTY);
    private int anim = ANIM_NONE;
    private long animStart;

    public AssemblyTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ASSEMBLY_TABLE.get(), pos, state);
    }

    public ItemStack get(int zone) {
        if (zone == RESULT) return result;
        return zone >= 0 && zone < ZONES ? parts.get(zone) : ItemStack.EMPTY;
    }

    public ItemStack getResult() {
        return result;
    }

    /** Нет ни деталей, ни предмета в среднем слоте. */
    public boolean isEmpty() {
        return !hasParts() && result.isEmpty();
    }

    public boolean hasParts() {
        for (ItemStack s : parts) if (!s.isEmpty()) return true;
        return false;
    }

    public int getAnim() {
        return anim;
    }

    public ItemStack ghost(int i) {
        return ghosts.get(i);
    }

    /** Ход анимации 0..1 (1 — закончилась или её нет). */
    public float animProgress(float partialTick) {
        if (anim == ANIM_NONE || level == null) return 1;
        return Math.min(1, (level.getGameTime() - animStart + partialTick) / ANIM_TICKS);
    }

    /** Идёт анимация — со столом ничего не делают. */
    public boolean isBusy() {
        return animProgress(0) < 1;
    }

    private void startAnim(int kind) {
        anim = kind;
        animStart = level == null ? 0 : level.getGameTime();
    }

    /** Почему деталь нельзя положить в эту область; null — можно. */
    @Nullable
    public String refusal(int zone, ItemStack stack) {
        // непрокованную сборную пластину сперва куют на наковальне
        if (com.immersivesmithing.smithing.Blanks.isUnforgedPlate(stack.getItem())) return "assembly_unforged";
        ToolParts.Role role = ToolParts.role(stack);
        if (role == null) return "assembly_not_part";
        if (!result.isEmpty()) return "assembly_result_busy";
        if (!fits(role, zone) || (role == ToolParts.Role.ROD && !rodFits(zone))) return "assembly_wrong_zone";
        if (!get(zone).isEmpty()) return "assembly_occupied";
        if (Scale.of(stack) > 0) return "assembly_scaled";
        if (level != null && Heat.of(stack, level) >= Heat.HOT_TO_TOUCH) return "assembly_hot";
        // броня и пластины не смешиваются с деталями инструментов; обе пластины — одного металла и ступени;
        // изготовление держаков и рукоятей — тоже отдельно
        boolean armor = ToolParts.isArmorSystem(role);
        boolean handle = isHandleCraft(role, zone);
        for (int z = 0; z < ZONES; z++) {
            ItemStack s = parts.get(z);
            if (s.isEmpty()) continue;
            ToolParts.Role other = ToolParts.role(s);
            if (other == null || ToolParts.isArmorSystem(other) != armor) return "assembly_mixed";
            // стержни, обмотка, масло — изготовление держака / рукояти, оно отдельно от сборки
            if (isHandleCraft(other, z) != handle) return "assembly_handle_separate";
            // два стержня держака — одного материала
            if (role == ToolParts.Role.ROD && other == ToolParts.Role.ROD
                    && com.immersivesmithing.smithing.Handles.rodFromItem(s) != com.immersivesmithing.smithing.Handles.rodFromItem(stack)) {
                return "assembly_mixed";
            }
            if (role == ToolParts.Role.PLATE && other == ToolParts.Role.PLATE
                    && (ToolParts.plateMetal(s) != ToolParts.plateMetal(stack) || ToolParts.armorType(s) != ToolParts.armorType(stack))) {
                return "assembly_mixed";
            }
            if (armor && ToolParts.isArmorSystem(other)) {
                // одна деталь брони — одна жидкость: закалённые пластины и основа — в одной
                com.immersivesmithing.smithing.Tempering.Medium a = com.immersivesmithing.smithing.Tempering.liquidOf(stack),
                        b = com.immersivesmithing.smithing.Tempering.liquidOf(s);
                if (a != null && b != null && a != b) return "assembly_liquid_mixed";
                // закалённую пластину не сваривают в усиленную / композитную: она идёт только в броню
                boolean weldStack = role == ToolParts.Role.ADDITIVE, weldOther = other == ToolParts.Role.ADDITIVE;
                if ((weldStack && other == ToolParts.Role.PLATE && com.immersivesmithing.smithing.Tempering.isTempered(s))
                        || (weldOther && role == ToolParts.Role.PLATE && com.immersivesmithing.smithing.Tempering.isTempered(stack))) {
                    return "assembly_tempered_weld";
                }
            }
        }
        if (armor || handle) return null;
        // детали меча и инструмента не смешиваются
        Boolean sword = kind();
        boolean swordPart = role == ToolParts.Role.GUARD || role == ToolParts.Role.GRIP || role == ToolParts.Role.POMMEL
                || (role == ToolParts.Role.WORKING && ToolParts.isBlade(stack));
        if (sword != null && sword != swordPart) return "assembly_mixed";
        return null;
    }

    /** Держаки и рукояти: стержень (1), второй стержень ({@link #CRAFT_SECOND}), обмотка или масло (2). */
    public static final int CRAFT_LEFT = 1, CRAFT_RIGHT = 2;

    /** Стержни — на левое среднее место и рядом (второй стержень держака). */
    public boolean rodFits(int zone) {
        return zone == CRAFT_LEFT || zone == CRAFT_SECOND;
    }

    /** Подходит ли область стола для детали такой роли: пластины — в обе боковые (1 и 3), остальное — в свою. */
    public static boolean fits(ToolParts.Role role, int zone) {
        return switch (role) {
            case PLATE -> zone == 1 || zone == 3;
            // стержни — на средние места (держак — оба, рукоять — левое)
            case ROD -> zone == CRAFT_LEFT || zone == 3;
            // держак и рукоять: в своей области — для инструмента, на левом среднем — чтобы обмотать или промаслить
            case HANDLE, GRIP -> zone == 2 || zone == CRAFT_LEFT;
            default -> role.zone == zone;
        };
    }

    /** Деталь в этой области — часть изготовления держака или рукояти (а не сборки инструмента). */
    public static boolean isHandleCraft(@Nullable ToolParts.Role role, int zone) {
        if (role == null) return false;
        return role == ToolParts.Role.ROD || role == ToolParts.Role.WRAP || role == ToolParts.Role.OIL
                || ((role == ToolParts.Role.HANDLE || role == ToolParts.Role.GRIP) && zone == CRAFT_LEFT);
    }

    // ---------- Держаки и рукояти ----------

    /** Второй стержень держака. */
    public static final int CRAFT_SECOND = 3;

    /**
     * Держаки и рукояти — по тому, что лежит (место на столе — любое):
     * <ul>
     *   <li>два одинаковых стержня — держак; с обмоткой — обмотанный, с ведром масла (у деревянных) — промасленный;</li>
     *   <li>один стержень + обмотка — рукоять меча;</li>
     *   <li>готовый держак или рукоять + обмотка (только необмотанный держак) или ведро масла (только деревянный).</li>
     * </ul>
     * {item, готовый стек или null — не всё на месте}; null — это не изготовление держака.
     */
    @Nullable
    public Object[] handlePlan() {
        if (!get(0).isEmpty()) return null;
        ItemStack left = get(CRAFT_LEFT), right = get(CRAFT_RIGHT), second = get(CRAFT_SECOND);
        if (left.isEmpty() && ToolParts.role(second) == ToolParts.Role.ROD) {
            left = second;
            second = ItemStack.EMPTY;
        }
        ToolParts.Role rl = ToolParts.role(left), rr = ToolParts.role(right);
        boolean oil = rr == ToolParts.Role.OIL, wrapping = rr == ToolParts.Role.WRAP;
        var wood = com.immersivesmithing.smithing.Handles.Rod.WOOD;
        if (rl == ToolParts.Role.ROD) {
            var rod = com.immersivesmithing.smithing.Handles.rodFromItem(left);
            if (!right.isEmpty() && !oil && !wrapping) return null;
            boolean two = ToolParts.role(second) == ToolParts.Role.ROD;
            if (!second.isEmpty() && (!two || com.immersivesmithing.smithing.Handles.rodFromItem(second) != rod)) return null;
            if (two) {
                // держак: два одинаковых стержня; обмотка или масло (только к дереву) — по желанию
                if (oil && rod != wood) return null;
                ItemStack out = new ItemStack(ModItems.TOOL_HANDLE.get());
                var r = oil ? com.immersivesmithing.smithing.Handles.Rod.OILED : rod;
                if (r != wood) out.set(ModDataComponents.HANDLE_ROD.get(), r);
                if (wrapping) out.set(ModDataComponents.GRIP_WRAP.get(), com.immersivesmithing.smithing.Handles.wrapFromItem(right));
                return new Object[]{ModItems.TOOL_HANDLE.get(), out};
            }
            if (wrapping) {
                // рукоять меча: один стержень + обмотка
                ItemStack out = new ItemStack(ModItems.SWORD_GRIP.get());
                var wrap = com.immersivesmithing.smithing.Handles.wrapFromItem(right);
                if (rod != wood) out.set(ModDataComponents.HANDLE_ROD.get(), rod);
                if (wrap != com.immersivesmithing.smithing.Handles.Wrap.LEATHER) out.set(ModDataComponents.GRIP_WRAP.get(), wrap);
                return new Object[]{ModItems.SWORD_GRIP.get(), out};
            }
            return new Object[]{ModItems.TOOL_HANDLE.get(), null};
        }
        if (!second.isEmpty()) return null;        if (rl == ToolParts.Role.HANDLE || rl == ToolParts.Role.GRIP) {
            if (!right.isEmpty() && !oil && !wrapping) return null;
            ItemStack out = null;
            if (oil) {
                if (com.immersivesmithing.smithing.Handles.rodOf(left) != wood) return null;
                out = left.copyWithCount(1);
                out.set(ModDataComponents.HANDLE_ROD.get(), com.immersivesmithing.smithing.Handles.Rod.OILED);
            } else if (wrapping) {
                // обмотать можно держак, ещё не обмотанный (у рукояти меча обмотка уже есть)
                if (rl != ToolParts.Role.HANDLE || left.has(ModDataComponents.GRIP_WRAP.get())) return null;
                out = left.copyWithCount(1);
                out.set(ModDataComponents.GRIP_WRAP.get(), com.immersivesmithing.smithing.Handles.wrapFromItem(right));
            }
            return new Object[]{left.getItem(), out};
        }
        return null;
    }

    /** Готовый держак / рукоять (если всё на месте), иначе пусто. */
    public ItemStack handleResult() {
        Object[] p = handlePlan();
        return p == null || p[1] == null ? ItemStack.EMPTY : (ItemStack) p[1];
    }

    private ItemStack assembleHandle() {
        ItemStack out = handleResult();
        // масло уходит, ведро остаётся — выпадает на стол
        if (get(2).is(ModItems.OIL_BUCKET.get()) && level != null) {
            Block.popResource(level, worldPosition.above(), new ItemStack(Items.BUCKET));
        }
        for (int i = 0; i < ZONES; i++) {
            ghosts.set(i, parts.get(i));
            parts.set(i, ItemStack.EMPTY);
        }
        ghosts.set(RESULT, ItemStack.EMPTY);
        result = out;
        startAnim(ANIM_ASSEMBLE);
        sync();
        return out;
    }

    /** Что собирается: true — меч, false — инструмент, null — пока непонятно (стол пуст). */
    @Nullable
    public Boolean kind() {
        for (ItemStack s : parts) {
            ToolParts.Role role = ToolParts.role(s);
            if (role == null) continue;
            switch (role) {
                case GUARD, GRIP, POMMEL -> {
                    return true;
                }
                case WEDGE, HANDLE -> {
                    return false;
                }
                case WORKING -> {
                    return ToolParts.isBlade(s);
                }
                case ARMOR_BASE, PLATE, ADDITIVE, ROD, WRAP, OIL -> {
                    return false; // броня, пластины, держаки — не меч
                }
            }
        }
        return null;
    }

    public void place(int zone, ItemStack stack) {
        place(zone, stack, Float.NaN, Float.NaN);
    }

    // ---------- Детали лежат где положили ----------

    /** Где деталь лежит на столе {x, z} (пиксели сцены); NaN — на своём месте по раскладке. */
    private final float[][] spots = newSpots();
    /** Когда деталь легла на стол (только клиент, тик мира) — для падения на стол. */
    private final long[] landed = new long[ZONES];

    private static float[][] newSpots() {
        float[][] s = new float[ZONES][];
        for (int i = 0; i < ZONES; i++) s[i] = new float[]{Float.NaN, Float.NaN};
        return s;
    }

    /** Где лежит деталь (пиксели сцены), null — на своём месте по раскладке. */
    @Nullable
    public float[] spot(int zone) {
        if (zone == RESULT) return Float.isNaN(resultSpot[0]) ? null : resultSpot;
        if (zone < 0 || zone >= ZONES || Float.isNaN(spots[zone][0])) return null;
        return spots[zone];
    }

    /** Где лежит предмет из середины (собранный или положенный разобрать) — там, где его положили; NaN — посередине. */
    private float[] resultSpot = {Float.NaN, Float.NaN};

    /** Переложить деталь по столу (место в рецепте то же). */
    public boolean move(int zone, float x, float z) {
        if (zone == RESULT && !result.isEmpty() && !isBusy()) {
            float[] free = pushOut(x, z);
            resultSpot = free;
            sync();
            return true;
        }
        if (zone < 0 || zone >= ZONES || get(zone).isEmpty() || isBusy()) return false;
        // стопка переезжает целиком (place кладёт одну штуку)
        ItemStack stack = get(zone);
        place(zone, stack, x, z);
        parts.get(zone).setCount(stack.getCount());
        sync();
        return true;
    }

    /** Клиент: деталь только что переложили — уронить её на стол заново. */
    public void markLanded(int zone) {
        if (level != null && zone >= 0 && zone < ZONES) {
            landed[zone] = level.getGameTime();
            shownPos[zone] = null;
        }
    }

    // ---------- Падение со стопки (только клиент): что видно сейчас ----------

    /** Где деталь нарисована сейчас: {высота, наклон X, наклон Z, скорость вниз}; null — ещё не рисовали. */
    private final float[][] shownRest = new float[ZONES][];
    private final long[] shownNanos = new long[ZONES];

    /**
     * Видимое положение детали в стопке: к настоящему (target — из AssemblyScene.rest) оно идёт с физикой — убрали
     * опору, и деталь падает с ускорением, подскакивает на четверть скорости и выравнивает наклон; легла выше —
     * сразу (падение сверху рисует анимация броска).
     */
    public float[] shownRest(int zone, float[] target) {
        long now = System.nanoTime();
        float dt = shownNanos[zone] == 0 ? 0 : Math.min(0.05F, (now - shownNanos[zone]) / 1e9F);
        shownNanos[zone] = now;
        float[] s = shownRest[zone];
        if (s == null || target[0] > s[0] + 0.001F) {
            s = new float[]{target[0], target[1], target[2], 0};
            shownRest[zone] = s;
            return s;
        }
        if (s[0] > target[0] || s[3] != 0) {
            s[3] += 260 * dt;              // ускорение свободного падения, пиксели/с²
            s[0] -= s[3] * dt;
            if (s[0] <= target[0]) {
                s[0] = target[0];
                s[3] = s[3] > 12 ? -s[3] * 0.25F : 0; // отскок от опоры
            }
        }
        float k = Math.min(1, dt * 10);
        s[1] += (target[1] - s[1]) * k;
        s[2] += (target[2] - s[2]) * k;
        return s;
    }
    private static boolean sameSpot(float[] a, float[] b) {
        return Float.compare(a[0], b[0]) == 0 && Float.compare(a[1], b[1]) == 0;
    }

    /** Где деталь нарисована сейчас {x, z, скорость x, скорость z} — скатывается к свободному месту (только клиент). */
    private final float[][] shownPos = new float[ZONES][];
    private final long[] shownPosNanos = new long[ZONES];

    /**
     * Видимое место детали: если она легла на другую или на декорацию, стол сдвигает её к свободному месту — она
     * не перескакивает, а съезжает туда, быстро и с затуханием.
     */
    public float[] shownPos(int zone, float[] from, float[] target) {
        if (zone < 0 || zone >= ZONES) return target;
        long now = System.nanoTime();
        float dt = shownPosNanos[zone] == 0 ? 0 : Math.min(0.05F, (now - shownPosNanos[zone]) / 1e9F);
        shownPosNanos[zone] = now;
        float[] s = shownPos[zone];
        if (s == null) {
            s = new float[]{from[0], from[1], 0, 0};
            shownPos[zone] = s;
        }
        float k = 260, damp = 32;
        s[2] += ((target[0] - s[0]) * k - s[2] * damp) * dt;
        s[3] += ((target[1] - s[1]) * k - s[3] * damp) * dt;
        s[0] += s[2] * dt;
        s[1] += s[3] * dt;
        if (Math.abs(target[0] - s[0]) < 0.01F && Math.abs(target[1] - s[1]) < 0.01F && Math.abs(s[2]) + Math.abs(s[3]) < 0.05F) {
            s[0] = target[0];
            s[1] = target[1];
            s[2] = s[3] = 0;
        }
        return s;
    }

    /** Порядок, в котором детали легли на стол (позже — выше): упавшая на другую ложится поверх. */
    private final long[] order = new long[ZONES];
    private long orderCounter;

    public long order(int zone) {
        return zone >= 0 && zone < ZONES ? order[zone] : 0;
    }

    /** Тик, когда деталь легла (только клиент), −1 — давно. */
    public long landedAt(int zone) {
        return zone >= 0 && zone < ZONES ? landed[zone] : -1;
    }

    /** Края столешницы, куда можно положить деталь (пиксели сцены). */
    public static final float MIN_X = -14.5F, MAX_X = 14.5F, MIN_Z = 1.5F, MAX_Z = 14.5F;

    /**
     * Где стоят декорации (пиксели сцены {x0, z0, x1, z1} с запасом на половину детали) и куда деталь откатывается,
     * если её туда бросили: 0 — к x0, 1 — к x1, 2 — к z0 (всегда к свободной середине стола).
     */
    public static final float[][] DECOR_AREAS = {
            {-16.0F, 8.0F, -8.5F, 16.0F, 1},    // подсвечник
            {7.0F, 6.0F, 16.0F, 16.0F, 0},      // свитки и за ними чернильница с пером
            {-8.0F, 11.8F, 8.5F, 16.0F, 2}};   // линейка и циркуль

    /** Точка столешницы вне декораций: на них не кладут и над ними не проносят — откат к свободной середине. */
    public static float[] pushOut(float x, float z) {
        x = Math.max(MIN_X, Math.min(MAX_X, x));
        z = Math.max(MIN_Z, Math.min(MAX_Z, z));
        for (float[] c : DECOR_AREAS) {
            if (x <= c[0] || x >= c[2] || z <= c[1] || z >= c[3]) continue;
            if (c[4] == 0) x = c[0];
            else if (c[4] == 1) x = c[2];
            else z = c[1];
        }
        return new float[]{x, z};
    }

    /** Место, куда легла последняя деталь (−1 — не было). */
    private int lastPlaced = -1;

    public void place(int zone, ItemStack stack, float x, float z) {
        lastPlaced = zone;
        parts.set(zone, stack.copyWithCount(1));
        if (!Float.isNaN(x) && !Float.isNaN(z)) {
            x = Math.max(MIN_X, Math.min(MAX_X, x));
            z = Math.max(MIN_Z, Math.min(MAX_Z, z));
            float[] free = pushOut(x, z);
            x = free[0];
            z = free[1];
        }
        spots[zone][0] = x;
        spots[zone][1] = z;
        order[zone] = ++orderCounter;
        sync();
    }

    /**
     * Положить деталь туда, куда её бросили: место в рецепте стол выбирает сам — сначала её обычное, потом любое
     * подходящее. Держак с обмоткой / маслом: если держак лежал как для инструмента, а других деталей нет —
     * он становится основой для обмотки. Возвращает причину отказа или null.
     */
    @Nullable
    public String placeAnywhere(ItemStack stack, float x, float z) {
        return placeAnywhere(stack, x, z, -1);
    }

    /** То же; {@code onto} — место предмета, на который бросили точно: такой же предмет ложится к нему стопкой. */
    @Nullable
    public String placeAnywhere(ItemStack stack, float x, float z, int onto) {
        placedCount = 1;
        lastPlaced = -1;
        if (onto >= 0 && onto < ZONES && !(paddingMode() && onto == paddingMaterialZone())) {
            ItemStack s = parts.get(onto);
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, stack) && s.getCount() < s.getMaxStackSize()) {
                if (!result.isEmpty()) return "assembly_result_busy";
                if (level != null && Heat.of(stack, level) >= Heat.HOT_TO_TOUCH) return "assembly_hot";
                placedCount = Math.min(stack.getCount(), s.getMaxStackSize() - s.getCount());
                s.grow(placedCount);
                sync();
                return null;
            }
        }
        String pad = placePadding(stack, x, z);
        if (pad != NOT_PADDING) return pad;
        ToolParts.Role role = ToolParts.role(stack);
        int first = role == null ? 0 : role.zone;
        // броню положили первой — она легла в середину на разборку; к ней кладут пластины — значит, это основа для
        // усиления: броня переходит на место основы (сначала броня или сначала пластины — всё равно)
        ItemStack movedBase = ItemStack.EMPTY;
        int movedZone = -1;
        float[] movedSpot = resultSpot.clone();
        if (role == ToolParts.Role.PLATE && !hasParts() && result.getItem() instanceof com.immersivesmithing.item.SmithedArmorItem) {
            movedZone = 0;
        } else if (role != null && !result.isEmpty() && !(result.getItem() instanceof com.immersivesmithing.item.SmithedArmorItem)) {
            // собранное здесь же — деталь (рукоять, держак, пластина): к ней сразу докладывают остальное, стол
            // очищать не нужно — она переходит на своё место в рецепте
            movedZone = homeZone(result);
        }
        if (movedZone >= 0) {
            movedBase = result;
            result = ItemStack.EMPTY;
            parts.set(movedZone, movedBase);
            spots[movedZone] = movedSpot.clone();
            resultSpot = new float[]{Float.NaN, Float.NaN};
            order[movedZone] = ++orderCounter;
        }
        String out = placeAnywhereInner(stack, role, first, x, z);
        if (out != null && !movedBase.isEmpty()) {
            // деталь всё равно не легла — собранное возвращается в середину (раскладка при отказе не менялась)
            for (int i = 0; i < ZONES; i++) {
                if (parts.get(i) == movedBase) {
                    parts.set(i, ItemStack.EMPTY);
                    spots[i] = new float[]{Float.NaN, Float.NaN};
                }
            }
            result = movedBase;
            resultSpot = movedSpot;
        } else if (out == null) {
            // несли несколько штук — ложатся стопкой на то же место (модель одна)
            ItemStack s = lastPlaced >= 0 ? parts.get(lastPlaced) : ItemStack.EMPTY;
            if (stack.getCount() > 1 && ItemStack.isSameItemSameComponents(s, stack)) {
                placedCount = Math.min(stack.getCount(), s.getMaxStackSize());
                s.setCount(placedCount);
                sync();
            }
            return null;
        }
        if (!movedBase.isEmpty()) sync();
        return out;
    }

    /** Куда собранная деталь ложится в рецепт (держак и рукоять — на место для инструмента / меча); −1 — это не деталь. */
    private int homeZone(ItemStack stack) {
        ToolParts.Role role = ToolParts.role(stack);
        if (role == null || hasParts()) return -1;
        if (fits(role, role.zone)) return role.zone;
        for (int z = 0; z < ZONES; z++) if (fits(role, z)) return z;
        return -1;
    }

    @Nullable
    private String placeAnywhereInner(ItemStack stack, @Nullable ToolParts.Role role, int first, float x, float z) {
        // причина отказа — как для своего места детали; не связанные с раскладкой (горячая, в окалине…) — сразу
        String why = refusal(first, stack);
        if (why != null && List.of("assembly_unforged", "assembly_not_part", "assembly_result_busy",
                "assembly_scaled", "assembly_hot").contains(why)) return why;
        if (why == null) why = "assembly_mixed";
        // порядок выкладки не важен: стол перебирает раскладку всех деталей (лежащих и новой) по местам и берёт ту,
        // при которой набор допустим — лучше всего ту, где рецепт уже складывается; лежащие детали по возможности
        // остаются на своих местах (их положение на столе переезжает вместе с ними)
        List<ItemStack> items = new ArrayList<>();
        List<Integer> from = new ArrayList<>();
        for (int zone = 0; zone < ZONES; zone++) {
            if (parts.get(zone).isEmpty()) continue;
            items.add(parts.get(zone));
            from.add(zone);
        }
        items.add(stack.copyWithCount(1));
        from.add(-1);
        if (items.size() > ZONES) return "assembly_occupied"; // стол полон
        NonNullList<ItemStack> saved = NonNullList.withSize(ZONES, ItemStack.EMPTY);
        for (int i = 0; i < ZONES; i++) saved.set(i, parts.get(i));
        int[] assign = new int[items.size()];
        int[][] best = {null};
        int[] bestScore = {Integer.MIN_VALUE};
        arrange(items, from, first, assign, 0, new boolean[ZONES], best, bestScore);
        for (int i = 0; i < ZONES; i++) parts.set(i, saved.get(i));
        if (best[0] == null) {
            // ни одна раскладка не складывается в рецепт — деталь всё равно ложится (накидать можно что угодно,
            // просто не соберётся): на своё место, если оно свободно, иначе на любое свободное
            int free = parts.get(first).isEmpty() ? first : -1;
            for (int zone = 0; zone < ZONES && free < 0; zone++) if (parts.get(zone).isEmpty()) free = zone;
            if (free < 0) return "assembly_occupied";
            place(free, stack, x, z);
            return null;
        }
        // переложить лежащие детали на найденные места (с их положением на столе и очередью), новую — куда бросили
        float[][] newSpots = newSpots();
        long[] newOrder = new long[ZONES];
        NonNullList<ItemStack> placed = NonNullList.withSize(ZONES, ItemStack.EMPTY);
        int newZone = -1;
        for (int i = 0; i < items.size(); i++) {
            int to = best[0][i];
            if (from.get(i) < 0) {
                newZone = to;
                continue;
            }
            placed.set(to, items.get(i));
            newSpots[to] = spots[from.get(i)].clone();
            newOrder[to] = order[from.get(i)];
        }
        for (int i = 0; i < ZONES; i++) {
            parts.set(i, placed.get(i));
            spots[i] = newSpots[i];
            order[i] = newOrder[i];
        }
        place(newZone, stack, x, z);
        return null;
    }

    /** Перебор раскладок (деталь i → место assign[i]); лучшая — в best. Стол на время перебора меняется. */
    private void arrange(List<ItemStack> items, List<Integer> from, int newHome, int[] assign, int i, boolean[] used,
                         int[][] best, int[] bestScore) {
        if (i == items.size()) {
            for (int zone = 0; zone < ZONES; zone++) parts.set(zone, ItemStack.EMPTY);
            int score = 0;
            // детали ложатся по одной в прежнем порядке — каждая должна подходить к уже лежащим
            for (int k = 0; k < items.size(); k++) {
                if (refusal(assign[k], items.get(k)) != null) return;
                parts.set(assign[k], items.get(k));
                if (from.get(k) == assign[k]) score += 10;
                else if (from.get(k) < 0 && assign[k] == newHome) score += 1;
            }
            if (isComplete()) score += 1000;
            if (score > bestScore[0]) {
                bestScore[0] = score;
                best[0] = assign.clone();
            }
            return;
        }
        for (int zone = 0; zone < ZONES; zone++) {
            if (used[zone]) continue;
            used[zone] = true;
            assign[i] = zone;
            arrange(items, from, newHome, assign, i + 1, used, best, bestScore);
            used[zone] = false;
        }
    }

    public ItemStack take(int zone) {
        ItemStack out = get(zone);
        if (!out.isEmpty()) {
            if (zone == RESULT) {
                result = ItemStack.EMPTY;
                resultSpot = new float[]{Float.NaN, Float.NaN};
            }
            else {
                parts.set(zone, ItemStack.EMPTY);
                spots[zone] = new float[]{Float.NaN, Float.NaN};
            }
            sync();
        }
        return out;
    }

    /** Забрать со стопки на столе {@code count} штук (вся стопка — как {@link #take}). */
    public ItemStack take(int zone, int count) {
        if (zone < 0 || zone >= ZONES || count >= parts.get(zone).getCount()) return take(zone);
        ItemStack out = parts.get(zone).split(Math.max(1, count));
        sync();
        return out;
    }

    /** Отделить от стопки {@code count} штук и положить туда, куда бросили (как из инвентаря); причина отказа или null. */
    @Nullable
    public String split(int zone, int count, float x, float z, int onto) {
        if (zone < 0 || zone >= ZONES) return null;
        ItemStack src = parts.get(zone);
        if (count <= 0 || count >= src.getCount()) return null;
        ItemStack part = src.split(count);
        String why = placeAnywhere(part.copy(), x, z, onto == zone ? -1 : onto);
        // легло не всё (стопка, куда клали, полна; материал подкладки — по выкройке) — остаток обратно
        int back = why != null ? part.getCount() : part.getCount() - placedCount;
        // стопка-источник могла переехать на другое место при раскладке — растёт она сама
        if (back > 0) src.grow(back);
        sync();
        return why;
    }

    public List<ItemStack> takeAll() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < ZONES; i++) {
            if (!parts.get(i).isEmpty()) out.add(parts.get(i));
            parts.set(i, ItemStack.EMPTY);
        }
        if (!result.isEmpty()) out.add(result);
        result = ItemStack.EMPTY;
        resultSpot = new float[]{Float.NaN, Float.NaN};
        sync();
        return out;
    }

    /** Положить собранный инструмент в средний слот (чтобы разобрать). Стол должен быть пуст. */
    public boolean putTool(ItemStack tool) {
        return putTool(tool, Float.NaN, Float.NaN);
    }

    /** То же, но предмет ложится туда, куда его положили (как любая деталь). */
    public boolean putTool(ItemStack tool, float x, float z) {
        if (!isEmpty() || !canDisassemble(tool)) return false;
        result = tool.copyWithCount(1);
        resultSpot = Float.isNaN(x) || Float.isNaN(z) ? new float[]{Float.NaN, Float.NaN} : pushOut(x, z);
        anim = ANIM_NONE;
        sync();
        return true;
    }

    // ---------- Подкладки: бумажная выкройка + материал стопкой ----------

    /** Метка «это не подкладка» для {@link #placePadding}. */
    private static final String NOT_PADDING = "";
    /** Сколько штук ушло со стопки при последней выкладке. */
    private int placedCount = 1;

    public int placedCount() {
        return placedCount;
    }

    /** Стол занят подкладкой: лежит выкройка или кольчужное полотно (оно идёт только на подкладку). */
    public boolean paddingMode() {
        for (ItemStack s : parts) {
            if (com.immersivesmithing.smithing.Padding.isPattern(s) || com.immersivesmithing.smithing.Padding.isSheet(s)) return true;
        }
        return false;
    }

    /** Лежит ли выкройка (на месте основы). */
    public boolean hasPattern() {
        return com.immersivesmithing.smithing.Padding.isPattern(get(0));
    }

    /** Место со стопкой материала; −1 — нет. */
    public int paddingMaterialZone() {
        for (int z = 1; z < ZONES; z++) if (com.immersivesmithing.smithing.Padding.fromMaterial(parts.get(z)) != null) return z;
        return -1;
    }

    /**
     * Какая подкладка выйдет: выкройка + материал (больше ничего), часть — по выкройке, материала — сколько на неё
     * нужно, как на верстаке (шлем 5, нагрудник 8, поножи 7, сапоги 4); null — не складывается.
     */
    @Nullable
    public Item paddingResult() {
        int mz = paddingMaterialZone();
        if (!hasPattern() || mz < 0) return null;
        for (int z = 1; z < ZONES; z++) if (z != mz && !parts.get(z).isEmpty()) return null;
        int piece = com.immersivesmithing.smithing.Padding.patternPiece(get(0));
        if (piece < 0 || parts.get(mz).getCount() != com.immersivesmithing.smithing.Padding.PATTERN_COST[piece]) return null;
        var pad = com.immersivesmithing.smithing.Padding.fromMaterial(parts.get(mz));
        return ModItems.PADDINGS.get(pad.ordinal()).get(piece).get();
    }

    /** Выложить выкройку или материал подкладки; {@link #NOT_PADDING} — это не подкладка, причина отказа или null. */
    private String placePadding(ItemStack stack, float x, float z) {
        boolean pattern = com.immersivesmithing.smithing.Padding.isPattern(stack);
        var mat = com.immersivesmithing.smithing.Padding.fromMaterial(stack);
        boolean mode = paddingMode();
        if (!pattern && (mat == null || (!mode && !com.immersivesmithing.smithing.Padding.isSheet(stack)))) {
            return mode ? "assembly_padding_mixed" : NOT_PADDING;
        }
        if (!result.isEmpty()) return "assembly_result_busy";
        if (level != null && Heat.of(stack, level) >= Heat.HOT_TO_TOUCH) return "assembly_hot";
        if (pattern) {
            // выкройка — на место основы; рядом может лежать только материал
            if (!get(0).isEmpty()) return hasPattern() ? "assembly_occupied" : "assembly_padding_mixed";
            for (ItemStack s : parts) if (!s.isEmpty() && com.immersivesmithing.smithing.Padding.fromMaterial(s) == null) return "assembly_padding_mixed";
            place(0, stack, x, z);
            return null;
        }
        // материал — стопкой: при выкройке — сколько нужно на её часть, без выкройки — до 8 штук
        int piece = com.immersivesmithing.smithing.Padding.patternPiece(get(0));
        int cap = piece >= 0 ? com.immersivesmithing.smithing.Padding.PATTERN_COST[piece]
                : com.immersivesmithing.smithing.Padding.MAX_MATERIAL;
        int mz = paddingMaterialZone();
        if (mz >= 0) {
            ItemStack s = parts.get(mz);
            if (!ItemStack.isSameItemSameComponents(s, stack)) return "assembly_padding_mixed";
            if (s.getCount() >= cap) return "assembly_padding_enough";
            placedCount = Math.min(stack.getCount(), cap - s.getCount());
            s.grow(placedCount);
            sync();
            return null;
        }
        int zone = parts.get(2).isEmpty() ? 2 : parts.get(1).isEmpty() ? 1 : parts.get(3).isEmpty() ? 3 : -1;
        if (zone < 0) return "assembly_occupied";
        placedCount = Math.min(stack.getCount(), cap);
        place(zone, stack, x, z);
        parts.get(zone).setCount(placedCount);
        sync();
        return null;
    }

    /** Подкладка: весь материал уходит, выкройка остаётся на столе — по ней можно кроить ещё. */
    private ItemStack assemblePadding() {
        int mz = paddingMaterialZone();
        ItemStack out = new ItemStack(paddingResult());
        for (int i = 0; i <= ZONES; i++) ghosts.set(i, ItemStack.EMPTY);
        ghosts.set(mz, parts.get(mz).copyWithCount(1));
        parts.set(mz, ItemStack.EMPTY);
        spots[mz] = new float[]{Float.NaN, Float.NaN};
        result = out;
        startAnim(ANIM_ASSEMBLE);
        sync();
        return out;
    }
    // ---------- Сборка ----------

    /** Тип будущего инструмента по рабочей части (по клину и держаку его не понять); null — рабочей части нет. */
    @Nullable
    public Item plannedTool() {
        Item padding = paddingResult();
        if (padding != null) return padding;
        Item armor = plateResult();
        if (armor != null) return armor;
        Object[] handle = handlePlan();
        if (handle != null) return (Item) handle[0];
        return isHandleCraft(ToolParts.role(get(0)), 0) ? null : toolFor(get(0));
    }

    /** Пластина на столе (из зоны 1 или 3); пусто — пластин нет. */
    private ItemStack anyPlate() {
        return !get(1).isEmpty() ? get(1) : get(3);
    }

    /**
     * Что получится из пластин (по тому, что уже лежит; null — пластин нет или сочетание не годится):
     * <ul>
     *   <li>подкладка + обычные пластины — лёгкая броня этой части;</li>
     *   <li>лёгкая броня + усиленные — средняя, средняя + композитные — тяжёлая (того же металла);</li>
     *   <li>без основы: обычные пластины (+ флюс) — усиленная, усиленные (+ модификатор) — композитная пластина;
     *   обе выходят непрокованными и куются на наковальне.</li>
     * </ul>
     */
    @Nullable
    public Item plateResult() {
        ItemStack plate = anyPlate(), base = get(0), add = get(2);
        int kind = ToolParts.armorType(plate), metal = ToolParts.plateMetal(plate);
        if (kind < 0) return null;
        if (!base.isEmpty()) {
            if (!add.isEmpty()) return null;
            // одна деталь брони — одна жидкость
            Tempering.Medium lq = null;
            for (ItemStack s : List.of(base, get(1), get(3))) {
                Tempering.Medium m = Tempering.liquidOf(s);
                if (m == null) continue;
                if (lq != null && lq != m) return null;
                lq = m;
            }
            int pad = ToolParts.paddingPiece(base);
            if (pad >= 0) return kind == ModItems.PLATE ? ModItems.armor(metal, 0, pad) : null;
            int[] a = ToolParts.smithedArmor(base);
            if (a == null || a[0] != metal || a[1] + 1 != kind) return null;
            return ModItems.armor(metal, kind, a[2]);
        }
        // сварка: закалённые пластины не идут — закаливают уже готовую усиленную / композитную
        if (Tempering.isTempered(get(1)) || Tempering.isTempered(get(3))) return null;
        if (kind == ModItems.PLATE) {
            // две пластины + флюс — усиленная, ещё не прокованная (куётся на наковальне)
            return add.isEmpty() || add.is(ToolParts.packetFlux(metal)) ? ModItems.unforged(metal, ModItems.REINFORCED) : null;
        }
        if (kind == ModItems.REINFORCED) {
            // две усиленные + модификатор — композитная, тоже на проковку
            return add.isEmpty() || add.is(ToolParts.compositeModifier(metal)) ? ModItems.unforged(metal, ModItems.COMPOSITE) : null;
        }
        return null;
    }

    /** Готовый инструмент из рабочей части. */
    @Nullable
    public static Item toolFor(ItemStack head) {
        int type = ToolParts.type(head);
        if (type < 0 || type > ToolParts.BLADE_TYPE) return null;
        // инструмент — по металлу рабочей части: железо — ванильный, мифрил и адамантий — свои
        return switch (com.immersivesmithing.smithing.Alloy.of(head)) {
            case IRON -> new Item[]{Items.IRON_PICKAXE, Items.IRON_AXE, Items.IRON_SHOVEL, Items.IRON_HOE, Items.IRON_SWORD}[type];
            case MITHRIL -> ModItems.MITHRIL_TOOLS.get(type).get();
            case ADAMANTIUM -> ModItems.ADAMANTIUM_TOOLS.get(type).get();
        };
    }

    /** Все ли детали на месте (гарда, навершие и клин — любого металла). */
    public boolean isComplete() {
        ItemStack head = get(0);
        if (paddingResult() != null) return true;
        if (handlePlan() != null) return !handleResult().isEmpty();
        if (plateResult() != null) {
            // обе пластины; у брони — основа, у пакета и композита — добавка
            if (get(1).isEmpty() || get(3).isEmpty()) return false;
            return !head.isEmpty() || !get(2).isEmpty();
        }
        if (toolFor(head) == null) return false;
        if (ToolParts.isBlade(head)) {
            return ToolParts.role(get(1)) == ToolParts.Role.GUARD && get(2).is(ModItems.SWORD_GRIP.get())
                    && ToolParts.role(get(3)) == ToolParts.Role.POMMEL;
        }
        return ToolParts.role(get(1)) == ToolParts.Role.WEDGE && get(2).is(ModItems.TOOL_HANDLE.get()) && get(3).isEmpty();
    }

    /** Собрать инструмент: детали слетаются к середине стола, там появляется инструмент. Пусто — не все детали на месте. */
    public ItemStack assemble() {
        if (!isComplete() || level == null || !result.isEmpty()) return ItemStack.EMPTY;
        if (paddingResult() != null) return assemblePadding();
        // стопка одинаковых деталей: в сборку идёт одна, остальные остаются лежать на своём месте
        ItemStack[] rest = new ItemStack[ZONES];
        for (int i = 0; i < ZONES; i++) {
            ItemStack s = parts.get(i);
            if (s.getCount() > 1) {
                rest[i] = s.copyWithCount(s.getCount() - 1);
                s.setCount(1);
            }
        }
        ItemStack out = assembleOne();
        boolean back = false;
        for (int i = 0; i < ZONES; i++) {
            if (rest[i] == null) continue;
            if (parts.get(i).isEmpty()) parts.set(i, rest[i]);
            else parts.get(i).grow(rest[i].getCount());
            back = true;
        }
        if (back) sync();
        return out;
    }

    private ItemStack assembleOne() {
        if (handlePlan() != null) return assembleHandle();
        if (plateResult() != null) return assemblePlates();
        ItemStack tool = buildTool();
        for (int i = 0; i < ZONES; i++) {
            ghosts.set(i, parts.get(i));
            parts.set(i, ItemStack.EMPTY);
        }
        ghosts.set(RESULT, ItemStack.EMPTY);
        result = tool;
        startAnim(ANIM_ASSEMBLE);
        sync();
        return tool;
    }

    /**
     * Что выйдет из деталей на столе — для значка превью: тот же предмет, что даст сборка (инструмент — с деталями
     * в памяти, иконка строится из них; держак / рукоять — с материалом); пусто — рецепт не совпал.
     */
    public ItemStack preview() {
        if (!isComplete() || level == null) return ItemStack.EMPTY;
        if (paddingResult() != null) return new ItemStack(paddingResult());
        if (handlePlan() != null) return handleResult();
        Item plates = plateResult();
        if (plates != null) return new ItemStack(plates);
        return buildTool();
    }

    /** Сколько гард, наверший меча и клиньев закалено в этой жидкости. */
    private static int countMinor(List<ItemStack> parts, Tempering.Medium m) {
        int n = 0;
        for (ItemStack s : parts) {
            ToolParts.Role role = ToolParts.role(s);
            if (role != null && ToolParts.isMinor(role) && Tempering.of(s) == m) n++;
        }
        return n;
    }

    /** Собранный инструмент из деталей на столе (стол не трогает). */
    private ItemStack buildTool() {
        ItemStack head = get(0);
        Item item = plannedTool();
        ItemStack tool = new ItemStack(item);
        List<ItemStack> used = new ArrayList<>();
        for (ItemStack s : parts) if (!s.isEmpty()) used.add(s.copy());
        tool.set(DataComponents.MAX_DAMAGE, maxDamage(level, tool.getMaxDamage(), used, item));
        // износ рабочей части переходит в износ инструмента
        int wear = head.getOrDefault(ModDataComponents.WEAR.get(), 0);
        tool.setDamageValue(Math.min(tool.getMaxDamage() - 1, Math.round(tool.getMaxDamage() * wear / 1000.0F)));
        Tempering.Medium medium = Tempering.of(head);
        if (medium != null) {
            tool.set(ModDataComponents.TEMPERED.get(), medium);
            tool.set(ModDataComponents.TEMPER_GRADE.get(), Tempering.grade(head));
        }
        // материал держака / рукояти: бонусы и огнестойкость
        com.immersivesmithing.smithing.Handles.applyToTool(tool, get(2), head);
        // нешлифованные и незакалённые детали: меньше урон и скорость добычи
        com.immersivesmithing.smithing.Crude.applyToTool(tool, used, ToolParts.isBlade(head));
        // детали в памяти инструмента — без износа (он хранится на самом инструменте)
        List<ItemStack> stored = new ArrayList<>();
        for (ItemStack s : used) {
            ItemStack c = s.copy();
            c.remove(ModDataComponents.WEAR.get());
            stored.add(c);
        }
        tool.set(ModDataComponents.ASSEMBLY.get(), ItemContainerContents.fromItems(stored));
        return tool;
    }

    /**
     * Броня или пластина из пластин. Броня помнит основу и пластины (её можно разобрать обратно — снять пластины);
     * прочность — базовая × (1 + закалка пластин, у усиления — пополам с прежней), износ основы переходит в броню,
     * закалочная жидкость — от пластин (если обе в одной), иначе остаётся от основы. Сварочный пакет и композитная
     * пластина — новые предметы: прежняя закалка пластин при сварке и склейке сходит.
     */
    private ItemStack assemblePlates() {
        Item item = plateResult();
        ItemStack out = new ItemStack(item);
        ItemStack base = get(0), p1 = get(1), p2 = get(3);
        if (out.isDamageableItem()) {
            int baseMax = out.getMaxDamage();
            float bonus = (Tempering.bonus(p1) + Tempering.bonus(p2)) / 2;
            if (base.getItem() instanceof com.immersivesmithing.item.SmithedArmorItem && base.isDamageableItem()) {
                float prev = base.getMaxDamage() / (float) Math.max(1, new ItemStack(base.getItem()).getMaxDamage()) - 1;
                bonus = (bonus + prev) / 2;
                out.setDamageValue(0);
            }
            // нешлифованные пластины — меньше защита и медленнее ходьба (прочность не страдает)
            float crude = com.immersivesmithing.smithing.Crude.armorPenalty(List.of(base, p1, p2));
            out.set(DataComponents.MAX_DAMAGE, Math.max(1, Math.round(baseMax * (1 + bonus))));
            com.immersivesmithing.smithing.Crude.applyToArmor(out, crude);
            // подкладка: у лёгкой — из основы, у средней и тяжёлой — переходит от прежней брони
            com.immersivesmithing.smithing.Padding pad = com.immersivesmithing.smithing.Padding.ofBase(base);
            if (pad != null) pad.applyTo(out);
            if (base.isDamageableItem() && base.getMaxDamage() > 0) {
                float worn = base.getDamageValue() / (float) base.getMaxDamage();
                out.setDamageValue(Math.min(out.getMaxDamage() - 1, Math.round(out.getMaxDamage() * worn)));
            }
            Tempering.Medium m1 = Tempering.of(p1), m2 = Tempering.of(p2);
            if (m1 != null && m1 == m2) {
                out.set(ModDataComponents.TEMPERED.get(), m1);
                out.set(ModDataComponents.TEMPER_GRADE.get(), Math.min(Tempering.grade(p1), Tempering.grade(p2)));
            } else if (Tempering.of(base) != null) {
                out.set(ModDataComponents.TEMPERED.get(), Tempering.of(base));
                out.set(ModDataComponents.TEMPER_GRADE.get(), Tempering.grade(base));
            }
            List<ItemStack> stored = new ArrayList<>();
            stored.add(base.copy());
            stored.add(p1.copy());
            stored.add(p2.copy());
            out.set(ModDataComponents.ASSEMBLY.get(), ItemContainerContents.fromItems(stored));
        }
        // закалка пластин складывается: у сложенной пластины и брони — слои всех пластин (и основы)
        com.immersivesmithing.smithing.Tempering.stackLayers(out, base, p1, p2);
        // резонанс мифриловой кольчуги с морской ропой: её прибавка к прочности — вдвое
        if (out.isDamageableItem() && com.immersivesmithing.smithing.Padding.of(out) == com.immersivesmithing.smithing.Padding.MITHRIL_CHAINMAIL
                && com.immersivesmithing.smithing.Padding.resonant(out)) {
            int worn = out.getDamageValue();
            out.set(DataComponents.MAX_DAMAGE, Math.round(out.getMaxDamage() * (1 + com.immersivesmithing.smithing.Padding.MITHRIL_DURABILITY)));
            out.setDamageValue(worn);
        }
        for (int i = 0; i < ZONES; i++) {
            ghosts.set(i, parts.get(i));
            parts.set(i, ItemStack.EMPTY);
        }
        ghosts.set(RESULT, ItemStack.EMPTY);
        result = out;
        startAnim(ANIM_ASSEMBLE);
        sync();
        return out;
    }

    /** Прочность предмета, который получится из деталей на столе; base — без бонусов; null — рабочей части нет. */
    @Nullable
    public int[] plannedDurability() {
        Item item = plannedTool();
        if (item == null || level == null || !new ItemStack(item).isDamageableItem()) return null;
        int base = new ItemStack(item).getMaxDamage();
        List<ItemStack> used = new ArrayList<>();
        for (ItemStack s : parts) if (!s.isEmpty()) used.add(s);
        return new int[]{maxDamage(level, base, used, item), base};
    }

    /** Максимальная прочность собранного инструмента: базовая × (1 + закалка) × 0,95^заточек. */
    public static int maxDamage(Level level, int base, List<ItemStack> used) {
        return maxDamage(level, base, used, null);
    }

    /** @param item что собирается: мотыге студень + щиток (резонанс) сберегает прочность в 1,5 раза чаще */
    public static int maxDamage(Level level, int base, List<ItemStack> used, @Nullable Item item) {
        float bonus = 1;
        float handle = 1;
        boolean scute = false;
        for (ItemStack s : used) {
            if (ToolParts.role(s) == ToolParts.Role.HANDLE
                    && com.immersivesmithing.smithing.Handles.wrapOf(s) == com.immersivesmithing.smithing.Handles.Wrap.SCUTE) scute = true;
        }
        float slimeShare = scute && item != null && com.immersivesmithing.smithing.ToolQuench.isHoe(new ItemStack(item))
                ? com.immersivesmithing.smithing.ToolQuench.SLIME_RESONANCE : 1;
        for (ItemStack s : used) {
            ToolParts.Role role = ToolParts.role(s);
            if (role == null) continue;
            if (role == ToolParts.Role.WORKING) {
                bonus += Tempering.bonus(s);
                handle *= com.immersivesmithing.smithing.ToolQuench.durability(s, Tempering.of(s) == Tempering.Medium.SLIME ? slimeShare : 1);
            } else if (role == ToolParts.Role.HANDLE || role == ToolParts.Role.GRIP) {
                handle *= com.immersivesmithing.smithing.Handles.durability(s);
            } else if (role == ToolParts.Role.PLATE) {
                bonus += Tempering.bonus(s) / 2;   // две пластины — средняя их закалка
            } else if (ToolParts.isMinor(role)) {
                bonus += Tempering.bonus(s);
                // масло / студень гарды, навершия меча, клина — четверть их прочности
                handle *= com.immersivesmithing.smithing.ToolQuench.durability(s, com.immersivesmithing.smithing.ToolQuench.MINOR_SHARE);
            }
        }
        // нешлифованные и незакалённые детали — слабее
        handle *= com.immersivesmithing.smithing.Crude.durability(used);
        double max = base * bonus * handle;
        return Math.max(1, (int) Math.round(max));
    }

    /**
     * Починка набором: собранный предмет в середине стола (инструмент, оружие, кованая броня) того же металла,
     * что и набор, получает обратно {@link com.immersivesmithing.item.RepairKitItem#PER_USE} прочности; набор
     * теряет одну починку. Возвращает ключ отказа (message.immersivesmithing.…) или null — починено.
     */
    @org.jetbrains.annotations.Nullable
    public String repair(ItemStack kit, net.minecraft.world.entity.player.Player player) {
        if (!(kit.getItem() instanceof com.immersivesmithing.item.RepairKitItem k)) return "repair_kit_not";
        ItemStack target = result;
        if (target.isEmpty() || hasParts()) return "repair_kit_nothing";
        if (!target.isDamageableItem()) return "repair_kit_nothing";
        if (!k.fits(target)) return "repair_kit_metal";
        if (!target.isDamaged()) return "repair_kit_whole";
        int fix = Math.max(1, Math.round(target.getMaxDamage() * com.immersivesmithing.item.RepairKitItem.PER_USE));
        target.setDamageValue(Math.max(0, target.getDamageValue() - fix));
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            // набор лежит в сумке, не в руке: тратим починку без «сломалось в руке»
            kit.hurtAndBreak(1, server, player instanceof net.minecraft.server.level.ServerPlayer sp ? sp : null, item -> {});
        }
        sync();
        return null;
    }

    /** Можно ли разобрать этот инструмент (собран на верстаке). */
    public static boolean canDisassemble(ItemStack tool) {
        ItemContainerContents c = tool.get(ModDataComponents.ASSEMBLY.get());
        return c != null && c.stream().findAny().isPresent();
    }

    /** Разобрать инструмент из среднего слота: детали разлетаются по своим местам. */
    public boolean disassemble() {
        ItemStack tool = result;
        if (hasParts() || !canDisassemble(tool)) return false;
        result = ItemStack.EMPTY;
        for (int i = 0; i < ZONES; i++) {
            ghosts.set(i, ItemStack.EMPTY);
            spots[i] = new float[]{Float.NaN, Float.NaN};
        }
        ghosts.set(RESULT, tool);
        startAnim(ANIM_DISASSEMBLE);
        List<ItemStack> list = new ArrayList<>();
        tool.get(ModDataComponents.ASSEMBLY.get()).stream().forEach(s -> list.add(s.copy()));
        for (ItemStack s : list) {
            ToolParts.Role role = ToolParts.role(s);
            if (role == null) continue;
            if (role == ToolParts.Role.PLATE) {
                // пластины — обратно в обе боковые области
                parts.set(parts.get(1).isEmpty() ? 1 : 3, s);
                continue;
            }
            if (role == ToolParts.Role.ARMOR_BASE && s.isDamageableItem() && tool.isDamageableItem() && tool.getMaxDamage() > 0) {
                // снятая основа уносит износ брони
                float worn = tool.getDamageValue() / (float) tool.getMaxDamage();
                s.setDamageValue(Math.min(s.getMaxDamage() - 1, Math.round(s.getMaxDamage() * worn)));
            }
            if (!parts.get(role.zone).isEmpty()) continue;
            if (role == ToolParts.Role.WORKING) {
                int wear = tool.isDamageableItem() ? Math.round(tool.getDamageValue() * 1000.0F / tool.getMaxDamage()) : 0;
                if (wear > 0) s.set(ModDataComponents.WEAR.get(), Math.min(1000, wear));
            }
            parts.set(role.zone, s);
        }
        sync();
        return true;
    }

    /** Отказ положить деталь: клиенту — обновление, чтобы брошенная деталь сразу перестала висеть над столом. */
    public void refused() {
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, parts, true, registries);
        float[] sp = new float[ZONES * 2];
        for (int i = 0; i < ZONES; i++) {
            sp[i * 2] = spots[i][0];
            sp[i * 2 + 1] = spots[i][1];
        }
        net.minecraft.nbt.ListTag spotTag = new net.minecraft.nbt.ListTag();
        for (float f : sp) spotTag.add(net.minecraft.nbt.FloatTag.valueOf(f));
        tag.put("Spots", spotTag);
        tag.putLongArray("Order", order);
        tag.putLong("OrderCounter", orderCounter);
        if (!result.isEmpty()) tag.put("Result", result.save(registries));
        if (!Float.isNaN(resultSpot[0])) {
            tag.putFloat("ResultX", resultSpot[0]);
            tag.putFloat("ResultZ", resultSpot[1]);
        }
        if (anim != ANIM_NONE) {
            tag.putInt("Anim", anim);
            tag.putLong("AnimStart", animStart);
            NonNullList<ItemStack> g = NonNullList.withSize(ZONES + 1, ItemStack.EMPTY);
            for (int i = 0; i <= ZONES; i++) g.set(i, ghosts.get(i));
            tag.put("Ghosts", ContainerHelper.saveAllItems(new CompoundTag(), g, false, registries));
        }
    }

    /** Сколько обновлений пришло с сервера (только клиент) — сцена ждёт ответа на бросок детали. */
    private int clientUpdates;

    public int clientUpdates() {
        return clientUpdates;
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        clientUpdates++;
        // что лежало раньше (предмет, место, состояние его падения) — чтобы узнать те же детали, даже если стол
        // переложил их на другое место в рецепте: они не падают заново и не подпрыгивают
        ItemStack[] prevItems = new ItemStack[ZONES];
        float[][] prevSpots = new float[ZONES][];
        long[] prevLanded = landed.clone();
        float[][] prevRest = shownRest.clone(), prevPos = shownPos.clone();
        long[] prevNanos = shownNanos.clone(), prevPosNanos = shownPosNanos.clone();
        for (int i = 0; i < ZONES; i++) {
            prevSpots[i] = spots[i].clone();
            prevItems[i] = parts.get(i);
            parts.set(i, ItemStack.EMPTY);
        }
        ContainerHelper.loadAllItems(tag, parts, registries);
        long[] ord = tag.getLongArray("Order");
        for (int i = 0; i < ZONES; i++) order[i] = i < ord.length ? ord[i] : 0;
        orderCounter = tag.getLong("OrderCounter");
        net.minecraft.nbt.ListTag spotTag = tag.getList("Spots", net.minecraft.nbt.Tag.TAG_FLOAT);
        for (int i = 0; i < ZONES; i++) {
            spots[i] = spotTag.size() == ZONES * 2 ? new float[]{spotTag.getFloat(i * 2), spotTag.getFloat(i * 2 + 1)}
                    : new float[]{Float.NaN, Float.NaN};
        }
        if (level != null && level.isClientSide) {
            boolean[] used = new boolean[ZONES];
            for (int i = 0; i < ZONES; i++) {
                landed[i] = -1;
                shownRest[i] = shownPos[i] = null;
                shownNanos[i] = shownPosNanos[i] = 0;
                if (parts.get(i).isEmpty()) continue;
                // та же деталь на том же месте стола — пусть и в другой зоне рецепта: всё как было
                int same = -1;
                for (int j = 0; j < ZONES && same < 0; j++) {
                    if (!used[j] && prevItems[j] != null && !prevItems[j].isEmpty()
                            && ItemStack.isSameItemSameComponents(prevItems[j], parts.get(i)) && sameSpot(prevSpots[j], spots[i])) same = j;
                }
                if (same >= 0) {
                    used[same] = true;
                    landed[i] = prevLanded[same];
                    shownRest[i] = prevRest[same];
                    shownNanos[i] = prevNanos[same];
                    shownPos[i] = prevPos[same];
                    shownPosNanos[i] = prevPosNanos[same];
                } else {
                    landed[i] = level.getGameTime(); // новая или переложенная — падает на стол
                }
            }
        }
        result = tag.contains("Result") ? ItemStack.parseOptional(registries, tag.getCompound("Result")) : ItemStack.EMPTY;
        resultSpot = tag.contains("ResultX") ? new float[]{tag.getFloat("ResultX"), tag.getFloat("ResultZ")}
                : new float[]{Float.NaN, Float.NaN};
        for (int i = 0; i <= ZONES; i++) ghosts.set(i, ItemStack.EMPTY);
        anim = tag.getInt("Anim");
        animStart = tag.getLong("AnimStart");
        if (tag.contains("Ghosts")) ContainerHelper.loadAllItems(tag.getCompound("Ghosts"), ghosts, registries);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
