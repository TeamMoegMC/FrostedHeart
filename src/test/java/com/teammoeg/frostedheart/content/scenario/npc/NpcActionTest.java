package com.teammoeg.frostedheart.content.scenario.npc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Standalone regression checks against the actual bundled action data. */
public final class NpcActionTest {
    private static void require(boolean passed, String context) {
        if (!passed) throw new AssertionError(context);
    }

    private static void reject(Runnable test) {
        try { test.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid NPC action accepted");
    }

    private static void invalid(NpcAction source, Consumer<JsonObject> edit) {
        JsonObject json = source.toJson();
        edit.accept(json);
        reject(() -> NpcAction.parse(json));
    }

    private static NpcAction fixture(Path root, String name) throws IOException {
        NpcAction action = NpcAction.parse(JsonParser.parseString(Files.readString(root.resolve(name + ".json"))));
        require(NpcAction.parse(JsonParser.parseString(action.toJson().toString())).equals(action), name + " JSON round trip");
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            action.write(buffer);
            require(NpcAction.read(buffer).equals(action) && !buffer.isReadable(), name + " network round trip");
        } finally { buffer.release(); }
        return action;
    }

    public static void main(String[] args) throws IOException {
        Path root = Path.of(args.length > 0 ? args[0] : "src/main/resources/data/twr/scenario/npc_actions");
        var nod = fixture(root, "gesture/nod");
        var tap = fixture(root, "work/tap");
        var exchange = fixture(root, "social/hand_over");
        fixture(root, "gesture/wave");
        fixture(root, "cold/shiver");

        var head = nod.tracks().get("who.head");
        require(nod.smooth() && nod.repeatable() && !nod.usesOther() && !nod.usesTarget(), "nod defaults");
        require(head.sample(1, true).x == 17 * 0.15625 && head.sample(1, false).x == 4.25, "curves");
        require(head.sample(9, true).x == -3 && head.sample(12, true).x == 0, "exact key sampling");
        require(nod.scaled(12) == nod && nod.scaled(24).tracks().get("who.head").sample(8, true).x == 17,
                "unchanged and expanded clips");
        require(tap.usesTarget() && !tap.usesOther() && tap.scaled(9).events().get(0).at() == 4
                && tap.scaled(9).tracks().get("who.right_arm").keys().get(1).at() == 4, "same rounding for contact and sound");
        require(exchange.usesOther() && !exchange.usesTarget() && exchange.scaled(52).handoff().at() == 26,
                "both hands use the scaled grip");
        var events = new NpcAction(12, false, false, nod.tracks(), List.of(
                new NpcAction.Event(11, "minecraft:block.bell.use", "other"),
                new NpcAction.Event(2, "minecraft:block.bell.use", "target"),
                new NpcAction.Event(2, "minecraft:block.bell.use", "who")), null);
        require(events.usesOther() && events.usesTarget() && events.events().stream().map(NpcAction.Event::source).toList()
                .equals(List.of("target", "who", "other")), "event bindings and stable order");
        reject(() -> events.scaled(5)); // Sound at 11/12 would fall outside the shortened cycle.
        reject(() -> nod.scaled(1)); // The keys collide.
        reject(() -> exchange.scaled(6)); // Distinct keys survive but the contact window does not.

        invalid(nod, j -> j.addProperty("format", 2));
        invalid(nod, j -> j.addProperty("duration", 12.5));
        invalid(nod, j -> j.addProperty("repeatable", "false"));
        invalid(nod, j -> j.addProperty("typo", 1));
        invalid(nod, j -> j.addProperty("curve", "unknown"));
        invalid(nod, j -> j.getAsJsonObject("tracks").add("who.wrist", j.getAsJsonObject("tracks").remove("who.head")));
        invalid(nod, j -> j.getAsJsonObject("tracks").getAsJsonObject("who.head").getAsJsonArray("rotate").remove(0));
        invalid(nod, j -> j.getAsJsonObject("tracks").getAsJsonObject("who.head").addProperty("reach", "grip"));
        invalid(tap, j -> j.getAsJsonObject("tracks").add("who.head", j.getAsJsonObject("tracks").remove("who.right_arm")));
        invalid(tap, j -> j.getAsJsonObject("tracks").add("who.body",
                JsonParser.parseString("{\"rotate\":[[0,0,0,0],[7,12,0,0],[18,0,0,0]]}")));
        invalid(tap, j -> j.getAsJsonObject("tracks").getAsJsonObject("who.right_arm")
                .add("weight", JsonParser.parseString("[[0,0],[8,1.1],[18,0]]")));
        invalid(tap, j -> j.getAsJsonArray("events").get(0).getAsJsonObject().addProperty("at", 18));
        invalid(tap, j -> j.getAsJsonArray("events").get(0).getAsJsonObject().addProperty("sound", "missing_namespace"));
        invalid(exchange, j -> j.remove("handoff"));
        invalid(exchange, j -> j.addProperty("repeatable", true));
        invalid(exchange, j -> j.getAsJsonObject("handoff").addProperty("at", 11));
        invalid(exchange, j -> j.getAsJsonObject("handoff").addProperty("to", "who.right_arm"));

        var registry = new NpcActionRegistry();
        registry.apply(Map.of("twr:gesture/nod", nod), ResourceManager.Empty.INSTANCE, InactiveProfiler.INSTANCE);
        var runningScene = NpcActionRegistry.snapshot();
        registry.apply(registry.prepare(ResourceManager.Empty.INSTANCE, InactiveProfiler.INSTANCE),
                ResourceManager.Empty.INSTANCE, InactiveProfiler.INSTANCE);
        require(runningScene.get("twr:gesture/nod") == nod && NpcActionRegistry.snapshot().isEmpty(), "reload isolation");
        System.out.println("NPC action data, timing, bindings, packets and reload checks passed");
    }
}
