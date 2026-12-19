package com.immersivesmithing.block.entity;

import com.immersivesmithing.block.SmithingAnvilBlock;
import com.immersivesmithing.item.WorkpieceItem;
import com.immersivesmithing.registry.ModBlockEntities;
import com.immersivesmithing.registry.ModDataComponents;
import com.immersivesmithing.registry.ModRecipes;
import com.immersivesmithing.recipe.AnvilForgingRecipe;
import com.immersivesmithing.smithing.AnvilGeometry;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.Metal;
import com.immersivesmithing.smithing.RhythmForging;
import com.immersivesmithing.smithing.Scale;
import com.immersivesmithing.smithing.Stretch;
import com.immersivesmithing.smithing.WorkpieceData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Наковальня: пусто / лежит металл (однослойные пиксели {@link Metal}, ковка — {@link Stretch}) /
 * лежит готовая деталь (result).
 */
public class SmithingAnvilBlockEntity extends BlockEntity implements Sweepable {
    /** CHANGED — точный удар (рост), BENT — жёлтый (откат роста), MISSED — мимо. */
    public enum StrikeResult { NO_EFFECT, CHANGED, COMPLETED, TOO_COLD, SCALED, MISSED, BENT }

    @Nullable private Item material;
    @Nullable private Metal metal;
    /** Металл ещё не били (снимется исходным предметом). */
    private boolean modified;
    @Nullable private ResourceLocation targetId;
    private ItemStack result = ItemStack.EMPTY;
    private Heat heat = new Heat(Heat.AMBIENT, 0);
    /** Окалина на заготовке, дробный уровень 0..3. */
    private float scale;
    /** Защита бурой на металле заготовки, тиков горна (на готовой детали — в её компоненте). */
    private int flux;

    // ---- ковка в ритм ----
    private int strikeStrip = -1, strikeDir = 1;
    /** Втянутые пиксели за краями формы (каждые {@link #PIXELS_PER_NUGGET} — самородок). */
    private int trimmed;
    /** Сколько лишних пикселей ≈ один самородок: заготовка из одного слитка = 9 самородков. */
    public static final int PIXELS_PER_NUGGET = 16;

    @Nullable private VoxelShape shapeCache;

    public SmithingAnvilBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SMITHING_ANVIL.get(), pos, state);
    }

    // ---------- Чтение ----------

    public boolean isEmpty() {
        return metal == null && result.isEmpty();
    }

    public boolean hasWorkpiece() {
        return metal != null;
    }

    @Nullable
    public Metal getMetal() {
        return metal;
    }

    @Nullable
    public Item getMaterial() {
        return material;
    }

    public ItemStack getResult() {
        return result;
    }

    public boolean isModified() {
        return modified;
    }

    /** Клетки формы выбранного шаблона, пусто — шаблона нет. */
    public Optional<List<Integer>> getTargetCells() {
        return getTargetRecipe().map(r -> r.value().cells());
    }

    public int getStrikeStrip() {
        return strikeStrip;
    }

    private void advanceStrip() {
        Optional<List<Integer>> cells = getTargetCells();
        if (metal == null || cells.isEmpty()) {
            strikeStrip = -1;
            return;
        }
        int[] next = Stretch.next(metal, cells.get(), strikeStrip, strikeDir);
        strikeStrip = next[0];
        strikeDir = next[1];
    }

    public float getTemperature() {
        if (level == null) return Heat.AMBIENT;
        if (!result.isEmpty()) return Heat.of(result, level);
        return heat.onAnvilAt(level.getGameTime());
    }

    /**
     * Температура «как у железа» — пороги ковки и зоны ритма считаются по ней: мифрил куётся на 300 °C горячее
     * железа, адамантий — на 700 ({@link com.immersivesmithing.smithing.Alloy#workShift}).
     */
    public float getForgeTemperature() {
        return getAlloy().asIron(getTemperature());
    }

    /** Металл того, что на наковальне (по материалу заготовки). */
    public com.immersivesmithing.smithing.Alloy getAlloy() {
        if (material != null) return com.immersivesmithing.smithing.Alloy.metal(material);
        // готовая деталь или лом
        return result.isEmpty() ? com.immersivesmithing.smithing.Alloy.IRON : com.immersivesmithing.smithing.Alloy.of(result);
    }

    public boolean canForge() {
        return metal != null && getForgeTemperature() >= Heat.FORGE_1;
    }

    /** Окалина на том, что лежит (на заготовке или на детали), слоёв — начатый слой считается. */
    public int getScale() {
        return Scale.layers(getScaleLevel());
    }

    /** Окалина, дробный уровень 0..3 — для отрисовки чешуек (столько же, сколько было видно в горне). */
    public float getScaleLevel() {
        if (metal == null) return result.isEmpty() ? 0 : Scale.level(result);
        return scale;
    }

    /** Защита бурой на том, что лежит (заготовка или деталь), тиков горна; 0 — не посыпано. */
    public int getFlux() {
        if (metal == null) return result.isEmpty() ? 0 : com.immersivesmithing.smithing.Flux.of(result);
        return flux;
    }

    /** Посыпать бурой то, что лежит: защита от окалины на минуту в горне (обновляется, если уже была). */
    public void applyFlux() {
        if (metal == null) {
            if (result.isEmpty()) return;
            com.immersivesmithing.smithing.Flux.apply(result, com.immersivesmithing.smithing.Flux.TICKS);
        } else {
            flux = com.immersivesmithing.smithing.Flux.TICKS;
        }
        markUpdated();
    }

    /** На сколько градусов вспышка огненного порошка подогревает металл. */
    public static final float BLAZE_HEAT = 90.0F;

    /**
     * Огненный порошок как флюс: вспыхивает — выжигает всю окалину (щётка не нужна), подогревает металл
     * на {@link #BLAZE_HEAT} (не выше, чем за 20 °C до пережога) и, как бура, защищает от новой окалины.
     */
    public void blazeFlux() {
        if (metal == null) {
            if (result.isEmpty()) return;
            Scale.applyLevel(result, 0);
        } else {
            scale = 0;
        }
        float t = getTemperature();
        float cap = Math.max(t, getAlloy().burnTemp - 20);
        heat = new Heat(Math.min(t + BLAZE_HEAT, cap), now());
        applyFlux();
    }

    /** Насколько выкована деталь, 0..1; −1 — шаблона нет. */
    public float getProgress() {
        if (metal == null) return -1;
        if (isPlateForging()) return Math.min(1, plateHits / (float) plateHitsNeeded());
        return getTargetCells().map(c -> Stretch.progress(metal, c, Metal.blank(material))).orElse(-1.0F);
    }

    // ---------- Мусор ----------

    public static final int MAX_DEBRIS = 48;
    private int debris;

    @Override
    public int getDebris() {
        return debris;
    }

    public void addDebris(int count) {
        int next = Math.min(MAX_DEBRIS, debris + count);
        if (next == debris) return;
        debris = next;
        markUpdated();
    }

    @Override
    public int sweep(int count) {
        if (debris > 0) {
            debris = Math.max(0, debris - count);
            markUpdated();
        }
        return debris;
    }

    public static final int DIRTY_AT = 24;

    @Override
    public int dirtyAt() {
        return DIRTY_AT;
    }

    /** Проход щёткой: слой окалины долой (с заготовки или с детали). */
    public int brush() {
        if (metal == null && !result.isEmpty()) {
            float left = Scale.brushed(Scale.level(result));
            Scale.applyLevel(result, left);
            markUpdated();
            return Scale.layers(left);
        }
        if (scale > 0) {
            scale = Scale.brushed(scale);
            markUpdated();
        }
        return Scale.layers(scale);
    }

    public Direction getFacing() {
        return getBlockState().getValue(SmithingAnvilBlock.FACING);
    }

    // ---------- Металл ----------

    /** Кузнечная заготовка (или слиток) кладётся только на пустую наковальню. */
    public boolean canAcceptIngot(ItemStack stack) {
        return isEmpty();
    }

    public void addIngot(ItemStack stack) {
        metal = Metal.blank(stack.getItem());
        material = stack.getItem();
        modified = false;
        targetId = null;
        heat = new Heat(level == null ? Heat.AMBIENT : Heat.of(stack, level), now());
        scale = Scale.level(stack);
        flux = com.immersivesmithing.smithing.Flux.of(stack);
        resetRhythm();
        plateHits = stack.getOrDefault(ModDataComponents.PLATE_HITS.get(), 0);
        plateLayers = stack.getOrDefault(ModDataComponents.TEMPER_LAYERS.get(), List.of());
        if (isPlateForging()) {
            // сборная пластина ложится пластиной, форма выбрана сразу — её только проковывают
            List<RecipeHolder<AnvilForgingRecipe>> recipes = availableRecipes();
            if (!recipes.isEmpty()) {
                targetId = recipes.get(0).id();
                metal = Metal.fromCells(recipes.get(0).value().cells());
            }
        }
        markUpdated();
    }

    // ---------- Проковка сборной пластины ----------

    /** Точных ударов по сборной пластине: столько уже нанесено. */
    private int plateHits;
    /** Закалка пластин, из которых сложена проковываемая пластина — переходит в прокованную. */
    private List<com.immersivesmithing.smithing.Tempering.Layer> plateLayers = List.of();

    private void putLayers(ItemStack out) {
        if (!plateLayers.isEmpty()) out.set(ModDataComponents.TEMPER_LAYERS.get(), plateLayers);
    }
    public static final int REINFORCED_HITS = 10, COMPOSITE_HITS = 10;

    /** На наковальне непрокованная сборная пластина: её не вытягивают, а проковывают ударами по всей площади. */
    public boolean isPlateForging() {
        return metal != null && material != null && com.immersivesmithing.smithing.Blanks.isUnforgedPlate(material);
    }

    /** Сколько точных ударов нужно: и усиленной, и композитной — 10. */
    public int plateHitsNeeded() {
        for (var l : com.immersivesmithing.registry.ModItems.UNFORGED_PLATES) {
            if (material == l.get(1).get()) return COMPOSITE_HITS;
        }
        return REINFORCED_HITS;
    }

    /** Участок пластины под следующий удар {minX, minZ, maxX, maxZ} в клетках; null — не проковка пластины. */
    @Nullable
    public int[] plateSpot() {
        if (!isPlateForging()) return null;
        int x0 = 99, z0 = 99, x1 = -1, z1 = -1;
        for (Metal.Px p : metal.pixels()) {
            x0 = Math.min(x0, p.cellX());
            z0 = Math.min(z0, p.cellZ());
            x1 = Math.max(x1, p.cellX());
            z1 = Math.max(z1, p.cellZ());
        }
        if (x1 < 0) return null;
        // молот (и кольцо) — в одном положении, как при обычной ковке: всё время середина пакета
        int spot = 4;
        int gx = spot % 3, gz = spot / 3;
        float w = (x1 - x0 + 1) / 3.0F, d = (z1 - z0 + 1) / 3.0F;
        return new int[]{x0 + Math.round(gx * w), z0 + Math.round(gz * d),
                x0 + Math.round((gx + 1) * w) - 1, z0 + Math.round((gz + 1) * d) - 1};
    }

    /** Удар по пластине: точный — засчитан (следующий — по другому участку), неточный — не считается. */
    private StrikeResult strikePlate(RhythmForging.Zone zone) {
        Optional<RecipeHolder<AnvilForgingRecipe>> target = getTargetRecipe();
        if (target.isEmpty()) return StrikeResult.NO_EFFECT;
        if (zone == RhythmForging.Zone.RED) return StrikeResult.MISSED;
        // мешает только видимая окалина (слоями — как в подсказке и сцене); невидимый налёт < VISIBLE ковке не мешает
        if (getScale() > 0) return StrikeResult.SCALED;
        if (!canForge()) return StrikeResult.TOO_COLD;
        if (zone == RhythmForging.Zone.YELLOW) return StrikeResult.BENT;
        float temperature = heat.onAnvilAt(now());
        modified = true;
        hits++;
        plateHits++;
        if (plateHits >= plateHitsNeeded()) {
            result = Heat.apply(target.get().value().result().copy(), temperature, now());
            putLayers(result);
            Scale.applyLevel(result, scale);
            com.immersivesmithing.smithing.Flux.apply(result, flux);
            clearWorkpiece();
            markUpdated();
            return StrikeResult.COMPLETED;
        }
        markUpdated();
        return StrikeResult.CHANGED;
    }

    public boolean loadWorkpiece(ItemStack stack) {
        WorkpieceData data = stack.get(ModDataComponents.WORKPIECE.get());
        if (data == null || !isEmpty()) return false;
        material = data.material();
        metal = data.metal();
        modified = true;
        targetId = data.target().orElse(null);
        heat = new Heat(level == null ? Heat.AMBIENT : Heat.of(stack, level), now());
        scale = Scale.level(stack);
        flux = com.immersivesmithing.smithing.Flux.of(stack);
        resetRhythm();
        // поковка старой механики (вытягивание) — пиксели встают по ближайшим клеткам
        metal = Stretch.normalize(metal);
        advanceStrip();
        markUpdated();
        return true;
    }

    public boolean placePart(ItemStack stack) {
        if (!isEmpty() || !(com.immersivesmithing.smithing.ToolParts.isPart(stack)
                || com.immersivesmithing.smithing.Scrap.is(stack))) return false;
        result = stack.copyWithCount(1);
        markUpdated();
        return true;
    }

    public ItemStack takeContents() {
        ItemStack out;
        if (!result.isEmpty()) {
            out = result;
            result = ItemStack.EMPTY;
        } else if (metal != null && material != null) {
            int progress = Math.round(Math.max(0, getProgress()) * 100);
            if (isPlateForging()) {
                // пластина остаётся пластиной; нанесённые удары помнит сама
                out = new ItemStack(material);
                if (plateHits > 0) out.set(ModDataComponents.PLATE_HITS.get(), plateHits);
                putLayers(out);
            } else {
                out = !modified ? new ItemStack(material) : WorkpieceItem.create(material, metal, targetId, progress);
            }
            Heat.apply(out, heat.onAnvilAt(now()), now());
            Scale.applyLevel(out, scale);
            com.immersivesmithing.smithing.Flux.apply(out, flux);
            clearWorkpiece();
        } else {
            return ItemStack.EMPTY;
        }
        markUpdated();
        return out;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SmithingAnvilBlockEntity anvil) {
        if (level.getGameTime() % 10 != 0) return;
        // вода налилась или натекла на наковальню — горячее закаливается (готовая деталь) или сразу остывает
        if (!anvil.isEmpty() && com.immersivesmithing.smithing.WaterQuench.wet(level, pos)
                && level instanceof net.minecraft.server.level.ServerLevel server) {
            long now = level.getGameTime();
            net.minecraft.world.phys.Vec3 at = net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0, 0.3, 0);
            if (!anvil.result.isEmpty()) {
                var r = com.immersivesmithing.smithing.WaterQuench.douse(server, anvil.result,
                        com.immersivesmithing.smithing.Tempering.Medium.WATER, at);
                if (r != null) {
                    anvil.result = r.get(0).isEmpty() ? ItemStack.EMPTY : r.get(0).copyWithCount(1);
                    for (int k = 1; k < r.size(); k++) net.minecraft.world.Containers.dropItemStack(level, at.x, at.y, at.z, r.get(k));
                    anvil.markUpdated();
                }
            } else if (anvil.metal != null) {
                float t = anvil.heat.onAnvilAt(now);
                if (t > Heat.AMBIENT + 5) {
                    if (t >= com.immersivesmithing.smithing.WaterQuench.HOT) com.immersivesmithing.smithing.WaterQuench.fx(server, at, t);
                    anvil.heat = new Heat(Heat.AMBIENT, now);
                    anvil.markUpdated();
                }
            }
        }
        // под дождём металл на наковальне остывает втрое быстрее
        if (!anvil.isEmpty() && com.immersivesmithing.smithing.Rain.at(level, pos.above())) {
            long now = level.getGameTime();
            if (!anvil.result.isEmpty()) {
                if (com.immersivesmithing.smithing.Rain.coolItem(anvil.result, level, 10)) anvil.markUpdated();
            } else if (anvil.metal != null) {
                float t = anvil.heat.onAnvilAt(now);
                if (t > Heat.AMBIENT + 0.5F) {
                    anvil.heat = new Heat(com.immersivesmithing.smithing.Rain.extra(t, Heat.ANVIL_COOL_PER_TICK, 10), now);
                    anvil.markUpdated();
                }
            }
        }
        int light = anvil.isEmpty() ? 0 : Heat.lightLevel(anvil.getTemperature());
        if (state.getValue(SmithingAnvilBlock.GLOW) != light) {
            level.setBlock(pos, state.setValue(SmithingAnvilBlock.GLOW, light), Block.UPDATE_CLIENTS);
        }
    }

    private long now() {
        return level == null ? 0 : level.getGameTime();
    }

    private void resetRhythm() {
        strikeStrip = -1;
        strikeDir = 1;
    }

    private void clearWorkpiece() {
        metal = null;
        material = null;
        modified = false;
        targetId = null;
        scale = 0;
        flux = 0;
        plateHits = 0;
        hits = 0;
        plateLayers = List.of();
        resetRhythm();
    }

    /** Сколько ударов пришлось по этой заготовке (первые — самые искристые: с неё слетает корка). */
    private int hits;

    public int getHits() {
        return hits;
    }

    // ---------- Шаблоны ----------

    public List<RecipeHolder<AnvilForgingRecipe>> availableRecipes() {
        if (level == null || material == null) return List.of();
        ItemStack probe = new ItemStack(material);
        return level.getRecipeManager().getAllRecipesFor(ModRecipes.ANVIL_FORGING.get()).stream()
                .filter(h -> h.value().ingredient().test(probe))
                .sorted(Comparator.comparing(h -> h.id().toString()))
                .toList();
    }

    @SuppressWarnings("unchecked")
    public Optional<RecipeHolder<AnvilForgingRecipe>> getTargetRecipe() {
        if (level == null || targetId == null) return Optional.empty();
        return level.getRecipeManager().byKey(targetId)
                .filter(h -> h.value() instanceof AnvilForgingRecipe)
                .map(h -> (RecipeHolder<AnvilForgingRecipe>) h);
    }

    /** Ставит шаблон: металл просто начнёт тянуться к новой форме (незакреплённые отклонения откатываются). */
    public boolean setTarget(ResourceLocation id) {
        for (RecipeHolder<AnvilForgingRecipe> recipe : availableRecipes()) {
            if (!recipe.id().equals(id)) continue;
            if (!id.equals(targetId)) {
                resetRhythm();
                targetId = id;
                // металл остаётся где есть: к форме его деформируют удары — лишнее за краями втягивается,
                // внутри формы растёт новое (Stretch.green)
                if (metal != null) metal = Stretch.normalize(metal);
                advanceStrip();
                markUpdated();
            }
            return true;
        }
        return false;
    }

    public Optional<RecipeHolder<AnvilForgingRecipe>> cycleTarget(int delta) {
        List<RecipeHolder<AnvilForgingRecipe>> recipes = availableRecipes();
        if (recipes.isEmpty()) return Optional.empty();
        int current = -1;
        for (int i = 0; i < recipes.size(); i++) if (recipes.get(i).id().equals(targetId)) current = i;
        if (current < 0) current = delta > 0 ? -1 : 0;
        RecipeHolder<AnvilForgingRecipe> next = recipes.get(Math.floorMod(current + delta, recipes.size()));
        setTarget(next.id());
        return Optional.of(next);
    }

    // ---------- Ковка ----------

    /** Удар в ритм: зона шкалы решает, что будет с полосой металла под молотом (см. {@link Stretch}). */
    public StrikeResult strike(RhythmForging.Zone zone, RandomSource random) {
        if (metal == null) return StrikeResult.NO_EFFECT;
        if (isPlateForging()) return strikePlate(zone);
        Optional<RecipeHolder<AnvilForgingRecipe>> target = getTargetRecipe();
        if (target.isEmpty()) return StrikeResult.NO_EFFECT;
        if (zone == RhythmForging.Zone.RED) return StrikeResult.MISSED;
        // мешает только видимая окалина (слоями — как в подсказке и сцене); невидимый налёт < VISIBLE ковке не мешает
        if (getScale() > 0) return StrikeResult.SCALED;
        if (!canForge()) return StrikeResult.TOO_COLD;
        float temperature = heat.onAnvilAt(now());
        modified = true;
        hits++;
        List<Integer> cells = target.get().value().cells();
        if (strikeStrip < 0) advanceStrip();
        if (strikeStrip < 0 && !Stretch.done(metal, cells)) return StrikeResult.NO_EFFECT;
        // форма уже заполнена (деталь не больше заготовки) — точный удар сразу её завершает
        if (strikeStrip < 0) strikeStrip = 0;

        if (zone == RhythmForging.Zone.YELLOW) {
            // неточный удар откатывает рост: самые новые пиксели втягиваются обратно
            metal = Stretch.yellow(metal, Metal.blank(material).size());
            advanceStrip();
            markUpdated();
            return StrikeResult.BENT;
        }

        // точный удар: из металла под молотом вырастают новые пиксели
        Stretch.Result r = Stretch.green(metal, cells, strikeStrip);
        metal = r.metal();
        trimmed += r.merged();
        dropTrimmed();

        if (Stretch.done(metal, cells)) {
            result = Heat.apply(target.get().value().result().copy(), temperature, now());
            Scale.applyLevel(result, scale);
            com.immersivesmithing.smithing.Flux.apply(result, flux);
            clearWorkpiece();
            markUpdated();
            return StrikeResult.COMPLETED;
        }
        advanceStrip();
        markUpdated();
        return StrikeResult.CHANGED;
    }

    /** Слившийся лишний металл отлетает самородками. */
    private void dropTrimmed() {
        if (level == null || level.isClientSide) {
            trimmed = 0;
            return;
        }
        Item nugget = material == com.immersivesmithing.registry.ModItems.IRON_BLANK.get()
                || material == com.immersivesmithing.registry.ModItems.SMALL_IRON_BLANK.get() || material == Items.IRON_INGOT
                ? Items.IRON_NUGGET : material == Items.GOLD_INGOT ? Items.GOLD_NUGGET : null;
        while (trimmed >= PIXELS_PER_NUGGET) {
            trimmed -= PIXELS_PER_NUGGET;
            if (nugget == null) continue;
            var entity = new net.minecraft.world.entity.item.ItemEntity(level,
                    worldPosition.getX() + 0.5, worldPosition.getY() + AnvilGeometry.SURFACE_Y + 0.1,
                    worldPosition.getZ() + 0.5, new ItemStack(nugget));
            entity.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.15, 0.2, (level.random.nextDouble() - 0.5) * 0.15);
            level.addFreshEntity(entity);
        }
    }

    // ---------- Форма блока ----------

    public VoxelShape getWorkpieceShape() {
        if (shapeCache == null) {
            fullShape = null;
            VoxelShape shape = Shapes.empty();
            if (metal != null) {
                boolean[] seen = new boolean[256];
                Direction facing = getFacing();
                for (Metal.Px p : metal.pixels()) {
                    int x = Math.max(0, Math.min(15, p.cellX())), z = Math.max(0, Math.min(15, p.cellZ()));
                    seen[x + z * 16] = true;
                }
                // по рядам: сплошной отрезок ряда — одна коробка (меньше склеек, чем по клетке)
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (!seen[x + z * 16]) continue;
                        int end = x;
                        while (end + 1 < 16 && seen[end + 1 + z * 16]) end++;
                        var box = AnvilGeometry.columnBox(x, z, 1).minmax(AnvilGeometry.columnBox(end, z, 1));
                        shape = Shapes.joinUnoptimized(shape,
                                Shapes.create(AnvilGeometry.localBoxToWorld(box, facing)), BooleanOp.OR);
                        x = end;
                    }
                }
            }
            shapeCache = shape.optimize();
        }
        return shapeCache;
    }

    /** Форма наковальни вместе с заготовкой (для выделения и кликов) — считается раз на изменение, а не каждый кадр. */
    @Nullable private VoxelShape fullShape, fullShapeBase;

    public VoxelShape fullShape(VoxelShape base) {
        VoxelShape work = getWorkpieceShape();
        if (fullShape == null || fullShapeBase != base) {
            fullShapeBase = base;
            fullShape = Shapes.or(base, work);
        }
        return fullShape;
    }

    private void markUpdated() {
        shapeCache = null;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ---------- Плавное движение пикселей (только клиент) ----------

    /** Где пиксели сейчас нарисованы: номер → {x, z} в долях клетки; догоняют настоящее положение. */
    private final Map<Integer, float[]> shown = new HashMap<>();
    private long shownFrame = -1;
    private float shownTime;

    /**
     * Положение пикселя для отрисовки (в клетках): плавно догоняет настоящее, ~0,25 с на путь. Вызывать раз за
     * кадр для всех пикселей — время кадра берётся из renderTime.
     */
    public float[] shownPos(Metal.Px p, float renderTime) {
        if (renderTime != shownTime) {
            float dt = shownTime == 0 ? 1 : Math.max(0, Math.min(0.25F, renderTime - shownTime));
            shownTime = renderTime;
            shownFrame++;
            for (var e : shown.entrySet()) e.getValue()[2] = dt;
        }
        float[] s = shown.get(p.id());
        float tx = p.x() / (float) Metal.SUB, tz = p.z() / (float) Metal.SUB;
        if (s == null) {
            s = new float[]{tx, tz, 0};
            shown.put(p.id(), s);
            return s;
        }
        float k = 1 - (float) Math.exp(-s[2] * 12.0F);
        s[2] = 0;
        s[0] += (tx - s[0]) * k;
        s[1] += (tz - s[1]) * k;
        return s;
    }

    /** Непрозрачность клеток листа металла и их последний цвет — клетки плавно проявляются и тают (~0,15 с). */
    private final float[] cellAlpha = new float[256];
    private final int[] cellSrc = filled(new int[256]);
    private float cellTime;

    private static int[] filled(int[] a) {
        java.util.Arrays.fill(a, -1);
        return a;
    }

    /**
     * Откуда клетка растёт (или куда втягивается): направление к соседу-родителю (индекс в MetalRenderer.DIRS:
     * +X, −X, +Z, −Z), −1 — просто проявляется.
     */
    private final int[] cellDir = filled(new int[256]);
    private final boolean[] cellOn = new boolean[256];
    /** Скорость роста клетки: ~0,4 с от грани родителя до полной клетки. */
    private static final float GROW_SPEED = 2.5F;
    private static final int[][] GROW_DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Обновить степень появления клеток по занятым в этом кадре (time — секунды кадра). */
    public float[] fadeCells(int[] occ, float time) {
        boolean first = cellTime == 0;
        float dt = first ? 1 : Math.max(0, Math.min(0.25F, time - cellTime));
        if (time != cellTime) {
            cellTime = time;
            for (int c = 0; c < 256; c++) {
                boolean on = occ[c] >= 0;
                if (on != cellOn[c] && !first) {
                    // появилась — растёт из соседа, что был раньше; пропала — втягивается в соседа, что остался
                    int dir = -1;
                    for (int d = 0; d < 4 && dir < 0; d++) {
                        int nx = (c & 15) + GROW_DIRS[d][0], nz = (c >> 4) + GROW_DIRS[d][1];
                        if (nx < 0 || nx > 15 || nz < 0 || nz > 15) continue;
                        int n = nx + nz * 16;
                        if (on ? cellOn[n] : occ[n] >= 0) dir = d;
                    }
                    // клетка ещё в середине роста — не меняем направление, чтобы не дёргалась
                    if (cellAlpha[c] <= 0.01F || cellAlpha[c] >= 0.99F || cellDir[c] < 0) cellDir[c] = dir;
                }
            }
            for (int c = 0; c < 256; c++) {
                if (occ[c] >= 0) {
                    cellSrc[c] = occ[c];
                    cellAlpha[c] = Math.min(1, cellAlpha[c] + dt * GROW_SPEED);
                } else {
                    cellAlpha[c] = Math.max(0, cellAlpha[c] - dt * GROW_SPEED);
                }
                cellOn[c] = occ[c] >= 0;
            }
        }
        return cellAlpha;
    }

    public int[] cellDirs() {
        return cellDir;
    }

    public int[] lastCellSrc() {
        return cellSrc;
    }

    // ---------- Переход «заготовка → деталь» (только клиент) ----------

    public static final int FADE_TICKS = 48;

    public record CompletionFade(Metal metal, Item material, long startTick) {}

    /** Тик, в котором рендерер уже выпустил искры перехода (только клиент; чтобы не сыпать их каждый кадр). */
    public long fadeFxTick = -1;

    @Nullable private CompletionFade fade;

    @Nullable
    public CompletionFade getFade() {
        if (fade != null && level != null && level.getGameTime() - fade.startTick() > FADE_TICKS) fade = null;
        return fade;
    }

    // ---------- Сохранение ----------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (metal != null && material != null) {
            tag.putString("Material", BuiltInRegistries.ITEM.getKey(material).toString());
            tag.putIntArray("Metal", metal.pack());
        }
        tag.putBoolean("Modified", modified);
        if (targetId != null) tag.putString("Target", targetId.toString());
        CompoundTag heatTag = new CompoundTag();
        heatTag.putFloat("T", heat.temperature());
        heatTag.putLong("Time", heat.time());
        tag.put("Heat", heatTag);
        tag.putFloat("Scale", scale);
        tag.putInt("Flux", flux);
        tag.putInt("Debris", debris);
        tag.putInt("StrikeStrip", strikeStrip);
        tag.putInt("StrikeDir", strikeDir);
        tag.putInt("Trimmed", trimmed);
        tag.putInt("PlateHits", plateHits);
        tag.putInt("Hits", hits);
        if (!plateLayers.isEmpty()) {
            com.immersivesmithing.smithing.Tempering.Layer.CODEC.listOf().encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, plateLayers)
                    .result().ifPresent(t -> tag.put("PlateLayers", t));
        }
        tag.put("Result", result.saveOptional(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        Metal prevMetal = metal;
        Item prevMaterial = material;
        boolean hadResult = !result.isEmpty();
        super.loadAdditional(tag, registries);
        material = null;
        metal = null;
        if (tag.contains("Material") && tag.contains("Metal")) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(tag.getString("Material")));
            if (item != Items.AIR) {
                material = item;
                metal = Metal.unpack(tag.getIntArray("Metal"));
            }
        }
        modified = tag.getBoolean("Modified");
        targetId = tag.contains("Target") ? ResourceLocation.tryParse(tag.getString("Target")) : null;
        CompoundTag heatTag = tag.getCompound("Heat");
        heat = heatTag.contains("T") ? new Heat(heatTag.getFloat("T"), heatTag.getLong("Time")) : new Heat(Heat.AMBIENT, 0);
        result = ItemStack.parseOptional(registries, tag.getCompound("Result"));
        scale = tag.getFloat("Scale");
        flux = tag.getInt("Flux");
        debris = tag.getInt("Debris");
        strikeStrip = tag.contains("StrikeStrip") ? tag.getInt("StrikeStrip") : -1;
        strikeDir = tag.getInt("StrikeDir") < 0 ? -1 : 1;
        trimmed = tag.getInt("Trimmed");
        plateHits = tag.getInt("PlateHits");
        hits = tag.getInt("Hits");
        plateLayers = tag.contains("PlateLayers")
                ? com.immersivesmithing.smithing.Tempering.Layer.CODEC.listOf().parse(net.minecraft.nbt.NbtOps.INSTANCE, tag.get("PlateLayers"))
                        .result().orElse(List.of())
                : List.of();
        shapeCache = null;
        if (level != null && level.isClientSide) {
            if (prevMetal != null && prevMaterial != null && metal == null && !hadResult && !result.isEmpty()) {
                fade = new CompletionFade(prevMetal, prevMaterial, level.getGameTime());
            } else if (result.isEmpty()) {
                fade = null;
            }
            // заготовки нет или положили новую — забываем, где были пиксели и клетки прошлой: иначе новая на миг
            // принимала форму прошлой детали и «втягивалась» из неё
            if (metal == null || prevMetal == null || prevMaterial != material) resetShown();
        }
    }

    /** Сбросить плавное движение пикселей и проявление клеток (только клиент). */
    private void resetShown() {
        shown.clear();
        shownTime = 0;
        cellTime = 0;
        java.util.Arrays.fill(cellAlpha, 0);
        java.util.Arrays.fill(cellOn, false);
        java.util.Arrays.fill(cellSrc, -1);
        java.util.Arrays.fill(cellDir, -1);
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
