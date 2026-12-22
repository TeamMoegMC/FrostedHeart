package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.kscript.ScriptFormatter;

/** Standalone formatting regression cases, including idempotence and token safety. */
public final class PlcFormatTest {
    public static void main(String[] args) {
        check("if(PIN[0]>0){\nPIN[1]=15;\n}else{\nPIN[1]=0;\n}",
                "if (PIN[0] > 0) {\n  PIN[1] = 15;\n} else {\n  PIN[1] = 0;\n}");
        check("a=-1.5e-2;b=a- -2;", "a = -1.5e-2; b = a - -2;");
        check("x=f(1,2,[3,4]);", "x = f(1, 2, [3, 4]);");
        check("x='a  { + b';// x=y  z", "x = 'a  { + b'; // x=y  z");
        check("/* {\n   } */x=1;", "/* {\n   } */ x = 1;");
        check("a=1;  \n\n \n b=2;  \n", "a = 1;\n\nb = 2;\n");
        check("for(i=0;i<5;i++){x+=i;}", "for (i = 0; i < 5; i++) { x += i; }");
        check("a=b?.c(1,2)??0;", "a = b?.c(1, 2) ?? 0;");
        check("a='oops", "a='oops");
        check("a=1;/*", "a=1;/*");
        check("x=\"a\\\" // b\";", "x = \"a\\\" // b\";");
        check("a=1;\n// }\nb=2;", "a = 1;\n// }\nb = 2;");
        if (!ScriptFormatter.format("a=1", 3).equals("a=1")) throw new AssertionError("limit");
        if (ScriptFormatter.position("x=1;y", "x = 1; y", 5) != 8) throw new AssertionError("caret");
    }

    private static void check(String input, String expected) {
        String actual = ScriptFormatter.format(input, 4096);
        if (!actual.equals(expected) || !actual.equals(ScriptFormatter.format(actual, 4096)))
            throw new AssertionError(input + " -> " + actual);
    }
}
