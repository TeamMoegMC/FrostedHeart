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

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.StageDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock;
import com.teammoeg.frostedresearch.knowledge.experiment.DeskAssignments;
import com.teammoeg.frostedresearch.knowledge.labor.LaborReport;
import com.teammoeg.frostedresearch.knowledge.link.LinkMatcher;
import com.teammoeg.frostedresearch.knowledge.link.TagLookup;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.state.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * Team-visible state, with an optional separate catalogue for creative recipients.
 */
public final class KnowledgeView {
    private KnowledgeView() {
    }

    public static CompoundTag create(KnowledgeService service) {
        return create(service, false);
    }

    public static CompoundTag create(KnowledgeService service, boolean creative) {
        return create(service, creative, false);
    }

    /**
     * 创造模式和编辑模式多出来的内容只跟收件人有关，不算队伍发现的，也不进存档。
     * <p>
     * What the creative catalogue and the edit mode add is per recipient, never part of team discovery or persistence.
     *
     * @param creative adds every project as {@code creative_projects}, each step of it in full
     * @param editing  adds the same, every idea and result the team does not have as {@code undiscovered}, and how each
     *                 idea is defined to arise as {@code idea_definitions}
     */
    public static CompoundTag create(KnowledgeService service, boolean creative, boolean editing) {
        Map<net.minecraft.resources.ResourceLocation, KnowledgeService.ProjectAccessEvaluation> evaluations = new HashMap<>();
        java.util.function.Function<net.minecraft.resources.ResourceLocation, KnowledgeService.ProjectAccessEvaluation> evaluation =
            id -> evaluations.computeIfAbsent(id, service::projectAccess);
        CompoundTag view = new CompoundTag();
        view.putLong("revision", service.state().mutationRevision());
        view.put("field_trials", service.fieldTrials());
        ListTag inspirations = new ListTag();
        service.state().inspirations().ids().stream().sorted(Comparator.comparing(ResourceLocation::toString)).forEach(id -> {
            var definition = KnowledgeDefinitions.current().inspirations().get(id);
            var item = new CompoundTag(); item.putString("id", id.toString());
            item.putString("title", definition == null ? "knowledge.frostedresearch.inspiration.unavailable" : definition.title());
            item.putString("body", definition == null ? "" : definition.body());
            item.putBoolean("available", com.teammoeg.frostedresearch.knowledge.InspirationLinks.enabled(id) && service.state().inspirations().available(id, null));
            inspirations.add(item);
        });
        view.put("inspirations", inspirations);
        view.putLong("definitions_revision", KnowledgeDefinitions.current().revision());
        view.put("archive", entries(service, service.state().archive().entries().values()));
        view.put("inbox", entries(service, service.state().inbox().entries().values()));
        CompoundTag capacity = new CompoundTag();
        capacity.putInt("archive_used", (int) Math.min(Integer.MAX_VALUE, service.state().archive().observationCount()));
        capacity.putInt("archive_limit", service.archiveLimit());
        capacity.putInt("archive_base", service.archiveBase());
        capacity.putInt("inbox_used", (int) Math.min(Integer.MAX_VALUE, service.state().inbox().observationCount()));
        capacity.putInt("inbox_limit", service.inboxLimit());
        capacity.putInt("inbox_base", service.inboxBase());
        view.put("capacity", capacity);
        ListTag links = new ListTag();
        service.state().links().values().forEach(link -> {
            CompoundTag tag = new CompoundTag();
            tag.putString("rule", link.rule().toString());
            tag.put("output", KnowledgeState.encode(KnowledgeKey.CODEC, link.output()));
            tag.putLong("time", link.time());
            tag.putBoolean("active", activeLink(service, link));
            ListTag inputs = new ListTag();
            link.inputs().forEach((slot, key) -> {
                CompoundTag input = new CompoundTag();
                input.putString("slot", slot);
                input.put("key", KnowledgeState.encode(KnowledgeKey.CODEC, key));
                inputs.add(input);
            });
            tag.put("inputs", inputs);
            links.add(tag);
        });
        view.put("links", links);
        ListTag hints = new ListTag();
        Map<ResourceLocation, List<KnowledgeGuidance.HintMeta>> metaBySource = new LinkedHashMap<>();
        for (var meta : KnowledgeGuidance.hintMetadata(service))
            metaBySource.computeIfAbsent(meta.source(), ignored -> new ArrayList<>()).add(meta);
        service.state().hints().forEach((rule, texts) -> {
            List<KnowledgeGuidance.HintMeta> metas = metaBySource.getOrDefault(rule, List.of());
            for (int i = 0; i < texts.size(); i++) {
                CompoundTag hint = new CompoundTag();
                hint.putString("rule", rule.toString());
                if (i < metas.size() && metas.get(i).generated().isPresent()) {
                    hint.putString("component", Component.Serializer.toJson(metas.get(i).generated().get()));
                } else {
                    hint.putString("text", texts.get(i));
                }
                hint.putInt("level", i + 1);
                if (i < metas.size()) {
                    var meta = metas.get(i);
                    hint.putBoolean("active", meta.active());
                    hint.putInt("max_level", meta.maxLevel());
                    hint.putInt("matched_slots", meta.matchedSlots());
                    hint.putInt("total_slots", meta.totalSlots());
                }
                hints.add(hint);
            }
        });
        view.put("hints", hints);
        CompoundTag guidance = new CompoundTag();
        guidance.putBoolean("has_open_idea", service.hasOpenIdea());
        guidance.putInt("ponder_cost", KnowledgeGuidance.ponderEnergyCost(service));
        CompoundTag ponderDays = new CompoundTag();
        service.state().daily().forEach((k, day) -> {
            if (k.startsWith("ponder:")) ponderDays.putLong(k.substring("ponder:".length()), day);
        });
        guidance.put("ponder_days", ponderDays);
        view.put("guidance", guidance);
        ListTag history = new ListTag();
        Map<String, Set<KnowledgeKey>> stageResults = new HashMap<>();
        service.state().acquisitions().forEach(entry -> {
            var key = entry.element().key();
            var source = entry.source().mechanism();
            int stageSeparator = source.indexOf('/');
            if (key.kind() == KnowledgeKey.Kind.RESULT && source.startsWith("research:") && stageSeparator > "research:".length()) {
                var runId = source.substring("research:".length(), stageSeparator);
                stageResults.computeIfAbsent(runId, ignored -> new LinkedHashSet<>()).add(key);
            }
            CompoundTag tag = new CompoundTag();
            tag.put("key", KnowledgeState.encode(KnowledgeKey.CODEC, key));
            tag.putString("source", source);
            tag.putLong("time", entry.source().time());
            long townDay = service.state().lastDay(KnowledgeService.instituteFoundKey(entry.element().key()));
            if (townDay != Long.MIN_VALUE) tag.putLong("town_day", townDay);
            history.add(tag);
        });
        view.put("acquisitions", history);
        ListTag research = new ListTag();
        List<KnowledgeElement> pool = service.evidencePool();
        var orderedRuns = ResearchRuns.sorted(service.state());
        Map<ResourceLocation, Integer> copies = new HashMap<>();
        Map<ResourceLocation, Integer> numbers = new HashMap<>();
        Map<ResourceLocation, UUID> openRuns = new HashMap<>();
        // Done stages carry their full tasks for the runs the research page shows: open ones and each project's latest
        // completed one.
        Map<ResourceLocation, ResearchHistory> latestCompleted = new HashMap<>();
        for (var run : orderedRuns) {
            copies.merge(run.project(), 1, Integer::sum);
            if (!openRuns.containsKey(run.project()) && service.runActive(run)) openRuns.put(run.project(), run.id());
            if (run.completed()) latestCompleted.merge(run.project(), run, (a, b) -> b.time() >= a.time() ? b : a);
        }
        orderedRuns.forEach(record -> {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", record.id().toString());
            tag.putString("project", record.project().toString());
            var project = KnowledgeDefinitions.current().projects().get(record.project());
            if (project != null) tag.putString("title", project.title());
            tag.put("origins", KnowledgeState.encode(KnowledgeKey.CODEC.listOf(), visibleOrigins(service, record, evaluation.apply(record.project()))));
            tag.putLong("time", record.time());
            tag.putInt("run_number", numbers.merge(record.project(), 1, Integer::sum));
            tag.putInt("run_copies", copies.get(record.project()));
            tag.putBoolean("completed", record.completed());
            tag.putBoolean("active", !service.standby(record.id()) && (evaluation.apply(record.project()).discovered() || service.runActive(record)));
            var results = new LinkedHashSet<>(record.results());
            results.addAll(stageResults.getOrDefault(record.id().toString(), Set.of()));
            tag.put("results", KnowledgeState.encode(KnowledgeKey.CODEC.listOf(), List.copyOf(results)));
            tag.putString("status", service.legacyCompleted(record.project()) && record.open() ? "legacy_superseded" : service.standby(record.id()) ? "standby" : record.open() ? "open" : record.completed() ? "completed" : "abandoned");
            ListTag requirements = new ListTag();
            if (record.open()) {
                for (ProjectRequirement requirement : service.requirements(record))
                    requirements.add(progress(service, record, requirement, pool));
                tag.put("requirements", requirements);
            }
            if (!record.pumpReports().isEmpty()) {
                CompoundTag reports = new CompoundTag();
                record.pumpReports().forEach((task, report) ->
                        reports.put(task, KnowledgeState.encode(ResearchHistory.PumpReport.CODEC, report)));
                tag.put("pump_reports", reports);
            }
            boolean detailed = record.open() || latestCompleted.get(record.project()) == record;
            tag.put("stage", stage(service, record, detailed ? pool : null, tag.getString("status").equals("open"), requirements));
            research.add(tag);
        });
        view.put("research", research);
        var orderedProjects = KnowledgeDefinitions.current().orderedProjects();
        ListTag projects = new ListTag();
        ListTag catalogue = new ListTag();
        Set<net.minecraft.resources.ResourceLocation> knownProjects = new java.util.HashSet<>();
        for (var id : orderedProjects) {
            var access = evaluation.apply(id);
            UUID openRun = openRuns.get(id);
            if (access.discovered() || copies.containsKey(id)) {
                knownProjects.add(id);
                CompoundTag project = project(service, id, access.sources(), access, false, openRun);
                project.put("openers", IdeaOriginView.openers(access, id));
                projects.add(project);
            }
            if (creative || editing) {
                CompoundTag preview = project(service, id, access.sources(), access, true, openRun);
                if (editing) preview.put("openers", IdeaOriginView.openers(service, id));
                catalogue.add(preview);
            }
        }
        view.put("projects", projects);
        if (creative || editing) view.put("creative_projects", catalogue);
        view.put("idea_origins", IdeaOriginView.matched(service));
        if (editing) {
            view.putBoolean("editing", true);
            view.put("undiscovered", undiscovered(service));
            view.put("idea_definitions", IdeaOriginView.defined(service));
        }
        // Creative disclosure does not reveal names here: hints follow team discovery only. In the edit mode nothing is locked.
        if (!editing) service.technology().ifPresent(technology ->
                view.put(LockedAccessHints.VIEW_KEY, LockedAccessHints.encodeRecipes(technology, knownProjects)));
        view.put("legacy_replacements", service.legacyProjection());
        service.state().laborReport().ifPresent(report -> view.put("labor_report", laborReport(service, report)));
        view.put("experiment_tables", experimentTables(service));
        view.put("desk_posts", deskPosts(service));
        return view;
    }

    /** A post remains visible without a loaded chunk. Progress and duration are both measured in worker-ticks. */
    private static ListTag deskPosts(KnowledgeService service) {
        ListTag posts = new ListTag();
        for (var job : DeskAssignments.jobs(service.teamId())) {
            CompoundTag tag = new CompoundTag();
            tag.putString("dimension", job.dimension().location().toString());
            tag.putLong("pos", job.pos().asLong());
            tag.putString("run", job.run().toString());
            tag.putString("task", job.task());
            tag.putInt("count", job.work().researchers().count());
            tag.putInt("education", job.work().researchers().education());
            tag.putInt("progress", job.progress());
            tag.putInt("duration", job.total());
            tag.putInt("working", job.working());
            tag.putLong("sync_time", job.syncTime());
            tag.putString("reason", job.reason());
            posts.add(tag);
        }
        return posts;
    }

    /**
     * The team's loaded experiment tables, for "running at another table" and the journal's table status.
     */
    private static ListTag experimentTables(KnowledgeService service) {
        ListTag tables = new ListTag();
        if (service.teamId() == null) return tables;
        for (var entry : com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex.tables(service.teamId())) {
            CompoundTag tag = new CompoundTag();
            tag.putString("dimension", entry.dimension().location().toString());
            tag.putLong("pos", entry.pos().asLong());
            tag.putString("run", entry.run().toString());
            tag.putString("requirement", entry.requirement());
            tag.putString("status", entry.status().name());
            tag.putInt("progress", entry.progress());
            tag.putInt("duration", entry.duration());
            tag.putString("reason", entry.reason());
            tag.putLong("sync_time", entry.syncTime());
            if (entry.preparing()) tag.putBoolean("preparing", true);
            tables.add(tag);
        }
        return tables;
    }

    private static CompoundTag project(KnowledgeService service, net.minecraft.resources.ResourceLocation id,
            List<KnowledgeKey> origins, KnowledgeService.ProjectAccessEvaluation evaluation, boolean preview, UUID openRun) {
        var definition = KnowledgeDefinitions.current().projects().get(id);
        CompoundTag project = new CompoundTag();
        project.putString("id", id.toString());
        project.putString("title", definition.title());
        project.put("sources", KnowledgeState.encode(KnowledgeKey.CODEC.listOf(), origins));
        project.putBoolean("active", evaluation.discovered() || openRun != null);
        project.putBoolean("completed", ResearchRuns.completed(service.state(), id) || service.legacyCompleted(id));
        if (service.legacyCompleted(id)) project.putString("completion_source", "legacy");
        project.putString("body", definition.body());
        project.put("icon", KnowledgeIconView.project(id));
        ListTag requirements = new ListTag();
        if (definition.stages().isEmpty())
            for (var task : definition.orderedStages().get(0).tasks())
                requirements.add(preview ? planned(service, task) : requirement(task.requirement()));
        project.putBoolean("staged", !definition.stages().isEmpty());
        project.put("requirements", requirements);
        project.putString("start_status", evaluation.startStatus().name());
        accessView(service, id, project, evaluation, preview);
        if (openRun != null) project.putString("open_run", openRun.toString());
        ListTag outputs = new ListTag();
        var stageFindings = definition.stages().stream().flatMap(stage -> stage.completionFindings().stream());
        for (var result : java.util.stream.Stream.concat(stageFindings, definition.results().stream()).distinct().toList()) {
            KnowledgeElement element = service.describe(KnowledgeKey.result(result));
            CompoundTag output = new CompoundTag();
            output.put("key", KnowledgeState.encode(KnowledgeKey.CODEC, element.key()));
            output.putString("title", element.title());
            output.putString("body", element.body());
            output.putString("type", ResultIcons.type(result));
            var icon = ResultIcons.icon(result);
            if (!icon.isEmpty()) output.put("icon", icon.save(new CompoundTag()));
            output.putBoolean("known", service.isActive(KnowledgeKey.result(result)));
            outputs.add(output);
        }
        project.put("outputs", outputs);
        ListTag plan = new ListTag();
        for (var stage : definition.stages()) {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", stage.id());
            entry.putString("title", stage.title());
            entry.putString("status", "upcoming");
            if (preview) plan(service, definition, stage, entry);
            plan.add(entry);
        }
        project.put("stage_plan", plan);
        return project;
    }

    /**
     * 按定义写全一个步骤，供编辑模式和研究目录的预览用：目标、做法、全部任务、结论，以及做完后解锁的配方、多方块和成果。有几种做法时，
     * 先写不带条件的一种，其余各列出条件和不同之处。
     * <p>
     * One step in full as it is defined, for the edit mode and the catalogue's preview: its objective, method, tasks and
     * conclusion, and the recipes, multiblocks and results it opens once done. Of several variants the one without a
     * condition is the step itself; the others follow with what they need and what they change.
     */
    private static void plan(KnowledgeService service, ProjectDefinition project, StageDefinition stage, CompoundTag tag) {
        tag.putBoolean("planned", true);
        tag.putString("objective", stage.objective());
        tag.putString("conclusion", stage.conclusion());
        var ordinary = stage.variants().stream().filter(variant -> variant.when().isEmpty()).findFirst().orElse(null);
        course(service, stage, ordinary, tag);
        tag.put("multiblocks", IdeaOriginView.ids(stage.completionMultiblocks()));
        tag.put("findings", IdeaOriginView.named(service, stage.completionFindings().stream().map(KnowledgeKey::result)));
        stage.experimentReview().ifPresent(review -> {
            tag.put("review_any", IdeaOriginView.named(service, review.resultsAny().stream().map(KnowledgeKey::result)));
            tag.put("review_idea", IdeaOriginView.named(service, java.util.stream.Stream.of(KnowledgeKey.idea(review.failureIdea()))));
            tag.putString("review_step", review.successStage());
        });
        ListTag variants = new ListTag();
        for (var variant : stage.variants()) {
            if (variant.when().isEmpty()) continue;
            CompoundTag other = new CompoundTag();
            if (variant.skipStage()) other.putBoolean("skipped", true);
            else {
                course(service, stage, variant, other);
                for (String part : List.of("method", "requirements", "recipes")) if (other.get(part).equals(tag.get(part))) other.remove(part);
            }
            other.put("when", IdeaOriginView.needs(service, project, variant));
            variants.add(other);
        }
        tag.put("variants", variants);
    }

    /** What a step has the team do under a variant, or without any. */
    private static void course(KnowledgeService service, StageDefinition stage, @javax.annotation.Nullable StageDefinition.Variant variant, CompoundTag tag) {
        tag.putString("method", variant == null ? stage.method() : variant.method().orElse(stage.method()));
        ListTag tasks = new ListTag();
        for (var task : stage.tasks())
            if (variant == null || !variant.omitTasks().contains(task.requirement().id())) tasks.add(planned(service, task));
        tag.put("requirements", tasks);
        tag.put("recipes", IdeaOriginView.ids(variant == null ? stage.completionRecipes() : stage.completionRecipesFor(variant.id())));
    }

    /** A task as it is defined, with what it has the team observe. */
    private static CompoundTag planned(KnowledgeService service, StageDefinition.Task task) {
        CompoundTag tag = requirement(task.requirement());
        tag.putBoolean("optional", task.optional());
        tag.putString("method", task.method());
        tag.put("observed", IdeaOriginView.observed(service, task.requirement()));
        return tag;
    }

    private static List<KnowledgeKey> visibleOrigins(KnowledgeService service, ResearchHistory run, KnowledgeService.ProjectAccessEvaluation evaluation) {
        var definition = KnowledgeDefinitions.current().projects().get(run.project());
        if (definition == null) return List.of();
        if (definition.access().isEmpty()) return run.origins();
        return run.origins().stream().filter(key -> evaluation.revealedConditions().stream()
            .map(definition.access().get().conditions()::get).filter(Objects::nonNull)
            .anyMatch(c -> c.matches(service.describe(key)))).toList();
    }

    private static void accessView(KnowledgeService service, net.minecraft.resources.ResourceLocation id, CompoundTag project, KnowledgeService.ProjectAccessEvaluation evaluation, boolean revealAll) {
        var definition = KnowledgeDefinitions.current().projects().get(id);
        if (definition.access().isEmpty()) return;
        var access = definition.access().get();
        Map<String, String> rowIds = new LinkedHashMap<>();
        access.conditions().keySet().forEach(name -> rowIds.put(name, "condition_" + rowIds.size()));
        ListTag rows = new ListTag();
        access.conditions().forEach((name, c) -> {
            boolean required = access.startAll().contains(name), hidden = !revealAll && !evaluation.revealedConditions().contains(name);
            if (!required && hidden) return;
            String rowId = rowIds.get(name);
            CompoundTag row = new CompoundTag(); row.putString("id", rowId);
            row.putBoolean("required", required); row.putBoolean("hidden", hidden);
            if (!hidden) {
                KnowledgeKey witness = evaluation.witnesses().get(name);
                // An idea or result is known by name before the team has it; an observation only once a record fits.
                KnowledgeKey key = witness != null ? witness : c.definition().map(named -> new KnowledgeKey(c.kind(), named.toString())).orElse(null);
                String title = c.title();
                if (title.isBlank() && c.definition().isPresent()) title = service.describe(key).title();
                row.putString("title", title); row.putString("hint", c.hint()); row.putBoolean("met", witness != null);
                if (key != null) row.put("key", KnowledgeState.encode(KnowledgeKey.CODEC, key));
                var icon = KnowledgeIconView.condition(c, witness == null ? null : service.describe(witness));
                if (icon != null) row.put("icon", icon);
                row.put("inbox_keys", KnowledgeState.encode(KnowledgeKey.CODEC.listOf(), service.state().inbox().entries().values().stream()
                    .filter(e -> c.matches(e.element())).map(e -> e.element().key()).sorted(Comparator.comparing(Object::toString)).limit(8).toList()));
            }
            rows.add(row);
        });
        project.put("access_conditions", rows);
        ListTag groups = new ListTag();
        for (var group : access.groups()) {
            CompoundTag tag = new CompoundTag(); tag.putString("id", "group_" + groups.size());
            tag.putBoolean("hidden", !revealAll && !evaluation.revealedGroups().contains(group.id())); tag.putString("unknown_hint", group.unknownHint());
            ListTag refs = new ListTag(); group.conditions().stream().map(rowIds::get).filter(Objects::nonNull).forEach(n -> refs.add(StringTag.valueOf(n)));
            tag.put("conditions", refs); groups.add(tag);
        }
        project.put("groups", groups);
    }

    /**
     * @param pool evidence pool for the tasks in completed steps, omitted for older runs
     * @param open whether this run can currently advance
     * @param requirements current task progress, including outstanding research prerequisites
     */
    private static CompoundTag stage(KnowledgeService service, ResearchHistory raw, @javax.annotation.Nullable List<KnowledgeElement> pool,
                                     boolean open, ListTag requirements) {
        var run=ResearchStages.prepare(service,raw);var tag=new CompoundTag();
        var project=KnowledgeDefinitions.current().projects().get(run.project());
        if(project==null || project.stages().isEmpty()) return tag;
        tag.putString("id",run.stageState().current());tag.putBoolean("available",ResearchStages.available(run));
        tag.putBoolean("last",ResearchStages.last(run));
        ResearchStages.current(run).ifPresent(stage -> {
            tag.putString("title",stage.title());tag.putString("objective",stage.objective());
            var visit=run.stageState().visits().get(stage.id());
            if(visit!=null) {
                tag.putBoolean("ready",visit.ready());
                tag.putString("method",stage.variants().stream().filter(v -> v.id().equals(visit.variant())).findFirst().flatMap(v -> v.method()).orElse(stage.method()));
                if (open && !visit.ready() && ResearchStages.available(run)) {
                    var results = stage.experimentReview().filter(review -> !review.satisfiedBy(service::isActive))
                        .map(review -> review.resultsAny()).orElseGet(() -> experimentResearchNeeded(requirements));
                    if (!results.isEmpty()) tag.put("waiting_for", researchOptions(service, results));
                }
            }
        });
        var conclusions=new ListTag();var recipes=new ListTag();var multiblocks=new ListTag();
        for(String id:run.stageState().order()) {
            var visit=run.stageState().visits().get(id);if(visit==null || !visit.ready()) continue;
            project.stage(id).ifPresent(stage -> { if(!stage.conclusion().isBlank()) conclusions.add(StringTag.valueOf(stage.conclusion())); });
            visit.temporaryRecipes().forEach(recipe -> recipes.add(StringTag.valueOf(recipe.toString())));
            project.stage(id).ifPresent(stage -> stage.completionMultiblocks().forEach(multiblock -> multiblocks.add(StringTag.valueOf(multiblock.toString()))));
        }
        tag.put("conclusions",conclusions);tag.put("temporary_recipes",recipes);tag.put("temporary_multiblocks",multiblocks);
        tag.put("stages", stages(service, run, project, pool));return tag;
    }

    /** A stage waits when all its remaining required tasks are blocked on research. */
    private static List<ResourceLocation> experimentResearchNeeded(ListTag requirements) {
        var pending = requirements.stream().map(CompoundTag.class::cast)
            .filter(req -> !req.getBoolean("optional") && !req.getBoolean("satisfied")).toList();
        if (pending.stream().anyMatch(req -> !req.contains("waiting_for_result"))) return List.of();
        return pending.stream().map(req -> new ResourceLocation(req.getString("waiting_for_result"))).distinct().toList();
    }

    /** Names the project that grants each alternative or the result itself when it comes from elsewhere. */
    private static ListTag researchOptions(KnowledgeService service, List<ResourceLocation> results) {
        var snapshot = KnowledgeDefinitions.current();
        var options = new ListTag();
        for (var result : results) {
            var project = snapshot.orderedProjects().stream().map(snapshot.projects()::get)
                .filter(definition -> !definition.title().isBlank() && definition.results().contains(result)).findFirst();
            var option = new CompoundTag();
            option.putBoolean("project", project.isPresent());
            option.putString("title", project.map(definition -> definition.title())
                .orElseGet(() -> service.describe(KnowledgeKey.result(result)).title()));
            if (!options.contains(option)) options.add(option);
        }
        return options;
    }

    /**
     * The institutes' latest day with the titles a reader needs; run and requirement ids stay for matching.
     */
    private static CompoundTag laborReport(KnowledgeService service, LaborReport report) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("day", report.day());
        tag.put("labor", doubles(report.labor()));
        tag.put("idle", doubles(report.idle()));
        ListTag allocations = new ListTag();
        for (LaborReport.Allocation allocation : report.allocations()) {
            CompoundTag entry = new CompoundTag();
            entry.putString("run", allocation.run().toString());
            entry.putString("requirement", allocation.requirement());
            ResearchHistory run = service.state().research().get(allocation.run());
            var project = run == null ? null : KnowledgeDefinitions.current().projects().get(run.project());
            if (project != null) {
                entry.putString("project", run.project().toString());
                entry.putString("project_title", project.title());
                project.requirement(allocation.requirement()).ifPresent(requirement -> {
                    entry.putString("title", requirement.title());
                    entry.putString("type", requirement.type().name().toLowerCase(Locale.ROOT));
                });
            }
            entry.putDouble("wanted", allocation.wanted());
            entry.putDouble("given", allocation.given());
            entry.putBoolean("items_short", allocation.itemsShort());
            allocations.add(entry);
        }
        tag.put("allocations", allocations);
        CompoundTag association = new CompoundTag();
        association.putString("outcome", report.association().outcome().name().toLowerCase(Locale.ROOT));
        association.putDouble("labor", report.association().labor());
        association.putDouble("chance", report.association().chance());
        report.association().subject().ifPresent(subject -> {
            association.put("subject", KnowledgeState.encode(KnowledgeKey.CODEC, subject));
            association.putString("subject_title", service.describe(subject).title());
        });
        tag.put("association", association);
        return tag;
    }

    private static ListTag doubles(List<Double> values) {
        ListTag list = new ListTag();
        values.forEach(value -> list.add(DoubleTag.valueOf(value)));
        return list;
    }

    private static CompoundTag requirement(ProjectRequirement requirement) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", requirement.id());
        tag.putString("type", requirement.type().name().toLowerCase(Locale.ROOT));
        if (requirement.circuit().isPresent()) tag.putBoolean("field_trial", true);
        tag.putString("title", requirement.title());
        tag.putInt("level", requirement.level());
        requirement.game().ifPresent(id -> tag.putString("game", id.toString()));
        tag.putInt("count", requirement.count());
        if (requirement.type() == ProjectRequirement.Type.EXPERIMENT || requirement.apparatus().isPresent()) {
            tag.putInt("duration", requirement.apparatus().map(rig -> (int)Math.min(Integer.MAX_VALUE,
                    rig.staffedTicks(requirement.measurement())))
                    .orElse(requirement.duration()));
            // What a table and the journal show before any table has looked at it: materials, outputs and the site's needs.
            ListTag materials = new ListTag();
            for (ProjectRequirement.Material material : requirement.materials()) {
                CompoundTag entry = new CompoundTag();
                material.item().ifPresent(id -> entry.putString("item", id.toString()));
                material.tag().ifPresent(id -> entry.putString("tag", id.toString()));
                material.toolAction().ifPresent(action -> entry.putString("tool", action));
                entry.putInt("count", material.count());
                if (material.returnOnComplete()) entry.putBoolean("returned", true);
                materials.add(entry);
            }
            tag.put("materials", materials);
            ListTag products = new ListTag();
            for (ProjectRequirement.Result result : requirement.results()) {
                CompoundTag output = new CompoundTag();
                output.putString("item", result.item().toString());
                output.putInt("count", result.count());
                products.add(output);
            }
            tag.put("results", products);
            List<com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line> needs =
                    new ArrayList<>(com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite.needs(requirement.space()));
            needs.addAll(com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches.needs(requirement));
            tag.put("needs", new com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport(needs).write());
        }
        requirement.labor().ifPresent(labor -> {
            CompoundTag value = new CompoundTag();
            value.putBoolean("required", labor.required());
            value.putInt("workers", labor.workers());
            value.putInt("days", labor.days());
            value.putInt("education", labor.education());
            ListTag items = new ListTag();
            for (ProjectRequirement.Material item : labor.items()) {
                CompoundTag entry = new CompoundTag();
                item.item().ifPresent(id -> entry.putString("item", id.toString()));
                item.tag().ifPresent(id -> entry.putString("tag", id.toString()));
                entry.putInt("count", item.count());
                items.add(entry);
            }
            value.put("items", items);
            tag.put("labor", value);
        });
        return tag;
    }

    /**
     * Progress under the current definition. Unsatisfied evidence also reports how many of the team's records fit
     * each slot and whether a full binding can be found now, so the page can say what is still missing.
     */
    private static CompoundTag progress(KnowledgeService service, ResearchHistory run, ProjectRequirement requirement,
                                        List<KnowledgeElement> pool) {
        var planned = requirement.forExperimentPlanning(service::isActive);
        CompoundTag tag = requirement(planned.orElse(requirement));
        if (planned.isEmpty()) {
            tag.putInt("duration", 0);
            tag.putString("waiting_for_result", BlastTrialBlock.waitingForResearch().toString());
        }
        var stageRun=ResearchStages.prepare(service,run);
        ResearchStages.tasks(stageRun).stream().filter(t -> t.requirement().id().equals(requirement.id())).findFirst().ifPresent(task -> {
            tag.putBoolean("optional",task.optional());tag.putString("method",task.method());
        });
        if (planned.flatMap(ProjectRequirement::apparatus).flatMap(ProjectRequirement.Apparatus::blastPrototypeItem)
                .filter(FRContents.Blocks.SANDY_BLAST_TRIAL.getId()::equals).isPresent()) {
            tag.putString("title", "knowledge.frostedresearch.blast_trial.sandy.title");
            tag.putString("method", "knowledge.frostedresearch.blast_trial.sandy.method");
        }
        boolean met = service.requirementMet(run, requirement);
        tag.putBoolean("satisfied", met);
        if (requirement.type() == ProjectRequirement.Type.MINIGAME || requirement.type() == ProjectRequirement.Type.OBSERVATION) {
            tag.putInt("done",met ? 1 : 0);
        } else if (requirement.type() == ProjectRequirement.Type.SAMPLE) {
            tag.putInt("done", met ? 1 : 0);
        } else if (requirement.type() == ProjectRequirement.Type.CALCULATION
                || requirement.type() == ProjectRequirement.Type.EXPERIMENT) {
            // Shares of optional labor stand in for the player's own games or experiments.
            int player = KnowledgeService.playerDone(run, requirement);
            int shares = KnowledgeService.laborShares(run, requirement);
            tag.putInt("done", Math.min(requirement.count(), player + shares));
            tag.putInt("player_done", player);
            tag.putInt("player_remaining", KnowledgeService.playerRemaining(run, requirement));
            if (tag.get("labor") instanceof CompoundTag labor) {
                labor.putDouble("done", KnowledgeService.laborDone(run, requirement));
                labor.putDouble("remaining", KnowledgeService.laborRemaining(run, requirement));
                labor.putInt("shares", shares);
            }
        } else if (met) {
            var bound = run.evidence().get(requirement.id());
            tag.put("bound", KnowledgeState.encode(KnowledgeKey.CODEC.listOf(),
                    bound.values().stream().map(Observation::key).sorted(Comparator.comparing(KnowledgeKey::id)).toList()));
            // The records the task used, slot by slot, as the research page shows them.
            ListTag used = new ListTag();
            for (var slot : requirement.inputs()) {
                var observation = bound.get(slot.name());
                if (observation == null) continue;
                CompoundTag entry = new CompoundTag();
                entry.putString("reason", "filled");
                entry.put("record", recordView(observation));
                entry.putInt("other", -1);
                used.add(entry);
            }
            tag.put("slot_preview", used);
        } else {
            ListTag slots = new ListTag();
            for (var slot : requirement.inputs())
                slots.add(IntTag.valueOf((int) Math.min(99, pool.stream().filter(element -> slot.matches(element, TagLookup.SERVER)).count())));
            tag.put("slots", slots);
            var preview = com.teammoeg.frostedresearch.knowledge.link.SlotPreview.preview(pool, requirement.pattern(), TagLookup.SERVER,
                    KnowledgeService.EVIDENCE_SEARCH_STEPS);
            tag.put("slot_preview", slotPreview(preview));
            tag.putBoolean("ready", preview.stream().allMatch(slot -> slot.reason() == com.teammoeg.frostedresearch.knowledge.link.SlotPreview.Reason.FILLED));
        }
        return tag;
    }

    /**
     * 每个证据记录位会用上的记录或空着的原因，供研究页显示图标与提示。
     * <p>
     * The record each evidence slot would use, or why it is empty, for the research page's icons and hints.
     */
    private static ListTag slotPreview(List<com.teammoeg.frostedresearch.knowledge.link.SlotPreview.Slot> preview) {
        ListTag list = new ListTag();
        for (var slot : preview) {
            CompoundTag entry = new CompoundTag();
            entry.putString("reason", slot.reason().name().toLowerCase(Locale.ROOT));
            if (slot.record() != null) slot.record().observation().ifPresent(o -> entry.put("record", recordView(o)));
            if (slot.candidate() != null) slot.candidate().observation().ifPresent(o -> entry.put("candidate", recordView(o)));
            entry.putInt("candidates", Math.min(99, slot.candidates()));
            if (slot.kind() != null) entry.putString("kind", slot.kind().name().toLowerCase(Locale.ROOT));
            if (!slot.field().isBlank()) entry.putString("field", slot.field());
            if (slot.operator() != null) entry.putString("operator", slot.operator().name().toLowerCase(Locale.ROOT));
            entry.putInt("other", slot.other());
            list.add(entry);
        }
        return list;
    }

    /**
     * 研究页显示一条记录所需的几项：记的是什么、在哪个群系。已交出的证据只存副本，原记录可能已丢弃，所以不靠客户端查找。
     * <p>
     * What the research page shows of one record: what it is and the biome it was made in. Submitted evidence keeps only
     * copies and the originals may be gone, so the page does not look records up by key.
     */
    private static CompoundTag recordView(Observation observation) {
        CompoundTag tag = new CompoundTag();
        tag.put("key", KnowledgeState.encode(KnowledgeKey.CODEC, observation.key()));
        tag.putString("type", observation.type().name().toLowerCase(Locale.ROOT));
        tag.putString("object", observation.object().toString());
        var biome = observation.value("biome");
        if (biome.known()) biome.text().ifPresent(value -> tag.putString("biome", value));
        return tag;
    }

    /**
     * 一次研究的全部阶段：已完成、当前、待做，以及跳过的阶段。已完成的阶段附上结论和当时用上的证据记录。
     * <p>
     * Every stage of a run in its saved order: done, current, upcoming or skipped. Done stages carry their conclusion
     * and the evidence records they used.
     */
    private static ListTag stages(KnowledgeService service, ResearchHistory run, ProjectDefinition project,
                                  @javax.annotation.Nullable List<KnowledgeElement> pool) {
        ListTag list = new ListTag();
        var state = run.stageState();
        int current = state.order().indexOf(state.current());
        for (int i = 0; i < state.order().size(); i++) {
            String id = state.order().get(i);
            var stage = project.stage(id).orElse(null);
            if (stage == null) continue;
            var visit = state.visits().get(id);
            String status = run.completed() || i < current ? (visit == null ? "skipped" : "done")
                    : i == current ? "current" : "upcoming";
            CompoundTag entry = new CompoundTag();
            entry.putString("id", id);
            entry.putString("title", stage.title());
            entry.putString("status", status);
            if (status.equals("done")) {
                entry.putString("conclusion", stage.conclusion());
                entry.putString("objective", stage.objective());
                entry.putString("method", visit == null ? stage.method() : stage.variants().stream().filter(v -> v.id().equals(visit.variant()))
                        .findFirst().flatMap(v -> v.method()).orElse(stage.method()));
                if (pool != null) {
                    // The stage as it was worked: each task with the progress and records it ended with.
                    ListTag requirements = new ListTag();
                    for (var task : stage.tasks()) {
                        if (visit != null && !visit.tasks().contains(task.requirement().id())) continue;
                        CompoundTag requirement = progress(service, run, task.requirement(), pool);
                        requirement.putBoolean("optional", task.optional());
                        requirement.putString("method", task.method());
                        requirements.add(requirement);
                    }
                    entry.put("requirements", requirements);
                }
                ListTag records = new ListTag();
                for (var task : stage.tasks()) {
                    var bound = run.evidence().get(task.requirement().id());
                    if (bound != null) bound.values().stream().sorted(Comparator.comparing(o -> o.key().id()))
                            .forEach(o -> records.add(recordView(o)));
                }
                entry.put("records", records);
            }
            list.add(entry);
        }
        return list;
    }

    private static boolean activeLink(KnowledgeService service, LinkDiscovery link) {
        var rule = KnowledgeDefinitions.current().links().get(link.rule());
        if (rule == null || !KnowledgeKey.idea(rule.output()).equals(link.output()) || !service.isActive(link.output()) || rule.inputs().size() != link.inputs().size())
            return false;
        Map<String, KnowledgeElement> binding = new HashMap<>();
        for (var slot : rule.inputs()) {
            var key = link.inputs().get(slot.name());
            if (key == null || !service.isActive(key)) return false;
            var element = service.entry(key).element();
            if (!slot.matches(element, com.teammoeg.frostedresearch.knowledge.link.TagLookup.SERVER)) return false;
            binding.put(slot.name(), element);
        }
        return rule.conditions().stream().allMatch(c -> c.matches(binding))
                && rule.countsMatch(binding.values(), TagLookup.SERVER);
    }

    private static ListTag entries(KnowledgeService service, Collection<KnowledgeEntry> entries) {
        ListTag list = new ListTag();
        for (KnowledgeEntry entry : entries) {
            CompoundTag tag = element(service, service.describe(entry.element().key()), entry.resultType());
            tag.putString("source", entry.source().mechanism());
            tag.putLong("received_at", entry.source().time());
            tag.putLong("learned_at", entry.learnedAt());
            list.add(tag);
        }
        return list;
    }

    /** Every defined idea and result the team has neither filed nor received, ideas first and each kind by id. */
    private static ListTag undiscovered(KnowledgeService service) {
        var definitions = KnowledgeDefinitions.current();
        ListTag list = new ListTag();
        java.util.stream.Stream.concat(definitions.ideas().keySet().stream().sorted().map(KnowledgeKey::idea),
                definitions.results().keySet().stream().sorted().map(KnowledgeKey::result)).forEach(key -> {
            var query = service.query(key);
            if (query.inArchive() || query.inInbox()) return;
            list.add(element(service, service.describe(key), key.kind() == KnowledgeKey.Kind.RESULT ? ResultIcons.type(new ResourceLocation(key.id())) : ""));
        });
        return list;
    }

    /**
     * 一条知识的内容与状态，不含它是怎么得来的；来件、档案和编辑模式共用。成果附上完整的效果，界面据此画出它解锁的配方、多方块、视野或数值。
     * <p>
     * What a piece of knowledge says and how it stands, without how it was obtained; shared by the inbox, the archive
     * and the edit mode. A result carries its whole effect, from which the journal draws the recipes, multiblocks, views or
     * numbers it unlocks.
     *
     * @param resultType the result's type as recorded with it; empty for other kinds
     */
    private static CompoundTag element(KnowledgeService service, KnowledgeElement element, String resultType) {
        KnowledgeKey key = element.key();
        CompoundTag tag = new CompoundTag();
        tag.put("key", KnowledgeState.encode(KnowledgeKey.CODEC, key));
        tag.put("element", KnowledgeState.encode(KnowledgeElement.CODEC, element));
        String title = element.title().isBlank() ? element.observation().map(o -> o.object().toString()).orElse(key.id()) : element.title();
        tag.putString("title", title);
        tag.putString("body", element.body());
        tag.putString("kind", key.kind().name().toLowerCase(Locale.ROOT));
        var query = service.query(key);
        tag.putString("status", query.status().name());
        tag.putBoolean("active", query.active());
        tag.putString("subtype", element.observation().map(o -> o.type().name().toLowerCase(Locale.ROOT)).orElse(resultType));
        String group = element.observation().map(o -> o.type() + ":" + o.object() + ":" + o.value("biome")).orElse(key.id());
        tag.putString("group", group);
        // Observations draw what they record on the client; ideas and results carry their definitions' icons.
        if (key.kind() != KnowledgeKey.Kind.OBSERVATION) {
            var icon = KnowledgeIconView.of(element);
            if (icon != null) tag.put("icon", icon);
        }
        if (key.kind() == KnowledgeKey.Kind.RESULT) {
            var effect = KnowledgeAvailability.result(new ResourceLocation(key.id()));
            if (effect != null) tag.put("effect", KnowledgeState.encode(ResearchResult.CODEC, effect));
        }
        return tag;
    }
}
