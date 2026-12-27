package com.teammoeg.frostedheart.content.handheld.firearms.client;

import com.teammoeg.frostedheart.content.handheld.firearms.WeaponActions.Phase;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponMotion.Playback;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Client audio for accepted actions. Active tracks advance independently of model visibility. */
final class WeaponSounds {
    private static final ArrayList<Playing> ACTIVE = new ArrayList<>();
    private final Map<String, Cue> cues = new HashMap<>();
    private final Map<String, java.util.List<WeaponAudio.Key>> tracks;

    WeaponSounds(WeaponAudio audio) {
        this.tracks = audio.tracks;
        audio.sounds.forEach((name, voice) -> cues.put(name, new Cue(voice)));
    }

    /** Resolve file references once per resource generation. Vanilla events retain their weighted variants. */
    private record Clip(ResourceLocation id, WeighedSoundEvents file) {
        static Clip bake(WeaponAudio.Source source, String subtitle) {
            if (source == null) return null;
            var id = source.id();
            if (!source.file()) return new Clip(id, null);
            var one = ConstantFloat.of(1);
            var sound = new Sound(id.toString(), one, one, 1, Sound.Type.FILE, false, false, 16);
            if (Minecraft.getInstance().getResourceManager().getResource(sound.getPath()).isEmpty()) {
                com.mojang.logging.LogUtils.getLogger().warn("Missing sound file {}", sound.getPath());
                return null;
            }
            var file = new WeighedSoundEvents(id, subtitle);
            file.addSound(sound);
            return new Clip(id, file);
        }
    }

    private record Cue(Clip local, Clip world, float volume) {
        Cue(WeaponAudio.Voice voice) {
            this(Clip.bake(voice.local(), voice.subtitle()), Clip.bake(voice.world(), voice.subtitle()), voice.volume());
        }
    }

    /** The listener hears one relative clip. Other actors emit positional mono clips. */
    void play(String name, LivingEntity actor) {
        Cue cue = cues.get(name);
        if (cue == null || cue.volume <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        boolean self = actor == mc.player;
        Clip clip = self && cue.local != null ? cue.local : cue.world;
        if (clip == null) return;
        mc.getSoundManager().play(new OneShot(clip, actor, self, cue.volume));
    }

    private static final class OneShot extends SimpleSoundInstance {
        private final WeighedSoundEvents file;

        OneShot(Clip clip, LivingEntity actor, boolean self, float volume) {
            super(clip.id, SoundSource.PLAYERS, volume, 1, SoundInstance.createUnseededRandom(), false, 0,
                    self ? Attenuation.NONE : Attenuation.LINEAR, self ? 0 : actor.getX(),
                    self ? 0 : actor.getEyeY(), self ? 0 : actor.getZ(), self);
            this.file = clip.file;
        }

        @Override public WeighedSoundEvents resolve(SoundManager manager) {
            if (file == null) return super.resolve(manager);
            sound = file.getSound(random);
            return file;
        }
    }

    /** Open a new audio cursor only on a new action or step, after revision filtering. */
    static void transition(LivingEntity actor, Playback playback, WeaponSnapshot message, Phase next) {
        var previous = playback.reload();
        var incoming = message.reload();
        boolean changed = playback.session() != message.session() || next != playback.phase()
                || incoming.action() != previous.action() || incoming.step() != previous.step();
        if (!changed) return;
        stop(playback);
        if ((next == Phase.CYCLING || next == Phase.REPLENISHING) && message.duration() > 0) {
            boolean late = message.kind() == WeaponSnapshot.TRACKING || message.kind() == WeaponSnapshot.BOUND;
            ACTIVE.add(new Playing(actor, playback, late));
        }
    }

    static void stop(Playback playback) {
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            if (ACTIVE.get(i).owner == playback) ACTIVE.remove(i);
        }
    }

    static void clear() { ACTIVE.clear(); }

    /** A frame and a tick may both cross a key. The cursor consumes it only once. */
    static void advance(int tick, float partialTick) {
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            if (ACTIVE.get(i).advance(tick, partialTick)) ACTIVE.remove(i);
        }
    }

    private static final class Playing {
        private final LivingEntity actor;
        private final Playback owner;
        private final WeaponClipBindings.Sample sample = new WeaponClipBindings.Sample();
        private WeaponAudio.Cursor cursor;
        private WeaponModels model;
        private WeaponRig.Clip activeClip;
        private boolean late;

        Playing(LivingEntity actor, Playback owner, boolean late) {
            this.actor = actor;
            this.owner = owner;
            this.late = late;
        }

        boolean advance(int tick, float partial) {
            if (!owner.isBound() || actor.isRemoved()) return true;
            if (WeaponClient.heldPlayback(actor) != owner) {
                // Equipment may arrive after its first tracking snapshot.
                late = true;
                return cursor != null || owner.progress(tick, partial) >= 1;
            }
            var stack = actor.getMainHandItem();
            var current = WeaponModels.get(stack.getItem());
            if (current == null || current.bindings == null || (model != null && model != current)) return true;
            model = current;
            current.bindings.sample(WeaponClient.phaseCue(owner.phase()), stack, owner, tick, partial,
                    owner.progress(tick, partial), sample);
            if (sample.clip() == null || sample.restingView()) return true;
            if (cursor == null) {
                var keys = model.sounds.tracks.get(sample.source());
                if (keys == null) return true;
                activeClip = sample.clip();
                cursor = new WeaponAudio.Cursor(keys, late ? sample.seconds() : activeClip.startSeconds(), late);
            } else if (activeClip != sample.clip()) {
                return true;
            }
            WeaponAudio.Key key;
            while ((key = cursor.poll(sample.seconds())) != null) model.sounds.play(key.name(), actor);
            return cursor.finished();
        }
    }
}
