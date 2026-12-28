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
package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.FRConfig;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeCondition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.link.LinkMatcher;
import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.link.TagLookup;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeEntry;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * 想法活性保障与可达前沿引导引擎。
 * <p>
 * 负责维护核心活性不变量：只要当前数据包存在该队伍尚未完成且非观察前置已就绪的新研究/新想法，
 * 则任意时刻队伍必然拥有至少一个可推进的开放研究/想法，或「随想」中立刻存在至少一条有效的新想法获取提示。
 * 同时为梦境、居民/队友讨论、绘图台细想和研究所联想提供统一的前沿筛选、分级推进与空窗顿悟逻辑。
 */
public final class KnowledgeGuidance {
    /** Prefix distinguishing idea-level acquisition hints from link-rule hints inside {@link KnowledgeState#hints()}. */
    public static final String IDEA_HINT_PREFIX = "idea_hint/";
    private static final int DEFAULT_PONDER_ENERGY_COST = 2000;
    private static final int LINK_MATCH_BUDGET = 4096;

    private KnowledgeGuidance() {
    }

    public enum Outcome {
        NONE, HINT_NEW, HINT_DEEPENED, EPIPHANY, REVISITED
    }

    /**
     * Result of one guidance step (dream, discuss, ponder, or institute fallback).
     *
     * @param status     service operation status
     * @param outcome    semantic outcome for caller messaging and reporting
     * @param source     hint source key in {@link KnowledgeState#hints()} (link rule ID or {@code idea_hint/...})
     * @param hintText   saved hint identity (authored text/key or automatic level marker)
     * @param hintMessage localized hint for chat, never the internal level marker
     * @param idea       target idea on hint or epiphany, otherwise null
     * @param subject    non-spoilery known archive key related to this hint (for institute reports), may be empty
     */
    public record GuidanceResult(KnowledgeService.Status status, Outcome outcome, ResourceLocation source,
                                 String hintText, KnowledgeKey idea, Optional<KnowledgeKey> subject, Component hintMessage) {
        public GuidanceResult(KnowledgeService.Status status, Outcome outcome, ResourceLocation source,
                              String hintText, KnowledgeKey idea, Optional<KnowledgeKey> subject) {
            this(status, outcome, source, hintText, idea, subject, Component.empty());
        }

        public boolean succeeded() {
            return status == KnowledgeService.Status.SUCCESS;
        }

        public static GuidanceResult fail(KnowledgeService.Status status) {
            return new GuidanceResult(status, Outcome.NONE, null, "", null, Optional.empty());
        }
    }

    /**
     * Read-only metadata attached to each revealed hint entry in client snapshots.
     */
    public record HintMeta(ResourceLocation source, ResourceLocation targetIdea, boolean active,
                           int level, int maxLevel, int matchedSlots, int totalSlots, Optional<Component> generated) {
    }

    /**
     * Frontier candidate representing one reachable path to an unknown idea.
     */
    public record Candidate(ResourceLocation sourceKey, ResourceLocation ruleId, ResourceLocation targetIdea,
                            List<String> hints, int revealedCount, boolean topicMatch, boolean fullyLinkable,
                            List<KnowledgeKey> fullBinding, boolean discoveredProject, Map<String, KnowledgeKey> matches,
                            int totalSlots, int prerequisiteCount, Optional<KnowledgeKey> knownSubject) {
        public int matchedSlots() { return matches.size(); }

        public int missingSlots() {
            if (totalSlots <= 0) return fullyLinkable ? 0 : 1;
            return Math.max(0, totalSlots - matchedSlots());
        }

        public double matchRatio() {
            return totalSlots <= 0 ? 0.0 : (double) matchedSlots() / totalSlots;
        }

        public boolean hasUnrevealed(int maxLevel) {
            int cap = Math.min(hints.size(), maxLevel);
            return revealedCount < cap;
        }

        public String nextUnrevealed(KnowledgeState state) {
            for (String hint : hints)
                if (!state.hasHint(hint)) return hint;
            return null;
        }
    }

    /**
     * Behavior switches for {@link #advance(KnowledgeService, KnowledgeKey, long, String, Options)}.
     */
    public record Options(boolean allowEpiphany, boolean allowRevisit, int maxLevel, boolean ignoreDailyLimit,
                          boolean deepenActiveOnly) {
    }

    /** Builds the stable hint-map key for an idea's own acquisition hints. */
    public static ResourceLocation ideaHintKey(ResourceLocation ideaId) {
        return new ResourceLocation(ideaId.getNamespace(), IDEA_HINT_PREFIX + ideaId.getPath());
    }

    /** Extracts the idea ID if {@code sourceKey} uses {@link #IDEA_HINT_PREFIX}. */
    public static Optional<ResourceLocation> ideaFromHintKey(ResourceLocation sourceKey) {
        if (sourceKey == null || !sourceKey.getPath().startsWith(IDEA_HINT_PREFIX)) return Optional.empty();
        String rest = sourceKey.getPath().substring(IDEA_HINT_PREFIX.length());
        return rest.isEmpty() ? Optional.empty() : Optional.of(new ResourceLocation(sourceKey.getNamespace(), rest));
    }

    /** Resolves declared progressive hints for either a link rule key or an {@code idea_hint/...} key. */
    public static List<String> declaredHints(ResourceLocation sourceKey,
                                             Map<ResourceLocation, LinkRule> rules,
                                             Map<ResourceLocation, IdeaDefinition> ideas) {
        var fromIdea = ideaFromHintKey(sourceKey);
        if (fromIdea.isPresent()) {
            var idea = ideas.get(fromIdea.get());
            return idea == null ? List.of() : idea.hints();
        }
        var rule = rules.get(sourceKey);
        if (rule == null) return List.of();
        if (!rule.hints().isEmpty() || !rule.supportsAutomaticHints()) return rule.hints();
        var idea = ideas.get(rule.output());
        return idea != null && !idea.hints().isEmpty() ? List.of() : AutomaticLinkHints.levels(sourceKey);
    }

    /** Resolves the target idea ID of any hint source key, if its definition still exists. */
    public static Optional<ResourceLocation> targetIdea(ResourceLocation sourceKey, KnowledgeDefinitions.Snapshot snapshot) {
        var fromIdea = ideaFromHintKey(sourceKey);
        if (fromIdea.isPresent())
            return snapshot.ideas().containsKey(fromIdea.get()) ? fromIdea : Optional.empty();
        var rule = snapshot.links().get(sourceKey);
        return rule == null ? Optional.empty() : Optional.of(rule.output());
    }

    public static int ponderEnergyCost(KnowledgeService service) {
        if (!hasOpenIdea(service)) return 0;
        return FRConfig.SERVER_CONFIG.isLoaded() ? FRConfig.SERVER.knowledgePonderEnergyCost.get() : DEFAULT_PONDER_ENERGY_COST;
    }

    public static boolean dreamEpiphanyEnabled() {
        return !FRConfig.SERVER_CONFIG.isLoaded() || FRConfig.SERVER.knowledgeDreamEpiphanyWhenStuck.get();
    }

    /**
     * Whether the team currently has at least one actionable open research run or startable project
     * (including one that becomes immediately startable by learning entries already waiting in the inbox).
     */
    public static boolean hasOpenIdea(KnowledgeService service) {
        var snapshot = KnowledgeDefinitions.current();
        if (snapshot.revision() == 0) return false;
        KnowledgeState state = service.state();
        for (var run : state.research().values())
            if (service.runActive(run)) return true;

        List<KnowledgeElement> learnableInbox = null;
        for (ResourceLocation projectId : snapshot.orderedProjects()) {
            ProjectDefinition project = snapshot.projects().get(projectId);
            if (!startableDefinition(project)) continue;
            if (ResearchRuns.completed(state, projectId) || service.legacyCompleted(projectId)
                    || ResearchRuns.resultsKnown(state, projectId)) continue;
            var access = service.projectAccess(projectId);
            if (access.startStatus() == KnowledgeService.Status.LEARNABLE) return true;
            if (state.inbox().entries().isEmpty()) continue;
            if (learnableInbox == null) learnableInbox = learnableInboxElements(service);
            if (!learnableInbox.isEmpty() && projectStartableWithInbox(projectId, project, access, learnableInbox))
                return true;
        }
        return false;
    }

    /**
     * Whether the team's journal already holds at least one still-active hint pointing to an unknown reachable frontier idea.
     */
    public static boolean hasActiveHint(KnowledgeService service) {
        var snapshot = KnowledgeDefinitions.current();
        if (snapshot.revision() == 0) return false;
        KnowledgeState state = service.state();
        if (state.hints().isEmpty()) return false;
        Set<ResourceLocation> frontierIdeas = new HashSet<>();
        for (Candidate c : reachableFrontier(service, null))
            frontierIdeas.add(c.targetIdea());
        if (frontierIdeas.isEmpty()) return false;
        for (var entry : state.hints().entrySet()) {
            if (entry.getValue().isEmpty()) continue;
            var target = targetIdea(entry.getKey(), snapshot);
            if (target.isPresent() && frontierIdeas.contains(target.get())) return true;
        }
        return false;
    }

    /**
     * Enforces the liveness invariant on state transitions without consuming any daily dream/discuss/ponder quota.
     *
     * @return {@code true} if a new frontier level-1 hint was automatically revealed
     */
    public static boolean ensureGuidance(KnowledgeService service) {
        var snapshot = KnowledgeDefinitions.current();
        if (snapshot.revision() == 0) return false;
        if (hasOpenIdea(service) || hasActiveHint(service)) return false;
        List<Candidate> frontier = reachableFrontier(service, null);
        for (Candidate candidate : frontier) {
            if (candidate.hints().isEmpty()) continue;
            String next = candidate.nextUnrevealed(service.state());
            if (next != null) {
                service.state().addHint(candidate.sourceKey(), next);
                service.notifyChanged();
                return true;
            }
        }
        return false;
    }

    /**
     * Computes the ordered frontier. Generated hints may also connect a known record to an
     * independently reachable idea, but never use another such suggestion to unlock a chain.
     */
    public static List<Candidate> reachableFrontier(KnowledgeService service, KnowledgeKey topic) {
        var snapshot = KnowledgeDefinitions.current();
        if (snapshot.revision() == 0) return List.of();
        KnowledgeState state = service.state();

        List<KnowledgeElement> activeElements = new ArrayList<>();
        Set<KnowledgeKey> activeKeys = new HashSet<>();
        for (var entry : state.archive().entries().values()) {
            KnowledgeKey key = entry.element().key();
            if (service.isActive(key)) {
                activeElements.add(entry.element());
                activeKeys.add(key);
            }
        }
        KnowledgeElement topicElement = topic != null && activeKeys.contains(topic)
                ? state.archive().entries().get(topic).element() : null;

        Map<ResourceLocation, ProjectReach> projectReachCache = new HashMap<>();
        List<Candidate> candidates = new ArrayList<>();
        Set<ResourceLocation> emittedSources = new HashSet<>();
        Map<ResourceLocation, List<ResourceLocation>> pendingIdeas = new HashMap<>();

        for (var entry : snapshot.links().entrySet()) {
            ResourceLocation ruleId = entry.getKey();
            LinkRule rule = entry.getValue();
            if (rule.inspirationOutput()) continue;
            ResourceLocation ideaId = rule.output();
            IdeaDefinition idea = snapshot.ideas().get(ideaId);
            if (idea == null || !idea.enabled() || !idea.acquisition().hinted()) continue;
            KnowledgeKey ideaKey = KnowledgeKey.idea(ideaId);
            if (state.archive().contains(ideaKey) || state.inbox().contains(ideaKey)) continue;
            if (!understandingMet(idea, activeKeys)) continue;

            ProjectReach reach = projectReachCache.computeIfAbsent(ideaId,
                    id -> evaluateProjectReach(snapshot, service, id, activeKeys));
            if (!reach.reachable) continue;

            boolean useIdeaHints = rule.hints().isEmpty() && !idea.hints().isEmpty();
            if (!nonObservationSlotsMet(rule.inputs(), activeKeys)) {
                if (!rule.hints().isEmpty() || useIdeaHints || !rule.supportsAutomaticHints()) continue;
                var missing = rule.inputs().stream().filter(slot -> !slot.nonObservationPrerequisitesMet(activeKeys)).toList();
                if (missing.stream().anyMatch(slot -> slot.kind() != KnowledgeKey.Kind.IDEA)) continue;
                pendingIdeas.put(ruleId, missing.stream().map(slot -> slot.definition().orElseThrow()).toList());
            }
            ResourceLocation sourceKey = useIdeaHints ? ideaHintKey(ideaId) : ruleId;
            if (useIdeaHints && !emittedSources.add(sourceKey)) continue;
            List<String> hints = declaredHints(sourceKey, snapshot.links(), snapshot.ideas());
            var slots = evaluateSlots(ruleId, rule, activeElements);
            if (slots.matches().isEmpty() && pendingIdeas.containsKey(ruleId)) continue;
            boolean fullyLinkable = slots.ready();
            List<KnowledgeKey> fullBinding = fullyLinkable
                    ? rule.inputs().stream().map(slot -> slots.matches().get(slot.name())).toList() : List.of();
            if (hints.isEmpty() && !fullyLinkable) continue;

            boolean topicMatch = topicElement != null && matchesTopic(topicElement, rule, idea, snapshot, ideaId);
            int revealed = countRevealed(hints, state);
            int prereqCount = countNonObservationPrereqs(rule, snapshot, ideaId);
            var first = rule.inputs().stream().map(slot -> slots.matches().get(slot.name())).filter(Objects::nonNull).findFirst();
            Optional<KnowledgeKey> knownSubject = resolveKnownSubject(topicElement, topicMatch, first,
                    List.of(), snapshot, ideaId, activeKeys);
            candidates.add(new Candidate(sourceKey, ruleId, ideaId, hints, revealed, topicMatch, fullyLinkable,
                    fullBinding, reach.discovered, slots.matches(), rule.inputs().size(), prereqCount, knownSubject));
        }

        for (var entry : snapshot.ideas().entrySet()) {
            ResourceLocation ideaId = entry.getKey();
            IdeaDefinition idea = entry.getValue();
            if (!idea.enabled() || !idea.acquisition().hinted() || idea.hints().isEmpty()) continue;
            if (idea.acquisition().triggers().isEmpty() && !snapshot.linksByOutput(ideaId).isEmpty()) continue;
            KnowledgeKey ideaKey = KnowledgeKey.idea(ideaId);
            if (state.archive().contains(ideaKey) || state.inbox().contains(ideaKey)) continue;
            if (!understandingMet(idea, activeKeys)) continue;

            ResourceLocation sourceKey = ideaHintKey(ideaId);
            if (!emittedSources.add(sourceKey)) continue;

            ProjectReach reach = projectReachCache.computeIfAbsent(ideaId,
                    id -> evaluateProjectReach(snapshot, service, id, activeKeys));
            if (!reach.reachable) continue;
            if (!nonObservationConditionsMet(idea.acquisition().required(), activeKeys)) continue;

            boolean topicMatch = topicElement != null && matchesIdeaTopic(topicElement, idea, snapshot, ideaId);
            int revealed = countRevealed(idea.hints(), state);
            int prereqCount = countIdeaNonObservationPrereqs(idea, snapshot, ideaId);
            Optional<KnowledgeKey> knownSubject = resolveKnownSubject(topicElement, topicMatch, Optional.empty(),
                    idea.acquisition().required(), snapshot, ideaId, activeKeys);
            candidates.add(new Candidate(sourceKey, null, ideaId, idea.hints(), revealed, topicMatch, false,
                    List.of(), reach.discovered, Map.of(), 0, prereqCount, knownSubject));
        }

        if (!pendingIdeas.isEmpty()) {
            Set<ResourceLocation> reachable = new HashSet<>();
            for (var candidate : candidates)
                if (!pendingIdeas.containsKey(candidate.ruleId())) reachable.add(candidate.targetIdea());
            for (var element : learnableInboxElements(service))
                if (element.key().kind() == KnowledgeKey.Kind.IDEA) reachable.add(element.key().definitionId());
            candidates.removeIf(candidate -> !reachable.containsAll(pendingIdeas.getOrDefault(candidate.ruleId(), List.of())));
        }
        candidates.sort(candidateComparator(topic != null));
        return List.copyOf(candidates);
    }

    /**
     * Advances guidance by revealing the next hint level or (when allowed and stuck) triggering a dream epiphany.
     */
    public static GuidanceResult advance(KnowledgeService service, KnowledgeKey topic, long day,
                                         String opportunity, Options options) {
        KnowledgeState state = service.state();
        if (!options.ignoreDailyLimit && opportunity != null && state.lastDay(opportunity) == day)
            return GuidanceResult.fail(KnowledgeService.Status.DAILY_LIMIT);

        KnowledgeKey activeTopic = topic != null && service.isActive(topic) ? topic : null;
        List<Candidate> frontier = reachableFrontier(service, activeTopic);

        // 1. Dream epiphany when stuck: if a fully-linkable rule already has all hints revealed (or declares none),
        // produce the idea directly instead of leaving the team deadlocked.
        if (options.allowEpiphany) {
            Candidate epiphany = frontier.stream()
                    .filter(c -> c.fullyLinkable() && c.ruleId() != null && !c.hasUnrevealed(Integer.MAX_VALUE))
                    .findFirst().orElse(null);
            if (epiphany != null) {
                var linked = service.link(epiphany.ruleId(), epiphany.fullBinding(), "dream:epiphany:" + epiphany.ruleId());
                if (linked.succeeded() || state.archive().contains(KnowledgeKey.idea(epiphany.targetIdea()))) {
                    if (opportunity != null) state.markDay(opportunity, day);
                    service.notifyChanged();
                    return new GuidanceResult(KnowledgeService.Status.SUCCESS, Outcome.EPIPHANY,
                            epiphany.sourceKey(), "", KnowledgeKey.idea(epiphany.targetIdea()), epiphany.knownSubject());
                }
            }
        }

        // 2. Pick the highest-priority candidate that still has an unrevealed hint within maxLevel.
        Candidate chosen = frontier.stream()
                .filter(c -> !options.deepenActiveOnly || c.revealedCount() > 0)
                .filter(c -> c.hasUnrevealed(options.maxLevel))
                .findFirst().orElse(null);
        if (chosen != null) {
            String next = chosen.nextUnrevealed(state);
            if (next != null) {
                boolean wasNew = chosen.revealedCount() == 0;
                state.addHint(chosen.sourceKey(), next);
                if (opportunity != null) state.markDay(opportunity, day);
                service.notifyChanged();
                Component message = AutomaticLinkHints.isGenerated(next)
                        ? AutomaticLinkHints.render(service, KnowledgeDefinitions.current().links().get(chosen.ruleId()),
                            chosen.matches(), chosen.fullyLinkable(), chosen.hints().indexOf(next) + 1)
                        : Component.translatableWithFallback(next, next);
                return new GuidanceResult(KnowledgeService.Status.SUCCESS,
                        wasNew ? Outcome.HINT_NEW : Outcome.HINT_DEEPENED,
                        chosen.sourceKey(), next, KnowledgeKey.idea(chosen.targetIdea()), chosen.knownSubject(), message);
            }
        }

        // 3. Fallback epiphany if all hints across the whole frontier are exhausted and a linkable rule remains.
        if (options.allowEpiphany) {
            Candidate epiphany = frontier.stream()
                    .filter(c -> c.fullyLinkable() && c.ruleId() != null)
                    .findFirst().orElse(null);
            if (epiphany != null) {
                var linked = service.link(epiphany.ruleId(), epiphany.fullBinding(), "dream:epiphany:" + epiphany.ruleId());
                if (linked.succeeded() || state.archive().contains(KnowledgeKey.idea(epiphany.targetIdea()))) {
                    if (opportunity != null) state.markDay(opportunity, day);
                    service.notifyChanged();
                    return new GuidanceResult(KnowledgeService.Status.SUCCESS, Outcome.EPIPHANY,
                            epiphany.sourceKey(), "", KnowledgeKey.idea(epiphany.targetIdea()), epiphany.knownSubject());
                }
            }
        }

        // 4. Endgame / exhausted revisit (dream only).
        if (options.allowRevisit) {
            if (opportunity != null) state.markDay(opportunity, day);
            service.notifyChanged();
            return new GuidanceResult(KnowledgeService.Status.SUCCESS, Outcome.REVISITED,
                    null, "", null, Optional.ofNullable(activeTopic));
        }
        return GuidanceResult.fail(KnowledgeService.Status.NO_HINT);
    }

    /**
     * Whether a player can currently invoke drawing-desk pondering ({@code Action.PONDER}).
     */
    public static boolean canPonder(KnowledgeService service, UUID player, long day, int availableEnergy) {
        boolean stuck = !hasOpenIdea(service);
        List<Candidate> frontier = reachableFrontier(service, null);
        if (stuck) {
            // Continuous deepening of any already-active clue is always allowed when stuck (free, no daily cap).
            if (frontier.stream().anyMatch(c -> c.revealedCount() > 0 && c.hasUnrevealed(Integer.MAX_VALUE)))
                return true;
            // If there is no active hint at all, guarantee opening one immediately.
            if (!hasActiveHint(service))
                return frontier.stream().anyMatch(c -> c.hasUnrevealed(Integer.MAX_VALUE));
            // Otherwise, allow 1 extra new frontier clue per day while stuck.
            return service.state().lastDay("ponder:" + player) != day
                    && frontier.stream().anyMatch(c -> c.hasUnrevealed(Integer.MAX_VALUE));
        }
        if (service.state().lastDay("ponder:" + player) == day) return false;
        if (availableEnergy < ponderEnergyCost(service)) return false;
        return frontier.stream().anyMatch(c -> c.hasUnrevealed(Integer.MAX_VALUE));
    }

    /**
     * Computes client-safe metadata for every stored hint entry (without leaking hidden link conditions).
     */
    public static List<HintMeta> hintMetadata(KnowledgeService service) {
        var snapshot = KnowledgeDefinitions.current();
        KnowledgeState state = service.state();
        if (state.hints().isEmpty()) return List.of();

        List<KnowledgeElement> activeElements = new ArrayList<>();
        Set<KnowledgeKey> activeKeys = new HashSet<>();
        for (var entry : state.archive().entries().values()) {
            KnowledgeKey key = entry.element().key();
            if (service.isActive(key)) {
                activeElements.add(entry.element());
                activeKeys.add(key);
            }
        }

        List<HintMeta> result = new ArrayList<>();
        state.hints().forEach((sourceKey, texts) -> {
            if (texts.isEmpty()) return;
            Optional<ResourceLocation> target = targetIdea(sourceKey, snapshot);
            List<String> declared = declaredHints(sourceKey, snapshot.links(), snapshot.ideas());
            int maxLevel = Math.max(texts.size(), declared.size());
            boolean active = false;
            LinkRule rule = snapshot.links().get(sourceKey);
            var slots = rule == null ? new SlotMatchSummary(Map.of(), false) : evaluateSlots(sourceKey, rule, activeElements);
            int total = rule == null ? 0 : rule.inputs().size();
            if (target.isPresent()) {
                ResourceLocation ideaId = target.get();
                IdeaDefinition idea = snapshot.ideas().get(ideaId);
                KnowledgeKey ideaKey = KnowledgeKey.idea(ideaId);
                boolean owned = state.archive().contains(ideaKey);
                boolean reachableIncomplete = idea != null && idea.enabled()
                        && evaluateProjectReach(snapshot, service, ideaId, activeKeys).reachable;
                active = !owned && reachableIncomplete;
            }
            for (int i = 0; i < texts.size(); i++) {
                Optional<Component> generated = AutomaticLinkHints.isGenerated(texts.get(i))
                        ? Optional.of(AutomaticLinkHints.render(service, rule, slots.matches(), slots.ready(), i + 1))
                        : Optional.empty();
                result.add(new HintMeta(sourceKey, target.orElse(null), active, i + 1, maxLevel, slots.matches().size(), total, generated));
            }
        });
        return List.copyOf(result);
    }

    // ---- Internal helpers ----

    private record ProjectReach(boolean reachable, boolean discovered) {
    }

    private record SlotMatchSummary(Map<String, KnowledgeKey> matches, boolean ready) {
    }

    private static Comparator<Candidate> candidateComparator(boolean hasTopic) {
        Comparator<Candidate> cmp = Comparator
                .<Candidate, Boolean>comparing(c -> c.hasUnrevealed(Integer.MAX_VALUE)).reversed();
        if (hasTopic) cmp = cmp.thenComparing(Comparator.comparing(Candidate::topicMatch).reversed());
        return cmp
                // Continue deepening an already-started clue before opening many new 1-level clues.
                .thenComparing(Comparator.<Candidate, Boolean>comparing(c -> c.revealedCount() > 0 && c.hasUnrevealed(Integer.MAX_VALUE)).reversed())
                .thenComparing(Comparator.comparing(Candidate::fullyLinkable).reversed())
                .thenComparing(Comparator.comparing(Candidate::discoveredProject).reversed())
                .thenComparingInt(Candidate::missingSlots)
                .thenComparing(Comparator.comparingDouble(Candidate::matchRatio).reversed())
                .thenComparingInt(Candidate::prerequisiteCount)
                .thenComparing(c -> c.sourceKey().toString());
    }

    private static boolean startableDefinition(ProjectDefinition project) {
        return project != null && (!project.stages().isEmpty() || !project.requirements().isEmpty());
    }

    private static List<KnowledgeElement> learnableInboxElements(KnowledgeService service) {
        List<KnowledgeElement> list = new ArrayList<>();
        for (KnowledgeEntry entry : service.state().inbox().entries().values()) {
            if (service.learningStatus(entry.element(), KnowledgeService.Grant.NORMAL) == KnowledgeService.Status.LEARNABLE)
                list.add(entry.element());
        }
        return list;
    }

    private static boolean projectStartableWithInbox(ResourceLocation projectId, ProjectDefinition project,
                                                     KnowledgeService.ProjectAccessEvaluation access,
                                                     List<KnowledgeElement> learnableInbox) {
        if (project.access().isPresent()) {
            var def = project.access().get();
            boolean discoveredWithInbox = access.discovered() || def.discovery().stream().anyMatch(name -> {
                KnowledgeCondition c = def.conditions().get(name);
                return c != null && learnableInbox.stream().anyMatch(c::matches);
            });
            if (!discoveredWithInbox) return false;
            return def.startAll().stream().allMatch(name -> {
                if (access.witnesses().containsKey(name)) return true;
                KnowledgeCondition c = def.conditions().get(name);
                return c != null && learnableInbox.stream().anyMatch(c::matches);
            });
        }
        var ideas = KnowledgeDefinitions.current().ideas();
        return learnableInbox.stream().anyMatch(el -> el.key().kind() == KnowledgeKey.Kind.IDEA
                && Optional.ofNullable(ideas.get(el.key().definitionId())).map(i -> i.projects().contains(projectId)).orElse(false));
    }

    private static ProjectReach evaluateProjectReach(KnowledgeDefinitions.Snapshot snapshot, KnowledgeService service,
                                                     ResourceLocation ideaId, Set<KnowledgeKey> activeKeys) {
        List<ResourceLocation> projects = snapshot.projectsByIdea(ideaId);
        if (projects.isEmpty()) return new ProjectReach(true, false);
        boolean anyReachable = false;
        boolean anyDiscovered = false;
        for (ResourceLocation projectId : projects) {
            ProjectDefinition project = snapshot.projects().get(projectId);
            if (!startableDefinition(project)) continue;
            if (ResearchRuns.completed(service.state(), projectId) || service.legacyCompleted(projectId)
                    || ResearchRuns.resultsKnown(service.state(), projectId)) continue;
            if (project.access().isEmpty()) {
                anyReachable = true;
            } else {
                var access = project.access().get();
                boolean prereqsMet = true;
                for (String name : access.startAll()) {
                    KnowledgeCondition c = access.conditions().get(name);
                    if (c == null || c.kind() == KnowledgeKey.Kind.OBSERVATION) continue;
                    if (c.kind() == KnowledgeKey.Kind.IDEA && c.definition().filter(ideaId::equals).isPresent()) continue;
                    if (!nonObservationConditionMet(c, activeKeys)) {
                        prereqsMet = false;
                        break;
                    }
                }
                if (prereqsMet) {
                    anyReachable = true;
                    if (service.projectAccess(projectId).discovered()) anyDiscovered = true;
                }
            }
        }
        return new ProjectReach(anyReachable, anyDiscovered);
    }

    private static boolean understandingMet(IdeaDefinition idea, Set<KnowledgeKey> activeKeys) {
        for (KnowledgeKey req : idea.understanding())
            if (req.kind() != KnowledgeKey.Kind.OBSERVATION && !activeKeys.contains(req)) return false;
        return true;
    }

    private static boolean nonObservationConditionMet(KnowledgeCondition c, Set<KnowledgeKey> activeKeys) {
        if (c.kind() == KnowledgeKey.Kind.OBSERVATION) return true;
        return c.definition().map(id -> activeKeys.contains(new KnowledgeKey(c.kind(), id.toString()))).orElse(false);
    }

    private static boolean nonObservationConditionsMet(List<KnowledgeCondition> list, Set<KnowledgeKey> activeKeys) {
        for (KnowledgeCondition c : list)
            if (!nonObservationConditionMet(c, activeKeys)) return false;
        return true;
    }

    private static boolean nonObservationSlotsMet(List<LinkRule.Slot> slots, Set<KnowledgeKey> activeKeys) {
        return slots.stream().allMatch(slot -> slot.nonObservationPrerequisitesMet(activeKeys));
    }

    private static SlotMatchSummary evaluateSlots(ResourceLocation id, LinkRule rule, List<KnowledgeElement> activeElements) {
        var matches = LinkMatcher.partial(activeElements, rule.inputs(), TagLookup.SERVER);
        if (matches.size() < rule.inputs().size() || rule.manualOnly()) return new SlotMatchSummary(matches, false);
        if (rule.conditions().isEmpty() && rule.tagRequirements().isEmpty()) return new SlotMatchSummary(matches, true);
        var complete = LinkMatcher.candidates(activeElements, Map.of(id, rule), 1, TagLookup.SERVER, LINK_MATCH_BUDGET);
        return complete.isEmpty() ? new SlotMatchSummary(matches, false) : new SlotMatchSummary(complete.get(0).bindings(), true);
    }

    private static boolean matchesTopic(KnowledgeElement topic, LinkRule rule, IdeaDefinition idea,
                                        KnowledgeDefinitions.Snapshot snapshot, ResourceLocation ideaId) {
        for (LinkRule.Slot slot : rule.inputs())
            if (slot.matches(topic, TagLookup.SERVER)) return true;
        for (KnowledgeCondition c : rule.optionalKnowledge().orElse(List.of()))
            if (c.matches(topic)) return true;
        return matchesIdeaTopic(topic, idea, snapshot, ideaId);
    }

    private static boolean matchesIdeaTopic(KnowledgeElement topic, IdeaDefinition idea,
                                            KnowledgeDefinitions.Snapshot snapshot, ResourceLocation ideaId) {
        for (KnowledgeCondition c : idea.acquisition().allConditions())
            if (c.matches(topic)) return true;
        for (ResourceLocation projectId : snapshot.projectsByIdea(ideaId)) {
            ProjectDefinition project = snapshot.projects().get(projectId);
            if (project != null && project.access().isPresent()) {
                for (KnowledgeCondition c : project.access().get().conditions().values())
                    if (c.matches(topic)) return true;
            }
        }
        return false;
    }

    private static int countRevealed(List<String> hints, KnowledgeState state) {
        int count = 0;
        for (String h : hints) if (state.hasHint(h)) count++;
        return count;
    }

    private static int countNonObservationPrereqs(LinkRule rule,
                                                  KnowledgeDefinitions.Snapshot snapshot, ResourceLocation ideaId) {
        Set<KnowledgeKey> prereqs = new HashSet<>();
        for (LinkRule.Slot slot : rule.inputs())
            if (slot.kind() != KnowledgeKey.Kind.OBSERVATION)
                slot.definition().ifPresent(id -> prereqs.add(new KnowledgeKey(slot.kind(), id.toString())));
        collectProjectPrereqs(snapshot, ideaId, prereqs);
        return prereqs.size();
    }

    private static int countIdeaNonObservationPrereqs(IdeaDefinition idea,
                                                      KnowledgeDefinitions.Snapshot snapshot, ResourceLocation ideaId) {
        Set<KnowledgeKey> prereqs = new HashSet<>();
        for (KnowledgeCondition c : idea.acquisition().required())
            if (c.kind() != KnowledgeKey.Kind.OBSERVATION)
                c.definition().ifPresent(id -> prereqs.add(new KnowledgeKey(c.kind(), id.toString())));
        collectProjectPrereqs(snapshot, ideaId, prereqs);
        return prereqs.size();
    }

    private static void collectProjectPrereqs(KnowledgeDefinitions.Snapshot snapshot, ResourceLocation ideaId,
                                              Set<KnowledgeKey> out) {
        for (ResourceLocation projectId : snapshot.projectsByIdea(ideaId)) {
            ProjectDefinition project = snapshot.projects().get(projectId);
            if (project == null || project.access().isEmpty()) continue;
            var access = project.access().get();
            for (String name : access.startAll()) {
                KnowledgeCondition c = access.conditions().get(name);
                if (c == null || c.kind() == KnowledgeKey.Kind.OBSERVATION) continue;
                if (c.kind() == KnowledgeKey.Kind.IDEA && c.definition().filter(ideaId::equals).isPresent()) continue;
                c.definition().ifPresent(id -> out.add(new KnowledgeKey(c.kind(), id.toString())));
            }
        }
    }

    private static Optional<KnowledgeKey> resolveKnownSubject(KnowledgeElement topicElement, boolean topicMatch,
                                                              Optional<KnowledgeKey> firstMatchedSlot,
                                                              List<KnowledgeCondition> required,
                                                              KnowledgeDefinitions.Snapshot snapshot,
                                                              ResourceLocation ideaId,
                                                              Set<KnowledgeKey> activeKeys) {
        if (topicMatch && topicElement != null) return Optional.of(topicElement.key());
        if (firstMatchedSlot.isPresent()) return firstMatchedSlot;
        for (KnowledgeCondition c : required) {
            if (c.kind() != KnowledgeKey.Kind.OBSERVATION && c.definition().isPresent()) {
                KnowledgeKey key = new KnowledgeKey(c.kind(), c.definition().get().toString());
                if (activeKeys.contains(key)) return Optional.of(key);
            }
        }
        Set<KnowledgeKey> proj = new LinkedHashSet<>();
        collectProjectPrereqs(snapshot, ideaId, proj);
        for (KnowledgeKey key : proj)
            if (activeKeys.contains(key)) return Optional.of(key);
        return Optional.empty();
    }
}
