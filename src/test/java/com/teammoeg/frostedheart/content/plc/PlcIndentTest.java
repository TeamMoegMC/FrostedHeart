package com.teammoeg.frostedheart.content.plc;

/** Standalone checks for text and selection bounds without loading the client. */
public final class PlcIndentTest {
    public static void main(String[] args) {
        check("", 0, 0, false, false, "  ", 2, 2);
        check("  a", 3, 3, true, false, "  a\n  ", 6, 6);
        check("  {}", 3, 3, true, false, "  {\n    \n  }", 8, 8);
        check("{", 1, 1, true, false, "{\n  ", 4, 4);
        check("a\nb\nc", 0, 4, false, false, "  a\n  b\nc", 0, 8);
        check("  a\n  b\nc", 0, 8, false, true, "a\nb\nc", 0, 4);
        check(" a\n  b", 1, 4, false, true, "a\nb", 0, 2);
        check("  a", 1, 1, false, true, "a", 0, 0);
        check("abc\n", 4, 4, false, true, "abc\n", 4, 4);
        check("abc\n\nx", 1, 6, false, false, "  abc\n  \n  x", 3, 12);
        check("  abc", 2, 5, true, false, "  \n  ", 5, 5);
    }

    private static void check(String text, int lo, int hi, boolean enter, boolean shift,
                              String expected, int start, int end) {
        var edit = PlcIndent.edit(text, lo, hi, enter, shift);
        if (!edit.equals(new PlcIndent(expected, start, end))) throw new AssertionError(edit);
    }
}
