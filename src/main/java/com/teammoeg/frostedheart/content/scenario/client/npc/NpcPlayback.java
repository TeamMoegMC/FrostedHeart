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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame.Cue;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame.Motion;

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
    private final Map<Integer, Long> lastEvent = new HashMap<>();
    private NpcFrame block;
    private int previousTick, actionTick, dispatched;
    private int sequence = -1;
    private int elapsed;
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

        show.install(frame);
    }

    /** A detour replaces the relative walking schedule but never rewinds the action clock. */
    private void install(NpcFrame frame) {
        boolean detour = block != null && block.blockId() == frame.blockId();
        if (!detour) lastEvent.clear();
        block = frame;
        sequence = frame.sequence();
        elapsed = 0;
        playing = true;
        previousTick = actionTick = detour ? Math.max(actionTick, frame.elapsed()) : frame.elapsed();
        // The received pose includes transfers at this tick. A sound on this exact boundary
        // may still be pending locally, including a tick-zero event before the very first render.
        dispatched = detour ? Math.max(dispatched, frame.elapsed() - 1) : -1;
        pending.clear();
        frame.cues().stream().sorted(Comparator.comparingInt(Cue::at)).forEachOrdered(pending::add);
        for (NpcActor actor : actors.values()) actor.beginBlock();
        attachProps();
        for (Motion motion : frame.motions()) {
            NpcAction action = frame.actions().get(motion.id());
            action.tracks().forEach((bone, track) -> {
                boolean other = bone.startsWith("other.");
                NpcActor actor = actors.get(other ? motion.other() : motion.who());
                NpcActor partner = actors.get(other ? motion.who() : motion.other());
                actor.bind(motion, action, bone.substring(bone.indexOf('.') + 1), track, partner, other);
            });
        }
        sounds.removeIf(sound -> !Minecraft.getInstance().getSoundManager().isActive(sound));
    }

    /** Apply a complete ownership snapshot so even a replacement at the transfer tick is idempotent. */
    private void attachProps() {
        Map<String, String> hands = block.handsAt(actionTick);
        for (NpcActor actor : actors.values()) actor.hands(hands);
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
        previousTick = actionTick;
        lastEvent.clear();
        for (NpcActor actor : actors.values())
            actor.freeze();
        sounds.forEach(Minecraft.getInstance().getSoundManager()::stop);
        sounds.clear();
    }

    Vec3 target(Cue cue) {
        return cue.target().isEmpty() ? cue.path().get(0) : actors.get(cue.target()).eyes();
    }

    private void sound(String id, Vec3 source) {
        SoundInstance sound = new SimpleSoundInstance(new ResourceLocation(id), SoundSource.BLOCKS,
                1, 1, SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.LINEAR,
                source.x, source.y, source.z, false);
        // A repeating action can outlive many short one-shots between block boundaries.
        if (sounds.size() >= 16) sounds.removeIf(instance -> !Minecraft.getInstance().getSoundManager().isActive(instance));
        sounds.add(sound);
        Minecraft.getInstance().getSoundManager().play(sound);
    }

    /**
     * Only client ticks dispatch events. For a given step the sorted (cycle, event) pairs
     * are increasing, so a single cursor covers all repetitions and replacement sequences.
     */
    private void actionEvents() {
        if (dispatched >= actionTick) return;
        dispatched = actionTick;
        boolean transfer = false;
        for (Motion motion : block.motions()) {
            int age = actionTick - motion.at();
            if (age < 0) break;
            NpcAction action = block.actions().get(motion.id());
            if (action.handoff() != null && age == action.handoff().at()) transfer = true;
            if (action.events().isEmpty()) continue;
            int cycle = age / action.duration();
            if (cycle >= motion.repeat()) continue;
            int tick = age % action.duration();
            for (int i = 0; i < action.events().size(); i++) {
                NpcAction.Event event = action.events().get(i);
                if (event.at() > tick) break;
                if (event.at() < tick) continue;
                long cursor = (long) cycle * action.events().size() + i;
                if (cursor <= lastEvent.getOrDefault(motion.index(), -1L)) continue;
                lastEvent.put(motion.index(), cursor);
                sound(event.sound(), switch (event.source()) {
                    case "grip" -> motion.grip();
                    case "target" -> motion.target();
                    default -> actors.get(motion.actor(event.source())).eyes();
                });
            }
        }
        if (transfer) attachProps();
    }

    /**
     * At tick t the current pose already includes all actions ending at t. Dispatch
     * sounds at that pose, then prepare the t+1 sample for fractional rendering.
     */
    private void advance() {
        while (!pending.isEmpty() && pending.peek().at() == elapsed) {
            Cue cue = pending.remove();
            if (cue.kind().equals("sound"))
                sound(cue.value(), target(cue));
            else
                actors.get(cue.who()).start(cue);
        }
        actionEvents();
        previousTick = actionTick;
        if (elapsed == block.duration()) {
            playing = false;
            for (NpcActor actor : actors.values())
                actor.freeze();
            NpcFrame.finished(scene, sequence);
            return;
        }
        elapsed++;
        actionTick = Math.max(actionTick, block.elapsed() + elapsed);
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
            double clock = show.previousTick + (show.actionTick - show.previousTick) * (double) event.getPartialTick();
            for (NpcActor actor : show.actors.values())
                actor.render(event, alpha, clock);
        }
    }

    /** Stop only the sound instances owned by these scenes. */
    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SCENES.values().forEach(NpcPlayback::cancel);
        SCENES.clear();
    }
}
