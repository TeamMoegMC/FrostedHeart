package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.knowledge.definition.*;
import com.teammoeg.frostedresearch.knowledge.state.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** Pure stage resolution; callers persist entry choices only at actual lifecycle/actions. */
public final class ResearchStages {
    private static final ResourceLocation MATERIAL_MIXING = new ResourceLocation("the_winter_rescue", "material_mixing");

    private ResearchStages() {}
    public static ResearchHistory prepare(KnowledgeService service,ResearchHistory run) {
        var project=KnowledgeDefinitions.current().projects().get(run.project());
        if(project==null || !run.open()) return run;
        // Keep the open run of the former layout/trial mixer study when loading its single assembly task.
        if (MATERIAL_MIXING.equals(run.project()) && run.stageState().order().equals(List.of("layout", "trial"))
                && project.allRequirements().stream().anyMatch(task -> task.id().equals("assemble_mechanical_mixer"))) {
            var old = run.stageState();
            var migrated = run.withStages(new StageRunState(List.of("main"), "main", old.visits(),
                    old.completedTasks(), old.legacyProgress()));
            return migrated.withStages(nextVisit(service, migrated, 0).orElseThrow());
        }
        if (!run.stageState().visits().isEmpty()) return run;
        var stages=project.orderedStages();
        var ids=stages.get(0).tasks().stream().map(t -> t.requirement().id()).collect(java.util.stream.Collectors.toSet());
        var archived=project.stages().isEmpty() ? LegacyStageProgress.empty() : LegacyStageProgress.excluded(run,ids);
        if(!project.stages().isEmpty()) run=run.retainTasks(ids);
        var state=new StageRunState(stages.stream().map(StageDefinition::id).toList(),stages.get(0).id(),Map.of(),Set.of(),archived);
        var initial = run.withStages(state);
        return initial.withStages(nextVisit(service, initial, 0).orElseThrow());
    }
    private static StageDefinition.Variant selectVariant(KnowledgeService service,ResearchHistory run,StageDefinition stage) {
        return stage.variants().stream().filter(variant -> variant.when().map(when ->
            when.knowledgeAll().stream().allMatch(c -> service.matchKnowledge(c).isPresent()) &&
            when.tasksAll().stream().allMatch(run.stageState().completedTasks()::contains) &&
            when.variantsAll().entrySet().stream().allMatch(entry -> {
                var visit=run.stageState().visits().get(entry.getKey());
                return visit!=null && visit.variant().equals(entry.getValue());
            })).orElse(true)).findFirst().orElse(null);
    }
    private static StageRunState enter(ResearchHistory run,StageDefinition stage,StageDefinition.Variant selected) {
        Set<String> omitted=selected==null ? Set.of() : new HashSet<>(selected.omitTasks());
        return run.stageState().enter(stage.id(),new StageRunState.Visit(selected==null ? "default" : selected.id(),
            stage.tasks().stream().map(t -> t.requirement().id()).filter(id -> !omitted.contains(id)).toList(),false,List.of()));
    }
    /** Finds the next visit in the saved order, leaving skipped stages without tasks or recipe grants. */
    public static Optional<StageRunState> next(KnowledgeService service,ResearchHistory run) {
        return nextVisit(service, run, run.stageState().order().indexOf(run.stageState().current()) + 1);
    }

    /**
     * Resolves a review as the preceding experiment or minigame finishes. Entering the selected stage immediately
     * preserves this decision across later discoveries, repeated table callbacks, and saving the world.
     */
    public static ResearchHistory reviewExperiment(KnowledgeService service, ResearchHistory run) {
        var state = run.stageState();
        int next = state.order().indexOf(state.current()) + 1;
        if (next >= state.order().size() || !state.visits().get(state.current()).ready()) return run;
        var project = KnowledgeDefinitions.current().projects().get(run.project());
        var review = project.stage(state.order().get(next)).flatMap(StageDefinition::experimentReview);
        if (review.isEmpty()) return run;
        if (review.get().satisfiedBy(service::isActive)) {
            int success = state.order().indexOf(review.get().successStage());
            if (success > next) next = success;
        }
        return nextVisit(service, run, next).map(stages -> update(service, run.withStages(stages))).orElse(run);
    }
    private static Optional<StageRunState> nextVisit(KnowledgeService service, ResearchHistory run, int next) {
        var project=KnowledgeDefinitions.current().projects().get(run.project());
        var state=run.stageState();
        for(int i=next;i<state.order().size();i++) {
            var stage=project.stage(state.order().get(i)).orElse(null);
            if(stage==null) return Optional.empty();
            var variant=selectVariant(service,run,stage);
            // An older run may have a different final stage in its saved order.
            if(variant==null || !variant.skipStage() || i==state.order().size()-1)
                return Optional.of(enter(run,stage,variant));
        }
        return Optional.empty();
    }
    /** A shared finding can also arrive while the team already has the other project's opening drawing open. */
    public static ResearchHistory skipKnownOpening(KnowledgeService service, ResearchHistory run) {
        var state = run.stageState();
        if (!run.open() || state.order().size() < 2 || !state.current().equals(state.order().get(0))) return run;
        var stage = current(run).orElse(null);
        if (stage == null || stage.variants().stream().noneMatch(StageDefinition.Variant::skipStage)) return run;
        var variant = selectVariant(service, run, stage);
        return variant != null && variant.skipStage() ? next(service, run).map(run::withStages).orElse(run) : run;
    }
    public static Optional<StageDefinition> current(ResearchHistory run) {
        var project=KnowledgeDefinitions.current().projects().get(run.project());
        return project==null ? Optional.empty() : project.stage(run.stageState().current());
    }
    public static boolean available(ResearchHistory run) {
        return availableVisit(run,run.stageState().current());
    }
    public static boolean availableVisit(ResearchHistory run,String stageId) {
        var project=KnowledgeDefinitions.current().projects().get(run.project());
        var stage=project==null ? null : project.stage(stageId).orElse(null);var visit=run.stageState().visits().get(stageId);
        if(stage==null || visit==null) return false;
        if(stage.variants().isEmpty() ? !visit.variant().equals("default") : stage.variants().stream().noneMatch(v -> v.id().equals(visit.variant()))) return false;
        Set<String> defined=new HashSet<>();stage.tasks().forEach(t -> defined.add(t.requirement().id()));
        return defined.containsAll(visit.tasks());
    }
    public static List<StageDefinition.Task> tasks(ResearchHistory run) {
        if(!available(run)) return List.of();
        var visit=run.stageState().visits().get(run.stageState().current());
        return current(run).orElseThrow().tasks().stream().filter(t -> visit.tasks().contains(t.requirement().id())).toList();
    }
    public static ResearchHistory update(KnowledgeService service,ResearchHistory raw) {
        var run=skipKnownOpening(service,prepare(service,raw));
        if(!available(run)) return run;
        var state=run.stageState();var stage=current(run).orElseThrow();var visit=state.visits().get(state.current());
        for(var task:tasks(run)) if(service.requirementMet(run,task.requirement())) state=state.success(task.requirement().id());
        boolean flat=KnowledgeDefinitions.current().projects().get(run.project()).stages().isEmpty();
        boolean ready=tasks(run).stream().filter(t -> !t.optional()).allMatch(t -> service.requirementMet(run,t.requirement())) && (!flat || !tasks(run).isEmpty())
            && stage.experimentReview().map(review -> review.satisfiedBy(service::isActive)).orElse(true);
        if(!visit.ready() && ready) state=state.enter(state.current(),new StageRunState.Visit(visit.variant(),visit.tasks(),true,stage.completionRecipesFor(visit.variant())));
        return run.withStages(state);
    }
    public static boolean last(ResearchHistory run) {
        return !run.stageState().order().isEmpty() && run.stageState().current().equals(run.stageState().order().get(run.stageState().order().size()-1));
    }
}
