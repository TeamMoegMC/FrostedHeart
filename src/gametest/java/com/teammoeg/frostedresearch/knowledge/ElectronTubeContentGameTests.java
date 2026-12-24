package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.teammoeg.frostedresearch.FHRegistry;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.CircuitQuestion;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.link.LinkMatcher;
import com.teammoeg.frostedresearch.knowledge.link.TagLookup;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.research.Research;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.SOURCE;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observation;

/** Exercises the companion pack's actual staged studies, Create items, recipes and retired research effects. */
@GameTestHolder("frostedresearch_electron_content")
@PrefixGameTestTemplate(false)
public final class ElectronTubeContentGameTests {
    private static final String OLD = "electron_tube";
    private static final ResourceLocation ROSE = id("rose_quartz");
    private static final ResourceLocation MILL = id("powered_millstone_design");
    private static final ResourceLocation MINIATURE = id("redstone_miniaturization");
    private static final ResourceLocation TUBE = id(OLD);
    private static final ResourceLocation HANDLING = id("mechanical_handling");
    private static final List<String> CHILDREN = List.of("mechanical_crafter", "precision_mechanism");

    private record Design(String nonce, ResourceLocation result, ResourceLocation recipe) {}
    private static final Design ELECTRON = new Design("b57d5551a07844b1", id("electron_tube_design"),
            new ResourceLocation("create:crafting/materials/electron_tube"));
    private static final Design DEPLOYER = new Design("7f09f15f3749468c", id("deployer_design"),
            new ResourceLocation("create:crafting/kinetics/deployer"));
    private static final Design ARM = new Design("41c6c03849954567", id("mechanical_arm_design"),
            new ResourceLocation("create:crafting/kinetics/mechanical_arm"));
    private static final Set<Design> DESIGNS = Set.of(ELECTRON, DEPLOYER, ARM);

    /** Install the live pack JSON for one synchronous test. Keep the original registry and its numeric IDs intact. */
    private static void withContent(GameTestHelper h, Runnable check) throws IOException {
        var previous = KnowledgeDefinitions.current();
        var registry = FHResearch.researches;
        try {
            var copy = new FHRegistry<Research>();
            copy.deserialize(registry.serialize());
            registry.forEach(copy::register);
            var directory = KnowledgeGuidanceGameTests.findCompanionKnowledge().resolve("../../../../../config/fhresearches").normalize();
            for (var name : List.of(OLD, CHILDREN.get(0), CHILDREN.get(1))) {
                var json = JsonParser.parseString(Files.readString(directory.resolve(name + ".json")));
                var definition = Research.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(false, h::fail);
                definition.setId(name);
                copy.register(definition);
            }
            FHResearch.researches = copy;
            FHResearch.clearCache();
            SteamPowerGameTests.install();
            LegacyResearchBridge.refreshDefinitions();
            TechnologyAccessResolver.invalidateAll();
            h.assertTrue(TUBE.equals(LegacyResearchBridge.replacements().get(OLD)), "electron tube is the primary successor");
            for (var design : DESIGNS) {
                h.assertTrue(FHResearch.getResearch(OLD).getEffects().stream().anyMatch(e -> design.nonce.equals(e.getNonce())),
                        "original effect exists " + design.nonce);
                h.assertTrue(h.getLevel().getRecipeManager().byKey(design.recipe).isPresent(), "real Create recipe " + design.recipe);
            }
            check.run();
        } finally {
            FHResearch.researches = registry;
            FHResearch.clearCache();
            KnowledgeDefinitions.install(previous);
            LegacyResearchBridge.refreshDefinitions();
            TechnologyAccessResolver.invalidateAll();
        }
        h.succeed();
    }

    /** The two raw observations suffice even before the team learns the millstone design. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void linkRawMaterialsAndUseThreeOptionalObservations(GameTestHelper h) throws IOException {
        withContent(h, () -> {
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                var rule = KnowledgeDefinitions.current().links().get(ROSE);
                var dust = ItemRetrieval.observe(actor.player, new ItemStack(Items.REDSTONE));
                var quartz = ItemRetrieval.observe(actor.player, new ItemStack(Items.QUARTZ));
                var inputs = List.of(quartz.key(), dust.key());
                service.produce(dust, SOURCE);
                service.produce(quartz, SOURCE);
                h.assertTrue(service.matchLink(ROSE, inputs).isPresent() && service.matchLink(ROSE, List.of(dust.key())).isEmpty()
                        && service.matchLink(ROSE, List.of(quartz.key())).isEmpty(), "exactly the raw pair is needed");
                var wire = observation(Observation.Type.BLOCK, "minecraft:redstone_wire", Map.of());
                var polished = ItemRetrieval.observe(actor.player, AllItems.POLISHED_ROSE_QUARTZ.asStack());
                h.assertTrue(LinkMatcher.bindExact(List.of(wire, quartz), rule.pattern(), TagLookup.SERVER).isPresent()
                        && LinkMatcher.bindExact(List.of(dust, polished), rule.pattern(), TagLookup.SERVER).isEmpty(),
                        "dust on the ground also works, but polished rose quartz cannot substitute for nether quartz");
                h.assertTrue(KnowledgeLinkSessions.numbers(service, rule) == 3, "three optional components");
                int remaining = 3;
                for (var item : List.of(Items.REDSTONE_TORCH, Items.REPEATER, Items.COMPARATOR)) {
                    service.produce(ItemRetrieval.observe(actor.player, new ItemStack(item)), SOURCE);
                    h.assertTrue(KnowledgeLinkSessions.numbers(service, rule) == --remaining, "one less numeral for " + item);
                }
                var wall = observation(Observation.Type.BLOCK, "minecraft:redstone_wall_torch", Map.of());
                h.assertTrue(service.linkOptionalKnowledge(rule).stream().filter(c -> c.matches(wall)).count() == 1,
                        "wall-mounted and standing torches offer the same single bonus");
                h.assertTrue(service.link(ROSE, inputs).succeeded() && service.isActive(KnowledgeKey.idea(ROSE))
                        && service.startResearch(ROSE).isEmpty(), "early link grants the idea, millstone still required to start");
                service.produce(KnowledgeElement.result(MILL), SOURCE);
                h.assertTrue(service.researchStartStatus(ROSE) == KnowledgeService.Status.LEARNABLE, "millstone opens the study");
            }
        });
    }

    /** Uses Create's real two-hand item lifecycle, including cancellation and direct inventory delivery. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void finishingSandpaperAfterMillstoneGivesTheIdea(GameTestHelper h) throws IOException {
        withContent(h, () -> {
            h.setBlock(new BlockPos(1, 1, 2), Blocks.STONE);
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var player = actor.player;
                var service = KnowledgeService.forPlayer(player);
                var idea = KnowledgeKey.idea(ROSE);
                KnowledgeBehaviorBridge.obtained(player, List.of(AllItems.POLISHED_ROSE_QUARTZ.asStack()));
                h.assertTrue(!service.isActive(idea), "polished quartz alone is too early");
                service.produce(KnowledgeElement.result(MILL), SOURCE);
                KnowledgeBehaviorBridge.obtained(player, List.of(AllItems.ROSE_QUARTZ.asStack()));
                var paper = AllItems.SAND_PAPER.asStack();
                player.setItemInHand(InteractionHand.MAIN_HAND, paper);
                player.setItemInHand(InteractionHand.OFF_HAND, AllItems.ROSE_QUARTZ.asStack(2));
                paper.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
                h.assertTrue(player.isUsingItem(), "sandpaper starts working on the offhand crystal");
                player.releaseUsingItem();
                h.assertTrue(!service.isActive(idea), "interrupted polishing and raw quartz do not count");
                paper.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
                h.assertTrue(player.isUsingItem() && !service.isActive(idea), "the output must exist before discovery");
                for (int tick = 0; tick < 128 && player.isUsingItem(); tick++) {
                    player.tickCount++;
                    player.tick();
                    player.doTick();
                }
                h.assertTrue(!player.isUsingItem() && player.getInventory().countItem(AllItems.POLISHED_ROSE_QUARTZ.get()) == 1,
                        "Create returned one polished crystal to the inventory");
                h.assertTrue(IdeaAcquisitionService.chance(service, ROSE) == 1 && service.isActive(idea),
                        "the first finished crystal guarantees the same idea");
            }
        });
    }

    /** Run the actual bench allocator with exact inputs, including a damaged sheet of sandpaper. */
    private static void lab(GameTestHelper h, KnowledgeService service, UUID run, String task, List<ItemStack> inputs,
                            Set<Item> retained, Item product) {
        var experiment = service.experimentRequirement(run, task).orElseThrow();
        h.assertTrue(experiment.duration() == 200 && experiment.space().exposure() == ProjectRequirement.Exposure.ENCLOSED
                && ExperimentBenches.atLeast(experiment) == inputs.size(), "short enclosed lab " + task);
        var found = new ArrayList<ExperimentBenches.Found>();
        for (var input : inputs)
            found.add(new ExperimentBenches.Found(new BlockPos(found.size(), 0, 0), input, ExperimentBenches.Problem.NONE));
        for (var bench : found)
            h.assertTrue(!ExperimentBenches.plan(experiment, found.stream().filter(b -> b != bench).toList()).ready(),
                    "must supply " + bench.stack());
        var plan = ExperimentBenches.plan(experiment, found);
        h.assertTrue(plan.ready() && plan.held().size() == inputs.size(), "every listed input has its own bench");
        for (var use : plan.held())
            h.assertTrue(use.supply() == 1 && use.consumes() != retained.contains(use.stack().getItem()),
                    "consume or return the correct material " + use.stack());
        var outputs = plan.held().stream().map(ExperimentBenches.Use::output).filter(s -> !s.isEmpty()).toList();
        h.assertTrue(product == Items.AIR ? outputs.isEmpty() :
                outputs.size() == 1 && outputs.get(0).is(product) && outputs.get(0).getCount() == 1,
                "deliver exactly the planned prototype on a freed bench " + task);
        h.assertTrue(service.recordExperiment(run, task).succeeded() && !service.recordExperiment(run, task).succeeded(),
                "settle the laboratory work once");
    }

    private static void access(GameTestHelper h, ServerPlayer player, Set<Design> earned, boolean downstream) {
        var team = ResearchDataAPI.getData(player).team();
        var service = KnowledgeService.forPlayer(player);
        var permissions = TechnologyAccessResolver.project(team);
        for (var design : DESIGNS)
            h.assertTrue(service.isActive(KnowledgeKey.result(design.result)) == earned.contains(design)
                    && permissions.recipe(design.recipe).allowed() == earned.contains(design),
                    "result and recipe agree for " + design.result + " in " + earned);
        for (var name : CHILDREN) {
            var child = FHResearch.getResearch(name);
            h.assertTrue(child.getParentIds().equals(Set.of(OLD)) && child.isUnlocked(team) == downstream,
                    "independent downstream research " + name + " open=" + downstream);
        }
    }

    /** The field suite supplies the physical measurements. Here the server records their outcome to test the content flow. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void comparisonThenCircuitsThenOnePrototypeAndSeparateHandling(GameTestHelper h) throws IOException {
        withContent(h, () -> {
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var player = actor.player;
                var service = KnowledgeService.forPlayer(player);
                service.produce(KnowledgeElement.result(MILL), SOURCE);
                KnowledgeBehaviorBridge.obtained(player, List.of(AllItems.POLISHED_ROSE_QUARTZ.asStack()));
                var comparison = service.startResearch(ROSE).orElseThrow();
                var paper = AllItems.RED_SAND_PAPER.asStack();
                paper.setDamageValue(1);
                var crystal = AllItems.POLISHED_ROSE_QUARTZ.asStack();
                lab(h, service, comparison, "compare", List.of(new ItemStack(Items.REDSTONE), new ItemStack(Items.QUARTZ),
                        crystal, paper), Set.of(crystal.getItem(), paper.getItem()), Items.AIR);
                h.assertTrue(!service.isActive(KnowledgeKey.result(MINIATURE)) && service.startResearch(TUBE).isEmpty(),
                        "the comparison needs a final draft");
                service.finishResearch(comparison);
                h.assertTrue(service.isActive(KnowledgeKey.result(MINIATURE)) && service.isActive(KnowledgeKey.idea(TUBE)),
                        "the discovery leads directly to the tube idea");
                var run = service.startResearch(TUBE).orElseThrow();
                var field = service.experimentRequirement(run, "circuits").orElseThrow();
                var lamp = field.observation().orElseThrow().condition();
                h.assertTrue(field.circuit().orElseThrow().deadlines().equals(List.of(7, 6, 8))
                        && field.space().site().orElseThrow().equals(new ProjectRequirement.Site(9, 5))
                        && field.space().researchers().orElseThrow().count() == 1
                        && lamp.matches(observation(Observation.Type.BLOCK, "minecraft:redstone_lamp", Map.of()))
                        && !lamp.matches(observation(Observation.Type.BLOCK, "minecraft:stone", Map.of()))
                        && service.observationTargets(CircuitQuestion.ID).size() == 1, "one staffed or manual circuit task");
                h.assertTrue(service.experimentRequirement(run, "assemble").isEmpty() && !service.requirementsMet(run),
                        "the tube cannot be assembled before the circuit work");
                h.assertTrue(service.recordObservationTask(run, "circuits").succeeded(), "record the completed field task");
                h.assertTrue(service.advanceStage(run, "circuits").succeeded(), "proceed from the completed task");
                lab(h, service, run, "assemble", List.of(crystal, AllItems.IRON_SHEET.asStack()), Set.of(), AllItems.ELECTRON_TUBE.get());
                access(h, player, Set.of(), false);
                h.assertTrue(service.startResearch(HANDLING).isEmpty(), "handling waits until the tube design is finalized");
                service.finishResearch(run);
                access(h, player, Set.of(ELECTRON), true);
                LegacyResearchBridge.claimItemRewards(ResearchDataAPI.getData(player).team(), player, OLD);
                h.assertTrue(player.getInventory().countItem(AllItems.ELECTRON_TUBE.get()) == 0, "no second tube from finalizing");
                var handling = service.startResearch(HANDLING).orElseThrow();
                h.assertTrue(service.experimentRequirement(handling, "assemble").isEmpty()
                        && !service.requirementsMet(handling), "fit the parts before assembling the Deployer");
                h.assertTrue(service.recordMinigameWin(handling, "fit_parts", NestingGame.PACK).succeeded()
                        && service.advanceStage(handling, "layout").succeeded(), "one packing puzzle opens assembly");
                lab(h, service, handling, "assemble", List.of(AllItems.ELECTRON_TUBE.asStack(),
                        AllBlocks.ANDESITE_CASING.asStack(), AllItems.BRASS_HAND.asStack()), Set.of(), AllBlocks.DEPLOYER.get().asItem());
                access(h, player, Set.of(ELECTRON), true);
                service.finishResearch(handling);
                access(h, player, DESIGNS, true);
            }
        });
    }

    /** Check each independent 0.6 effect against the original two child definitions. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void partialUnlocksKeepOnlyTheirDesign(GameTestHelper h) throws IOException {
        withContent(h, () -> {
            for (var design : DESIGNS) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                    var old = ResearchDataAPI.getData(actor.player);
                    var service = KnowledgeService.forPlayer(actor.player);
                    old.get().getData(OLD).setEffectGranted(design.nonce, true);
                    LegacyResearchBridge.reconcile(old.team(), service);
                    access(h, actor.player, Set.of(design), design.equals(ELECTRON));
                    h.assertTrue(!service.legacyCompleted(TUBE) && !service.legacyCompleted(HANDLING)
                            && service.state().research().isEmpty(), "one old effect is not a completed project");
                    if (design.equals(ELECTRON)) {
                        h.assertTrue(service.researchStartStatus(HANDLING) == KnowledgeService.Status.LEARNABLE,
                                "the old tube design also opens the new handling study");
                        service.forget(KnowledgeKey.result(ELECTRON.result));
                        LegacyResearchBridge.reconcile(old.team(), service);
                        access(h, actor.player, Set.of(), false);
                    }
                }
            }
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                KnowledgeService.forPlayer(actor.player).produce(KnowledgeElement.result(ELECTRON.result), SOURCE);
                access(h, actor.player, Set.of(ELECTRON), false);
            }
        });
    }

    /** Paid materials lead back to the foundation. Completed saves retain all three recipes without a synthetic run. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void investedAndFinishedTeamsRetainDifferentCredit(GameTestHelper h) throws IOException {
        withContent(h, () -> {
            for (boolean finished : List.of(false, true)) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                    var old = ResearchDataAPI.getData(actor.player);
                    var service = KnowledgeService.forPlayer(actor.player);
                    var raw = old.get().getData(OLD);
                    raw.setActive();
                    if (finished) raw.setFinished(true);
                    LegacyResearchBridge.reconcile(old.team(), service);
                    int acquisitions = service.state().acquisitions().size();
                    LegacyResearchBridge.reconcile(old.team(), service);
                    h.assertTrue(service.state().acquisitions().size() == acquisitions && service.state().research().isEmpty()
                            && raw.isActive() && raw.isCompleted() == finished && raw.getEffectData().isEmpty(),
                            "repeated migration preserves the legacy facts without fabricated progress");
                    h.assertTrue(service.legacyCompleted(TUBE) == finished && service.legacyCompleted(HANDLING) == finished,
                            "both successor completion credits reflect the old completion flag");
                    access(h, actor.player, finished ? DESIGNS : Set.of(), finished);
                    if (!finished) {
                        service.produce(KnowledgeElement.result(MILL), SOURCE);
                        h.assertTrue(service.researchStartStatus(ROSE) == KnowledgeService.Status.LEARNABLE
                                && service.startResearch(TUBE).isEmpty(), "only the foundation idea survives a material payment");
                    }
                }
            }
        });
    }
}
