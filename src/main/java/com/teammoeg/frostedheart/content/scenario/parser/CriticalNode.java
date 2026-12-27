package com.teammoeg.frostedheart.content.scenario.parser;

import java.util.Map;
import com.teammoeg.frostedheart.content.scenario.runner.ActScenarioContext;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioCommandContext;

/** One entry per team segment. Other readers jump past the paired terminator without waiting. */
final class CriticalNode extends NopNode {
    final String id;
    int start, after;

    CriticalNode(String command, Map<String, String> params) {
        super(command, params);
        id = params.get("id");
    }

    @Override public void run(ScenarioCommandContext ctx) {
        if (after == 0 || !(ctx.context() instanceof ActScenarioContext context)) return;
        String key = id == null ? ctx.thread().getScenario().name() + "#" + start : id;
        if (!context.conductor().objectives.claim(ctx.thread(), key)) ctx.thread().setExecutePos(after);
    }
}
