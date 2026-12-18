package com.teammoeg.frostedheart.content.scenario.runner;
import com.teammoeg.chorda.kscript.ScriptValues;
import com.teammoeg.chorda.kscript.ScriptExpression;

import com.teammoeg.frostedheart.content.scenario.parser.Node;
import com.teammoeg.frostedheart.content.scenario.parser.Scenario;
import com.teammoeg.frostedheart.content.scenario.trigger.PlayerTriggers;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_scenario")
@PrefixGameTestTemplate(false)
public class ScenarioRuntimeGameTests {
    @GameTest(template = "phase0a_empty")
    public static void scriptControlFlow(GameTestHelper helper) {
        var conductor = new ScenarioConductor();
        conductor.init(net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel()), "en_us");
        var act = conductor.getCurrentAct();
        var parser = new com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser();
        act.setScenario(parser.parseString("control", java.util.List.of(
                "@script", "let total = 0; let turns = 0; let letters = '';",
                "do { turns++; continue; } while (turns < 2);",
                "do { turns++; } while (false);",
                "for (let v of [1,'1',2,3]) {",
                "  switch (v) {",
                "    default: total += 100; break;",
                "    case 1: continue;",
                "    case '1': total += 10;",
                "    case 2: total += 1; break;",
                "  }",
                "  total += 5;",
                "}",
                "for (var row of [['a','b'],['c']]) { for (c of row) { letters += c; break; } }",
                "for (c of '中文') letters += c;",
                "for (c of []) total = -1;",
                "switch (42) { case 0: total = -2; }", "@endscript")));
        act.setStatus(RunStatus.RUNNING);
        for (int i = 0; i < 100 && act.isRunning(); i++) {
            conductor.beginTick(2);
            conductor.tickActs();
        }
        var vars = conductor.getContext().getVarData();
        helper.assertTrue(act.getStatus() == RunStatus.STOPPED && vars.get("turns") == 3
                && vars.get("total") == 127 && "ac中文".equals(ScriptValues.text(vars.evalPath("letters"))),
                "Unexpected control flow: " + vars.save());
        for (String invalid : java.util.List.of("do {} while", "switch (1) { default: default: }",
                "switch (1) { case 1: continue; }", "for (let v of ) {}")) {
            boolean rejected = false;
            try { parser.parseString("invalid", java.util.List.of("@script", invalid, "@endscript")); }
            catch (RuntimeException ex) { rejected = true; }
            helper.assertTrue(rejected, "Accepted " + invalid);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void budgetAndResume(GameTestHelper helper) {
        var conductor = new ScenarioConductor();
        Act act = conductor.getCurrentAct();
        var script = new Scenario("loop");
        int[] count = {0};
        script.pieces().add(new Node() {
            public String getLiteral(ScenarioCommandContext ctx) { return ""; }
            public String getText() { return "loop"; }
            public boolean isLiteral() { return false; }
            public void run(ScenarioCommandContext ctx) {
                if (++count[0] < 7) act.setExecutePos(0);
            }
        });
        act.setScenario(script);
        act.setStatus(RunStatus.RUNNING);
        for (int expected : new int[]{3, 6, 7}) {
            conductor.beginTick(3);
            conductor.tickActs();
            helper.assertTrue(count[0] == expected, "executions " + count[0]);
        }
        helper.assertTrue(act.getStatus() == RunStatus.STOPPED, "script finished");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void responseLifetime(GameTestHelper helper) {
        var conductor = new ScenarioConductor();
        Act act = conductor.getCurrentAct();
        helper.assertTrue(conductor.getById(0) == act && conductor.getById(-1) == null
                && conductor.getById(1) == null, "act lookup");
        act.waitClient();
        int old = act.responseId();
        conductor.notifyClientResponse(old, false, 0);
        helper.assertTrue(act.isRunning(), "first response");
        act.waitClient();
        conductor.notifyClientResponse(old, false, 0);
        helper.assertTrue(act.getStatus() == RunStatus.WAITCLIENT, "duplicate advanced second wait");
        act.setStatus(RunStatus.WAITNETWORK);
        int current = act.responseId();
        helper.assertTrue(conductor.pending(current, RunStatus.WAITTRANS) == null
                && conductor.pending(current, RunStatus.WAITNETWORK) == act, "wrong response type");
        act.stop();
        helper.assertTrue(conductor.pending(current, RunStatus.WAITNETWORK) == null, "stale request");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void externalTriggers(GameTestHelper helper) {
        var session = new PlayerTriggers.Session();
        var tester = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel());
        var start = PlayerTriggers.get(new ResourceLocation("frostedheart:player_start"));
        var delay = PlayerTriggers.parse(JsonParser.parseString(
                "{'type':'all','conditions':[{'type':'delay','ticks':2},{'type':'interact'}]}").getAsJsonObject());
        int[] counts = {0, 0};
        session.arm("start", start, tester.position(), player -> counts[0]++);
        session.arm("delay", new PlayerTriggers.Definition(new ResourceLocation("test:delay"), delay,
                null, null, "Wait", java.util.Optional.empty()), Vec3.ZERO, player -> counts[1]++);
        session.interact();
        session.tick(tester);
        helper.assertTrue(counts[0] == 1 && counts[1] == 0, "datapack and delay");
        session.tick(tester);
        helper.assertTrue(counts[1] == 0, "interaction must not leak into another tick");
        session.interact();
        session.tick(tester);
        session.interact();
        session.tick(tester);
        helper.assertTrue(counts[0] == 1 && counts[1] == 1, "one-shot dispatch");
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty")
    public static void handoffToDatapack(GameTestHelper helper) {
        var tester = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel());
        var conductor = new ScenarioConductor();
        conductor.init(tester, "en_us");
        var act = conductor.getCurrentAct();
        var script = new com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser()
                .parseString("handoff", java.util.List.of("@flag name=player_start", "@wt", "@s", "*st", "@wt", "@s"));
        act.setScenario(script);
        act.setStatus(RunStatus.RUNNING);
        conductor.tickActs();
        helper.assertTrue(act.getStatus() == RunStatus.WAITTRIGGER && act.getExecutePos() == 2,
                "script did not yield to player_start");
        var display = PlayerTriggers.activeDisplays(tester).get(0);
        helper.assertTrue(display.name().equals("移动或与世界交互") && display.progress().orElseThrow().contains("0.0"),
                "display fields not bound to the active player");
        PlayerTriggers.advance(tester);
        helper.assertTrue(act.toExecute.isEmpty(), "stationary player must wait");
        Vec3 origin = tester.position();
        try {
            tester.setPos(origin.add(1, 0, 0));
            PlayerTriggers.advance(tester);
        } finally {
            tester.setPos(origin);
        }
        helper.assertTrue(PlayerTriggers.activeDisplays(tester).isEmpty(), "completed objective still visible");
        var flags = ((ActScenarioContext) conductor.getContext()).flags;
        flags.set("player_start", true, 0);
        helper.assertTrue(PlayerTriggers.activeDisplays(tester).isEmpty(), "duplicate flag must not restart");
        var saved = new net.minecraft.nbt.CompoundTag();
        conductor.save(saved, false);
        var restored = new ScenarioConductor();
        restored.load(saved, false);
        restored.init(tester, "en_us");
        helper.assertTrue(PlayerTriggers.activeDisplays(tester).isEmpty(), "completed flag fired after reload");
        flags.set("player_start", false, 0);
        flags.set("player_start", true, 0);
        helper.assertTrue(PlayerTriggers.activeDisplays(tester).size() == 1, "flag did not rearm");
        flags.set("player_start", false, 0);
        helper.assertTrue(PlayerTriggers.activeDisplays(tester).isEmpty(), "flag did not cancel");
        helper.assertTrue(act.toExecute.size() == 1, "external completion must queue one target");
        conductor.tickActs();
        helper.assertTrue(act.getExecutePos() == script.labels().get("*st") && act.isRunning(),
                "wrong continuation");
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty")
    public static void proceduralScript(GameTestHelper helper) {
        var conductor = new ScenarioConductor();
        conductor.init(net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel()), "en_us");
        var act = conductor.getCurrentAct();
        var script = new com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser()
                .parseString("values", java.util.List.of(
                    "@eval exp=\"data = {items:[null,'2',3],total:0}\"",
                    "@for v=i from=0 to=data.items.length",
                    "@if exp=i==0", "@continue", "@endif",
                    "@eval exp=\"data.total = data.total+Number(data.items[i])\"", "@endfor",
                    "@while exp=data.total<10", "@eval exp=\"data.total = data.total+1\"",
                    "@if exp=data.total==7", "@break", "@endif", "@endwhile",
                    "@eval exp=\"data.items[0] = 'sum='+data.total\"",
                    "@eval exp=\"check = typeof(null)=='null'&&('2'==2)&&('2'!==2)\"",
                    "@eval exp=\"legacy = max(2,3)**2+1-missing\""));
        act.setScenario(script);
        act.setStatus(RunStatus.RUNNING);
        for (int i = 0; i < 30 && act.isRunning(); i++) {
            conductor.beginTick(3);
            conductor.tickActs();
        }
        var vars = new DirectScenarioVariables();
        vars.load(conductor.getContext().getVarData().save());
        helper.assertTrue("sum=7".equals(ScriptValues.text(ScriptExpression.compile("data.items[0]").eval(vars))),
                "loop result: " + vars.save());
        helper.assertTrue(vars.get("check") == 1 && vars.get("legacy") == 10, "coercion and math: " + vars.save());
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty")
    public static void scriptBlock(GameTestHelper helper) {
        var conductor = new ScenarioConductor();
        conductor.init(net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel()), "en_us");
        var act = conductor.getCurrentAct();
        var parser = new com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser();
        var script = parser.parseString("block", java.util.List.of(
                "@eval exp=\"sum = 1; bag = {items:[1,2,3,4]}\"",
                "@script",
                "let text = '@foo [bar] #'; // dialogue delimiters",
                "for (let i = 0; i < bag.items.length; i++) {",
                "    if (i == 1) continue;",
                "    sum += bag.items[i];",
                "}",
                "while (sum < 12) { sum++; if (sum == 11) break; }",
                "if (sum == 11) { bag.items[0] = text; } else { sum = -1; }",
                "@endscript",
                "[eval exp=\"sum += 1\"]",
                "[emb exp=\"bag.items[0]\"][emb exp=sum]"));
        act.setScenario(script);
        act.setStatus(RunStatus.RUNNING);
        for (int i = 0; i < 60 && act.isRunning(); i++) {
            conductor.beginTick(2);
            conductor.tickActs();
        }
        var ctx = new ScenarioCommandContext(conductor.getContext(), act);
        int size = script.pieces().size();
        helper.assertTrue(act.getStatus() == RunStatus.STOPPED
                && script.pieces().get(size - 2).getLiteral(ctx).equals("@foo [bar] #")
                && script.pieces().get(size - 1).getLiteral(ctx).equals("12"), "script or emb failed");
        boolean rejected = false;
        for (String invalid : java.util.List.of("@eval", "@eval v=x exp=1", "@eval script=x",
                "[emb var=x]", "[emb exp=x format=%03d]", "[emb exp=\"\"]")) {
            boolean failed = false;
            try { parser.parseString("invalid", java.util.List.of(invalid)); }
            catch (RuntimeException expected) { failed = true; }
            helper.assertTrue(failed, "Expected rejection of " + invalid);
        }
        try { parser.parseString("unclosed", java.util.List.of("@script", "x = 1")); }
        catch (RuntimeException expected) { rejected = true; }
        helper.assertTrue(rejected, "missing endscript must be reported");
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty")
    public static void objectiveScopes(GameTestHelper helper) {
        var conductor = new ScenarioConductor();
        var player = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel());
        conductor.init(player, "en_us");
        var normal = new ScenarioCommandContext(conductor.getContext(), conductor.getCurrentAct());
        normal.assign("score", net.minecraft.nbt.IntTag.valueOf(100));
        var first = conductor.objective("test:first");
        var second = conductor.objective("test:second");
        var parser = new com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser();
        var script = parser.parseString("stage", java.util.List.of(
                "@script", "score = (score || 0) + 1;", "global.score += score;",
                "index = 0; bag = [score, 'ok']; global.history = bag;",
                "global.history[index] += 10;", "flags.onlyLocal = 1;", "@endscript",
                "@for v=i from=0 to=2", "@eval exp=\"score += 1\"", "@endfor",
                "[emb exp=\"score + global.score\"]"));
        for (Act task : java.util.List.of(first, second, first)) {
            task.setScenario(script);
            task.setExecutePos(0);
            task.setStatus(RunStatus.RUNNING);
            task.runIfNeeded(conductor.getContext());
        }
        var a = new ScenarioCommandContext(conductor.getContext(), first);
        var b = new ScenarioCommandContext(conductor.getContext(), second);
        helper.assertTrue(a.eval("score") == 6 && b.eval("score") == 3 && normal.eval("score") == 106,
                "local and global counters mixed");
        helper.assertTrue(a.eval("bag[0]") == 4 && b.eval("global.history[0]") == 14
                && ScriptValues.empty(normal.value("flags.onlyLocal")), "local object or flag leaked");
        helper.assertTrue(script.pieces().get(script.pieces().size() - 1).getLiteral(a).equals("112"), "scoped emb");
        var saved = new net.minecraft.nbt.CompoundTag();
        conductor.save(saved, false);
        var restored = new ScenarioConductor();
        restored.load(saved, false);
        restored.init(player, "en_us");
        var resumed = new ScenarioCommandContext(restored.getContext(), restored.objective("test:first"));
        helper.assertTrue(resumed.eval("global.score + score") == 112
                && ScriptValues.text(resumed.value("bag[1]")).equals("ok"), "scope reload");
        helper.succeed();
    }
}
