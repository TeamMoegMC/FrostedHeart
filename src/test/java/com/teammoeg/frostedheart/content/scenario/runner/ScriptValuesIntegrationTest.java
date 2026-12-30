package com.teammoeg.frostedheart.content.scenario.runner;

import com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.player.Player;

/** Exercises parsed scenario nodes and the scheduler without a game server. */
public final class ScriptValuesIntegrationTest extends BaseScenarioRunner {
    private int calls;
    private final StringBuilder text = new StringBuilder();

    @Override public void callCommand(ScenarioCommandContext ctx, String name, Map<String, String> args) {
        calls++;
        if (!args.equals(Map.of("a", "3/3", "b", "4;@x;/$x;", "c", "4")))
            throw new AssertionError(args);
    }

    public static void main(String[] args) {
        var runner = new ScriptValuesIntegrationTest();
        runner.scene = new SceneContext() {
            @Override public void appendLiteral(String value) { runner.text.append(value); }
        };
        var ctx = new ScenarioContext() {
            public Player player() { return null; }
            public void sendMessage(String error) { throw new AssertionError(error); }
            public String getLang() { return "en_us"; }
            public Scene getScene() { return null; }
        };
        runner.run(new ScenarioParser().parseString("values", List.of(
                "@eval exp=\"x = 0\"",
                "@if exp=\"x++; yield true; return false;\"",
                "@eval exp=\"x = -1\"",
                "@elsif exp=\"x++; yield false; return x == 2;\"",
                "[emb exp=\"yield 'ignore'; return 'ok' + x;\"][emb exp=x]",
                "@else", "@eval exp=\"x = -2\"", "@endif",
                "@capture a=\"${x++; return x;};/$x;\" b=\"@{x++; yield; return x + ';@x;/$x;';};\" c=\"@x;\"",
                "@if exp=x==4", "@eval exp=\"done = 1\"", "@endif")));
        for (int n : new int[]{1, 2, 2, 4}) {
            runner.runIfNeeded(ctx);
            if (ctx.getVarData().get("x") != n || runner.calls != 0) throw new AssertionError("premature action");
        }
        runner.runIfNeeded(ctx);
        if (runner.isRunning() || runner.calls != 1 || !runner.text.toString().equals("ok22")
                || ctx.getVarData().get("done") != 1) throw new AssertionError(runner.text + " " + ctx.getVarData().save());
        runner.run(new ScenarioParser().parseString("budget", List.of(
                "@if exp=\"x++; return false;\"",
                "@elsif exp=\"let i = 0; while (i < 1200) i++; return i == 1200;\"",
                "[emb exp=\"return x;\"]", "@endif")));
        runner.runIfNeeded(ctx);
        if (!runner.isRunning() || ctx.getVarData().get("x") != 5) throw new AssertionError("budget");
        for (int n = 0; n < 10 && runner.isRunning(); n++) runner.runIfNeeded(ctx);
        if (runner.isRunning() || !runner.text.toString().equals("ok225"))
            throw new AssertionError("budget resume replayed a predicate");
        runner.run(new ScenarioParser().parseString("functions", List.of(
                "@script", "function twice(n) { yield n; return n*2; }", "@endscript",
                "@if exp=\"twice(3) == 6\"", "[emb exp=\"twice(4)\"]", "@endif")));
        for (int n = 0; n < 6 && runner.isRunning(); n++) runner.runIfNeeded(ctx);
        if (!runner.text.toString().equals("ok2258")) throw new AssertionError("shared function " + runner.text);
        System.out.println("Scenario value checks passed");
    }
}
