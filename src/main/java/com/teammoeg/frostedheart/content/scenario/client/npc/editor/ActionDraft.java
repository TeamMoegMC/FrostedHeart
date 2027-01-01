package com.teammoeg.frostedheart.content.scenario.client.npc.editor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction.Event;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction.Handoff;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction.Key;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction.Track;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Immutable edits of a pose, sound or paired handoff, suitable for undo and export. */
final class ActionDraft {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String DIRECTORY = "npc_action_pack";
    static final String DEFAULT_ID = "twr:gesture/wave";

    private ActionDraft() {}

    static NpcAction blank(int duration) {
        return new NpcAction(duration, false, true, Map.of("who.right_arm", emptyTrack(duration)), List.of(), null);
    }

    private static Track emptyTrack(int end) {
        return new Track("", List.of(new Key(0, 0, 0, 0), new Key(end, 0, 0, 0)));
    }

    static Vec3 sample(NpcAction action, String bone, float tick) {
        Track track = action.tracks().get(bone);
        return track == null ? Vec3.ZERO : track.sample(tick, action.smooth());
    }

    /** Changing settings or adding sounds before drawing does not animate the blank's right arm. */
    private static Map<String, Track> drawingTracks(NpcAction action) {
        var tracks = new LinkedHashMap<>(action.tracks());
        Track placeholder = tracks.get("who.right_arm");
        if (tracks.size() == 1 && placeholder != null && placeholder.reach().isEmpty()
                && placeholder.keys().size() == 2 && action.handoff() == null)
            tracks.remove("who.right_arm");
        return tracks;
    }

    /** Insert, replace, or delete an interior key. Both endpoint keys always stay neutral. */
    static NpcAction edit(NpcAction action, String bone, int tick, Vec3 value) {
        if (tick <= 0 || tick >= action.duration()) return action;
        var tracks = drawingTracks(action);
        var track = tracks.getOrDefault(bone, emptyTrack(action.duration()));
        var keys = new ArrayList<>(track.keys());
        int index = 1;
        while (keys.get(index).at() < tick) index++;
        if (keys.get(index).at() == tick) keys.remove(index);
        else if (value == null) return action;
        if (value != null) keys.add(index, new Key(tick, (float)value.x, (float)value.y, (float)value.z));
        if (keys.size() == 2 && tracks.size() > 1 && track.reach().isEmpty()) tracks.remove(bone);
        else tracks.put(bone, new Track(track.reach(), keys));
        return new NpcAction(action.duration(), action.repeatable(), action.smooth(), tracks, action.events(), action.handoff());
    }

    /** Append at -1, replace by list index, or remove that index with a null event. Sorting is stable. */
    static NpcAction event(NpcAction action, int index, Event event) {
        var events = new ArrayList<>(action.events());
        if (index < -1 || index >= events.size() || index == -1 && event == null)
            throw new IllegalArgumentException("Invalid sound event index " + index);
        if (event != null && (event.sound() == null || event.source() == null))
            throw new IllegalArgumentException("Missing sound or source");
        if (index == -1) events.add(event);
        else if (event == null) events.remove(index);
        else events.set(index, event);
        return new NpcAction(action.duration(), action.repeatable(), action.smooth(), action.tracks(), events, action.handoff());
    }

    /** Occupy one arm and release only its actor's conflicting torso, retaining the other actor's pose. */
    static NpcAction reach(NpcAction action, String bone, int tick) {
        if (action.handoff() != null) throw new IllegalArgumentException("Remove the handoff before reaching for a target");
        if (bone == null) throw new IllegalArgumentException("Missing arm");
        if (tick <= 0 || tick >= action.duration()) throw new IllegalArgumentException("Reach requires an interior tick");
        var tracks = drawingTracks(action);
        tracks.remove(bone.substring(0, bone.indexOf('.') + 1) + "body");
        tracks.put(bone, new Track("target", List.of(new Key(0, 0, 0, 0), new Key(tick, 1, 0, 0),
                new Key(action.duration(), 0, 0, 0))));
        return new NpcAction(action.duration(), action.repeatable(), action.smooth(), tracks, action.events(), null);
    }

    /** A grip must be removed as a pair so that sounds and the transfer stay consistent. */
    static NpcAction removeTrack(NpcAction action, String bone) {
        Track old = action.tracks().get(bone);
        if (old == null) return action;
        if (old.reach().equals("grip")) throw new IllegalArgumentException("Remove the handoff to release both hands");
        var tracks = new LinkedHashMap<>(action.tracks());
        tracks.remove(bone);
        if (tracks.isEmpty()) tracks.put("who.right_arm", emptyTrack(action.duration()));
        return new NpcAction(action.duration(), action.repeatable(), action.smooth(), tracks, action.events(), action.handoff());
    }

    /** Replace the paired grip atomically. Only contact sounds at the old transfer tick follow it in time. */
    static NpcAction handoff(NpcAction action, Handoff next) {
        Handoff old = action.handoff();
        if (next == null && old == null) return action;
        var tracks = drawingTracks(action);
        tracks.entrySet().removeIf(e -> e.getValue().reach().equals("grip"));
        if (next != null) {
            if (next.at() < 2 || next.at() > action.duration() - 2)
                throw new IllegalArgumentException("Handoff tick must be between 2 and " + (action.duration() - 2));
            if (next.from() == null || next.to() == null || next.from().startsWith("who.") == next.to().startsWith("who."))
                throw new IllegalArgumentException("Expected hands of two distinct actors");
            tracks.entrySet().removeIf(e -> e.getValue().reach().equals("target") || e.getKey().endsWith(".body")
                    || e.getKey().endsWith("_leg"));
            for (String bone : List.of(next.from(), next.to())) tracks.put(bone, grip(action, bone, next.at()));
        }
        if (tracks.isEmpty()) tracks.put("who.right_arm", emptyTrack(action.duration()));
        var events = new ArrayList<Event>();
        for (var event : action.events()) {
            if (!event.source().equals("grip")) events.add(event);
            else if (next != null) events.add(old != null && event.at() == old.at()
                    ? new Event(next.at(), event.sound(), event.source()) : event);
        }
        return new NpcAction(action.duration(), false, action.smooth(), tracks, events, next);
    }

    /** Count authored keys outside the mandatory hold that could not fit after retiming a pass. */
    static int clippedGripKeys(NpcAction before, NpcAction after) {
        if (before.handoff() == null || after.handoff() == null || before.handoff().at() == after.handoff().at()) return 0;
        return freeGripKeys(before) - freeGripKeys(after);
    }

    private static int freeGripKeys(NpcAction action) {
        int count = 0;
        for (var track : action.tracks().values()) {
            if (!track.reach().equals("grip")) continue;
            for (var key : track.keys()) {
                if (key.at() > 0 && key.at() < action.duration() && Math.abs(key.at() - action.handoff().at()) > 1) count++;
            }
        }
        return count;
    }

    /** Follow the actor when hands or direction change. Preserve spacing unless a timeline edge intervenes. */
    private static Track grip(NpcAction action, String bone, int tick) {
        int end = action.duration();
        Handoff old = action.handoff();
        var keys = new TreeMap<Integer, Key>();
        keys.put(0, new Key(0, 0, 0, 0));
        keys.put(end, new Key(end, 0, 0, 0));
        if (old != null) {
            String arm = old.from().startsWith("who.") == bone.startsWith("who.") ? old.from() : old.to();
            Track prior = action.tracks().get(arm);
            if (tick == old.at()) return prior;
            // Pack displaced keys against the endpoints without colliding with the three-tick hold.
            var frames = prior.keys();
            for (int i = 1; i < frames.size() - 1; i++) {
                Key key = frames.get(i);
                int offset = key.at() - old.at();
                long at = (long) tick + offset;
                if (offset < -1) at = Math.max(i, at);
                if (offset > 1) at = Math.min(end - (frames.size() - 1 - i), at);
                if (offset < -1 && at >= tick - 1 || offset > 1 && at <= tick + 1) continue;
                keys.put((int)at, new Key((int)at, key.x(), 0, 0));
            }
        }
        keys.put(tick - 1, new Key(tick - 1, 1, 0, 0));
        keys.put(tick + 1, new Key(tick + 1, 1, 0, 0));
        return new Track("grip", List.copyOf(keys.values()));
    }

    /** Use the exact namespace/path layout of the server's data pack loader. */
    private static String relative(String name) {
        var id = ResourceLocation.tryParse(name);
        if (id == null || !name.equals(id.toString()) || id.getPath().isEmpty()) throw new IllegalArgumentException(name);
        String relative = "data/" + id.getNamespace() + "/scenario/npc_actions/" + id.getPath() + ".json";
        for (String part : relative.split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) throw new IllegalArgumentException(name);
        }
        return relative;
    }

    static Path file(Path root, String name) {
        return root.resolve(DIRECTORY).resolve(relative(name));
    }

    /** Local exports take precedence over the examples packaged inside the mod JAR. */
    static NpcAction load(Path root, String name) throws IOException {
        Path local = file(root, name);
        String path = relative(name);
        var stream = Files.exists(local) ? Files.newInputStream(local) : ActionDraft.class.getResourceAsStream("/" + path);
        if (stream == null) throw new IOException(path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return NpcAction.parse(JsonParser.parseReader(reader));
        }
    }

    /** Export a complete pack directory outside the active world. Existing pack metadata is retained. */
    static Path save(Path root, String name, NpcAction action) throws IOException {
        Path result = file(root, name);
        var json = action.toJson();
        NpcAction.parse(json);
        Files.createDirectories(result.getParent());
        Path meta = root.resolve(DIRECTORY).resolve("pack.mcmeta");
        if (!Files.exists(meta)) Files.writeString(meta, """
                {"pack":{"pack_format":15,"description":"Frosted Heart · Scenario NPC actions"}}
                """);
        Files.writeString(result, JSON.toJson(json) + "\n");
        return root.relativize(result);
    }
}
