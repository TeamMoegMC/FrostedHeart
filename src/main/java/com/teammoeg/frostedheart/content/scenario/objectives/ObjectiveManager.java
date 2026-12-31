package com.teammoeg.frostedheart.content.scenario.objectives;

import java.util.*;
import com.teammoeg.chorda.CompatModule;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.content.scenario.npc.NpcOrigin;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.runner.*;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;
import com.teammoeg.frostedheart.content.scenario.trigger.PlayerTriggers;
import com.teammoeg.frostedheart.content.scenario.trigger.QuestConditions;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import static com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveRegistry.*;

/** Per-player graph state. Only eligible objectives and visible rows enter the client snapshot. */
public final class ObjectiveManager {
    private final ScenarioConductor conductor;
    private CompoundTag data = new CompoundTag();
    private final Map<String, Instance> running = new TreeMap<>();
    private final Set<String> stories = new LinkedHashSet<>();
    private Instance tracked;
    private Instance newlyVisible;
    private String interactionOwner;
    private Map<String, Definition> registry;
    private CompoundTag last;
    private boolean interacted;
    private int syncTicks;
    private boolean debug, showAll;
    private TeamObjectives team;
    private int teamGeneration;
    private boolean teamInteraction;
    private List<NpcOrigin> blockHits = List.of(), teamBlockHits = List.of();

    private ServerPlayer player() { return (ServerPlayer) conductor.getContext().player(); }
    private String member() { return player().getStringUUID(); }

    public boolean setDebug(ServerPlayer player, boolean enabled) {
        if (enabled && !player.hasPermissions(2)) return false;
        debug = enabled;
        showAll = false;
        running.values().forEach(task -> task.buttons.clear());
        last = null;
        return true;
    }

    /** Apply a journal action only while its originating stage and debug view are current. */
    public void debugAction(ServerPlayer player, String id, String action) {
        if (!debug || !player.hasPermissions(2)) return;
        if ("all".equals(action) || "visible".equals(action)) {
            showAll = action.equals("all");
            running.values().forEach(task -> task.buttons.clear());
            last = null;
            return;
        }
        var task = running.get(id);
        if (task == null) return;
        if (action.equals(task.buttons.get("reset")) && !(task == tracked && pending(id))) {
            if (task.def.team()) {
                if (task.state.contains("pending")) return;
                team.reset(id);
                registry = null;
                return;
            }
            if (task == tracked) select(null, player);
            stories.remove(id);
            var act = conductor.acts.get(ActNamespace.objective(id));
            if (act != null) act.resetObjective(conductor.getContext());
            var fresh = new CompoundTag();
            if (task.state.contains("inbox")) fresh.put("inbox", task.state.getCompound("inbox"));
            data.put(id, fresh);
            running.put(id, new Instance(task.def, fresh));
            last = null;
            return;
        }
        if (task.state.contains("result") || task.state.contains("pending")) return;
        boolean locked = !task.state.contains("stage");
        if (locked && !showAll) return;
        var stage = locked ? task.def.stages().get(task.def.initial()) : task.stage();
        if (stage == null) return;
        for (Edge edge : stage.edges()) {
            if (!edge.visible() && !showAll) continue;
            if (!locked && action.equals(task.buttons.get("reset/" + edge.id()))) {
                task.resetTrigger(edge.id(), player);
                last = null;
                return;
            }
            if (!action.equals(task.buttons.get("force/" + edge.id()))) continue;
            if (locked) {
                task.enter(task.def.initial());
                task.origin(player);
            }
            var info = task.progress(edge.id());
            if (info.getBoolean("consumed") || info.getBoolean("hit")) return;
            if (!task.def.team() && !edge.script().isBlank() && !data.contains("$return") && !focused())
                select(task, player);
            task.markHit(info);
            if (!task.def.team()) task.start(edge);
            else task.state.putString("force", edge.id());
            last = null;
            return;
        }
    }

    public ObjectiveManager(ScenarioConductor conductor) { this.conductor = conductor; }

    /** Resolve the current binding on each access so switching teams never leaves an old writable view. */
    public ObjectiveVariables variables(String id, ObjectiveVariables personal) {
        var task = running.get(id);
        if (task == null || !task.def.team()) return personal;
        if (task.shared == null || task.shared.personalTask() != personal.getExecutionData()) {
            task.shared = new ObjectiveVariables(this, team.globals, personal);
            task.shared.load(child(task.state, "locals"));
        }
        return task.shared;
    }

    public int flagCount(String name) { return team == null ? 0 : team.flagCount(player(), name); }

    public TeamObjectives teamVariables() { return team; }

    /** Reading a player's effective flags must never copy team truth into their saved personal data. */
    public CompoundTag effectiveFlags(CompoundTag personal) {
        if (team == null || team.flags().isEmpty()) return personal;
        var effective = personal.copy();
        var shared = team.flags();
        for (String name : shared.getAllKeys())
            if (shared.getBoolean(name) || !effective.contains(name)) effective.putBoolean(name, shared.getBoolean(name));
        return effective;
    }

    /** Retire even the last online participant without discarding a server shutdown checkpoint. */
    public void leaveTeamPlayback(ServerPlayer player) {
        if (team == null) return;
        team.forgetOffline(player.getUUID());
        if (player.serverLevel().getServer().isRunning()) team.leave(player.getStringUUID());
    }
    /** Only the winning edge supplies a location. Other tasks and later clicks cannot replace it. */
    public NpcOrigin npcOrigin(String id) {
        var task = running.get(id);
        if (task == null || !task.state.contains("pending")) return null;
        var progress = task.state.getCompound("progress").getCompound(task.state.getString("pending"));
        return NpcOrigin.load(progress);
    }

    public void interact() { interact(null); }

    public void interact(NpcOrigin hit) {
        interacted = true;
        if (hit != null) {
            if (blockHits.isEmpty()) blockHits = new ArrayList<>();
            if (!blockHits.contains(hit)) blockHits.add(hit);
        }
        interactionOwner = tracked == null ? null : tracked.def.id();
    }

    /** Pending stories include both the one being read and those waiting for tracking. */
    public boolean pending(String id) { return data.getCompound(id).contains("pending"); }

    public CompoundTag save() {
        var saved = data.copy();
        if (!stories.isEmpty()) {
            var order = new ListTag();
            for (String id : stories) order.add(StringTag.valueOf(id));
            saved.put("$stories", order);
        }
        return saved;
    }
    public void load(CompoundTag saved) {
        data = saved.copy();
        team = null;
        teamInteraction = false;
        teamBlockHits = blockHits = List.of();
        tracked = null;
        interactionOwner = null;
        interacted = false;
        stories.clear();
        for (Tag id : data.getList("$stories", Tag.TAG_STRING))
            if (pending(id.getAsString())) stories.add(id.getAsString());
        data.remove("$stories");
        debug = showAll = false;
        registry = null;
        last = null;
        running.clear();
    }

    public void tick(ServerPlayer player) {
        if (debug && !player.hasPermissions(2)) setDebug(player, false);
        advance(player, ObjectiveRegistry.all());
        if (syncTicks++ % 10 == 0 || last == null) {
            var current = snapshot(player);
            if (!current.equals(last)) {
                FHNetwork.INSTANCE.sendPlayer(player, new ObjectivePackets.Snapshot(current));
                last = current;
            }
        }
    }

    public void advance(ServerPlayer player, Map<String, Definition> definitions) {
        var holder = definitions.isEmpty() ? null : CTeamDataManager.get(player);
        var context = holder == null ? null : holder.getData(FHSpecialDataTypes.TEAM_OBJECTIVES);
        if (registry != definitions || team != context || team != null && teamGeneration != team.generation) {
            if (tracked != null && (team != context && tracked.def.team() || !definitions.containsKey(tracked.def.id())))
                select(null, player);
            boolean changedTeam = team != context;
            team = context;
            if (team != null) {
                teamGeneration = team.generation;
                team.forgetOffline(player.getUUID());
            }
            registry = definitions;
            running.clear();
            tracked = null;
            definitions.forEach((id, def) -> {
                if (def.team() && team == null) return;
                var local = child(data, id);
                var state = def.team() ? team.state(id) : local;
                String scope = def.team() ? holder.getId() + "/" + state.getString("resetId") : "";
                if (!scope.equals(local.getString("scope"))) {
                    discardStory(id);
                    local = new CompoundTag();
                    data.put(id, local);
                    if (def.team()) local.putString("scope", scope);
                }
                running.put(id, new Instance(def, state));
            });
            for (var task : running.values()) {
                if (task.def.team() && task.local.contains("pending") && !task.participating()) cancelStory(task.def.id());
                if (task.local.contains("pending")) stories.add(task.def.id());
                if (!task.local.getBoolean("tracked")) continue;
                if (tracked == null && task.available()) tracked = task;
                else task.local.remove("tracked");
            }
            applyFocus();
            if (changedTeam) ((ActScenarioContext) conductor.getContext()).flags.bindTeam(team);
            reconcileQuests(player);
            if (data.contains("$return") && (tracked == null || tracked.def.team() && !tracked.participating()))
                continuePersonal();
            last = null;
        }
        newlyVisible = null;
        for (var instance : running.values()) if (!instance.def.team()) instance.tick(player);
        teamInteraction = interacted;
        teamBlockHits = blockHits;
        blockHits = List.of();
        interacted = false;
        interactionOwner = null;
        // Only an unlock in this pass may fill an empty tracker. Loading an existing stage is not an unlock.
        if (tracked == null && newlyVisible != null && newlyVisible.trackable() && !data.contains("$return"))
            select(newlyVisible, player);
        if (focused() || team == null || team.nextAvailable(registry).isEmpty()) continuePersonal();
    }

    /** FTBQ can finish while a player is offline, or before the client has enabled scripts. */
    private void reconcileQuests(ServerPlayer player) {
        if (!CompatModule.isFTBQLoaded()) return;
        for (var task : running.values()) {
            String quest = task.def.ftbQuest();
            if (!quest.isBlank() && !task.state.contains("result") && QuestConditions.completed(player, quest))
                forceComplete(task.def.id());
        }
    }

    /** One FTBQ quest may be bound to multiple objectives, including still hidden ones. */
    public void questCompleted(long questId) {
        for (var task : running.values()) {
            String code = task.def.ftbQuest();
            if (!code.isBlank() && QuestConditions.questId(code) == questId) forceComplete(task.def.id());
        }
    }

    /**
     * Commit the result immediately, replacing the displaced script with optional cleanup.
     * @return true only for a new completion, so duplicate callbacks never enqueue cleanup twice
     */
    public boolean forceComplete(String id) {
        Instance task = running.get(id);
        if (task == null || task.state.contains("result")) return false;
        var state = task.state;
        if (!state.contains("stage")) task.enter(task.def.initial());
        state.putString("result", "completed");
        task.deposit(task.def.rewards());
        state.remove("pending");
        state.remove("script");
        state.remove("next");
        state.remove("force");
        Set<String> participants = new LinkedHashSet<>();
        if (task.def.team()) {
            team.remove(id);
            for (var online : player().serverLevel().getServer().getPlayerList().getPlayers()) {
                var runner = FHScenario.getNullable(online);
                if (runner == null || runner.objectives.team != team) continue;
                if (runner.objectives.canRead(task.def)) participants.add(online.getStringUUID());
                runner.objectives.cancelStory(id);
            }
        } else cancelStory(id);
        if (!task.def.fallback().isBlank() && (!task.def.team() || !participants.isEmpty())) {
            state.putString("pending", "$fallback");
            state.putString("script", task.def.fallback());
            state.putString("next", "$complete");
            if (task.def.team()) team.enqueue(id, participants);
            else {
                stories.add(id);
                conductor.objective(id).setStatus(RunStatus.PAUSED);
            }
        }
        return true;
    }

    private void cancelStory(String id) {
        var task = running.get(id);
        if (task == null) return;
        if (task == tracked) {
            tracked = null;
            task.local.remove("tracked");
            interactionOwner = null;
        }
        if (task.def.team()) task.local.remove("pending");
        cancelPersonal(id);
        task.buttons.clear();
        stories.remove(id);
        var act = conductor.acts.get(ActNamespace.objective(id));
        if (act != null) {
            conductor.pauseObjective(id);
            act.cancelObjective();
        }
        last = null;
    }

    /** A focused story retains the foreground. Other personal fallbacks keep their saved FIFO position. */
    private void continuePersonal() {
        if (focused()) {
            if (!tracked.def.team() && tracked.fallback()) tracked.resumeStory();
            return;
        }
        for (String id : stories) {
            var task = running.get(id);
            if (task == null || task.def.team() || !task.fallback()) continue;
            rememberTracking();
            if (tracked != task) select(task, player());
            else task.resumeStory();
            return;
        }
        if (data.contains("$return")) restoreTracking();
    }

    private void discardStory(String id) {
        cancelPersonal(id);
        stories.remove(id);
        data.getCompound(id).remove("pending");
        var act = conductor.acts.get(ActNamespace.objective(id));
        if (act != null) {
            conductor.pauseObjective(id);
            act.resetObjective(conductor.getContext());
        }
    }

    /** Sample all ready players once per server tick, grouped by the actual Chorda team component. */
    public static void tickTeams(List<ServerPlayer> players) {
        var groups = new IdentityHashMap<TeamObjectives, Map<String, ObjectiveManager>>();
        for (var player : players) {
            var runner = FHScenario.getNullable(player);
            if (runner == null) continue;
            var manager = runner.objectives;
            if (manager.team == null || manager.registry != ObjectiveRegistry.all()) continue;
            groups.computeIfAbsent(manager.team, key -> new LinkedHashMap<>()).put(player.getStringUUID(), manager);
        }
        for (var group : groups.values()) group.values().iterator().next().advanceTeam(group);
    }

    private boolean focused() {
        return tracked != null && tracked.focused();
    }

    /** A reader already enrolled before focus was enabled must not hold up a later vote or completion. */
    private void applyFocus() {
        if (team != null && focused()) team.leaveExcept(member(), tracked.def.id());
    }

    /** Filter the audience only. Quest progress and stage conditions still belong to the entire team. */
    private boolean canRead(Definition def) {
        if (focused() && !tracked.def.id().equals(def.id())) return false;
        return def.participantFlag().isBlank() || conductor.getContext().getVarData().getExecutionData()
                .getCompound("flags").getBoolean(def.participantFlag());
    }

    /** Hold the team objective across stages, even between scripts. A previously focused task wins. */
    private void joinForcedTeam(Instance task) {
        if (tracked != task) {
            if (!canRead(task.def)) return;
            rememberTracking();
            if (tracked != null && tracked.def.team() && tracked.participating()) cancelStory(tracked.def.id());
            select(task, player());
        }
        if (!task.state.contains("round")) return;
        var round = task.round();
        if (!round.getCompound("members").contains(member()) && canRead(task.def)) {
            TeamObjectives.join(round, member());
            last = null;
        }
    }

    private void rememberTracking() {
        if (!data.contains("$return")) data.putString("$return", tracked == null ? "" : tracked.def.id());
    }

    private void advanceTeam(Map<String, ObjectiveManager> online) {
        team.retainOnline(online.keySet());
        for (var task : running.values()) {
            if (!task.def.team()) continue;
            String id = task.def.id();
            if (task.state.contains("result") && !task.fallback()) continue;
            boolean locked = !task.state.contains("stage");
            Edge winner = null;
            if (!task.state.contains("pending")) {
                task.state.putInt("elapsed", task.elapsed() + 1);
                for (var manager : online.values()) {
                    // Hits are shared; the last evaluation sees every hit and resolves priority in definition order.
                    winner = manager.running.get(id).evaluate(manager.player());
                    if (locked && task.state.contains("stage")) break;
                }
            }
            if (task.def.forceFocus() && task.state.contains("stage"))
                for (var manager : online.values()) manager.joinForcedTeam(manager.running.get(id));
            if (winner != null) {
                task.state.remove("force");
                task.start(winner);
                if (!winner.script().isBlank()) {
                    var readers = online.entrySet().stream().filter(entry -> entry.getValue().canRead(task.def))
                            .map(Map.Entry::getKey).toList();
                    if (readers.isEmpty()) task.commit(null);
                    else team.enqueue(id, readers);
                }
            }
            if (winner != null || locked && task.state.contains("stage")) invalidateTeam(online, id);
        }
        for (var manager : online.values()) {
            manager.teamInteraction = false;
            manager.teamBlockHits = List.of();
        }

        // A single FIFO owns the foreground. Never restore individual tracking between queued segments.
        String id;
        while (!(id = team.nextAvailable(registry)).isEmpty()) {
            var task = running.get(id);
            var round = task.round();
            var members = round.getCompound("members");
            int readers = 0;
            boolean ready = true;
            for (String key : members.getAllKeys()) {
                var manager = online.get(key);
                if (members.getBoolean(key)) continue;
                manager.playTeam(id);
                if (members.getBoolean(key)) continue;
                readers++;
                var act = manager.conductor.objective(id);
                if (!manager.choosing(act)) ready = false;
                else if (task.def.forceFocus() && manager.replayDecision(act, round)) ready = false;
                else if (!round.getString("event").equals(choiceKey(act))) ready = false;
            }
            if (readers != 0) {
                var target = TeamObjectives.poll(round, readers, ready, player().serverLevel().getGameTime());
                if (target != null) {
                    if (task.def.forceFocus()) TeamObjectives.recordDecision(round, target);
                    for (String key : members.getAllKeys()) {
                        if (members.getBoolean(key)) continue;
                        var manager = online.get(key);
                        var act = manager.conductor.objective(id);
                        act.followVote(manager.conductor.getContext(), target);
                        if (task.def.forceFocus()) manager.tracked.local.putInt("decisions", TeamObjectives.decisionCount(round));
                        manager.last = null;
                    }
                }
                return;
            }
            task.commit(round.contains("override") ? round.getString("override") : null);
            team.remove(id);
            invalidateTeam(online, id);
            for (var manager : online.values()) {
                manager.stories.remove(id);
                manager.data.getCompound(id).remove("pending");
                manager.data.getCompound(id).remove("decisions");
            }
        }
        for (var manager : online.values())
            if (manager.data.contains("$return")) manager.continuePersonal();
    }

    private static void invalidateTeam(Map<String, ObjectiveManager> online, String id) {
        for (var manager : online.values()) {
            var task = manager.running.get(id);
            task.buttons.clear();
            if (task == manager.tracked && task.state.contains("result")) {
                task.local.remove("tracked");
                manager.tracked = null;
            }
            manager.last = null;
        }
    }

    /** Late readers follow settled choices in order, even when a loop visits the same choice twice. */
    private boolean replayDecision(Act act, CompoundTag round) {
        int index = tracked.local.getInt("decisions");
        if (index >= TeamObjectives.decisionCount(round)) return false;
        act.followVote(conductor.getContext(), TeamObjectives.decision(round, index));
        tracked.local.putInt("decisions", index + 1);
        last = null;
        return true;
    }

    private void playTeam(String id) {
        var task = running.get(id);
        if (!task.participating()) {
            cancelPersonal(id);
            rememberTracking();
            task.local.remove("decisions");
            task.local.putString("pending", task.round().getString("id"));
            stories.add(id);
            var act = conductor.objective(id);
            act.cancelObjective();
            act.setStatus(RunStatus.PAUSED);
            last = null;
        }
        if (tracked != task) select(task, player());
        else task.resumeStory();
    }

    private void restoreTracking() {
        var previous = running.get(data.getString("$return"));
        data.remove("$return");
        select(previous != null && previous.trackable() ? previous : null, player());
        last = null;
    }

    /** Start an independent personal interpreter. Its parent remains a reader until the team script ends. */
    public void personal(ScenarioThread thread, String file, String label) {
        if (tracked == null || !tracked.def.team() || !tracked.participating()
                || conductor.objective(tracked.def.id()) != thread)
            throw new IllegalStateException("@personal requires a playing team objective");
        if (file == null || file.isBlank()) {
            if (label == null || label.isBlank()) throw new IllegalArgumentException("@personal requires s or l");
            file = thread.getScenario().name();
        }
        var context = conductor.getContext();
        var script = context.loadScenario(file);
        if (label != null && !script.labels().containsKey(label)) label = "*" + label;
        if (script.pieces().isEmpty() || label != null && !script.labels().containsKey(label))
            throw new IllegalArgumentException("Missing personal script " + file + "#" + label);
        var target = new ExecuteTarget(file, label);
        conductor.objective(tracked.def.id()).suspendForPersonal(context);
        tracked.local.putBoolean("personal", true);
        conductor.personal(tracked.def.id()).startPersonal(context, target);
        last = null;
    }

    private void cancelPersonal(String id) {
        if (!data.getCompound(id).getBoolean("personal")) return;
        data.getCompound(id).remove("personal");
        conductor.pauseObjective(id);
        conductor.personal(id).cancelObjective();
    }

    /** Only link choices on the currently playing team act participate in a ballot. */
    public boolean choosing(Act act) {
        return tracked != null && tracked.def.team() && tracked.participating()
                && conductor.objective(tracked.def.id()) == act && act.getStatus() == RunStatus.WAITCLIENT
                && !act.scene().getLinks().isEmpty();
    }

    private static String choiceKey(Act act) {
        return act.scene().choiceId != null ? act.scene().choiceId : act.getScenario().name() + "#" + act.getExecutePos();
    }

    /** Count the first click from each participant, keeping the script parked on the choice. */
    public boolean vote(Act act, ExecuteTarget target) {
        if (tracked == null || !tracked.def.team() || conductor.objective(tracked.def.id()) != act) return false;
        if (choosing(act)) {
            if (tracked.local.getInt("decisions") < TeamObjectives.decisionCount(tracked.round())) return true;
            TeamObjectives.vote(tracked.round(), member(), choiceKey(act), target);
            last = null;
        }
        return true;
    }

    /** Outside a team segment there is just one reader and no contention. */
    public boolean claim(ScenarioThread thread, String key) {
        if (tracked == null || !tracked.def.team() || conductor.objective(tracked.def.id()) != thread) return true;
        return tracked.participating() && TeamObjectives.claim(tracked.round(), key, member());
    }

    /** Only a tracked personal task owns player actions and its foreground script. */
    private void select(Instance next, ServerPlayer player) {
        if (tracked == next) return;
        interactionOwner = null;
        if (tracked != null) {
            tracked.local.remove("tracked");
            if (!tracked.def.team()) tracked.freezePosition(player);
            if (pending(tracked.def.id())) conductor.pauseObjective(tracked.def.id());
        }
        tracked = next;
        if (next != null) {
            next.local.putBoolean("tracked", true);
            applyFocus();
            if (!next.def.team()) next.resumePosition(player);
            next.resumeStory();
        }
        last = null;
    }

    private static CompoundTag child(CompoundTag parent, String key) {
        if (!parent.contains(key, Tag.TAG_COMPOUND)) parent.put(key, new CompoundTag());
        return parent.getCompound(key);
    }

    public void action(String id, String action) {
        var task = running.get(id);
        if (task == null) return;
        if ("claim".equals(action)) {
            if (ObjectiveRewards.pending(task.state, member())) {
                ObjectiveRewards.claim(task.state, player());
                last = null;
            }
            return;
        }
        if (!task.state.contains("stage")) return;
        if ("focus".equals(action) || "unfocus".equals(action)) {
            if (task.def.team() || task.def.forceFocus() || task.state.contains("result")) return;
            task.local.putBoolean("focus", "focus".equals(action));
            if (task == tracked) applyFocus();
        } else if ("track".equals(action) && task.trackable() && !trackingLocked(task)) {
            var next = task == tracked ? null : task;
            data.remove("$return");
            if (tracked != null && tracked.def.team() && (tracked.focused() || tracked.participating())) {
                team.leave(member());
                cancelStory(tracked.def.id());
            }
            select(next, player());
        } else if ("archive".equals(action) && task.state.contains("result") && !ObjectiveRewards.pending(task.state, member()))
            task.local.putBoolean("archived", !task.local.getBoolean("archived"));
        last = null;
    }

    /** A deliberate switch into or out of focus takes precedence over a temporary playback lock. */
    private boolean trackingLocked(Instance target) {
        return data.contains("$return") && !focused() && !target.focused();
    }

    /**
     * Settle the tracked story before another foreground act can start.
     * @param thread script that reached its end
     * @param next optional override of the destination saved when the trigger fired
     * @return false for scripts outside the tracked objective
     */
    public boolean finish(ScenarioThread thread, String next) {
        if (tracked == null || !tracked.state.contains("pending")
                || conductor.objective(tracked.def.id()) != thread) return false;
        if (next != null && !ObjectiveRegistry.DESTINATIONS.contains(next) && !tracked.def.stages().containsKey(next))
            throw new IllegalArgumentException("Unknown objective destination " + next);
        thread.getCallStack().clear();
        thread.stop();
        tracked.finish(next);
        return true;
    }

    public void hint(ScenarioThread thread, String text) {
        for (var instance : running.values()) {
            if (instance.state.contains("pending") && conductor.objective(instance.def.id()) == thread) {
                instance.state.putString("hint", Objects.requireNonNullElse(text, ""));
                last = null;
                return;
            }
        }
        throw new IllegalStateException("Hint requires an active scenario");
    }

    private static String seconds(int ticks) {
        return ticks % 20 == 0 ? Integer.toString(ticks / 20) : Double.toString(ticks / 20.0);
    }

    private static void describe(CompoundTag line, PlayerTriggers.Condition condition, CompoundTag state,
                                 int elapsed, double distance) {
        if (!(condition instanceof PlayerTriggers.Described info)) return;
        line.putString("icon", info.icon());
        line.putString("type", info.type());
        line.putString("target", info.target());
        if (!line.contains("name")) line.putString("name", info.caption());
        if (info.test() instanceof PlayerTriggers.Delay delay && line.getString("progress").isBlank()) {
            int ticks = Math.min(elapsed, delay.ticks());
            line.putString("progress", seconds(ticks) + "/" + seconds(delay.ticks()) + " s");
            line.remove("target");
        }
        String text = line.getString("progress");
        if (info.test() instanceof PlayerTriggers.Move move) {
            if (text.isBlank()) text = "{distance} m";
            double limit = move.distance();
            double current = line.getBoolean("done") ? limit : Math.min(distance, limit);
            String fraction = String.format(Locale.ROOT, "%.1f/%.1f", current, limit);
            line.putString("progress", text.replace("{distance}", fraction));
            line.remove("target");
        } else if (text.contains("{distance}")) {
            // A group can report displacement without a single movement target.
            line.putString("progress", text.replace("{distance}", String.format(Locale.ROOT, "%.1f", distance)));
        }
        if (!(info.test() instanceof PlayerTriggers.Group group)) return;
        if (line.getString("progress").isBlank())
            line.putString("progress", state.getInt("count") + "/" + group.required());
        ListTag children = new ListTag();
        for (int i = 0; i < group.children().size(); i++) {
            CompoundTag child = new CompoundTag();
            var progress = state.getCompound("child" + i);
            child.putBoolean("done", progress.getBoolean("hit"));
            describe(child, group.children().get(i), progress, elapsed, distance);
            children.add(child);
        }
        line.put("children", children);
    }

    public CompoundTag snapshot(ServerPlayer player) {
        var result = new CompoundTag();
        boolean admin = debug && player.hasPermissions(2);
        boolean all = admin && showAll;
        if (admin) result.putBoolean("$debug", all);
        var queue = new ListTag();
        for (String id : stories) if (running.containsKey(id)) queue.add(StringTag.valueOf(id));
        if (!queue.isEmpty()) result.put("$stories", queue);
        for (var task : running.values()) {
            boolean locked = !task.state.contains("stage");
            boolean pendingRewards = task.state.contains("inbox") && ObjectiveRewards.pending(task.state, member());
            if (locked && !all && !pendingRewards) continue;
            var row = new CompoundTag();
            if (pendingRewards) ObjectiveRewards.describe(task.state, member(), row);
            row.putString("name", task.def.name());
            row.putString("category", task.def.category());
            row.putString("icon", task.def.icon());
            if (!task.def.ftbQuest().isBlank() && CompatModule.isFTBQLoaded())
                row.putLong("ftbQuest", QuestConditions.questId(task.def.ftbQuest()));
            row.putString("description", task.def.description());
            row.putString("hint", task.state.contains("hint") ? task.state.getString("hint") : task.def.hint());
            row.putString("status", locked ? "locked" : task.state.contains("result") ? task.state.getString("result")
                    : task.state.contains("pending") ? task == tracked && pending(task.def.id()) ? "scripting" : "paused" : "active");
            row.putBoolean("tracked", task == tracked);
            if (task.focused()) row.putBoolean("focus", true);
            if (task.def.forceFocus()) row.putBoolean("forceFocus", true);
            row.putBoolean("archived", !pendingRewards && task.local.getBoolean("archived"));
            if (task.def.team()) {
                TeamObjectives.describe(row, task.round(), member(), player.serverLevel().getGameTime());
                if (task == tracked && task.participating() && choosing(conductor.objective(task.def.id())))
                    row.putBoolean("choosing", true);
            }
            if (trackingLocked(task)) row.putBoolean("teamPlayback", true);
            boolean editable = admin && !task.state.contains("pending");
            if (admin && (editable || !task.def.team() && task != tracked && !task.fallback()))
                row.putString("reset", task.button("reset"));
            Stage stage = locked ? all ? task.def.stages().get(task.def.initial()) : null : task.stage();
            if (stage != null) {
                row.putString("stage", stage.description());
                Vec3 position = task.def.team() || task == tracked ? player.position() : task.frozenPosition();
                var base = task.originTag(task.state, player, false);
                double stageDistance = position != null && base.contains("x")
                        ? task.readOrigin(base).distanceTo(position) : 0;
                ListTag lines = new ListTag();
                for (Edge edge : stage.edges()) {
                    if (!edge.visible() && !all) continue;
                    var line = new CompoundTag();
                    var progress = locked ? new CompoundTag() : task.progress(edge.id());
                    line.putString("name", edge.name());
                    line.putBoolean("done", progress.getBoolean("consumed") || progress.getBoolean("hit"));
                    if (editable && !task.state.contains("result")) {
                        if (!locked) line.putString("reset", task.button("reset/" + edge.id()));
                        if (!line.getBoolean("done")) line.putString("button", task.button("force/" + edge.id()));
                    }
                    int elapsed = locked ? 0 : task.triggerElapsed(progress);
                    String text = edge.progress().replace("{ticks}", Integer.toString(elapsed))
                            .replace("{seconds}", Integer.toString(elapsed / 20))
                            .replace("{count}", Integer.toString(progress.getInt("count")))
                            .replace("{required}", Integer.toString(edge.condition() instanceof PlayerTriggers.Described d && d.test() instanceof PlayerTriggers.Group group ? group.required() : progress.getInt("required")));
                    var origin = task.originTag(progress, player, false);
                    double distance = origin.contains("x") && position != null
                            ? task.readOrigin(origin).distanceTo(position) : stageDistance;
                    line.putString("progress", text);
                    describe(line, edge.condition(), progress, elapsed, distance);
                    if (!edge.icon().isBlank()) line.putString("icon", edge.icon());
                    lines.add(line);
                }
                row.put("lines", lines);
            }
            result.put(task.def.id(), row);
        }
        return result;
    }

    private final class Instance {
        // Only valid for this rendered stage. Discard on every transition or reload.
        final Map<String, String> buttons = new HashMap<>();
        final Definition def;
        ObjectiveVariables shared;
        final CompoundTag state;
        final CompoundTag local;
        final Map<String, PlayerTriggers.Condition> bound;
        Instance(Definition def, CompoundTag state) {
            this.def = def;
            this.state = state;
            this.local = def.team() ? child(data, def.id()) : state;
            this.bound = def.team() ? team.bindings(def.id(), registry) : new HashMap<>();
            // Existing entries keep their clock on reload. Newly added triggers start now.
            if (state.contains("stage") && !state.contains("result") && stage() != null) {
                var saved = child(state, "progress");
                for (Edge edge : stage().edges())
                    if (!saved.contains(edge.id())) restart(edge.id());
            }
        }
        boolean focused() { return def.forceFocus() || !def.team() && local.getBoolean("focus"); }
        boolean trackable() {
            return state.contains("stage") && !state.contains("result") && !local.getBoolean("archived");
        }

        /** A completed fallback may resume its script, but cannot be selected for tracking. */
        boolean available() { return fallback() || trackable(); }

        void deposit(ObjectiveRewards rewards) {
            rewards.deposit(state, player(), def.team());
            last = null;
        }
        boolean fallback() { return state.contains("result") && state.contains("pending"); }
        CompoundTag round() { return state.getCompound("round"); }
        boolean participating() {
            return round().getCompound("members").contains(member())
                    && local.getString("pending").equals(round().getString("id"));
        }
        Stage stage() { return def.stages().get(state.getString("stage")); }
        String button(String key) { return buttons.computeIfAbsent(key, k -> UUID.randomUUID().toString()); }
        CompoundTag progress(String key) { return child(child(state, "progress"), key); }
        int elapsed() { return state.getInt("elapsed"); }

        /** Evaluation and the journal use the same interval, frozen when the trigger fires. */
        int triggerElapsed(CompoundTag info) {
            int end = info.contains("hitAt") ? info.getInt("hitAt") : elapsed();
            return end - info.getInt("start");
        }

        void markHit(CompoundTag info) {
            info.putBoolean("hit", true);
            info.putInt("hitAt", elapsed());
            if (!info.contains(NpcOrigin.KEY) && player() != null) NpcOrigin.atPlayer(player()).save(info);
        }

        /** Re-arm one trigger without restarting other clocks in this stage. */
        CompoundTag restart(String key) {
            bound.remove(key);
            var fresh = new CompoundTag();
            fresh.putInt("start", elapsed());
            child(state, "progress").put(key, fresh);
            return fresh;
        }

        void resetTrigger(String key, ServerPlayer player) {
            buttons.clear();
            var info = restart(key);
            if (def.team()) info.put("origins", new CompoundTag());
            else if (this == tracked) setOrigin(info, player);
            else if (frozenPosition() != null) setOrigin(info, frozenPosition());
        }

        void setOrigin(CompoundTag tag, ServerPlayer player) {
            setOrigin(tag, player.position());
        }

        void setOrigin(CompoundTag tag, Vec3 pos) {
            tag.putDouble("x", pos.x);
            tag.putDouble("y", pos.y);
            tag.putDouble("z", pos.z);
        }

        void freezePosition(ServerPlayer player) {
            setOrigin(child(state, "pausedAt"), player);
        }

        Vec3 frozenPosition() {
            return state.contains("pausedAt") ? readOrigin(state.getCompound("pausedAt")) : null;
        }

        /** Translate origins by the untracked displacement, preserving movement earned before switching. */
        void resumePosition(ServerPlayer player) {
            Vec3 paused = frozenPosition();
            if (paused == null || !state.contains("x")) {
                setOrigin(state, player);
            } else {
                Vec3 offset = player.position().subtract(paused);
                setOrigin(state, readOrigin(state).add(offset));
                var progress = state.getCompound("progress");
                for (var id : progress.getAllKeys()) {
                    var info = progress.getCompound(id);
                    if (info.contains("x")) setOrigin(info, readOrigin(info).add(offset));
                }
            }
            state.remove("pausedAt");
        }

        CompoundTag originTag(CompoundTag root, ServerPlayer player, boolean create) {
            if (!def.team()) return root;
            return create ? child(child(root, "origins"), player.getStringUUID())
                    : root.getCompound("origins").getCompound(player.getStringUUID());
        }

        Vec3 origin(ServerPlayer player) {
            var origin = originTag(state, player, true);
            if (!origin.contains("x")) setOrigin(origin, player);
            return readOrigin(origin);
        }

        Vec3 readOrigin(CompoundTag tag) {
            return new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
        }

        void enter(String stage) {
            last = null;
            buttons.clear();
            state.putString("stage", stage);
            state.remove("progress");
            state.remove("pausedAt");
            state.remove("x");
            state.remove("origins");
            state.putInt("elapsed", 0);
            bound.clear();
        }

        void tick(ServerPlayer player) {
            if (state.contains("result")) return;
            if (state.contains("pending")) {
                if (this == tracked) resumeStory();
                return;
            }
            state.putInt("elapsed", elapsed() + 1);
            Edge winner = evaluate(player);
            if (winner != null) start(winner);
        }

        /** Sample a player without advancing the clock or committing a branch. */
        Edge evaluate(ServerPlayer player) {
            boolean locked = !state.contains("stage");
            boolean actions = def.team() || locked || this == tracked;
            var sample = new PlayerTriggers.Sample(player, actions ? origin(player) : player.position(), elapsed(),
                    def.team() ? teamInteraction : locked ? interacted : def.id().equals(interactionOwner),
                    conductor.getContext().getVarData().getExecutionData().getCompound("flags"), actions, team, def.team(), def.team() ? teamBlockHits : blockHits);
            if (locked) {
                if (bound.computeIfAbsent("", key -> def.visible().bind(progress(key))).matches(sample)) {
                    enter(def.initial());
                    if (!def.team() && newlyVisible == null) newlyVisible = this;
                }
                return null;
            }
            Stage stage = stage();
            if (stage == null) return null;
            Edge winner = null;
            for (Edge edge : stage.edges()) {
                var info = progress(edge.id());
                if (info.getBoolean("consumed")) continue;
                if (!info.getBoolean("hit")) {
                    var input = sample;
                    if (info.contains("start")) {
                        var origin = originTag(info, player, def.team() && info.contains("origins"));
                        if (def.team() && info.contains("origins") && !origin.contains("x")) setOrigin(origin, player);
                        var base = origin.contains("x") ? readOrigin(origin) : sample.origin();
                        input = new PlayerTriggers.Sample(player, base, triggerElapsed(info),
                                sample.interacted(), sample.flags(), actions, team, def.team(), sample.blockHits());
                    }
                    if (bound.computeIfAbsent(edge.id(), key -> edge.condition().bind(info)).matches(input))
                        markHit(info);
                }
                if (info.getBoolean("hit") && (winner == null || edge.id().equals(state.getString("force")))) winner = edge;
            }
            return winner;
        }

        void start(Edge winner) {
            buttons.clear();
            state.putString("pending", winner.id());
            state.putString("next", winner.next());
            state.putBoolean("once", winner.once());
            deposit(winner.rewards());
            if (winner.script().isBlank()) {
                finish(null);
                return;
            }
            state.putString("script", winner.script());
            if (def.team()) return;
            stories.add(def.id());
            last = null;
            var act = conductor.objective(def.id());
            act.stop();
            act.getCallStack().clear();
            if (this == tracked) launch(act, winner.script());
            else act.setStatus(RunStatus.PAUSED);
        }

        /** Queued entries start at their own file#label. Interrupted ones rebuild the last saved page. */
        void resumeStory() {
            if (!state.contains("pending")) return;
            if (def.team() && (!participating() || round().getCompound("members").getBoolean(member()))) return;
            var act = conductor.objective(def.id());
            if (def.team() && local.getBoolean("personal")) {
                var child = conductor.personal(def.id());
                if (child.getStatus() == RunStatus.PAUSED && !child.resumeObjective(conductor.getContext()))
                    child.cancelObjective();
                if (!child.idle()) return;
                local.remove("personal");
                if (child.scriptFailed()) {
                    act.stop();
                    finish("$fail");
                    return;
                }
            }
            if (act.idle()) {
                finish(act.scriptFailed() ? "$fail" : null);
                return;
            }
            if (act.getStatus() != RunStatus.PAUSED || act.resumeObjective(conductor.getContext())) return;
            String script = state.getString("script");
            if (script.isBlank() && stage() != null) {
                for (var edge : stage().edges())
                    if (edge.id().equals(state.getString("pending"))) script = edge.script();
            }
            act.stop();
            act.getCallStack().clear();
            if (script.isBlank()) finish(null);
            else launch(act, script);
        }

        void launch(Act act, String name) {
            String[] target = name.split("#", 2);
            String label = target.length == 2 ? target[1] : null;
            var script = conductor.getContext().loadScenario(target[0]);
            if (label != null && !script.labels().containsKey(label)) label = "*" + label;
            if (script.pieces().isEmpty() || label != null && !script.labels().containsKey(label)) {
                FHMain.LOGGER.error("Missing objective script {}", name);
                finish("$fail");
                return;
            }
            act.setScenario(script);
            act.jump(conductor.getContext(), new ExecuteTarget(target[0], label));
        }

        void finish(String override) {
            if (def.team() && state.contains("round")) {
                var round = round();
                if (override != null && (!round.contains("override") || "$fail".equals(override)))
                    round.putString("override", override);
                if (conductor.objective(def.id()).idle()) round.getCompound("members").putBoolean(member(), true);
                last = null;
                return;
            }
            commit(override);
        }

        void commit(String override) {
            last = null;
            boolean cleanup = fallback();
            String key = state.getString("pending");
            String next = override == null ? state.getString("next") : override;
            stories.remove(def.id());
            state.remove("pending");
            state.remove("script");
            state.remove("next");
            if (cleanup) {
                if (this == tracked) tracked = null;
                local.remove("tracked");
                return;
            }
            switch (next) {
                case "$complete", "$fail" -> {
                    state.putString("result", next.equals("$complete") ? "completed" : "failed");
                    if (!def.team() && this == tracked) tracked = null;
                    if (!def.team()) state.remove("tracked");
                    if ("$complete".equals(next)) {
                        deposit(def.rewards());
                        if (!def.ftbQuest().isBlank() && CompatModule.isFTBQLoaded())
                            QuestConditions.complete(player(), def.ftbQuest());
                    }
                }
                case "$reset" -> enter(state.getString("stage"));
                case "$resume" -> {
                    if (state.getBoolean("once")) progress(key).putBoolean("consumed", true);
                    else restart(key);
                }
                default -> enter(next);
            }
        }
    }
}
