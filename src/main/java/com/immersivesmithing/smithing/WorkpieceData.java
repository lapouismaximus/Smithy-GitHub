package com.immersivesmithing.smithing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import java.util.Optional;

/**
 * Недокованная заготовка, снятая с наковальни: из чего, её металл (пиксели), что из неё куют и насколько
 * выковано (0..100 %, по нему выбирается текстура промежуточной стадии).
 */
public record WorkpieceData(Item material, Metal metal, Optional<ResourceLocation> target, int progress) {
    public static final Codec<WorkpieceData> CODEC = RecordCodecBuilder.create(i -> i.group(
            BuiltInRegistries.ITEM.byNameCodec().fieldOf("material").forGetter(WorkpieceData::material),
            Metal.CODEC.fieldOf("metal").forGetter(WorkpieceData::metal),
            ResourceLocation.CODEC.optionalFieldOf("target").forGetter(WorkpieceData::target),
            Codec.intRange(0, 100).optionalFieldOf("progress", 0).forGetter(WorkpieceData::progress)
    ).apply(i, WorkpieceData::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, WorkpieceData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.registry(Registries.ITEM), WorkpieceData::material,
            Metal.STREAM_CODEC, WorkpieceData::metal,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs::optional), WorkpieceData::target,
            ByteBufCodecs.VAR_INT, WorkpieceData::progress,
            WorkpieceData::new);
}
