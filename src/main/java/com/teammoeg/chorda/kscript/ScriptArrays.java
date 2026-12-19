package com.teammoeg.chorda.kscript;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.nbt.*;
import static com.teammoeg.chorda.kscript.ScriptValues.*;

/** Array methods share the element envelopes used by literals, indexing and split(). */
final class ScriptArrays {
    private ScriptArrays() {}

    // Compile callbacks as ordinary instructions so each iteration can yield or exhaust effort.
    private static final java.util.Map<String, ScriptProgram.Function> CALLBACKS = callbacks();

    private static java.util.Map<String, ScriptProgram.Function> callbacks() {
        var methods = new java.util.HashMap<String, ScriptProgram.Function>();
        methods.put("map", loop("out[i] = fn(items[i], i, items);"));
        methods.put("filter", loop("if (fn(items[i], i, items)) out.push(items[i]);"));
        methods.put("flatMap", loop("let part=fn(items[i],i,items); if(Array.isArray(part)) {for(let v of part) out.push(v);} else out.push(part);"));
        methods.put("forEach", loop("fn(items[i], i, items);"));
        methods.put("some", loop("if (fn(items[i], i, items)) return true;"));
        methods.put("every", loop("if (!fn(items[i], i, items)) return false;"));
        methods.put("reduce", loop("out = fn(out, items[i], i, items);"));
        methods.put("reduceRight", callbackBody("for(;i>=0;i--) if(i in items) out=fn(out,items[i],i,items); return out;"));
        for (String name : List.of("find", "findIndex", "findLast", "findLastIndex")) {
            String loop = name.startsWith("findLast") ? "for(i=size-1;i>=0;i--)" : "for(;i<size;i++)";
            String result = name.endsWith("Index") ? "i" : "item";
            methods.put(name, callbackBody(loop + "{let item=items[i]; if(fn(item,i,items)) return " + result + ";} return out;"));
        }
        methods.put("sort", callbackBody("""
                for(i=1;i<size;i++) {
                    let value=items[i], j=i;
                    while(j>0 && fn(items[j-1],value)>0) {
                        items[j]=items[j-1];
                        j--;
                    }
                    items[j]=value;
                }
                return items;
                """));
        return java.util.Map.copyOf(methods);
    }

    private static ScriptProgram.Function loop(String body) {
        return callbackBody("for (; i < size; i++) { if (!(i in items)) continue; " + body + " } return out;");
    }

    private static ScriptProgram.Function callbackBody(String source) {
        return new ScriptProgram.Function(List.of("items", "fn", "out", "i", "size"), ScriptProgram.compile(source), null);
    }

    static void registerPrograms(java.util.Map<String, ScriptProgram> programs) {
        CALLBACKS.values().forEach(fn -> programs.put(fn.body.fingerprint(), fn.body));
    }

    static ScriptProgram.Function callback(String name) { return CALLBACKS.get(name); }

    static List<Tag> callbackArgs(ListTag items, String name, List<Tag> args) {
        if (args.isEmpty() || !(args.get(0) instanceof ScriptProgram.Function))
            throw new IllegalArgumentException(name + " requires a function");
        boolean reverse = name.equals("reduceRight");
        int start = reverse ? items.size() - 1 : 0;
        Tag initial = switch (name) {
            case "some" -> IntTag.valueOf(0);
            case "every" -> IntTag.valueOf(1);
            case "findIndex", "findLastIndex" -> IntTag.valueOf(-1);
            case "map" -> {
                ListTag result = new ListTag();
                write(result, "length", IntTag.valueOf(items.size()));
                yield result;
            }
            case "filter", "flatMap" -> new ListTag();
            default -> nil();
        };
        if (name.equals("reduce") || reverse) {
            if (args.size() > 1) initial = args.get(1) == null ? nil() : args.get(1);
            else {
                int step = reverse ? -1 : 1;
                while (start >= 0 && start < items.size() && hole(items.get(start))) start += step;
                if (start < 0 || start >= items.size()) throw new IllegalArgumentException("Empty reduce without initial value");
                initial = unwrap(items.get(start));
                start += step;
            }
        }
        return List.of(items, args.get(0), initial, IntTag.valueOf(start), IntTag.valueOf(items.size()));
    }

    static Tag call(ListTag list, String method, List<Tag> args, int limit) {
        if (limit > 0 && switch (method) {
            case "concat", "push", "unshift", "splice" -> true;
            default -> false;
        }) {
            var memory = new ScriptMemory(limit);
            if (method.equals("concat")) memory.value(list, 0);
            for (int i = method.equals("splice") ? 2 : 0; i < args.size(); i++) {
                memory.charge(176);
                memory.value(args.get(i), 0);
            }
        }
        int n = list.size();
        return switch (method) {
            case "at" -> {
                int i = integer(args, 0, 0);
                if (i < 0) i += n;
                yield i < 0 || i >= n ? nil() : unwrap(list.get(i));
            }
            case "push", "unshift" -> {
                splice(list, method.equals("push") ? n : 0, 0, args);
                yield IntTag.valueOf(list.size());
            }
            case "pop", "shift" -> n == 0 ? nil() : unwrap(list.remove(method.equals("pop") ? n - 1 : 0));
            case "clear" -> {
                list.clear();
                yield nil();
            }
            case "splice" -> {
                int start = boundary(args, 0, 0, n);
                int count = args.isEmpty() ? 0 : Math.max(0, Math.min(n - start, integer(args, 1, n)));
                yield splice(list, start, count, args.size() > 2 ? args.subList(2, args.size()) : List.of());
            }
            case "slice" -> {
                int start = boundary(args, 0, 0, n), end = boundary(args, 1, n, n);
                var result = new ListTag();
                for (int i = start; i < end; i++) result.add(list.get(i).copy());
                yield result;
            }
            case "concat" -> {
                var result = list.copy();
                for (Tag arg : args) {
                    if (arg instanceof CollectionTag<?> other) {
                        for (Tag item : other) result.add(wrap(unwrap(item).copy()));
                    } else result.add(box(arg));
                }
                yield result;
            }
            case "indexOf", "lastIndexOf", "includes" -> {
                boolean backward = method.equals("lastIndexOf");
                int from = integer(args, 1, backward ? n - 1 : 0);
                if (from < 0) from += n;
                int found = -1;
                if (!args.isEmpty()) {
                    for (int i = backward ? Math.min(from, n - 1) : Math.max(from, 0);
                            i >= 0 && i < n; i += backward ? -1 : 1) {
                        if (hole(list.get(i)) && !method.equals("includes")) continue;
                        Tag value = unwrap(list.get(i)), needle = args.get(0);
                        if (truth(ScriptExpression.binary("===", value, needle))
                                || method.equals("includes") && isNaN(value) && isNaN(needle)) {
                            found = i;
                            break;
                        }
                    }
                }
                yield IntTag.valueOf(method.equals("includes") ? (found >= 0 ? 1 : 0) : found);
            }
            case "join" -> {
                String separator = args.isEmpty() ? "," : text(args.get(0));
                var result = new StringBuilder();
                for (int i = 0; i < n; i++) {
                    Tag item = unwrap(list.get(i));
                    String part = empty(item) ? "" : text(item);
                    if ((long) result.length() + part.length() + (i == 0 ? 0 : separator.length()) > 65535)
                        throw new IllegalArgumentException("join exceeds 65535 UTF-16 units");
                    if (i != 0) result.append(separator);
                    result.append(part);
                }
                yield StringTag.valueOf(result.toString());
            }
            case "flat" -> {
                var out = new ListTag();
                flatten(list, Math.max(0, integer(args, 0, 1)), out);
                yield out;
            }
            case "copyWithin" -> {
                int target = boundary(args, 0, 0, n), start = boundary(args, 1, 0, n), end = boundary(args, 2, n, n);
                int count = Math.min(end - start, n - target);
                for (int i = 0; i < count; i++) {
                    int offset = target > start ? count - 1 - i : i;
                    list.set(target + offset, list.get(start + offset));
                }
                yield list;
            }
            case "reverse" -> {
                Collections.reverse(list);
                yield list;
            }
            case "sort" -> {
                if (!args.isEmpty()) throw new IllegalArgumentException("sort takes no comparator");
                list.sort(Comparator.comparing(item -> text(unwrap(item))));
                yield list;
            }
            case "fill" -> {
                if (args.isEmpty()) throw new IllegalArgumentException("fill requires a value");
                int start = boundary(args, 1, 0, n), end = boundary(args, 2, n, n);
                Tag value = box(args.get(0));
                ScriptMemory.copies(limit, value, end - start);
                for (int i = start; i < end; i++) list.set(i, value.copy());
                yield list;
            }
            default -> throw new IllegalArgumentException("Unknown array method " + method);
        };
    }

    private static void flatten(ListTag list, int depth, ListTag out) {
        for (Tag item : list) {
            if (hole(item)) continue;
            if (depth > 0 && unwrap(item) instanceof ListTag nested) flatten(nested, depth - 1, out);
            else out.add(item.copy());
        }
    }

    private static boolean isNaN(Tag value) {
        return value instanceof NumericTag n && Double.isNaN(n.getAsDouble());
    }

    private static int integer(List<Tag> args, int index, int fallback) {
        return index < args.size() ? (int) number(args.get(index)) : fallback;
    }

    private static int boundary(List<Tag> args, int index, int fallback, int n) {
        int i = integer(args, index, fallback);
        return i < 0 ? Math.max(0, i + n) : Math.min(i, n);
    }

    private static Tag box(Tag value) {
        return wrap(value == null ? nil() : value.copy());
    }

    private static ListTag splice(ListTag list, int start, int count, List<Tag> args) {
        // Snapshot inserted values first, including a possible reference to the receiver itself.
        var inserted = args.stream().map(ScriptArrays::box).toList();
        var removed = new ListTag();
        for (int i = 0; i < count; i++) removed.add(list.get(start + i));
        if (count > 0) list.subList(start, start + count).clear();
        list.addAll(start, inserted);
        return removed;
    }
}

