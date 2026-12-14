/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.definition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.datafixers.util.Either;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * 知识图谱使用的项目、成果关联与研究需求；执行进度由启动记录保存。{@code icon} 是研究列表与研究页上的物品，数据包里的项目必须写。
 * A project with its results and research requirements; progress lives in each research run. {@code icon} is the item
 * shown in the research list and page; datapack projects must give one.
 */
public record ProjectDefinition(String title, String body, List<ResourceLocation> results,
                                List<ProjectRequirement> requirements, Optional<ProjectAccess> access, List<LegacyReplacement> legacyReplacements, List<StageDefinition> stages,
                                Optional<ResourceLocation> icon) {
    private static final Codec<List<LegacyReplacement>> LEGACY_REPLACEMENTS =
            Codec.either(LegacyReplacement.CODEC, LegacyReplacement.CODEC.listOf()).xmap(
                    value -> value.map(List::of, entries -> entries),
                    entries -> entries.size() == 1 ? Either.left(entries.get(0)) : Either.right(entries));
    public static final Codec<ProjectDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("title", "").forGetter(ProjectDefinition::title),
            Codec.STRING.optionalFieldOf("body", "").forGetter(ProjectDefinition::body),
            ResourceLocation.CODEC.listOf().fieldOf("results").forGetter(ProjectDefinition::results),
            ProjectRequirement.field(ProjectRequirement.CODEC.listOf(), "requirements", List.of()).forGetter(ProjectDefinition::requirements),
            com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey.strictOptionalField(ProjectAccess.CODEC, "access").forGetter(ProjectDefinition::access),
            ProjectRequirement.field(LEGACY_REPLACEMENTS, "legacy_replacement", List.of()).forGetter(ProjectDefinition::legacyReplacements),
            ProjectRequirement.field(StageDefinition.CODEC.listOf(), "stages", List.of()).forGetter(ProjectDefinition::stages),
            ResourceLocation.CODEC.optionalFieldOf("icon").forGetter(ProjectDefinition::icon)
    ).apply(i, ProjectDefinition::new));

    public ProjectDefinition {
        stages = List.copyOf(stages);
        results = List.copyOf(results);
        requirements = List.copyOf(requirements);
        legacyReplacements = List.copyOf(legacyReplacements);
    }

    public ProjectDefinition(String title, String body, List<ResourceLocation> results, List<ProjectRequirement> requirements,
                             Optional<ProjectAccess> access, List<LegacyReplacement> legacyReplacements, List<StageDefinition> stages) {
        this(title, body, results, requirements, access, legacyReplacements, stages, Optional.empty());
    }

    public ProjectDefinition(String title, String body, List<ResourceLocation> results, List<ProjectRequirement> requirements) {
        this(title, body, results, requirements, Optional.empty(), List.of(), List.of());
    }

    public ProjectDefinition(String title, String body, List<ResourceLocation> results, List<ProjectRequirement> requirements, Optional<ProjectAccess> access) {
        this(title, body, results, requirements, access, List.of(), List.of());
    }

    public ProjectDefinition(String title, String body, List<ResourceLocation> results, List<ProjectRequirement> requirements,
            Optional<ProjectAccess> access, Optional<LegacyReplacement> legacyReplacement) {
        this(title, body, results, requirements, access, legacyReplacement.stream().toList(), List.of());
    }
    public List<StageDefinition> orderedStages() {
        return stages.isEmpty() ? List.of(new StageDefinition("main",title,"","","",requirements.stream()
            .map(r -> new StageDefinition.Task(r,false,"")).toList(),List.of(),List.of())) : stages;
    }
    public List<ProjectRequirement> allRequirements() { return orderedStages().stream().flatMap(s -> s.tasks().stream()).map(StageDefinition.Task::requirement).toList(); }
    public Optional<StageDefinition> stage(String id) { return orderedStages().stream().filter(s -> s.id().equals(id)).findFirst(); }

    /** Whether an accepted stage can grant this finding before project finalization. */
    public boolean hasStageFinding(ResourceLocation finding) {
        return stages.stream().anyMatch(stage -> stage.completionFindings().contains(finding));
    }

    public ProjectDefinition(String title, List<ResourceLocation> results) {
        this(title, "", results, List.of());
    }

    public Optional<ProjectRequirement> requirement(String id) {
        return allRequirements().stream().filter(r -> r.id().equals(id)).findFirst();
    }
}
