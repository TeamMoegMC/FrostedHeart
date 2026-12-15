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
        manager.action(ID, "track");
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
                        @objectiveHint text="Reply now"
                        @eval exp="localScore = 5"
                        @objectiveReturn
                        *finish
                        @if exp="localScore == 5"
                        @objectiveComplete
                        @endif
                        @objectiveFail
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
            c.beginTick(2);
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
}
