package com.immersivesmithing.advancement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/**
 * Кузнечный шаг для достижений: {@code {"trigger": "immersivesmithing:smithing_step", "conditions": {"step": "forged"}}}.
 * Шаги и где они срабатывают — {@link SmithingAdvancements}.
 */
public class SmithingStepTrigger extends SimpleCriterionTrigger<SmithingStepTrigger.Instance> {
    @Override
    public Codec<Instance> codec() {
        return Instance.CODEC;
    }

    public void trigger(ServerPlayer player, String step) {
        trigger(player, i -> i.step().equals(step));
    }

    public record Instance(Optional<ContextAwarePredicate> player, String step) implements SimpleCriterionTrigger.SimpleInstance {
        public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                Codec.STRING.fieldOf("step").forGetter(Instance::step)
        ).apply(i, Instance::new));
    }
}
