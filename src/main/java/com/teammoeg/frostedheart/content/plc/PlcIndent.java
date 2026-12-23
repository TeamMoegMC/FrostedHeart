package com.teammoeg.frostedheart.content.plc;

/** A source edit with absolute selection bounds, independent of visual line wrapping. */
record PlcIndent(String text, int start, int end) {
    private static final String UNIT = "  ";

    /** Replace the selection with a newline or indent the affected logical lines. */
    static PlcIndent edit(String text, int start, int end, boolean newline, boolean outdent) {
        int first = text.lastIndexOf('\n', start - 1) + 1;
        if (newline || (start == end && !outdent)) {
            String insert = UNIT;
            if (newline) {
                String prefix = text.substring(first, start);
                String base = prefix.substring(0, prefix.length() - prefix.stripLeading().length());
                insert = "\n" + base;
                if (prefix.stripTrailing().endsWith("{")) insert += UNIT;
                if (prefix.stripTrailing().endsWith("{") && text.startsWith("}", end)) {
                    int caret = start + insert.length();
                    return new PlcIndent(text.substring(0, start) + insert + "\n" + base + text.substring(end), caret, caret);
                }
            }
            int caret = start + insert.length();
            return new PlcIndent(text.substring(0, start) + insert + text.substring(end), caret, caret);
        }

        StringBuilder result = new StringBuilder(text.length());
        result.append(text, 0, first);
        int lo = start, hi = end;
        int line = first;
        do {
            int next = text.indexOf('\n', line);
            next = next < 0 ? text.length() : next + 1;
            int removed = 0;
            if (outdent) {
                while (removed < UNIT.length() && line + removed < next && text.charAt(line + removed) == ' ') removed++;
                if (line == first) lo -= Math.min(removed, start - line);
                hi -= Math.min(removed, end - line);
            } else {
                result.append(UNIT);
                if (line == first && start > first) lo += UNIT.length();
                hi += UNIT.length();
            }
            result.append(text, line + removed, next);
            line = next;
        } while (line < end);
        return new PlcIndent(result.append(text, line, text.length()).toString(), lo, hi);
    }
}
