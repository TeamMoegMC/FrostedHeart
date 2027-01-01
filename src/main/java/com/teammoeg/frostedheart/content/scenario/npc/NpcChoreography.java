package com.teammoeg.frostedheart.content.scenario.npc;

import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Binds a timed block to the actors' actual positions. Only tracks writing the same joint conflict. */
record NpcChoreography(Map<String, NpcAction> actions, List<NpcFrame.Motion> motions, Set<String> raised) {
    private record Lock(int index, int from, int until, String name) {}

    private static void reserve(Map<String, List<Lock>> busy, String channel, int index, NpcFrame.Cue cue) {
        if (cue.duration() == 0) return;
        var locks = busy.computeIfAbsent(channel, ignored -> new ArrayList<>());
        String name = cue.kind().equals("action") ? cue.value() : cue.kind();
        int end = cue.at() + cue.duration();
        for (var lock : locks) {
            if (lock.index == index) return;
            if (lock.from < end && cue.at() < lock.until)
                throw new IllegalArgumentException(channel + " used by " + lock.name + " (#" + (lock.index + 1)
                        + ") and " + name + " (#" + (index + 1) + ") at [" + Math.max(lock.from, cue.at())
                        + ", " + Math.min(lock.until, end) + ")");
        }
        locks.add(new Lock(index, cue.at(), end, name));
    }

    /** Look up the last completed walk, even if the script listed parallel actions out of time order. */
    private static Vec3 feet(Map<String, Vec3> start, List<NpcFrame.Cue> cues, String actor, int at) {
        Vec3 foot = start.get(actor);
        for (var cue : cues) {
            if (cue.kind().equals("move") && cue.who().equals(actor) && cue.at() + cue.duration() <= at)
                foot = cue.path().get(cue.path().size() - 1);
        }
        return foot;
    }

    /** Walk and gaze are locked for a reach. Check the same shoulders if the room changes mid-action. */
    private static Vec3 contact(NpcBlock block, List<NpcFrame.Cue> cues, int i, NpcSite site, Map<String, Vec3> positions) {
        var call = block.calls().get(i);
        var cue = cues.get(i);
        var exchange = call.action().handoff();
        if (exchange != null) return site.grip(feet(positions, cues, cue.who(), cue.at()),
                feet(positions, cues, call.other(), cue.at()), exchange);
        for (var entry : call.action().tracks().entrySet()) {
            if (!entry.getValue().reach().equals("target")) continue;
            String bone = entry.getKey();
            String actor = bone.startsWith("who.") ? cue.who() : call.other();
            site.checkTouch(feet(positions, cues, actor, cue.at()), block.steps().get(i).target(), bone);
        }
        return Vec3.ZERO;
    }

    void validateContacts(NpcBlock block, NpcBlock.Plan plan, NpcSite site, Map<String, Vec3> positions, int elapsed) {
        for (var motion : motions) {
            if (motion.at() > elapsed) break;
            var action = actions.get(motion.id());
            int age = elapsed - motion.at();
            if (age >= plan.cues().get(motion.index()).duration()) continue;
            if (age % 3 == 0 || action.handoff() != null && age == action.handoff().at())
                contact(block, plan.cues(), motion.index(), site, positions);
        }
    }

    static NpcChoreography bind(NpcBlock block, NpcBlock.Plan plan, NpcSite site, Map<String, Vec3> positions,
                                Set<String> previousPoses) {
        Map<String, List<Lock>> busy = new HashMap<>();
        Map<String, NpcAction> clips = new LinkedHashMap<>();
        List<NpcFrame.Motion> motions = new ArrayList<>();
        Set<String> poses = new HashSet<>(previousPoses);
        var cues = plan.cues();
        // Process pose state chronologically so that an idle transition can release a held pose.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < cues.size(); ++i) order.add(i);
        order.sort(Comparator.comparingInt(i -> cues.get(i).at()));
        for (int i : order) {
            var cue = cues.get(i);
            String who = cue.who();
            switch (cue.kind()) {
                case "move" -> {
                    reserve(busy, who + ".left_leg", i, cue);
                    reserve(busy, who + ".right_leg", i, cue);
                    reserve(busy, who + ".walk", i, cue);
                }
                case "look" -> reserve(busy, who + ".gaze", i, cue);
                case "pose" -> {
                    reserve(busy, who + ".right_arm", i, cue);
                    reserve(busy, who + ".body", i, cue);
                    if (cue.value().equals("idle")) poses.remove(who);
                    else poses.add(who);
                }
                case "action" -> {
                    var call = block.calls().get(i);
                    NpcAction action = call.action();
                    clips.putIfAbsent(call.id(), action);
                    Vec3 target = cue.path().isEmpty() ? Vec3.ZERO : cue.path().get(0);
                    for (var entry : action.tracks().entrySet()) {
                        String bone = entry.getKey();
                        String actor = bone.startsWith("who.") ? who : call.other();
                        String part = bone.substring(bone.indexOf('.'));
                        reserve(busy, actor + part, i, cue);
                        if (entry.getValue().reach().isEmpty()) continue;
                        if (poses.contains(actor)) throw new IllegalStateException("Return " + actor + " to idle before " + call.id());
                        reserve(busy, actor + ".walk", i, cue);
                        reserve(busy, actor + ".body", i, cue);
                        reserve(busy, actor + ".gaze", i, cue);
                    }
                    Vec3 grip = contact(block, cues, i, site, positions);
                    motions.add(new NpcFrame.Motion(i, call.id(), who, call.other(), cue.at(), call.repeat(), target, grip));
                }
            }
        }
        return new NpcChoreography(Map.copyOf(clips), List.copyOf(motions), Set.copyOf(poses));
    }
}
