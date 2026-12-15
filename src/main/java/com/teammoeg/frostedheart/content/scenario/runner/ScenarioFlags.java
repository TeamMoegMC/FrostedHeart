package com.teammoeg.frostedheart.content.scenario.runner;

import java.lang.ref.WeakReference;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;
import com.teammoeg.frostedheart.content.scenario.trigger.PlayerTriggers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** Player flags are persistent; trigger subscriptions are reconstructed once per connection. */
public final class ScenarioFlags {
    private final ActScenarioContext context;
    private boolean restored;

    ScenarioFlags(ActScenarioContext context) { this.context = context; }

    private CompoundTag child(CompoundTag parent, String key) {
        if (!parent.contains(key, 10)) parent.put(key, new CompoundTag());
        return parent.getCompound(key);
    }

    public void set(String name, boolean enabled, int actId) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Missing flag name");
        var root = context.getVarData().getExecutionData();
        var flags = child(root, "flags");
        if (flags.contains(name) && flags.getBoolean(name) == enabled) return;
        flags.putBoolean(name, enabled);
        var owner = context.conductor().getById(actId);
        var state = new CompoundTag();
        if (owner.name.isAct()) {
            state.putString("chapter", owner.name.chapter());
            state.putString("act", owner.name.act());
        }
        child(root, "$flagState").put(name, state);
        publish(name, enabled, owner, state);
    }

    void reset() { restored = false; }

    void restore() {
        if (restored) return;
        restored = true;
        var root = context.getVarData().getExecutionData();
        var flags = root.getCompound("flags");
        for (String name : flags.getAllKeys()) {
            if (!flags.getBoolean(name)) continue;
            var state = child(child(root, "$flagState"), name);
            Act owner = state.contains("act") ? context.conductor().acts.get(
                    new ActNamespace(state.getString("chapter"), state.getString("act"))) : context.conductor().getById(0);
            if (owner != null) publish(name, true, owner, state);
        }
    }

    private void publish(String name, boolean enabled, Act owner, CompoundTag state) {
        var target = new WeakReference<>(owner);
        var done = child(state, "done");
        PlayerTriggers.flagChanged((ServerPlayer) context.player(), name, enabled, done.getAllKeys(), definition -> {
            var act = target.get();
            if (act == null) return;
            done.putBoolean(definition.id().toString(), true);
            act.queue(new ExecuteTarget(definition.scene(), definition.label()));
        });
    }
}
