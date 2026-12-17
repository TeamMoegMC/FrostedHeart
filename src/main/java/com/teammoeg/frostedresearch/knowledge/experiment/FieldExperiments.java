package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskContainer;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.ResearchRuns;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.RigStep;
import com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket;
import com.teammoeg.frostedresearch.knowledge.network.FieldUpdatePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side notebook registration, device dispatch and lamp readings. Only a
 * live, matching lever edge can start a measurement. Idle devices need no polling.
 */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public final class FieldExperiments {
    private static final FieldDevices<CircuitTrial> DEVICES = new FieldDevices<>();
    private static final Set<CircuitTrial> MEASURING = new HashSet<>();
    private static final String RUN = "field_run", ROLE = "field_role";
    private FieldExperiments() {}

    private static TeamExperimentData data(TeamDataHolder team) {
        return team.getData(FRSpecialDataTypes.EXPERIMENTS);
    }

    /** Rebuild missing entries after a reload or a team merge without replaying the opening tip. */
    public static void restore(TeamDataHolder team, KnowledgeService service) {
        var saved = data(team);
        for (var run : service.state().research().values()) {
            if (!service.runActive(run)) continue;
            var trial = saved.circuits.get(run.id());
            if (trial == null) {
                enter(team, service, run.id(), false);
            } else if (!trial.done() && open(service, trial) != null) {
                trial.devices.forEach((role, pos) -> DEVICES.add(trial.dimension, pos, trial, role));
                if (trial.staffSession != null && saved.runs().stream().noneMatch(batch -> batch.session.equals(trial.staffSession))) {
                    trial.staffSession = null;
                    trial.manual = false;
                    saved.changed();
                }
            }
        }
    }

    /** Carry measured work into an explicitly merged team. A table authorization belongs to the original town. */
    public static void merge(TeamDataHolder team, TeamDataHolder source) {
        var target = data(team);
        data(source).circuits.forEach((run, trial) -> {
            if (target.circuits.putIfAbsent(run, trial.forTeam(team.getId())) == null) target.changed();
        });
    }

    /** Called on entry, including a field task reached from an earlier stage. */
    public static void enter(TeamDataHolder team, KnowledgeService service, UUID run) {
        enter(team, service, run, true);
    }

    private static void enter(TeamDataHolder team, KnowledgeService service, UUID run, boolean announce) {
        var history = service.state().research().get(run);
        for (var task : service.requirements(history)) {
            if (task.circuit().isEmpty() || service.requirementMet(history, task)) continue;
            if (data(team).circuits.containsKey(run)) continue;
            var binding = new ResearchSampleBinding(team.getId(), run, task.id(), CircuitQuestion.ID);
            var trial = new CircuitTrial(binding);
            data(team).circuits.put(run, trial);
            data(team).changed();
            if (announce) tip(team, trial);
        }
    }

    private static RigStep.Redstone open(KnowledgeService service, CircuitTrial trial) {
        return service.experimentBatchRequirement(trial.binding.run(), trial.binding.requirement())
                .flatMap(ProjectRequirement::circuit).orElse(null);
    }

    /** Share the same current step and history with the journal and the notebook. */
    public static CompoundTag view(TeamDataHolder team, KnowledgeService service) {
        var result = new CompoundTag();
        for (var trial : data(team).circuits.values()) {
            var run = service.state().research().get(trial.binding.run());
            if (run == null) continue;
            var project = KnowledgeDefinitions.current().projects().get(run.project());
            if (project == null) continue;
            var task = open(service, trial);
            var tag = trial.view();
            tag.putString("title", project.title());
            var copies = ResearchRuns.project(service.state(), run.project());
            tag.putInt("run_number", copies.indexOf(run) + 1);
            tag.putInt("run_copies", copies.size());
            boolean active = task != null && !trial.done();
            tag.putBoolean("active", active);
            if (trial.pending != null) tag.putBoolean("measuring", true);
            if (active) tag.putInt("deadline", task.deadlines().get(trial.question - 1));
            result.put(run.id().toString(), tag);
        }
        return result;
    }

    private static void publish(TeamDataHolder team) {
        data(team).changed();
        FieldUpdatePacket packet = null;
        for (var player : team.getOnlineMembers()) {
            if (player.connection == null || player instanceof FakePlayer) continue;
            if (packet == null) packet = new FieldUpdatePacket(view(team, KnowledgeService.forTeam(team, player.level().getGameTime())));
            FRNetwork.INSTANCE.sendPlayer(player, packet);
        }
    }

    private static void tip(TeamDataHolder team, CircuitTrial trial) {
        String key = "field.frostedresearch.q" + trial.question;
        var packet = new ExperimentSiteTipPacket("field/" + trial.binding.run(),
                List.of(Component.translatable(key + ".title"), Component.translatable(key + ".tip")),
                new ItemStack(FRContents.Items.EXPERIMENT_NOTEBOOK.get()));
        for (var player : team.getOnlineMembers())
            if (player.connection != null && !(player instanceof FakePlayer)) FRNetwork.INSTANCE.sendPlayer(player, packet);
    }

    /** Abandoned work is discarded. Finalized work keeps only the bounded report, without live device links. */
    public static void close(TeamDataHolder team, UUID run, boolean abandon) {
        var trials = data(team).circuits;
        var trial = trials.get(run);
        if (trial == null) return;
        detach(trial);
        trial.staffSession = null;
        trial.manual = false;
        if (abandon) trials.remove(run);
        data(team).changed();
    }

    private static void detach(CircuitTrial trial) {
        MEASURING.remove(trial);
        trial.pending = null;
        trial.edge = null;
        trial.devices.values().forEach(pos -> DEVICES.remove(trial.dimension, pos, trial));
        trial.devices.clear();
        trial.dimension = null;
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        DEVICES.clear();
        MEASURING.clear();
        if (CTeamDataManager.INSTANCE != null)
            CTeamDataManager.INSTANCE.forAllData(FRSpecialDataTypes.EXPERIMENTS, (data, team) ->
                    data.circuits.values().forEach(trial -> trial.devices.forEach((role, pos) ->
                            DEVICES.add(trial.dimension, pos, trial, role))));
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        DEVICES.clear();
        MEASURING.clear();
    }

    private static CircuitTrial selected(TeamDataHolder team, String run) {
        if (team == null || run.isEmpty()) return null;
        UUID id;
        try { id = UUID.fromString(run); } catch (IllegalArgumentException ignored) { return null; }
        var trial = data(team).circuits.get(id);
        return trial == null || trial.done() || open(KnowledgeService.forTeam(team, 0), trial) == null ? null : trial;
    }

    /** Coordinates are never taken from this packet. Block use supplies the actual clicked position. */
    public static void action(ServerPlayer player, FieldActionPacket packet) {
        var team = CTeamDataManager.get(player);
        var trial = selected(team, packet.run());
        if (trial == null || trial.question != packet.question()) return;
        if (packet.action() == FieldActionPacket.Action.RETRY) {
            if (!(player.containerMenu instanceof DrawDeskContainer desk) || !desk.stillValid(player)) return;
            if (trial.staffed()) { message(player, "staffed"); return; }
            MEASURING.remove(trial);
            trial.restart();
            publish(team);
            message(player, "retry");
            return;
        }
        var stack = player.getItemInHand(packet.hand());
        if (!stack.is(FRContents.Items.EXPERIMENT_NOTEBOOK.get())) return;
        String role = packet.role();
        if (!role.isEmpty() && !trial.needs(role)) return;
        if (packet.action() == FieldActionPacket.Action.REMOVE) {
            if (trial.staffed()) { message(player, "staffed"); return; }
            if (!trial.devices.containsKey(role)) return;
            remove(team, trial, role);
            role = "";
        }
        stack.getOrCreateTag().putString(RUN, packet.run());
        stack.getOrCreateTag().putString(ROLE, role);
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
    }

    /** Assign the next suitable role, or explicitly replace the one selected in the notebook. */
    public static void register(ServerPlayer player, ItemStack stack, BlockPos clicked) {
        var team = CTeamDataManager.get(player);
        var tag = stack.getTag();
        var trial = tag == null ? null : selected(team, tag.getString(RUN));
        if (trial == null) { message(player, "select"); return; }
        if (trial.staffed()) { message(player, "staffed"); return; }
        var level = player.serverLevel();
        if (trial.dimension != null && trial.dimension != level.dimension()) { message(player, "dimension"); return; }
        var state = level.getBlockState(clicked);
        if (!state.is(Blocks.LEVER) && !state.is(Blocks.REDSTONE_LAMP)) { message(player, "unsuitable"); return; }
        String role = tag.getString(ROLE);
        if (role.isEmpty()) {
            role = CircuitTrial.ROLES.stream().filter(trial::needs).filter(r -> !trial.devices.containsKey(r))
                    .filter(r -> r.equals("lamp") == state.is(Blocks.REDSTONE_LAMP)).findFirst().orElse("");
            if (role.isEmpty()) { message(player, "replace"); return; }
        }
        if (!trial.needs(role) || role.equals("lamp") != state.is(Blocks.REDSTONE_LAMP)) {
            message(player, "choose", role(trial, role));
            return;
        }
        if (trial.devices.containsValue(clicked)) { message(player, "duplicate"); return; }
        var old = trial.devices.put(role, clicked.immutable());
        if (old != null) DEVICES.remove(trial.dimension, old, trial);
        trial.dimension = level.dimension();
        DEVICES.add(trial.dimension, clicked, trial, role);
        MEASURING.remove(trial);
        trial.restart();
        tag.remove(ROLE);
        player.getInventory().setChanged();
        publish(team);
        if (trial.ready()) message(player, "ready");
        else message(player, "registered", role(trial, role));
    }

    private static void remove(TeamDataHolder team, CircuitTrial trial, String role) {
        DEVICES.remove(trial.dimension, trial.devices.remove(role), trial);
        if (trial.devices.isEmpty()) trial.dimension = null;
        MEASURING.remove(trial);
        trial.restart();
        publish(team);
    }

    /** Take a before-image at the vanilla block-state write, before wire updates can light the lamp. */
    public static void changed(ServerLevel level, BlockPos pos, BlockState old, BlockState next) {
        for (var entry : DEVICES.at(level.dimension(), pos)) {
            var trial = entry.experiment();
            if (!next.is(old.getBlock())) {
                var team = CTeamDataManager.INSTANCE.get(trial.binding.team());
                if (team != null) remove(team, trial, entry.role());
            } else if (old.is(Blocks.LEVER) && !old.getValue(LeverBlock.POWERED).equals(next.getValue(LeverBlock.POWERED))) {
                var inputs = read(level, trial);
                if (inputs == null) { trial.edge = null; continue; }
                int bit = entry.role().equals("a") ? 1 : 2;
                trial.edge = new CircuitTrial.Edge(level.getGameTime(), pos.immutable(), inputs.mask ^ bit, inputs.lit);
            }
        }
    }

    private record Inputs(int mask, boolean lit) {}

    /** No chunk tickets. A stopped or unloaded circuit can never satisfy a hold. */
    private static Inputs read(ServerLevel level, CircuitTrial trial) {
        if (!trial.ready()) return null;
        int mask = 0;
        boolean lit = false;
        for (var entry : trial.devices.entrySet()) {
            var pos = entry.getValue();
            if (!level.isPositionEntityTicking(pos)) return null;
            var state = level.getBlockState(pos);
            if (entry.getKey().equals("lamp")) {
                if (!state.is(Blocks.REDSTONE_LAMP)) return null;
                lit = state.getValue(RedstoneLampBlock.LIT);
            } else {
                if (!state.is(Blocks.LEVER)) return null;
                if (state.getValue(LeverBlock.POWERED)) mask |= entry.getKey().equals("a") ? 1 : 2;
            }
        }
        return new Inputs(mask, lit);
    }

    /** A real vanilla use emits its game event after the lever, wire and immediate lamp updates. */
    @SubscribeEvent(receiveCanceled = true)
    public static void used(VanillaGameEvent event) {
        if (event.getVanillaEvent() != GameEvent.BLOCK_ACTIVATE && event.getVanillaEvent() != GameEvent.BLOCK_DEACTIVATE
                || !(event.getLevel() instanceof ServerLevel level) || !(event.getCause() instanceof ServerPlayer player)
                || player.isSpectator() || player instanceof FakePlayer) return;
        var pos = BlockPos.containing(event.getEventPosition());
        for (var entry : DEVICES.at(level.dimension(), pos)) {
            var trial = entry.experiment();
            if (entry.role().equals("lamp")) continue;
            var team = CTeamDataManager.get(player);
            if (team == null || !trial.binding.team().equals(team.getId())) continue;
            if (trial.staffed()) { message(player, "staffed"); continue; }
            if (!trial.ready()) { message(player, "incomplete"); continue; }
            begin(level, team, trial, pos, player);
        }
    }

    /** Manual and delegated operation enter here after an actual LeverBlock change. */
    private static void begin(ServerLevel level, TeamDataHolder team, CircuitTrial trial, BlockPos pos, ServerPlayer player) {
        long now = level.getGameTime();
        var edge = trial.edge;
        trial.edge = null;
        if (trial.pending != null || now < trial.settleUntil) {
            interrupt(team, trial, now);
            trial.settleUntil = now + 2;
            message(player, "interrupted");
            return;
        }
        var signal = read(level, trial);
        if (signal == null || edge == null) { message(player, "unloaded"); return; }
        if (edge.tick() != now || !pos.equals(edge.lever()) || Integer.bitCount(edge.before() ^ signal.mask) != 1) return;
        var task = open(KnowledgeService.forTeam(team, now), trial);
        if (task == null) return;
        trial.pending = new CircuitTrial.Measurement(trial.rule(), edge, signal.mask,
                task.deadlines().get(trial.question - 1), player == null ? null : player.getUUID(),
                player == null ? "" : player.getGameProfile().getName());
        MEASURING.add(trial);
        message(player, "measuring");
        sample(level, team, trial, signal, player);
        if (player != null && trial.pending != null) {
            var packet = FieldUpdatePacket.measuring(trial.binding.run());
            for (var member : team.getOnlineMembers())
                if (member.connection != null && !(member instanceof FakePlayer)) FRNetwork.INSTANCE.sendPlayer(member, packet);
        }
    }

    static void interrupt(TeamDataHolder team, CircuitTrial trial, long now) {
        if (trial.pending == null) return;
        MEASURING.remove(trial);
        trial.finish(CircuitTrial.Outcome.INTERRUPTED, (int)(now - trial.pending.tick));
        publish(team);
    }

    /** One sample per server tick, only for the few trials currently waiting for the lamp. */
    public static void tick(MinecraftServer server) {
        if (MEASURING.isEmpty()) return;
        for (var trial : List.copyOf(MEASURING)) {
            var team = CTeamDataManager.INSTANCE.get(trial.binding.team());
            var level = server.getLevel(trial.dimension);
            if (team == null || data(team).circuits.get(trial.binding.run()) != trial) {
                detach(trial);
                continue;
            }
            var now = server.overworld().getGameTime();
            var current = trial.pending;
            var player = current.player == null ? null : server.getPlayerList().getPlayer(current.player);
            var inputs = level == null ? null : read(level, trial);
            if (inputs == null || inputs.mask != current.after) {
                interrupt(team, trial, now);
                message(player, inputs == null ? "unloaded" : "interrupted");
            } else if (now > current.tick) sample(level, team, trial, inputs, player);
        }
    }

    private static void sample(ServerLevel level, TeamDataHolder team, CircuitTrial trial, Inputs inputs, ServerPlayer player) {
        var reading = trial.pending;
        int elapsed = (int)(level.getGameTime() - reading.tick);
        var result = reading.sample(elapsed, inputs.lit);
        if (result == null) return;
        MEASURING.remove(trial);
        var service = KnowledgeService.forTeam(team, level.getGameTime());
        if (open(service, trial) == null) {
            trial.pending = null;
            return;
        }
        int question = trial.question;
        trial.finish(result, elapsed);
        if (trial.done()) {
            complete(service, trial);
            detach(trial);
            ExperimentRunClock.finishCircuit(level, team, trial);
            message(player, "done");
        } else if (question != trial.question) {
            tip(team, trial);
            message(player, "next" + trial.question);
        } else if (result == CircuitTrial.Outcome.PASS) {
            int total = trial.rule().combinations(), count = Integer.bitCount(trial.verified);
            if (count + 1 == total) {
                int missing = Integer.numberOfTrailingZeros(~trial.verified);
                message(player, "missing", input(question, missing), count, total);
            } else message(player, inputs.lit ? "on" : "off", count, total);
        } else if (result == CircuitTrial.Outcome.TIMEOUT) {
            message(player, reading.expected ? "late_on" : "late_off", reading.limit / 2);
        } else if (result == CircuitTrial.Outcome.UNSTABLE) {
            message(player, reading.expected ? "unstable_on" : "unstable_off", input(question, reading.after));
        } else {
            message(player, reading.initial ? "before_off" : "before_on", input(question, reading.before));
        }
        publish(team);
    }

    private static void complete(KnowledgeService service, CircuitTrial trial) {
        var run = trial.binding.run();
        var stage = service.state().research().get(run).stageState().current();
        if (service.recordObservationTask(run, trial.binding.requirement()).succeeded())
            service.advanceStage(run, stage);
    }

    private static Component role(CircuitTrial trial, String name) {
        return Component.translatable("field.frostedresearch.role." + (name.equals("a") && trial.question == 1 ? "single" : name));
    }

    private static Component input(int question, int mask) {
        return Component.translatable("field.frostedresearch.input." + (question == 1 ? "single." : "pair.") + mask);
    }

    private static void message(ServerPlayer player, String key, Object... arguments) {
        if (player != null && player.connection != null)
            player.displayClientMessage(Component.translatable("field.frostedresearch.message." + key, arguments), true);
    }

    static CircuitTrial trial(TeamDataHolder team, ExperimentRun run) {
        var trial = data(team).circuits.get(run.run);
        return trial != null && run.requirement.equals(trial.binding.requirement()) ? trial : null;
    }

    static void shortfalls(TeamDataHolder team, CircuitTrial trial, Map<net.minecraft.world.item.Item, Integer> items) {
        if (!trial.shortfalls.equals(items)) {
            trial.shortfalls = items;
            publish(team);
        }
    }

    /** One authorized table can operate this run at a time. Never give staff the player's field positions. */
    static boolean take(TeamDataHolder team, ExperimentRun run, boolean manual, long now) {
        var trial = trial(team, run);
        if (trial == null || trial.done() || trial.staffSession != null && !run.session.equals(trial.staffSession)) return false;
        if (run.session.equals(trial.staffSession) && manual == trial.manual) return true;
        interrupt(team, trial, now);
        trial.manual = manual;
        trial.shortfalls = Map.of();
        trial.staffSession = run.session;
        publish(team);
        return true;
    }

    static void release(TeamDataHolder team, ExperimentRun run, long now) {
        var trial = trial(team, run);
        if (trial == null || !run.session.equals(trial.staffSession)) return;
        interrupt(team, trial, now);
        trial.staffSession = null;
        trial.shortfalls = Map.of();
        trial.manual = false;
        publish(team);
    }

    /** Switching operators preserves the round only when exactly the same endpoints are used. */
    static void connect(ServerLevel level, TeamDataHolder team, CircuitTrial trial, Map<String, BlockPos> devices) {
        if (trial.dimension == level.dimension() && trial.devices.equals(devices)) return;
        boolean replacement = trial.devices.entrySet().stream().anyMatch(e -> !e.getValue().equals(devices.get(e.getKey())))
                || trial.dimension != level.dimension();
        detach(trial);
        if (replacement) trial.restart();
        trial.devices.putAll(devices);
        trial.dimension = level.dimension();
        devices.forEach((role, pos) -> DEVICES.add(level.dimension(), pos, trial, role));
        publish(team);
    }

    /** Use the same single-switch suggestion as a player taking over the current round. */
    static boolean operate(ServerLevel level, TeamDataHolder team, CircuitTrial trial) {
        var inputs = read(level, trial);
        if (inputs == null || !trial.staffed()) return false;
        if (trial.pending != null) return true;
        String lever = trial.rule().nextLever(inputs.mask, trial.verified);
        var pos = trial.devices.get(lever);
        ((LeverBlock)Blocks.LEVER).pull(level.getBlockState(pos), level, pos);
        begin(level, team, trial, pos, null);
        return true;
    }
}
