package com.teammoeg.frostedheart.content.scenario.npc;

import com.google.gson.JsonParser;
import com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

import java.nio.file.*;
import java.util.*;

/** A standalone compatibility test for script parsing, parallel channels and resuming a two-handed scene. */
public final class NpcChoreographyTest {
    private static void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static void reject(Runnable test) {
        try { test.run(); } catch (IllegalArgumentException | IllegalStateException expected) { return; }
        throw new AssertionError("Invalid action was accepted");
    }

    public static void main(String[] args) throws Exception {
        var parser = new ScenarioParser();
        for (String name : List.of("lineman", "handover", "switch"))
            parser.parseFile("npc/" + name, Path.of("docs/scenario/examples/" + name + ".ks").toFile());
        Map<String, NpcAction> clips = new HashMap<>();
        Path root = Path.of("src/main/resources/data/twr/scenario/npc_actions");
        for (String name : List.of("gesture/nod", "gesture/wave", "cold/shiver", "work/tap", "social/hand_over"))
            clips.put("twr:" + name, NpcAction.parse(JsonParser.parseString(Files.readString(root.resolve(name + ".json")))));
        for (String invalid : List.of(":nod", "twr:", "nod"))
            reject(() -> new NpcBlock().add("npcaction", Map.of("id", invalid, "who", "op")));
        var block = new NpcBlock(clips);
        block.add("npcaction", Map.of("who", "op", "id", "twr:gesture/nod", "repeat", "2", "t", "16"));
        block.add("npcaction", Map.of("who", "op", "id", "twr:gesture/wave"));
        block.add("npclook", Map.of("who", "op", "target", "lin"));
        var actors = Set.of("op", "lin");
        var plan = block.plan(0, actors, id -> Vec3.ZERO, Map.of());
        var motion = NpcChoreography.bind(block, plan, null, Map.of(), Set.of());
        require(plan.duration() == 32 && motion.motions().size() == 2, "parallel channels or timing");
        reject(() -> block.add("npcaction", Map.of("id", "twr:work/tap", "who", "op")));
        reject(() -> block.add("npcaction", Map.of("id", "twr:social/hand_over", "who", "op", "other", "op")));
        reject(() -> block.add("npcaction", Map.of("id", "twr:social/hand_over", "who", "op", "other", "lin", "repeat", "2")));
        block.add("npcaction", Map.of("id", "twr:gesture/nod", "who", "op", "at", "31"));
        reject(() -> NpcChoreography.bind(block, block.plan(0, actors, id -> Vec3.ZERO, Map.of()), null, Map.of(), Set.of()));
        var ordered = new NpcBlock(clips);
        ordered.add("npctrack", Map.of("who", "op"));
        ordered.add("npcaction", Map.of("id", "twr:cold/shiver", "repeat", "2"));
        ordered.add("npclook", Map.of("target", "key", "t", "6"));
        ordered.add("npcaction", Map.of("id", "twr:work/tap", "target", "key"));
        ordered.add("npcaction", Map.of("id", "twr:gesture/nod", "t", "16"));
        var orderedPlan = ordered.plan(0, actors, id -> Vec3.ZERO, Map.of());
        require(orderedPlan.duration() == 72 && orderedPlan.cues().get(2).at() == 38, "sequential action timing");
        var give = clips.get("twr:social/hand_over");
        var frame = new NpcFrame(UUID.randomUUID(), 5, 14, 0, List.of(
                new NpcFrame.Actor("op", "efe", "", "minecraft:stick", Vec3.ZERO, Vec3.ZERO)), List.of(), 4, 12,
                Map.of("give", give), List.of(new NpcFrame.Motion(2, "give", "lin", "op", 0, 1, Vec3.ZERO, new Vec3(1, 2, 3))),
                Map.of("lin.right_arm", "minecraft:lantern", "lin.left_arm", "minecraft:stick"));
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            frame.encode(buf);
            var copy = new NpcFrame(buf);
            require(copy.equals(frame) && !buf.isReadable(), "lost network fields");
            require(copy.handsAt(12).equals(frame.hands()), "early handoff");
            require(copy.handsAt(13).equals(Map.of("op.left_arm", "minecraft:lantern", "lin.left_arm", "minecraft:stick")), "bad ownership");
            require(copy.handsAt(26).equals(copy.handsAt(13)), "non-idempotent ownership");
        } finally { buf.release(); }
        System.out.println("NPC script compatibility, action scheduling, handoff and frame round-trip passed");
    }
}
