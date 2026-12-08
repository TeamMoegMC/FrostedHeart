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

package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Prop pose channels for Minecraft's first-person renderer; no action state or camera effects. */
public final class FrostspinePose {
    public enum Cue { REST, AIM, PREPARE, INSPECT, NEEDS_CYCLE, CYCLE, REFILL, ACCEPTED, REFUSED, CHARGE, RECOVER, CYCLE_AIM }

    private FrostspinePose() {}

    /** Right-hand authored offsets in view units, rotations in degrees and support travel in [-1, 1]. */
    public static final class Pose {
        private float x, y, z, pitch, yaw, roll, support, accent;

        private Pose() {}

        public float x() { return x; }
        public float y() { return y; }
        public float z() { return z; }
        public float pitch() { return pitch; }
        public float yaw() { return yaw; }
        public float roll() { return roll; }
        public float support() { return support; }

        /** The sampled decorative cycle accent in [0, 1], including neutral recovery. */
        public float accent() { return accent; }

        private void set(float x, float y, float z, float pitch, float yaw, float roll, float support, float accent) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.pitch = pitch;
            this.yaw = yaw;
            this.roll = roll;
            this.support = support;
            this.accent = accent;
        }

        private void set(Key key) {
            set(key.x, key.y, key.z, key.pitch, key.yaw, key.roll, key.support, key.accent);
        }

        private void set(Pose pose) {
            set(pose.x, pose.y, pose.z, pose.pitch, pose.yaw, pose.roll, pose.support, pose.accent);
        }

        private void blend(Pose from, Pose to, float t) {
            if (t == 0) set(from);
            else if (t == 1) set(to);
            else set(lerp(from.x, to.x, t), lerp(from.y, to.y, t), lerp(from.z, to.z, t),
                    lerp(from.pitch, to.pitch, t), lerp(from.yaw, to.yaw, t), lerp(from.roll, to.roll, t),
                    lerp(from.support, to.support, t), unit(lerp(from.accent, to.accent, t)));
        }
    }

    /** A single immutable key, with t normalized against a duration supplied by the caller. */
    public record Key(float t, float x, float y, float z, float pitch, float yaw, float roll,
                      float support, float accent) {
        public Key {
            if (!(t >= 0 && t <= 1 && support >= -1 && support <= 1 && accent >= 0 && accent <= 1)
                    || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)
                    || !Float.isFinite(pitch) || !Float.isFinite(yaw) || !Float.isFinite(roll)) {
                throw new IllegalArgumentException("Nonfinite A1 key or out-of-range t/support/accent");
            }
        }
    }

    private static final Key NEUTRAL = new Key(0, 0, 0, 0, 0, 0, 0, 0, 0);

    /** Validated snapshot. Built at reload time; render sampling needs no lookup or allocation. */
    public static final class ClipSet {
        public static final ClipSet IDENTITY = new ClipSet();
        private final Key[][] tracks = new Key[Cue.values().length][];

        private ClipSet() {
            Arrays.fill(tracks, new Key[] { NEUTRAL });
        }

        public ClipSet(Map<Cue, List<Key>> source) {
            for (Cue cue : Cue.values()) {
                List<Key> keys = source.get(cue);
                if (cue == Cue.CYCLE_AIM && keys == null) continue;
                if (keys == null || keys.size() < 3 || keys.size() > 5) {
                    throw new IllegalArgumentException("Expected 3–5 A1 keys for " + cue);
                }
                Key[] track = keys.toArray(Key[]::new);
                if (track[0].t != 0 || track[track.length - 1].t != 1) {
                    throw new IllegalArgumentException("A1 clip must start at 0 and end at 1: " + cue);
                }
                if (track[0].accent != 0 || track[track.length - 1].accent != 0) {
                    throw new IllegalArgumentException("A1 accent must start and end at rest: " + cue);
                }
                for (int i = 1; i < track.length; ++i) {
                    if (track[i].t <= track[i - 1].t) {
                        throw new IllegalArgumentException("A1 clip keys must strictly increase: " + cue);
                    }
                    if (cue != Cue.CYCLE && track[i].accent != 0) {
                        throw new IllegalArgumentException("A1 accent is authored only in CYCLE: " + cue);
                    }
                }
                tracks[cue.ordinal()] = track;
            }
        }

        private void sample(Cue cue, float progress, Pose out) {
            Key[] track = tracks[cue.ordinal()];
            // Aim is one continuous gesture even when the resource contains a middle key.
            float p = cue == Cue.AIM ? ease(progress) : unit(progress);
            if (track.length == 1 || p == 0) {
                out.set(track[0]);
                return;
            }
            int i = 1;
            while (i < track.length - 1 && p > track[i].t) ++i;
            Key a = track[i - 1], b = track[i];
            if (p == b.t) {
                out.set(b);
                return;
            }
            float t = (p - a.t) / (b.t - a.t);
            if (cue != Cue.AIM) t = ease(t);
            out.set(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.z, b.z, t),
                    lerp(a.pitch, b.pitch, t), lerp(a.yaw, b.yaw, t), lerp(a.roll, b.roll, t),
                    lerp(a.support, b.support, t), unit(lerp(a.accent, b.accent, t)));
        }
    }

    /** One render-thread mixer per held view. The returned pose is overwritten on the next sample. */
    public static final class Mixer {
        private static final double BLEND_TICKS = 2;
        private final Pose origin = new Pose(), target = new Pose(), applied = new Pose(), aimOffset = new Pose();
        private Cue activeCue;
        private float progress;

        /** Current action and unblended service-clock fraction for the part animation. */
        public Cue cue() { return activeCue; }
        public float progress() { return progress; }
        private ClipSet activeClips;
        private double switchedAt;
        private float blend;

        public Mixer() {}

        /** Forget the old item/view pose instead of carrying it across an identity change. */
        public void reset() {
            activeCue = null;
            activeClips = null;
            applied.set(NEUTRAL);
        }

        /** A cue or reload begins at the last applied sample, then blends to the live target fraction. */
        public Pose sample(ClipSet clips, Cue cue, float normalizedProgress, double clientTickWithPartial) {
            return sample(clips, cue, normalizedProgress, clientTickWithPartial, 0);
        }

        /** Layers owner feedback and the manual cycle over the live sight picture. */
        public Pose sample(ClipSet clips, Cue cue, float normalizedProgress, double clientTickWithPartial, float aim) {
            if (cue != activeCue || clips != activeClips) {
                origin.set(applied);
                activeCue = cue;
                activeClips = clips;
                switchedAt = clientTickWithPartial;
                blend = 0;
            }
            blend = Math.max(blend, ease((float) ((clientTickWithPartial - switchedAt) / (cue == Cue.ACCEPTED ? .5 : BLEND_TICKS))));
            progress = unit(normalizedProgress);
            clips.sample(cue, progress, target);
            // Blend the two authored views using the live aim weight, including mid-cycle releases.
            if (aim > 0 && (cue == Cue.ACCEPTED || cue == Cue.REFUSED || cue == Cue.CYCLE || cue == Cue.RECOVER)) {
                float sightWeight = aim;
                if (cue == Cue.CYCLE && clips.tracks[Cue.CYCLE_AIM.ordinal()] != null) {
                    float contact = target.accent;
                    clips.sample(Cue.CYCLE_AIM, progress, aimOffset);
                    target.blend(target, aimOffset, ease(aim));
                    target.accent = contact;
                } else if (cue == Cue.CYCLE) {
                    sightWeight *= 1 - .78F * target.accent; // Older packs define only the hip cycle.
                }
                clips.sample(Cue.AIM, sightWeight, aimOffset);
                target.x += aimOffset.x;
                target.y += aimOffset.y;
                target.z += aimOffset.z;
                target.pitch += aimOffset.pitch;
                target.yaw += aimOffset.yaw;
                target.roll += aimOffset.roll;
                target.support = Math.max(-1, Math.min(1, target.support + aimOffset.support));
            }
            applied.blend(origin, target, blend);
            return applied;
        }
    }

    private static float unit(float value) {
        return value > 0 ? Math.min(1, value) : 0;
    }

    private static float ease(float value) {
        float p = unit(value);
        return p * p * (3 - 2 * p);
    }

    private static float lerp(float a, float b, float t) {
        return a * (1 - t) + b * t;
    }
}
