package com.teammoeg.chorda.kscript;

import java.io.*;
import java.util.Arrays;
import net.minecraft.nbt.*;

/** Median round trip, excluding script compilation and the host's separate variable store. */
public class ScriptSnapshotBenchmark {
    static volatile Object sink;
    static byte[] encode(ScriptProgram.Continuation state) throws IOException {
        return state.save();
    }
    static ScriptProgram.Continuation decode(ScriptProgram program, byte[] bytes, ScriptEnvironment env) {
        return program.restore(bytes, env);
    }
    static void measure(String name, String code) throws IOException {
        var globals = new CompoundTag();
        ScriptEnvironment env = () -> globals;
        var program = ScriptProgram.compile(code);
        var suspended = program.run(env, 10000);
        if (suspended.status() != ScriptProgram.Status.YIELDED) throw new AssertionError(name);
        var state = suspended.continuation();
        double[] times = new double[7];
        for (int pass = -5; pass < times.length; pass++) {
            long start = System.nanoTime(), elapsed;
            int samples = 0;
            do {
                for (int j = 0; j < 16; j++) sink = decode(program, encode(state), env);
                samples += 16;
                elapsed = System.nanoTime() - start;
            } while (elapsed < 80_000_000L);
            if (pass >= 0) times[pass] = elapsed / (1000.0 * samples);
        }
        Arrays.sort(times);
        System.out.printf("%s %d bytes %.2f us/roundtrip%n", name, encode(state).length, times[3]);
    }
    public static void main(String[] args) throws IOException {
        measure("single", "a=1; yield a; return a;");
        measure("recursion", "function f(n){if(n>0)return n*f(n-1); yield; return 1;} return f(16);");
        measure("array", "a=[];for(i=0;i<256;i++)a.push(i);for(v of a){yield v;}");
    }
}

