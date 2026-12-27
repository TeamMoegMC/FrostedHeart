package com.teammoeg.frostedresearch.knowledge.game;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;

import java.util.Map;
import java.util.Optional;

/**
 * One town commission on a drawing desk. A full crew takes {@code duration} game ticks.
 * Fewer qualified researchers can supply the same work over a longer period.
 */
public record DeskWork(int duration, ProjectRequirement.Researchers researchers) {
    public static final Codec<DeskWork> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(ProjectRequirement.MIN_DURATION, ProjectRequirement.MAX_DURATION)
                    .fieldOf("duration").forGetter(DeskWork::duration),
            ProjectRequirement.Researchers.CODEC.comapFlatMap(DeskWork::validateCrew, crew -> crew)
                    .fieldOf("researchers").forGetter(DeskWork::researchers)
    ).apply(i, DeskWork::new));

    /** Datapack keys are the existing completion tiers, independent of their numerical energy prices. */
    public static final Codec<Map<DeskCompletion, DeskWork>> TABLE_CODEC =
            Codec.unboundedMap(KnowledgeKey.enumCodec(DeskCompletion.class), CODEC);

    private static DataResult<ProjectRequirement.Researchers> validateCrew(ProjectRequirement.Researchers crew) {
        if (crew.count() < 1 || crew.count() > ProjectRequirement.MAX_RESEARCHERS)
            return DataResult.error(() -> "researchers.count must be 1 to " + ProjectRequirement.MAX_RESEARCHERS);
        if (crew.education() < 0 || crew.education() > ProjectRequirement.MAX_EDUCATION)
            return DataResult.error(() -> "researchers.education must be 0 to " + ProjectRequirement.MAX_EDUCATION);
        return DataResult.success(crew);
    }

    /** The current server datapack offer. Missing tiers leave manual and personal-energy play available. */
    public static Optional<DeskWork> forPrice(DeskCompletion price) {
        return price == null ? Optional.empty() : Optional.ofNullable(KnowledgeDefinitions.current().deskWork().get(price));
    }
}
