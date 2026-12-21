package com.teammoeg.chorda.kscript;

import java.util.IdentityHashMap;
import net.minecraft.nbt.*;

/** Logical live bytes. Charge containers by value (as copied by assignment), lexical scopes by identity. */
final class ScriptMemory {
    private final int limit;
    private long used;
    private final IdentityHashMap<ScriptProgram.Scope, Boolean> scopes = new IdentityHashMap<>();

    ScriptMemory(int limit) { this.limit = limit; }

    void charge(long bytes) {
        used += bytes;
        if (used > limit)
            throw new IllegalArgumentException("变量内存超过 " + limit / 1024 + " KiB");
    }

    void check(ScriptProgram.Frame frame) {
        used = 0;
        scopes.clear();
        value(frame.globals, 0);
        for (; frame != null; frame = frame.caller) {
            charge(320L + 64L * (frame.cursors.size() + frame.evaluated.size()));
            scope(frame.scope, 0);
            value(frame.value, 0);
            for (var cursor : frame.cursors.values()) value(cursor.source(), 0);
            for (Tag operand : frame.evaluated.values()) value(operand, 0);
        }
    }

    private void scope(ScriptProgram.Scope scope, int depth) {
        for (; scope != null && scopes.put(scope, true) == null; scope = scope.parent()) {
            charge(96);
            for (var entry : scope.bindings().entrySet()) {
                charge(80L + 2L * entry.getKey().length());
                value(entry.getValue(), depth + 1);
            }
        }
    }

    void value(Tag tag, int depth) {
        if (tag == null) return;
        if (depth > 128) throw new IllegalArgumentException("变量嵌套超过 128 层");
        if (tag instanceof ScriptProgram.Function fn) {
            charge(96);
            scope(fn.captured, depth);
        }
        if (tag instanceof CompoundTag compound) {
            charge(80);
            for (String key : compound.getAllKeys()) {
                charge(80L + 2L * key.length());
                value(compound.get(key), depth + 1);
            }
        } else if (tag instanceof ListTag list) {
            charge(48L + 8L * list.size());
            for (int i = 0; i < list.size(); i++) value(list.get(i), depth + 1);
        } else if (tag instanceof StringTag string) {
            charge(48L + 2L * string.getAsString().length());
        } else charge(tag.sizeInBytes());
    }

    // Even a hole requires a list slot and an empty compound.
    static void checkLength(int limit, int length) {
        if (48L + 88L * length > limit)
            throw new IllegalArgumentException("变量内存超过 " + limit / 1024 + " KiB");
    }

    static void copies(int limit, Tag value, int count) {
        if (limit <= 0 || count <= 0) return;
        var memory = new ScriptMemory(limit);
        memory.value(value, 0);
        memory.charge(memory.used * (count - 1L));
    }
}
