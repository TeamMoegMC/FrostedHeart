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
package com.teammoeg.frostedresearch.knowledge.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.gui.drawdesk.game.GenerateInfo;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 研究的一次启动及其进度；需求是否满足按当前定义判断。 / One research run and its progress, judged by current definitions.
 * <p>
 * {@code calculations} keeps the level of each won calculation game, {@code evidence} the submitted copies of the
 * observations bound to each slot, {@code experiments} the number of finished experiments and {@code labor} the
 * worker-days town researchers have put in, all keyed by requirement id. An abandoned run keeps its record but no
 * progress.
 */
public record ResearchHistory(UUID id, ResourceLocation project, List<KnowledgeKey> origins, long time, boolean completed,
                              List<KnowledgeKey> results, boolean abandoned, Map<String, List<Integer>> calculations,
                              Map<String, Map<String, Observation>> evidence, Map<String, Integer> experiments, Map<String, com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Sample> samples, StageRunState stageState,
                              Map<String, Double> labor, Map<String, PumpReport> pumpReports) {
    public static final Codec<ResearchHistory> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(ResearchHistory::id),
            ResourceLocation.CODEC.fieldOf("project").forGetter(ResearchHistory::project),
            KnowledgeKey.strictOptionalField(KnowledgeKey.CODEC.listOf(), "origins").forGetter(r -> Optional.of(r.origins())),
            KnowledgeKey.CODEC.optionalFieldOf("idea").forGetter(r -> Optional.empty()),
            Codec.LONG.fieldOf("time").forGetter(ResearchHistory::time),
            Codec.BOOL.fieldOf("completed").forGetter(ResearchHistory::completed),
            KnowledgeKey.CODEC.listOf().fieldOf("results").forGetter(ResearchHistory::results),
            Codec.BOOL.optionalFieldOf("abandoned", false).forGetter(ResearchHistory::abandoned),
            calculationProgress().forGetter(ResearchHistory::calculations),
            progress(Codec.unboundedMap(Codec.STRING, Observation.CODEC), "evidence").forGetter(ResearchHistory::evidence),
            progress(Codec.INT, "experiments").forGetter(ResearchHistory::experiments),
            progress(com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Sample.CODEC, "samples").forGetter(ResearchHistory::samples),
            KnowledgeKey.strictOptionalField(StageRunState.CODEC,"stage_state").forGetter(r -> Optional.of(r.stageState())),
            progress(Codec.DOUBLE, "labor").forGetter(ResearchHistory::labor),
            progress(PumpReport.CODEC, "pump_reports").forGetter(ResearchHistory::pumpReports)
    ).apply(i, (id, project, origins, idea, time, completed, results, abandoned, calculations, evidence, experiments, samples, stages, labor, reports) ->
        new ResearchHistory(id, project, origins.orElseGet(() -> legacyOrigins(idea)), time, completed, results, abandoned,
                calculations, evidence, experiments, samples, stages.orElseGet(StageRunState::legacy), labor, reports)));

    /** Accepted water delivery for one measured task. */
    public record PumpReport(UUID batch, int deliveredMb, boolean field) {
        public static final Codec<PumpReport> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("batch").forGetter(PumpReport::batch),
                Codec.intRange(1, 1_000_000).fieldOf("delivered_mb").forGetter(PumpReport::deliveredMb),
                Codec.BOOL.fieldOf("field").forGetter(PumpReport::field)
        ).apply(i, PumpReport::new));
    }

    /** Reads historical template IDs and writes wins as ordered Roman numeral counts. */
    static MapCodec<Map<String, List<Integer>>> calculationProgress() {
        var counts = Codec.unboundedMap(Codec.STRING, Codec.INT.listOf());
        var legacyLevel = Codec.INT.xmap(GenerateInfo::fromLegacyLevel, GenerateInfo::fromLegacyLevel);
        return RecordCodecBuilder.mapCodec(i -> i.group(
                KnowledgeKey.strictOptionalField(counts, "calculation_numbers").forGetter(
                        wins -> wins.isEmpty() ? Optional.empty() : Optional.of(wins)),
                progress(legacyLevel.listOf(), "calculations").forGetter(wins -> Map.of())
        ).apply(i, (numbers, legacy) -> numbers.orElse(legacy)));
    }

    private static List<KnowledgeKey> legacyOrigins(Optional<KnowledgeKey> idea) {
        if (idea.isEmpty()) com.teammoeg.frostedresearch.FRMain.LOGGER.warn("Research run has no origins or legacy idea; preserving its progress with empty origins");
        return idea.map(List::of).orElse(List.of());
    }

    /**
     * Empty progress is not written. Present progress that fails to decode makes the whole run unreadable, so
     * KnowledgeState sets it aside unchanged instead of loading the run without its evidence.
     */
    private static <V> MapCodec<Map<String, V>> progress(Codec<V> value, String name) {
        return KnowledgeKey.strictOptionalField(Codec.unboundedMap(Codec.STRING, value), name)
                .xmap(stored -> stored.orElse(Map.of()), map -> map.isEmpty() ? Optional.empty() : Optional.of(map));
    }

    public ResearchHistory {
        origins = origins.stream().distinct().sorted(Comparator.comparing(KnowledgeKey::toString)).toList();
        results = List.copyOf(results);
        calculations = calculations.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, e -> List.copyOf(e.getValue())));
        evidence = evidence.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, e -> Map.copyOf(e.getValue())));
        experiments = Map.copyOf(experiments);
        samples = Map.copyOf(samples);
        labor = Map.copyOf(labor);
        pumpReports = Map.copyOf(pumpReports);
    }

    public ResearchHistory(UUID id, ResourceLocation project, List<KnowledgeKey> origins, long time, boolean completed,
            List<KnowledgeKey> results, boolean abandoned, Map<String,List<Integer>> calculations,
            Map<String,Map<String,Observation>> evidence, Map<String,Integer> experiments,
            Map<String,com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Sample> samples) {
        this(id,project,origins,time,completed,results,abandoned,calculations,evidence,experiments,samples,StageRunState.legacy());
    }
    public ResearchHistory(UUID id, ResourceLocation project, List<KnowledgeKey> origins, long time,
            boolean completed, List<KnowledgeKey> results, boolean abandoned, Map<String,List<Integer>> calculations,
            Map<String,Map<String,Observation>> evidence, Map<String,Integer> experiments,
            Map<String,com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Sample> samples,
            StageRunState stageState) {
        this(id, project, origins, time, completed, results, abandoned, calculations, evidence, experiments,
                samples, stageState, Map.of());
    }

    public ResearchHistory(UUID id, ResourceLocation project, List<KnowledgeKey> origins, long time,
            boolean completed, List<KnowledgeKey> results, boolean abandoned, Map<String,List<Integer>> calculations,
            Map<String,Map<String,Observation>> evidence, Map<String,Integer> experiments,
            Map<String,com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Sample> samples,
            StageRunState stages, Map<String,Double> labor) {
        this(id, project, origins, time, completed, results, abandoned, calculations, evidence, experiments,
                samples, stages, labor, Map.of());
    }

    public ResearchHistory retainTasks(Set<String> ids) {
        return new ResearchHistory(id,project,origins,time,completed,results,abandoned,
            LegacyStageProgress.select(calculations,ids,true),LegacyStageProgress.select(evidence,ids,true),
            LegacyStageProgress.select(experiments,ids,true),LegacyStageProgress.select(samples,ids,true),stageState,
            LegacyStageProgress.select(labor,ids,true), LegacyStageProgress.select(pumpReports,ids,true));
    }
    public ResearchHistory withStages(StageRunState stages) {
        return new ResearchHistory(id,project,origins,time,completed,results,abandoned,calculations,evidence,experiments,samples,stages,labor,pumpReports);
    }

    public ResearchHistory(UUID id, ResourceLocation project, List<KnowledgeKey> origins, long time, boolean completed,
                           List<KnowledgeKey> results) {
        this(id, project, origins, time, completed, results, false, Map.of(), Map.of(), Map.of(), Map.of());
    }

    public ResearchHistory(UUID id, ResourceLocation project, KnowledgeKey idea, long time, boolean completed, List<KnowledgeKey> results) {
        this(id, project, List.of(idea), time, completed, results);
    }

    public boolean open() {
        return !completed && !abandoned;
    }

    public ResearchHistory withCalculation(String requirement, int level) {
        Map<String, List<Integer>> next = new HashMap<>(calculations);
        List<Integer> levels = new ArrayList<>(next.getOrDefault(requirement, List.of()));
        levels.add(level);
        next.put(requirement, levels);
        return new ResearchHistory(id, project, origins, time, completed, results, abandoned, next, evidence, experiments, samples, stageState, labor, pumpReports);
    }

    public ResearchHistory withEvidence(String requirement, Map<String, Observation> binding) {
        Map<String, Map<String, Observation>> next = new HashMap<>(evidence);
        next.put(requirement, binding);
        return new ResearchHistory(id, project, origins, time, completed, results, abandoned, calculations, next, experiments, samples, stageState, labor, pumpReports);
    }

    public ResearchHistory withExperiment(String requirement) {
        return withExperiment(requirement, null);
    }

    public ResearchHistory withExperiment(String requirement, PumpReport report) {
        Map<String, Integer> next = new HashMap<>(experiments);
        next.merge(requirement, 1, Integer::sum);
        Map<String, PumpReport> reports = pumpReports;
        if (report != null) {
            reports = new HashMap<>(pumpReports);
            reports.put(requirement, report);
        }
        return new ResearchHistory(id, project, origins, time, completed, results, abandoned, calculations,
                evidence, next, samples, stageState, labor, reports);
    }

    public ResearchHistory withSample(String requirement, com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Sample sample) {
        var next = new HashMap<>(samples); next.put(requirement, sample);
        return new ResearchHistory(id, project, origins, time, completed, results, abandoned, calculations, evidence, experiments, next, stageState, labor, pumpReports);
    }


    /** Adds worker-days of town labor to one requirement. */
    public ResearchHistory withLabor(String requirement, double workerDays) {
        Map<String, Double> next = new HashMap<>(labor);
        next.merge(requirement, workerDays, Double::sum);
        return new ResearchHistory(id, project, origins, time, completed, results, abandoned,
                calculations, evidence, experiments, samples, stageState, next, pumpReports);
    }

    public ResearchHistory completedWith(List<KnowledgeKey> outputs) {
        return new ResearchHistory(id, project, origins, time, true, outputs, abandoned, calculations, evidence, experiments, samples, stageState, labor, pumpReports);
    }

    public ResearchHistory abandon() {
        return new ResearchHistory(id, project, origins, time, completed, results, true, Map.of(), Map.of(), Map.of(), Map.of(), new StageRunState(stageState.order(),stageState.current(),Map.of(),Set.of()), Map.of(), pumpReports);
    }
}
