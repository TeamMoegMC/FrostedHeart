package com.teammoeg.chorda.kscript;

import net.minecraft.nbt.CompoundTag;

public final class ScriptArraysTest {
    private static void expect(String source, String expected) {
        var data = new CompoundTag();
        var result = ScriptProgram.compileValue(source).run(() -> data, 100);
        String actual = ScriptValues.text(result.value().orElseThrow());
        if (!expected.equals(actual)) throw new AssertionError(source + " -> " + actual);
    }

    public static void main(String[] args) {
        expect("[1,'雪'].at(-1)", "雪");
        expect("[].at(-1)", "null");
        expect("[].pop()", "null");
        expect("[].shift()", "null");
        expect("a = [2]; a.unshift(0,1); a.push(3,4); return [a.shift(),a.pop(),a.join('-')];", "0,4,1-2-3");
        expect("a = []; return a.push(1,null,'x');", "3");
        expect("a = [0,1,2,3]; b = a.splice(-3,2,'x'); return b.join('/') + ':' + a.join('/');", "1/2:0/x/3");
        expect("a = [1,2]; b = a.splice(0); a.push(3); return [a,b];", "3,1,2");
        expect("a = [1,2]; a.push(a); return a[2].length;", "2");
        expect("[1,'1',1].indexOf('1')", "1");
        expect("[1,2,1].lastIndexOf(1,-2)", "0");
        expect("[1,2,3].includes(1,-2)", "0");
        expect("[1,null,2].join('-')", "1--2");
        expect("[1,2,3,4].slice(-3,-1).concat([4],5).join(':')", "2:3:4:5");
        expect("a = [{n:1}]; b = a.slice(); b[0].n = 2; return a[0].n;", "1");
        expect("[2,10,1].sort().reverse().join('/')", "2/10/1");
        expect("[1,2,3].fill(7,1,-1)", "1,7,3");
        expect("a = [1]; a.clear(); return a.length;", "0");
        expect("'煤,铁'.split(',').reverse().join('+')", "铁+煤");
        var data = new CompoundTag();
        var program = ScriptProgram.compile("a = []; a.push(1); yield a; a.push(2); return a;");
        var first = program.run(() -> data, 10);
        var last = program.run(() -> data, 10, first.continuation());
        if (!ScriptValues.text(first.value().orElseThrow()).equals("1")
                || !ScriptValues.text(last.value().orElseThrow()).equals("1,2")) throw new AssertionError("resume");
        System.out.println("Array checks passed");
    }
}
