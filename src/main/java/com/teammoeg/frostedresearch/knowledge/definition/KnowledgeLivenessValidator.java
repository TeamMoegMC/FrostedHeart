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

import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * 知识图谱静态活性校验器。
 * <p>
 * 检查数据包中每个启用的想法是否具备可达获取路径与至少一条提示文案（写明 {@code hinted: false} 的除外），并从 {@code initialKnowledge}
 * 出发执行非观察前置的可达性不动点模拟，防止新增研究漏写提示或形成不可达死锁环。
 */
public final class KnowledgeLivenessValidator {
    private KnowledgeLivenessValidator() {
    }

    /**
     * Validates liveness and hint coverage for a compiled snapshot.
     *
     * @return deterministic list of diagnostic warnings (empty when every reachable idea and project is covered)
     */
    public static List<String> validate(KnowledgeDefinitions.Snapshot snapshot) {
        if (snapshot.ideas().isEmpty() && snapshot.projects().isEmpty()) return List.of();
        List<String> diagnostics = new ArrayList<>();

        // Identify experiment-review failure ideas (derived from failing another project's experiment).
        Map<ResourceLocation, List<ResourceLocation>> failureIdeaSourceProjects = new HashMap<>();
        snapshot.projects().forEach((projectId, project) -> project.orderedStages().forEach(stage ->
                stage.experimentReview().ifPresent(review ->
                        failureIdeaSourceProjects.computeIfAbsent(review.failureIdea(), ignored -> new ArrayList<>()).add(projectId))));

        // Identify legacy-only ideas whose linked projects do not require that idea to start.
        Set<ResourceLocation> legacyCarrierIdeas = new HashSet<>();
        snapshot.ideas().forEach((ideaId, idea) -> {
            if (!idea.enabled()) return;
            boolean hasLink = !snapshot.linksByOutput(ideaId).isEmpty();
            boolean hasTrigger = !idea.acquisition().triggers().isEmpty();
            boolean hasInitial = snapshot.initialKnowledge().contains(KnowledgeKey.idea(ideaId));
            boolean hasReview = failureIdeaSourceProjects.containsKey(ideaId);
            if (!hasLink && !hasTrigger && !hasInitial && !hasReview) {
                boolean requiredByAnyProject = false;
                for (ResourceLocation pId : snapshot.projectsByIdea(ideaId)) {
                    ProjectDefinition p = snapshot.projects().get(pId);
                    if (p == null) continue;
                    if (p.access().isEmpty()) {
                        requiredByAnyProject = true;
                        break;
                    }
                    var acc = p.access().get();
                    boolean inStartAll = acc.startAll().stream().map(acc.conditions()::get)
                            .filter(Objects::nonNull)
                            .anyMatch(c -> c.kind() == KnowledgeKey.Kind.IDEA && c.definition().filter(ideaId::equals).isPresent());
                    if (inStartAll) {
                        requiredByAnyProject = true;
                        break;
                    }
                }
                if (!requiredByAnyProject) legacyCarrierIdeas.add(ideaId);
            }
        });

        // 1. Check hint coverage for every active non-initial, non-legacy-carrier idea.
        snapshot.ideas().entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(ResourceLocation::toString)))
                .forEach(entry -> {
                    ResourceLocation ideaId = entry.getKey();
                    IdeaDefinition idea = entry.getValue();
                    if (!idea.enabled() || legacyCarrierIdeas.contains(ideaId)) return;
                    if (snapshot.initialKnowledge().contains(KnowledgeKey.idea(ideaId))) return;
                    List<ResourceLocation> rules = snapshot.linksByOutput(ideaId);
                    boolean hasLinkHint = rules.stream()
                            .map(snapshot.links()::get)
                            .filter(Objects::nonNull)
                            .anyMatch(r -> !r.hints().isEmpty() || r.supportsAutomaticHints());
                    boolean hasIdeaHint = !idea.hints().isEmpty();
                    boolean hasReview = failureIdeaSourceProjects.containsKey(ideaId);
                    if (rules.isEmpty() && idea.acquisition().triggers().isEmpty() && !hasReview) {
                        diagnostics.add(ideaId + ": enabled idea has no link rule, behavior trigger, or experiment review path");
                    }
                    if (!hasLinkHint && !hasIdeaHint && !hasReview && idea.acquisition().hinted()) {
                        diagnostics.add(ideaId + ": enabled idea has no hints on its link rules or idea definition");
                    }
                });

        // 2. Fixed-point reachability over non-observation prerequisites starting from initialKnowledge.
        Set<KnowledgeKey> known = new HashSet<>(snapshot.initialKnowledge());
        Set<ResourceLocation> inspirations = new HashSet<>();
        Set<ResourceLocation> reachableProjects = new HashSet<>();
        boolean progressed = true;
        while (progressed) {
            progressed = false;
            for (var rule : snapshot.links().values()) if (rule.inspirationOutput()) {
                var definition = snapshot.inspirations().get(rule.output());
                if (definition != null && definition.enabled() && nonObsSlotsMet(rule.inputs(), known, inspirations) && inspirations.add(rule.output())) progressed = true;
            }
            for (var entry : snapshot.ideas().entrySet()) {
                ResourceLocation ideaId = entry.getKey();
                IdeaDefinition idea = entry.getValue();
                KnowledgeKey key = KnowledgeKey.idea(ideaId);
                if (!idea.enabled() || known.contains(key)) continue;
                if (!understandingMet(idea, known)) continue;
                boolean canAcquire = false;
                for (ResourceLocation ruleId : snapshot.linksByOutput(ideaId)) {
                    LinkRule rule = snapshot.links().get(ruleId);
                    if (rule == null) continue;
                    if (nonObsSlotsMet(rule.inputs(), known, inspirations)) {
                        canAcquire = true;
                        break;
                    }
                }
                if (!canAcquire && !idea.acquisition().triggers().isEmpty()
                        && nonObsMet(idea.acquisition().required(), known)) {
                    canAcquire = true;
                }
                if (!canAcquire && failureIdeaSourceProjects.getOrDefault(ideaId, List.of()).stream()
                        .anyMatch(reachableProjects::contains)) {
                    canAcquire = true;
                }
                if (canAcquire && known.add(key)) progressed = true;
            }
            for (ResourceLocation projectId : snapshot.orderedProjects()) {
                if (reachableProjects.contains(projectId)) continue;
                ProjectDefinition project = snapshot.projects().get(projectId);
                if (project == null || (project.stages().isEmpty() && project.requirements().isEmpty())) continue;
                if (projectReachable(snapshot, projectId, project, known)) {
                    reachableProjects.add(projectId);
                    progressed = true;
                    for (ResourceLocation r : project.results())
                        if (known.add(KnowledgeKey.result(r))) progressed = true;
                    for (StageDefinition stage : project.orderedStages())
                        for (ResourceLocation f : stage.completionFindings())
                            if (known.add(KnowledgeKey.result(f))) progressed = true;
                }
            }
        }

        snapshot.ideas().entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(ResourceLocation::toString)))
                .forEach(entry -> {
                    ResourceLocation ideaId = entry.getKey();
                    if (!entry.getValue().enabled() || legacyCarrierIdeas.contains(ideaId)) return;
                    if (!known.contains(KnowledgeKey.idea(ideaId)))
                        diagnostics.add(ideaId + ": enabled idea is unreachable from initial knowledge");
                });
        for (ResourceLocation projectId : snapshot.orderedProjects()) {
            ProjectDefinition project = snapshot.projects().get(projectId);
            if (project == null || (project.stages().isEmpty() && project.requirements().isEmpty())) continue;
            if (!reachableProjects.contains(projectId))
                diagnostics.add(projectId + ": startable project is unreachable from initial knowledge");
        }

        diagnostics.sort(String::compareTo);
        return List.copyOf(diagnostics);
    }

    private static boolean understandingMet(IdeaDefinition idea, Set<KnowledgeKey> known) {
        for (KnowledgeKey key : idea.understanding())
            if (key.kind() != KnowledgeKey.Kind.OBSERVATION && !known.contains(key)) return false;
        return true;
    }

    private static boolean nonObsMet(List<KnowledgeCondition> conditions, Set<KnowledgeKey> known) {
        for (KnowledgeCondition c : conditions) {
            if (c.kind() == KnowledgeKey.Kind.OBSERVATION) continue;
            if (c.definition().map(id -> !known.contains(new KnowledgeKey(c.kind(), id.toString()))).orElse(true))
                return false;
        }
        return true;
    }

    private static boolean nonObsSlotsMet(List<LinkRule.Slot> slots, Set<KnowledgeKey> known, Set<ResourceLocation> inspirations) {
        return slots.stream().allMatch(slot -> materialReachable(slot, known, inspirations));
    }
    private static boolean materialReachable(LinkRule.Slot slot, Set<KnowledgeKey> known, Set<ResourceLocation> inspirations) {
        if (slot.materialTag().isPresent()) return slot.alternatives().stream().anyMatch(s -> materialReachable(s, known, inspirations));
        if (slot.inspiration()) return slot.definition().filter(inspirations::contains).isPresent();
        return slot.nonObservationPrerequisitesMet(known);
    }

    private static boolean projectReachable(KnowledgeDefinitions.Snapshot snapshot, ResourceLocation projectId,
                                            ProjectDefinition project, Set<KnowledgeKey> known) {
        if (project.access().isPresent()) {
            var access = project.access().get();
            boolean discovered = access.discovery().stream().map(access.conditions()::get).filter(Objects::nonNull)
                    .anyMatch(c -> c.kind() == KnowledgeKey.Kind.OBSERVATION
                            || c.definition().map(id -> known.contains(new KnowledgeKey(c.kind(), id.toString()))).orElse(false));
            if (!discovered) return false;
            return access.startAll().stream().map(access.conditions()::get).filter(Objects::nonNull)
                    .allMatch(c -> c.kind() == KnowledgeKey.Kind.OBSERVATION
                            || c.definition().map(id -> known.contains(new KnowledgeKey(c.kind(), id.toString()))).orElse(false));
        }
        return snapshot.ideas().entrySet().stream()
                .anyMatch(e -> e.getValue().enabled() && e.getValue().projects().contains(projectId)
                        && known.contains(KnowledgeKey.idea(e.getKey())));
    }
}
