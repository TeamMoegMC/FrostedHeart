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

import java.util.Locale;
import java.util.List;
import java.util.Map;

/** Prop pose channels for Minecraft's first-person renderer; no action state or camera effects. */
public final class FrostspinePose {
    public enum Cue { REST, AIM, PREPARE, INSPECT, NEEDS_CYCLE, CYCLE, REFILL, ACCEPTED, REFUSED, CHARGE, RECOVER, CYCLE_AIM }

    private FrostspinePose() {}

    /** Right-hand authored offsets in view units, rotations in degrees and support travel in [-1, 1]. */
    public static final class Pose {
        private float x, y, z, pitch, yaw, roll, support;

        /** Reusable destination for render-thread sampling. */
        public Pose() {}

        public float x() { return x; }
        public float y() { return y; }
        public float z() { return z; }
        public float pitch() { return pitch; }
        public float yaw() { return yaw; }
        public float roll() { return roll; }
        public float support() { return support; }

        private void set(float x, float y, float z, float pitch, float yaw, float roll, float support) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.pitch = pitch;
            this.yaw = yaw;
            this.roll = roll;
            this.support = support;
        }

        private void set(Key key) {
            set(key.x, key.y, key.z, key.pitch, key.yaw, key.roll, key.support);
        }

        private void set(Pose pose) {
            set(pose.x, pose.y, pose.z, pose.pitch, pose.yaw, pose.roll, pose.support);
        }

        private void blend(Pose from, Pose to, float t) {
            if (t == 0) set(from);
            else if (t == 1) set(to);
            else set(lerp(from.x, to.x, t), lerp(from.y, to.y, t), lerp(from.z, to.z, t),
                    lerp(from.pitch, to.pitch, t), lerp(from.yaw, to.yaw, t), lerp(from.roll, to.roll, t),
                    lerp(from.support, to.support, t));
        }
    }

    /** A single immutable key, with t normalized against a duration supplied by the caller. */
    public record Key(float t, float x, float y, float z, float pitch, float yaw, float roll,
                      float support) {
        public Key {
            if (!(t >= 0 && t <= 1 && support >= -1 && support <= 1)
                    || !Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)
                    || !Float.isFinite(pitch) || !Float.isFinite(yaw) || !Float.isFinite(roll)) {
                throw new IllegalArgumentException("Nonfinite view key or out-of-range t/support");
            }
        }
    }

    private static final Key NEUTRAL = new Key(0, 0, 0, 0, 0, 0, 0, 0);

    /** Interpolation is authored independently of the name of the action. */
    public enum Curve { LINEAR, SMOOTH, SMOOTH_PROGRESS, STEP }

    /** Immutable normalized view track. Samples outside its keys hold the nearest endpoint. */
    public static final class Track {
        private final Key[] keys;
        private final Key[] beforeJumps;
        private final Curve curve;
        private final float blendTicks;
        private final boolean overlayAim;
        private final String aimedVariant;

        public Track(List<Key> keys, Curve curve, float blendTicks, boolean overlayAim, String aimedVariant) {
            this(keys, curve, blendTicks, overlayAim, aimedVariant, null);
        }

        /** Optional left limits are indexed by key and apply only to the incoming segment. */
        public Track(List<Key> keys, Curve curve, float blendTicks, boolean overlayAim, String aimedVariant, Key[] beforeJumps) {
            if (beforeJumps != null && (keys.isEmpty() || beforeJumps.length != keys.size() || beforeJumps[0] != null)) {
                throw new IllegalArgumentException("Invalid view jump keys");
            }
            this.beforeJumps = beforeJumps == null ? null : beforeJumps.clone();
            if (keys.isEmpty() || !Float.isFinite(blendTicks) || blendTicks < 0) {
                throw new IllegalArgumentException("Expected view keys and a finite nonnegative blend time");
            }
            this.keys = keys.toArray(Key[]::new);
            for (int i = 1; i < this.keys.length; i++) {
                if (this.keys[i].t <= this.keys[i - 1].t) throw new IllegalArgumentException("View keys out of order at " + i);
            }
            this.curve = curve;
            this.blendTicks = blendTicks;
            this.overlayAim = overlayAim;
            this.aimedVariant = aimedVariant;
        }

        private void sample(float progress, Pose out) {
            float p = curve == Curve.SMOOTH_PROGRESS ? ease(progress) : unit(progress);
            int last = keys.length - 1;
            if (last == 0 || p <= keys[0].t) { out.set(keys[0]); return; }
            if (p >= keys[last].t) { out.set(keys[last]); return; }
            int lo = 0, hi = last;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (keys[mid].t <= p) lo = mid; else hi = mid;
            }
            Key a = keys[lo], b = keys[hi];
            if (curve == Curve.STEP || p == a.t) { out.set(a); return; }
            float t = (p - a.t) / (b.t - a.t);
            if (beforeJumps != null && beforeJumps[hi] != null) b = beforeJumps[hi];
            if (curve == Curve.SMOOTH) t = ease(t);
            out.set(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.z, b.z, t),
                    lerp(a.pitch, b.pitch, t), lerp(a.yaw, b.yaw, t), lerp(a.roll, b.roll, t),
                    lerp(a.support, b.support, t));
        }
    }

    /** Named tracks are resolved at reload. Built-in input roles have constant-time array bindings. */
    public static final class ClipSet {
        private static final Track REST_POSE = new Track(List.of(NEUTRAL), Curve.LINEAR, 2, false, "");
        public static final ClipSet IDENTITY = new ClipSet(Map.of());
        private final Map<String, Track> named;
        private final Track[] roles = new Track[Cue.values().length];
        private final Track[] aimed = new Track[roles.length];

        public ClipSet(Map<String, Track> named) {
            this.named = Map.copyOf(named);
            for (Cue role : Cue.values()) {
                Track track = this.named.getOrDefault(role.name().toLowerCase(Locale.ROOT), REST_POSE);
                roles[role.ordinal()] = track;
                aimed[role.ordinal()] = this.named.get(track.aimedVariant);
            }
        }

        /** Whether an authored track is available for a named action or sight role. */
        public boolean has(String name) { return named.containsKey(name); }

        /** Samples an independent overlay into caller-owned storage. */
        public void sampleOverlay(String name, float weight, Pose output) {
            if (weight <= 0) output.set(NEUTRAL);
            else named.getOrDefault(name, REST_POSE).sample(weight, output);
        }

        /** Authored terminal offset used as the reference when solving a model eye anchor. */
        public Key aimEndpoint() {
            Track aim = roles[Cue.AIM.ordinal()];
            return aim.keys[aim.keys.length - 1];
        }
    }

    /** Normalized blend progress shared by the rigid pose and the view authored on its clock. */
    public static float transitionWeight(double elapsedTicks, float duration) {
        return duration == 0 ? 1 : unit((float) elapsedTicks / duration);
    }

    /** One render-thread mixer per held view. The returned pose is overwritten on the next sample. */
    public static final class Mixer {
        private final Pose origin = new Pose(), target = new Pose(), applied = new Pose(), aimOffset = new Pose();
        private Cue activeCue;

        /** Current action cue, used by the sight-alignment layer. */
        public Cue cue() { return activeCue; }
        public boolean aimOverlay() { return activeTrack != null && activeTrack.overlayAim; }
        private ClipSet activeClips;
        private Track activeTrack;
        private long activeSegment;
        private double switchedAt;
        private float blend;

        public Mixer() {}

        /** Forget the old item/view pose instead of carrying it across an identity change. */
        public void reset() {
            activeCue = null;
            activeClips = null;
            activeTrack = null;
            applied.set(NEUTRAL);
        }

        /** A cue or reload begins at the last applied sample, then blends to the live target fraction. */
        public Pose sample(ClipSet clips, Cue cue, float normalizedProgress, double clientTickWithPartial) {
            return sample(clips, cue, normalizedProgress, clientTickWithPartial, 0);
        }

        /** Layers owner feedback and the manual cycle over the live sight picture. */
        public Pose sample(ClipSet clips, Cue cue, float normalizedProgress, double clientTickWithPartial, float aim) {
            return sample(clips, cue, "", normalizedProgress, clientTickWithPartial, aim);
        }

        /** An equipped mechanism can bind a named view, sharing the same sampler and transition rules. */
        public Pose sample(ClipSet clips, Cue cue, String slot, float normalizedProgress, double clientTickWithPartial, float aim) {
            return sample(clips, cue, slot, normalizedProgress, clientTickWithPartial, aim, 0);
        }

        /** A new segment starts a transition even when it reuses the same view track. */
        public Pose sample(ClipSet clips, Cue cue, String slot, float normalizedProgress, double clientTickWithPartial,
                           float aim, long segment) {
            return sample(clips, cue, slot, normalizedProgress, normalizedProgress, clientTickWithPartial, aim, segment);
        }

        /** Samples an authored view window without changing the rigid clip's action progress. */
        public Pose sample(ClipSet clips, Cue cue, String slot, float normalizedProgress, float viewProgress,
                           double clientTickWithPartial, float aim, long segment) {
            return sample(clips, cue, slot, normalizedProgress, viewProgress, clientTickWithPartial, aim, segment, null);
        }

        /** A co-authored view track overrides the independent cue view on the same source clock. */
        public Pose sample(ClipSet clips, Cue cue, String slot, float normalizedProgress, float viewProgress,
                           double clientTickWithPartial, float aim, long segment, Track authored) {
            return sample(clips, cue, slot, normalizedProgress, viewProgress, clientTickWithPartial, aim, segment,
                    authored, authored == null ? 0 : authored.blendTicks);
        }

        /** Co-authored view channels use the presentation's rigid transition duration. */
        public Pose sample(ClipSet clips, Cue cue, String slot, float normalizedProgress, float viewProgress,
                           double clientTickWithPartial, float aim, long segment, Track authored, float authoredBlendTicks) {
            Track track = authored != null ? authored : slot.isEmpty() ? clips.roles[cue.ordinal()] : clips.named.getOrDefault(slot, clips.roles[cue.ordinal()]);
            if (cue != activeCue || clips != activeClips || track != activeTrack || segment != activeSegment) {
                origin.set(applied);
                activeCue = cue;
                activeTrack = track;
                activeClips = clips;
                activeSegment = segment;
                switchedAt = clientTickWithPartial;
                blend = 0;
            }
            if (blend < 1) {
                float duration = authored == null ? track.blendTicks : authoredBlendTicks;
                float weight = transitionWeight(clientTickWithPartial - switchedAt, duration);
                blend = Math.max(blend, authored == null ? ease(weight) : weight);
            }
            track.sample(viewProgress, target);
            if (aim > 0 && track.overlayAim) {
                Track aimedVariant = authored == null && slot.isEmpty()
                        ? clips.aimed[cue.ordinal()] : clips.named.get(track.aimedVariant);
                if (aimedVariant != null) {
                    aimedVariant.sample(viewProgress, aimOffset);
                    target.blend(target, aimOffset, ease(aim));
                }
                clips.roles[Cue.AIM.ordinal()].sample(aim, aimOffset);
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
