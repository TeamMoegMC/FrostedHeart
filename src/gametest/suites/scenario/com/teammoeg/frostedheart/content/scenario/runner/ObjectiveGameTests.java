package com.teammoeg.frostedheart.content.scenario.runner;

import java.util.Map;
import com.google.gson.JsonParser;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveRegistry;
import com.teammoeg.frostedheart.content.scenario.parser.providers.StringScenarioProvider;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_scenario")
@PrefixGameTestTemplate(false)
public class ObjectiveGameTests {
    private static final String ID = "test:rescue";

    /** A team briefing inherits its quest in visibility and nested conditions without rewriting the source JSON. */
    @GameTest(template = "phase0a_empty")
    public static void boundTeamBriefing(GameTestHelper helper) {
        if (com.teammoeg.chorda.CompatModule.isFTBQLoaded()) {
            var json = JsonParser.parseString("""
                    {"team":true,"participant_flag":"landed","ftb_quest":"0123456789ABCDEF",
                     "visible_when":{"type":"quest_ready"},"initial":"collect","stages":{"collect":{"triggers":[
                      {"id":"done","condition":{"type":"all","conditions":[
                       {"type":"task_team_complete","task":0},{"type":"quest_complete"}]}}
                     ]}}}
                    """).getAsJsonObject();
            var def = ObjectiveRegistry.parse(ID, json);
            helper.assertTrue(def.team() && def.participantFlag().equals("landed")
                    && def.ftbQuest().equals("0123456789ABCDEF"), "missing briefing scope or binding");
            helper.assertTrue(!json.getAsJsonObject("visible_when").has("quest"), "mutated visibility condition");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void objectiveLifecycle(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var conductor = new ScenarioConductor();
        conductor.init(player, "en_us");
        conductor.enableActs();
        var def = ObjectiveRegistry.parse(ID, JsonParser.parseString("""
                {"hint":"Listen","initial":"first","visible_when":{"type":"flag","name":"radio"},"stages":{
                 "first":{"description":"First","triggers":[
                   {"id":"secret","visible":false,"condition":{"type":"delay","ticks":3},"next":"$fail"},
                   {"id":"rescue","priority":5,"condition":{"type":"and","accumulate":true,
                    "conditions":[{"type":"interact"},{"type":"delay","ticks":3}]},
                    "progress":"{count}/{required}","next":"last"}]},
                 "last":{"description":"Last","triggers":[
                   {"id":"end","condition":{"type":"delay","ticks":1}}]}}}
                """).getAsJsonObject());
        var defs = Map.of(ID, def);
        var manager = conductor.objectives;
        manager.advance(player, defs);
        helper.assertTrue(manager.snapshot(player).isEmpty(), "premature visibility");
        ((ActScenarioContext)conductor.getContext()).flags.set("radio", true, 0);
        manager.advance(player, defs);
        helper.assertTrue(manager.snapshot(player).getCompound(ID).getBoolean("tracked"), "new task not tracked");
        manager.interact();
        manager.advance(player, defs);
        var lines = manager.snapshot(player).getCompound(ID).getList("lines", Tag.TAG_COMPOUND);
        helper.assertTrue(lines.size() == 1 && lines.getCompound(0).getString("progress").equals("1/2"),
                "hidden edge or group count");
        var children = lines.getCompound(0).getList("children", Tag.TAG_COMPOUND);
        helper.assertTrue(manager.snapshot(player).getCompound(ID).getString("hint").equals("Listen")
                && children.size() == 2 && children.getCompound(0).getBoolean("done")
                && !children.getCompound(1).getBoolean("done")
                && children.getCompound(1).getString("icon").equals("minecraft:clock"), "hint or condition icons");
        CompoundTag saved = new CompoundTag();
        conductor.save(saved, false);
        var restored = new ScenarioConductor();
        restored.load(saved, false);
        restored.init(player, "en_us");
        manager = restored.objectives;
        manager.advance(player, defs);
        manager.advance(player, defs);
        var row = manager.snapshot(player).getCompound(ID);
        helper.assertTrue(row.getBoolean("tracked") && row.getString("stage").equals("Last"), "priority or persistence");
        manager.advance(player, defs);
        manager.action(ID, "archive");
        row = manager.snapshot(player).getCompound(ID);
        helper.assertTrue(row.getString("status").equals("completed") && row.getBoolean("archived")
                && !row.getBoolean("tracked"), "terminal state");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void objectiveScriptResume(GameTestHelper helper) {
        FHScenario.registerScenarioProvider(new StringScenarioProvider() {
            public String getName() { return "objective_fixture"; }
            public String get(String path, Map<String,String> args) {
                return path.equals("objective_fixture") ? """
                        *note
                        @eval exp="global.rewards = (global.rewards || 0) + 1"
                        @save name=afterReward
                        @objectiveHint text="Reply now"
                        @eval exp="localScore = 5"
                        @end
                        *finish
                        @if exp="localScore == 5"
                        @end next=$complete
                        @endif
                        @end
                        """ : null;
            }
        });
        var def = ObjectiveRegistry.parse(ID, JsonParser.parseString("""
                {"initial":"a","stages":{"a":{"triggers":[
                 {"id":"note","mode":"event","priority":2,"script":"objective_fixture#note","condition":{"type":"delay","ticks":1}},
                 {"id":"finish","script":"objective_fixture#finish","condition":{"type":"delay","ticks":1},"next":"$fail"}
                ]}}}
                """).getAsJsonObject());
        var defs = Map.of(ID, def);
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var c = new ScenarioConductor();
        c.init(player, "en_us");
        c.enableActs();
        for (int i = 0; i < 3; i++) {
            c.beginTick(3);
            c.objectives.advance(player, defs);
            c.tickActs();
        }
        helper.assertTrue(c.getContext().getVarData().get("rewards") == 1, "first script did not execute");
        var saved = new CompoundTag();
        c.save(saved, false);
        c = new ScenarioConductor();
        c.load(saved, false);
        c.init(player, "en_us");
        c.enableActs();
        for (int i = 0; i < 12; i++) {
            c.beginTick(3);
            c.objectives.advance(player, defs);
            c.tickActs();
        }
        helper.assertTrue(c.getContext().getVarData().get("rewards") == 1, "duplicate reward after reload");
        helper.assertTrue(c.objectives.snapshot(player).getCompound(ID).getString("hint").equals("Reply now"), "script hint");
        helper.assertTrue(c.objectives.snapshot(player).getCompound(ID).getString("status").equals("completed"),
                "event resume, objective scope or script override failed");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void objectiveDebug(GameTestHelper helper) {
        var player = new net.minecraftforge.common.util.FakePlayer(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "ScenarioDebug")) {
            boolean admin;
            @Override public boolean hasPermissions(int level) { return admin; }
        };
        var c = new ScenarioConductor();
        c.init(player, "en_us");
        var manager = c.objectives;
        var def = ObjectiveRegistry.parse(ID, JsonParser.parseString("""
                {"initial":"a","visible_when":{"type":"flag","name":"locked"},"stages":{
                  "a":{"triggers":[{"id":"secret","visible":false,"condition":{"type":"interact"},"next":"b"}]},
                  "b":{"triggers":[{"id":"secret","condition":{"type":"interact"}}]}}}
                """).getAsJsonObject());
        var defs = Map.of(ID, def);
        manager.advance(player, defs);
        var before = manager.save();
        helper.assertTrue(!manager.setDebug(player, true), "non-admin debug");
        player.admin = true;
        manager.setDebug(player, true);
        helper.assertTrue(!manager.snapshot(player).contains(ID), "default view leaked hidden task");
        manager.debugAction(player, "", "all");
        var row = manager.snapshot(player).getCompound(ID);
        var button = row.getList("lines", Tag.TAG_COMPOUND).getCompound(0).getString("button");
        helper.assertTrue(!button.isEmpty() && row.getString("status").equals("locked")
                && before.equals(manager.save()), "preview changed progress");
        player.admin = false;
        manager.debugAction(player, ID, button);
        helper.assertTrue(before.equals(manager.save()) && manager.snapshot(player).isEmpty(), "revocation failed");
        player.admin = true;
        manager.debugAction(player, ID, button);
        manager.debugAction(player, ID, button);
        helper.assertTrue(manager.save().getCompound(ID).getString("stage").equals("b")
                && !manager.save().getCompound(ID).contains("result"), "stale click advanced twice");
        manager.debugAction(player, ID, row.getString("reset"));
        helper.assertTrue(manager.save().getCompound(ID).getString("stage").equals("b"), "stale task reset");
        c.objective(ID).variables(c.getContext()).set("score", 9);
        c.getContext().getVarData().set("score", 4);
        manager.action(ID, "track");
        manager.interact();
        manager.advance(player, defs);
        manager.action(ID, "archive");
        row = manager.snapshot(player).getCompound(ID);
        helper.assertTrue(row.getBoolean("archived") && row.contains("reset")
                && !row.getList("lines", Tag.TAG_COMPOUND).getCompound(0).contains("reset"), "terminal reset controls");
        manager.debugAction(player, ID, row.getString("reset"));
        manager.advance(player, defs);
        row = manager.snapshot(player).getCompound(ID);
        helper.assertTrue(row.getString("status").equals("locked") && !row.getBoolean("archived")
                && !c.objective(ID).variables(c.getContext()).containsPath("score")
                && c.getContext().getVarData().get("score") == 4, "task reset did not restore initial scope");
        manager.setDebug(player, false);
        helper.assertTrue(!manager.snapshot(player).contains("$debug"), "debug not disabled");
        helper.succeed();
    }

    /** Only a fresh unlock fills an empty tracker. Reopening a save does not reselect an old task. */
    @GameTest(template = "phase0a_empty")
    public static void objectiveFollowNext(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var c = new ScenarioConductor();
        c.init(player, "en_us");
        var manager = c.objectives;
        var waiting = JsonParser.parseString("""
                {"initial":"a","stages":{"a":{"triggers":[{"id":"wait","condition":{"type":"delay","ticks":100}}]}}}
                """).getAsJsonObject();
        var locked = waiting.deepCopy();
        locked.add("visible_when", JsonParser.parseString("""
                {"type":"flag","name":"ready"}
                """));
        var ending = JsonParser.parseString("""
                {"initial":"a","stages":{"a":{"triggers":[{"id":"end","condition":{"type":"interact"}}]}}}
                """).getAsJsonObject();
        var defs = Map.of(ID, ObjectiveRegistry.parse(ID, ending),
                "test:a", ObjectiveRegistry.parse("test:a", locked),
                "test:b", ObjectiveRegistry.parse("test:b", waiting),
                "test:c", ObjectiveRegistry.parse("test:c", waiting));
        manager.advance(player, defs);
        helper.assertTrue(manager.snapshot(player).getCompound("test:b").getBoolean("tracked"), "first unlock order");
        manager.action(ID, "track");
        ((ActScenarioContext)c.getContext()).flags.set("ready", true, 0);
        manager.interact();
        manager.advance(player, defs);
        var journal = manager.snapshot(player);
        helper.assertTrue(!journal.getCompound(ID).getBoolean("tracked")
                && journal.getCompound("test:a").getBoolean("tracked")
                && !journal.getCompound("test:b").getBoolean("tracked")
                && !journal.getCompound("test:c").getBoolean("tracked"), "wrong automatic tracking order");
        manager.action("test:a", "track");
        manager.load(manager.save());
        manager.advance(player, defs);
        helper.assertTrue(manager.snapshot(player).getAllKeys().stream()
                .noneMatch(key -> manager.save().getCompound(key).getBoolean("tracked")), "reselected existing task");
        helper.succeed();
    }

    /** Keep a queued script and a paused checkpoint distinct across save/load and manual selection. */
    @GameTest(template = "phase0a_empty")
    public static void objectiveStoryQueue(GameTestHelper helper) {
        FHScenario.registerScenarioProvider(new StringScenarioProvider() {
            public String getName() { return "story_queue"; }
            public String get(String path, Map<String,String> args) {
                return path.equals("story_queue") ? """
                        *first
                        @eval exp="global.receipts = (global.receipts || 0) + 1"
                        @save name=second_page
                        @eval exp="global.pages = (global.pages || 0) + 1"
                        @end
                        *second
                        @eval exp="global.read = 1"
                        @end
                        """ : null;
            }
        });
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var c = new ScenarioConductor();
        c.init(player, "en_us");
        c.enableActs();
        String story = """
                {"initial":"a","stages":{"a":{"triggers":[{"id":"story","script":"story_queue#first",
                 "condition":{"type":"delay","ticks":1}}]}}}
                """;
        var defs = Map.of("test:a", ObjectiveRegistry.parse("test:a", JsonParser.parseString(story).getAsJsonObject()),
                "test:b", ObjectiveRegistry.parse("test:b", JsonParser.parseString(story.replace("#first", "#second")).getAsJsonObject()));
        for (int i = 0; i < 3; i++) {
            c.beginTick(3);
            c.objectives.advance(player, defs);
            c.tickActs();
        }
        var extra = new com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget("story_queue", "*second");
        c.objective("test:b").queue(extra);
        var saved = new CompoundTag();
        c.save(saved, false);
        var restored = new ScenarioConductor();
        restored.load(saved, false);
        restored.init(player, "en_us");
        restored.enableActs();
        var manager = restored.objectives;
        helper.assertTrue(restored.objective("test:b").toExecute.equals(java.util.List.of(extra)),
                "script queue missing on load");
        restored.objective("test:b").toExecute.clear();
        manager.advance(player, defs);
        var queue = manager.save().getList("$stories", Tag.TAG_STRING);
        helper.assertTrue(queue.size() == 2 && queue.getString(0).equals("test:a") && queue.getString(1).equals("test:b"),
                "lost pending story order");
        manager.action("test:b", "track");
        for (int i = 0; i < 4; i++) {
            restored.beginTick(20);
            manager.advance(player, defs);
            restored.tickActs();
        }
        var vars = restored.getContext().getVarData();
        helper.assertTrue(vars.get("read") == 1 && vars.get("pages") == 0 && manager.pending("test:a"),
                "untracked story took the foreground");
        manager.action("test:a", "track");
        for (int i = 0; i < 4; i++) {
            restored.beginTick(20);
            manager.advance(player, defs);
            restored.tickActs();
        }
        helper.assertTrue(vars.get("receipts") == 1 && vars.get("pages") == 1 && !manager.save().contains("$stories"),
                "replayed pre-checkpoint work or lost the interrupted story");
        helper.succeed();
    }

    /** Untracked movement and interaction must not leak into a later tracking interval. */
    @GameTest(template = "phase0a_empty")
    public static void objectiveActionScope(GameTestHelper helper) {
        var player = new net.minecraftforge.common.util.FakePlayer(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "ScenarioScope"));
        var c = new ScenarioConductor();
        c.init(player, "en_us");
        var manager = c.objectives;
        var json = JsonParser.parseString("""
                {"initial":"a","stages":{"a":{"triggers":[{"id":"go","condition":{"type":"and","accumulate":true,
                  "conditions":[{"type":"move","distance":5},{"type":"interact"}]}}]}}}
                """).getAsJsonObject();
        var defs = Map.of("test:a", ObjectiveRegistry.parse("test:a", json),
                "test:b", ObjectiveRegistry.parse("test:b", json));
        manager.advance(player, defs);
        player.setPos(player.position().add(3, 0, 0));
        manager.interact();
        manager.advance(player, defs);
        manager.action("test:b", "track");
        player.setPos(player.position().add(20, 0, 0));
        manager.advance(player, defs);
        manager.action("test:a", "track");
        manager.advance(player, defs);
        for (var id : defs.keySet()) helper.assertTrue(manager.snapshot(player).getCompound(id)
                .getList("lines", Tag.TAG_COMPOUND).getCompound(0).getString("progress").equals("1/2"), "action leak");
        player.setPos(player.position().add(3, 0, 0));
        manager.advance(player, defs);
        helper.assertTrue(manager.snapshot(player).getCompound("test:a").getString("status").equals("completed")
                && !manager.snapshot(player).getCompound("test:b").getBoolean("tracked"), "switch lost movement or tracked an old task");
        helper.succeed();
    }

    /** A reset restarts just one event, including its accumulated children, clock and movement origin. */
    @GameTest(template = "phase0a_empty")
    public static void objectiveTriggerReset(GameTestHelper helper) {
        var player = new net.minecraftforge.common.util.FakePlayer(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "ScenarioReset")) {
            @Override public boolean hasPermissions(int level) { return true; }
        };
        var c = new ScenarioConductor();
        c.init(player, "en_us");
        var manager = c.objectives;
        var defs = Map.of(ID, ObjectiveRegistry.parse(ID, JsonParser.parseString("""
                {"initial":"a","stages":{"a":{"triggers":[
                 {"id":"one","mode":"event","progress":"{ticks} {distance} {count}",
                  "condition":{"type":"and","accumulate":true,"conditions":[
                   {"type":"move","distance":1},{"type":"delay","ticks":2}]}},
                 {"id":"two","mode":"event","condition":{"type":"interact"}}
                ]}}}
                """).getAsJsonObject()));
        manager.advance(player, defs);
        player.setPos(player.getX() + 2, player.getY(), player.getZ());
        manager.interact();
        manager.advance(player, defs);
        var row = manager.snapshot(player).getCompound(ID);
        helper.assertTrue(!row.contains("reset") && !row.getList("lines", Tag.TAG_COMPOUND).getCompound(0).contains("reset"),
                "normal journal exposed resets");
        manager.setDebug(player, true);
        var lines = manager.snapshot(player).getCompound(ID).getList("lines", Tag.TAG_COMPOUND);
        helper.assertTrue(lines.getCompound(0).getString("progress").equals("1 2.0 1")
                && lines.getCompound(1).getBoolean("done"), "missing initial progress");
        var move = lines.getCompound(0).getList("children", Tag.TAG_COMPOUND).getCompound(0);
        helper.assertTrue(move.getString("progress").equals("1.0/1.0 m"), "movement exceeded target");
        var reset = lines.getCompound(0).getString("reset");
        manager.debugAction(player, ID, reset);
        manager.advance(player, defs);
        manager.debugAction(player, ID, reset);
        row = manager.snapshot(player).getCompound(ID);
        lines = row.getList("lines", Tag.TAG_COMPOUND);
        move = lines.getCompound(0).getList("children", Tag.TAG_COMPOUND).getCompound(0);
        helper.assertTrue(move.getString("progress").equals("0.0/1.0 m"), "movement did not reset");
        helper.assertTrue(lines.getCompound(0).getString("progress").equals("1 0.0 0")
                && lines.getCompound(1).getBoolean("done") && row.getBoolean("tracked"), "reset affected sibling or tracking");
        manager.load(manager.save());
        manager.advance(player, defs);
        manager.setDebug(player, true);
        lines = manager.snapshot(player).getCompound(ID).getList("lines", Tag.TAG_COMPOUND);
        helper.assertTrue(lines.getCompound(0).getString("progress").equals("2 0.0 1"), "reset lost after reload");
        manager.debugAction(player, ID, lines.getCompound(1).getString("reset"));
        player.setPos(player.getX() + 2, player.getY(), player.getZ());
        manager.advance(player, defs);
        lines = manager.snapshot(player).getCompound(ID).getList("lines", Tag.TAG_COMPOUND);
        helper.assertTrue(lines.getCompound(0).getBoolean("done") && !lines.getCompound(1).getBoolean("done")
                && lines.getCompound(1).contains("button"), "consumed event not rearmed independently");
        helper.succeed();
    }

    /** Old stage time, re-arming and newly registered delays must not shorten a new wait. */
    @GameTest(template = "phase0a_empty")
    public static void objectiveWaitClock(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var c = new ScenarioConductor();
        c.init(player, "en_us");
        var manager = c.objectives;
        var json = JsonParser.parseString("""
                {"initial":"first","stages":{
                  "first":{"triggers":[{"id":"wait","condition":{"type":"interact"},"next":"second"}]},
                  "second":{"triggers":[
                    {"id":"wait","mode":"event","once":false,"progress":"{ticks}","condition":{"type":"delay","ticks":3}},
                    {"id":"note","mode":"event","progress":"{ticks}","condition":{"type":"delay","ticks":2}}
                  ]}}}
                """).getAsJsonObject();
        var defs = Map.of(ID, ObjectiveRegistry.parse(ID, json));
        for (int i = 0; i < 100; i++) manager.advance(player, defs);
        manager.interact();
        manager.advance(player, defs);
        for (int i = 0; i <= 5; i++) {
            var lines = manager.snapshot(player).getCompound(ID).getList("lines", Tag.TAG_COMPOUND);
            helper.assertTrue(lines.getCompound(0).getString("progress").equals(Integer.toString(i % 3)),
                    "repeat timer inherited elapsed time at tick " + i);
            helper.assertTrue(lines.getCompound(1).getString("progress").equals(Integer.toString(Math.min(i, 2))),
                    "consumed timer kept running");
            manager.advance(player, defs);
        }
        json.getAsJsonObject("stages").getAsJsonObject("second").getAsJsonArray("triggers").add(
                JsonParser.parseString("""
                    {"id":"added","condition":{"type":"delay","ticks":2}}
                    """));
        defs = Map.of(ID, ObjectiveRegistry.parse(ID, json));
        manager.advance(player, defs);
        var row = manager.snapshot(player).getCompound(ID);
        helper.assertTrue(row.getString("status").equals("active")
                && row.getList("lines", Tag.TAG_COMPOUND).getCompound(2).getString("progress").equals("0.05/0.1 s"),
                "new trigger inherited old stage time");
        manager.advance(player, defs);
        helper.assertTrue(manager.snapshot(player).getCompound(ID).getString("status").equals("completed"),
                "new trigger missed its deadline");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void compositeVisibility(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var c = new ScenarioConductor();
        c.init(player, "en_us");
        var def = ObjectiveRegistry.parse(ID, JsonParser.parseString("""
                {"visible_when":{"type":"and","conditions":[
                  {"condition":{"type":"flag","name":"radio"}},
                  {"type":"at_least","count":2,"accumulate":true,"conditions":[
                    {"trigger":"frostedheart:player_start"},
                    {"type":"flag","name":"fuel"},
                    {"type":"flag","name":"map"}]}]},
                 "initial":"first","stages":{"first":{"triggers":[
                   {"id":"fresh","trigger":"frostedheart:player_start"}]}}}
                """).getAsJsonObject());
        var defs = Map.of(ID, def);
        c.objectives.interact();
        c.objectives.advance(player, defs);
        helper.assertTrue(c.objectives.snapshot(player).isEmpty(), "unlocked with one optional condition");
        var saved = new CompoundTag();
        c.save(saved, false);
        c = new ScenarioConductor();
        c.load(saved, false);
        c.init(player, "en_us");
        var flags = ((ActScenarioContext)c.getContext()).flags;
        flags.set("radio", true, 0);
        c.objectives.advance(player, defs);
        helper.assertTrue(c.objectives.snapshot(player).isEmpty(), "threshold ignored");
        flags.set("radio", false, 0);
        flags.set("fuel", true, 0);
        c.objectives.advance(player, defs);
        helper.assertTrue(c.objectives.snapshot(player).isEmpty(), "mandatory flag ignored");
        flags.set("fuel", false, 0);
        flags.set("radio", true, 0);
        c.objectives.advance(player, defs);
        flags.set("radio", false, 0);
        c.objectives.advance(player, defs);
        helper.assertTrue(c.objectives.snapshot(player).getCompound(ID).getString("status").equals("active"),
                "lost nested progress or reused visibility hits in stage");
        helper.succeed();
    }
}
