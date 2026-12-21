package com.teammoeg.chorda.kscript;

import net.minecraft.nbt.CompoundTag;

public final class ScriptStringsTest {
    private static void expect(String source, String expected) {
        var data = new CompoundTag();
        var result = ScriptProgram.compileValue(source).run(() -> data, 100);
        var actual = ScriptValues.text(result.value().orElseThrow());
        if (!expected.equals(actual)) throw new AssertionError(source + " -> " + actual);
    }

    public static void main(String[] args) {
        expect("' 白桦站　'.trim().slice(-2)", "桦站");
        expect("' abc '.trimStart().toUpperCase()", "ABC ");
        expect("' ABC '.trimEnd().toLowerCase()", " abc");
        expect("'雪'.charCodeAt(0)", "38634");
        expect("'🙂'.codePointAt(0)", "128578");
        expect("'abc'.at(-1)", "c");
        expect("''.at(0)", "null");
        expect("'abc'.charAt(3)", "");
        expect("'abc'.substring(3,1)", "bc");
        expect("'abc'.substr(-2,1)", "b");
        expect("'abc'.slice(2,1)", "");
        expect("'abab'.indexOf('b',2)", "3");
        expect("'abab'.lastIndexOf('a',1)", "0");
        expect("'abc'.includes('ab',1)", "0");
        expect("'abc'.startsWith('b',1) && 'abc'.endsWith('b',2)", "1");
        expect("'a.b.c'.replace('.', '$')", "a$b.c");
        expect("'a.b.c'.replaceAll('.', '$')", "a$b$c");
        expect("'ab'.replaceAll('', '-')", "-a-b-");
        expect("'a..'.split('.').length", "3");
        expect("'abc'.split('',2)[1]", "b");
        expect("''.split('').length", "0");
        expect("'x'.concat(2,'y').repeat(2)", "x2yx2y");
        expect("'7'.padStart(4,'ab').padEnd(6,'0')", "aba700");
        expect("let s = ''; for (v of '煤, 铁'.split(',')) s += v.trim(); return s;", "煤铁");
        for (String bad : new String[]{"'x'.repeat(-1)", "'x'.repeat(2147483647)", "'x'.getClass()"}) {
            try { expect(bad, ""); throw new AssertionError(bad); }
            catch (IllegalArgumentException expected) { }
        }
        System.out.println("String checks passed");
    }
}
