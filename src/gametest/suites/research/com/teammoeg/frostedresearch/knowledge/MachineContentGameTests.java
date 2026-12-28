package com.teammoeg.frostedresearch.knowledge;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import blusunrize.immersiveengineering.api.multiblocks.TemplateMultiblock;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.NonMirrorableWithActiveBlock;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.bootstrap.common.FHMultiblocks;
import com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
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
import static com.teammoeg.frostedresearch.knowledge.ElectronTubeContentGameTests.withContent;

/**
 * Exercises the companion pack's studies that end with a machine to build: how each one is found, that its desk task lends
 * the machine to the working team only until the study ends, what its trial accepts, and what the 0.6 studies it replaces
 * carry over. Permissions go by multiblock ID, so machines of mods missing from this server are covered too.
 */
@GameTestHolder("frostedresearch_machine_content")
@PrefixGameTestTemplate(false)
public final class MachineContentGameTests {
    private static final String RADIATOR = "frostedheart:multiblocks/heat_radiator";

    /**
     * One study that ends with a machine.
     *
     * @param needs    results that give its idea and open it
     * @param seen     the two observations that also link the idea at the desk, as "block" or "item" and an ID
     * @param stage    the desk stage; finishing it lends the machines
     * @param game     the desk game, or null for a calculation
     * @param machines every result it ends with and the multiblock it opens
     * @param legacy   the 0.6 studies it replaces, with the results their effects become
     */
    private record Machine(String name, List<String> needs, List<String> seen, String stage, String task, ResourceLocation game,
                           int level, Map<String, String> machines, Map<String, Map<String, String>> legacy) {
        KnowledgeKey idea() { return KnowledgeKey.idea(id(name)); }
    }

    private static final List<Machine> MACHINES = List.of(
            new Machine("steam_heater", List.of("heat_pipe_design"), List.of("block steampowered:cast_iron_boiler", "block frostedheart:heat_pipe"),
                    "budget", "share_steam", null, 3, Map.of("steam_heater_construction", RADIATOR),
                    Map.of("steam_heater", Map.of("6931e12b7a594fea", "steam_heater_construction"))));

    private static final List<String> LEGACY = MACHINES.stream().flatMap(machine -> machine.legacy.keySet().stream()).toList();

    private static void learn(KnowledgeService service, String result) {
        service.produce(KnowledgeElement.result(id(result)), SOURCE);
    }

    /** The multiblocks of these studies that a player may form right now, learned or lent. */
    private static Set<String> allowed(ServerPlayer player) {
        var access = TechnologyAccessResolver.project(ResearchDataAPI.getData(player).team());
        var open = new HashSet<String>();
        MACHINES.forEach(machine -> machine.machines.values().stream()
                .filter(multiblock -> access.multiblock(new ResourceLocation(multiblock)).allowed()).forEach(open::add));
        return open;
    }

    private static boolean formCancelled(ServerPlayer player, String multiblock) {
        var event = new MultiblockHandler.MultiblockFormEvent(player, MultiblockHandler.getByUniqueName(new ResourceLocation(multiblock)),
                player.blockPosition(), ItemStack.EMPTY);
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

    /** Whichever result comes last gives the idea and opens the study. Two observations linked at the desk give it earlier. */
    @GameTest(template = "empty", batch = "machine_content")
    public static void ideasComeWithTheLastResultOrFromTheDesk(GameTestHelper h) throws IOException {
        withContent(h, LEGACY, () -> {
            for (var machine : MACHINES) {
                for (var last : machine.needs) {
                    var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                    machine.needs.stream().filter(need -> !need.equals(last)).forEach(need -> learn(service, need));
                    h.assertTrue(!service.isActive(machine.idea()), machine.name + " waits for " + last);
                    learn(service, last);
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
        withContent(h, LEGACY, () -> {
            for (var machine : MACHINES) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                    var service = KnowledgeService.forPlayer(actor.player);
                    var own = Set.copyOf(machine.machines.values());
                    machine.needs.forEach(need -> learn(service, need));
                    var before = allowed(actor.player);
                    h.assertTrue(before.stream().noneMatch(own::contains), machine.name + " is locked at first");
                    var lent = new HashSet<>(before);
                    lent.addAll(own);

                    var dropped = service.startResearch(id(machine.name)).orElseThrow();
                    h.assertTrue(allowed(actor.player).equals(before), machine.name + " stays locked before the desk task");
                    deskTask(h, service, dropped, machine);
                    h.assertTrue(allowed(actor.player).equals(lent) && allowed(other.player).isEmpty(), machine.name + " is lent to this team");
                    for (var multiblock : own)
                        if (MultiblockHandler.getByUniqueName(new ResourceLocation(multiblock)) != null)
                            h.assertTrue(!formCancelled(actor.player, multiblock) && formCancelled(other.player, multiblock),
                                    "the hammer agrees about " + multiblock);
                    h.assertTrue(service.abandonResearch(dropped).succeeded() && allowed(actor.player).equals(before)
                            && service.isActive(machine.idea()), machine.name + " is taken back, its idea stays");

                    var run = service.startResearch(id(machine.name)).orElseThrow();
                    deskTask(h, service, run, machine);
                    h.assertTrue(service.advanceStage(run, machine.stage).succeeded() && !service.requirementsMet(run)
                            && allowed(actor.player).equals(lent), machine.name + " goes on to its trial with the machine still lent");
                    machine.machines.keySet().forEach(result -> learn(service, result));
                    h.assertTrue(allowed(actor.player).equals(lent), machine.name + " keeps its machines");
                }
            }
        });
    }

    /** Each 0.6 effect becomes its own result, and material already paid gives the idea. */
    @GameTest(template = "empty", batch = "machine_content")
    public static void oldProgressCarriesOver(GameTestHelper h) throws IOException {
        withContent(h, LEGACY, () -> {
            for (var machine : MACHINES) for (var old : machine.legacy.entrySet()) {
                var name = old.getKey();
                for (var nonce : old.getValue().keySet())
                    h.assertTrue(FHResearch.getResearch(name).getEffects().stream().anyMatch(e -> nonce.equals(e.getNonce())), "effect exists " + nonce);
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
                        var got = new HashMap<>(machine.machines);
                        got.keySet().removeIf(result -> !service.isActive(KnowledgeKey.result(id(result))));
                        h.assertTrue(got.keySet().equals(expected) && allowed(actor.player).equals(Set.copyOf(got.values())),
                                name + " " + step + " keeps " + expected + ", got " + got);
                        boolean whole = expected.equals(machine.machines.keySet());
                        h.assertTrue(whole || service.isActive(machine.idea()), name + " " + step + " gives the idea");
                        h.assertTrue(service.state().research().isEmpty(), name + " " + step + " starts nothing by itself");
                    }
                }
            }
        });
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
        h.runAfterDelay(15, () -> {
            var hot = ObservationSampling.block(actor.player, master);
            h.assertTrue(lit(h, master) && "active".equals(text(hot, "context.heating")) && temperature(hot) > temperature(cold) + 1,
                    "a fed heater is lit and warms the air: " + temperature(cold) + " to " + temperature(hot));
            try {
                judge(h, cold, hot);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        h.runAfterDelay(45, () -> h.assertTrue(heat.getHeat() < 4 && lit(h, master), "a short gap in the supply does not make it flicker"));
        h.runAfterDelay(90, () -> {
            var after = ObservationSampling.block(actor.player, master);
            h.assertTrue(!lit(h, master) && "idle".equals(text(after, "context.heating")), "without heat it goes dark");
            actor.close();
            h.succeed();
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
        withContent(h, LEGACY, () -> {
            for (var second : wrong.entrySet()) h.assertTrue(!trial(h, heater, cold, second.getValue()), "refuses " + second.getKey());
            h.assertTrue(!trial(h, heater, hot, hot) && trial(h, heater, cold, hot), "accepts only the same heater cold and hot");
        });
    }

    /** Whether the study's evidence task accepts these two notes. */
    private static boolean trial(GameTestHelper h, Machine machine, Observation first, Observation second) {
        var service = TwrKnowledgeFixtures.service(new KnowledgeState());
        machine.needs.forEach(need -> learn(service, need));
        var run = service.startResearch(id(machine.name)).orElseThrow();
        deskTask(h, service, run, machine);
        h.assertTrue(service.advanceStage(run, machine.stage).succeeded(), "on to the trial");
        service.produce(KnowledgeElement.observation(first), SOURCE);
        service.produce(KnowledgeElement.observation(second), SOURCE);
        return service.submitEvidence(run, "before_and_after").succeeded() && service.requirementsMet(run);
    }
}
