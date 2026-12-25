package com.teammoeg.chorda.kscript;

/** A script diagnostic whose message can be shown directly to the author. */
public final class ScriptException extends IllegalArgumentException {
    public ScriptException(String message) {
        super(message);
    }
}
