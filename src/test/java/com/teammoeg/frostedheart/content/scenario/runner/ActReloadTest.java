package com.teammoeg.frostedheart.content.scenario.runner;

import com.teammoeg.frostedheart.content.scenario.parser.Scenario;
import com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser;
import java.io.*;
import java.util.List;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.player.Player;

public class ActReloadTest extends ScenarioContext {
    private List<String> lines;
    private String message;
    public Player player() { return null; }
    public void sendMessage(String error) { message = error; }
    public String getLang() { return "en_us"; }
    public Scene getScene() { return null; }
    @Override public Scenario loadScenario(String name) { return new ScenarioParser().parseString(name, lines); }

    private static CompoundTag reload(CompoundTag value) throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(value, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private Act start(String... source) {
        lines = List.of(source);
        var act = new Act(1, new ActNamespace("story", "test"));
        act.run(loadScenario("test"));
        act.runIfNeeded(this);
        return act;
    }

    private Act restore(Act act) throws Exception {
        var nbt = reload(act.save());
        CompoundTag vars = reload(varData.save());
        varData = new DirectScenarioVariables();
        varData.load(vars);
        var restored = new Act(1, nbt);
        restored.prepareForRun(this);
        restored.runIfNeeded(this);
        return restored;
    }

    public static void main(String[] args) throws Exception {
        var ctx = new ActReloadTest();
        var act = ctx.start("@script","function plus(n){yield 1; return n+1;} x=0;", "@endscript",
                "@if exp=\"x++; return false;\"", "@elsif exp=\"return plus(x)==2;\"",
                "@eval exp=\"x += 10\"", "@endif");
        act.runIfNeeded(ctx);
        if (ctx.varData.get("x") != 11 || act.getStatus() != RunStatus.STOPPED)
            throw new AssertionError("in-memory resume " + ctx.message);
        act = ctx.start("@save name=stable", "@script","x=3; yield; x=99;","@endscript");
        var saved = act.save();
        if (saved.contains("iScript") || saved.contains("activeCalls"))
            throw new AssertionError("unexpected script snapshot");
        ctx.lines = List.of("@eval exp=\"x=100\"", "@save name=stable", "@eval exp=\"x+=4\"");
        act = ctx.restore(act);
        if (ctx.varData.get("x") != 7 || !ctx.varData.functions().isEmpty())
            throw new AssertionError("variable and label reload " + ctx.message);
        System.out.println("Act reload checks passed");
    }
}
