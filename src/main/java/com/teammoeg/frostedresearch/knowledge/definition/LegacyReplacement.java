package com.teammoeg.frostedresearch.knowledge.definition;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;
import java.util.List;
/** Static mapping of recorded legacy facts, not experiment history. */
public record LegacyReplacement(String research, Map<String, ResourceLocation> effects, ResourceLocation partialIdea,
                                boolean carryItemRewards, boolean importOnly, List<ResourceLocation> completionFindings,
                                boolean legacyRewardsOnly) {
    public static final Codec<LegacyReplacement> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.fieldOf("research").forGetter(LegacyReplacement::research),
        Codec.unboundedMap(Codec.STRING, ResourceLocation.CODEC).fieldOf("effects").forGetter(LegacyReplacement::effects),
        ResourceLocation.CODEC.fieldOf("partial_idea").forGetter(LegacyReplacement::partialIdea),
        Codec.BOOL.optionalFieldOf("carry_item_rewards", false).forGetter(LegacyReplacement::carryItemRewards),
        Codec.BOOL.optionalFieldOf("import_only", false).forGetter(LegacyReplacement::importOnly),
        ResourceLocation.CODEC.listOf().optionalFieldOf("completion_findings", List.of()).forGetter(LegacyReplacement::completionFindings),
        Codec.BOOL.optionalFieldOf("legacy_rewards_only", false).forGetter(LegacyReplacement::legacyRewardsOnly)
    ).apply(i, LegacyReplacement::new));
    public LegacyReplacement(String research, Map<String, ResourceLocation> effects, ResourceLocation partialIdea,
                             boolean carryItemRewards, boolean importOnly, List<ResourceLocation> completionFindings) {
        this(research, effects, partialIdea, carryItemRewards, importOnly, completionFindings, false);
    }
    public LegacyReplacement { effects = Map.copyOf(effects); completionFindings = List.copyOf(completionFindings); }
    public LegacyReplacement(String research, Map<String, ResourceLocation> effects, ResourceLocation partialIdea, boolean carryItemRewards) {
        this(research, effects, partialIdea, carryItemRewards, false, List.of());
    }
    public LegacyReplacement(String research, Map<String, ResourceLocation> effects, ResourceLocation partialIdea) {
        this(research, effects, partialIdea, false);
    }
}
