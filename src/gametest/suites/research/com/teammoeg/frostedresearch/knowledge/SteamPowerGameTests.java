package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.research.Research;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeJournalData;
import com.teammoeg.frostedresearch.knowledge.definition.*;
import com.teammoeg.frostedresearch.knowledge.experiment.SteamTrial;
import com.teammoeg.frostedresearch.knowledge.game.CylinderGame;
import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.util.*;
import static com.teammoeg.frostedresearch.knowledge.KnowledgeGuidanceGameTests.*;
import static com.teammoeg.frostedresearch.knowledge.game.CylinderGame.*;

@GameTestHolder("frostedresearch_steam")
@PrefixGameTestTemplate(false)
public final class SteamPowerGameTests {
    private static final ResourceLocation PROJECT = new ResourceLocation("the_winter_rescue:steam_powerd");
    private static final ResourceLocation SLIDER = new ResourceLocation("the_winter_rescue:slider_crank");
    private static final AcquisitionSource SOURCE_TEST = new AcquisitionSource("test", Optional.empty(), 1);

    @GameTest(template = "empty")
    public static void strokeRequiresVentingAndManualReturn(GameTestHelper h) {
        var board = new CylinderGame();
        for (int x = 1; x < 10; x++) {
            if (x != 6) board.place(Tool.WALL, WIDTH + x);
            board.place(Tool.WALL, 5 * WIDTH + x);
        }
        board.place(Tool.VALVE, 2 * WIDTH);
        board.place(Tool.WALL, 4 * WIDTH);
        board.place(Tool.PISTON, 2 * WIDTH + 1);
        board.click(SOURCE);
        h.assertTrue(board.phase() == Phase.EXTENDED && board.travel() == 5, "gap over piston is not a leak");
        board.drag(board.piston(), 5);
        h.assertTrue(board.travel() == 5, "pressure blocks return");
        board.click(board.valve());
        board.drag(board.piston(), 2);
        board = CylinderGame.load(board.save());
        h.assertTrue(board.phase() == Phase.RETURN && board.travel() == 3, "resume partial return");
        board.drag(board.piston(), 3);
        h.assertTrue(board.phase() == Phase.DONE, "complete round trip");

        var leak = new CylinderGame();
        leak.place(Tool.PISTON, WIDTH * 2 + 3);
        leak.place(Tool.VALVE, WIDTH * 2);
        leak.click(SOURCE);
        h.assertTrue(leak.phase() == Phase.FAILED && !leak.chamber(leak.piston(), false).path().isEmpty(), "leak");
        h.succeed();
    }

    public static void install() throws IOException {
        var root = findCompanionKnowledge();
        KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, readDir(root.resolve("ideas"), IdeaDefinition.CODEC),
                readDir(root.resolve("results"), ResultDefinition.CODEC), readDir(root.resolve("links"), LinkRule.CODEC),
                Map.of(), readDir(root.resolve("projects"), ProjectDefinition.CODEC), List.of()));
    }

    public static UUID theory(GameTestHelper h, KnowledgeService service, boolean known) {
        service.produce(KnowledgeElement.idea(PROJECT), SOURCE_TEST);
        service.produce(KnowledgeElement.result(new ResourceLocation("the_winter_rescue:hand_crank_design")), SOURCE_TEST);
        if (known) service.produce(KnowledgeElement.result(SLIDER), SOURCE_TEST);
        var id = service.startResearch(PROJECT).orElseThrow();
        h.assertTrue(service.recordMinigameWin(id,"assemble",CylinderGame.ID).succeeded(), "cylinder");
        if (!known) {
            h.assertTrue(service.isActive(KnowledgeKey.idea(SLIDER)) && !service.advanceStage(id,"motion").succeeded(), "wait for slider");
            service.produce(KnowledgeElement.result(SLIDER), SOURCE_TEST);
            h.assertTrue(service.advanceStage(id,"motion").succeeded(), "resume");
        }
        h.assertTrue(service.calculationLevel(id, "time_valves").orElse(-1) == 4, "four numeral cards");
        h.assertTrue(service.recordCalculation(id, "time_valves", 4).succeeded(), "solve");
        h.assertTrue(service.advanceStage(id,"valves").succeeded(), "enter trial");
        h.assertTrue(service.observationTargets(SteamTrial.ID).size() == 1, "one engine task");
        return id;
    }

    /** The journal must expose both the completed cylinder and the outstanding slider-crank study. */
    @GameTest(template = "empty", batch = "steam_journal")
    public static void steamJournalKeepsHistoryAndCurrentInstructions(GameTestHelper h) throws IOException {
        var previous = KnowledgeDefinitions.current();
        try {
            install();
            var service = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 1, () -> {});
            service.produce(KnowledgeElement.idea(PROJECT), SOURCE_TEST);
            service.produce(KnowledgeElement.result(new ResourceLocation("the_winter_rescue:hand_crank_design")), SOURCE_TEST);
            var id = service.startResearch(PROJECT).orElseThrow();
            var journal = new KnowledgeJournalData(service.snapshot());
            var project = journal.projects.stream().filter(p -> p.id().equals(PROJECT.toString())).findFirst().orElseThrow();
            h.assertTrue(!project.icon().isEmpty() && project.outcomes().size() == 6
                    && project.outcomes().stream().allMatch(out -> !out.icon().isEmpty()), "project and all six machine icons");
            var first = journal.run(id.toString()).journalRequirements();
            h.assertTrue(first.size() == 1 && first.get(0).game().equals(CylinderGame.ID.toString()), "open the cylinder board");
            h.assertTrue(service.recordMinigameWin(id, "assemble", CylinderGame.ID).succeeded(), "assemble");
            var waiting = new KnowledgeJournalData(service.snapshot()).run(id.toString());
            var steps = waiting.stage().stages();
            h.assertTrue(waiting.stage().waitingForResearch() && waiting.journalRequirements().isEmpty()
                    && steps.size() == 4 && steps.get(0).done() && steps.get(0).requirements().get(0).satisfied()
                    && steps.get(1).current(), "preserve completed work while waiting for slider-crank");
            service.produce(KnowledgeElement.result(SLIDER), SOURCE_TEST);
            var reviewed = new KnowledgeJournalData(service.snapshot()).run(id.toString());
            h.assertTrue(reviewed.readyToProceed() && reviewed.requirements().isEmpty(), "ready to advance without a task counter");
            h.assertTrue(service.advanceStage(id, "motion").succeeded(), "resume the original study");
            var valves = new KnowledgeJournalData(service.snapshot()).run(id.toString());
            h.assertTrue(!valves.stage().waitingForResearch() && valves.journalRequirements().get(0).level() == 4,
                    "the next step asks for four Roman numeral cards");
            h.assertTrue(service.recordCalculation(id, "time_valves", 4).succeeded()
                    && service.advanceStage(id, "valves").succeeded(), "advance to the physical trial");
            var trial = new KnowledgeJournalData(service.snapshot()).run(id.toString());
            h.assertTrue(trial.stage().recipes().size() == 2 && trial.journalRequirements().get(0).id().equals("turn_flywheel"),
                    "show two temporary recipes and the running flywheel task");
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", batch = "steam_progress")
    public static void formalRoutes(GameTestHelper h) throws IOException {
        var previous = KnowledgeDefinitions.current();
        try {
            install();
            for (boolean known : List.of(true, false)) {
                var service = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 1, () -> {});
                var run = theory(h, service, known);
                h.assertTrue(service.recordObservationTask(run, "turn_flywheel").succeeded(), "power supplied");
                service.finishResearch(run);
                h.assertTrue(service.state().research().get(run).completed(), "finalized");
                var results = KnowledgeDefinitions.current().projects().get(PROJECT).results();
                h.assertTrue(results.size() == 6 && results.stream().allMatch(r -> service.isActive(KnowledgeKey.result(r))), "six designs");
            }
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", batch = "tower_discovery")
    public static void boilingAndOwnTowerGiveHeatingIdea(GameTestHelper h) throws IOException {
        var previous = KnowledgeDefinitions.current();
        try {
            install();
            var service = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 1, () -> {});
            var tower = TwrKnowledgeFixtures.observation(Observation.Type.BLOCK, "frostedheart:generator_t1", Map.of(
                    "context.multiblock", ObservationValue.known("frostedheart:multiblocks/generator"),
                    "context.generator", ObservationValue.known("burning"),
                    "context.multiblock_owner", ObservationValue.known("own")));
            var seen = List.of(new IdeaAcquisitionService.Signal(IdeaAcquisitionService.OBSERVATION_COMPLETED,tower));
            var idea = KnowledgeKey.idea(new ResourceLocation("the_winter_rescue:generator_t2"));
            IdeaAcquisitionService.fire(service, seen, () -> 0);
            h.assertTrue(!service.isActive(idea), "water must have boiled");
            var pot = TwrKnowledgeFixtures.observation(Observation.Type.BLOCK,"caupona:stew_pot",
                    Map.of("context.stew_pot",ObservationValue.known("boiling_water")));
            service.produce(pot,SOURCE_TEST);
            IdeaAcquisitionService.fire(service, seen, () -> .99);
            h.assertTrue(service.isActive(idea), "guaranteed, without an engine");
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    /** Forge's test server has no KubeJS. Stand in for the two recipes during the migration check. */
    @GameTest(template = "empty", batch = "steam_heat_legacy")
    public static void towerHeatLegacy(GameTestHelper h) throws IOException {
        var previous = KnowledgeDefinitions.current();
        var manager = h.getLevel().getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        var saved = FHResearch.getResearch("generator_T2");
        var source = findCompanionKnowledge().resolve("../../../../../config/fhresearches/generator_T2.json").normalize();
        var legacyDefinition = Research.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
                com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(source))).getOrThrow(false, h::fail);
        legacyDefinition.setId("generator_T2");
        FHResearch.register(legacyDefinition);
        try (var actor = new TrialKilnGameTests.PlayerFixture(h); var old = new TrialKilnGameTests.PlayerFixture(h)) {
            install();
            var recipes = new ArrayList<net.minecraft.world.item.crafting.Recipe<?>>(original);
            var project = KnowledgeDefinitions.current().projects().get(new ResourceLocation("the_winter_rescue:generator_t2"));
            var targets = new ArrayList<ResourceLocation>();
            for (var result : project.results()) {
                if (!(KnowledgeDefinitions.current().results().get(result).result() instanceof ResearchResult.Design design)) continue;
                var id = design.recipes().get(0);
                targets.add(id);
                if (manager.byKey(id).isEmpty())
                    recipes.add(new net.minecraft.world.item.crafting.ShapelessRecipe(id, "",
                            net.minecraft.world.item.crafting.CraftingBookCategory.MISC, new ItemStack(net.minecraft.world.item.Items.STICK),
                            net.minecraft.core.NonNullList.of(net.minecraft.world.item.crafting.Ingredient.EMPTY,
                                    net.minecraft.world.item.crafting.Ingredient.of(net.minecraft.world.item.Items.STONE))));
            }
            manager.replaceRecipes(recipes);
            LegacyResearchBridge.refreshDefinitions();
            var team = com.teammoeg.frostedresearch.api.ResearchDataAPI.getData(actor.player).team();
            var service = KnowledgeService.forPlayer(actor.player);
            h.assertTrue(LegacyResearchBridge.isReplaced("generator_T2"), "mapping active");
            h.assertTrue(targets.stream().noneMatch(id -> TechnologyAccessResolver.project(team).recipe(id).allowed()), "locked");
            var data = com.teammoeg.frostedresearch.api.ResearchDataAPI.getData(old.player);
            var legacy = data.get().getData("generator_T2");
            legacy.setFinished(true);
            LegacyResearchBridge.reconcile(data.team(), KnowledgeService.forPlayer(old.player));
            h.assertTrue(targets.size() == 2 && targets.stream().allMatch(id -> TechnologyAccessResolver.project(data.team()).recipe(id).allowed())
                    && LegacyResearchBridge.isPrerequisiteCompleted(data.team(), "generator_T2"), "designs and downstream credit");
            for (var id : project.results())
                h.assertTrue(KnowledgeService.forPlayer(old.player).isActive(KnowledgeKey.result(id)), "restored " + id);
            h.succeed();
        } finally {
            FHResearch.researches.remove(legacyDefinition);
            if (saved != null) FHResearch.register(saved);
            FHResearch.clearCache();
            manager.replaceRecipes(original);
            KnowledgeDefinitions.install(previous);
            LegacyResearchBridge.refreshDefinitions();
        }
    }

    /** Forge's test server has no KubeJS. Stand in for the six named recipes during the migration check. */
    @GameTest(template = "empty", batch = "steam_rewards")
    public static void trialAndLegacyRewardsDoNotStack(GameTestHelper h) throws IOException {
        var previous = KnowledgeDefinitions.current();
        var manager = h.getLevel().getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        var saved = FHResearch.getResearch("steam_powerd");
        var source = findCompanionKnowledge().resolve("../../../../../config/fhresearches/steam_powerd.json").normalize();
        var legacyDefinition = Research.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
                com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(source))).getOrThrow(false, h::fail);
        legacyDefinition.setId("steam_powerd");
        FHResearch.register(legacyDefinition);
        try (var actor = new TrialKilnGameTests.PlayerFixture(h); var old = new TrialKilnGameTests.PlayerFixture(h)) {
            install();
            var recipes = new ArrayList<net.minecraft.world.item.crafting.Recipe<?>>(original);
            var project = KnowledgeDefinitions.current().projects().get(PROJECT);
            var targets = new ArrayList<ResourceLocation>();
            for (var result : project.results()) {
                var design = (ResearchResult.Design)KnowledgeDefinitions.current().results().get(result).result();
                var id = design.recipes().get(0);
                targets.add(id);
                if (manager.byKey(id).isEmpty())
                    recipes.add(new net.minecraft.world.item.crafting.ShapelessRecipe(id, "",
                            net.minecraft.world.item.crafting.CraftingBookCategory.MISC, new ItemStack(net.minecraft.world.item.Items.STICK),
                            net.minecraft.core.NonNullList.of(net.minecraft.world.item.crafting.Ingredient.EMPTY,
                                    net.minecraft.world.item.crafting.Ingredient.of(net.minecraft.world.item.Items.STONE))));
            }
            manager.replaceRecipes(recipes);
            LegacyResearchBridge.refreshDefinitions();
            var team = com.teammoeg.frostedresearch.api.ResearchDataAPI.getData(actor.player).team();
            var service = KnowledgeService.forPlayer(actor.player);
            h.assertTrue(LegacyResearchBridge.isReplaced("steam_powerd"), "mapping active");
            h.assertTrue(targets.stream().noneMatch(id -> TechnologyAccessResolver.project(team).recipe(id).allowed()), "locked");
            var run = theory(h, service, true);
            for (var id : targets)
                h.assertTrue(TechnologyAccessResolver.project(team).recipe(id).allowed() == id.getPath().contains("bronze"), "trial " + id);
            service.recordObservationTask(run, "turn_flywheel");
            service.finishResearch(run);
            h.assertTrue(targets.stream().allMatch(id -> TechnologyAccessResolver.project(team).recipe(id).allowed())
                    && LegacyResearchBridge.isPrerequisiteCompleted(team, "steam_powerd"), "six recipes and old prerequisite");
            h.assertTrue(!LegacyResearchBridge.handOverGifts(team, actor.player), "nothing is owed for the new study");
            var wheel = BuiltInRegistries.ITEM.get(SteamTrial.WHEEL);
            var engine = BuiltInRegistries.ITEM.get(SteamTrial.ENGINE);
            h.assertTrue(actor.player.getInventory().countItem(wheel) == 0 && actor.player.getInventory().countItem(engine) == 0,
                    "new research leaves the prototype without paying again");
            var data = com.teammoeg.frostedresearch.api.ResearchDataAPI.getData(old.player);
            var legacy = data.get().getData("steam_powerd");
            legacy.setFinished(true);
            legacy.setEffectGranted("57f02c832f354f6f", true);
            LegacyResearchBridge.reconcile(data.team(), KnowledgeService.forPlayer(old.player));
            h.assertTrue(LegacyResearchBridge.handOverGifts(data.team(), old.player)
                    && !LegacyResearchBridge.handOverGifts(data.team(), old.player), "the login gives what is owed, once");
            h.assertTrue(old.player.getInventory().countItem(wheel) == 1 && old.player.getInventory().countItem(engine) == 0,
                    "only the missing wheel, exactly once: " + legacy.getEffectData() + " inventory " + old.player.getInventory().items);
            h.succeed();
        } finally {
            FHResearch.researches.remove(legacyDefinition);
            if (saved != null) FHResearch.register(saved);
            FHResearch.clearCache();
            manager.replaceRecipes(original);
            KnowledgeDefinitions.install(previous);
            LegacyResearchBridge.refreshDefinitions();
        }
    }

    @GameTest(template = "empty", batch = "steam_hardware")
    public static void engineDrivesTrialWheel(GameTestHelper h) throws IOException {
        var previous = KnowledgeDefinitions.current();
        try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
            install();
            var service = KnowledgeService.forPlayer(actor.player);
            theory(h, service, true);
            var level = h.getLevel();
            var origin = h.absolutePos(new BlockPos(2,1,1));
            var project = KnowledgeDefinitions.current().projects().get(PROJECT);
            var layout = project.stage("trial").orElseThrow().tasks().get(0).requirement().apparatus().orElseThrow();
            for (var part : layout.placements()) {
                var at = origin.offset(part.offset());
                var stack = SteamTrial.crafted(level, service.teamId(), new ItemStack(BuiltInRegistries.ITEM.get(part.item())));
                level.setBlock(at, part.state(), Block.UPDATE_ALL);
                if (stack.hasTag()) net.minecraft.world.item.BlockItem.updateCustomBlockEntityTag(level, actor.player, at, stack);
            }
            var engine = (com.teammoeg.steampowered.content.engine.SteamEngineTileEntity)level.getBlockEntity(origin.offset(-1,1,1));
            var wheel = level.getBlockEntity(origin.offset(1,1,1));
            var tag = engine.getPersistentData();
            h.assertTrue(tag.contains("FrostedSteamTrial") && tag.equals(wheel.getPersistentData()), "pair receives proof on placement");
            engine.attachWheel();
            var boiler = (com.teammoeg.steampowered.content.boiler.BoilerTileEntity)level.getBlockEntity(origin.offset(-2,1,1));
            var burner = (com.teammoeg.steampowered.content.burner.BurnerBlockEntity)level.getBlockEntity(origin.offset(-2,0,1));
            boiler.getCapability(ForgeCapabilities.FLUID_HANDLER).resolve().orElseThrow().fill(new FluidStack(Fluids.WATER,1000), IFluidHandler.FluidAction.EXECUTE);
            burner.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElseThrow().insertItem(0, new ItemStack(net.minecraft.world.item.Items.COAL), false);
            for (int i=0; i<300 && !service.observationTargets(SteamTrial.ID).isEmpty(); i++) {
                burner.tick();
                boiler.tick();
                engine.tick();
                ((com.teammoeg.steampowered.oldcreatestuff.OldFlywheelBlockEntity)wheel).tick();
            }
            h.assertTrue(service.observationTargets(SteamTrial.ID).isEmpty(), "actual running pair must count, speed=" + engine.appliedSpeed
                    + ", states=" + engine.getBlockState() + " " + wheel.getBlockState() + " " + burner.getBlockState()
                    + " steam=" + boiler.output.getFluidAmount() + " wheel speed="
                    + ((com.teammoeg.steampowered.oldcreatestuff.OldFlywheelBlockEntity)wheel).getSpeed());
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }
}
