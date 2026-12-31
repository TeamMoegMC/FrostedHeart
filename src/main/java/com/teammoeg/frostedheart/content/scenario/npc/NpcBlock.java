package com.teammoeg.frostedheart.content.scenario.npc;

import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.Function;

/** Builds an atomic action block. A track advances by actual durations, including measured walking time. */
public final class NpcBlock {
    public static final List<String> ACTIONS = List.of("npctrack", "npcmove", "npclook", "npcpose", "npcsound");
    private final List<Step> steps = new ArrayList<>();
    private String actor;
    private int track;
    private int start;
    private boolean emptyTrack;

    /** A negative start continues the preceding step on this track. */
    record Step(String kind, String who, String value, String target, int start, int time, double speed, int track) {}
    record Plan(int duration, List<NpcFrame.Cue> cues) {}

    static String required(Map<String, String> args, String name) {
        String value = args.get(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing " + name);
        return value;
    }

    static int ticks(Map<String, String> args, String name, int fallback) {
        int value = args.containsKey(name) ? Integer.parseInt(args.get(name)) : fallback;
        if (value < 0) throw new IllegalArgumentException("Negative " + name);
        return value;
    }

    /** Parse a single row without looking up the world or moving a player. */
    public void add(String command, Map<String, String> args) {
        if (command.equals("npctrack")) {
            if (emptyTrack || actor == null && !steps.isEmpty())
                throw new IllegalArgumentException("Empty track or mixed track and parallel rows");
            actor = required(args, "who");
            start = ticks(args, "at", 0);
            emptyTrack = true;
            track++;
            return;
        }
        if (actor != null && (args.containsKey("who") || args.containsKey("at")))
            throw new IllegalArgumentException("Set who and at on @npcTrack");
        String kind = command.substring(3);
        String who = kind.equals("sound") ? "" : actor == null ? required(args, "who") : actor;
        int at = actor == null ? ticks(args, "at", 0) : emptyTrack ? start : -1;
        String value = "", target;
        int duration = 0;
        double speed = 0;
        switch (kind) {
            case "move" -> {
                target = required(args, "to");
                speed = Double.parseDouble(args.getOrDefault("speed", "2"));
                duration = ticks(args, "max", 80);
                if (!Double.isFinite(speed) || speed <= 0 || duration == 0)
                    throw new IllegalArgumentException("Move requires positive speed and max");
            }
            case "sound" -> {
                value = required(args, "n");
                target = required(args, "source");
            }
            case "look", "pose" -> {
                if (kind.equals("pose")) {
                    value = required(args, "pose");
                    if (!Set.of("idle", "press", "raise").contains(value))
                        throw new IllegalArgumentException("Unknown pose " + value);
                }
                target = value.equals("idle") ? "" : required(args, "target");
                duration = ticks(args, "t", 6);
                if (duration == 0) throw new IllegalArgumentException("Expected positive t");
            }
            default -> throw new IllegalArgumentException("Unknown action " + command);
        }
        steps.add(new Step(kind, who, value, target, at, duration, speed, track));
        emptyTrack = false;
    }

    public void checkComplete() {
        if (emptyTrack || steps.isEmpty()) throw new IllegalArgumentException("Empty NPC block or track");
    }

    List<Step> steps() { return steps; }

    static double length(List<Vec3> path) {
        double distance = 0;
        for (int i = 1; i < path.size(); i++) distance += path.get(i - 1).distanceTo(path.get(i));
        return distance;
    }

    /** Calculate the final frame only after all actor paths are known. */
    Plan plan(int minimum, Set<String> actors, Function<String, Vec3> point, Map<Integer, List<Vec3>> routes) {
        checkComplete();
        var cues = new ArrayList<NpcFrame.Cue>();
        int end = minimum, cursor = 0;
        for (int i = 0; i < steps.size(); ++i) {
            Step step = steps.get(i);
            if (!step.who.isEmpty() && !actors.contains(step.who)) throw new IllegalArgumentException("Unknown actor " + step.who);
            int at = step.start < 0 ? cursor : step.start;
            int time = step.time;
            String target = "";
            List<Vec3> path = List.of();
            if (step.kind.equals("move")) {
                path = routes.get(i);
                if (path == null || path.isEmpty()) throw new IllegalStateException("No route to " + step.target);
                time = (int) Math.ceil(length(path) * 20 / step.speed - 1e-8);
                if (time > step.time) throw new IllegalStateException("Route exceeds max");
            } else if (actors.contains(step.target)) target = step.target;
            else if (!step.target.isEmpty()) path = List.of(point.apply(step.target));
            cursor = Math.addExact(at, time);
            for (var other : cues) {
                if (step.kind.equals("move") && other.kind().equals("move") && step.who.equals(other.who()) && other.at() > at)
                    throw new IllegalArgumentException("List consecutive moves in playback order for " + step.who);
                if (time > 0 && other.duration() > 0 && other.kind().equals(step.kind) && other.who().equals(step.who)
                        && at < other.at() + other.duration() && other.at() < cursor)
                    throw new IllegalArgumentException("Overlapping " + step.kind + " for " + step.who);
            }
            cues.add(new NpcFrame.Cue(step.kind, step.who, at, time, step.value, target, path));
            end = Math.max(end, cursor);
        }
        return new Plan(end, List.copyOf(cues));
    }
}
