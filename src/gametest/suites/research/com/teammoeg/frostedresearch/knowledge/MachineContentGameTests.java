package com.teammoeg.frostedresearch.knowledge;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import blusunrize.immersiveengineering.api.multiblocks.TemplateMultiblock;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.NonMirrorableWithActiveBlock;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.bootstrap.common.FHMultiblocks;
import com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.knowledge.game.DraftingGeometry.Curve;
import com.teammoeg.frostedresearch.knowledge.game.DraftingGeometry.P;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.SOURCE;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observation;
import static com.teammoeg.frostedresearch.knowledge.ElectronTubeContentGameTests.lab;
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.complete;
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.stack;
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.withDesigns;

/**
 * Exercises the companion pack's studies that end with a machine to build: how each one is found, that its desk task lends
 * the machine to the working team only until the study ends, what its trial accepts, and what the 0.6 studies it replaces
 * carry over. Permissions go by multiblock ID, so machines of mods missing from this server are covered too.
 */
@GameTestHolder("frostedresearch_machine_content")
@PrefixGameTestTemplate(false)
public final class MachineContentGameTests {
    private static final String IE = "immersiveengineering:multiblocks/";
    /** Immersive Industry is missing from this server. Its machines are checked by permission alone. */
    private static final String II = "immersiveindustry:multiblocks/";
    private static final String RADIATOR = "frostedheart:multiblocks/heat_radiator";

    /**
     * One study that ends with something to build.
     *
     * @param needs  results that open it; the last one gives its idea unless {@code found} names a block
     * @param found  the block whose inspection gives the idea afterwards, or null
     * @param seen   the two observations that also link the idea at the desk, as "block" or "item" and an ID
     * @param stage  the desk stage, {@code task} its task and {@code game} the desk game, or null for a calculation
     * @param lends  whether the desk task lends what the study ends with
     * @param opens  every result it ends with and the multiblock or recipe it opens
     * @param trial  what its last inspection accepts: "built" or "ran", a block and its multiblock, or "item" and an ID
     * @param legacy the 0.6 studies it replaces, with the results their effects become
     */
    private record Machine(String name, List<String> needs, String found, List<String> seen, String stage, String task, ResourceLocation game,
                           int level, boolean lends, Map<String, String> opens, List<String> trial, Map<String, Map<String, String>> legacy) {
        KnowledgeKey idea() { return KnowledgeKey.idea(id(name)); }
    }

    private static final List<Machine> MACHINES = List.of(
            new Machine("steam_heater", List.of("heat_pipe_design"), null, List.of("block steampowered:cast_iron_boiler", "block frostedheart:heat_pipe"),
                    "budget", "share_steam", null, 3, true, Map.of("steam_heater_construction", RADIATOR), List.of(),
                    Map.of("steam_heater", Map.of("6931e12b7a594fea", "steam_heater_construction"))),
            new Machine("improved_blast_furnace", List.of("burning_chamber_design"), null,
                    List.of("block immersiveengineering:blast_furnace", "block minecraft:hopper"), "lining", "thicken_walls", NestingGame.FILL, 0, true,
                    Map.of("improved_blast_furnace_construction", IE + "improved_blast_furnace",
                            "reinforced_blast_brick_design", "immersiveengineering:crafting/blastbrick_reinforced"),
                    List.of("built immersiveengineering:advanced_blast_furnace " + IE + "improved_blast_furnace"),
                    Map.of("blast_furnace_upgrade", Map.of("e0f18345940740b9", "improved_blast_furnace_construction",
                            "6b44c4c45ae54c3e", "reinforced_blast_brick_design"))),
            new Machine("metal_press", List.of("redstone_engineering_design"), null,
                    List.of("block create:mechanical_press", "item immersiveengineering:plate_steel"), "drawing", "draw_mold", id("drafting/press_mold"), 0, true,
                    Map.of("metal_press_construction", IE + "metal_press"), List.of("ran immersiveengineering:metal_press " + IE + "metal_press"),
                    Map.of("metal_press", Map.of("b8375949ae8044af", "metal_press_construction"))),
            new Machine("squeezing_and_fermenting", List.of("redstone_engineering_design"), null,
                    List.of("block immersiveengineering:coke", "block create:crushing_wheel"), "layout", "share_the_room", NestingGame.PACK, 0, true,
                    Map.of("squeezer_construction", IE + "squeezer", "fermenter_construction", IE + "fermenter"),
                    List.of("item immersiveengineering:ingot_hop_graphite"),
                    Map.of("squeezer", Map.of("4d8ca58a1d414fb2", "squeezer_construction"), "fermenter", Map.of("2c104e5484a04ea7", "fermenter_construction"))),
            new Machine("chemical_reactor", List.of("redstone_engineering_design"), null,
                    List.of("block create:mechanical_mixer", "item immersiveengineering:dust_sulfur"), "balance", "balance_reaction", null, 5, true,
                    Map.of("chemical_reactor_construction", II + "chemical_reactor"), List.of("ran immersiveindustry:chemical_reactor " + II + "chemical_reactor"),
                    Map.of("chemical_reactor", Map.of("705fb6de10d46f6", "chemical_reactor_construction"))),
            // Its trial goes by a block tag, which this server cannot fill without the mod.
            new Machine("industrial_kilns", List.of("squeezer_construction"), null,
                    List.of("block immersiveengineering:coke_oven", "item immersiveengineering:ingot_hop_graphite"), "walls", "close_walls", NestingGame.FILL, 0, true,
                    Map.of("rotary_kiln_construction", II + "rotary_kiln", "car_kiln_construction", II + "car_kiln"), List.of(),
                    Map.of("rotary_kiln", Map.of("b51f3e53bee04af0", "rotary_kiln_construction"), "car_kiln", Map.of("eb4a4d16a7a3400c", "car_kiln_construction"))),
            new Machine("industrial_electrolyzer", List.of("squeezer_construction", "metal_press_construction"), null,
                    List.of("block immersiveindustry:electrolyzer", "item immersiveengineering:ingot_hop_graphite"), "budget", "feed_the_cell", null, 5, true,
                    Map.of("industrial_electrolyzer_construction", II + "industrial_electrolyzer"),
                    List.of("ran immersiveindustry:industrial_electrolyzer " + II + "industrial_electrolyzer"),
                    Map.of("industrial_electrolyzer", Map.of("8eb48e58afd24a02", "industrial_electrolyzer_construction"))),
            new Machine("steam_turbine", List.of("squeezer_construction"), null,
                    List.of("block steampowered:alternator", "block steampowered:cast_iron_steam_engine"), "drawing", "draw_rotor", id("drafting/turbine_rotor"), 0, true,
                    Map.of("steam_turbine_construction", II + "steam_turbine"), List.of("built immersiveindustry:steam_turbine " + II + "steam_turbine"),
                    Map.of("steam_turbine", Map.of("94083d6042b43d2", "steam_turbine_construction"))),
            new Machine("heavy_engineering", List.of("chemical_reactor_construction", "metal_press_construction"), null,
                    List.of("block immersiveengineering:light_engineering", "item frostedheart:aluminum_ingot"), "layout", "fill_the_block", NestingGame.PACK, 0, false,
                    Map.of("heavy_engineering_design", "the_winter_rescue:research/heavy_engineering"), List.of(),
                    Map.of("heavy_engineering", Map.of("dcd78218d6cd44f6", "heavy_engineering_design"))),
            new Machine("industrial_mixer", List.of("light_engineering_design"), "create:mechanical_mixer",
                    List.of("block create:mechanical_mixer", "block immersiveengineering:wooden_barrel"), "layout", "fit_paddles", NestingGame.PACK, 0, true,
                    Map.of("mixer_construction", IE + "mixer"), List.of("ran immersiveengineering:mixer " + IE + "mixer"),
                    Map.of("big_mixer", Map.of("447aa475382f4b84", "mixer_construction"))),
            new Machine("assembler", List.of("light_engineering_design"), "create:mechanical_crafter",
                    List.of("block create:mechanical_crafter", "block minecraft:crafting_table"), "optics", "light_the_pattern", FoldlineGame.ID, 2, true,
                    Map.of("assembler_construction", IE + "assembler"), List.of("built immersiveengineering:assembler " + IE + "assembler"),
                    Map.of("assembler", Map.of("a926e6d9bfeb471e", "assembler_construction"))),
            new Machine("pumping_and_bottling", List.of("light_engineering_design"), "create:mechanical_pump",
                    List.of("block create:mechanical_pump", "block create:fluid_pipe"), "optics", "light_the_pipe", FoldlineGame.ID, 1, true,
                    Map.of("fluid_pump_design", "the_winter_rescue:research/fluid_pump", "bottling_machine_construction", IE + "bottling_machine"),
                    List.of("ran immersiveengineering:bottling_machine " + IE + "bottling_machine"),
                    Map.of("better_fluid_transport", Map.of("a9694a53bbab41d6", "fluid_pump_design"),
                            "bottling_machine", Map.of("40400a1bba6d43bd", "bottling_machine_construction"))),
            new Machine("crushing_and_sawing", List.of("heavy_engineering_design"), null,
                    List.of("block create:crushing_wheel", "block create:mechanical_saw"), "teeth", "set_teeth", NestingGame.FILL, 0, true,
                    Map.of("crusher_construction", IE + "crusher", "sawmill_construction", IE + "sawmill"),
                    List.of("ran immersiveengineering:crusher " + IE + "crusher", "ran immersiveengineering:sawmill " + IE + "sawmill"),
                    Map.of("crusher", Map.of("300abf6dd77f4079", "crusher_construction"), "sawmill", Map.of("f18bfec4c4454459", "sawmill_construction"))),
            new Machine("arc_furnace", List.of("heavy_engineering_design", "improved_blast_furnace_construction", "squeezer_construction"), null,
                    List.of("block immersiveengineering:advanced_blast_furnace", "item immersiveengineering:graphite_electrode"), "budget", "feed_the_arc", null, 5, true,
                    Map.of("arc_furnace_construction", IE + "arcfurnace"), List.of("ran immersiveengineering:arc_furnace " + IE + "arcfurnace"),
                    Map.of("arc_furnace", Map.of("d98ea7faad0f4a5d", "arc_furnace_construction"))),
            new Machine("auto_workbench", List.of("heavy_engineering_design", "assembler_construction"), null,
                    List.of("block immersiveengineering:workbench", "block immersiveengineering:assembler"), "optics", "light_the_blueprint", FoldlineGame.ID, 2, true,
                    Map.of("auto_workbench_construction", IE + "auto_workbench"), List.of("ran immersiveengineering:auto_workbench " + IE + "auto_workbench"),
                    Map.of("auto_workbench", Map.of("2942779bc1684ae8", "auto_workbench_construction"))));

    private static final List<String> LEGACY = MACHINES.stream().flatMap(machine -> machine.legacy.keySet().stream()).toList();

    private static void learn(KnowledgeService service, String result) {
        service.produce(KnowledgeElement.result(id(result)), SOURCE);
    }

    /** The multiblocks a player may form and the recipes they may use right now, learned or lent, out of all these studies. */
    private static Set<String> allowed(ServerPlayer player) {
        var access = TechnologyAccessResolver.project(ResearchDataAPI.getData(player).team());
        var open = new HashSet<String>();
        MACHINES.forEach(machine -> machine.opens.values().stream().filter(target -> (target.contains(":multiblocks/")
                ? access.multiblock(new ResourceLocation(target)) : access.recipe(new ResourceLocation(target))).allowed()).forEach(open::add));
        return open;
    }

    private static MultiblockHandler.IMultiblock multiblock(String name) {
        return MultiblockHandler.getByUniqueName(new ResourceLocation(name));
    }

    private static boolean formCancelled(ServerPlayer player, String multiblock) {
        var event = new MultiblockHandler.MultiblockFormEvent(player, multiblock(multiblock), player.blockPosition(), ItemStack.EMPTY);
        MinecraftForge.EVENT_BUS.post(event);
        return event.isCanceled();
    }

    private static void deskTask(GameTestHelper h, KnowledgeService service, UUID run, Machine machine) {
        if (machine.game == null) {
            h.assertTrue(service.calculationLevel(run, machine.task).orElse(-1) == machine.level
                    && !service.recordCalculation(run, machine.task, machine.level - 1).succeeded()
                    && service.recordCalculation(run, machine.task, machine.level).succeeded(), machine.name + " takes one sum of its own level");
        } else {
            h.assertTrue(service.minigameLevel(run, machine.task, machine.game).orElse(-1) == machine.level
                    && service.recordMinigameWin(run, machine.task, machine.game).succeeded(), machine.name + " takes one desk game");
        }
    }

    /** Meets everything that opens a study, including the block that gives its idea. */
    private static void open(KnowledgeService service, Machine machine) {
        machine.needs.forEach(need -> learn(service, need));
        if (machine.found != null) TwrKnowledgeFixtures.observed(service, observation(Observation.Type.BLOCK, machine.found, Map.of()));
    }

    /**
     * Whichever result comes last gives the idea and opens the study, or the first look at the right block after it. Two
     * observations linked at the desk give the idea earlier.
     */
    @GameTest(template = "empty", batch = "machine_content")
    public static void ideasComeWithTheLastResultOrFromTheDesk(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var machine : MACHINES) {
                for (var last : machine.needs) {
                    var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                    machine.needs.stream().filter(need -> !need.equals(last)).forEach(need -> learn(service, need));
                    var block = machine.found == null ? null : observation(Observation.Type.BLOCK, machine.found, Map.of());
                    if (block != null) TwrKnowledgeFixtures.observed(service, block);
                    h.assertTrue(!service.isActive(machine.idea()), machine.name + " waits for " + last);
                    learn(service, last);
                    if (block != null) {
                        h.assertTrue(!service.isActive(machine.idea()), machine.name + " waits for a look at " + machine.found);
                        TwrKnowledgeFixtures.observed(service, block);
                    }
                    h.assertTrue(service.isActive(machine.idea()) && service.startResearch(id(machine.name)).isPresent(), machine.name + " opens with " + last);
                }
                var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                var notes = machine.seen.stream().map(note -> note.split(" ")).map(note -> observation(
                        note[0].equals("block") ? Observation.Type.BLOCK : Observation.Type.ITEM, note[1], Map.of())).toList();
                notes.forEach(note -> service.produce(note, SOURCE));
                var keys = notes.stream().map(KnowledgeElement::key).toList();
                h.assertTrue(keys.stream().allMatch(key -> service.matchLink(id(machine.name), List.of(key)).isEmpty()), machine.name + " needs both notes");
                h.assertTrue(service.link(id(machine.name), keys).succeeded() && service.isActive(machine.idea())
                        && service.startResearch(id(machine.name)).isEmpty(), machine.name + " is found early, its prerequisites still open it");
            }
        });
    }

    /** The desk task lends the machine to this team alone, giving up takes it back, and the finished study keeps it. */
    @GameTest(template = "empty", batch = "machine_content")
    public static void machinesAreLentAfterTheDeskTask(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var machine : MACHINES) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                    var service = KnowledgeService.forPlayer(actor.player);
                    var own = Set.copyOf(machine.opens.values());
                    open(service, machine);
                    var before = allowed(actor.player);
                    h.assertTrue(before.stream().noneMatch(own::contains), machine.name + " is locked at first");
                    var kept = new HashSet<>(before);
                    kept.addAll(own);
                    var lent = machine.lends ? kept : before;

                    var dropped = service.startResearch(id(machine.name)).orElseThrow();
                    h.assertTrue(allowed(actor.player).equals(before), machine.name + " stays locked before the desk task");
                    deskTask(h, service, dropped, machine);
                    h.assertTrue(allowed(actor.player).equals(lent) && allowed(other.player).isEmpty(), machine.name + " is lent to this team");
                    for (var target : own)
                        if (target.contains(":multiblocks/") && multiblock(target) != null)
                            h.assertTrue(!formCancelled(actor.player, target) && formCancelled(other.player, target), "the hammer agrees about " + target);
                    h.assertTrue(service.abandonResearch(dropped).succeeded() && allowed(actor.player).equals(before)
                            && service.isActive(machine.idea()), machine.name + " is taken back, its idea stays");

                    var run = service.startResearch(id(machine.name)).orElseThrow();
                    deskTask(h, service, run, machine);
                    h.assertTrue(service.advanceStage(run, machine.stage).succeeded() && !service.requirementsMet(run)
                            && allowed(actor.player).equals(lent), machine.name + " goes on to its trial with the machine still lent");
                    machine.opens.keySet().forEach(result -> learn(service, result));
                    h.assertTrue(allowed(actor.player).equals(kept), machine.name + " keeps its machines");
                }
            }
        });
    }

    /**
     * A blow on a machine the team cannot build yet leaves every part as it was laid. The belt that starts an assembler or a
     * bottling machine would otherwise turn, and the same hammer could not put the machine together after the study.
     */
    @GameTest(template = "phase0a_empty", batch = "machine_hammer")
    public static void refusedHammerLeavesTheMachineAsLaid(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            var level = h.getLevel();
            var origin = h.absolutePos(new BlockPos(7, 1, 7));
            var hammer = stack("immersiveengineering:hammer", 1);
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                MACHINES.forEach(machine -> machine.opens.forEach((result, target) -> {
                    if (!target.contains(":multiblocks/") || !(multiblock(target) instanceof TemplateMultiblock structure)) return;
                    var parts = structure.getStructure(level);
                    parts.forEach(part -> level.setBlockAndUpdate(origin.offset(part.pos()), part.state()));
                    var trigger = origin.offset(structure.getTriggerOffset());
                    var blow = new UseOnContext(actor.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(trigger), Direction.SOUTH, trigger, false));
                    Supplier<List<BlockState>> standing = () -> parts.stream().map(part -> level.getBlockState(origin.offset(part.pos()))).toList();
                    var laid = standing.get();
                    h.assertTrue(hammer.onItemUseFirst(blow) == InteractionResult.FAIL && standing.get().equals(laid), target + " stays as it was laid");
                    learn(service, result);
                    h.assertTrue(hammer.onItemUseFirst(blow) == InteractionResult.SUCCESS && !standing.get().equals(laid), target + " goes together after the study");
                    // Breaking a formed machine puts its parts back once.
                    for (int i = 0; i < 2; i++) parts.forEach(part -> level.setBlockAndUpdate(origin.offset(part.pos()), Blocks.AIR.defaultBlockState()));
                }));
            }
        });
    }

    /** A note of a formed machine: its block, its multiblock, whose it is and how many jobs it has finished. */
    private static Observation machine(String block, String multiblock, String owner, int runs) {
        return observation(Observation.Type.BLOCK, block, Map.of("context.multiblock", ObservationValue.known(multiblock),
                "context.multiblock_owner", ObservationValue.known(owner), "field.machine_runs", ObservationValue.known(runs))).observation().orElseThrow();
    }

    /**
     * The last inspection takes our own machine once it has done a job, or just stands for the few that count none. A
     * neighbour's machine, an idle one and the wrong thing are left aside.
     */
    @GameTest(template = "empty", batch = "machine_content")
    public static void trialsTakeOurOwnWorkingMachine(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var machine : MACHINES) for (var accepted : machine.trial) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                    var service = KnowledgeService.forPlayer(actor.player);
                    open(service, machine);
                    var run = service.startResearch(id(machine.name)).orElseThrow();
                    deskTask(h, service, run, machine);
                    h.assertTrue(service.advanceStage(run, machine.stage).succeeded(), machine.name + " on to the trial");
                    var part = accepted.split(" ");
                    var wrong = new ArrayList<Observation>();
                    Observation right;
                    if (part[0].equals("item")) {
                        wrong.add(observation(Observation.Type.ITEM, "minecraft:stick", Map.of()).observation().orElseThrow());
                        right = observation(Observation.Type.ITEM, part[1], Map.of()).observation().orElseThrow();
                    } else {
                        wrong.add(machine(part[1], part[2], "other", 1));
                        if (part[0].equals("ran")) wrong.add(machine(part[1], part[2], "own", 0));
                        wrong.add(machine("immersiveengineering:coke_oven", IE + "coke_oven", "own", 1));
                        right = machine(part[1], part[2], "own", part[0].equals("ran") ? 1 : 0);
                    }
                    for (var note : wrong) {
                        service.observeResearchTarget(actor.player, note, null, ItemStack.EMPTY);
                        h.assertTrue(!service.requirementsMet(run), machine.name + " refuses " + note.object() + " " + note.values());
                    }
                    service.observeResearchTarget(actor.player, right, null, ItemStack.EMPTY);
                    h.assertTrue(service.requirementsMet(run), machine.name + " takes " + accepted);
                    service.finishResearch(run);
                    h.assertTrue(machine.opens.keySet().stream().allMatch(result -> service.isActive(KnowledgeKey.result(id(result)))), machine.name + " ends");
                }
            }
        });
    }

    /** Two heavy blocks come out of the lab, from duralumin of either kind and steel parts. */
    @GameTest(template = "empty", batch = "machine_content")
    public static void heavyBlockIsAssembledInTheLab(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            var machine = MACHINES.stream().filter(entry -> entry.name.equals("heavy_engineering")).findFirst().orElseThrow();
            var service = TwrKnowledgeFixtures.service(new KnowledgeState());
            open(service, machine);
            var run = service.startResearch(id(machine.name)).orElseThrow();
            deskTask(h, service, run, machine);
            h.assertTrue(service.advanceStage(run, machine.stage).succeeded(), "on to the lab");
            lab(h, service, run, "assemble", List.of(stack("frostedheart:duralumin_sheet", 4), stack("immersiveengineering:component_steel", 4),
                    stack("frostedheart:duralumin_ingot", 1)), Set.of(), stack("immersiveengineering:heavy_engineering", 1).getItem(), 2);
            h.assertTrue(service.requirementsMet(run), "the blocks end the study");
        });
    }

    /** Each 0.6 effect becomes its own result, and material already paid gives the idea. */
    @GameTest(template = "empty", batch = "machine_content")
    public static void oldProgressCarriesOver(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var machine : MACHINES) for (var old : machine.legacy.entrySet()) {
                var name = old.getKey();
                for (var nonce : old.getValue().keySet())
                    h.assertTrue(FHResearch.getResearch(name).getEffects().stream().anyMatch(e -> nonce.equals(e.getNonce())), "effect exists " + nonce);
                // The old route stays while a mod is missing, so its machines have nothing to carry over here.
                if (old.getValue().values().stream().map(machine.opens::get).anyMatch(target -> target.startsWith(II))) continue;
                h.assertTrue(id(machine.name).equals(LegacyResearchBridge.replacements().get(name)), name + " is replaced by " + machine.name);
                var progress = new ArrayList<>(old.getValue().keySet());
                progress.add("paid");
                progress.add("finished");
                for (var step : progress) {
                    try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                        var data = ResearchDataAPI.getData(actor.player);
                        var service = KnowledgeService.forPlayer(actor.player);
                        var raw = data.get().getData(name);
                        raw.setActive();
                        if (step.equals("finished")) raw.setFinished(true);
                        if (old.getValue().containsKey(step)) raw.setEffectGranted(step, true);
                        LegacyResearchBridge.reconcile(data.team(), service);
                        var expected = step.equals("finished") ? Set.copyOf(old.getValue().values())
                                : step.equals("paid") ? Set.<String>of() : Set.of(old.getValue().get(step));
                        var got = new HashMap<>(machine.opens);
                        got.keySet().removeIf(result -> !service.isActive(KnowledgeKey.result(id(result))));
                        h.assertTrue(got.keySet().equals(expected) && allowed(actor.player).equals(Set.copyOf(got.values())),
                                name + " " + step + " keeps " + expected + ", got " + got);
                        boolean whole = expected.equals(machine.opens.keySet());
                        h.assertTrue(whole || service.isActive(machine.idea()), name + " " + step + " gives the idea");
                        h.assertTrue(service.legacyCompleted(id(machine.name)) == (whole && step.equals("finished")) && service.state().research().isEmpty(),
                                name + " " + step + " starts nothing by itself and closes the study only when it is whole");
                    }
                }
            }
        });
    }

    /** Draw both pack sheets from their written dimensions alone. */
    @GameTest(template = "empty", batch = "machine_content")
    public static void sheetsFollowTheirDimensions(GameTestHelper h) throws IOException {
        P centre = new P(0, 0);
        // R34 tips, R24 roots, R8 bore, and twelve tooth edges 30 degrees apart, two on every line through the centre.
        var mold = new ArrayList<Curve>();
        for (double radius : new double[]{34, 24, 8}) mold.add(Curve.arc(centre, radius, 0, 360));
        for (int edge = 0; edge < 6; edge++) mold.add(Curve.line(polar(-34, 30 * edge), polar(34, 30 * edge)));
        complete(h, "press_mold", mold);

        // R38 rim, R14 hub, R6 shaft, and six blades, each from one corner of the hub's hexagon through the next one to the rim.
        var rotor = new ArrayList<Curve>();
        for (double radius : new double[]{38, 14, 6}) rotor.add(Curve.arc(centre, radius, 0, 360));
        for (int blade = 0; blade < 6; blade++) {
            P from = polar(14, 60 * blade), through = polar(14, 60 * blade + 60);
            rotor.add(Curve.line(from, from.plus(through.minus(from).times(4))));
        }
        complete(h, "turbine_rotor", rotor);
        h.succeed();
    }

    private static P polar(double radius, double degrees) {
        return new P(radius * Math.cos(Math.toRadians(degrees)), radius * Math.sin(Math.toRadians(degrees)));
    }

    private static double temperature(Observation seen) {
        return seen.values().get("temperature").number().orElse(Double.NaN);
    }

    private static String text(Observation seen, String key) {
        ObservationValue value = seen.values().get(key);
        return value == null ? null : value.text().orElse(null);
    }

    /**
     * A heater hammered together by a player stays dark and cold until its network has heat. Then it lights, steams and warms
     * its surroundings, and goes dark again a moment after the heat is gone. The study accepts the same heater cold and hot,
     * and refuses a pair that got no warmer, stands too far apart or belongs to someone else.
     */
    @GameTest(template = "phase0a_empty", batch = "machine_heater", timeoutTicks = 200)
    public static void heaterProvesItselfColdAndHot(GameTestHelper h) {
        var level = h.getLevel();
        for (int x = 0; x < 20; x++) for (int z = 0; z < 20; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        TemplateMultiblock structure = FHMultiblocks.RADIATOR;
        var origin = h.absolutePos(new BlockPos(9, 1, 9));
        for (var block : structure.getStructure(level)) level.setBlockAndUpdate(origin.offset(block.pos()), block.state());
        var actor = new TrialKilnGameTests.PlayerFixture(h);
        h.assertTrue(structure.createStructure(level, origin.offset(structure.getTriggerOffset()), Direction.SOUTH, actor.player), "the heater forms");
        var master = origin.offset(structure.getMasterFromOriginOffset());
        var cold = ObservationSampling.block(actor.player, master);
        h.assertTrue(RADIATOR.equals(text(cold, "context.multiblock")) && "own".equals(text(cold, "context.multiblock_owner"))
                && "idle".equals(text(cold, "context.heating")) && !lit(h, master), "a new heater is ours and cold: " + cold.values());
        var heat = level.getBlockEntity(master).getCapability(FHCapabilities.HEAT_EP.capability(), Direction.NORTH).resolve().orElseThrow();
        heat.setTempLevel(2);
        heat.setHeat(100);
        var hot = new Observation[1];
        later(h, actor, 15, () -> {
            hot[0] = ObservationSampling.block(actor.player, master);
            h.assertTrue(lit(h, master) && "active".equals(text(hot[0], "context.heating")) && temperature(hot[0]) > temperature(cold) + 1,
                    "a fed heater is lit and warms the air: " + temperature(cold) + " to " + temperature(hot[0]));
        });
        later(h, actor, 45, () -> h.assertTrue(heat.getHeat() < 4 && lit(h, master), "a short gap in the supply does not make it flicker"));
        later(h, actor, 90, () -> {
            var after = ObservationSampling.block(actor.player, master);
            h.assertTrue(!lit(h, master) && "idle".equals(text(after, "context.heating")), "without heat it goes dark");
            actor.close();
            // Installing the pack's data ends the test, so the study is asked last.
            try {
                judge(h, cold, hot[0]);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    /** Runs a check at a later tick. The player leaves when it fails, so that later tests find the server empty. */
    private static void later(GameTestHelper h, TrialKilnGameTests.PlayerFixture actor, int ticks, Runnable check) {
        h.runAfterDelay(ticks, () -> {
            try {
                check.run();
            } catch (Throwable failure) {
                actor.close();
                throw failure;
            }
        });
    }

    private static boolean lit(GameTestHelper h, BlockPos master) {
        return h.getLevel().getBlockState(master).getValue(NonMirrorableWithActiveBlock.ACTIVE);
    }

    private static Observation with(Observation seen, Map<String, ObservationValue> changes) {
        var values = new HashMap<>(seen.values());
        values.putAll(changes);
        return new Observation(UUID.randomUUID(), seen.type(), seen.object(), values, seen.source(), seen.itemData());
    }

    private static void judge(GameTestHelper h, Observation cold, Observation hot) throws IOException {
        var heater = MACHINES.get(0);
        var x = hot.values().get("x").number().orElseThrow();
        Map<String, Observation> wrong = Map.of(
                "cold again", with(hot, Map.of("temperature", cold.values().get("temperature"))),
                "another heater far away", with(hot, Map.of("x", ObservationValue.known(x + 5))),
                "a neighbour's heater", with(hot, Map.of("context.multiblock_owner", ObservationValue.known("other"))),
                "not heating", with(hot, Map.of("context.heating", ObservationValue.known("idle"))));
        withDesigns(h, LEGACY, () -> {
            for (var second : wrong.entrySet()) h.assertTrue(!trial(h, heater, cold, second.getValue()), "refuses " + second.getKey());
            h.assertTrue(!trial(h, heater, hot, hot) && trial(h, heater, cold, hot), "accepts only the same heater cold and hot");
        });
    }

    /** Whether the study's evidence task accepts these two notes. */
    private static boolean trial(GameTestHelper h, Machine machine, Observation first, Observation second) {
        var service = TwrKnowledgeFixtures.service(new KnowledgeState());
        open(service, machine);
        var run = service.startResearch(id(machine.name)).orElseThrow();
        deskTask(h, service, run, machine);
        h.assertTrue(service.advanceStage(run, machine.stage).succeeded(), "on to the trial");
        service.produce(KnowledgeElement.observation(first), SOURCE);
        service.produce(KnowledgeElement.observation(second), SOURCE);
        return service.submitEvidence(run, "before_and_after").succeeded() && service.requirementsMet(run);
    }
}
