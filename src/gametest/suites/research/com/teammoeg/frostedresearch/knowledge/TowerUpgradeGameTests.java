package com.teammoeg.frostedresearch.knowledge;

import blusunrize.immersiveengineering.api.multiblocks.TemplateMultiblock;
import com.mojang.serialization.JsonOps;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.multiblock.CMultiblockHelper;
import com.teammoeg.frostedheart.bootstrap.common.FHMultiblocks;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.climate.block.generator.GeneratorData;
import com.teammoeg.frostedheart.content.climate.block.generator.t1.T1GeneratorState;
import com.teammoeg.frostedheart.content.research.KnowledgeModifiers;
import com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures;
import com.teammoeg.frostedheart.content.town.observation.TownOperationalStatusProvider;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.data.ResearchVariant;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.SOURCE;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observation;
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.withDesigns;

/**
 * Exercises the companion pack's studies around the energy tower: the three upgrades that raise its numbers for the whole
 * team, what those numbers do to a real tower and its town, what a 0.6 team keeps, and the Steam Core.
 */
@GameTestHolder("frostedresearch_tower_upgrades")
@PrefixGameTestTemplate(false)
public final class TowerUpgradeGameTests {
    private static final String INSTALL = "install", FIT = "fit_to_tower";
    private static final String STEAM_CORE = "steam_core", STEAM_CORE_DESIGN = "steam_core_design";
    private static final String STEAM_CORE_RECIPE = "the_winter_rescue:research/steam_core";

    /**
     * One upgrade: a drawing at the desk, then workers fit it to the tower that stands beside the experiment table.
     *
     * @param needs     results that open it, whichever comes last gives its idea
     * @param tower     what must stand in the site, a block or a "#" tag
     * @param materials what the workers use up, items or "#" tags with their counts
     * @param key       the tower number it raises by {@code amount}
     * @param old       the 0.6 study it replaces, {@code effect} its effect and {@code variant} the number that one raised
     */
    private record Upgrade(String name, List<String> needs, String desk, String task, ResourceLocation game, int level,
                           String tower, int ticks, int workers, int education, Map<String, Integer> materials,
                           ResourceLocation key, double amount, String old, String effect, ResearchVariant variant) {
    }

    private static final List<Upgrade> UPGRADES = List.of(
            new Upgrade("generator_air_supply", List.of("generator_t1_construction", "bronze_steam_engine_design", "encased_fan_design"),
                    "draft", "find_the_way", FoldlineGame.ID, 2, "#the_winter_rescue:heat_towers", 10000, 1, 1,
                    Map.of("steampowered:cast_iron_burner", 2, "create:encased_fan", 4, "#forge:plates/cast_iron", 8),
                    KnowledgeModifiers.GENERATOR_EFFICIENCY, .1, "generator_efficiency_1", "a6e3c0fcab7f4839", ResearchVariant.GENERATOR_EFFICIENCY),
            new Upgrade("generator_insulation", List.of("generator_t2_construction", "generator_air_supply", "car_kiln_construction"),
                    "pattern", "cut_the_coat", NestingGame.FILL, 0, "frostedheart:generator_t2", 20000, 2, 2,
                    Map.of("immersiveindustry:refractory_kiln_brick", 48, "immersiveindustry:car_kiln_brick", 8, "#forge:plates/steel", 32),
                    KnowledgeModifiers.GENERATOR_EFFICIENCY, .1, "generator_efficiency_2", "6e7419551dce4fec", ResearchVariant.GENERATOR_EFFICIENCY),
            new Upgrade("generator_heat_recovery", List.of("steam_heater_construction", "steam_turbine_construction"),
                    "coil", "lead_it_back", FoldlineGame.ID, 3, "frostedheart:generator_t2", 20000, 2, 2,
                    Map.of("steampowered:steel_boiler", 2, "immersiveengineering:radiator", 8, "frostedheart:invar_sheet", 32, "create:mechanical_pump", 2),
                    KnowledgeModifiers.GENERATOR_HEAT, .2, "generator_heat_1", "64580f6865d14082", ResearchVariant.GENERATOR_HEAT));

    private static final List<String> LEGACY = List.of("generator_efficiency_1", "generator_efficiency_2", "generator_heat_1", "stering_generator");

    private static void learn(KnowledgeService service, String result) {
        service.produce(KnowledgeElement.result(id(result)), SOURCE);
    }

    private static TeamDataHolder team(ServerPlayer player) {
        return ResearchDataAPI.getData(player).team();
    }

    private static KnowledgeElement block(String name, Map<String, ObservationValue> values) {
        return observation(Observation.Type.BLOCK, name, values);
    }

    /** A note of a tier two tower: whose it is and whether it burns. */
    private static KnowledgeElement tower(String owner, String fire) {
        return block("frostedheart:generator_t2", Map.of("context.multiblock_owner", ObservationValue.known(owner),
                "context.generator", ObservationValue.known(fire)));
    }

    /** The two notes that also give an idea at the desk. */
    private static List<KnowledgeElement> notes(String project) {
        return switch (project) {
            case "generator_air_supply" -> List.of(observation(Observation.Type.ITEM, "frostedheart:generator_ash", Map.of()), block("create:encased_fan", Map.of()));
            case "generator_insulation" -> List.of(tower("own", "burning"), block("immersiveindustry:car_kiln", Map.of()));
            case "generator_heat_recovery" -> List.of(tower("own", "burning"), block("immersiveindustry:steam_turbine", Map.of()));
            default -> List.of(block("frostedheart:heat_pipe", Map.of()), block("steampowered:cast_iron_steam_engine", Map.of()));
        };
    }

    private static UUID drawn(GameTestHelper h, KnowledgeService service, String project, String task, ResourceLocation game, int level) {
        var run = service.startResearch(id(project)).orElseThrow();
        h.assertTrue(service.minigameLevel(run, task, game).orElse(-1) == level && service.recordMinigameWin(run, task, game).succeeded(),
                project + " takes one desk game of its level");
        return run;
    }

    /** Whichever result comes last gives the idea and opens the study. Two notes linked at the desk give the idea earlier. */
    @GameTest(template = "empty", batch = "tower_upgrades")
    public static void ideasComeWithTheLastResultOrFromTheDesk(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            var needs = new HashMap<String, List<String>>();
            UPGRADES.forEach(upgrade -> needs.put(upgrade.name, upgrade.needs));
            needs.put(STEAM_CORE, List.of("heat_pipe_design", "cast_iron_steam_engine_design"));
            needs.forEach((name, results) -> {
                var idea = KnowledgeKey.idea(id(name));
                for (var last : results) {
                    var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                    results.stream().filter(need -> !need.equals(last)).forEach(need -> learn(service, need));
                    h.assertTrue(!service.isActive(idea) && service.startResearch(id(name)).isEmpty(), name + " waits for " + last);
                    learn(service, last);
                    h.assertTrue(service.isActive(idea) && service.startResearch(id(name)).isPresent(), name + " opens with " + last);
                }
                var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                var seen = notes(name);
                seen.forEach(note -> service.produce(note, SOURCE));
                var keys = seen.stream().map(KnowledgeElement::key).toList();
                h.assertTrue(keys.stream().allMatch(key -> service.matchLink(id(name), List.of(key)).isEmpty()), name + " needs both notes");
                h.assertTrue(service.link(id(name), keys).succeeded() && service.isActive(idea) && service.startResearch(id(name)).isEmpty(),
                        name + " is found early, its prerequisites still open it");
            });
            for (var name : List.of("generator_insulation", "generator_heat_recovery"))
                for (var wrong : List.of(tower("own", "idle"), tower("other", "burning"))) {
                    var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                    var other = notes(name).get(1);
                    List.of(wrong, other).forEach(note -> service.produce(note, SOURCE));
                    h.assertTrue(service.matchLink(id(name), List.of(wrong.key(), other.key())).isEmpty(), name + " wants our own burning tower");
                }
        });
    }

    /** The drawing alone changes nothing. Workers of the right schooling fit the parts beside the tower, and that ends it. */
    @GameTest(template = "empty", batch = "tower_upgrades")
    public static void workersFitEachUpgradeToTheTower(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var upgrade : UPGRADES) {
                var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                upgrade.needs.forEach(need -> learn(service, need));
                var result = KnowledgeKey.result(id(upgrade.name));
                var run = drawn(h, service, upgrade.name, upgrade.task, upgrade.game, upgrade.level);
                h.assertTrue(service.advanceStage(run, upgrade.desk).succeeded() && !service.requirementsMet(run) && !service.isActive(result),
                        upgrade.name + " still has to be fitted");

                ProjectRequirement work = service.experimentRequirement(run, FIT).orElseThrow();
                var space = work.space();
                h.assertTrue(work.duration() == upgrade.ticks && space.site().equals(Optional.of(new ProjectRequirement.Site(9, 6)))
                                && space.exposure() == ProjectRequirement.Exposure.ANY
                                && space.researchers().equals(Optional.of(new ProjectRequirement.Researchers(upgrade.workers, upgrade.education))),
                        upgrade.name + " takes its workers and time, inside or out: " + space);
                h.assertTrue(space.blocks().size() == 1 && space.blocks().get(0).count() == 1
                        && name(space.blocks().get(0).block(), space.blocks().get(0).tag()).equals(upgrade.tower), upgrade.name + " wants the right tower");
                var materials = new HashMap<String, Integer>();
                for (var material : work.materials()) {
                    h.assertTrue(!material.returnOnComplete(), "the parts stay in the tower");
                    materials.put(name(material.item(), material.tag()), material.count());
                }
                h.assertTrue(materials.equals(upgrade.materials) && ExperimentBenches.atLeast(work) == materials.size() && work.results().isEmpty(),
                        upgrade.name + " uses up " + materials + " from one bench each");
                h.assertTrue(service.recordExperiment(run, FIT).succeeded() && service.requirementsMet(run), upgrade.name + " is fitted");
                service.finishResearch(run);
                h.assertTrue(service.isActive(result), upgrade.name + " ends with the better tower");
            }
        });
    }

    private static String name(Optional<ResourceLocation> plain, Optional<ResourceLocation> tag) {
        return plain.map(ResourceLocation::toString).orElseGet(() -> "#" + tag.orElseThrow());
    }

    /** The tower's numbers as {@code efficiency/heat}, rounded to the hundredth. */
    private static String numbers(TeamDataHolder team) {
        return Math.round(KnowledgeModifiers.generatorEfficiency(team) * 100) + "/" + Math.round(KnowledgeModifiers.generatorHeat(team) * 100);
    }

    /**
     * Upgrades of one number add up for their own team, however often they are learned, and go when a result is forgotten.
     * The old study's number counts only where it is the larger one. A client reads the same sums.
     */
    @GameTest(template = "empty", batch = "tower_upgrades")
    public static void upgradesAddUpButNotWithTheOldNumbers(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                var team = team(actor.player);
                h.assertTrue(numbers(team).equals("0/0") && KnowledgeModifiers.overdriveRecover(team) == 0, "a plain tower at first");
                learn(service, "generator_air_supply");
                learn(service, "generator_air_supply");
                h.assertTrue(numbers(team).equals("10/0"), "one upgrade counts once: " + numbers(team));
                learn(service, "generator_insulation");
                learn(service, "generator_heat_recovery");
                h.assertTrue(numbers(team).equals("20/20") && numbers(team(other.player)).equals("0/0"), "they add up for this team alone: " + numbers(team));

                var projection = TechnologyAccessResolver.projectKnowledge(team);
                var sent = KnowledgeProjection.CODEC.encodeStart(JsonOps.INSTANCE, projection).getOrThrow(false, h::fail);
                var read = KnowledgeProjection.CODEC.parse(JsonOps.INSTANCE, sent).getOrThrow(false, h::fail);
                for (var key : List.of(KnowledgeModifiers.GENERATOR_EFFICIENCY, KnowledgeModifiers.GENERATOR_HEAT))
                    h.assertTrue(read.modifier(key) == projection.modifier(key) && read.modifier(key) > .19, "a client reads " + key);

                var old = team.getData(FRSpecialDataTypes.RESEARCH_DATA);
                old.putVariantDouble(ResearchVariant.GENERATOR_EFFICIENCY, .1);
                old.putVariantDouble(ResearchVariant.GENERATOR_HEAT, .5);
                h.assertTrue(numbers(team).equals("20/50"), "the larger of old and new counts: " + numbers(team));
                old.putVariantDouble(ResearchVariant.OVERDRIVE_RECOVER, .3);
                h.assertTrue(KnowledgeModifiers.overdriveRecover(team) == .3, "a number no study raises yet keeps its old value");
                for (var upgrade : UPGRADES) service.forget(KnowledgeKey.result(id(upgrade.name)));
                h.assertTrue(numbers(team).equals("10/50"), "forgetting takes only the new part back: " + numbers(team));
            }
            var snapshot = KnowledgeDefinitions.current();
            var results = new HashMap<>(snapshot.results());
            var plain = results.get(id("generator_air_supply"));
            results.put(id("generator_air_supply"), new ResultDefinition(new ResearchResult.Prototype(id("generator_air_supply"), Optional.empty(), Map.of()),
                    plain.title(), plain.body(), plain.understanding(), plain.enabled(), plain.icon()));
            var broken = new KnowledgeDefinitions.Snapshot(0, snapshot.ideas(), results, snapshot.links(), Map.of(), snapshot.projects(), snapshot.initialKnowledge());
            var known = KnowledgeDefinitions.validate(snapshot);
            var found = new ArrayList<>(KnowledgeDefinitions.validate(broken));
            found.removeAll(known);
            h.assertTrue(found.size() == 1 && found.get(0).contains("generator_air_supply") && found.get(0).contains("modifiers"),
                    "an improvement that raises nothing is reported: " + found + ", before " + known);
        });
    }

    /**
     * One coal burns longer in a real tower after each fuel upgrade, and the town counts on the same coal for longer. The
     * fuel already burning is not stretched.
     */
    @GameTest(template = "phase0a_empty", batch = "tower_upgrades_tower", timeoutTicks = 40)
    public static void coalLastsLongerInTheTowerAndInTheTown(GameTestHelper h) throws IOException {
        var level = h.getLevel();
        for (int x = 0; x < 20; x++) for (int z = 0; z < 20; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        TemplateMultiblock structure = FHMultiblocks.GENERATOR_T1;
        var origin = h.absolutePos(new BlockPos(8, 1, 8));
        for (var part : structure.getStructure(level)) level.setBlockAndUpdate(origin.offset(part.pos()), part.state());
        withDesigns(h, LEGACY, () -> {
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                h.assertTrue(structure.createStructure(level, origin.offset(structure.getTriggerOffset()), Direction.SOUTH, actor.player), "the tower forms");
                var master = origin.offset(structure.getMasterFromOriginOffset());
                var state = (T1GeneratorState) CMultiblockHelper.getBEHelper(level, master).getState();
                var team = team(actor.player);
                var service = KnowledgeService.forPlayer(actor.player);
                state.setOwner(team.getId());
                state.regist(level, master, (short) structure.getMasterFromOriginOffset().getY());
                var data = state.getData(master).orElseThrow();
                data.isWorking = true;
                var town = team.getData(FHSpecialDataTypes.TOWN_DATA).createTeamTown();

                double before = 0;
                for (var step : List.of(Map.entry("", 1120), Map.entry("generator_air_supply", 1280), Map.entry("generator_insulation", 1440))) {
                    if (!step.getKey().isEmpty()) {
                        data.process = 500;
                        learn(service, step.getKey());
                        h.assertTrue(data.process == 500, "coal that burns already is not stretched");
                    }
                    data.process = 0;
                    data.inventory.setStackInSlot(GeneratorData.INPUT_SLOT, new ItemStack(Items.COAL, 64));
                    var reserve = TownOperationalStatusProvider.capture(level, team, town, master).fuelReserveDays();
                    h.assertTrue(reserve.available() && reserve.value() > before, "the town counts on the same coal for longer: " + reserve);
                    if (before > 0) near(h, step.getValue() / (step.getValue() - 160D), reserve.value() / before, "the town's share of " + step.getKey());
                    before = reserve.value();
                    data.tickFuelProcess(level, team, 1);
                    h.assertTrue(data.processMax == step.getValue() && data.inventory.getStackInSlot(GeneratorData.INPUT_SLOT).getCount() == 63,
                            "one coal burns " + step.getValue() + " ticks after " + step.getKey() + ", got " + data.processMax);
                }
                level.destroyBlock(master, false);
            }
        });
    }

    private static void near(GameTestHelper h, double expected, double actual, String label) {
        h.assertTrue(Math.abs(actual - expected) < .001, label + ": expected=" + expected + ", actual=" + actual);
    }

    /** A 0.6 team keeps exactly the number it had, and what it had only paid for gives the idea. */
    @GameTest(template = "empty", batch = "tower_upgrades")
    public static void oldUpgradesAreWorthTheSame(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var upgrade : UPGRADES) {
                h.assertTrue(FHResearch.getResearch(upgrade.old).getEffects().stream().anyMatch(e -> upgrade.effect.equals(e.getNonce()))
                        && id(upgrade.name).equals(LegacyResearchBridge.replacements().get(upgrade.old)), upgrade.old + " is replaced by " + upgrade.name);
                for (var step : List.of("paid", "finished")) {
                    try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                        var data = ResearchDataAPI.getData(actor.player);
                        var service = KnowledgeService.forPlayer(actor.player);
                        var raw = data.get().getData(upgrade.old);
                        raw.setActive();
                        boolean finished = step.equals("finished");
                        if (finished) {
                            raw.setEffectGranted(upgrade.effect, true);
                            raw.setFinished(true);
                            data.get().putVariantDouble(upgrade.variant, upgrade.amount);
                        }
                        LegacyResearchBridge.reconcile(data.team(), service);
                        LegacyResearchBridge.reconcile(data.team(), service);
                        double now = upgrade.key.equals(KnowledgeModifiers.GENERATOR_HEAT)
                                ? KnowledgeModifiers.generatorHeat(data.team()) : KnowledgeModifiers.generatorEfficiency(data.team());
                        near(h, finished ? upgrade.amount : 0, now, upgrade.old + " " + step);
                        h.assertTrue(service.isActive(KnowledgeKey.result(id(upgrade.name))) == finished
                                        && (finished || service.isActive(KnowledgeKey.idea(id(upgrade.name))))
                                        && service.legacyCompleted(id(upgrade.name)) == finished && service.state().research().isEmpty(),
                                upgrade.old + " " + step + " starts nothing by itself");
                    }
                }
            }
        });
    }

    /** The desk drawing lends the core, giving up takes it back, and only a core that is running ends the study. */
    @GameTest(template = "empty", batch = "tower_upgrades")
    public static void steamCoreIsLentUntilItRuns(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                learn(service, "heat_pipe_design");
                learn(service, "cast_iron_steam_engine_design");
                h.assertTrue(!core(actor.player), "locked at first");
                var dropped = drawn(h, service, STEAM_CORE, "fit_the_shell", NestingGame.PACK, 0);
                h.assertTrue(core(actor.player) && !core(other.player), "lent to this team alone");
                h.assertTrue(service.abandonResearch(dropped).succeeded() && !core(actor.player), "taken back");

                var run = drawn(h, service, STEAM_CORE, "fit_the_shell", NestingGame.PACK, 0);
                h.assertTrue(service.advanceStage(run, "packing").succeeded(), "on to the trial");
                for (var lit : List.of("false", "true")) {
                    h.assertTrue(!service.requirementsMet(run), "a cold core proves nothing");
                    service.observeResearchTarget(actor.player, block("frostedheart:steam_core", Map.of("block_state.lit", ObservationValue.known(lit)))
                            .observation().orElseThrow(), null, ItemStack.EMPTY);
                }
                h.assertTrue(service.requirementsMet(run), "a running core does");
                service.finishResearch(run);
                h.assertTrue(service.isActive(KnowledgeKey.result(id(STEAM_CORE_DESIGN))) && core(actor.player) && !core(other.player), "kept");
            }
            for (var step : List.of("paid", "finished")) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                    var data = ResearchDataAPI.getData(actor.player);
                    var service = KnowledgeService.forPlayer(actor.player);
                    var raw = data.get().getData("stering_generator");
                    raw.setActive();
                    raw.setFinished(step.equals("finished"));
                    LegacyResearchBridge.reconcile(data.team(), service);
                    h.assertTrue(core(actor.player) == step.equals("finished")
                            && (core(actor.player) || service.isActive(KnowledgeKey.idea(id(STEAM_CORE)))), "a 0.6 team keeps the core, " + step);
                }
            }
            h.assertTrue(BuiltInRegistries.BLOCK.get(new ResourceLocation("frostedheart:steam_core")).defaultBlockState().getProperties().stream()
                    .anyMatch(property -> property.getName().equals("lit")), "the core shows whether it runs");
        });
    }

    private static boolean core(ServerPlayer player) {
        return TechnologyAccessResolver.project(team(player)).recipe(new ResourceLocation(STEAM_CORE_RECIPE)).allowed();
    }
}
