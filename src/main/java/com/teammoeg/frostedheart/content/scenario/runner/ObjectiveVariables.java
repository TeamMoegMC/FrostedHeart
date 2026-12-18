package com.teammoeg.frostedheart.content.scenario.runner;

import com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Per-executor view of a task. Only the backing NBT is shared, never the current player's bindings. */
public final class ObjectiveVariables extends DirectScenarioVariables {
    private final ObjectiveManager manager;
    private final IScenarioVaribles globals;
    private final ObjectiveVariables personal;

    public ObjectiveVariables(ObjectiveManager manager, IScenarioVaribles globals, ObjectiveVariables personal) {
        this.manager = manager;
        this.globals = globals;
        this.personal = personal == null ? this : personal;
    }

    @Override public IScenarioVaribles global() { return globals; }
    @Override public Tag resolve(String name) {
        return switch (name) {
            case "personal" -> personal();
            case "personalTask" -> personalTask();
            case "flags" -> isTeam() ? flags() : evalPath(name);
            default -> super.resolve(name);
        };
    }

    @Override public Tag property(Tag parent, String key) {
        if (parent == globals.getExecutionData() && key.equals("flags")) return flags();
        return super.property(parent, key);
    }

    boolean isTeam() { return this != personal; }
    public CompoundTag personalTask() { return personal.getExecutionData(); }
    CompoundTag personal() { return personal.global().getExecutionData(); }
    int flagCount(String name) { return manager.flagCount(name); }
    CompoundTag flags() {
        var flags = globals.getExecutionData().getCompound("flags");
        return this == personal ? manager.effectiveFlags(flags) : flags;
    }
}
