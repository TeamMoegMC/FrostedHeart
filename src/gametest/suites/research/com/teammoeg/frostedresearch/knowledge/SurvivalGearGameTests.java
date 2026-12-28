package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.game.DraftingGeometry.Curve;
import com.teammoeg.frostedresearch.knowledge.game.DraftingGeometry.P;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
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
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.complete;
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.stack;
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.withDesigns;

/**
 * Exercises the companion pack's studies for the road and the farm: fur clothing, both incubators, the heater vest, the
 * sauna, the large flask, the animal cage and moving structures. How each one is found, that its desk task lends the
 * recipe to the working team only, what its trial accepts, and what a 0.6 team keeps.
 */
@GameTestHolder("frostedresearch_survival_gear")
@PrefixGameTestTemplate(false)
public final class SurvivalGearGameTests {
    /**
     * One study that ends with a design.
     *
     * @param needs   results that must be known before the idea can come
     * @param found   what gives the idea then: "learned" for the last of those results, "got" and an item, or an event
     * @param seen    two observations that also link the idea at the desk, as "block" or "item" and an ID
     * @param stage   the desk stage, {@code task} its task and {@code game} the desk game, or null for a calculation
     * @param recipes how many recipes it lends and keeps
     * @param old     the 0.6 study it replaces
     */
    private record Gear(String name, List<String> needs, String found, List<String> seen, String stage, String task,
                        ResourceLocation game, int level, int recipes, String old) {
        KnowledgeKey idea() { return KnowledgeKey.idea(id(name)); }

        ResourceLocation design() { return KnowledgeDefinitions.current().projects().get(id(name)).results().get(0); }

        List<ResourceLocation> opens() {
            return ((ResearchResult.Design) KnowledgeDefinitions.current().results().get(design()).result()).recipes();
        }
    }

    private static final List<Gear> GEAR = List.of(
            new Gear("fur_clothing", List.of(), "got frostedheart:polar_bear_hide", List.of("item frostedheart:fox_hide", "item frostedheart:hide_jacket"),
                    "cut", "cut_hides", NestingGame.FILL, 0, 15, "lining_upgrade"),
            new Gear("incubator", List.of("plant_hardiness"), "got frostedheart:straw_briquette_red_mushroom",
                    List.of("item frostedheart:straw_briquette_brown_mushroom", "item frostedheart:quicklime"), "pack", "fit_the_box", NestingGame.PACK, 0, 1, "incubator"),
            new Gear("steam_incubator", List.of("incubator_design", "generator_t2_construction"), "learned",
                    List.of("block frostedheart:incubator", "block frostedheart:heat_pipe"), "share", "share_the_steam", null, 3, 1, "heat_incubator"),
            new Gear("heating_vest", List.of("charger_design", "burning_chamber_design"), "frostedheart:cold_after_copper",
                    List.of("item frostedheart:steam_bottle", "item minecraft:leather"), "pattern", "draw_the_vest", id("drafting/heating_vest"), 0, 1, "heating_vest"),
            new Gear("sauna", List.of("heating_vest_design", "steam_heater_construction"), "learned",
                    List.of("item frostedheart:heater_vest", "block frostedheart:radiator"), "degree", "settle_the_heat", null, 4, 1, "sauna_vent"),
            new Gear("advanced_thermos", List.of("thermos_design", "electrolyzer_design"), "got immersiveengineering:plate_aluminum",
                    List.of("item frostedheart:thermos", "item immersiveengineering:plate_aluminum"), "nest", "nest_the_cups", NestingGame.PACK, 0, 1, "thermos_T2"),
            new Gear("animal_cage", List.of("burning_chamber_design"), "got minecraft:lead", List.of(), "lining", "line_the_cage", NestingGame.FILL, 0, 1, "animal_cage"),
            new Gear("moving_structures", List.of("bronze_steam_engine_design"), "learned",
                    List.of("block minecraft:piston", "block steampowered:bronze_steam_engine"), "drawing", "draw_the_lift", id("drafting/scissor_lift"), 0, 7, "create_structure"));

    private static final List<String> LEGACY = GEAR.stream().map(Gear::old).toList();

    private static void learn(KnowledgeService service, String result) {
        service.produce(KnowledgeElement.result(id(result)), SOURCE);
    }

    private static KnowledgeElement item(ItemStack stack, double temperature) {
        return ItemRetrieval.sample(stack, new HashMap<>(Map.of("temperature", ObservationValue.known(temperature))), Observation.Source.command());
    }

    private static void fire(KnowledgeService service, ResourceLocation event, Optional<KnowledgeElement> subject) {
        IdeaAcquisitionService.fire(service, List.of(new IdeaAcquisitionService.Signal(event, subject)), () -> .99);
    }

    /** The moment that gives the idea, once everything it needs is known. */
    private static void meet(KnowledgeService service, Gear gear) {
        if (gear.found.startsWith("got ")) fire(service, IdeaAcquisitionService.ITEM_OBTAINED, Optional.of(item(stack(gear.found.substring(4), 1), 0)));
        else if (!gear.found.equals("learned")) fire(service, new ResourceLocation(gear.found), Optional.empty());
    }

    private static boolean open(ServerPlayer player, Gear gear) {
        var access = TechnologyAccessResolver.project(ResearchDataAPI.getData(player).team());
        long allowed = gear.opens().stream().filter(recipe -> access.recipe(recipe).allowed()).count();
        if (allowed != 0 && allowed != gear.recipes) throw new IllegalStateException(gear.name + " opens only " + allowed + " recipes");
        return allowed > 0;
    }

    /** Opens the study and solves its desk task. */
    private static UUID drawn(GameTestHelper h, KnowledgeService service, Gear gear) {
        var run = service.startResearch(id(gear.name)).orElseThrow();
        h.assertTrue(gear.game == null
                ? service.calculationLevel(run, gear.task).orElse(-1) == gear.level && service.recordCalculation(run, gear.task, gear.level).succeeded()
                : service.minigameLevel(run, gear.task, gear.game).orElse(-1) == gear.level && service.recordMinigameWin(run, gear.task, gear.game).succeeded(),
                gear.name + " takes one desk task of its level");
        return run;
    }

    /** The right moment gives nothing while a need is missing, and the idea afterwards. Two notes at the desk give it earlier. */
    @GameTest(template = "empty", batch = "survival_gear")
    public static void ideasComeFromThingsThatHappen(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var gear : GEAR) {
                for (var last : gear.needs) {
                    var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                    gear.needs.stream().filter(need -> !need.equals(last)).forEach(need -> learn(service, need));
                    meet(service, gear);
                    h.assertTrue(!service.isActive(gear.idea()) && service.startResearch(id(gear.name)).isEmpty(), gear.name + " waits for " + last);
                }
                var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                gear.needs.forEach(need -> learn(service, need));
                if (!gear.found.equals("learned")) {
                    fire(service, IdeaAcquisitionService.ITEM_OBTAINED, Optional.of(item(new ItemStack(Items.STICK), 0)));
                    h.assertTrue(!service.isActive(gear.idea()), gear.name + " does not come from a stick");
                }
                meet(service, gear);
                h.assertTrue(service.isActive(gear.idea()) && service.startResearch(id(gear.name)).isPresent(), gear.name + " comes with " + gear.found);

                var desk = TwrKnowledgeFixtures.service(new KnowledgeState());
                var notes = new ArrayList<>(gear.seen.stream().map(note -> note.split(" ")).map(note -> observation(
                        note[0].equals("block") ? Observation.Type.BLOCK : Observation.Type.ITEM, note[1], Map.of())).toList());
                // The wild animals live in a mod that is missing here, so only the lead can be checked.
                if (notes.isEmpty()) continue;
                notes.forEach(note -> desk.produce(note, SOURCE));
                var keys = notes.stream().map(KnowledgeElement::key).toList();
                h.assertTrue(keys.stream().allMatch(key -> desk.matchLink(id(gear.name), List.of(key)).isEmpty()), gear.name + " needs both notes");
                h.assertTrue(desk.link(id(gear.name), keys).succeeded() && desk.isActive(gear.idea()), gear.name + " is also found at the desk");
            }
        });
    }

    /** The desk task lends the recipes to this team alone, giving up takes them back, and the finished study keeps them. */
    @GameTest(template = "empty", batch = "survival_gear")
    public static void gearIsLentAfterTheDeskTask(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var gear : GEAR) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                    h.assertTrue(gear.opens().size() == gear.recipes, gear.name + " opens " + gear.opens());
                    var service = KnowledgeService.forPlayer(actor.player);
                    gear.needs.forEach(need -> learn(service, need));
                    meet(service, gear);
                    h.assertTrue(!open(actor.player, gear), gear.name + " is locked at first");
                    var dropped = drawn(h, service, gear);
                    h.assertTrue(open(actor.player, gear) && !open(other.player, gear), gear.name + " is lent to this team alone");
                    h.assertTrue(service.abandonResearch(dropped).succeeded() && !open(actor.player, gear) && service.isActive(gear.idea()),
                            gear.name + " is taken back, its idea stays");

                    var run = drawn(h, service, gear);
                    h.assertTrue(service.advanceStage(run, gear.stage).succeeded(), gear.name + " goes on to its trial");
                    var notes = trial(h, actor.player, gear.name);
                    for (var note : notes) {
                        h.assertTrue(!service.requirementsMet(run) && open(actor.player, gear), gear.name + " still waits for the real thing");
                        service.observeResearchTarget(actor.player, note, null, ItemStack.EMPTY);
                        h.assertTrue(service.requirementsMet(run) == (note == notes.get(notes.size() - 1)), gear.name + " judges " + note.object() + " " + note.values());
                    }
                    service.finishResearch(run);
                    h.assertTrue(service.isActive(KnowledgeKey.result(gear.design())) && open(actor.player, gear) && !open(other.player, gear), gear.name + " is kept");
                }
            }
        });
    }

    /** What a player may inspect in each trial. Only the last one is what the study asks for. */
    private static List<Observation> trial(GameTestHelper h, ServerPlayer player, String name) {
        return (switch (name) {
            case "fur_clothing" -> List.of(item(stack("frostedheart:hide_jacket", 1), -30), item(stack("frostedheart:fox_fur_jacket", 1), -14.9),
                    item(stack("frostedheart:fox_fur_jacket", 1), -15));
            case "incubator" -> List.of(placed(h, player, "frostedheart:incubator", "lit", "false"), placed(h, player, "frostedheart:heat_incubator", "lit", "true"),
                    placed(h, player, "frostedheart:incubator", "lit", "true"));
            case "steam_incubator" -> List.of(placed(h, player, "frostedheart:heat_incubator", "lit", "false"), placed(h, player, "frostedheart:incubator", "lit", "true"),
                    placed(h, player, "frostedheart:heat_incubator", "lit", "true"));
            case "heating_vest" -> {
                var vest = stack("frostedheart:heater_vest", 1);
                var full = vest.copy();
                FHCapabilities.ITEM_HEAT.getCapability(full).orElseThrow(IllegalStateException::new).receiveEnergy(100, false);
                yield List.of(item(vest, -30), item(full, -14.9), item(full, -15));
            }
            case "sauna" -> List.of(placed(h, player, "frostedheart:sauna_vent", "lit", "false"), placed(h, player, "frostedheart:sauna_vent", "lit", "true"));
            case "advanced_thermos" -> List.of(item(stack("frostedheart:advanced_thermos", 1), 0), item(filled("frostedheart:thermos"), 0),
                    item(filled("frostedheart:advanced_thermos"), 0));
            // The cage's mod is missing here. Its field is checked in CarriedItemObservationGameTests.
            case "animal_cage" -> List.of(observation(Observation.Type.ITEM, "supplementaries:cage", Map.of("item.caged_animal", ObservationValue.known("none"))),
                    observation(Observation.Type.ITEM, "supplementaries:cage", Map.of("item.caged_animal", ObservationValue.known("stone_age:fowl"))));
            case "moving_structures" -> List.of(placed(h, player, "create:mechanical_piston", "state", "retracted"), placed(h, player, "minecraft:piston", "extended", "true"),
                    placed(h, player, "create:mechanical_piston", "state", "moving"), placed(h, player, "create:sticky_mechanical_piston", "state", "extended"));
            default -> throw new IllegalArgumentException(name);
        }).stream().map(note -> note.observation().orElseThrow()).toList();
    }

    private static ItemStack filled(String name) {
        var stack = stack(name, 1);
        var tank = stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElseThrow(IllegalStateException::new);
        if (tank.fill(new FluidStack(Fluids.WATER, 250), IFluidHandler.FluidAction.EXECUTE) == 0) throw new IllegalStateException(name + " takes no water");
        return tank.getContainer();
    }

    /** Samples a real block standing in this state. */
    private static KnowledgeElement placed(GameTestHelper h, ServerPlayer player, String block, String property, String value) {
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, with(BuiltInRegistries.BLOCK.get(new ResourceLocation(block)).defaultBlockState(), property, value));
        return KnowledgeElement.observation(ObservationSampling.block(player, h.absolutePos(pos)));
    }

    private static BlockState with(BlockState state, String name, String value) {
        for (Property<?> property : state.getProperties()) if (property.getName().equals(name)) return with(state, property, value);
        throw new IllegalArgumentException(state + " has no " + name);
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
        return state.setValue(property, property.getValue(value).orElseThrow());
    }

    /**
     * Any one of the old effects behind these recipes is worth the whole design. Material already paid gives the idea, and
     * so does an effect whose recipe anyone may use now.
     */
    @GameTest(template = "empty", batch = "survival_gear")
    public static void oldProgressCarriesOver(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var gear : GEAR) {
                h.assertTrue(id(gear.name).equals(LegacyResearchBridge.replacements().get(gear.old)), gear.old + " is replaced by " + gear.name);
                var mapped = KnowledgeDefinitions.current().projects().get(id(gear.name)).legacyReplacements().get(0).effects().keySet();
                var steps = new ArrayList<String>();
                FHResearch.getResearch(gear.old).getEffects().forEach(effect -> steps.add(effect.getNonce()));
                h.assertTrue(mapped.size() == gear.recipes && steps.containsAll(mapped), gear.old + " had an effect for every recipe: " + steps);
                steps.add("paid");
                steps.add("finished");
                for (var step : steps) {
                    try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                        var data = ResearchDataAPI.getData(actor.player);
                        var service = KnowledgeService.forPlayer(actor.player);
                        var raw = data.get().getData(gear.old);
                        raw.setActive();
                        if (step.equals("finished")) raw.setFinished(true);
                        else if (!step.equals("paid")) raw.setEffectGranted(step, true);
                        LegacyResearchBridge.reconcile(data.team(), service);
                        boolean kept = step.equals("finished") || mapped.contains(step);
                        h.assertTrue(open(actor.player, gear) == kept && service.isActive(KnowledgeKey.result(gear.design())) == kept
                                && (kept || service.isActive(gear.idea())) && service.state().research().isEmpty(), gear.old + " " + step);
                    }
                }
            }
        });
    }

    /** Draw both pack sheets from their written dimensions alone. */
    @GameTest(template = "empty", batch = "survival_gear")
    public static void sheetsFollowTheirDimensions(GameTestHelper h) throws IOException {
        // A 56 by 58 body, a round neck of R8, an armhole of R10 at each shoulder, the R10 tank, and its pipes out to every edge.
        var vest = new ArrayList<Curve>();
        for (int side : new int[]{-28, 28}) {
            vest.add(Curve.arc(new P(side, -28), 10, 0, 360));
            vest.add(Curve.line(new P(side, -28), new P(side, 30)));
        }
        vest.add(Curve.arc(new P(0, -28), 8, 0, 360));
        vest.add(Curve.arc(new P(0, 4), 10, 0, 360));
        for (int height : new int[]{-28, 4, 30}) vest.add(Curve.line(new P(-28, height), new P(28, height)));
        vest.add(Curve.line(new P(0, -28), new P(0, 30)));
        complete(h, "heating_vest", vest);

        // Two decks 48 apart, two crosses of arms between them, and four R3 pins.
        var lift = new ArrayList<Curve>();
        for (int deck : new int[]{-24, 24}) {
            lift.add(Curve.line(new P(-24, deck), new P(24, deck)));
            for (int side : new int[]{-20, 20}) lift.add(Curve.line(new P(side, deck), new P(-side, 0)));
        }
        for (var pin : List.of(new P(0, -12), new P(0, 12), new P(-20, 0), new P(20, 0))) lift.add(Curve.arc(pin, 3, 0, 360));
        complete(h, "scissor_lift", lift);
        h.succeed();
    }
}
