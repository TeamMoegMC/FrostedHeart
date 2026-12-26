package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.kscript.ScriptException;
import com.teammoeg.chorda.kscript.ScriptValues;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.EnumMap;
import java.util.List;
import java.util.function.Function;

/** Server-only text ports. A reader always sees the preceding tick, in either tick order. */
final class PlcFaces {
    static final int ROWS = 6, WIDTH = 128;

    private record Sample(long tick, String previous, String current) {
        String at(long now) { return now == tick ? previous : current; }
    }

    private final EnumMap<Direction, Sample> outputs = new EnumMap<>(Direction.class);
    private final EnumMap<Direction, Sample> links = new EnumMap<>(Direction.class);
    private final EnumMap<Direction, String> pending = new EnumMap<>(Direction.class);
    private final EnumMap<Direction, String> inputs = new EnumMap<>(Direction.class);
    private long sampled = Long.MIN_VALUE;

    static String bounded(String value) {
        StringBuilder text = new StringBuilder();
        int row = 1, column = 0;
        for (int i = 0; i < value.length();) {
            int c = value.codePointAt(i);
            i += Character.charCount(c);
            if (c == '\n') {
                if (++row > ROWS) break;
                column = 0;
            } else if (c == '\r' || ++column > WIDTH) continue;
            text.appendCodePoint(c);
        }
        return text.toString();
    }

    private static String read(EnumMap<Direction, Sample> ports, Direction face, long tick) {
        Sample sample = ports.get(face);
        return sample == null ? "" : sample.at(tick);
    }

    String output(Direction face, long tick) { return read(outputs, face, tick); }

    void receive(Direction face, String value, long tick) {
        links.put(face, new Sample(tick, read(links, face, tick), bounded(value)));
    }

    Tag call(String name, List<Tag> args, long tick, Function<Direction, String> neighbor) {
        if (args.size() != (name.equals("write") ? 2 : 1))
            throw new ScriptException(name + ": invalid argument count");
        Direction face = Direction.byName(ScriptValues.text(args.get(0)));
        if (face == null) throw new ScriptException("Expected north, south, east, west, up or down");
        if (sampled != tick) {
            inputs.clear();
            sampled = tick;
        }
        return switch (name) {
            case "write" -> {
                String value = bounded(ScriptValues.text(args.get(1)));
                pending.put(face, value);
                yield StringTag.valueOf(value);
            }
            case "read" -> StringTag.valueOf(inputs.computeIfAbsent(face, direction -> {
                String local = neighbor.apply(direction);
                return local != null ? local : read(links, direction, tick);
            }));
            default -> throw new IllegalArgumentException(name);
        };
    }

    void commit(long tick) {
        pending.forEach((face, value) -> outputs.put(face, new Sample(tick, output(face, tick), value)));
        pending.clear();
    }

    void discard() { pending.clear(); }

    /** Only retained messages and unfinished writes survive a tick boundary. */
    void save(CompoundTag tag) {
        var ports = new CompoundTag();
        outputs.forEach((face, sample) -> ports.putString("out_" + face.getName(), sample.current()));
        links.forEach((face, sample) -> ports.putString("in_" + face.getName(), sample.current()));
        pending.forEach((face, text) -> ports.putString("draft_" + face.getName(), text));
        if (!ports.isEmpty()) tag.put("ports", ports);
    }

    /** Restore committed text immediately, leaving per-tick neighbor sampling lazy. */
    void load(CompoundTag tag) {
        var ports = tag.getCompound("ports");
        for (Direction face : Direction.values()) {
            String name = face.getName();
            if (ports.contains("out_" + name))
                outputs.put(face, new Sample(Long.MIN_VALUE, "", ports.getString("out_" + name)));
            if (ports.contains("in_" + name))
                links.put(face, new Sample(Long.MIN_VALUE, "", ports.getString("in_" + name)));
            if (ports.contains("draft_" + name)) pending.put(face, ports.getString("draft_" + name));
        }
    }

    void reset() {
        outputs.clear();
        links.clear();
        inputs.clear();
        discard();
    }
}
