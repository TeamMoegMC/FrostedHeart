package com.teammoeg.frostedheart.content.scenario.npc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Exercise the real block outlines, support surfaces and loaded-only level used by NPC staging. */
@GameTestHolder("frostedheart_scenario")
@PrefixGameTestTemplate(false)
public class NpcSiteGameTests {
    @GameTest(template = "phase0a_empty")
    public static void switchboard(GameTestHelper helper) {
        var level = helper.getLevel();
        var viewer = FakePlayerFactory.getMinecraft(level);
        BlockPos base = helper.absolutePos(new BlockPos(2, 2, 2));
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 9; z++) for (int y = 0; y <= 4; y++) {
            if (x == 0 || x == 8 || y == 0 || y == 4 || z == 0 || z == 9)
                level.setBlock(base.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2);
        }
        var key = base.offset(4, 2, 1);
        var bell = base.offset(5, 1, 2);
        var door = base.offset(4, 1, 9);
        var button = Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL)
                .setValue(ButtonBlock.FACING, Direction.SOUTH);
        level.setBlock(key, button, 2);
        level.setBlock(base.offset(1, 2, 7), button.setValue(ButtonBlock.FACING, Direction.EAST), 2);
        level.setBlock(bell, Blocks.BELL.defaultBlockState(), 2);
        var lower = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        level.setBlock(door, lower, 2);
        level.setBlock(door.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);

        var foot = base.offset(4, 1, 4);
        var hit = new NpcOrigin(level.dimension(), key, BuiltInRegistries.BLOCK.getKey(button.getBlock()),
                Direction.SOUTH, new Vec3(.5, .5, .125), foot, NpcSite.orientation(button));
        checkActions(helper, hit);
        var saved = new CompoundTag();
        hit.save(saved);
        var site = new NpcSite(viewer, NpcOrigin.load(saved));
        site.point(Map.of("id", "key", "from", "trigger"));
        site.point(Map.of("id", "ring", "block", "minecraft:bell", "near", "key", "fallback", "key"));
        site.point(Map.of("id", "work", "slot", "operate", "near", "key"));
        site.point(Map.of("id", "desk", "slot", "visitor", "near", "key"));
        site.point(Map.of("id", "entry", "slot", "entrance", "near", "desk", "fallback", "desk"));
        site.limit("entry", 8);
        site.resolve();
        Vec3 old = site.position("key");
        helper.assertTrue(BlockPos.containing(old).equals(key), "lost the exact button on resume");
        helper.assertTrue(new AABB(bell).inflate(1e-5).contains(site.position("ring")), "failed to pair nearby bell");
        Vec3 start = site.position("entry"), goal = site.position("desk");
        var path = site.route(start, goal, 8);
        helper.assertTrue(path.size() >= 4 && path.get(0).equals(start) && path.get(path.size() - 1).equals(goal),
                "missing route from inside the door to the visitor");
        helper.assertTrue(site.route(start, goal, .5).isEmpty(), "ignored the walking budget");
        for (int i = 1; i < path.size(); i++)
            helper.assertTrue(site.clear(path.get(i - 1), path.get(i), start, goal), "a planned route blocked itself");

        Vec3 moving = start.lerp(path.get(1), .25);
        BlockPos obstruction = BlockPos.containing(path.get(2));
        level.setBlock(obstruction, Blocks.STONE.defaultBlockState(), 2);
        var detour = site.route(moving, goal, 16, start);
        helper.assertTrue(!detour.isEmpty() && detour.get(0).equals(moving) && !detour.contains(path.get(2)),
                "detour crossed an obstruction or restarted at the door");
        level.setBlock(obstruction, Blocks.AIR.defaultBlockState(), 2);

        // Give the bell a second, equally near button and block the door from inside.
        level.setBlock(base.offset(6, 2, 1), button, 2);
        level.setBlock(door.north(), Blocks.STONE.defaultBlockState(), 2);
        var crowded = new NpcSite(viewer, hit);
        crowded.point(Map.of("id", "key", "from", "trigger"));
        crowded.point(Map.of("id", "ring", "block", "minecraft:bell", "near", "key", "fallback", "key"));
        crowded.point(Map.of("id", "desk", "slot", "visitor", "near", "key"));
        crowded.point(Map.of("id", "entry", "slot", "entrance", "near", "desk", "fallback", "desk"));
        crowded.resolve();
        helper.assertTrue(crowded.position("entry").equals(crowded.position("desk")), "used a blocked door");
        helper.assertTrue(crowded.position("ring").equals(crowded.position("key")), "used an ambiguous bell");

        level.setBlock(key, button.setValue(ButtonBlock.POWERED, true), 2);
        level.setBlock(bell, Blocks.AIR.defaultBlockState(), 2);
        site.validate();
        helper.assertTrue(site.position("key").z < old.z, "did not reproject the pressed button");
        helper.assertTrue(site.position("ring").equals(site.position("key")), "lost bell did not alias the key");
        var ambiguous = new NpcSite(viewer, new NpcOrigin(level.dimension(), null, null, null, null, foot, ""));
        ambiguous.point(Map.of("id", "key", "block", "minecraft:stone_button"));
        expectFailure(helper, ambiguous::resolve, "selected one of several unanchored buttons");
        level.setBlock(key, Blocks.AIR.defaultBlockState(), 2);
        expectFailure(helper, site::validate, "silently changed to the other button");
        helper.succeed();
    }

    /** Exercise actual datapack loading, joint placement, equipment reservation and contact geometry. */
    private static void checkActions(GameTestHelper helper, NpcOrigin hit) {
        var catalog = NpcActionRegistry.snapshot();
        helper.assertTrue(catalog.keySet().containsAll(List.of("twr:gesture/nod", "twr:gesture/wave", "twr:cold/shiver",
                "twr:work/tap", "twr:social/hand_over")), "missing action resources");
        var site = new NpcSite(FakePlayerFactory.getMinecraft(helper.getLevel()), hit);
        site.point(Map.of("id", "key", "from", "trigger"));
        site.point(Map.of("id", "desk", "slot", "visitor", "near", "key"));
        site.point(Map.of("id", "mate", "slot", "partner", "near", "desk"));
        site.resolve();
        site.validate();
        var positions = Map.of("lin", site.position("desk"), "op", site.position("mate"));
        var block = new NpcBlock(catalog);
        block.add("npcaction", Map.of("who", "lin", "id", "twr:social/hand_over", "other", "op"));
        var flight = new NpcFlight(block, 0, positions.keySet(), site, Map.of(), positions, Set.of());
        var scene = UUID.randomUUID();
        var hands = Map.of("lin.right_arm", "minecraft:lantern");
        expectFailure(helper, () -> flight.frame(scene, 1, 1, List.of(), Map.of()), "empty hand transferred a prop");
        expectFailure(helper, () -> flight.frame(scene, 1, 1, List.of(), Map.of("lin.right_arm", "minecraft:lantern",
                "op.left_arm", "minecraft:stick")), "occupied receiving hand lost its prop");
        var first = flight.frame(scene, 1, 1, List.of(), hands);
        helper.assertTrue(first.cues().isEmpty() && first.motions().size() == 1 && first.duration() == 26, "invalid paired frame");
        for (int t = 1; t <= 14; t++) {
            flight.tick(t >= 12);
            if (t < 12) continue;
            var frame = flight.frame(scene, t + 1, 1, List.of(), hands);
            helper.assertTrue(frame.elapsed() == t && frame.motions().equals(first.motions()), "replan restarted the action");
            helper.assertTrue(frame.hands().equals(first.handsAt(t)) && frame.handsAt(26).equals(Map.of("op.left_arm", "minecraft:lantern")),
                    "replan lost the transfer at tick " + t);
        }
        Vec3 left = site.grip(positions.get("lin"), positions.get("op"), new NpcAction.Handoff(13, "other.right_arm", "who.left_arm"));
        helper.assertTrue(left.distanceTo(first.motions().get(0).grip()) > .5, "opposite hands used the same grip");
        var contact = BlockPos.containing(first.motions().get(0).grip());
        var saved = helper.getLevel().getBlockState(contact);
        helper.getLevel().setBlock(contact, Blocks.STONE.defaultBlockState(), 2);
        try {
            expectFailure(helper, () -> flight.tick(false), "new obstruction did not interrupt the live grip");
        } finally {
            helper.getLevel().setBlock(contact, saved, 2);
        }
        var touch = new NpcSite(FakePlayerFactory.getMinecraft(helper.getLevel()), hit);
        touch.point(Map.of("id", "key", "from", "trigger"));
        touch.point(Map.of("id", "work", "slot", "operate", "near", "key"));
        touch.resolve();
        touch.checkTouch(touch.position("work"), "key", "who.right_arm");
        expectFailure(helper, () -> touch.checkTouch(touch.position("work").add(3, 0, 0), "key", "who.right_arm"),
                "out-of-range hand reached the button");
    }

    @GameTest(template = "phase0a_empty")
    public static void unloadedOrigin(GameTestHelper helper) {
        var level = helper.getLevel();
        var chunks = level.getChunkSource();
        BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(1_000_000, 0, 1_000_000);
        var origin = new NpcOrigin(level.dimension(), null, null, null, null, far, "");
        var site = new NpcSite(FakePlayerFactory.getMinecraft(level), origin);
        site.point(Map.of("id", "key", "block", "minecraft:stone_button"));
        expectFailure(helper, site::resolve, "resolved an unloaded room");
        helper.assertTrue(chunks.getChunkNow(far.getX() >> 4, far.getZ() >> 4) == null, "NPC scan loaded terrain");
        helper.succeed();
    }

    private static void expectFailure(GameTestHelper helper, Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalStateException expected) {
            return;
        }
        helper.fail(message);
    }
}
