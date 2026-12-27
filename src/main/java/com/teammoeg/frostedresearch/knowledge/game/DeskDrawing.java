package com.teammoeg.frostedresearch.knowledge.game;

/** The server checks an editable layout before allowing it to be filed. */
public interface DeskDrawing {
    String initialLayout();
    /** Reference layout for a completed task when this desk has no valid player solution. */
    String solution();
    boolean valid(String layout);
    boolean solved(String layout);
    default boolean canReroll() { return true; }
}
