package com.teammoeg.frostedresearch.knowledge.definition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/**
 * Ordered stage with variants that can adjust its work, recipe grants, or whether it is visited.
 *
 * @param completionRecipes     recipes this team may craft from the moment the stage's tasks are done until the run ends
 * @param completionMultiblocks unique names of multiblocks the team may form over the same time
 */
public record StageDefinition(String id, String title, String objective, String method, String conclusion,
        List<Task> tasks, List<Variant> variants, List<ResourceLocation> completionRecipes,
        Optional<ExperimentReview> experimentReview, List<ResourceLocation> completionFindings,
        List<ResourceLocation> completionMultiblocks) {
    public static final Codec<StageDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.fieldOf("id").forGetter(StageDefinition::id),
        ProjectRequirement.field(Codec.STRING,"title","").forGetter(StageDefinition::title),
        ProjectRequirement.field(Codec.STRING,"objective","").forGetter(StageDefinition::objective),
        ProjectRequirement.field(Codec.STRING,"method","").forGetter(StageDefinition::method),
        ProjectRequirement.field(Codec.STRING,"conclusion","").forGetter(StageDefinition::conclusion),
        ProjectRequirement.field(Task.CODEC.listOf(),"tasks",List.of()).forGetter(StageDefinition::tasks),
        ProjectRequirement.field(Variant.CODEC.listOf(),"variants",List.of()).forGetter(StageDefinition::variants),
        ProjectRequirement.field(ResourceLocation.CODEC.listOf(),"completion_recipes",List.of()).forGetter(StageDefinition::completionRecipes),
        KnowledgeKey.strictOptionalField(ExperimentReview.CODEC,"experiment_review").forGetter(StageDefinition::experimentReview),
        ProjectRequirement.field(ResourceLocation.CODEC.listOf(), "completion_findings", List.of()).forGetter(StageDefinition::completionFindings),
        ProjectRequirement.field(ResourceLocation.CODEC.listOf(), "completion_multiblocks", List.of()).forGetter(StageDefinition::completionMultiblocks)
    ).apply(i,StageDefinition::new));
    public StageDefinition {
        tasks = List.copyOf(tasks);
        variants = List.copyOf(variants);
        completionRecipes = List.copyOf(completionRecipes);
        completionFindings = List.copyOf(completionFindings);
        completionMultiblocks = List.copyOf(completionMultiblocks);
    }

    public StageDefinition(String id, String title, String objective, String method, String conclusion,
            List<Task> tasks, List<Variant> variants, List<ResourceLocation> completionRecipes) {
        this(id, title, objective, method, conclusion, tasks, variants, completionRecipes, Optional.empty(), List.of(), List.of());
    }

    /**
     * Review immediately following an experiment. A team with a matching active result goes directly to the success
     * stage at settlement. Other teams receive the idea and stay here until they can continue with the new result.
     */
    public record ExperimentReview(List<ResourceLocation> resultsAny, ResourceLocation failureIdea, String successStage) {
        public static final Codec<ExperimentReview> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("results_any").forGetter(ExperimentReview::resultsAny),
            ResourceLocation.CODEC.fieldOf("failure_idea").forGetter(ExperimentReview::failureIdea),
            Codec.STRING.fieldOf("success_stage").forGetter(ExperimentReview::successStage)
        ).apply(i, ExperimentReview::new));

        public ExperimentReview { resultsAny = List.copyOf(resultsAny); }

        /** Uses the same knowledge test when settling the trial and subsequently awaiting its principle. */
        public boolean satisfiedBy(java.util.function.Predicate<KnowledgeKey> active) {
            return resultsAny.stream().map(KnowledgeKey::result).anyMatch(active);
        }
    }
    public record Task(ProjectRequirement requirement, boolean optional, String method) {
        public static final Codec<Task> CODEC=RecordCodecBuilder.create(i -> i.group(
            ProjectRequirement.CODEC.fieldOf("requirement").forGetter(Task::requirement),
            ProjectRequirement.field(Codec.BOOL,"optional",false).forGetter(Task::optional),
            ProjectRequirement.field(Codec.STRING,"method","").forGetter(Task::method)
        ).apply(i,Task::new));
    }
    /** Conditions evaluated when choosing a variant. Stage variants refer to prior saved visits. */
    public record When(List<KnowledgeCondition> knowledgeAll,List<String> tasksAll,Map<String,String> variantsAll) {
        public static final Codec<When> CODEC=RecordCodecBuilder.create(i -> i.group(
            ProjectRequirement.field(KnowledgeCondition.CODEC.listOf(),"knowledge_all",List.of()).forGetter(When::knowledgeAll),
            ProjectRequirement.field(Codec.STRING.listOf(),"tasks_all",List.of()).forGetter(When::tasksAll),
            ProjectRequirement.field(Codec.unboundedMap(Codec.STRING,Codec.STRING),"variants_all",Map.of()).forGetter(When::variantsAll)
        ).apply(i,When::new));
        public When { knowledgeAll=List.copyOf(knowledgeAll);tasksAll=List.copyOf(tasksAll);variantsAll=Map.copyOf(variantsAll); }
    }
    /** A conditional stage configuration. An explicit recipe list replaces the stage's default list. */
    public record Variant(String id,Optional<When> when,List<String> omitTasks,Optional<String> method,
            boolean skipStage,Optional<List<ResourceLocation>> completionRecipes) {
        public static final Codec<Variant> CODEC=RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(Variant::id),
            KnowledgeKey.strictOptionalField(When.CODEC,"when").forGetter(Variant::when),
            ProjectRequirement.field(Codec.STRING.listOf(),"omit_tasks",List.of()).forGetter(Variant::omitTasks),
            KnowledgeKey.strictOptionalField(Codec.STRING,"method").forGetter(Variant::method),
            ProjectRequirement.field(Codec.BOOL,"skip_stage",false).forGetter(Variant::skipStage),
            KnowledgeKey.strictOptionalField(ResourceLocation.CODEC.listOf(),"completion_recipes").forGetter(Variant::completionRecipes)
        ).apply(i,Variant::new));
        public Variant { omitTasks=List.copyOf(omitTasks);completionRecipes=completionRecipes.map(List::copyOf); }
    }

    /** Resolves the recipe list for an existing visit without re-evaluating its knowledge conditions. */
    public List<ResourceLocation> completionRecipesFor(String variantId) {
        return variants.stream().filter(variant -> variant.id().equals(variantId)).findFirst()
            .flatMap(Variant::completionRecipes).orElse(completionRecipes);
    }
}
