package com.teammoeg.frostedheart.content.scenario.objectives;

import java.util.*;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.runner.*;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;
import com.teammoeg.frostedheart.content.scenario.trigger.PlayerTriggers;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import static com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveRegistry.*;

/** Per-player graph state. Only eligible objectives and visible rows enter the client snapshot. */
public final class ObjectiveManager {
    private final ScenarioConductor conductor;
    private CompoundTag data = new CompoundTag();
    private final Map<String, Instance> running = new LinkedHashMap<>();
    private Map<String, Definition> registry;
    private CompoundTag last;
    private boolean interacted;
    private int syncTicks;
    private boolean debug, showAll;

    public boolean setDebug(ServerPlayer player, boolean enabled) {
        if (enabled && !player.hasPermissions(2)) return false;
        debug = enabled;
        showAll = false;
        running.values().forEach(task -> task.buttons.clear());
        last = null;
        return true;
    }

    public void debugAction(ServerPlayer player, String id, String action) {
        if (!debug || !player.hasPermissions(2)) return;
        if ("all".equals(action) || "visible".equals(action)) {
            showAll = action.equals("all");
            running.values().forEach(task -> task.buttons.clear());
            last = null;
            return;
        }
        var task = running.get(id);
        if (task == null || task.state.contains("pending") || task.state.contains("result")) return;
        boolean locked = !task.state.contains("stage");
        if (locked && !showAll) return;
        var stage = locked ? task.def.stages().get(task.def.initial()) : task.stage();
        if (stage == null) return;
        for (Edge edge : stage.edges()) {
            if (!action.equals(task.buttons.get(edge.id())) || (!edge.visible() && !showAll)) continue;
            if (locked) {
                task.enter(task.def.initial());
                task.origin(player);
            }
            var info = task.progress(edge.id());
            if (info.getBoolean("consumed") || info.getBoolean("hit")) return;
            info.putBoolean("hit", true);
            task.start(edge);
            last = null;
            return;
        }
    }

    public ObjectiveManager(ScenarioConductor conductor) { this.conductor = conductor; }
    public void interact() { interacted = true; }
    public CompoundTag save() { return data.copy(); }
    public void load(CompoundTag saved) {
        data = saved.copy();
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
        if (registry != definitions) {
            registry = definitions;
            running.clear();
            definitions.forEach((id, def) -> running.put(id, new Instance(def, child(data, id))));
        }
        for (var instance : running.values()) instance.tick(player);
        interacted = false;
    }

    private static CompoundTag child(CompoundTag parent, String key) {
        if (!parent.contains(key, Tag.TAG_COMPOUND)) parent.put(key, new CompoundTag());
        return parent.getCompound(key);
    }

    public void action(String id, String action) {
        var task = running.get(id);
        if (task == null || !task.state.contains("stage")) return;
        if ("track".equals(action) && !task.state.contains("result")) {
            boolean tracked = task.state.getBoolean("tracked");
            if (tracked || running.values().stream().filter(t -> t.state.getBoolean("tracked")).count() < 3)
                task.state.putBoolean("tracked", !tracked);
        } else if ("archive".equals(action) && task.state.contains("result"))
            task.state.putBoolean("archived", !task.state.getBoolean("archived"));
        last = null;
    }

    /** Script overrides are committed immediately, before another foreground act can start. */
    public void finish(ScenarioThread thread, String next) {
        for (var instance : running.values()) {
            if (instance.state.contains("pending") && conductor.objective(instance.def.id()) == thread) {
                if (next != null && !next.startsWith("$") && !instance.def.stages().containsKey(next))
                    throw new IllegalArgumentException("Unknown objective stage " + next);
                thread.getCallStack().clear();
                thread.stop();
                instance.finish(next);
                return;
            }
        }
        throw new IllegalStateException("No objective transition for this script");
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

    private static void describe(CompoundTag line, PlayerTriggers.Condition condition, CompoundTag state) {
        if (!(condition instanceof PlayerTriggers.Described info)) return;
        line.putString("icon", info.icon());
        line.putString("type", info.type());
        line.putString("target", info.target());
        if (!line.contains("name")) line.putString("name", info.caption());
        if (!(info.test() instanceof PlayerTriggers.Group group)) return;
        if (line.getString("progress").isBlank())
            line.putString("progress", state.getInt("count") + "/" + group.required());
        ListTag children = new ListTag();
        for (int i = 0; i < group.children().size(); i++) {
            CompoundTag child = new CompoundTag();
            var progress = state.getCompound("child" + i);
            child.putBoolean("done", progress.getBoolean("hit"));
            describe(child, group.children().get(i), progress);
            children.add(child);
        }
        line.put("children", children);
    }

    public CompoundTag snapshot(ServerPlayer player) {
        var result = new CompoundTag();
        boolean admin = debug && player.hasPermissions(2);
        boolean all = admin && showAll;
        if (admin) result.putBoolean("$debug", all);
        for (var task : running.values()) {
            boolean locked = !task.state.contains("stage");
            if (locked && !all) continue;
            var row = new CompoundTag();
            row.putString("name", task.def.name());
            row.putString("category", task.def.category());
            row.putString("icon", task.def.icon());
            row.putString("description", task.def.description());
            row.putString("hint", task.state.contains("hint") ? task.state.getString("hint") : task.def.hint());
            row.putString("status", locked ? "locked" : task.state.contains("result") ? task.state.getString("result")
                    : task.state.contains("pending") ? "scripting" : "active");
            row.putBoolean("tracked", task.state.getBoolean("tracked"));
            row.putBoolean("archived", task.state.getBoolean("archived"));
            Stage stage = locked ? task.def.stages().get(task.def.initial()) : task.stage();
            if (stage != null) {
                row.putString("stage", stage.description());
                ListTag lines = new ListTag();
                for (Edge edge : stage.edges()) {
                    if (!edge.visible() && !all) continue;
                    var line = new CompoundTag();
                    var progress = locked ? new CompoundTag() : task.progress(edge.id());
                    line.putString("name", edge.name());
                    line.putBoolean("done", progress.getBoolean("consumed") || progress.getBoolean("hit"));
                    if (admin && !line.getBoolean("done") && !task.state.contains("pending") && !task.state.contains("result"))
                        line.putString("button", task.buttons.computeIfAbsent(edge.id(), key -> UUID.randomUUID().toString()));
                    int elapsed = locked ? 0 : task.elapsed();
                    String text = edge.progress().replace("{ticks}", Integer.toString(elapsed))
                            .replace("{seconds}", Integer.toString(elapsed / 20))
                            .replace("{count}", Integer.toString(progress.getInt("count")))
                            .replace("{required}", Integer.toString(edge.condition() instanceof PlayerTriggers.Described d && d.test() instanceof PlayerTriggers.Group group ? group.required() : progress.getInt("required")));
                    if (text.contains("{distance}")) text = text.replace("{distance}",
                            String.format(Locale.ROOT, "%.1f", locked ? 0.0 : task.origin(player).distanceTo(player.position())));
                    line.putString("progress", text);
                    describe(line, edge.condition(), progress);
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
        final CompoundTag state;
        final Map<String, PlayerTriggers.Condition> bound = new HashMap<>();
        Instance(Definition def, CompoundTag state) {
            this.def = def;
            this.state = state;
        }
        Stage stage() { return def.stages().get(state.getString("stage")); }
        CompoundTag progress(String key) { return child(child(state, "progress"), key); }
        int elapsed() { return state.getInt("elapsed"); }

        Vec3 origin(ServerPlayer player) {
            if (!state.contains("x")) {
                state.putDouble("x", player.getX());
                state.putDouble("y", player.getY());
                state.putDouble("z", player.getZ());
            }
            return new Vec3(state.getDouble("x"),state.getDouble("y"),state.getDouble("z"));
        }

        void enter(String stage) {
            buttons.clear();
            state.putString("stage", stage);
            state.remove("progress");
            state.remove("x");
            state.putInt("elapsed", 0);
            bound.clear();
        }

        void tick(ServerPlayer player) {
            if (state.contains("result")) return;
            if (state.contains("pending")) {
                var act = conductor.objective(def.id());
                if (act.idle()) finish(act.scriptFailed() ? "$fail" : null);
                return;
            }
            state.putInt("elapsed", elapsed() + 1);
            var sample = new PlayerTriggers.Sample(player, origin(player), elapsed(), interacted,
                    conductor.getContext().getVarData().getExecutionData().getCompound("flags"));
            if (!state.contains("stage")) {
                if (bound.computeIfAbsent("", key -> def.visible().bind(progress(key))).matches(sample)) {
                    enter(def.initial());
                    origin(player);
                }
                return;
            }
            Stage stage = stage();
            if (stage == null) return;
            Edge winner = null;
            for (Edge edge : stage.edges()) {
                var info = progress(edge.id());
                if (info.getBoolean("consumed")) continue;
                if (!info.getBoolean("hit") && bound.computeIfAbsent(edge.id(),
                        key -> edge.condition().bind(info)).matches(sample)) info.putBoolean("hit", true);
                if (winner == null && info.getBoolean("hit")) winner = edge;
            }
            if (winner != null) start(winner);
        }

        void start(Edge winner) {
            buttons.clear();
            state.putString("pending", winner.id());
            state.putString("next", winner.next());
            state.putBoolean("once", winner.once());
            if (winner.script().isBlank()) {
                finish(null);
                return;
            }
            String[] target = winner.script().split("#", 2);
            String label = target.length == 2 ? target[1] : null;
            var act = conductor.objective(def.id());
            var script = conductor.getContext().loadScenario(target[0]);
            if (label != null && !script.labels().containsKey(label)) label = "*" + label;
            if (script.pieces().isEmpty() || label != null && !script.labels().containsKey(label)) {
                FHMain.LOGGER.error("Missing objective script {}", winner.script());
                finish("$fail");
                return;
            }
            act.setScenario(script);
            act.jump(conductor.getContext(), new ExecuteTarget(target[0], label));
        }

        void finish(String override) {
            String key = state.getString("pending");
            String next = override == null ? state.getString("next") : override;
            state.remove("pending");
            state.remove("next");
            switch (next) {
                case "$complete", "$fail" -> {
                    state.putString("result", next.equals("$complete") ? "completed" : "failed");
                    state.remove("tracked");
                }
                case "$reset" -> enter(state.getString("stage"));
                case "$resume" -> {
                    if (state.getBoolean("once")) progress(key).putBoolean("consumed", true);
                    else {
                        child(state, "progress").remove(key);
                        bound.remove(key);
                    }
                }
                default -> enter(next);
            }
        }
    }
}
