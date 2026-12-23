package com.teammoeg.chorda.kscript;

import java.io.*;
import net.minecraft.nbt.*;

public class ScriptReloadTest {
    static CompoundTag roundTrip(CompoundTag data) throws IOException {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(data, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    static void check(String code, String expected) throws Exception {
        CompoundTag data = new CompoundTag();
        var program = ScriptProgram.compile(code);
        ScriptProgram.Continuation resume = null;
        var values = new java.util.ArrayList<String>();
        for (int i = 0; i < 500; i++) {
            CompoundTag before = data;
            var step = program.run(() -> before, 1, resume);
            step.value().ifPresent(v -> values.add(ScriptValues.text(v)));
            if (step.finished()) {
                if (!String.join("/", values).equals(expected)) throw new AssertionError(code + " -> " + values);
                return;
            }
            var saved = step.continuation().save();
            data = roundTrip(data);
            CompoundTag after = data;
            program = ScriptProgram.compile("// recompiled\n" + code);
            resume = program.restore(saved, () -> after);
        }
        throw new AssertionError("did not finish " + code);
    }

    public static void main(String[] args) throws Exception {
        check("function fact(n){ if(n<2) return 1; return n*fact(n-1); } return fact(5);", "120");
        check("function make(n){return x=>{n+=x;yield n;return n;};} f=make(1); return [f(2),f(3)];","3/6/3,6");
        check("a=[]; function f(){yield 3; return 5;} return [a.push(1),f(),a.length];", "3/1,5,1");
        check("return [1,2,3].map(x=>{yield x;return x*2;}).reduce((a,b)=>a+b,0);","1/2/3/12");
        check("a=[1,2]; for (v of a){yield v; a[1]=3;} return a;", "1/3/1,3");
        check("function run(){let n=0; let a=()=>{n++;}; let b=()=>n; a();yield b();a();return b();} return run();","1/2");
        var state = ScriptProgram.compile("yield; return 1;").run(CompoundTag::new, 5).continuation().save();
        try {
            ScriptProgram.compile("yield; return 2;").restore(state, CompoundTag::new);
            throw new AssertionError("changed code accepted");
        } catch (IllegalArgumentException expected) {}
        check("function f(x){yield; return x;} return [f(-2),f(1.25),f(3000)];", "-2,1.25,3000");
        var numbers = ScriptProgram.compile("function hold(n){yield;return n;} return hold(input);");
        var globals = new CompoundTag();
        for (int n : new int[]{Integer.MIN_VALUE, -33,-32,-17,-16,-1,0,1,47,48,95,96,127,128,2097152,Integer.MAX_VALUE}) {
            for (Tag expected : new Tag[]{IntTag.valueOf(n), DoubleTag.valueOf(n)}) {
                globals.put("input", expected);
                var checkpoint = numbers.run(() -> globals, 20).continuation().save();
                var resumed = numbers.run(() -> globals, 20, numbers.restore(checkpoint, () -> globals));
                if (!expected.equals(resumed.value().orElseThrow())) throw new AssertionError("numeric type or value: " + expected);
            }
        }
        var original = ScriptProgram.compile("yield; return 1;");
        for (int i = 0; i < state.length; i++) {
            try {
                original.restore(java.util.Arrays.copyOf(state, i), CompoundTag::new);
                throw new AssertionError("truncated state accepted");
            } catch (IllegalArgumentException expected) { }
        }
        System.out.println("kscript reload checks passed");
    }
}
