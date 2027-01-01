package com.teammoeg.frostedheart.content.scenario.npc;

import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A single in-flight block. Replan only obstructed movement, keeping elapsed time and prior sounds. */
final class NpcFlight {
    private final NpcBlock block;
    private final int minimum;
    private final Set<String> actors;
    private final NpcSite site;
    private final Map<Integer, List<Vec3>> routes;
    private NpcBlock.Plan plan;
    private int elapsed;
    private final Map<String, Vec3> positions;
    private final Set<String> previousPoses;
    private NpcChoreography choreography;
    private Map<String, String> finalHands;

    NpcFlight(NpcBlock block, int minimum, Set<String> actors, NpcSite site, Map<Integer, List<Vec3>> routes,
              Map<String, Vec3> positions, Set<String> previousPoses) {
        this.positions = Map.copyOf(positions);
        this.previousPoses = previousPoses;
        this.block = block;
        this.minimum = minimum;
        this.actors = actors;
        this.site = site;
        this.routes = routes;
        plan = block.plan(minimum, actors, site::position, routes);
    }

    /** Cut a walking polyline at its interpolated foot position, retaining the current segment. */
    private static List<Vec3> remainder(NpcFrame.Cue cue, int age) {
        List<Vec3> path = cue.path();
        if (age <= 0) return path;
        double travelled = NpcBlock.length(path) * age / cue.duration();
        for (int i = 1; i < path.size(); i++) {
            Vec3 a = path.get(i - 1), b = path.get(i);
            double size = a.distanceTo(b);
            if (travelled < size) {
                var tail = new ArrayList<>(path.subList(i - 1, path.size()));
                tail.set(0, a.lerp(b, travelled / size));
                return tail;
            }
            travelled -= size;
        }
        return List.of(path.get(path.size() - 1));
    }

    Map<String, String> finalHands() { return finalHands; }
    Set<String> finalPoses() { return choreography.raised(); }

    /** Keep absolute action times, but trim ordinary movement cues at the point of a detour. */
    NpcFrame frame(UUID scene, int sequence, int blockId, List<NpcFrame.Actor> cast, Map<String, String> hands) {
        choreography = NpcChoreography.bind(block, plan, site, positions, previousPoses);
        var full = new NpcFrame(scene, sequence, plan.duration(), 0, cast, List.of(), blockId, 0,
                choreography.actions(), choreography.motions(), hands);
        // Verify all future transfers before sending even the first frame to the viewer.
        finalHands = full.handsAt(plan.duration());
        var rest = new ArrayList<NpcFrame.Cue>();
        for (var cue : plan.cues()) {
            if (cue.kind().equals("action")) continue;
            int age = elapsed - cue.at();
            if (age <= 0) rest.add(new NpcFrame.Cue(cue.kind(), cue.who(), -age, cue.duration(), cue.value(), cue.target(), cue.path()));
            else if (age < cue.duration()) {
                var path = cue.kind().equals("move") ? remainder(cue, age) : cue.path();
                rest.add(new NpcFrame.Cue(cue.kind(), cue.who(), 0, cue.duration() - age, cue.value(), cue.target(), path));
            }
        }
        return new NpcFrame(scene, sequence, plan.duration() - elapsed, 0, cast, List.copyOf(rest), blockId, elapsed,
                full.actions(), full.motions(), full.handsAt(elapsed));
    }

    /** Return true when the client needs a replacement for the unplayed suffix. */
    boolean tick(boolean pointsChanged) {
        if (++elapsed > (long) plan.duration() + 200) throw new IllegalStateException("NPC playback timed out");
        if (elapsed >= plan.duration()) return false;
        boolean changed = pointsChanged;
        for (var entry : routes.entrySet()) {
            int index = entry.getKey();
            var cue = plan.cues().get(index);
            int age = elapsed - cue.at();
            if (age < 0 || age >= cue.duration() || age % 3 != 1) continue;
            var tail = remainder(cue, age);
            var path = entry.getValue();
            var goal = path.get(path.size() - 1);
            if (tail.size() < 2 || site.clear(tail.get(0), tail.get(1), path.get(0), goal)) continue;
            var step = block.steps().get(index);
            var detour = site.route(tail.get(0), goal, (step.time() - age) * step.speed() / 20, path.get(0));
            if (detour.isEmpty()) throw new IllegalStateException("NPC route blocked");
            var replacement = new ArrayList<>(path.subList(0, path.size() - tail.size() + 1));
            replacement.addAll(detour);
            entry.setValue(replacement);
            changed = true;
        }
        if (changed) plan = block.plan(minimum, actors, site::position, routes);
        else choreography.validateContacts(block, plan, site, positions, elapsed);
        return changed;
    }
}
