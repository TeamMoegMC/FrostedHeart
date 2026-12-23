package com.teammoeg.frostedheart.content.scenario.parser;
import com.teammoeg.chorda.kscript.ScriptValues;
import com.teammoeg.chorda.kscript.ScriptExpression;

import java.util.Map;
import com.teammoeg.frostedheart.content.scenario.runner.*;

/** Branch targets are shared by all players. Only the induction variable lives in player data. */
final class LoopNode extends NopNode {
    final String variable;
    final ScriptExpression.Expr test, from, step;
    int start, end, ifDepth;
    LoopNode loop;

    LoopNode(String command, Map<String, String> params) {
        super(command, params);
        variable = params.get("v");
        if (command.equals("for") && variable == null) throw new IllegalArgumentException("for requires v");
        test = switch (command) {
            case "for" -> ScriptExpression.compile(params.get("to"));
            case "while" -> ScriptExpression.compile(params.get("exp"));
            default -> null;
        };
        from = ScriptExpression.compile(params.getOrDefault("from", "0"));
        step = ScriptExpression.compile(params.getOrDefault("step", "1"));
    }

    @Override public void run(ScenarioCommandContext ctx) {
        var vars = ctx.variables();
        switch (command) {
            case "break" -> ctx.thread().setExecutePos(loop.end + 1);
            case "continue" -> ctx.thread().setExecutePos(loop.end);
            case "while" -> {
                if (!ScriptValues.truth(test.eval(vars))) ctx.thread().setExecutePos(end + 1);
            }
            case "endwhile" -> ctx.thread().setExecutePos(loop.start);
            case "for" -> advance(ctx, true);
            case "endfor" -> loop.advance(ctx, false);
        }
    }

    private void advance(ScenarioCommandContext ctx, boolean first) {
        var vars = ctx.variables();
        double delta = ScriptValues.number(step.eval(vars));
        if (!Double.isFinite(delta) || delta == 0) throw new IllegalArgumentException("Invalid for step");
        double value = first ? ScriptValues.number(from.eval(vars)) : ScriptValues.number(ctx.value(variable)) + delta;
        ctx.assign(variable, net.minecraft.nbt.DoubleTag.valueOf(value));
        double limit = ScriptValues.number(test.eval(vars));
        ctx.thread().setExecutePos((delta > 0 ? value < limit : value > limit) ? start + 1 : end + 1);
    }
}
