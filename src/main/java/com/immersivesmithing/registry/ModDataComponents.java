package com.immersivesmithing.registry;

import com.immersivesmithing.ImmersiveSmithing;
import com.immersivesmithing.smithing.Heat;
import com.immersivesmithing.smithing.WorkpieceData;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    public static final DeferredRegister<DataComponentType<?>> DATA_COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, ImmersiveSmithing.MODID);

    /** Форма и металл недокованной заготовки. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<WorkpieceData>> WORKPIECE =
            DATA_COMPONENTS.register("workpiece", () -> DataComponentType.<WorkpieceData>builder()
                    .persistent(WorkpieceData.CODEC)
                    .networkSynchronized(WorkpieceData.STREAM_CODEC)
                    .build());

    /** Температура металла (горячий слиток, заготовка, деталь). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Heat>> HEAT =
            DATA_COMPONENTS.register("heat", () -> DataComponentType.<Heat>builder()
                    .persistent(Heat.CODEC)
                    .networkSynchronized(Heat.STREAM_CODEC)
                    .build());

    /** Содержимое тигля: порошки, металл, расплавлен ли, сколько уже плавится. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.immersivesmithing.smithing.Crucible.Data>> CRUCIBLE =
            DATA_COMPONENTS.register("crucible", () -> DataComponentType.<com.immersivesmithing.smithing.Crucible.Data>builder()
                    .persistent(com.immersivesmithing.smithing.Crucible.Data.CODEC)
                    .networkSynchronized(com.immersivesmithing.smithing.Crucible.Data.STREAM_CODEC)
                    .build());

    /** Что сейчас зажато в губках клещей. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> HELD =
            DATA_COMPONENTS.register("held", () -> DataComponentType.<ItemContainerContents>builder()
                    .persistent(ItemContainerContents.CODEC)
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC)
                    .cacheEncoding()
                    .build());

    /**
     * Инструменты на петлях надетого фартука (по порядку {@link com.immersivesmithing.item.ApronTools}). Сервер
     * обновляет его по инвентарю владельца, а смена снаряжения рассылается всем, кто видит игрока, — так висящие
     * инструменты видят и другие игроки (чужой инвентарь клиенту не приходит). Не сохраняется.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> APRON_TOOLS =
            DATA_COMPONENTS.register("apron_tools", () -> DataComponentType.<ItemContainerContents>builder()
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC)
                    .cacheEncoding()
                    .build());

    /**
     * Окалина на металле после нагрева, дробный уровень: 0 — чисто, 3 — сплошная корка. Снимается металлической
     * щёткой (по слою за проход). Старые сохранения с целым числом читаются как есть.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> SCALE =
            DATA_COMPONENTS.register("scale", () -> DataComponentType.<Float>builder()
                    .persistent(com.mojang.serialization.Codec.floatRange(0, com.immersivesmithing.smithing.Scale.MAX))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.FLOAT)
                    .build());

    /**
     * Металл посыпан бурой: сколько ещё тиков горна он защищён от окалины. Тратится только в горне, пока окалина
     * могла бы нарастать ({@link com.immersivesmithing.smithing.Flux}).
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> FLUX =
            DATA_COMPONENTS.register("flux", () -> DataComponentType.<Integer>builder()
                    .persistent(com.mojang.serialization.Codec.intRange(0, 100000))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
                    .build());

    /** Деталь (или инструмент из неё) закалена — в воде или в масле. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.immersivesmithing.smithing.Tempering.Medium>> TEMPERED =
            DATA_COMPONENTS.register("tempered", () -> DataComponentType.<com.immersivesmithing.smithing.Tempering.Medium>builder()
                    .persistent(com.immersivesmithing.smithing.Tempering.Medium.CODEC)
                    .networkSynchronized(com.immersivesmithing.smithing.Tempering.Medium.STREAM_CODEC)
                    .build());

    /**
     * Закалка обычных пластин, из которых сложена усиленная / композитная пластина или броня: по слою на каждую
     * пластину (жидкость + ступень) — каждый слой — предмет набора своей жидкости.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<java.util.List<com.immersivesmithing.smithing.Tempering.Layer>>> TEMPER_LAYERS =
            DATA_COMPONENTS.register("temper_layers", () -> DataComponentType.<java.util.List<com.immersivesmithing.smithing.Tempering.Layer>>builder()
                    .persistent(com.immersivesmithing.smithing.Tempering.Layer.CODEC.listOf())
                    .networkSynchronized(com.immersivesmithing.smithing.Tempering.Layer.STREAM_CODEC
                            .apply(net.minecraft.network.codec.ByteBufCodecs.list()))
                    .build());

    /** Подкладка кованой брони: вид её кольчужных и кожаных частей и бонус. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.immersivesmithing.smithing.Padding>> ARMOR_PADDING =
            DATA_COMPONENTS.register("armor_padding", () -> DataComponentType.<com.immersivesmithing.smithing.Padding>builder()
                    .persistent(com.immersivesmithing.smithing.Padding.CODEC)
                    .networkSynchronized(com.immersivesmithing.smithing.Padding.STREAM_CODEC)
                    .build());

    /** Какая закалочная жидкость в ведре ({@link ModItems#QUENCH_BUCKET}). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.immersivesmithing.smithing.Tempering.Medium>> BUCKET_LIQUID =
            DATA_COMPONENTS.register("bucket_liquid", () -> DataComponentType.<com.immersivesmithing.smithing.Tempering.Medium>builder()
                    .persistent(com.immersivesmithing.smithing.Tempering.Medium.CODEC)
                    .networkSynchronized(com.immersivesmithing.smithing.Tempering.Medium.STREAM_CODEC)
                    .build());

    /** Ступень закалки (0 — новичка … 5 — гроссмейстерская, 6 — поверхностная), см. {@link com.immersivesmithing.smithing.Tempering}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> TEMPER_GRADE =
            DATA_COMPONENTS.register("temper_grade", () -> DataComponentType.<Integer>builder()
                    .persistent(com.mojang.serialization.Codec.intRange(0, 6))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
                    .build());

    /** Деталь отожжена в песке: качество 0 (плохой) … 4 (идеальный), см. {@link com.immersivesmithing.smithing.Annealing}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ANNEAL =
            DATA_COMPONENTS.register("anneal", () -> DataComponentType.<Integer>builder()
                    .persistent(com.mojang.serialization.Codec.intRange(0, 4))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
                    .build());


    /** Из каких деталей собран инструмент (для разборки). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> ASSEMBLY =
            DATA_COMPONENTS.register("assembly", () -> DataComponentType.<ItemContainerContents>builder()
                    .persistent(ItemContainerContents.CODEC)
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC)
                    .cacheEncoding()
                    .build());

    /** Износ рабочей части после разборки инструмента, ‰ (0 — как новая). Переходит обратно в инструмент при сборке. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> WEAR =
            DATA_COMPONENTS.register("wear", () -> DataComponentType.<Integer>builder()
                    .persistent(com.mojang.serialization.Codec.intRange(0, 1000))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
                    .build());


    /** Стержень держака / рукояти меча (и собранного из них инструмента); нет — деревянный. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.immersivesmithing.smithing.Handles.Rod>> HANDLE_ROD =
            DATA_COMPONENTS.register("handle_rod", () -> DataComponentType.<com.immersivesmithing.smithing.Handles.Rod>builder()
                    .persistent(com.immersivesmithing.smithing.Handles.Rod.CODEC)
                    .networkSynchronized(com.immersivesmithing.smithing.Handles.Rod.STREAM_CODEC)
                    .build());

    /** Обмотка рукояти меча (и меча); нет — кожаная. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.immersivesmithing.smithing.Handles.Wrap>> GRIP_WRAP =
            DATA_COMPONENTS.register("grip_wrap", () -> DataComponentType.<com.immersivesmithing.smithing.Handles.Wrap>builder()
                    .persistent(com.immersivesmithing.smithing.Handles.Wrap.CODEC)
                    .networkSynchronized(com.immersivesmithing.smithing.Handles.Wrap.STREAM_CODEC)
                    .build());

    /** Сколько точных ударов уже получила непрокованная сборная пластина (сняли догреть — счёт не теряется). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> PLATE_HITS =
            DATA_COMPONENTS.register("plate_hits", () -> DataComponentType.<Integer>builder()
                    .persistent(com.mojang.serialization.Codec.intRange(0, 1000))
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
                    .build());

    private ModDataComponents() {}
}
