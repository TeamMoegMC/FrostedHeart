package com.teammoeg.frostedresearch.knowledge.definition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/**
 * Behavior gates; legacy links inherit them unless they declare route-specific knowledge.
 *
 * @param hinted whether dreams, talks and the desk may point the player to the idea. Turn it off for an idea that only
 *               some players' deeds bring about, such as having killed someone: a hint would send everyone else nowhere
 */
public record IdeaAcquisition(List<Trigger> triggers, List<KnowledgeCondition> required,
        List<KnowledgeCondition> optional, Optional<Double> chance, Optional<Double> optionalBonus,
        List<WeightedBonus> weightedBonuses, boolean hinted) {
    public IdeaAcquisition(List<Trigger> triggers, List<KnowledgeCondition> required,
            List<KnowledgeCondition> optional, Optional<Double> chance, Optional<Double> optionalBonus,
            List<WeightedBonus> weightedBonuses) {
        this(triggers, required, optional, chance, optionalBonus, weightedBonuses, true);
    }
    public IdeaAcquisition(List<Trigger> triggers, List<KnowledgeCondition> required,
            List<KnowledgeCondition> optional, Optional<Double> chance) {
        this(triggers, required, optional, chance, Optional.empty(), List.of());
    }

    public static final IdeaAcquisition NONE = new IdeaAcquisition(List.of(), List.of(), List.of(), Optional.empty());
    // JsonOps accepts booleans as numbers; author probabilities must be actual finite numeric values.
    private static final Codec<Double> PROBABILITY = Codec.PASSTHROUGH.comapFlatMap(raw -> {
        var json = raw.convert(com.mojang.serialization.JsonOps.INSTANCE).getValue();
        if (!json.isJsonPrimitive() || !json.getAsJsonPrimitive().isNumber())
            return com.mojang.serialization.DataResult.error(() -> "chance must be a number in [0,1]");
        double value = json.getAsDouble();
        return Double.isFinite(value) && value >= 0 && value <= 1 ? com.mojang.serialization.DataResult.success(value)
            : com.mojang.serialization.DataResult.error(() -> "chance must be a finite number in [0,1]");
    }, value -> new com.mojang.serialization.Dynamic<>(com.mojang.serialization.JsonOps.INSTANCE, new com.google.gson.JsonPrimitive(value)));
    public static final Codec<IdeaAcquisition> CODEC = RecordCodecBuilder.create(i -> i.group(
        ProjectRequirement.field(Trigger.CODEC.listOf(), "triggers", List.of()).forGetter(IdeaAcquisition::triggers),
        ProjectRequirement.field(KnowledgeCondition.CODEC.listOf(), "required", List.of()).forGetter(IdeaAcquisition::required),
        ProjectRequirement.field(KnowledgeCondition.CODEC.listOf(), "optional", List.of()).forGetter(IdeaAcquisition::optional),
        KnowledgeKey.strictOptionalField(PROBABILITY, "chance").forGetter(IdeaAcquisition::chance),
        KnowledgeKey.strictOptionalField(PROBABILITY, "optional_bonus").forGetter(IdeaAcquisition::optionalBonus),
        ProjectRequirement.field(WeightedBonus.CODEC.listOf(), "weighted_bonuses", List.of()).forGetter(IdeaAcquisition::weightedBonuses),
        ProjectRequirement.field(Codec.BOOL, "hinted", true).forGetter(IdeaAcquisition::hinted)
    ).apply(i, IdeaAcquisition::new));
    /**
     * One probability bonus shared by any matching condition in the group.
     *
     * <p>{@code condition} is the primary predicate. {@code alternatives} are OR predicates; matching any number
     * of them still adds {@code bonus} once.</p>
     */
    public record WeightedBonus(KnowledgeCondition condition, double bonus, List<KnowledgeCondition> alternatives) {
        public static final Codec<WeightedBonus> CODEC = RecordCodecBuilder.create(i -> i.group(
            KnowledgeCondition.CODEC.fieldOf("condition").forGetter(WeightedBonus::condition),
            PROBABILITY.fieldOf("bonus").forGetter(WeightedBonus::bonus),
            ProjectRequirement.field(KnowledgeCondition.CODEC.listOf(), "alternatives", List.of()).forGetter(WeightedBonus::alternatives)
        ).apply(i, WeightedBonus::new));
    }
    /** A matching entrance gets one roll per action, with its batch probability spread over actionsPerBatch. */
    public record Trigger(ResourceLocation event, Optional<KnowledgeCondition> subject,
                          Optional<BlockInteraction> interaction, int actionsPerBatch) {
        public static final Codec<Trigger> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("event").forGetter(Trigger::event),
            KnowledgeKey.strictOptionalField(KnowledgeCondition.CODEC, "subject").forGetter(Trigger::subject),
            KnowledgeKey.strictOptionalField(BlockInteraction.CODEC, "interaction").forGetter(Trigger::interaction),
            ProjectRequirement.field(Codec.intRange(1, Integer.MAX_VALUE), "actions_per_batch", 1).forGetter(Trigger::actionsPerBatch)
        ).apply(i, Trigger::new));

        public Trigger(ResourceLocation event, Optional<KnowledgeCondition> subject) {
            this(event, subject, Optional.empty(), 1);
        }
    }
    public IdeaAcquisition {
        triggers = List.copyOf(triggers);
        required = List.copyOf(required);
        optional = List.copyOf(optional);
        weightedBonuses = List.copyOf(weightedBonuses);
    }
    public List<KnowledgeCondition> allConditions() {
        List<KnowledgeCondition> all = new ArrayList<>(required); all.addAll(optional);
        weightedBonuses.forEach(bonus -> { all.add(bonus.condition()); all.addAll(bonus.alternatives()); });
        triggers.forEach(t -> t.subject().ifPresent(all::add)); return List.copyOf(all);
    }
}
