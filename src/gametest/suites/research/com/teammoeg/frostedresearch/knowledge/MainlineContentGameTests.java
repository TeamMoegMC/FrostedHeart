package com.teammoeg.frostedresearch.knowledge;

import blusunrize.immersiveengineering.api.IEProperties;
import blusunrize.immersiveengineering.common.register.IEBlocks;
import com.google.gson.JsonParser;
import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.blocks.IPen;
import com.teammoeg.frostedresearch.gui.drawdesk.game.GenerateInfo;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.game.DraftingGeometry.Curve;
import com.teammoeg.frostedresearch.knowledge.game.DraftingGeometry.P;
import com.teammoeg.frostedresearch.knowledge.game.DraftingSheet;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import com.teammoeg.frostedresearch.recipe.ResearchPaperRecipe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.SOURCE;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observation;
import static com.teammoeg.frostedresearch.knowledge.ElectronTubeContentGameTests.lab;
import static com.teammoeg.frostedresearch.knowledge.ElectronTubeContentGameTests.withContent;
import static com.teammoeg.frostedresearch.knowledge.ElectronTubeContentGameTests.withRecipes;

/**
 * Exercises the companion pack's studies from the crushing wheels to the engineering blocks, and the precision mechanism
 * beside them: how each one is found, what its desk task lends, how its trial is judged, and what the 0.6 studies they
 * replace carry over.
 */
@GameTestHolder("frostedresearch_mainline_content")
@PrefixGameTestTemplate(false)
public final class MainlineContentGameTests {
    /**
     * One study of the route.
     *
     * @param needs   designs that give its idea and open it
     * @param seen    the two observations that also link the idea at the desk, as "block" or "item" and an ID
     * @param game    the desk game, or null for a calculation
     * @param lends   whether the desk task lends the recipe before the trial
     * @param designs every design it ends with and the recipe behind it
     */
    private record Study(String name, List<String> needs, List<String> seen, String stage, String task, ResourceLocation game,
                         int level, boolean lends, Map<String, String> designs) {
        KnowledgeKey idea() { return KnowledgeKey.idea(id(name)); }
    }

    /** Namespaces of recipes that only the pack's KubeJS scripts write. */
    private static final Set<String> PACK = Set.of(TwrKnowledgeFixtures.NS, "twr");

    private static final List<Study> STUDIES = List.of(
            new Study("crushing_wheel", List.of("mechanical_crafter_design", "powered_millstone_design"),
                    List.of("block create:millstone", "item frostedheart:raw_magnesite"), "teeth", "fit_teeth", NestingGame.FILL, 0, false,
                    Map.of("crushing_wheel_design", "mechanical_crafting/crushing_wheel")),
            new Study("induction_generation", List.of("bronze_steam_engine_design", "mechanical_crafter_design"),
                    List.of("block steampowered:bronze_flywheel", "item immersiveengineering:wirecoil_copper"), "drawing", "draw_section",
                    id("drafting/alternator_section"), 0, true, Map.of("alternator_design", "mechanical_crafting/alternator")),
            new Study("steelmaking_crucible", List.of("blaze_burner_design", "alternator_design", "blast_furnace_construction"),
                    List.of("block frostedheart:high_refractory_bricks", "block immersiveengineering:blastfurnace_preheater"), "lining", "fit_lining",
                    NestingGame.FILL, 0, true, Map.of("burning_chamber_design", "research/burning_chamber")),
            new Study("circuit_board", List.of("deployer_design", "blaze_burner_design"),
                    List.of("block immersiveengineering:treated_wood_horizontal", "item immersiveengineering:wirecoil_copper"), "wiring", "route",
                    FoldlineGame.ID, 2, true, Map.of("circuit_base_design", "research/pcb_base")),
            new Study("electrolysis", List.of("burning_chamber_design", "circuit_base_design", "alternator_design"),
                    List.of("block steampowered:alternator", "item frostedheart:sodium_chloride_dust"), "estimate", "work_out", null, 5, true,
                    Map.of("electrolyzer_design", "mechanical_crafting/electrolyzer")),
            new Study("servo_control", List.of("electrolyzer_design", "circuit_base_design"),
                    List.of("block create:deployer", "item immersiveengineering:circuit_board"), "layout", "fit_motor", NestingGame.PACK, 0, true,
                    Map.of("small_motor_design", "research/motor")),
            new Study("industrial_structure", List.of("small_motor_design"),
                    List.of("item immersiveengineering:component_iron", "item kubejs:servo_core"), "drawing", "draw_frame",
                    id("drafting/machine_frame"), 0, false, Map.of("light_engineering_design", "research/light_engineering",
                    "redstone_engineering_design", "research/rs_engineering")),
            new Study("precision_mechanism", List.of("deployer_design"),
                    List.of("block create:deployer", "item create:brass_sheet"), "layout", "fit_parts", NestingGame.PACK, 0, false,
                    Map.of("precision_mechanism_design", "research/precision_mechanism",
                            "speed_controller_design", "mechanical_crafting/rotation_speed_controller")));

    /** What a team brings from the studies before the route. */
    private static final List<String> EARLIER = List.of("mechanical_crafter_design", "powered_millstone_design", "bronze_steam_engine_design",
            "blaze_burner_design", "blast_furnace_construction", "deployer_design");

    /**
     * A 0.6 study and what it turns into.
     *
     * @param study   the new study that takes its place
     * @param effects effect IDs and the designs of that study they become
     * @param moved   effect IDs whose designs now belong to another new study
     */
    private record Old(String name, String study, Map<String, String> effects, Map<String, String> moved) {
        Map<String, String> all() {
            var all = new HashMap<>(effects);
            all.putAll(moved);
            return all;
        }
    }

    private static final List<Old> REPLACED = List.of(
            new Old("crushing_wheel", "crushing_wheel", Map.of("e2a9deee8e04a59", "crushing_wheel_design"), Map.of()),
            new Old("electromagnetics", "induction_generation", Map.of("33b90660c1b843e6", "alternator_design"),
                    Map.of("deac752e9d6c4f95", "small_motor_design")),
            new Old("crucible", "steelmaking_crucible", Map.of("6e6cf95ee4324e31", "burning_chamber_design"), Map.of()),
            new Old("assembly_line", "circuit_board", Map.of("ebf7580a48194e65", "circuit_base_design"),
                    Map.of("5d98e60b4c0a4a10", "small_motor_design")),
            new Old("electrolyzer", "electrolysis", Map.of("3f1dfd24a4324bae", "electrolyzer_design"), Map.of()),
            new Old("multiblock_structure", "industrial_structure", Map.of("d16d016f4df84131", "light_engineering_design",
                    "ee10ccb46fc6449e", "redstone_engineering_design"), Map.of()),
            new Old("precision_mechanism", "precision_mechanism", Map.of("a342be80757547d6", "precision_mechanism_design",
                    "d0ec6c32ebb544e0", "speed_controller_design"), Map.of()));

    /** The replaced studies, and the earlier ones that open the route. */
    private static final List<String> LEGACY = List.of("crushing_wheel", "electromagnetics", "crucible", "assembly_line", "electrolyzer",
            "multiblock_structure", "precision_mechanism", "mechanical_crafter", "simple_machines", "steam_powerd", "heating_basin", "blast_furnace", "electron_tube");

    private static void withRoute(GameTestHelper h, Runnable check) throws IOException {
        withDesigns(h, LEGACY, check);
    }

    /** Install the pack's studies, and stand in for the KubeJS recipes their designs name. Permissions go by recipe ID alone. */
    static void withDesigns(GameTestHelper h, List<String> legacy, Runnable check) throws IOException {
        withContent(h, legacy, () -> {
            var manager = h.getLevel().getRecipeManager();
            var standIns = KnowledgeDefinitions.current().results().values().stream().map(ResultDefinition::result)
                    .filter(ResearchResult.Design.class::isInstance).flatMap(design -> ((ResearchResult.Design) design).recipes().stream())
                    .distinct().filter(recipe -> PACK.contains(recipe.getNamespace()) && manager.byKey(recipe).isEmpty())
                    .map(recipe -> new ShapelessRecipe(recipe, "", CraftingBookCategory.MISC, new ItemStack(Items.STICK),
                            NonNullList.withSize(1, Ingredient.of(Items.STICK)))).toList();
            withRecipes(h, standIns, check);
        });
    }

    private static void learn(KnowledgeService service, String design) {
        service.produce(KnowledgeElement.result(id(design)), SOURCE);
    }

    /** The route's designs a team holds. */
    private static Set<String> held(ServerPlayer player) {
        var service = KnowledgeService.forPlayer(player);
        var held = new HashSet<String>();
        STUDIES.forEach(study -> study.designs.keySet().stream().filter(design -> service.isActive(KnowledgeKey.result(id(design)))).forEach(held::add));
        return held;
    }

    /** The designs whose recipe that team can use now, learned or lent. */
    private static Set<String> recipes(ServerPlayer player) {
        var access = TechnologyAccessResolver.project(ResearchDataAPI.getData(player).team());
        var open = new HashSet<String>();
        STUDIES.forEach(study -> study.designs.forEach((design, recipe) -> {
            if (access.recipe(id(recipe)).allowed()) open.add(design);
        }));
        return open;
    }

    /** Whichever design comes last gives the idea and opens the study. Two observations linked at the desk give it earlier. */
    @GameTest(template = "empty", batch = "mainline_content")
    public static void ideasComeWithTheLastDesignOrFromTheDesk(GameTestHelper h) throws IOException {
        withRoute(h, () -> {
            for (var study : STUDIES) {
                for (var last : study.needs) {
                    var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                    study.needs.stream().filter(need -> !need.equals(last)).forEach(need -> learn(service, need));
                    h.assertTrue(!service.isActive(study.idea()), study.name + " waits for " + last);
                    learn(service, last);
                    h.assertTrue(service.isActive(study.idea()) && service.startResearch(id(study.name)).isPresent(), study.name + " opens with " + last);
                }
                var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                var notes = study.seen.stream().map(note -> note.split(" ")).map(note -> observation(
                        note[0].equals("block") ? Observation.Type.BLOCK : Observation.Type.ITEM, note[1], Map.of())).toList();
                notes.forEach(note -> service.produce(note, SOURCE));
                var keys = notes.stream().map(KnowledgeElement::key).toList();
                h.assertTrue(keys.stream().allMatch(key -> service.matchLink(id(study.name), List.of(key)).isEmpty()), study.name + " needs both notes");
                h.assertTrue(service.link(id(study.name), keys).succeeded() && service.isActive(study.idea())
                        && service.startResearch(id(study.name)).isEmpty(), study.name + " is found early, its designs still open it");
            }
        });
    }

    private static void deskTask(GameTestHelper h, KnowledgeService service, UUID run, Study study) {
        if (study.game == null) {
            h.assertTrue(service.calculationLevel(run, study.task).orElse(-1) == study.level
                    && !service.recordCalculation(run, study.task, study.level - 1).succeeded()
                    && service.recordCalculation(run, study.task, study.level).succeeded(), study.name + " takes one sum of its own level");
        } else {
            h.assertTrue(service.minigameLevel(run, study.task, study.game).orElse(-1) == study.level
                    && service.recordMinigameWin(run, study.task, study.game).succeeded(), study.name + " takes one desk game");
        }
    }

    /** Inspect one item. The pack registers its own items with KubeJS, which this server does not run. */
    private static void inspect(GameTestHelper h, KnowledgeService service, ServerPlayer player, UUID run, String name, boolean counts) {
        var item = BuiltInRegistries.ITEM.getOptional(new ResourceLocation(name));
        h.assertTrue(item.isPresent() || name.startsWith("kubejs:"), "registered " + name);
        var stack = item.map(ItemStack::new).orElse(ItemStack.EMPTY);
        var seen = item.isPresent() ? ItemRetrieval.observe(player, stack) : observation(Observation.Type.ITEM, name, Map.of());
        service.observeResearchTarget(player, seen.observation().orElseThrow(), null, stack);
        h.assertTrue(service.requirementsMet(run) == counts, name + " counts: " + counts);
    }

    static ItemStack stack(String name, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation(name)), count);
    }

    private static Item product(String name) {
        return stack(name, 1).getItem();
    }

    /** What each study tries out. A wrong product or an idle machine never counts. */
    private static void trial(GameTestHelper h, KnowledgeService service, ServerPlayer player, UUID run, Study study) {
        switch (study.name) {
            case "crushing_wheel" -> lab(h, service, run, "assemble", List.of(stack("frostedheart:cast_iron_ingot", 12),
                    new ItemStack(Items.OAK_PLANKS, 5), new ItemStack(Items.STONE, 4)), Set.of(), product("create:crushing_wheel"), 2);
            case "induction_generation" -> {
                var pos = new BlockPos(1, 1, 1);
                for (boolean lit : new boolean[]{false, true}) {
                    h.setBlock(pos, IEBlocks.MetalDevices.FURNACE_HEATER.defaultBlockState().setValue(IEProperties.ACTIVE, lit));
                    var at = h.absolutePos(pos);
                    service.observeResearchTarget(player, ObservationSampling.block(player, at), at, ItemStack.EMPTY);
                    h.assertTrue(service.requirementsMet(run) == lit, "only a lit heater proves the current, lit: " + lit);
                }
            }
            case "steelmaking_crucible" -> {
                inspect(h, service, player, run, "frostedheart:cast_iron_ingot", false);
                inspect(h, service, player, run, "immersiveengineering:ingot_steel", true);
            }
            case "circuit_board" -> {
                inspect(h, service, player, run, "kubejs:pcb_base", false);
                inspect(h, service, player, run, "immersiveengineering:circuit_board", true);
            }
            case "electrolysis" -> {
                inspect(h, service, player, run, "frostedheart:sodium_chloride_dust", false);
                inspect(h, service, player, run, "frostedheart:sodium_hydroxide_dust", true);
            }
            case "servo_control" -> {
                inspect(h, service, player, run, "kubejs:motor", false);
                inspect(h, service, player, run, "kubejs:servo_core", true);
            }
            case "industrial_structure" -> lab(h, service, run, "assemble", List.of(stack("immersiveengineering:plate_aluminum", 4),
                    stack("immersiveengineering:component_iron", 4), stack("immersiveengineering:ingot_steel", 1)), Set.of(),
                    product("immersiveengineering:light_engineering"), 2);
            case "precision_mechanism" -> lab(h, service, run, "assemble", List.of(stack("create:brass_sheet", 1),
                    stack("create:electron_tube", 1), stack("create:shaft", 1), stack("steampowered:bronze_cogwheel", 2)), Set.of(),
                    product("create:precision_mechanism"), 1);
            default -> h.fail("no trial for " + study.name);
        }
    }

    /**
     * One team works through all the studies while another only watches. Each desk task lends its trial recipe to the working
     * team, dropping the study takes it back, and finishing keeps it, opens the next study and credits the old one.
     */
    @GameTest(template = "empty", batch = "mainline_content")
    public static void studiesLeadFromOneToTheNext(GameTestHelper h) throws IOException {
        withRoute(h, () -> {
            try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                var team = ResearchDataAPI.getData(actor.player).team();
                EARLIER.forEach(design -> learn(service, design));
                Set<String> earned = new HashSet<>();
                for (var study : STUDIES) {
                    var lent = new HashSet<>(earned);
                    if (study.lends) lent.addAll(study.designs.keySet());
                    var old = REPLACED.stream().filter(entry -> entry.study.equals(study.name)).findFirst();

                    var dropped = service.startResearch(id(study.name)).orElseThrow();
                    h.assertTrue(recipes(actor.player).equals(earned), study.name + " is locked before the desk task");
                    deskTask(h, service, dropped, study);
                    h.assertTrue(recipes(actor.player).equals(lent) && recipes(other.player).isEmpty(), study.name + " lends its recipe to this team");
                    h.assertTrue(service.abandonResearch(dropped).succeeded() && recipes(actor.player).equals(earned), study.name + " takes it back");

                    var run = service.startResearch(id(study.name)).orElseThrow();
                    deskTask(h, service, run, study);
                    h.assertTrue(service.advanceStage(run, study.stage).succeeded() && !service.requirementsMet(run), study.name + " goes on to its trial");
                    trial(h, service, actor.player, run, study);
                    h.assertTrue(recipes(actor.player).equals(lent) && held(actor.player).equals(earned)
                            && old.stream().noneMatch(entry -> LegacyResearchBridge.isPrerequisiteCompleted(team, entry.name)), study.name + " ends at the desk");
                    service.finishResearch(run);
                    earned.addAll(study.designs.keySet());
                    h.assertTrue(held(actor.player).equals(earned) && recipes(actor.player).equals(earned) && recipes(other.player).isEmpty(),
                            study.name + " keeps its designs");
                    h.assertTrue(old.stream().allMatch(entry -> LegacyResearchBridge.isPrerequisiteCompleted(team, entry.name)),
                            study.name + " counts towards the old studies after it");
                }
            }
        });
    }

    /**
     * Each 0.6 effect becomes its own design, and material already paid gives the idea. A finished study counts for the old
     * studies after it. So does a split one whose main effect was granted, because its new study cannot be opened again.
     */
    @GameTest(template = "empty", batch = "mainline_content")
    public static void oldProgressCarriesOver(GameTestHelper h) throws IOException {
        withRoute(h, () -> {
            for (var old : REPLACED) {
                h.assertTrue(id(old.study).equals(LegacyResearchBridge.replacements().get(old.name)), old.name + " is replaced by " + old.study);
                for (var nonce : old.all().keySet())
                    h.assertTrue(FHResearch.getResearch(old.name).getEffects().stream().anyMatch(e -> nonce.equals(e.getNonce())), "effect exists " + nonce);
                var progress = new ArrayList<>(old.all().keySet());
                progress.add("paid");
                progress.add("finished");
                for (var step : progress) {
                    try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                        var data = ResearchDataAPI.getData(actor.player);
                        var service = KnowledgeService.forPlayer(actor.player);
                        var raw = data.get().getData(old.name);
                        raw.setActive();
                        boolean finished = step.equals("finished");
                        if (finished) raw.setFinished(true);
                        if (old.all().containsKey(step)) raw.setEffectGranted(step, true);
                        LegacyResearchBridge.reconcile(data.team(), service);
                        var expected = finished ? Set.copyOf(old.all().values()) : step.equals("paid") ? Set.<String>of() : Set.of(old.all().get(step));
                        boolean credited = finished || !old.moved.isEmpty() && old.effects.containsKey(step);
                        h.assertTrue(held(actor.player).equals(expected) && recipes(actor.player).equals(expected),
                                old.name + " " + step + " keeps " + expected + ", got " + held(actor.player) + " " + recipes(actor.player));
                        h.assertTrue(finished || service.isActive(KnowledgeKey.idea(id(old.study))), old.name + " " + step + " gives the idea");
                        h.assertTrue(LegacyResearchBridge.isPrerequisiteCompleted(data.team(), old.name) == credited
                                && service.legacyCompleted(id(old.study)) == finished && service.state().research().isEmpty(),
                                old.name + " " + step + " counts for later old studies: " + credited);
                    }
                }
            }
        });
    }

    /**
     * A save that finished the old studies behind a step of the route is offered that step as soon as it loads. The old assembly
     * line also taught the servo core, so such a save owns the motor design and skips servo control.
     */
    @GameTest(template = "empty", batch = "mainline_content")
    public static void oldSavesGoStraightOn(GameTestHelper h) throws IOException {
        withRoute(h, () -> {
            for (var study : STUDIES) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                    var data = ResearchDataAPI.getData(actor.player);
                    var service = KnowledgeService.forPlayer(actor.player);
                    for (var need : study.needs) {
                        var source = KnowledgeDefinitions.current().projects().values().stream().flatMap(project -> project.legacyReplacements().stream())
                                .filter(mapping -> mapping.effects().containsValue(id(need))).findFirst().orElseThrow();
                        data.get().getData(source.research()).setFinished(true);
                    }
                    LegacyResearchBridge.reconcile(data.team(), service);
                    var expected = study.name.equals("servo_control") ? KnowledgeService.Status.ALREADY_OWNED : KnowledgeService.Status.LEARNABLE;
                    h.assertTrue(service.isActive(study.idea()) && service.researchStartStatus(id(study.name)) == expected,
                            study.name + " after " + study.needs + ": " + service.researchStartStatus(id(study.name)));
                }
            }
        });
    }

    /** Every calculation in the pack can be written with the best pen on the best paper there is. */
    @GameTest(template = "empty", batch = "mainline_content")
    public static void calculationsStayWithinPenAndPaper(GameTestHelper h) throws IOException {
        withRoute(h, () -> {
            int pen = ForgeRegistries.ITEMS.getValues().stream().filter(IPen.class::isInstance)
                    .mapToInt(item -> ((IPen) item).getLevel(new ItemStack(item), null)).max().orElse(-1);
            int paper = CUtils.filterRecipes(h.getLevel().getRecipeManager(), ResearchPaperRecipe.TYPE).stream()
                    .mapToInt(recipe -> recipe.maxlevel).max().orElse(-1);
            KnowledgeDefinitions.current().projects().forEach((project, definition) -> {
                if (!project.getNamespace().equals(TwrKnowledgeFixtures.NS)) return;
                for (var task : definition.allRequirements())
                    h.assertTrue(task.type() != ProjectRequirement.Type.CALCULATION || GenerateInfo.toolLevel(task.level()) <= Math.min(pen, paper),
                            project + "/" + task.id() + " asks for level " + task.level() + ", best pen " + pen + ", best paper " + paper);
            });
        });
    }

    /** The link in the message of a new creative world unlocks all research: the journal keeps nothing back. */
    @GameTest(template = "empty", batch = "mainline_content")
    public static void unlockAllOpensTheWholeJournal(GameTestHelper h) throws IOException {
        withRoute(h, () -> {
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                h.getLevel().getServer().getCommands().performPrefixedCommand(actor.player.createCommandSourceStack().withPermission(2),
                        "frostedheart research complete all");
                var service = KnowledgeService.forPlayer(actor.player);
                var definitions = KnowledgeDefinitions.current();
                definitions.ideas().keySet().forEach(idea -> h.assertTrue(service.isActive(KnowledgeKey.idea(idea)), "idea " + idea + " is missing"));
                definitions.results().keySet().forEach(result -> h.assertTrue(service.isActive(KnowledgeKey.result(result)), "result " + result + " is missing"));
            }
        });
    }

    private static DraftingSheet sheet(String name) throws IOException {
        var file = KnowledgeGuidanceGameTests.findCompanionKnowledge().resolve("../../drafting/" + name + ".json").normalize();
        return DraftingSheet.read(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
    }

    /** The drawing passes when it is complete, and every single line of it is needed. */
    static void complete(GameTestHelper h, String name, List<Curve> ink) throws IOException {
        var sheet = sheet(name);
        h.assertTrue(sheet.gaps(ink).isEmpty(), name + " accepts the full construction, missing " + sheet.gaps(ink));
        for (var line : ink)
            h.assertTrue(!sheet.gaps(ink.stream().filter(other -> other != line).toList()).isEmpty(), name + " needs " + line);
    }

    /** Draw both pack sheets from their written dimensions alone. */
    @GameTest(template = "empty", batch = "mainline_content")
    public static void sheetsFollowTheirDimensions(GameTestHelper h) throws IOException {
        P centre = new P(0, 0);
        // R40 housing, R20 rotor, R6 shaft, and two poles that begin at R22 and span 60 degrees.
        var section = new ArrayList<Curve>();
        for (double radius : new double[]{40, 20, 6, 22}) section.add(Curve.arc(centre, radius, 0, 360));
        double side = 22 * Math.sin(Math.toRadians(30));
        for (double x : new double[]{side, -side}) section.add(Curve.line(new P(x, -40), new P(x, 40)));
        complete(h, "alternator_section", section);

        // 72 and 56 square frames, R8 shaft hole, braces from it to the inner corners, and four R3 holes midway between the frames.
        var frame = new ArrayList<Curve>();
        for (double half : new double[]{36, 28}) for (int turn = 0; turn < 4; turn++) {
            var corners = List.of(new P(-half, -half), new P(half, -half), new P(half, half), new P(-half, half));
            frame.add(Curve.line(corners.get(turn), corners.get((turn + 1) % 4)));
        }
        frame.add(Curve.arc(centre, 8, 0, 360));
        frame.add(Curve.line(new P(-28, -28), new P(28, 28)));
        frame.add(Curve.line(new P(-28, 28), new P(28, -28)));
        for (int x : new int[]{-32, 32}) for (int y : new int[]{-32, 32}) frame.add(Curve.arc(new P(x, y), 3, 0, 360));
        complete(h, "machine_frame", frame);
        h.succeed();
    }
}
