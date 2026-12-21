package com.teammoeg.chorda.kscript;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static com.teammoeg.chorda.kscript.ScriptProgram.Status.*;

/** Standalone regression checks. No player, registry bootstrap or game server needed. */
public final class ScriptProgramTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static ScriptEnvironment environment() {
        var data = new CompoundTag();
        return () -> data;
    }

    public static void main(String[] args) {
        var env = environment();
        var program = ScriptProgram.compile("""
                let n = 0;
                do { n++; continue; } while (n < 2);
                for (let row of [[1,'1'],[2,3]]) {
                    for (let v of row) {
                        switch (v) {
                            default: n += 100; break;
                            case 1: continue;
                            case '1': n += 10;
                            case 2: n++; break;
                        }
                        yield n;
                    }
                }
                return n;
                n = -1;
                """);
        var result = program.run(env, 0);
        check(!result.finished() && result.status() == EXHAUSTED && result.executed() == 0
                && result.pc() == 0 && env.getExecutionData().isEmpty(), "zero effort");
        var other = environment();
        var paused = program.run(other, 100);
        var values = new ArrayList<String>();
        for (int i = 0; i < 200 && !result.finished(); i++) {
            result = program.run(env, 1, result.continuation());
            check(result.executed() == 1, "single instruction budget");
            if (result.status() == YIELDED) values.add(ScriptValues.text(result.value().orElseThrow()));
        }
        check(values.equals(List.of("13", "14", "114")), "nested yields " + values);
        check(result.status() == RETURNED && result.finished() && result.continuation() == null
                && ScriptValues.number(result.value().orElseThrow()) == 114 && env.get("n") == 114, "return");
        check(paused.status() == YIELDED && other.get("n") == 13, "execution isolation");
        check(program.run(other, 100, paused.continuation()).status() == YIELDED && other.get("n") == 14, "resume");
        var bare = ScriptProgram.compile("yield; return null;");
        var step = bare.run(env, 2);
        check(step.status() == YIELDED && step.pc() == 1 && step.value().isEmpty(), "bare yield");
        check(ScriptValues.empty(bare.run(env, 1, step.continuation()).value().orElseThrow()), "explicit null");
        check(ScriptProgram.compile("return;").run(env, 1).value().isEmpty(), "bare return");
        check(ScriptProgram.compile("while(true){}").run(env, 17).executed() == 17, "loop budget");
        check(ScriptProgram.compile("x = 1;").run(env, 1).status() == FINISHED, "exact budget");
        var text = ScriptProgram.compile("s = ''; for (c of '雪🙂') { s += c; } return s;");
        check("雪🙂".equals(ScriptValues.text(text.run(env, 20).value().orElseThrow())), "string iteration");
        for (String invalid : List.of("continue;", "switch(1){default:default:}", "do {} while", "for(x of ){}")) {
            try { ScriptProgram.compile(invalid); throw new AssertionError(invalid); }
            catch (com.teammoeg.chorda.util.parsereader.ParseReaderException expected) { }
        }
        ScriptEnvironment host = new ScriptEnvironment() {
            private final CompoundTag data = new CompoundTag();
            public CompoundTag getExecutionData() { return data; }
            @Override public Tag callMethod(Tag target, String name, List<Tag> args) {
                if (target instanceof CompoundTag counter && name.equals("add") && args.size() == 1) {
                    counter.putDouble("n", counter.getDouble("n") + ScriptValues.number(args.get(0)));
                    return counter;
                }
                return ScriptEnvironment.super.callMethod(target, name, args);
            }
        };
        var methods = ScriptProgram.compile("""
                obj = {counter:{n:0}};
                obj.counter.add(2);
                yield obj.counter.add(3).n;
                return obj.counter['add'](4).add(1).n;
                """);
        var first = methods.run(host, 10);
        check(first.status() == YIELDED && ScriptValues.number(first.value().orElseThrow()) == 5, "method yield");
        var last = methods.run(host, 10, first.continuation());
        check(last.finished() && ScriptValues.number(last.value().orElseThrow()) == 10, "chained methods");
        check(ScriptValues.number(ScriptProgram.compileValue("obj.counter.add(1).n")
                .run(host, 1).value().orElseThrow()) == 11, "method expression");
        try {
            ScriptProgram.compile("obj.getClass();").run(host, 1);
            throw new AssertionError("unregistered method accepted");
        } catch (IllegalArgumentException expected) { check(expected.getMessage().contains("getClass"), "unknown method"); }
        System.out.println("kscript checks passed");
    }
}
