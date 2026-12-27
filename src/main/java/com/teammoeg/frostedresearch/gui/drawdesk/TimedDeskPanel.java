package com.teammoeg.frostedresearch.gui.drawdesk;

import com.teammoeg.frostedresearch.knowledge.game.DeskCompletion;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/** Timed completion for task papers. Reopen the board after the server has saved the solution. */
abstract class TimedDeskPanel extends DeskMinigamePanel {
    protected final DrawDeskScreen desk;
    protected final String run, task;
    protected final Component title;
    protected boolean done;
    private final DeskCompletionTimer timer;

    TimedDeskPanel(DrawDeskLayer parent, DrawDeskScreen desk, String run, String task, Component title) {
        super(parent);
        this.desk = desk;
        this.run = run;
        this.task = task;
        this.title = title;
        timer = new DeskCompletionTimer(this, desk, run, task, "");
    }

    @Override public Component projectTitle() { return title; }

    /** Available only once the server has opened the actual task paper. */
    protected abstract DeskCompletion offer();

    protected void addAutoButton(int x, int y, int w, int h) {
        timer.button.setPosAndSize(x, y, w, h);
        add(timer.button);
    }

    @Override public void flushPending() { timer.cancel(); }

    void receiveAuto(CompoundTag reply) {
        if (timer.receive(reply)) {
            done = true;
            start();
        }
    }

    @Override public void tick() {
        super.tick();
        timer.tick(done ? null : offer());
    }
}
