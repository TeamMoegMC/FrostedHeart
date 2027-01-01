package com.teammoeg.frostedheart.content.scenario.npc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.*;
import java.util.regex.Pattern;

/** A single immutable cycle shared by the data loader, editor, scheduler and client player. */
public record NpcAction(int duration, boolean repeatable, boolean smooth, Map<String, Track> tracks,
                        List<Event> events, @Nullable Handoff handoff) {
    private static final Pattern BONE = Pattern.compile("(who|other)\\.(head|body|(left|right)_(arm|leg))");
    private static final Set<String> SOURCES = Set.of("who", "other", "target", "grip");

    /** Degrees for local XYZ rotation, or (weight, 0, 0) for a reach. */
    public record Key(int at, float x, float y, float z) {
        private boolean neutral() { return x == 0 && y == 0 && z == 0; }
    }

    /** Empty reach denotes a rotation. Keys include both endpoints. */
    public record Track(String reach, List<Key> keys) {
        public Track { keys = List.copyOf(keys); }

        /** Sample a fractional tick without wrapping angles or integrating offsets over time. */
        public Vec3 sample(float tick, boolean smooth) {
            int left = 0, right = keys.size() - 1;
            while (right - left > 1) {
                int middle = (left + right) >>> 1;
                if (keys.get(middle).at <= tick) left = middle;
                else right = middle;
            }
            Key a = keys.get(left), b = keys.get(right);
            double u = Math.max(0, Math.min(1, ((double) tick - a.at) / (b.at - a.at)));
            if (smooth) u = u * u * (3 - 2 * u);
            return new Vec3(a.x * (1 - u) + b.x * u, a.y * (1 - u) + b.y * u, a.z * (1 - u) + b.z * u);
        }

        private void validate(String bone, int duration) {
            String path = "tracks." + bone;
            require(BONE.matcher(bone).matches(), path + ": unknown role or body part");
            boolean rotate = reach.isEmpty();
            require(rotate || (bone.endsWith("_arm") && (reach.equals("grip") || reach.equals("target"))),
                    path + ".reach: expected an arm reaching for target or grip");
            require(keys.size() >= 2, path + ": need at least two keys");
            Key first = keys.get(0), last = keys.get(keys.size() - 1);
            require(first.at == 0 && last.at == duration && first.neutral() && last.neutral(),
                    path + ": expected neutral endpoints at 0 and " + duration);
            int previous = -1;
            for (Key key : keys) {
                require(key.at > previous, path + ": keys must increase strictly, check duration at tick " + key.at);
                require(Float.isFinite(key.x) && Float.isFinite(key.y) && Float.isFinite(key.z), path + ": non-finite key");
                require(rotate || key.x >= 0 && key.x <= 1 && key.y == 0 && key.z == 0, path + ".weight: expected 0..1");
                previous = key.at;
            }
        }
    }

    /** Events are ordered by clock tick, preserving author order within a tick. */
    public record Event(int at, String sound, String source) {}

    /** Both endpoints name the same grip in different actors' hand tracks. */
    public record Handoff(int at, String from, String to) {}

    public NpcAction {
        require(duration > 0, "duration: expected positive ticks");
        require(!tracks.isEmpty(), "tracks: expected at least one track");
        tracks = Collections.unmodifiableMap(new LinkedHashMap<>(tracks));
        events = events.stream().sorted(Comparator.comparingInt(Event::at)).toList();
        Set<String> grips = new HashSet<>();
        for (var entry : tracks.entrySet()) {
            String bone = entry.getKey();
            Track track = entry.getValue();
            track.validate(bone, duration);
            if (track.reach.equals("grip")) grips.add(bone);
            if (track.reach.equals("target")) {
                String torso = bone.substring(0, bone.indexOf('.')) + ".body";
                require(!tracks.containsKey(torso), "tracks." + bone + ": release " + torso + " before reaching for target");
            }
            if (handoff != null) {
                require(!track.reach.equals("target") && !bone.endsWith(".body") && !bone.endsWith("_leg"),
                        "tracks." + bone + ": handoff requires stationary actors without additional reaches");
            }
        }
        if (handoff == null) require(grips.isEmpty(), "handoff: required by grip tracks");
        else {
            require(!repeatable, "handoff: cannot be repeatable");
            require(handoff.at > 0 && handoff.at < duration && grips.size() == 2 && grips.contains(handoff.from)
                            && grips.contains(handoff.to) && handoff.from.startsWith("who.") != handoff.to.startsWith("who."),
                    "handoff: expected two different actors' grip tracks and an interior tick");
            for (String bone : grips) {
                Track grip = tracks.get(bone);
                for (int offset = -1; offset <= 1; offset++)
                    require(grip.sample(handoff.at + offset, smooth).x == 1, "handoff: " + bone + " must hold for three ticks around contact");
            }
        }
        for (Event event : events) {
            require(event.at >= 0 && event.at < duration, "events.at: outside [0, duration) at " + event.at);
            require(SOURCES.contains(event.source) && (!event.source.equals("grip") || handoff != null),
                    "events.source: unavailable source " + event.source);
            require(event.sound.indexOf(':') > 0 && !event.sound.endsWith(":") && ResourceLocation.tryParse(event.sound) != null,
                    "events.sound: expected namespace:path, got " + event.sound);
        }
    }

    public boolean usesOther() {
        return tracks.keySet().stream().anyMatch(b -> b.startsWith("other."))
                || events.stream().anyMatch(e -> e.source.equals("other"));
    }

    public boolean usesTarget() {
        return tracks.values().stream().anyMatch(t -> t.reach.equals("target"))
                || events.stream().anyMatch(e -> e.source.equals("target"));
    }

    private int scale(int tick, int ticks) {
        return (int) (((long) tick * ticks + duration / 2) / duration);
    }

    /** Scale all channels with identical round-half-up arithmetic, then recheck contacts and key separation. */
    public NpcAction scaled(int ticks) {
        if (ticks == duration) return this;
        require(ticks > 0, "t: expected positive ticks");
        Map<String, Track> result = new LinkedHashMap<>();
        tracks.forEach((bone, t) -> result.put(bone, new Track(t.reach, t.keys.stream()
                .map(k -> new Key(scale(k.at, ticks), k.x, k.y, k.z)).toList())));
        return new NpcAction(ticks, repeatable, smooth, result, events.stream()
                .map(e -> new Event(scale(e.at, ticks), e.sound, e.source)).toList(), handoff == null ? null
                : new Handoff(scale(handoff.at, ticks), handoff.from, handoff.to));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }

    private static JsonObject object(JsonElement input, String path, String... fields) {
        require(input != null && input.isJsonObject(), path + ": expected object");
        JsonObject data = input.getAsJsonObject();
        if (fields.length > 0) {
            var allowed = List.of(fields);
            for (String key : data.keySet()) require(allowed.contains(key), path + "." + key + ": unknown field");
        }
        return data;
    }

    private static JsonArray array(JsonElement input, String path) {
        require(input != null && input.isJsonArray() && input.getAsJsonArray().size() > 0, path + ": expected nonempty array");
        return input.getAsJsonArray();
    }

    private static String text(JsonObject data, String key, String path) {
        JsonElement v = data.get(key);
        require(v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isString(), path + "." + key + ": expected string");
        return v.getAsString();
    }

    private static JsonElement number(JsonElement value, String path) {
        require(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber(), path + ": expected number");
        return value;
    }

    private static int integer(JsonElement value, String path) {
        try { return number(value, path).getAsBigDecimal().intValueExact(); }
        catch (ArithmeticException e) { throw new IllegalArgumentException(path + ": expected integer"); }
    }

    /** Read v1 data without consulting the world or the Forge registry, also usable by the editor. */
    public static NpcAction parse(JsonElement input) {
        JsonObject root = object(input, "action", "format", "duration", "repeatable", "curve", "tracks", "events", "handoff");
        require(integer(root.get("format"), "format") == 1, "format: only version 1 is supported");
        int duration = integer(root.get("duration"), "duration");
        JsonElement repeat = root.get("repeatable");
        require(repeat == null || repeat.isJsonPrimitive() && repeat.getAsJsonPrimitive().isBoolean(), "repeatable: expected boolean");
        String curve = root.has("curve") ? text(root, "curve", "action") : "smooth";
        require(curve.equals("smooth") || curve.equals("linear"), "curve: expected smooth or linear");
        Map<String, Track> tracks = new LinkedHashMap<>();
        for (var entry : object(root.get("tracks"), "tracks").entrySet()) {
            String path = "tracks." + entry.getKey();
            JsonObject track = object(entry.getValue(), path, "rotate", "reach", "weight");
            boolean rotation = track.has("rotate");
            require(rotation ? !track.has("reach") && !track.has("weight") : track.has("reach") && track.has("weight"),
                    path + ": specify rotate or both reach and weight");
            String reach = rotation ? "" : text(track, "reach", path);
            require(rotation || !reach.isEmpty(), path + ".reach: expected target or grip");
            String channel = rotation ? "rotate" : "weight";
            List<Key> keys = new ArrayList<>();
            for (var frame : array(track.get(channel), path + "." + channel)) {
                String row = path + "." + channel + "[" + keys.size() + "]";
                var values = array(frame, row);
                require(values.size() == (rotation ? 4 : 2), row + ": wrong number of values");
                keys.add(new Key(integer(values.get(0), row), number(values.get(1), row).getAsFloat(),
                        rotation ? number(values.get(2), row).getAsFloat() : 0,
                        rotation ? number(values.get(3), row).getAsFloat() : 0));
            }
            tracks.put(entry.getKey(), new Track(reach, keys));
        }
        List<Event> events = new ArrayList<>();
        if (root.has("events")) {
            for (var item : array(root.get("events"), "events")) {
                String path = "events[" + events.size() + "]";
                JsonObject event = object(item, path, "at", "sound", "source");
                events.add(new Event(integer(event.get("at"), path + ".at"), text(event, "sound", path), text(event, "source", path)));
            }
        }
        Handoff handoff = null;
        if (root.has("handoff")) {
            var h = object(root.get("handoff"), "handoff", "at", "from", "to");
            handoff = new Handoff(integer(h.get("at"), "handoff.at"), text(h, "from", "handoff"), text(h, "to", "handoff"));
        }
        return new NpcAction(duration, repeat != null && repeat.getAsBoolean(), curve.equals("smooth"), tracks, events, handoff);
    }

    /** Write author-facing data with the same fields and units accepted by the server. */
    public JsonObject toJson() {
        var root = new JsonObject();
        root.addProperty("format", 1);
        root.addProperty("duration", duration);
        if (repeatable) root.addProperty("repeatable", true);
        if (!smooth) root.addProperty("curve", "linear");
        var channels = new JsonObject();
        tracks.forEach((name, track) -> {
            var data = new JsonObject();
            boolean rotation = track.reach.isEmpty();
            if (!rotation) data.addProperty("reach", track.reach);
            var frames = new JsonArray();
            for (Key k : track.keys) {
                var row = new JsonArray();
                row.add(k.at);
                row.add(k.x);
                if (rotation) { row.add(k.y); row.add(k.z); }
                frames.add(row);
            }
            data.add(rotation ? "rotate" : "weight", frames);
            channels.add(name, data);
        });
        root.add("tracks", channels);
        if (!events.isEmpty()) {
            var sounds = new JsonArray();
            for (Event event : events) {
                var data = new JsonObject();
                data.addProperty("at", event.at);
                data.addProperty("sound", event.sound);
                data.addProperty("source", event.source);
                sounds.add(data);
            }
            root.add("events", sounds);
        }
        if (handoff != null) {
            var data = new JsonObject();
            data.addProperty("at", handoff.at);
            data.addProperty("from", handoff.from);
            data.addProperty("to", handoff.to);
            root.add("handoff", data);
        }
        return root;
    }

    /** One copy of the compiled track data per distinct action used by a block. */
    public void write(FriendlyByteBuf out) {
        out.writeVarInt(duration).writeBoolean(repeatable).writeBoolean(smooth);
        out.writeMap(tracks, FriendlyByteBuf::writeUtf, (buf, track) -> {
            buf.writeUtf(track.reach);
            buf.writeCollection(track.keys, (data, key) -> {
                data.writeVarInt(key.at).writeFloat(key.x);
                if (track.reach.isEmpty()) data.writeFloat(key.y).writeFloat(key.z);
            });
        });
        out.writeCollection(events, (buf, event) -> buf.writeVarInt(event.at).writeUtf(event.sound).writeUtf(event.source));
        out.writeBoolean(handoff != null);
        if (handoff != null) out.writeVarInt(handoff.at).writeUtf(handoff.from).writeUtf(handoff.to);
    }

    /** Restore the same immutable cycle that the server used for scheduling. */
    public static NpcAction read(FriendlyByteBuf in) {
        int duration = in.readVarInt();
        boolean repeatable = in.readBoolean(), smooth = in.readBoolean();
        Map<String, Track> tracks = in.readMap(FriendlyByteBuf::readUtf, buf -> {
            String reach = buf.readUtf();
            return new Track(reach, buf.readList(data -> new Key(data.readVarInt(), data.readFloat(),
                    reach.isEmpty() ? data.readFloat() : 0, reach.isEmpty() ? data.readFloat() : 0)));
        });
        var events = in.readList(buf -> new Event(buf.readVarInt(), buf.readUtf(), buf.readUtf()));
        var handoff = in.readBoolean() ? new Handoff(in.readVarInt(), in.readUtf(), in.readUtf()) : null;
        return new NpcAction(duration, repeatable, smooth, tracks, events, handoff);
    }
}
