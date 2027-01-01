package com.teammoeg.frostedheart.content.scenario.client.npc.editor;

import com.google.gson.JsonParser;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction.Event;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction.Handoff;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Headless editor round trip. Run with the main resources on the class path. */
public final class ActionDraftTest {
    private static void check(boolean valid, String failure) {
        if (!valid) throw new AssertionError(failure);
    }

    private static void reject(Runnable operation) {
        try {
            operation.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("invalid edit accepted");
    }

    /** A blank may be configured before the first stroke, while an authored neutral key is still intentional. */
    private static void firstStrokeAfterSettings() {
        var blank = ActionDraft.blank(20);
        var configured = new NpcAction(20, true, false, blank.tracks(), blank.events(), null).scaled(30);
        var head = ActionDraft.edit(configured, "who.head", 12, new Vec3(15, 0, 0));
        check(head.tracks().size() == 1 && head.tracks().containsKey("who.head"), "placeholder claimed right arm");
        check(head.duration() == 30 && head.repeatable() && !head.smooth(), "lost draft settings");
        var keyed = ActionDraft.edit(configured, "who.right_arm", 5, Vec3.ZERO);
        var both = ActionDraft.edit(keyed, "who.head", 12, new Vec3(15, 0, 0));
        check(both.tracks().get("who.right_arm").equals(keyed.tracks().get("who.right_arm")), "lost authored arm");
        var reach = new NpcAction.Track("target", configured.tracks().get("who.right_arm").keys());
        var contact = new NpcAction(30, true, false, java.util.Map.of("who.right_arm", reach), blank.events(), null);
        check(ActionDraft.edit(contact, "who.head", 10, Vec3.ZERO).usesTarget(), "lost contact track");
    }

    /** Equal timestamps can contain duplicates, each addressable independently by its index. */
    private static void sounds() {
        var blank = ActionDraft.blank(20);
        var bell = new Event(5, "minecraft:block.bell.use", "who");
        var click = new Event(5, "minecraft:ui.button.click", "other");
        var earlier = new Event(0, "minecraft:block.bell.use", "target");
        var first = ActionDraft.event(blank, -1, bell);
        var three = ActionDraft.event(ActionDraft.event(first, -1, bell), -1, click);
        var changed = ActionDraft.event(three, 1, click);
        check(changed.events().equals(List.of(bell, click, click)), "wrong simultaneous sound replaced");
        var sorted = ActionDraft.event(changed, 2, earlier);
        check(sorted.events().equals(List.of(earlier, bell, click)), "retimed event order");
        check(ActionDraft.event(sorted, 1, null).events().equals(List.of(earlier, click)), "wrong event removed");
        check(blank.events().isEmpty() && three.events().equals(List.of(bell, bell, click)), "mutated sound history");
        reject(() -> ActionDraft.event(first, -1, null));
        reject(() -> ActionDraft.event(first, 1, click));
        reject(() -> ActionDraft.event(first, -2, click));
        reject(() -> ActionDraft.event(first, 0, new Event(20, bell.sound(), "who")));
        reject(() -> ActionDraft.event(first, 0, new Event(0, "missing_namespace", "who")));
        reject(() -> ActionDraft.event(first, -1, new Event(5, bell.sound(), "grip")));
    }

    /** The first reach or handoff can follow a sound without claiming the draft's placeholder. */
    private static void reaches(Path root) throws Exception {
        var start = ActionDraft.event(ActionDraft.blank(20), -1, new Event(3, "minecraft:ui.button.click", "who"));
        var reach = ActionDraft.reach(start, "other.left_arm", 9);
        check(reach.tracks().keySet().equals(Set.of("other.left_arm")) && reach.usesTarget(), "reach kept placeholder");
        check(ActionDraft.sample(reach, "other.left_arm", 0).x == 0 && ActionDraft.sample(reach, "other.left_arm", 9).x == 1
                && ActionDraft.sample(reach, "other.left_arm", 20).x == 0, "reach shape");
        check(ActionDraft.removeTrack(reach, "other.left_arm").equals(start), "last reach removal lost sound or blank");
        var pair = ActionDraft.handoff(start, new Handoff(10, "other.right_arm", "who.left_arm"));
        check(pair.tracks().size() == 2 && ActionDraft.handoff(pair, null).equals(start), "handoff kept placeholder");
        var tilt = new Vec3(30, 10, 0);
        var body = ActionDraft.edit(ActionDraft.edit(start, "who.body", 5, tilt), "other.body", 5, tilt);
        var posed = ActionDraft.edit(body, "who.left_arm", 4, tilt);
        var changed = ActionDraft.reach(posed, "who.left_arm", 7);
        check(changed.tracks().keySet().equals(Set.of("who.left_arm", "other.body"))
                && changed.tracks().get("other.body").equals(body.tracks().get("other.body")), "wrong torso released");
        check(!posed.usesTarget() && posed.tracks().size() == 3, "mutated pose history");
        check(ActionDraft.removeTrack(posed, "who.left_arm").equals(body), "ordinary track removal");
        ActionDraft.save(root, "station:test/reach", changed);
        check(ActionDraft.load(root, "station:test/reach").equals(changed), "reach round trip");
        reject(() -> ActionDraft.reach(start, "who.left_arm", 0));
        reject(() -> ActionDraft.reach(start, "who.left_arm", 20));
        reject(() -> ActionDraft.reach(start, "who.head", 9));
        reject(() -> ActionDraft.reach(pair, "other.left_arm", 3));
    }

    /** Conflicts are replaced together, but free joints, grip weights and independent sounds survive. */
    private static void handoffs(Path root) throws Exception {
        var pose = ActionDraft.blank(20);
        for (String bone : List.of("who.head", "other.head", "who.left_arm", "other.left_arm", "other.body", "who.right_leg"))
            pose = ActionDraft.edit(pose, bone, 4, new Vec3(10, 5, 0));
        pose = ActionDraft.reach(pose, "who.right_arm", 5);
        var bell = new Event(8, "minecraft:block.bell.use", "who");
        var before = new NpcAction(20, true, false, pose.tracks(), List.of(bell), null);
        var old = new Handoff(8, "who.right_arm", "other.left_arm");
        var pair = ActionDraft.handoff(before, old);
        check(!pair.repeatable() && !pair.smooth() && !pair.usesTarget() && pair.tracks().keySet().equals(
                Set.of("who.head", "other.head", "who.left_arm", old.from(), old.to())), "handoff conflicts or free hand");
        check(before.repeatable() && before.usesTarget() && before.tracks().size() == 7, "mutated original pose");
        for (String arm : List.of(old.from(), old.to())) {
            check(pair.tracks().get(arm).reach().equals("grip"), "missing grip");
            for (int t = 7; t <= 9; t++) check(ActionDraft.sample(pair, arm, t).x == 1, "broken hold");
        }
        var approach = ActionDraft.edit(pair, old.from(), 4, new Vec3(.25, 0, 0));
        var release = ActionDraft.edit(approach, old.to(), 12, new Vec3(.75, 0, 0));
        var cue = new Event(6, "minecraft:ui.button.click", "grip");
        var a = new Event(8, "minecraft:entity.item.pickup", "grip");
        var b = new Event(8, "minecraft:ui.button.click", "grip");
        var original = ActionDraft.event(ActionDraft.event(ActionDraft.event(release, -1, cue), -1, a), -1, b);
        var reversed = ActionDraft.handoff(original, new Handoff(8, "other.right_arm", "who.left_arm"));
        check(reversed.tracks().get("who.left_arm").equals(original.tracks().get(old.from()))
                && reversed.tracks().get("other.right_arm").equals(original.tracks().get(old.to())), "lost actor grip shapes");
        var moved = ActionDraft.handoff(reversed, new Handoff(11, "other.right_arm", "who.left_arm"));
        check(ActionDraft.sample(moved, "who.left_arm", 7).x == .25 && ActionDraft.sample(moved, "other.right_arm", 15).x == .75,
                "custom grip weights did not follow transfer");
        check(moved.events().equals(List.of(cue, bell, new Event(11, a.sound(), "grip"), new Event(11, b.sound(), "grip"))),
                "only simultaneous grip sounds should follow the transfer");
        check(original.handoff().equals(old) && original.events().equals(List.of(cue, bell, a, b)), "mutated handoff history");
        var removed = ActionDraft.handoff(moved, null);
        check(removed.handoff() == null && removed.tracks().keySet().equals(Set.of("who.head", "other.head"))
                && removed.events().equals(List.of(bell)), "removing handoff affected unrelated pose or sounds");
        ActionDraft.save(root, "station:test/handoff", moved);
        check(ActionDraft.load(root, "station:test/handoff").equals(moved), "edited handoff round trip");
        check(ActionDraft.clippedGripKeys(original, reversed) == 0 && ActionDraft.clippedGripKeys(reversed, moved) == 0,
                "unexpected loss warning while retaining weights");
        for (int t : List.of(2, 18)) {
            var edge = ActionDraft.handoff(original, new Handoff(t, old.from(), old.to()));
            check(ActionDraft.sample(edge, old.from(), t).x == 1, "edge retime");
            check(ActionDraft.clippedGripKeys(original, edge) == 1, "missing lost weight warning at timeline edge");
        }
        reject(() -> ActionDraft.handoff(original, new Handoff(1, old.from(), old.to())));
        reject(() -> ActionDraft.handoff(original, new Handoff(19, old.from(), old.to())));
        reject(() -> ActionDraft.handoff(original, new Handoff(5, old.from(), "who.left_arm")));
        reject(() -> ActionDraft.handoff(original, new Handoff(5, old.from(), "other.head")));
        reject(() -> ActionDraft.removeTrack(original, old.to()));
    }

    public static void main(String[] args) throws Exception {
        firstStrokeAfterSettings();
        Path root = Files.createTempDirectory(Files.createDirectories(Path.of("build")), "npc-action-editor-");
        sounds();
        reaches(root);
        handoffs(root);
        var wave = ActionDraft.load(root, ActionDraft.DEFAULT_ID);
        check(wave.repeatable() && wave.duration() == 32, "missing bundled wave");
        var start = ActionDraft.blank(20);
        var tilt = new Vec3(45, -20, 10);
        var edited = ActionDraft.edit(start, "who.head", 10, tilt);
        check(edited.tracks().size() == 1 && ActionDraft.sample(edited, "who.head", 10).equals(tilt), "insert");
        check(ActionDraft.sample(edited, "who.head", 5).equals(tilt.scale(.5)), "editor sampling");
        check(ActionDraft.edit(edited, "who.head", 0, tilt) == edited, "endpoint changed");
        var correction = ActionDraft.edit(edited, "who.head", 10, tilt.scale(2));
        check(correction.tracks().get("who.head").keys().size() == 3, "duplicate key");
        var arm = ActionDraft.edit(correction, "other.left_arm", 8, tilt);
        check(arm.usesOther() && ActionDraft.edit(arm, "other.left_arm", 8, null).equals(correction), "remove track");
        var swap = ActionDraft.load(root, "twr:social/hand_over");
        NpcAction draft = ActionDraft.edit(swap, "who.head", 9, tilt).scaled(52);
        check(draft.handoff().at() == 26 && draft.events().get(0).at() == 26, "transfer and sound out of sync");
        String id = "station:rehearsal/lantern";
        Path path = ActionDraft.save(root, id, draft);
        check(path.equals(Path.of("npc_action_pack/data/station/scenario/npc_actions/rehearsal/lantern.json")), "pack layout");
        var meta = JsonParser.parseString(Files.readString(root.resolve("npc_action_pack/pack.mcmeta"))).getAsJsonObject();
        check(meta.getAsJsonObject("pack").get("pack_format").getAsInt() == 15, "pack format");
        check(ActionDraft.load(root, id).equals(draft), "lost channels on export");
        ActionDraft.save(root, ActionDraft.DEFAULT_ID, edited);
        check(ActionDraft.load(root, ActionDraft.DEFAULT_ID).equals(edited), "local edit should override bundled example");
        try {
            ActionDraft.file(root, "twr:../escape");
            throw new AssertionError("invalid resource path accepted");
        } catch (IllegalArgumentException expected) {
            check(!Files.exists(root.resolve("escape.json")), "invalid path wrote a file");
        }
        System.out.println("NPC editor keys, two actors, handoff, sound and data pack export passed");
    }
}
