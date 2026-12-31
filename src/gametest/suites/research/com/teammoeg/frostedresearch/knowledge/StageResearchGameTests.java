package com.teammoeg.frostedresearch.knowledge;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.knowledge.definition.*;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.state.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.*;
import net.minecraftforge.gametest.*;
import java.util.*;

@GameTestHolder("frostedresearch_m4")
@PrefixGameTestTemplate(false)
public final class StageResearchGameTests {
    static ResourceLocation id(String path) { return new ResourceLocation("stage_test",path); }
    static final AcquisitionSource SOURCE=new AcquisitionSource("test",Optional.empty(),1);
    @GameTest(batch="m4_stages",template="empty",timeoutTicks=60)
    public static void creativeCatalogueIncludesFutureStageTasks(GameTestHelper h) {
        var previous=KnowledgeDefinitions.current();
        try {
            install(definition());
            var service=new KnowledgeService(UUID.randomUUID(),new KnowledgeState(),1,() -> {});
            var normal=service.snapshot();
            var preview=KnowledgeView.create(service,true).getList("creative_projects",Tag.TAG_COMPOUND).getCompound(0);
            h.assertTrue(normal.getList("projects",Tag.TAG_COMPOUND).isEmpty(),"hidden project stays outside ordinary journal");
            var steps=preview.getList("stage_plan",Tag.TAG_COMPOUND);
            h.assertTrue(steps.size()==3 && preview.getList("requirements",Tag.TAG_COMPOUND).isEmpty(),"every task stands under its own step");
            var a=steps.getCompound(0);
            var tasks=a.getList("requirements",Tag.TAG_COMPOUND);
            h.assertTrue(tasks.size()==2 && tasks.getCompound(0).getString("id").equals("a_win") && tasks.getCompound(1).getBoolean("optional"),"optional tasks remain labelled optional");
            h.assertTrue(a.getString("conclusion").equals("a done") && a.getList("recipes",Tag.TAG_STRING).getString(0).equals("minecraft:crafting_table"),"what the step concludes and opens");
            h.assertTrue(steps.getCompound(2).getList("requirements",Tag.TAG_COMPOUND).getCompound(0).getString("id").equals("c_win"),"preview includes the last stage before starting");
            var variant=steps.getCompound(1).getList("variants",Tag.TAG_COMPOUND).getCompound(0);
            h.assertTrue(steps.getCompound(1).getList("variants",Tag.TAG_COMPOUND).size()==1 && variant.getList("when",Tag.TAG_COMPOUND).size()==2
                && variant.getString("method").equals("shortcut") && variant.contains("requirements") && variant.getList("requirements",Tag.TAG_COMPOUND).isEmpty()
                && !variant.contains("recipes"),"another course says what it needs and what it changes");
            h.assertTrue(service.state().research().isEmpty(),"preview creates no run");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }
    static ProjectDefinition definition() {
        return ProjectDefinition.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString("""
        {"title":"Stages","results":["stage_test:result"],"stages":[
          {"id":"a","conclusion":"a done","tasks":[{"requirement":{"id":"a_win","type":"calculation","level":1}},
            {"optional":true,"requirement":{"id":"optional","type":"calculation","level":1}}],"completion_recipes":["minecraft:crafting_table"]},
          {"id":"b","conclusion":"b done","tasks":[{"requirement":{"id":"b_win","type":"calculation","level":1}}],
           "variants":[{"id":"reference","when":{"knowledge_all":[{"kind":"idea","definition":"stage_test:reference"}],"tasks_all":["optional"]},"omit_tasks":["b_win"],"method":"shortcut"},{"id":"base"}]},
          {"id":"c","tasks":[{"requirement":{"id":"c_win","type":"calculation","level":1}}],
           "variants":[{"id":"reference","when":{"knowledge_all":[{"kind":"idea","definition":"stage_test:reference"}]},"omit_tasks":["c_win"]},{"id":"base"}]}
        ]}
        """)).getOrThrow(false,s -> {});
    }
    static void install(ProjectDefinition project) {
        install(id("project"), project);
    }
    static void install(ResourceLocation projectId, ProjectDefinition project) {
        var snapshot=new KnowledgeDefinitions.Snapshot(0,Map.of(id("idea"),new IdeaDefinition("Idea","",List.of(),List.of(projectId),true),
            id("reference"),new IdeaDefinition("Reference","",List.of(),List.of(),true)),Map.of(
                id("result"),new ResultDefinition(new ResearchResult.Finding(id("result"),List.of()),"Result","",List.of(),true),
                id("alternate"),new ResultDefinition(new ResearchResult.Finding(id("alternate"),List.of()),"Alternate","",List.of(),true),
                id("theory"),new ResultDefinition(new ResearchResult.Finding(id("theory"),List.of()),"Theory","",List.of(),true)),
            Map.of(),Map.of(),Map.of(projectId,project),List.of(), KnowledgeDefinitions.current().deskWork());
        if(!KnowledgeDefinitions.validate(snapshot).isEmpty()) throw new IllegalStateException(KnowledgeDefinitions.validate(snapshot).toString());
        KnowledgeDefinitions.install(snapshot);
    }
    static KnowledgeService service() {
        var s=new KnowledgeService(UUID.randomUUID(),new KnowledgeState(),1,() -> {});
        s.learn(KnowledgeElement.idea(id("idea")),SOURCE,KnowledgeService.Grant.NORMAL);return s;
    }

    /** Isolates the experiment settlement and the player's subsequent retry from the normal opening stages. */
    private static void installExperimentReview() {
        install(ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
            {"results":["stage_test:result"],"stages":[
              {"id":"layout","tasks":[{"requirement":{"id":"pack","type":"minigame","game":"frostedresearch:nesting_pack"}}]},
              {"id":"trial","tasks":[{"requirement":{"id":"first","type":"experiment","title":"Trial","duration":200}}]},
              {"id":"wait","objective":"The slider swings","experiment_review":{
                "results_any":["stage_test:theory","stage_test:alternate"],"failure_idea":"stage_test:reference","success_stage":"final"}},
              {"id":"retry_layout","tasks":[{"requirement":{"id":"repack","type":"minigame","game":"frostedresearch:nesting_pack"}}]},
              {"id":"retry_trial","tasks":[{"requirement":{"id":"retry","type":"experiment","title":"Retry","duration":200}}]},
              {"id":"final"}]}
            """)).getOrThrow(false, message -> {}));
    }

    private static UUID startTrial(KnowledgeService team) {
        var run = team.startResearch(id("project")).orElseThrow();
        team.recordMinigameWin(run, "pack", com.teammoeg.frostedresearch.knowledge.game.NestingGame.PACK);
        team.advanceStage(run, "layout");
        return run;
    }

    @GameTest(batch="m4_stages",template="empty",timeoutTicks=60)
    public static void trialAcceptsEitherResultAtSettlement(GameTestHelper helper) {
        var previous = KnowledgeDefinitions.current();
        try {
            installExperimentReview();
            for (var known : List.of(List.of("theory"), List.of("alternate"), List.of("theory", "alternate"))) {
                var team = service();
                var run = startTrial(team);
                for (var result : known) team.learn(KnowledgeElement.result(id(result)), SOURCE, KnowledgeService.Grant.NORMAL);
                var settled = team.settleExperiment(run, "first");
                helper.assertTrue(settled.progress().succeeded() && settled.reviewObjective().isEmpty()
                        && team.requirementsMet(run), "any accepted result at settlement goes directly to finalization");
                helper.assertTrue(!team.isActive(KnowledgeKey.idea(id("reference")))
                        && !team.isActive(KnowledgeKey.result(id("result"))), "success grants neither the failure idea nor the final design");
                helper.assertTrue(!team.recordExperiment(run, "first").succeeded()
                        && !team.state().research().get(run).stageState().visits().containsKey("wait"), "no duplicate settlement or review visit");
                helper.assertTrue(team.finishResearch(run).get(0).succeeded(), "finalize explicitly at the desk");
            }
            helper.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(batch="m4_stages",template="empty",timeoutTicks=60)
    public static void failedTrialRequiresKnowledgeAndFreshWorkAfterReload(GameTestHelper helper) {
        var previous = KnowledgeDefinitions.current();
        try {
            installExperimentReview();
            for (String result : List.of("theory", "alternate")) {
                var team = service();
                var run = startTrial(team);
                var failed = team.settleExperiment(run, "first");
                helper.assertTrue(failed.progress().succeeded() && failed.reviewObjective().orElseThrow().equals("The slider swings")
                        && team.isActive(KnowledgeKey.idea(id("reference"))), "first trial records the failure and gives the team's idea");
                var reloaded = new KnowledgeService(team.teamId(), KnowledgeState.read(team.state().write()), 2, () -> {});
                reloaded.initialize();
                service().learn(KnowledgeElement.result(id(result)), SOURCE, KnowledgeService.Grant.NORMAL);
                helper.assertTrue(!reloaded.recordExperiment(run, "first").succeeded()
                        && !reloaded.advanceStage(run, "wait").succeeded()
                        && !reloaded.requirementsMet(run), "stale table callback, another team and restart cannot release the trial");
                var waiting = reloaded.snapshot().getList("research", Tag.TAG_COMPOUND).getCompound(0)
                    .getCompound("stage").getList("waiting_for", Tag.TAG_COMPOUND);
                helper.assertTrue(waiting.size() == 2 && waiting.getCompound(0).getString("title").equals("Theory")
                    && waiting.getCompound(1).getString("title").equals("Alternate"),
                    "the journal names either result that lets this study continue after reloading");
                reloaded.learn(KnowledgeElement.result(id(result)), SOURCE, KnowledgeService.Grant.NORMAL);
                helper.assertTrue(reloaded.snapshot().getList("research", Tag.TAG_COMPOUND).getCompound(0)
                    .getCompound("stage").getList("waiting_for", Tag.TAG_COMPOUND).isEmpty(),
                    "the journal releases the waiting status after either result comes in");
                helper.assertTrue(reloaded.state().research().get(run).stageState().visits().get("wait").ready()
                        && reloaded.advanceStage(run, "wait").succeeded(), "learning either result immediately releases the same saved run");
                helper.assertTrue(!reloaded.advanceStage(run, "retry_layout").succeeded()
                        && reloaded.experimentRequirement(run, "retry").isEmpty(), "the first layout cannot stand in for a new puzzle");
                reloaded.recordMinigameWin(run, "repack", com.teammoeg.frostedresearch.knowledge.game.NestingGame.PACK);
                reloaded.advanceStage(run, "retry_layout");
                helper.assertTrue(!reloaded.requirementsMet(run) && reloaded.recordExperiment(run, "retry").succeeded()
                        && reloaded.advanceStage(run, "retry_trial").succeeded() && reloaded.finishResearch(run).get(0).succeeded(),
                        "fresh puzzle and fresh experiment allow explicit finalization");
            }
            helper.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(batch="m4_stages",template="empty",timeoutTicks=60)
    public static void flatExperimentRequiresAnOpenRunAndExplicitFinish(GameTestHelper helper) {
        var previous = KnowledgeDefinitions.current();
        try {
            var mixer = new ResourceLocation("the_winter_rescue", "material_mixing");
            var oldMixer = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                    {"results":["stage_test:result"],"stages":[{"id":"layout"},{"id":"trial"}]}
                    """)).getOrThrow(false, message -> {});
            install(mixer, oldMixer);
            var team = service();
            var run = team.startResearch(mixer).orElseThrow();
            var assembly = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"results":["stage_test:result"],"requirements":[
                  {"id":"assemble_mechanical_mixer","title":"Assemble the mixer","type":"experiment","duration":200,"materials":[
                    {"item":"minecraft:iron_ingot"},{"item":"minecraft:stone"},{"item":"minecraft:stick"},{"item":"minecraft:string"}],
                   "result":{"item":"create:mechanical_mixer"}}]}
                """)).getOrThrow(false, message -> {});
            install(mixer, assembly);
            String task = "assemble_mechanical_mixer";
            var fresh = service();
            helper.assertTrue(fresh.openRun(mixer).isEmpty()
                    && fresh.researchStartStatus(mixer) == KnowledgeService.Status.LEARNABLE,
                    "learning the idea makes the project available at the desk");
            helper.assertTrue(!fresh.recordExperiment(run, task).succeeded() && fresh.state().research().isEmpty(),
                    "an experiment cannot start a project");
            team.initialize();
            helper.assertTrue(team.experimentRequirement(run, task).isPresent() && !team.requirementsMet(run),
                    "existing team can assemble using its original run");
            var freshRun = fresh.startResearch(mixer).orElseThrow();
            for (var entry : Map.of(team, run, fresh, freshRun).entrySet()) {
                var researcher = entry.getKey();
                var active = entry.getValue();
                helper.assertTrue(researcher.openRun(mixer).orElseThrow().id().equals(active), "use the original open run");
                helper.assertTrue(!researcher.requirementsMet(active), "the desk still requires assembly");
                helper.assertTrue(researcher.recordExperiment(active, task).succeeded()
                        && researcher.requirementsMet(active) && researcher.state().research().get(active).open()
                        && !researcher.isActive(KnowledgeKey.result(id("result"))), "the bench records only the experiment");
                helper.assertTrue(!researcher.recordExperiment(active, task).succeeded(), "count the experiment once");
                helper.assertTrue(researcher.finishResearch(active).get(0).succeeded()
                        && researcher.isActive(KnowledgeKey.result(id("result"))), "finalizing at the desk grants the design");
            }
            helper.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(batch="m4_stages",template="empty",timeoutTicks=60)
    public static void knownRotorSkipsOpeningBeforeOrAfterStarting(GameTestHelper helper) {
        var previous = KnowledgeDefinitions.current();
        try {
            install(ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"results":["stage_test:result"],"stages":[
                  {"id":"drawing","tasks":[{"requirement":{"id":"draw","type":"calculation","level":1}}],
                   "variants":[{"id":"known","when":{"knowledge_all":[{"kind":"result","definition":"stage_test:theory"}]},
                   "skip_stage":true},{"id":"default"}]},
                  {"id":"assembly","tasks":[{"requirement":{"id":"build","type":"calculation","level":1}}]}]}
                """)).getOrThrow(false, message -> {}));
            for (boolean alreadyKnown : List.of(false, true)) {
                var team = service();
                var rotor = KnowledgeElement.result(id("theory"));
                if (alreadyKnown) team.learn(rotor, SOURCE, KnowledgeService.Grant.NORMAL);
                var run = team.startResearch(id("project")).orElseThrow();
                if (!alreadyKnown) {
                    helper.assertTrue(team.state().research().get(run).stageState().current().equals("drawing"), "first rotor requires drawing");
                    team.learn(rotor, SOURCE, KnowledgeService.Grant.NORMAL);
                }
                var state = team.state().research().get(run).stageState();
                helper.assertTrue(state.current().equals("assembly") && !state.completedTasks().contains("draw"), "skip drawing without recording a win");
                helper.assertTrue(!team.requirementsMet(run), "assembly is still required");
            }
            helper.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(batch="m4_stages",template="empty",timeoutTicks=60)
    public static void savedAssemblyChoiceDeterminesRecipeAndSkips(GameTestHelper helper) {
        var previous=KnowledgeDefinitions.current();
        try {
            var project=ProjectDefinition.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString("""
                {"title":"Prototype","results":["stage_test:result"],"stages":[
                  {"id":"assembly","tasks":[{"requirement":{"id":"assemble","type":"calculation","level":1}}],
                   "completion_recipes":["minecraft:crafting_table"],"variants":[
                     {"id":"theory","when":{"knowledge_all":[{"kind":"result","definition":"stage_test:theory"}]},
                      "completion_recipes":["minecraft:stick"]},{"id":"default"}]},
                  {"id":"trial","completion_recipes":["minecraft:furnace"],"variants":[
                     {"id":"skip","when":{"variants_all":{"assembly":"theory"}},"skip_stage":true},{"id":"default"}]},
                  {"id":"repair","variants":[
                     {"id":"skip","when":{"variants_all":{"assembly":"theory"}},"skip_stage":true},{"id":"default"}]},
                  {"id":"confirmation","tasks":[{"requirement":{"id":"confirm","type":"calculation","level":1}}]}
                ]}
                """)).getOrThrow(false,message -> {});
            install(project);

            var normal=service();
            var normalRun=normal.startResearch(id("project")).orElseThrow();
            normal.learn(KnowledgeElement.result(id("theory")),SOURCE,KnowledgeService.Grant.NORMAL);
            normal.recordCalculation(normalRun,"assemble",1);
            var normalAssembly=normal.state().research().get(normalRun).stageState().visits().get("assembly");
            helper.assertTrue(normalAssembly.temporaryRecipes().equals(List.of(new ResourceLocation("minecraft:crafting_table"))),
                    "learning after entry keeps the original assembly recipe");
            normal.advanceStage(normalRun,"assembly");
            helper.assertTrue(normal.state().research().get(normalRun).stageState().current().equals("trial"),
                    "the original recipe and trial stay on the same route");

            var knowledge=new com.teammoeg.frostedresearch.data.TeamKnowledgeData();
            var legacy=new com.teammoeg.frostedresearch.data.TeamResearchData();
            var theoryUser=new KnowledgeService(UUID.randomUUID(),knowledge,1,() -> {});
            var directRecipe=new ResourceLocation("minecraft:stick");
            helper.assertTrue(!TechnologyAccessResolver.project(knowledge,legacy).recipe(directRecipe).allowed(),
                    "a variant recipe is managed before any visit");
            theoryUser.learn(KnowledgeElement.idea(id("idea")),SOURCE,KnowledgeService.Grant.NORMAL);
            theoryUser.learn(KnowledgeElement.result(id("theory")),SOURCE,KnowledgeService.Grant.NORMAL);
            var theoryRun=theoryUser.startResearch(id("project")).orElseThrow();
            theoryUser.forget(KnowledgeKey.result(id("theory")));
            helper.assertTrue(!TechnologyAccessResolver.project(knowledge,legacy).recipe(directRecipe).allowed(),
                    "a variant recipe requires assembly to be completed");
            theoryUser.recordCalculation(theoryRun,"assemble",1);
            var access=TechnologyAccessResolver.project(knowledge,legacy);
            helper.assertTrue(access.recipe(directRecipe).allowed()
                    && !access.recipe(new ResourceLocation("minecraft:crafting_table")).allowed(),
                    "the assembly variant grants its replacement recipe");
            helper.assertTrue(theoryUser.advanceStage(theoryRun,"assembly").succeeded(),"theory advances from assembly");
            var stages=knowledge.research().get(theoryRun).stageState();
            helper.assertTrue(stages.current().equals("confirmation") && stages.visits().keySet().equals(Set.of("assembly","confirmation")),
                    "one advance skips trial and repair without recording either visit");
            var finalAccess=TechnologyAccessResolver.project(knowledge,legacy);
            helper.assertTrue(finalAccess.recipe(directRecipe).allowed(),"the direct recipe stays available during confirmation");
            helper.assertTrue(!finalAccess.recipe(new ResourceLocation("minecraft:furnace")).allowed(),"a skipped stage grants no recipe");
            theoryUser.recordCalculation(theoryRun,"confirm",1);
            helper.assertTrue(theoryUser.finishResearch(theoryRun).get(0).succeeded(),"confirmation completes normally");
            helper.assertTrue(!TechnologyAccessResolver.project(knowledge,legacy).recipe(directRecipe).allowed(),
                    "finishing withdraws the temporary variant recipe");
            helper.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }
    @GameTest(batch="m4_stages",template="empty",timeoutTicks=60)
    public static void stageChoicesFreezeOnlyOnEntryAndAdvanceIsExplicit(GameTestHelper h) {
        var previous=KnowledgeDefinitions.current();try {
            install(definition());var s=service();var run=s.startResearch(id("project")).orElseThrow();
            h.assertTrue(s.recordCalculation(run,"b_win",1).status()==KnowledgeService.Status.NOT_FOUND,"future task cannot be submitted");
            s.recordCalculation(run,"a_win",1);
            var a=s.state().research().get(run);
            h.assertTrue(a.stageState().current().equals("a") && a.stageState().visits().get("a").ready() && !s.requirementsMet(run),"ready keeps current stage, optional not required, cannot finish early");
            h.assertTrue(a.stageState().visits().get("a").temporaryRecipes().contains(new ResourceLocation("minecraft:crafting_table")),"grant recorded immediately on required task completion");
            s.learn(KnowledgeElement.idea(id("reference")),SOURCE,KnowledgeService.Grant.NORMAL);
            s.recordCalculation(run,"optional",1);s.advanceStage(run,"a");
            var b=s.state().research().get(run);
            h.assertTrue(b.stageState().visits().get("b").variant().equals("reference") && s.requirements(b).isEmpty(),"ready-time optional work and knowledge choose an omitted-task variant on entry");
            h.assertTrue(s.advanceStage(run,"a").status()==KnowledgeService.Status.REQUIREMENTS_UNMET,"duplicate advance cannot jump twice");
            s.forget(KnowledgeKey.idea(id("reference")));
            h.assertTrue(s.state().research().get(run).stageState().visits().get("b").ready(),"reference forgetting does not undo ready fact");
            s.advanceStage(run,"b");s.learn(KnowledgeElement.idea(id("reference")),SOURCE,KnowledgeService.Grant.NORMAL);
            h.assertTrue(s.state().research().get(run).stageState().visits().get("c").variant().equals("base"),"knowledge after entry does not reselect current path");
            h.assertTrue(s.recordCalculation(run,"optional",1).status()==KnowledgeService.Status.NOT_FOUND,"previous optional task is closed");
            s.recordCalculation(run,"c_win",1);h.assertTrue(s.finishResearch(run).get(0).succeeded(),"last stage closes once by normal finish");
            h.assertTrue(s.finishResearch(run).get(0).status()==KnowledgeService.Status.NOT_FOUND,"repeat finish cannot duplicate output");h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }
    @GameTest(batch="m4_stage_restore",template="empty",timeoutTicks=60)
    public static void schemaFourAndMissingDefinitionsPreserveSavedChoices(GameTestHelper h) {
        var previous=KnowledgeDefinitions.current();try {
            var flat=new ProjectDefinition("Flat","",List.of(id("result")),List.of(ProjectRequirement.calculation("old","Old",1,1)));
            install(flat);var s=service();var run=s.startResearch(id("project")).orElseThrow();s.recordCalculation(run,"old",1);
            var tag=s.state().write();tag.putInt("schema_version",4);((CompoundTag)tag.getList("research",Tag.TAG_COMPOUND).get(0)).remove("stage_state");
            KnowledgeDefinitions.install(KnowledgeDefinitions.Snapshot.empty());var restored=KnowledgeState.read(tag);
            h.assertTrue(restored.research().get(run).calculations().get("old").equals(List.of(1)),"schema4 old progress survives while definitions absent");
            install(flat);var resumed=new KnowledgeService(UUID.randomUUID(),restored,1,() -> {});resumed.initialize();
            h.assertTrue(resumed.requirementsMet(run) && resumed.finishResearch(run).get(0).succeeded(),"restored flat research still needs no extra stage click");
            var second=KnowledgeState.read(restored.write());h.assertTrue(second.research().get(run).equals(restored.research().get(run)),"schema5 reads twice without changing stage history");
            install(definition());var staged=service();var current=staged.startResearch(id("project")).orElseThrow();staged.recordCalculation(current,"a_win",1);staged.advanceStage(current,"a");
            var saved=staged.state().research().get(current);KnowledgeDefinitions.install(KnowledgeDefinitions.Snapshot.empty());
            h.assertTrue(staged.recordCalculation(current,"b_win",1).status()==KnowledgeService.Status.NOT_FOUND && staged.state().research().get(current).equals(saved),"missing content does not erase or skip chosen stage");
            install(definition());h.assertTrue(staged.recordCalculation(current,"b_win",1).succeeded(),"restoring definitions continues same choice");h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }
    @GameTest(batch="m4_temporary_access",template="empty",timeoutTicks=60)
    public static void temporaryRecipeSourcesUnionAndWithdrawIndependently(GameTestHelper h) {
        var previous=KnowledgeDefinitions.current();try {
            install(definition());var defs=KnowledgeDefinitions.current();
            var projects=new HashMap<>(defs.projects());projects.put(id("other"),definition());
            var results=new HashMap<>(defs.results());results.put(id("design"),new ResultDefinition(new ResearchResult.Design(id("design"),List.of(new ResourceLocation("minecraft:crafting_table"))),"Design","",List.of(),true));
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0,defs.ideas(),results,Map.of(),Map.of(),projects,List.of()));
            var knowledge=new com.teammoeg.frostedresearch.data.TeamKnowledgeData();var legacy=new com.teammoeg.frostedresearch.data.TeamResearchData();
            var service=new KnowledgeService(UUID.randomUUID(),knowledge,1,() -> {});
            var recipe=new ResourceLocation("minecraft:crafting_table");
            h.assertTrue(!TechnologyAccessResolver.project(knowledge,legacy).recipe(recipe).allowed(),"temporary targets managed before any run");
            service.learn(KnowledgeElement.idea(id("idea")),SOURCE,KnowledgeService.Grant.NORMAL);
            var run=service.startResearch(id("project")).orElseThrow();service.recordCalculation(run,"a_win",1);
            var saved=knowledge.research().get(run);var other=UUID.randomUUID();
            knowledge.recordResearch(new ResearchHistory(other,id("other"),saved.origins(),1,false,List.of()).withStages(saved.stageState()));
            h.assertTrue(TechnologyAccessResolver.project(knowledge,legacy).recipe(recipe).sources().size()==2,"two open runs independently allow same recipe");
            service.abandonResearch(run);
            h.assertTrue(TechnologyAccessResolver.project(knowledge,legacy).recipe(recipe).sources().size()==1,"ending one run keeps the other grant");
            service.learn(KnowledgeElement.result(id("design")),SOURCE,KnowledgeService.Grant.NORMAL);
            service.completeResearch(other);
            var access=TechnologyAccessResolver.project(knowledge,legacy).recipe(recipe);
            h.assertTrue(access.allowed() && access.sources().size()==1 && access.sources().get(0) instanceof AccessSource.ResultSource,"permanent result survives all temporary grants ending");
            var serialized=AccessSource.CODEC.encodeStart(NbtOps.INSTANCE,new AccessSource.TemporaryResearchSource(id("project"),run,"a")).getOrThrow(false,e -> {});
            h.assertTrue(AccessSource.CODEC.parse(NbtOps.INSTANCE,serialized).result().isPresent(),"temporary provenance crosses snapshot codec");h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }
    @GameTest(batch="m4_flat_to_stages",template="empty",timeoutTicks=60)
    public static void migratedFutureFlatProgressIsRetainedWithoutCreditingLaterStages(GameTestHelper h) {
        var previous=KnowledgeDefinitions.current();try {
            install(definition());var service=service();var run=UUID.randomUUID();
            var old=new ResearchHistory(run,id("project"),List.of(KnowledgeKey.idea(id("idea"))),1,false,List.of())
                .withCalculation("a_win",1).withCalculation("b_win",1);
            service.state().recordResearch(old);service.initialize();var prepared=service.state().research().get(run);
            h.assertTrue(prepared.stageState().legacyProgress().calculations().get("b_win").equals(List.of(1)) && !prepared.calculations().containsKey("b_win"),"nonfirst flat progress is retained separately from active tasks");
            h.assertTrue(!service.snapshot().toString().contains("b_win"),"future task identity is not disclosed by stage snapshot");
            service.advanceStage(run,"a");
            h.assertTrue(!service.state().research().get(run).stageState().visits().get("b").ready(),"old future task progress cannot ready the newly entered second stage");
            service.recordCalculation(run,"b_win",1);h.assertTrue(service.state().research().get(run).stageState().visits().get("b").ready(),"new current task work is credited normally");
            var restored=KnowledgeState.read(service.state().write());
            h.assertTrue(restored.research().get(run).stageState().legacyProgress().equals(prepared.stageState().legacyProgress()),"archived legacy values survive codec round trip");h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }
}
