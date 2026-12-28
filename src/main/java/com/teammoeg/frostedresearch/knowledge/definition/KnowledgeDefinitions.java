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

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.ResearchResultCatalog;
import com.teammoeg.frostedresearch.knowledge.game.DeskCompletion;
import com.teammoeg.frostedresearch.knowledge.game.DeskWork;
import com.teammoeg.frostedresearch.knowledge.link.*;
import com.teammoeg.frostedresearch.knowledge.model.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.Reader;
import java.util.*;

/**
 * 原子切换的数据包快照。失败重载保留上一版本，不改写队伍记录或发现历史。
 */
public final class KnowledgeDefinitions {
    public static final String ROOT = "frostedresearch/knowledge/";
    private static final Map<ResourceLocation, ObservationUse> USES = new LinkedHashMap<>();
    private static volatile Snapshot current = Snapshot.empty();
    private static long revision;

    private KnowledgeDefinitions() {
    }

    public static Snapshot current() {
        return current;
    }

    public record ReloadResult(boolean applied, List<String> diagnostics) {
        public ReloadResult {
            diagnostics = List.copyOf(diagnostics);
        }
    }

    public static ReloadResult reload(ResourceManager resources) {
        List<String> errors = new ArrayList<>();
        var inspirations = read(resources, "inspirations", InspirationDefinition.CODEC, errors);
        var ideas = read(resources, "ideas", IdeaDefinition.CODEC, errors);
        var results = read(resources, "results", ResultDefinition.CODEC, errors);
        var links = read(resources, "links", LinkRule.CODEC, errors);
        var items = read(resources, "item_retrieval", ItemRetrievalRule.CODEC, errors);
        var projects = read(resources, "projects", ProjectDefinition.CODEC, errors);
        var deskWork = new EnumMap<DeskCompletion, DeskWork>(DeskCompletion.class);
        read(resources, "desk_work", DeskWork.TABLE_CODEC, errors).forEach((file, table) ->
                table.forEach((tier, work) -> {
                    if (deskWork.putIfAbsent(tier, work) != null)
                        errors.add(file + ": duplicate desk_work tier " + tier);
                }));
        var initial = read(resources, "initial", KnowledgeKey.CODEC.listOf(), errors).values().stream().flatMap(List::stream).distinct().toList();
        var knowledgeElementsTags = KnowledgeElementsTags.load(resources, errors);
        Snapshot candidate = new Snapshot(0, ideas, results, links, items, projects, initial, Map.of(),
                knowledgeElementsTags, inspirations, deskWork);
        errors.addAll(validate(candidate));
        errors.addAll(iconErrors(candidate));
        errors.sort(String::compareTo);
        if (!errors.isEmpty()) return new ReloadResult(false, errors);
        List<String> livenessWarnings = KnowledgeLivenessValidator.validate(candidate);
        if (!livenessWarnings.isEmpty()) {
            com.teammoeg.frostedresearch.FRMain.LOGGER.warn("Knowledge liveness warnings ({}): {}",
                    livenessWarnings.size(), String.join("; ", livenessWarnings));
        }
        install(candidate);
        return new ReloadResult(true, List.of());
    }

    /**
     * 数据包里的想法、成果与研究项目都要写图标：想法一到两个物品，成果与项目各一个。只在加载数据包时检查，代码里构造的定义可以不写。
     * 物品不存在只记警告，界面画一个占位图标。
     * <p>
     * Every datapack idea, result and project names its icon: an idea one or two items, a result and a project one.
     * Checked when datapacks load only; definitions built in code may leave icons out. An item that does not exist is
     * only a warning, and the screen draws a placeholder.
     */
    public static List<String> iconErrors(Snapshot s) {
        List<String> errors = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        s.ideas.forEach((id, idea) -> {
            if (idea.icons().isEmpty()) errors.add(id + ": idea needs an icon (one or two items)");
            else if (idea.icons().size() > 2) errors.add(id + ": idea takes at most two icons");
            idea.icons().forEach(icon -> { if (!itemExists(icon)) unknown.add(id + " -> " + icon); });
        });
        s.results.forEach((id, result) -> {
            if (result.icon().isEmpty()) errors.add(id + ": result needs an icon");
            result.icon().filter(icon -> !itemExists(icon)).ifPresent(icon -> unknown.add(id + " -> " + icon));
        });
        s.projects.forEach((id, project) -> {
            if (project.icon().isEmpty()) errors.add(id + ": project needs an icon");
            project.icon().filter(icon -> !itemExists(icon)).ifPresent(icon -> unknown.add(id + " -> " + icon));
        });
        if (!unknown.isEmpty())
            com.teammoeg.frostedresearch.FRMain.LOGGER.warn("Knowledge icons name items that do not exist: {}", String.join("; ", unknown));
        return errors;
    }

    private static boolean itemExists(ResourceLocation id) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id);
    }

    public static synchronized Snapshot install(Snapshot snapshot) {
        current = new Snapshot(++revision, snapshot, Map.copyOf(USES));
        return current;
    }

    public static synchronized void registerObservationUse(ResourceLocation id, ObservationUse use) {
        USES.put(id, use);
        install(current);
    }

    public static synchronized void unregisterObservationUse(ResourceLocation id) {
        if (USES.remove(id) != null) install(current);
    }

    public static synchronized void clearForTests() {
        USES.clear();
        revision = 0;
        current = Snapshot.empty();
    }

    public static List<String> validate(Snapshot s) {
        List<String> errors = new ArrayList<>();
        s.ideas.forEach((id, idea) -> {
            validateKeys(id, idea.understanding(), s, errors);
            for (var condition : idea.acquisition().allConditions()) {
                List<String> local = new ArrayList<>(); condition.validate(local);
                local.forEach(error -> errors.add(id + ": acquisition: " + error));
                condition.definition().ifPresent(def -> {
                    if (condition.kind() == KnowledgeKey.Kind.IDEA ? !s.ideas.containsKey(def) : !resultExists(s, def)) errors.add(id + ": acquisition missing " + def);
                });
            }
            for (var project : idea.projects())
                if (!s.projects.containsKey(project)) errors.add(id + ": missing project " + project);
        });
        s.results.forEach((id, result) -> {
            if (!id.equals(result.result().id())) errors.add(id + ": embedded result id must equal resource path");
            if (result.result() instanceof ResearchResult.Prototype prototype && prototype.modifiers().isEmpty())
                errors.add(id + ": a prototype needs modifiers, each a number from 0 to 100");
            validateKeys(id, result.understanding(), s, errors);
        });
        s.projects.forEach((id, p) -> {
            if (p.results().isEmpty()) errors.add(id + ": project must produce at least one result");
            for (var result : p.results()) if (!resultExists(s, result) && p.legacyReplacements().stream().noneMatch(m -> m.effects().containsValue(result))) errors.add(id + ": missing result " + result);
            p.access().ifPresent(access -> {
                access.validate().forEach(error -> errors.add(id + ": access: " + error));
                access.conditions().values().forEach(c -> c.definition().ifPresent(def -> {
                    if ((c.kind() == KnowledgeKey.Kind.IDEA ? !s.ideas.containsKey(def) : !resultExists(s, def))
                            && p.legacyReplacements().stream().noneMatch(m -> m.partialIdea().equals(def) || m.effects().containsValue(def)))
                        errors.add(id + ": access: missing knowledge " + def);
                }));
            });
            Set<String> requirements = new HashSet<>();
            if(!p.stages().isEmpty() && !p.requirements().isEmpty()) errors.add(id+": stages and top-level requirements cannot coexist");
            Set<String> stageIds=new HashSet<>(), previousOptional=new HashSet<>();
            Map<String,Set<String>> previousVariants=new HashMap<>();
            var stages=p.orderedStages();
            for(int stageIndex=0;stageIndex<stages.size();stageIndex++) {
                var stage=stages.get(stageIndex);
                if(stage.id().isBlank() || !stageIds.add(stage.id())) errors.add(id+": duplicate/blank stage id "+stage.id());
                if (!stage.completionFindings().isEmpty()) {
                    var required = stage.tasks().stream().filter(task -> !task.optional()).map(StageDefinition.Task::requirement).toList();
                    boolean measured = required.size() == 1 && required.get(0).measurement().isPresent();
                    boolean minigames = !required.isEmpty() && required.stream()
                            .allMatch(task -> task.type() == ProjectRequirement.Type.MINIGAME);
                    if ((!measured && !minigames) || stage.variants().stream().anyMatch(variant -> !variant.skipStage()
                                && required.stream().allMatch(task -> variant.omitTasks().contains(task.id())))) {
                        errors.add(id + "/" + stage.id() + ": completion_findings requires acceptance on every visited route");
                    }
                    for (var finding : stage.completionFindings()) {
                        var result = s.results.get(finding);
                        if (result == null || !(result.result() instanceof ResearchResult.Finding))
                            errors.add(id + "/" + stage.id() + ": completion_findings needs a defined finding: " + finding);
                    }
                }
                if (stage.experimentReview().isPresent()) {
                    var review = stage.experimentReview().get();
                    if (stageIndex == 0 || !endsWithReviewedTask(stages.get(stageIndex - 1)))
                        errors.add(id + ": each route into experiment_review must finish an experiment or minigame");
                    if (!stage.tasks().isEmpty() || !stage.variants().isEmpty())
                        errors.add(id + ": experiment_review is a waiting stage without tasks or variants");
                    if (stage.objective().isBlank()) errors.add(id + ": experiment_review needs an objective explaining the outcome");
                    if (review.resultsAny().isEmpty()) errors.add(id + ": experiment_review needs at least one result");
                    for (var result : review.resultsAny())
                        if (!resultExists(s, result)) errors.add(id + ": experiment_review missing result " + result);
                    if (!s.ideas.containsKey(review.failureIdea())) errors.add(id + ": experiment_review missing idea " + review.failureIdea());
                    if (stages.subList(stageIndex + 1, stages.size()).stream().noneMatch(later -> later.id().equals(review.successStage())))
                        errors.add(id + ": experiment_review success_stage must refer to a later stage");
                }
                Set<String> taskIds=new HashSet<>();stage.tasks().forEach(t -> taskIds.add(t.requirement().id()));
                Set<String> variants=new HashSet<>();
                for(int n=0;n<stage.variants().size();n++) {
                    var variant=stage.variants().get(n);
                    if(variant.id().isBlank() || !variants.add(variant.id())) errors.add(id+": duplicate/blank variant");
                    if(!taskIds.containsAll(variant.omitTasks())) errors.add(id+": variant omits unknown task");
                    if(variant.skipStage() && stageIndex==stages.size()-1)
                        errors.add(id+": the final stage cannot be skipped");
                    if(variant.when().isEmpty() && n!=stage.variants().size()-1) errors.add(id+": default variant must be last");
                    variant.when().ifPresent(when -> {
                        if(!previousOptional.containsAll(when.tasksAll())) errors.add(id+": tasks_all must refer to prior optional tasks");
                        when.variantsAll().forEach((previous,choice) -> {
                            if(!previousVariants.getOrDefault(previous,Set.of()).contains(choice))
                                errors.add(id+": variants_all must refer to a prior stage variant: "+previous+"/"+choice);
                        });
                        when.knowledgeAll().forEach(c -> {
                            c.validate(errors);
                            c.definition().ifPresent(def -> { if(c.kind()==KnowledgeKey.Kind.IDEA ? !s.ideas.containsKey(def) : !resultExists(s,def)) errors.add(id+": variant references missing knowledge "+def); });
                        });
                    });
                }
                if(!stage.variants().isEmpty() && stage.variants().get(stage.variants().size()-1).when().isPresent()) errors.add(id+": variants require a final default");
                stage.tasks().stream().filter(StageDefinition.Task::optional).map(t -> t.requirement().id()).forEach(previousOptional::add);
                previousVariants.put(stage.id(),variants.isEmpty() ? Set.of("default") : variants);
            }
            for (var requirement : p.allRequirements()) {
                if (!requirements.add(requirement.id())) errors.add(id + ": duplicate requirement id " + requirement.id());
                List<String> local = new ArrayList<>();
                requirement.validate(local);
                local.forEach(error -> errors.add(id + ": " + error));
            }
        });
        s.knowledgeElementsTags.forEach((id, members) -> members.forEach(slot -> {
            slot.validate(errors);
            slot.definition().ifPresent(def -> {
                if (slot.inspiration() && !s.inspirations.containsKey(def) || slot.kind() == KnowledgeKey.Kind.IDEA && !s.ideas.containsKey(def)
                        || slot.kind() == KnowledgeKey.Kind.RESULT && !resultExists(s, def))
                    errors.add(id + ": material tag missing knowledge " + def);
            });
        }));
        s.links.forEach((id, rule) -> {
            if (id.getPath().startsWith(com.teammoeg.frostedresearch.knowledge.KnowledgeGuidance.IDEA_HINT_PREFIX))
                errors.add(id + ": link rule path cannot use reserved prefix " + com.teammoeg.frostedresearch.knowledge.KnowledgeGuidance.IDEA_HINT_PREFIX);
            rule.validate().forEach(error -> errors.add(id + ": " + error));
            for (var requirement : rule.tagRequirements())
                if (!s.knowledgeElementsTags.containsKey(requirement.tag())) errors.add(id + ": missing count tag " + requirement.tag());
            rule.optionalKnowledge().orElse(List.of()).forEach(c -> c.definition().ifPresent(def -> {
                if (c.kind() == KnowledgeKey.Kind.IDEA ? !s.ideas.containsKey(def) : !resultExists(s, def))
                    errors.add(id + ": link missing knowledge " + def);
            }));
            if (rule.inspirationOutput() ? !s.inspirations.containsKey(rule.output()) : !s.ideas.containsKey(rule.output())) errors.add(id + ": missing output definition " + rule.output());
            for (var slot : rule.inputs()) {
                slot.materialTag().ifPresent(tag -> {
                    if (!s.knowledgeElementsTags.containsKey(tag)) errors.add(id + ": missing link material tag " + tag);
                });
                slot.definition().ifPresent(def -> {
                    if (slot.inspiration() && !s.inspirations.containsKey(def) || slot.kind() == KnowledgeKey.Kind.IDEA && !s.ideas.containsKey(def)
                            || slot.kind() == KnowledgeKey.Kind.RESULT && !resultExists(s, def))
                        errors.add(id + ": missing input definition " + def);
                });
            }
        });
        s.itemRetrievalRules.forEach((id, item) -> {
            if (item.item().isEmpty() && item.tag().isEmpty()) errors.add(id + ": item retrieval requires item or tag");
            if (item.nbtKeys().stream().anyMatch(String::isBlank)) errors.add(id + ": empty NBT key");
        });
        validateKeys(new ResourceLocation("frostedresearch", "initial"), s.initialKnowledge, s, errors);
        // An extant definition remains meaningful after its original producing path is removed.
        return List.copyOf(errors);
    }

    private static void validateKeys(ResourceLocation owner, List<KnowledgeKey> keys, Snapshot s, List<String> errors) {
        for (KnowledgeKey key : keys) {
            if (key.kind() == KnowledgeKey.Kind.OBSERVATION)
                errors.add(owner + ": static knowledge references cannot contain runtime observation UUIDs");
            else if (key.kind() == KnowledgeKey.Kind.IDEA ? !s.ideas.containsKey(key.definitionId()) : !resultExists(s, key.definitionId()))
                errors.add(owner + ": missing knowledge " + key);
        }
    }

    /** Every route must retain a required task capable of triggering the next review. */
    private static boolean endsWithReviewedTask(StageDefinition stage) {
        var required = stage.tasks().stream().filter(task -> !task.optional()).map(StageDefinition.Task::requirement).toList();
        if (required.stream().anyMatch(task -> task.type() != ProjectRequirement.Type.EXPERIMENT
                && task.type() != ProjectRequirement.Type.MINIGAME)) return false;
        var triggers = required.stream().filter(task -> task.count() > 0).map(ProjectRequirement::id).toList();
        return !triggers.isEmpty() && stage.variants().stream()
                .noneMatch(variant -> variant.skipStage() || variant.omitTasks().containsAll(triggers));
    }

    private static boolean resultExists(Snapshot s, ResourceLocation id) {
        return s.results.containsKey(id) || ResearchResultCatalog.current().results().containsKey(id);
    }

    private static <T> Map<ResourceLocation, T> read(ResourceManager resources, String kind, Codec<T> codec, List<String> errors) {
        String directory = ROOT + kind;
        Map<ResourceLocation, T> result = new LinkedHashMap<>();
        resources.listResources(directory, id -> id.getPath().endsWith(".json")).entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(ResourceLocation::toString))).forEach(entry -> {
                    ResourceLocation file = entry.getKey();
                    ResourceLocation id = new ResourceLocation(file.getNamespace(), file.getPath().substring(directory.length() + 1, file.getPath().length() - 5));
                    try (Reader reader = entry.getValue().openAsReader()) {
                        var decoded = codec.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader));
                        decoded.error().ifPresent(error -> errors.add(file + ": " + error.message()));
                        decoded.result().ifPresent(value -> result.put(id, value));
                    } catch (Exception exception) {
                        errors.add(file + ": " + exception.getMessage());
                    }
                });
        return result;
    }

    public static final class Snapshot {
        private final Map<ResourceLocation, InspirationDefinition> inspirations;
        public Map<ResourceLocation, InspirationDefinition> inspirations() { return inspirations; }
        private final long revision;
        private final Map<ResourceLocation, IdeaDefinition> ideas;
        private final Map<ResourceLocation, ResultDefinition> results;
        private final Map<ResourceLocation, LinkRule> links;
        private final Map<ResourceLocation, List<LinkRule.Slot>> knowledgeElementsTags;
        private final Map<ResourceLocation, ItemRetrievalRule> itemRetrievalRules;
        private final Map<ResourceLocation, ProjectDefinition> projects;
        private final Map<DeskCompletion, DeskWork> deskWork;
        private final List<KnowledgeKey> initialKnowledge;
        private final List<ResourceLocation> orderedProjects;
        private final Map<ResourceLocation, ObservationUse> observationUses;
        /** Link rules with observation slots and every evidence requirement: the registered observation uses. */
        private final List<SlotPattern> observationPatterns;
        private final Map<ResourceLocation, Map<ResourceLocation, IdeaDefinition>> behaviorIdeas;
        private final Map<ResourceLocation, Set<Optional<BlockInteraction>>> interactionFilters;
        private final Map<ResourceLocation, List<ResourceLocation>> linksByOutput;
        private final Map<ResourceLocation, List<ResourceLocation>> projectsByIdea;

        public Snapshot(long revision, Map<ResourceLocation, IdeaDefinition> ideas, Map<ResourceLocation, ResultDefinition> results,
                        Map<ResourceLocation, LinkRule> links, Map<ResourceLocation, ItemRetrievalRule> items,
                        Map<ResourceLocation, ProjectDefinition> projects, List<KnowledgeKey> initial) {
            this(revision, ideas, results, links, items, projects, initial, Map.of());
        }

        /** In-memory projects can reuse the server's loaded town commission table. */
        public Snapshot(long revision, Map<ResourceLocation, IdeaDefinition> ideas, Map<ResourceLocation, ResultDefinition> results,
                        Map<ResourceLocation, LinkRule> links, Map<ResourceLocation, ItemRetrievalRule> items,
                        Map<ResourceLocation, ProjectDefinition> projects, List<KnowledgeKey> initial,
                        Map<DeskCompletion, DeskWork> deskWork) {
            this(revision, ideas, results, links, items, projects, initial, Map.of(), Map.of(), Map.of(), deskWork);
        }

        private Snapshot(long revision, Map<ResourceLocation, IdeaDefinition> ideas, Map<ResourceLocation, ResultDefinition> results,
                         Map<ResourceLocation, LinkRule> links, Map<ResourceLocation, ItemRetrievalRule> items,
                         Map<ResourceLocation, ProjectDefinition> projects, List<KnowledgeKey> initial, Map<ResourceLocation, ObservationUse> uses,
                         Map<ResourceLocation, List<LinkRule.Slot>> knowledgeElementsTags, Map<ResourceLocation, InspirationDefinition> inspirations,
                         Map<DeskCompletion, DeskWork> deskWork) {
            this.inspirations = Map.copyOf(inspirations);
            this.deskWork = Map.copyOf(deskWork);
            this.revision = revision;
            this.ideas = Map.copyOf(ideas);
            this.results = Map.copyOf(results);
            Map<ResourceLocation, List<LinkRule.Slot>> frozenTags = new LinkedHashMap<>();
            knowledgeElementsTags.forEach((id, members) -> frozenTags.put(id, List.copyOf(members)));
            this.knowledgeElementsTags = Map.copyOf(frozenTags);
            Map<ResourceLocation, LinkRule> resolvedLinks = new LinkedHashMap<>();
            links.forEach((id, rule) -> resolvedLinks.put(id, new LinkRule(
                    rule.inputs().stream().map(slot -> slot.resolve(this.knowledgeElementsTags)).toList(), rule.conditions(),
                    rule.output(), rule.hints(), rule.optionalKnowledge(),
                    rule.tagRequirements().stream().map(requirement -> requirement.resolve(this.knowledgeElementsTags)).toList(), rule.inspirationOutput())));
            this.links = Map.copyOf(resolvedLinks);
            this.itemRetrievalRules = Map.copyOf(items);
            this.projects = Map.copyOf(projects);
            this.orderedProjects = projects.keySet().stream().sorted(Comparator.comparing(ResourceLocation::toString)).toList();
            this.initialKnowledge = List.copyOf(initial);
            this.observationUses = Map.copyOf(uses);
            List<SlotPattern> patterns = new ArrayList<>();
            this.links.values().stream().filter(r -> r.inputs().stream().anyMatch(LinkRule.Slot::hasObservations))
                    .map(LinkRule::pattern).forEach(patterns::add);
            this.links.values().forEach(rule -> rule.tagRequirements().forEach(requirement -> {
                var slot = new LinkRule.Slot("tag_count", null, Optional.empty(), Optional.empty(), List.of(),
                        Optional.of(requirement.tag()), requirement.members());
                if (slot.hasObservations()) patterns.add(new SlotPattern(List.of(slot), List.of()));
            }));
            projects.values().forEach(project -> project.allRequirements().stream()
                    .filter(r -> r.type() == ProjectRequirement.Type.EVIDENCE).map(ProjectRequirement::pattern).forEach(patterns::add));
            projects.values().forEach(project -> project.access().ifPresent(access -> access.conditions().values().stream()
                .filter(c -> c.kind() == KnowledgeKey.Kind.OBSERVATION).map(KnowledgeCondition::pattern).forEach(patterns::add)));
            ideas.values().stream().flatMap(idea -> idea.acquisition().allConditions().stream())
                .filter(c -> c.kind() == KnowledgeKey.Kind.OBSERVATION).map(KnowledgeCondition::pattern).forEach(patterns::add);
            links.values().stream().flatMap(rule -> rule.optionalKnowledge().stream().flatMap(List::stream))
                .filter(c -> c.kind() == KnowledgeKey.Kind.OBSERVATION).map(KnowledgeCondition::pattern).forEach(patterns::add);
            projects.values().forEach(p -> {
                p.allRequirements().forEach(r -> r.observation().ifPresent(o -> patterns.add(o.condition().pattern())));
                p.orderedStages().forEach(stage -> stage.variants().forEach(v -> v.when().ifPresent(when -> when.knowledgeAll().stream()
                    .filter(c -> c.kind()==KnowledgeKey.Kind.OBSERVATION).map(KnowledgeCondition::pattern).forEach(patterns::add))));
            });
            this.observationPatterns = List.copyOf(patterns);
            Map<ResourceLocation, Map<ResourceLocation, IdeaDefinition>> events = new HashMap<>();
            Map<ResourceLocation, Set<Optional<BlockInteraction>>> filters = new HashMap<>();
            ideas.forEach((id, idea) -> { if (idea.enabled()) idea.acquisition().triggers().forEach(trigger -> {
                events.computeIfAbsent(trigger.event(), ignored -> new LinkedHashMap<>()).put(id, idea);
                filters.computeIfAbsent(trigger.event(), ignored -> new HashSet<>()).add(trigger.interaction());
            }); });
            filters.replaceAll((event, rules) -> Set.copyOf(rules));
            interactionFilters = Map.copyOf(filters);
            Map<ResourceLocation, Map<ResourceLocation, IdeaDefinition>> frozen = new HashMap<>();
            events.forEach((event, definitions) -> frozen.put(event, Map.copyOf(definitions)));
            behaviorIdeas = Map.copyOf(frozen);
            Map<ResourceLocation, List<ResourceLocation>> byOutput = new HashMap<>();
            links.entrySet().stream().filter(entry -> !entry.getValue().inspirationOutput()).sorted(Map.Entry.comparingByKey(Comparator.comparing(ResourceLocation::toString)))
                    .forEach(entry -> byOutput.computeIfAbsent(entry.getValue().output(), ignored -> new ArrayList<>()).add(entry.getKey()));
            byOutput.replaceAll((id, list) -> List.copyOf(list));
            linksByOutput = Map.copyOf(byOutput);
            Map<ResourceLocation, Set<ResourceLocation>> byIdea = new HashMap<>();
            ideas.forEach((ideaId, idea) -> idea.projects().forEach(p -> byIdea.computeIfAbsent(ideaId, ignored -> new LinkedHashSet<>()).add(p)));
            orderedProjects.forEach(projectId -> projects.get(projectId).access().ifPresent(access -> access.conditions().values().forEach(c -> {
                if (c.kind() == KnowledgeKey.Kind.IDEA)
                    c.definition().ifPresent(ideaId -> byIdea.computeIfAbsent(ideaId, ignored -> new LinkedHashSet<>()).add(projectId));
            })));
            Map<ResourceLocation, List<ResourceLocation>> frozenProjects = new HashMap<>();
            byIdea.forEach((ideaId, set) -> frozenProjects.put(ideaId, List.copyOf(set)));
            projectsByIdea = Map.copyOf(frozenProjects);
        }

        /** Publishes already validated data with the current runtime observation hooks. */
        private Snapshot(long revision, Snapshot source, Map<ResourceLocation, ObservationUse> uses) {
            this.revision = revision;
            inspirations = source.inspirations;
            deskWork = source.deskWork;
            ideas = source.ideas;
            results = source.results;
            links = source.links;
            knowledgeElementsTags = source.knowledgeElementsTags;
            itemRetrievalRules = source.itemRetrievalRules;
            projects = source.projects;
            initialKnowledge = source.initialKnowledge;
            orderedProjects = source.orderedProjects;
            observationUses = uses;
            observationPatterns = source.observationPatterns;
            behaviorIdeas = source.behaviorIdeas;
            interactionFilters = source.interactionFilters;
            linksByOutput = source.linksByOutput;
            projectsByIdea = source.projectsByIdea;
        }

        public List<ResourceLocation> linksByOutput(ResourceLocation idea) {
            return linksByOutput.getOrDefault(idea, List.of());
        }

        public List<ResourceLocation> projectsByIdea(ResourceLocation idea) {
            return projectsByIdea.getOrDefault(idea, List.of());
        }

        /** Resolved shared tags; members remain typed predicates, not copied runtime observations. */
        public Map<ResourceLocation, List<LinkRule.Slot>> knowledgeElementsTags() { return knowledgeElementsTags; }

        /** Town effort needed for a single drawing desk task or calculation round. */
        public Map<DeskCompletion, DeskWork> deskWork() { return deskWork; }

        public List<ResourceLocation> orderedProjects() {
            return orderedProjects;
        }

        public static Snapshot empty() {
            return new Snapshot(0, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of());
        }

        public long revision() {
            return revision;
        }

        public Map<ResourceLocation, IdeaDefinition> ideas() {
            return ideas;
        }

        public Map<ResourceLocation, ResultDefinition> results() {
            return results;
        }

        public Map<ResourceLocation, LinkRule> links() {
            return links;
        }

        public Map<ResourceLocation, ItemRetrievalRule> itemRetrievalRules() {
            return itemRetrievalRules;
        }

        public Map<ResourceLocation, ProjectDefinition> projects() {
            return projects;
        }

        public List<KnowledgeKey> initialKnowledge() {
            return initialKnowledge;
        }

        public Map<ResourceLocation, ObservationUse> observationUses() {
            return observationUses;
        }

        public Map<ResourceLocation, IdeaDefinition> behaviorIdeas(ResourceLocation event) {
            return behaviorIdeas.getOrDefault(event, Map.of());
        }

        /** Distinct filters for one action. An absent filter subscribes to every target of that action. */
        public Set<Optional<BlockInteraction>> interactionFilters(ResourceLocation event) {
            return interactionFilters.getOrDefault(event, Set.of());
        }

        public boolean hasObservationUse(Observation observation) {
            return hasObservationUse(observation, TagLookup.SERVER);
        }

        public boolean hasObservationUse(Observation observation, TagLookup tags) {
            KnowledgeElement element = KnowledgeElement.observation(observation);
            return observationPatterns.stream().flatMap(p -> p.inputs().stream()).anyMatch(s -> s.matches(element, tags))
                    || observationUses.values().stream().anyMatch(u -> u.matches(observation));
        }

        public boolean addsObservationDifference(Observation observation, List<Observation> archived) {
            return addsObservationDifference(observation, archived, TagLookup.SERVER);
        }

        public boolean addsObservationDifference(Observation observation, List<Observation> archived, TagLookup tags) {
            if (archived.stream().anyMatch(o -> o.recordId().equals(observation.recordId()))) return false;
            if (!hasObservationUse(observation, tags)) return false;
            KnowledgeElement candidate = KnowledgeElement.observation(observation);
            int count = 1;
            for (SlotPattern pattern : observationPatterns)
                count = Math.max(count, (int) pattern.inputs().stream().filter(s -> s.matches(candidate, tags)).count());
            for (ObservationUse use : observationUses.values())
                if (use.matches(observation)) count = Math.max(count, use.independentRecords());
            int equivalentCount = 0;
            Set<UUID> seen = new HashSet<>();
            for (Observation old : archived)
                if (seen.add(old.recordId()) && equivalent(observation, old, tags) && ++equivalentCount >= count)
                    return false;
            return true;
        }

        public boolean equivalentForResearch(Observation first, Observation second) {
            return equivalent(first, second, TagLookup.SERVER);
        }

        private boolean equivalent(Observation first, Observation second, TagLookup tags) {
            if (first.type() != second.type()) return false;
            KnowledgeElement a = KnowledgeElement.observation(first), b = KnowledgeElement.observation(second);
            for (SlotPattern pattern : observationPatterns) {
                Set<String> matchingSlots = new HashSet<>();
                for (LinkRule.Slot slot : pattern.inputs()) {
                    boolean am = slot.matches(a, tags), bm = slot.matches(b, tags);
                    if (am != bm || slot.materialTag().isPresent() && slot.contribution(a, tags) != slot.contribution(b, tags)) return false;
                    if (am) matchingSlots.add(slot.name());
                }
                for (LinkRule.CrossCondition cross : pattern.conditions()) {
                    if (matchingSlots.contains(cross.left()) || matchingSlots.contains(cross.right()))
                        for (String field : cross.fieldsRead())
                            if (!first.value(field).equals(second.value(field))) return false;
                }
            }
            for (ObservationUse use : observationUses.values()) {
                boolean am = use.matches(first), bm = use.matches(second);
                if (am != bm || am && !use.equivalent(first, second).orElse(false)) return false;
            }
            return true;
        }
    }
}
