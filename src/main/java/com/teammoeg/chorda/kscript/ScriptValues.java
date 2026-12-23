package com.teammoeg.chorda.kscript;

import java.util.StringJoiner;
import net.minecraft.nbt.*;

/** Native NBT for scalars and objects. Each list element has a uniform envelope for mixed arrays. */
public final class ScriptValues {
    private static final String NIL = "$fh:null", ITEM = "$fh:value";
    private ScriptValues() {}

    public static Tag nil() {
        var tag = new CompoundTag();
        tag.putByte(NIL, (byte) 1);
        return tag;
    }

    public static boolean empty(Tag tag) {
        return tag == null || tag instanceof CompoundTag obj && obj.size() == 1 && obj.contains(NIL);
    }

    public static String type(Tag tag) {
        if (empty(tag)) return "null";
        if (tag instanceof ScriptProgram.Function) return "function";
        if (tag instanceof NumericTag) return "number";
        if (tag instanceof StringTag) return "string";
        return tag instanceof CollectionTag<?> ? "array" : "object";
    }

    public static String text(Tag tag) {
        if (empty(tag)) return "null";
        if (tag instanceof ScriptProgram.Function) return "function";
        if (tag instanceof NumericTag n) {
            double d = n.getAsDouble();
            return d == (long)d ? Long.toString((long)d) : Double.toString(d);
        }
        if (tag instanceof CollectionTag<?> list) {
            var joined = new StringJoiner(",");
            for (Tag item : list) {
                Tag value = unwrap(item);
                joined.add(empty(value) ? "" : text(value));
            }
            return joined.toString();
        }
        return tag instanceof StringTag ? tag.getAsString() : "[object Object]";
    }

    public static double number(Tag tag) {
        if (empty(tag)) return 0;
        if (tag instanceof NumericTag n) return n.getAsDouble();
        String value = text(tag).strip();
        if (value.isEmpty()) return 0;
        try { return Double.parseDouble(value); }
        catch (NumberFormatException ignored) { return Double.NaN; }
    }

    static int int32(Tag tag) {
        double d = number(tag);
        return Double.isFinite(d) ? (int) (long) (d % 4294967296.0) : 0;
    }

    static boolean hole(Tag value) {
        return value instanceof CompoundTag box && box.isEmpty();
    }

    static boolean has(Tag parent, String key) {
        if (empty(parent)) throw new IllegalArgumentException("Cannot use in on null");
        if (parent instanceof CompoundTag obj) return obj.contains(key);
        if (!(parent instanceof CollectionTag<?> list)) throw new IllegalArgumentException("Expected object");
        if (key.equals("length")) return true;
        try {
            int index = Integer.parseInt(key);
            return index >= 0 && index < list.size() && key.equals(Integer.toString(index)) && !hole(list.get(index));
        } catch (NumberFormatException ignored) { return false; }
    }

    static boolean delete(Tag parent, String key) {
        if (parent instanceof CompoundTag obj) obj.remove(key);
        if (parent instanceof ListTag list) {
            if (key.equals("length")) return false;
            if (has(parent, key)) list.set(Integer.parseInt(key), new CompoundTag());
        }
        return true;
    }

    static ListTag keys(Tag parent, int limit) {
        var memory = limit > 0 ? new ScriptMemory(limit) : null;
        var keys = new ListTag();
        if (empty(parent)) return keys;
        if (parent instanceof CompoundTag obj) {
            for (String key : obj.getAllKeys()) {
                if (memory != null) memory.charge(224L + 2L * key.length());
                keys.add(wrap(StringTag.valueOf(key)));
            }
        } else {
            int length = parent instanceof CollectionTag<?> list ? list.size()
                    : parent instanceof StringTag s ? s.getAsString().length() : 0;
            for (int i = 0; i < length; i++) {
                if (parent instanceof ListTag list && hole(list.get(i))) continue;
                if (memory != null) memory.charge(224);
                keys.add(wrap(StringTag.valueOf(Integer.toString(i))));
            }
        }
        return keys;
    }

    public static boolean truth(Tag tag) {
        if (empty(tag)) return false;
        if (tag instanceof NumericTag n) return n.getAsDouble() != 0 && !Double.isNaN(n.getAsDouble());
        return !(tag instanceof StringTag) || !tag.getAsString().isEmpty();
    }

    static CompoundTag wrap(Tag value) {
        CompoundTag box = new CompoundTag();
        box.put(ITEM, value == null ? nil() : value);
        return box;
    }

    static Tag unwrap(Tag item) {
        if (hole(item)) return nil();
        return item instanceof CompoundTag box && box.contains(ITEM) ? box.get(ITEM) : item;
    }

    static Tag read(Tag value, String key) {
        if (empty(value)) return null;
        if (value instanceof CompoundTag obj) return obj.get(key);
        if (value instanceof CollectionTag<?> list) {
            if (key.equals("length")) return IntTag.valueOf(list.size());
            int i = Integer.parseInt(key);
            return i < 0 || i >= list.size() ? null : unwrap(list.get(i));
        }
        if (value instanceof StringTag s) {
            String str = s.getAsString();
            if (key.equals("length")) return IntTag.valueOf(str.length());
            int i = Integer.parseInt(key);
            return i < 0 || i >= str.length() ? null : StringTag.valueOf(str.substring(i, i + 1));
        }
        return null;
    }

    static void write(Tag parent, String key, Tag value) {
        write(parent, key, value, 0);
    }

    static void write(Tag parent, String key, Tag value, int limit) {
        if (parent instanceof CompoundTag obj && !empty(obj)) {
            obj.put(key, value);
        } else if (parent instanceof ListTag list) {
            if (key.equals("length")) {
                double length = number(value);
                if (!(length >= 0 && length <= 65535 && length == (int) length))
                    throw new IllegalArgumentException("Invalid array length");
                if (limit > 0 && length > list.size()) ScriptMemory.checkLength(limit, (int) length);
                while (list.size() > length) list.remove(list.size() - 1);
                while (list.size() < length) list.add(new CompoundTag());
                return;
            }
            int index = Integer.parseInt(key);
            if (index < 0 || index >= 65535) throw new IllegalArgumentException("Invalid array index");
            if (limit > 0 && index >= list.size()) ScriptMemory.checkLength(limit, index + 1);
            while (list.size() < index) list.add(new CompoundTag());
            if (index == list.size()) list.add(wrap(value));
            else list.set(index, wrap(value));
        } else throw new IllegalArgumentException("Cannot assign property " + key + " on " + type(parent));
    }
}
