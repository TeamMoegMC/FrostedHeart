package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.kscript.ScriptException;
import com.teammoeg.chorda.kscript.ScriptValues;
import net.minecraft.nbt.*;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.function.Supplier;

/** Capacity and atomic updates for the PLC's single persistent KScript value. */
final class PlcFlash {
    private static final int LIMIT = 1024;

    private PlcFlash() {}

    /** A standalone string has the full UTF-8 payload budget. Containers include their binary NBT structure. */
    static boolean fits(Tag value) {
        if (value instanceof NumericTag) return true;
        if (value instanceof StringTag string) {
            String text = string.getAsString();
            return text.length() <= LIMIT && text.getBytes(StandardCharsets.UTF_8).length <= LIMIT;
        }
        if (!isData(value, 1)) return false;
        try {
            var out = new DataOutputStream(OutputStream.nullOutputStream());
            value.write(out);
            return out.size() <= LIMIT;
        } catch (IOException invalid) {
            return false;
        }
    }

    /** Closures depend on a program, and oversized nested strings can be truncated by the NBT writer. */
    private static boolean isData(Tag value, int depth) {
        if (depth > 128) return false; // Same nesting limit as ScriptMemory, including the global binding.
        if (value instanceof CompoundTag object) {
            if (ScriptValues.type(object).equals("function")) return false;
            for (String key : object.getAllKeys())
                if (key.length() > LIMIT || !isData(object.get(key), depth + 1)) return false;
            return true;
        }
        if (value instanceof ListTag list) {
            if (list.size() > LIMIT) return false;
            for (Tag item : list) if (!isData(item, depth + 1)) return false;
            return true;
        }
        return value instanceof NumericTag || value instanceof StringTag s && s.getAsString().length() <= LIMIT;
    }

    /** Test identity, since ordinary KScript assignments copy containers but function arguments alias them. */
    static boolean contains(Tag root, Tag target) {
        if (!(target instanceof CompoundTag || target instanceof ListTag)) return false;
        if (root == target) return true;
        if (root instanceof CompoundTag obj) {
            for (String key : obj.getAllKeys()) if (contains(obj.get(key), target)) return true;
        } else if (root instanceof ListTag list) {
            for (Tag item : list) if (contains(item, target)) return true;
        }
        return false;
    }

    /** Only the first modified container needs a shallow backup. Keep references held by suspended calls. */
    private static Runnable undo(Tag target) {
        if (target instanceof ListTag list) {
            var before = List.copyOf(list);
            return () -> {
                list.clear();
                list.addAll(before);
            };
        }
        var object = (CompoundTag) target;
        var before = new HashMap<String, Tag>();
        for (String key : object.getAllKeys()) before.put(key, object.get(key));
        return () -> {
            object.getAllKeys().clear();
            before.forEach(object::put);
        };
    }

    /** Roll back in-place edits before the next expression can observe an over-capacity value. */
    static Tag edit(Tag root, Tag target, Supplier<Tag> change) {
        Runnable restore = undo(target);
        try {
            Tag result = change.get();
            if (fits(root)) return result;
        } catch (ScriptException ex) {
            // A sparse array expansion may hit the VM's allocation guard before we can measure the NBT.
            if (!ex.key.equals("memory")) {
                restore.run();
                throw ex;
            }
        }
        restore.run();
        return ScriptValues.nil();
    }
}
