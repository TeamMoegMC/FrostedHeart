package com.teammoeg.chorda.kscript;

import com.teammoeg.chorda.math.evaluator.IEnvironment;
import net.minecraft.nbt.*;
import java.util.List;

/** Host bindings. A plain NBT store is enough for standalone scripts. */
@FunctionalInterface
public interface ScriptEnvironment extends IEnvironment {
    CompoundTag getExecutionData();

    /** Estimated live byte budget. Zero leaves the host unrestricted. */
    default int variableMemoryLimit() { return 0; }

    /** Optional runtime bindings shared by scripts on the same host, never written to NBT. */
    default java.util.Map<String, Tag> functions() { return null; }

    default Tag resolve(String name) { return getExecutionData().get(name); }
    default Tag property(Tag parent, String key) { return ScriptValues.read(parent, key); }

    /** Function parameters can refer to host-owned containers. Respect host write limits through aliases too. */
    default void assignProperty(Tag parent, List<String> keys, Tag value) {
        ScriptExpression.assign(parent, keys, value, variableMemoryLimit());
    }

    /** Dispatch only methods explicitly exposed by the host. The receiver is the original script value. */
    default Tag callMethod(Tag receiver, String name, List<Tag> args) {
        if (receiver instanceof NumericTag n) return ScriptNumbers.format(n.getAsDouble(), name, args);
        if (receiver instanceof StringTag s) return ScriptStrings.call(s.getAsString(), name, args, variableMemoryLimit());
        if (receiver instanceof ListTag list) return ScriptArrays.call(list, name, args, variableMemoryLimit());
        throw new ScriptException("receiver_method", name, ScriptValues.type(receiver));
    }

    default Tag call(String name, List<Tag> args) {
        throw new ScriptException("function", name);
    }
    @Override default double get(String name) { return ScriptValues.number(resolve(name)); }
    @Override default Double getOptional(String name) { return resolve(name) == null ? null : get(name); }
    @Override default void set(String name, double value) { getExecutionData().putDouble(name, value); }
}
