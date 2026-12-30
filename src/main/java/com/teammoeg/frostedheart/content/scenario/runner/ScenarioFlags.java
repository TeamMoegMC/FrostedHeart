package com.teammoeg.frostedheart.content.scenario.runner;

import java.lang.ref.WeakReference;
import com.teammoeg.frostedheart.content.scenario.objectives.TeamObjectives;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;
import com.teammoeg.frostedheart.content.scenario.trigger.PlayerTriggers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** Resolve writes against the executing act, including explicit personal writes from a team story. */
public final class ScenarioFlags {
    private final ActScenarioContext context;
    private boolean restored;

    ScenarioFlags(ActScenarioContext context) { this.context = context; }

    private CompoundTag child(CompoundTag parent, String key) {
        if (!parent.contains(key, 10)) parent.put(key, new CompoundTag());
        return parent.getCompound(key);
    }

    public void set(String name, boolean enabled, int actId) {
        set(name, enabled, actId, false);
    }

    void set(String name, boolean enabled, int actId, boolean personal) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Missing flag name");
        var owner = context.conductor().getById(actId);
        var root = (personal ? context.getVarData() : owner.variables(context).global()).getExecutionData();
        var flags = child(root, "flags");
        var team = root == context.getVarData().getExecutionData() ? null : context.conductor().objectives.teamVariables();
        var states = child(root, "$flagState");
        boolean changed = !flags.contains(name) || flags.getBoolean(name) != enabled;
        if (changed) {
            flags.putBoolean(name, enabled);
            if (team == null && context.conductor().objectives.teamVariables() != null)
                context.conductor().objectives.teamVariables().personalFlagChanged(name);
            states.put(name, new CompoundTag());
        } else if (team == null || !enabled) return;
        var state = child(states, name);
        if (team != null) {
            // The flag is shared, but each reader executing @flag may be waiting for its own callback.
            String reader = context.player().getStringUUID();
            if (state.contains(reader)) return;
            state = child(state, reader);
        }
        if (owner.name.isAct()) {
            state.putString("chapter", owner.name.chapter());
            state.putString("act", owner.name.act());
        }
        publish(name, enabled, owner, state, team);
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
            if (owner != null) publish(name, true, owner, state, null);
        }
    }

    /** Only restore callbacks actually armed by this reader, after the player's team is bound. */
    public void bindTeam(TeamObjectives team) {
        PlayerTriggers.clearTeamSubscriptions((ServerPlayer) context.player());
        if (team == null) return;
        var flags = team.flags();
        for (String name : flags.getAllKeys()) {
            if (!flags.getBoolean(name)) continue;
            var state = team.flagState().getCompound(name).getCompound(context.player().getStringUUID());
            if (!state.contains("act")) continue;
            var owner = context.conductor().acts.get(new ActNamespace(state.getString("chapter"), state.getString("act")));
            if (owner != null) publish(name, true, owner, state, team);
        }
    }

    private void publish(String name, boolean enabled, Act owner, CompoundTag state, TeamObjectives team) {
        var target = new WeakReference<>(owner);
        var done = child(state, "done");
        PlayerTriggers.flagChanged((ServerPlayer) context.player(), team, name, enabled, done.getAllKeys(), definition -> {
            var act = target.get();
            if (act == null) return;
            done.putBoolean(definition.id().toString(), true);
            act.queue(new ExecuteTarget(definition.scene(), definition.label()));
        });
    }
}
