package com.teammoeg.frostedheart.content.scenario.runner;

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
        if (tag instanceof NumericTag) return "number";
        if (tag instanceof StringTag) return "string";
        return tag instanceof CollectionTag<?> ? "array" : "object";
    }

    public static String text(Tag tag) {
        if (empty(tag)) return "null";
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

    private static Tag unwrap(Tag item) {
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
        if (parent instanceof CompoundTag obj && !empty(obj)) {
            obj.put(key, value);
        } else if (parent instanceof ListTag list) {
            int index = Integer.parseInt(key);
            if (index == list.size()) list.add(wrap(value));
            else list.set(index, wrap(value));
        } else throw new IllegalArgumentException("Cannot assign property " + key + " on " + type(parent));
    }
}
