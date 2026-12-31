package com.teammoeg.frostedheart.content.scenario.npc;

import com.google.gson.JsonParser;
import com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser;
import com.teammoeg.frostedheart.content.scenario.trigger.PlayerTriggers;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.io.File;
import java.util.*;

/** Standalone ScenarioScript regression tests. No client or world is needed. */
public final class NpcScriptTest {
    private static void require(boolean value) {
        if (!value) throw new AssertionError();
    }

    private static void reject(Runnable action) {
        try { action.run(); }
        catch (RuntimeException expected) { return; }
        throw new AssertionError("Invalid choreography accepted");
    }

    public static void main(String[] args) {
        var parser = new ScenarioParser();
        if (args.length > 0) {
            var script = parser.parseFile("npc/lineman", new File(args[0]));
            require(script.labels().keySet().containsAll(List.of("dispatch", "send", "listen", "report")));
        }
        String intro = """
                @npcBegin fail=out
                @npcPoint id=button from=trigger
                @npcPoint id=work slot=operate near=button
                @npcCast id=op spawn=work face=button
                @npcBlock
                """;
        String end = "@npcPlay\n@label name=out\n@npcEnd\n@end";
        parser.parseString("stage", intro + "@npcLook who=op target=button t=8\n" + end);
        reject(() -> parser.parseString("badTarget", intro + "@npcLook who=op target=missing t=8\n" + end));
        reject(() -> parser.parseString("unfinished", intro + "@npcTrack who=op\n@label name=out"));
        reject(() -> parser.parseString("mix", intro + "@npcLook who=op target=button\n@npcTrack who=op\n" + end));
        reject(() -> parser.parseString("line", intro + "hello[l]\n" + end));

        reject(() -> parser.parseString("lost", intro + "@npcLook who=op target=button\n@npcPlay\n@label name=out"));
        reject(() -> parser.parseString("pause", intro + "@npcLook who=op target=button\n@npcPlay\n@wt\n@label name=out\n@npcEnd"));
        var block = new NpcBlock();
        block.add("npctrack", Map.of("who", "lin"));
        block.add("npcmove", Map.of("to", "desk", "speed", "2", "max", "80"));
        block.add("npclook", Map.of("target", "op", "t", "6"));
        block.add("npctrack", Map.of("who", "op", "at", "6"));
        block.add("npclook", Map.of("target", "lin", "t", "8"));
        Set<String> actors = Set.of("lin", "op");
        for (int distance : new int[]{0, 3, 6, 8}) {
            var path = List.of(Vec3.ZERO, new Vec3(distance, 0, 0));
            var plan = block.plan(0, actors, id -> Vec3.ZERO, Map.of(0, path));
            require(plan.duration() == Math.max(distance * 10 + 6, 14));
            require(plan.cues().get(1).at() == distance * 10 && plan.cues().get(2).at() == 6);
            var packet = new NpcFrame(UUID.randomUUID(), 7, plan.duration(), 0,
                    List.of(new NpcFrame.Actor("op", "efe", "", Vec3.ZERO, path.get(1))), plan.cues());
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                packet.encode(buf);
                require(packet.equals(new NpcFrame(buf)) && !buf.isReadable());
            } finally { buf.release(); }
        }
        reject(() -> block.plan(0, actors, id -> Vec3.ZERO, Map.of(0, List.of(Vec3.ZERO, new Vec3(9, 0, 0)))));
        var conflict = new NpcBlock();
        conflict.add("npclook", Map.of("who", "lin", "target", "op", "t", "6"));
        conflict.add("npclook", Map.of("who", "lin", "target", "op", "at", "5"));
        reject(() -> conflict.plan(0, actors, id -> Vec3.ZERO, Map.of()));

        var reversed = new NpcBlock();
        reversed.add("npcmove", Map.of("who", "lin", "to", "b", "at", "40"));
        reversed.add("npcmove", Map.of("who", "lin", "to", "c"));
        var route = List.of(Vec3.ZERO, new Vec3(1, 0, 0));
        reject(() -> reversed.plan(0, actors, id -> Vec3.ZERO, Map.of(0, route, 1, route)));
        var action = new NpcBlock();
        action.add("npctrack", Map.of("who", "op"));
        action.add("npcpose", Map.of("pose", "press", "target", "key", "t", "12"));
        action.add("npcsound", Map.of("n", "minecraft:block.bell.use", "source", "key"));
        action.add("npcpose", Map.of("pose", "idle", "t", "6"));
        var result = action.plan(24, actors, id -> Vec3.ZERO, Map.of());
        require(result.duration() == 24 && result.cues().get(1).at() == 12 && result.cues().get(2).at() == 12);

        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var event = new NpcOrigin(Level.OVERWORLD, BlockPos.ZERO, new ResourceLocation("minecraft:stone_button"),
                Direction.UP, new Vec3(.5, .125, .5), BlockPos.ZERO.north(), "face=floor");
        var progress = new CompoundTag();
        var test = PlayerTriggers.parse(JsonParser.parseString(
                "{\"type\":\"interact\",\"block\":\"minecraft:stone_button\"}").getAsJsonObject()).bind(progress);
        var sample = new PlayerTriggers.Sample(null, Vec3.ZERO, 0, true);
        require(!test.matches(sample) && new PlayerTriggers.Interaction(null).matches(sample));
        var hits = new PlayerTriggers.Sample(null, Vec3.ZERO, 0, true, null, true, null, false, List.of(event));
        require(test.matches(hits) && event.equals(NpcOrigin.load(progress)));
        var groupState = new CompoundTag();
        var grouped = new PlayerTriggers.Group(List.of(new PlayerTriggers.Interaction(event.block()), new PlayerTriggers.Delay(3)), 2, true);
        require(!grouped.bind(groupState).matches(hits));
        require(grouped.bind(groupState).matches(new PlayerTriggers.Sample(null, Vec3.ZERO, 3, false)));
        require(event.equals(NpcOrigin.load(groupState)));
        System.out.println("NPC script, timeline, packet and trigger tests passed");
    }
}
