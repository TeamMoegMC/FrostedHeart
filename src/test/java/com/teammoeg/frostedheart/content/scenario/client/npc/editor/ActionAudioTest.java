package com.teammoeg.frostedheart.content.scenario.client.npc.editor;

import com.teammoeg.frostedheart.content.scenario.npc.NpcAction;

import java.util.ArrayList;
import java.util.List;

/** Headless regression checks for editor audio timing, independent of the client sound engine. */
public final class ActionAudioTest {
    private static NpcAction action(int duration, boolean repeat, NpcAction.Event... events) {
        return new NpcAction(duration, repeat, false, ActionDraft.blank(duration).tracks(), List.of(events), null);
    }

    private static void expect(ActionAudio.Cursor cursor, long tick, NpcAction.Event... expected) {
        var actual = new ArrayList<NpcAction.Event>();
        cursor.advance(tick, actual::add);
        if (!actual.equals(List.of(expected))) throw new AssertionError("Unexpected events at " + tick + ": " + actual);
    }

    public static void main(String[] args) {
        var first = new NpcAction.Event(0, "test:first", "who");
        var a = new NpcAction.Event(2, "test:a", "who");
        var b = new NpcAction.Event(2, "test:b", "other");
        var last = new NpcAction.Event(3, "test:last", "who");
        var loop = action(4, true, a, first, last, b);
        var cursor = new ActionAudio.Cursor(loop, 0);
        expect(cursor, 0, first);
        expect(cursor, 0);
        expect(cursor, 2, a, b);
        expect(cursor, 1);
        expect(cursor, 4, last, first);
        expect(cursor, 4);
        expect(cursor, 12, a, b, last, first, a, b, last);
        expect(cursor, Long.MAX_VALUE);

        var seek = new ActionAudio.Cursor(loop, 2);
        expect(seek, 2, a, b);
        expect(seek, 10, last, first, a, b, last, first, a, b);
        expect(seek, 11, last);
        expect(new ActionAudio.Cursor(loop, 4), 4, first);
        expect(new ActionAudio.Cursor(loop, 12), Long.MAX_VALUE);
        expect(new ActionAudio.Cursor(action(4, false, first, last), 1), Long.MAX_VALUE, last);
        expect(new ActionAudio.Cursor(action(1, true), 0), Long.MAX_VALUE);

        var longLoop = new ActionAudio.Cursor(action(Integer.MAX_VALUE, true, first), 0);
        expect(longLoop, Integer.MAX_VALUE, first, first);
        expect(longLoop, 2L * Integer.MAX_VALUE - 1);
        expect(longLoop, 2L * Integer.MAX_VALUE, first);
        System.out.println("NPC editor audio seek, skipped frames, same-tick events and repeat boundaries passed");
    }
}
