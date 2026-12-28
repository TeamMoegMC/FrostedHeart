package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlockEntity;
import com.simibubi.create.content.kinetics.crafter.MechanicalCraftingRecipe;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.teammoeg.frostedresearch.FHRegistry;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.CircuitQuestion;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.link.LinkMatcher;
import com.teammoeg.frostedresearch.knowledge.link.TagLookup;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import com.teammoeg.frostedresearch.research.Research;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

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
    private static final ResourceLocation CRAFTER = id("mechanical_crafter");
    private static final ResourceLocation GEAR = id("bronze_cogwheel_design");
    private static final String OLD_HEATING = "heating_basin";
    private static final ResourceLocation HEATING = id("heated_mixing");
    private static final ResourceLocation MIXER = id("mechanical_mixer_design");
    private static final List<String> CHILDREN = List.of("mechanical_crafter", "precision_mechanism");

    private record Design(String nonce, ResourceLocation result, ResourceLocation recipe) {}
    private static final Design ELECTRON = new Design("b57d5551a07844b1", id("electron_tube_design"),
            new ResourceLocation("create:crafting/materials/electron_tube"));
    private static final Design DEPLOYER = new Design("7f09f15f3749468c", id("deployer_design"),
            new ResourceLocation("create:crafting/kinetics/deployer"));
    private static final Design ARM = new Design("41c6c03849954567", id("mechanical_arm_design"),
            new ResourceLocation("create:crafting/kinetics/mechanical_arm"));
    private static final Design CRAFTING = new Design("b9e9e9c71b7d416e", id("mechanical_crafter_design"),
            new ResourceLocation("create:crafting/kinetics/mechanical_crafter"));
    private static final Design BURNER = new Design("687b592d2b5c41df", id("blaze_burner_design"),
            id("mechanical_crafting/blaze_burner"));
    private static final Set<Design> DESIGNS = Set.of(ELECTRON, DEPLOYER, ARM);
    private static final Pattern CONTENT_ID = Pattern.compile("\"([a-z0-9_]+):[^\"]+\"");

    private static void withContent(GameTestHelper h, Runnable check) throws IOException {
        withContent(h, List.of(OLD, CHILDREN.get(0), CHILDREN.get(1), OLD_HEATING), () -> {
            h.assertTrue(TUBE.equals(LegacyResearchBridge.replacements().get(OLD)), "electron tube is the primary successor");
            for (var design : DESIGNS) {
                h.assertTrue(FHResearch.getResearch(OLD).getEffects().stream().anyMatch(e -> design.nonce.equals(e.getNonce())),
                        "original effect exists " + design.nonce);
                h.assertTrue(h.getLevel().getRecipeManager().byKey(design.recipe).isPresent(), "real Create recipe " + design.recipe);
            }
            check.run();
        });
    }

    /**
     * Install the live pack JSON and its research tags for one synchronous test, together with the named 0.6 studies it
     * replaces. Keep the original registry and its numeric IDs intact.
     */
    static void withContent(GameTestHelper h, List<String> legacy, Runnable check) throws IOException {
        var previous = KnowledgeDefinitions.current();
        var registry = FHResearch.researches;
        var knowledge = KnowledgeGuidanceGameTests.findCompanionKnowledge();
        try (var tags = new PackTags(knowledge.resolve("../..").normalize())) {
            var copy = new FHRegistry<Research>();
            copy.deserialize(registry.serialize());
            registry.forEach(copy::register);
            var directory = knowledge.resolve("../../../../../config/fhresearches").normalize();
            for (var name : legacy) {
                // Old saves are read by progress and effect ID alone, so content of mods missing from this server may be anything.
                var json = JsonParser.parseString(CONTENT_ID.matcher(Files.readString(directory.resolve(name + ".json")))
                        .replaceAll(id -> ModList.get().isLoaded(id.group(1)) ? id.group() : id.group().contains(":multiblocks/")
                                ? "\"immersiveengineering:multiblocks/coke_oven\"" : "\"minecraft:stick\""));
                var definition = Research.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow(false, h::fail);
                definition.setId(name);
                copy.register(definition);
            }
            FHResearch.researches = copy;
            FHResearch.clearCache();
            SteamPowerGameTests.install();
            LegacyResearchBridge.refreshDefinitions();
            TechnologyAccessResolver.invalidateAll();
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
        lab(h, service, run, task, inputs, retained, product, 1);
    }

    static void lab(GameTestHelper h, KnowledgeService service, UUID run, String task, List<ItemStack> inputs,
                    Set<Item> retained, Item product, int count) {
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
            h.assertTrue(use.supply() == use.stack().getCount() && use.consumes() != retained.contains(use.stack().getItem()),
                    "consume or return the correct material " + use.stack());
        var outputs = plan.held().stream().map(ExperimentBenches.Use::output).filter(s -> !s.isEmpty()).toList();
        h.assertTrue(product == Items.AIR ? outputs.isEmpty() :
                outputs.size() == 1 && outputs.get(0).is(product) && outputs.get(0).getCount() == count,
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

    /** The workbench can suggest automation before electronics, but cannot start the study on its own. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void crafterDiscoveryAndOpening(GameTestHelper h) throws IOException {
        withContent(h, () -> {
            var table = observation(Observation.Type.BLOCK, "minecraft:crafting_table", Map.of());
            var trigger = KnowledgeDefinitions.current().ideas().get(CRAFTER).acquisition().triggers().iterator().next();
            var interaction = trigger.interaction().orElseThrow();
            var signals = List.of(new IdeaAcquisitionService.Signal(IdeaAcquisitionService.BLOCK_INTERACTED,
                    Optional.of(table), Set.of(interaction)));
            var idea = KnowledgeKey.idea(CRAFTER);
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                var pos = actor.player.blockPosition();
                h.assertTrue(interaction.matches(actor.player, pos, Blocks.CRAFTING_TABLE.defaultBlockState(), ItemStack.EMPTY)
                        && !interaction.matches(actor.player, pos, Blocks.CHEST.defaultBlockState(), ItemStack.EMPTY), "only a workbench");
                IdeaAcquisitionService.fire(service, signals, () -> 0);
                h.assertTrue(!service.isActive(idea), "no discovery before gears");
                service.produce(KnowledgeElement.result(GEAR), SOURCE);
                IdeaAcquisitionService.fire(service, signals, () -> 0.00051);
                h.assertTrue(!service.isActive(idea), "base chance is 0.05 percent");
                IdeaAcquisitionService.fire(service, signals, () -> 0.00049);
                h.assertTrue(service.isActive(idea) && service.startResearch(CRAFTER).isEmpty(), "early idea waits for tubes");
                service.produce(KnowledgeElement.result(ELECTRON.result), SOURCE);
                h.assertTrue(service.startResearch(CRAFTER).isPresent(), "no need to observe the workbench after discovery");
            }
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                service.produce(KnowledgeElement.result(GEAR), SOURCE);
                service.produce(KnowledgeElement.result(ELECTRON.result), SOURCE);
                IdeaAcquisitionService.fire(service, signals, () -> 0.02051);
                h.assertTrue(!service.isActive(idea), "tube design alone does not give this idea");
                IdeaAcquisitionService.fire(service, signals, () -> 0.02049);
                h.assertTrue(service.isActive(idea), "two percentage points added");
            }
        });
    }

    /** Mesh a powered cogwheel with the lower crafter and collect the actual output above the pair. */
    private static void craftShafts(GameTestHelper h, UUID team, String metal, int count) {
        var bottom = new BlockPos(2, 1, 2);
        var rod = BuiltInRegistries.ITEM.get(new ResourceLocation("frostedheart", metal + "_rod"));
        var machines = new ArrayList<MechanicalCrafterBlockEntity>();
        for (var pos : List.of(bottom, bottom.above())) {
            h.setBlock(pos, AllBlocks.MECHANICAL_CRAFTER.getDefaultState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
            var machine = (MechanicalCrafterBlockEntity) h.getBlockEntity(pos);
            IOwnerTile.trySetOwner(machine, team);
            machines.add(machine);
        }
        var cog = bottom.west();
        h.setBlock(cog, AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
        h.setBlock(cog.south(), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.NORTH));
        var motor = (CreativeMotorBlockEntity) h.getBlockEntity(cog.south());
        var drive = (KineticBlockEntity) h.getBlockEntity(cog);
        motor.tick();
        drive.tick();
        machines.forEach(MechanicalCrafterBlockEntity::tick);
        h.assertTrue(machines.stream().allMatch(m -> m.getSpeed() != 0), "both crafters powered by the motor via cogwheel: "
                + motor.getSpeed() + " / " + drive.getSpeed() + " / " + machines.stream().map(KineticBlockEntity::getSpeed).toList());
        for (var machine : machines)
            h.assertTrue(machine.getInventory().insertItem(0, new ItemStack(rod), false).isEmpty(), "insert one rod");
        for (int tick = 0; tick < 400; tick++) machines.forEach(MechanicalCrafterBlockEntity::tick);
        var products = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(bottom.above())).inflate(2),
                drop -> drop.getItem().is(AllBlocks.SHAFT.asItem()) && drop.getItem().getCount() == count);
        h.assertTrue(products.size() == 1, "expected " + count + " shafts from " + metal + ", found " + products.size()
                + " at " + machines.get(1).saveWithoutMetadata() + " nearby "
                + h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(bottom)).inflate(3))
                .stream().map(ItemEntity::getItem).toList());
        products.get(0).discard();
        h.setBlock(cog.south(), Blocks.AIR);
        h.setBlock(cog, Blocks.AIR);
        h.setBlock(bottom.above(), Blocks.AIR);
        h.setBlock(bottom, Blocks.AIR);
    }

    /** Link, route, assemble and prove a shaft recipe in the owning team's machine before drafting. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void crafterTrialAndPermanentDesign(GameTestHelper h) throws IOException {
        withContent(h, () -> {
            var manager = h.getLevel().getRecipeManager();
            var original = List.copyOf(manager.getRecipes());
            try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                // The dedicated GameTest server does not load the pack's two KubeJS shaped recipes.
                var recipes = new ArrayList<Recipe<?>>(original);
                for (var metal : List.of("iron", "cast_iron")) {
                    var rod = Ingredient.of(BuiltInRegistries.ITEM.get(new ResourceLocation("frostedheart", metal + "_rod")));
                    recipes.add(new ShapedRecipe(id("research/shaft_from_" + metal + "_rods"), "", CraftingBookCategory.MISC,
                            1, 2, NonNullList.of(Ingredient.EMPTY, rod, rod), AllBlocks.SHAFT.asStack(metal.equals("iron") ? 8 : 12), true));
                }
                manager.replaceRecipes(recipes);
                var team = ResearchDataAPI.getData(actor.player).team();
                var service = KnowledgeService.forPlayer(actor.player);
                var table = observation(Observation.Type.BLOCK, "minecraft:crafting_table", Map.of());
                service.produce(table, SOURCE);
                service.produce(KnowledgeElement.result(GEAR), SOURCE);
                service.produce(KnowledgeElement.result(ELECTRON.result), SOURCE);
                service.produce(KnowledgeElement.result(id("shaft_design")), SOURCE);
                var inputs = List.of(table.key(), KnowledgeKey.result(GEAR), KnowledgeKey.result(ELECTRON.result));
                for (var input : inputs)
                    h.assertTrue(service.matchLink(CRAFTER, inputs.stream().filter(k -> !k.equals(input)).toList()).isEmpty(),
                            "missing link input " + input);
                h.assertTrue(service.link(CRAFTER, inputs).succeeded(), "workbench plus both designs");
                var run = service.startResearch(CRAFTER).orElseThrow();
                h.assertTrue(service.experimentRequirement(run, "assemble").isEmpty()
                        && service.minigameLevel(run, "route", FoldlineGame.ID).orElseThrow() == 1
                        && service.recordMinigameWin(run, "route", FoldlineGame.ID).succeeded()
                        && service.advanceStage(run, "layout").succeeded(), "one level 1 mirror puzzle opens assembly");
                h.assertTrue(!TechnologyAccessResolver.project(team).recipe(CRAFTING.recipe).allowed(), "recipe locked before assembly");
                lab(h, service, run, "assemble", List.of(AllItems.ELECTRON_TUBE.asStack(), AllBlocks.BRASS_CASING.asStack(),
                        new ItemStack(Items.CRAFTING_TABLE)), Set.of(), AllBlocks.MECHANICAL_CRAFTER.asItem(), 3);
                h.assertTrue(service.advanceStage(run, "assembly").succeeded()
                        && TechnologyAccessResolver.project(team).recipe(CRAFTING.recipe).allowed()
                        && !service.isActive(KnowledgeKey.result(CRAFTING.result)), "trial replacements only");
                KnowledgeBehaviorBridge.obtained(actor.player, List.of(AllBlocks.SHAFT.asStack(8)));
                var second = KnowledgeService.forPlayer(other.player);
                second.produce(KnowledgeElement.result(id("shaft_design")), SOURCE);
                craftShafts(h, second.teamId(), "cast_iron", 12);
                h.assertTrue(!service.requirementsMet(run)
                        && service.finishResearch(run).get(0).status() == KnowledgeService.Status.REQUIREMENTS_UNMET,
                        "inventory and another team's output do not count");
                craftShafts(h, team.getId(), "iron", 8);
                h.assertTrue(service.requirementsMet(run) && !LegacyResearchBridge.isPrerequisiteCompleted(team, "mechanical_crafter"),
                        "shaft output counts before the final draft");
                service.finishResearch(run);
                h.assertTrue(service.isActive(KnowledgeKey.result(CRAFTING.result))
                        && TechnologyAccessResolver.project(team).recipe(CRAFTING.recipe).allowed()
                        && LegacyResearchBridge.isPrerequisiteCompleted(team, "mechanical_crafter"), "permanent recipe and legacy parent");
            } finally {
                manager.replaceRecipes(original);
            }
        });
    }

    /** A paid 0.6 study gives the idea. Finished teams keep the recipe without receiving three more machines. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void legacyCrafterProgress(GameTestHelper h) throws IOException {
        withContent(h, () -> {
            var old = "mechanical_crafter";
            h.assertTrue(CRAFTER.equals(LegacyResearchBridge.replacements().get(old))
                    && FHResearch.getResearch(old).getEffects().stream().anyMatch(e -> CRAFTING.nonce.equals(e.getNonce())),
                    "original crafter effect mapped");
            for (boolean finished : List.of(false, true)) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                    var data = ResearchDataAPI.getData(actor.player);
                    var service = KnowledgeService.forPlayer(actor.player);
                    var raw = data.get().getData(old);
                    raw.setActive();
                    if (finished) raw.setFinished(true);
                    LegacyResearchBridge.reconcile(data.team(), service);
                    h.assertTrue(service.isActive(KnowledgeKey.idea(CRAFTER)) == !finished
                            && service.isActive(KnowledgeKey.result(CRAFTING.result)) == finished
                            && TechnologyAccessResolver.project(data.team()).recipe(CRAFTING.recipe).allowed() == finished
                            && service.legacyCompleted(CRAFTER) == finished && service.state().research().isEmpty(),
                            "only completed studies retain the recipe");
                }
            }
        });
    }

    /** Stand in for the pack's 14-slot Blaze Burner grid. */
    private static void withBurner(GameTestHelper h, Runnable check) {
        var cells = NonNullList.<Ingredient>create();
        for (char cell : "BC CBBCDCBBAAAB".toCharArray())
            cells.add(switch (cell) {
                case 'A' -> Ingredient.of(BuiltInRegistries.ITEM.get(new ResourceLocation("frostedheart:cast_iron_sheet")));
                case 'B' -> Ingredient.of(BuiltInRegistries.ITEM.get(new ResourceLocation("frostedheart:cast_iron_rod")));
                case 'C' -> Ingredient.of(BuiltInRegistries.ITEM.get(new ResourceLocation("immersiveengineering:plate_constantan")));
                case 'D' -> Ingredient.of(Items.LAVA_BUCKET);
                default -> Ingredient.EMPTY;
            });
        withRecipes(h, List.of(new MechanicalCraftingRecipe(BURNER.recipe, "", 5, 3, cells, AllBlocks.BLAZE_BURNER.asStack(), false)), check);
    }

    /** The dedicated GameTest server has no KubeJS. Add stand-ins for the recipes its scripts register during one check. */
    static void withRecipes(GameTestHelper h, List<? extends Recipe<?>> standIns, Runnable check) {
        var manager = h.getLevel().getRecipeManager();
        var original = List.copyOf(manager.getRecipes());
        try {
            var recipes = new ArrayList<Recipe<?>>(original);
            recipes.addAll(standIns);
            manager.replaceRecipes(recipes);
            LegacyResearchBridge.refreshDefinitions();
            check.run();
        } finally {
            manager.replaceRecipes(original);
        }
    }

    private static boolean burnerAllowed(ServerPlayer player) {
        return TechnologyAccessResolver.project(ResearchDataAPI.getData(player).team()).recipe(BURNER.recipe).allowed();
    }

    /** Two routes to the idea. One packing puzzle lends the burner recipe until the team inspects a brick and drafts it. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void burnerTrialAndPermanentDesign(GameTestHelper h) throws IOException {
        withContent(h, () -> withBurner(h, () -> {
            try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                var basin = observation(Observation.Type.BLOCK, "create:basin", Map.of());
                var magma = ItemRetrieval.observe(actor.player, new ItemStack(Items.MAGMA_BLOCK));
                service.produce(basin, SOURCE);
                service.produce(magma, SOURCE);
                h.assertTrue(service.link(HEATING, List.of(basin.key(), magma.key())).succeeded()
                        && service.isActive(KnowledgeKey.idea(HEATING)), "a placed basin and a magma block in hand give the idea early");

                service = KnowledgeService.forPlayer(other.player);
                service.produce(KnowledgeElement.result(CRAFTING.result), SOURCE);
                h.assertTrue(service.isActive(KnowledgeKey.idea(HEATING)) && service.startResearch(HEATING).isEmpty(),
                        "the crafter design gives the idea, the study also needs the mixer design");
                service.produce(KnowledgeElement.result(MIXER), SOURCE);
                var dropped = service.startResearch(HEATING).orElseThrow();
                h.assertTrue(!burnerAllowed(other.player), "recipe locked before the puzzle");
                h.assertTrue(service.recordMinigameWin(dropped, "fit_parts", NestingGame.PACK).succeeded()
                        && burnerAllowed(other.player) && !burnerAllowed(actor.player), "the puzzle lends the recipe to this team");
                h.assertTrue(service.abandonResearch(dropped).succeeded() && !burnerAllowed(other.player), "abandoning returns it");

                var run = service.startResearch(HEATING).orElseThrow();
                h.assertTrue(service.recordMinigameWin(run, "fit_parts", NestingGame.PACK).succeeded()
                        && service.advanceStage(run, "layout").succeeded() && burnerAllowed(other.player), "the trial keeps the recipe");
                for (var name : List.of("refractory_brick", "high_refractory_brick")) {
                    var brick = new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("frostedheart", name)));
                    h.assertTrue(!brick.isEmpty(), "registered " + name);
                    service.observeResearchTarget(other.player, ItemRetrieval.observe(other.player, brick).observation().orElseThrow(),
                            null, brick);
                    h.assertTrue(service.requirementsMet(run) == name.startsWith("high"), "only the high refractory brick counts, saw " + name);
                }
                service.finishResearch(run);
                h.assertTrue(service.isActive(KnowledgeKey.result(BURNER.result)) && burnerAllowed(other.player)
                        && LegacyResearchBridge.isPrerequisiteCompleted(ResearchDataAPI.getData(other.player).team(), OLD_HEATING),
                        "permanent recipe and credit towards the old crucible study");
            }
        }));
    }

    /** Paying for the old heating study gives the idea. Its granted recipe and its completion carry over separately. */
    @GameTest(template = "empty", batch = "tube_content")
    public static void legacyHeatingProgress(GameTestHelper h) throws IOException {
        withContent(h, () -> withBurner(h, () -> {
            h.assertTrue(HEATING.equals(LegacyResearchBridge.replacements().get(OLD_HEATING))
                    && FHResearch.getResearch(OLD_HEATING).getEffects().stream().anyMatch(e -> BURNER.nonce.equals(e.getNonce())),
                    "original burner effect mapped");
            for (var progress : List.of("paid", "granted", "finished")) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                    var data = ResearchDataAPI.getData(actor.player);
                    var service = KnowledgeService.forPlayer(actor.player);
                    var raw = data.get().getData(OLD_HEATING);
                    raw.setActive();
                    boolean finished = progress.equals("finished");
                    if (finished) raw.setFinished(true);
                    if (progress.equals("granted")) raw.setEffectGranted(BURNER.nonce, true);
                    LegacyResearchBridge.reconcile(data.team(), service);
                    h.assertTrue(service.isActive(KnowledgeKey.idea(HEATING)) == !finished
                            && service.isActive(KnowledgeKey.result(BURNER.result)) == !progress.equals("paid")
                            && burnerAllowed(actor.player) == !progress.equals("paid")
                            && service.legacyCompleted(HEATING) == finished
                            && LegacyResearchBridge.isPrerequisiteCompleted(data.team(), OLD_HEATING) == finished
                            && service.state().research().isEmpty(), "carry over a study that was " + progress);
                }
            }
        }));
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
