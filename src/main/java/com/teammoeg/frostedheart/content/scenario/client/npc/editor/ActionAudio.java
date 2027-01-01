package com.teammoeg.frostedheart.content.scenario.client.npc.editor;

import com.teammoeg.frostedheart.content.scenario.npc.NpcAction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Listener-relative audition and timeline sounds owned by one action editor. */
final class ActionAudio {
    private final List<SoundInstance> timeline = new ArrayList<>();
    private SoundInstance audition;
    private Cursor cursor;

    /** Require an explicit namespace just as the action pack reader does. */
    static boolean registered(String id) {
        return lookup(id) != null;
    }

    @Nullable
    private static SoundEvent lookup(String id) {
        if (id == null || id.indexOf(':') <= 0 || id.endsWith(":")) return null;
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null || !ForgeRegistries.SOUND_EVENTS.containsKey(key)) return null;
        return ForgeRegistries.SOUND_EVENTS.getValue(key);
    }

    @Nullable
    private static SoundInstance play(String id) {
        SoundEvent event = lookup(id);
        if (event == null) return null;
        var sound = SimpleSoundInstance.forUI(event, 1f, 1f);
        Minecraft.getInstance().getSoundManager().play(sound);
        return sound;
    }

    /** Replace the previous audition without interrupting timeline sounds. */
    void audition(String id) {
        if (audition != null) Minecraft.getInstance().getSoundManager().stop(audition);
        audition = play(id);
    }

    /** Begin a fresh preview, including every event at the selected tick. */
    void start(NpcAction action, int tick) {
        stop();
        int start = Math.max(0, tick);
        cursor = new Cursor(action, start);
        advance(start);
    }

    /** Advance using elapsed ticks from the action origin, before wrapping for display. */
    void advance(long absoluteTick) {
        if (cursor != null) cursor.advance(absoluteTick, event -> {
            SoundInstance sound = play(event.sound());
            if (sound != null) timeline.add(sound);
        });
    }

    /** Stop only the instances created by this editor, even for sounds also playing in the world. */
    void stop() {
        cursor = null;
        if (audition == null && timeline.isEmpty()) return;
        var sounds = Minecraft.getInstance().getSoundManager();
        if (audition != null) sounds.stop(audition);
        audition = null;
        timeline.forEach(sounds::stop);
        timeline.clear();
    }

    /** The next event in stable author order. Seeking creates a new cursor. */
    static final class Cursor {
        private final NpcAction action;
        private int cycle;
        private int index;

        Cursor(NpcAction action, int start) {
            this.action = action;
            cycle = start / action.duration();
            int local = start % action.duration();
            while (index < action.events().size() && action.events().get(index).at() < local) index++;
        }

        void advance(long tick, Consumer<NpcAction.Event> emit) {
            while (cycle < (action.repeatable() ? 3 : 1)) {
                while (index < action.events().size()) {
                    var event = action.events().get(index);
                    if ((long) cycle * action.duration() + event.at() > tick) return;
                    index++;
                    emit.accept(event);
                }
                cycle++;
                index = 0;
            }
        }
    }
}
