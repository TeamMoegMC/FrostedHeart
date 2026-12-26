package com.teammoeg.chorda.kscript;

/** A diagnostic with a language-independent key and literal arguments. */
public final class ScriptException extends IllegalArgumentException {
    public final String key;
    public final String[] arguments;
    private String location = "";

    public ScriptException(String key, Object... arguments) {
        super(key + java.util.Arrays.toString(arguments));
        this.key = key;
        this.arguments = java.util.Arrays.stream(arguments).map(String::valueOf).toArray(String[]::new);
    }

    void locate(String file, int line, int column) {
        location = file + ":" + line + ":" + column;
    }

    public String location() { return location; }
}
