/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.scenario.client.npc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame.Cue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Plays a reader's scene on the client tick clock. World rendering only interpolates
 * snapshots, so changing the frame rate or looking away cannot delay sounds or replies.
 */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT)
public final class NpcPlayback {
    private static final Map<UUID, NpcPlayback> SCENES = new LinkedHashMap<>();

    private final UUID scene;
    private final ClientLevel level;
    private final Map<String, NpcActor> actors = new LinkedHashMap<>();
    private final Deque<Cue> pending = new ArrayDeque<>();
    private final List<SoundInstance> sounds = new ArrayList<>();
    private int sequence = -1;
    private int elapsed, duration;
    private int fade, remaining;
    private boolean playing, skipping;

    private NpcPlayback(NpcFrame frame, ClientLevel level) {
        this.scene = frame.scene();
        this.level = level;
        for (NpcFrame.Actor actor : frame.actors())
            actors.put(actor.id(), new NpcActor(actor));
    }

    /** Applies an ordered block, replacement route or dismissal on the client thread. */
    public static void accept(NpcFrame frame) {
        ClientLevel level = Minecraft.getInstance().level;
        NpcPlayback show = SCENES.get(frame.scene());
        if (frame.sequence() < 0) {
            if (show != null && show.fade == 0) {
                show.cancel();
                show.remaining = show.fade = frame.fade();
                if (show.fade == 0)
                    SCENES.remove(frame.scene());
            }
            return;
        }
        if (show == null && level != null && !frame.actors().isEmpty()) {
            show = new NpcPlayback(frame, level);
            SCENES.put(frame.scene(), show);
        }
        if (show == null || show.level != level || show.skipping || show.fade > 0 || frame.sequence() <= show.sequence)
            return;

        show.sequence = frame.sequence();
        show.duration = frame.duration();
        show.elapsed = 0;
        show.playing = true;
        show.pending.clear();
        frame.cues().stream().sorted(Comparator.comparingInt(Cue::at)).forEachOrdered(show.pending::add);
        for (NpcActor actor : show.actors.values())
            actor.freeze();
        show.sounds.removeIf(sound -> !Minecraft.getInstance().getSoundManager().isActive(sound));
    }

    /** Consumes the foreground skip even between blocks, until the server dismisses the scene. */
    public static boolean skip() {
        for (NpcPlayback show : SCENES.values()) {
            if (show.fade != 0 || show.level != Minecraft.getInstance().level)
                continue;
            if (!show.skipping) {
                show.skipping = true;
                show.cancel();
                NpcFrame.skip(show.scene, show.sequence);
            }
            return true;
        }
        return false;
    }

    private void cancel() {
        playing = false;
        pending.clear();
        for (NpcActor actor : actors.values())
            actor.freeze();
        sounds.forEach(Minecraft.getInstance().getSoundManager()::stop);
        sounds.clear();
    }

    Vec3 target(Cue cue) {
        return cue.target().isEmpty() ? cue.path().get(0) : actors.get(cue.target()).eyes();
    }

    private void sound(Cue cue) {
        Vec3 source = target(cue);
        SoundInstance sound = new SimpleSoundInstance(new ResourceLocation(cue.value()), SoundSource.BLOCKS,
                1, 1, SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.LINEAR,
                source.x, source.y, source.z, false);
        sounds.add(sound);
        Minecraft.getInstance().getSoundManager().play(sound);
    }

    /**
     * At tick t the current pose already includes all actions ending at t. Dispatch
     * sounds at that pose, then prepare the t+1 sample for fractional rendering.
     */
    private void advance() {
        while (!pending.isEmpty() && pending.peek().at() == elapsed) {
            Cue cue = pending.remove();
            if (cue.kind().equals("sound"))
                sound(cue);
            else
                actors.get(cue.who()).start(cue);
        }
        if (elapsed == duration) {
            playing = false;
            for (NpcActor actor : actors.values())
                actor.freeze();
            NpcFrame.finished(scene, sequence);
            return;
        }
        elapsed++;
        for (NpcActor actor : actors.values())
            actor.walk(elapsed);
        for (NpcActor actor : actors.values())
            actor.animate(this);
    }

    /** Drop old dimensions before advancing any more cues. */
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SCENES.isEmpty())
            return;
        Minecraft mc = Minecraft.getInstance();
        var iterator = SCENES.values().iterator();
        while (iterator.hasNext()) {
            NpcPlayback show = iterator.next();
            if (show.level != mc.level || mc.player == null) {
                show.cancel();
                iterator.remove();
            } else if (!mc.isPaused()) {
                if (show.fade > 0 && --show.remaining == 0)
                    iterator.remove();
                else if (show.playing)
                    show.advance();
            }
        }
    }

    /** Draw private player models in world space without registering any entity. */
    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || SCENES.isEmpty())
            return;
        for (NpcPlayback show : SCENES.values()) {
            if (show.level != Minecraft.getInstance().level)
                continue;
            float alpha = show.fade == 0 ? 1 : (show.remaining - event.getPartialTick()) / show.fade;
            for (NpcActor actor : show.actors.values())
                actor.render(event, alpha);
        }
    }

    /** Stop only the sound instances owned by these scenes. */
    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SCENES.values().forEach(NpcPlayback::cancel);
        SCENES.clear();
    }
}
