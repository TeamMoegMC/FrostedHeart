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

import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxActions.Phase;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/** Model-only pose of the existing graybox marker and body. Never changes a gameplay deadline. */
public final class GreyboxMotion {
    public static final float MARKER_X = .36F, SPINE_TOP = .63F, MARKER_HEIGHT = .105F;
    private static final int TRANSIENT_TICKS = 4;
    public enum Light { READY, EMPTY, AMBER, TEAL, LIT, VIOLET, RED }

    public record Pose(float markerSide, float markerTravel, float markerHeight, float lean, float roll, Light light) {}

    /** Monotonic client input time for one real key press. A cleared gesture cannot be completed by its late release. */
    public static final class InspectionGesture {
        public static final int HOLD_MILLIS = 300;
        private static final float TURN_MILLIS = 100;
        private boolean tracking;
        private long pressedAt;

        public boolean isTracking() {
            return tracking;
        }

        public void press(long now) {
            if (tracking) return;
            tracking = true;
            pressedAt = now;
        }

        /** Releases the gesture and returns true only for a tap, even if no frame sampled the hold. */
        public boolean release(long now) {
            boolean tap = tracking && !isInspecting(now);
            clear();
            return tap;
        }

        public boolean isInspecting(long now) {
            return tracking && now - pressedAt >= HOLD_MILLIS;
        }

        public float prepareProgress(long now) {
            return tracking ? Mth.clamp((float) (now - pressedAt) / HOLD_MILLIS, 0, 1) : 0;
        }

        public float poseWeight(long now) {
            if (!isInspecting(now)) return 0;
            return ease(Mth.clamp((now - pressedAt - HOLD_MILLIS) / TURN_MILLIS, 0, 1));
        }

        public void clear() {
            tracking = false;
        }
    }

    /** Client samples a clock anchored by a server edge; no packet or item write is performed here. */
    public static final class Playback {
        private Phase phase = Phase.UNBOUND;
        private long session;
        private int start, duration;
        private int flashStart, recoveryStart;
        private boolean flashing, dry;
        @Nullable private Pose recoveryOrigin;

        public long session() {
            return session;
        }

        public boolean isBound() {
            return phase != Phase.UNBOUND;
        }

        /** Waiting for a manual cycle is not itself a running action. */
        public boolean isIdle() {
            return phase == Phase.READY || phase == Phase.NEEDS_CYCLE;
        }

        public void update(long nextSession, Phase next, int remaining, int tick, boolean stateEdge) {
            int nextDuration = GreyboxActions.displayDuration(next);
            if (nextSession != session || next != phase) {
                recoveryOrigin = stateEdge && nextSession == session && duration > 0 && nextDuration == 0
                        && next != Phase.UNBOUND ? pose(phase, progress(tick, 0), true, 0, false) : null;
                recoveryStart = tick;
                if (nextSession != session || nextDuration > 0 || next == Phase.UNBOUND) flashing = false;
            }
            session = nextSession;
            phase = next;
            duration = nextDuration;
            start = tick - Math.max(0, duration - remaining);
        }

        public Phase phase() {
            return phase;
        }

        public boolean didRefuse() {
            return dry;
        }

        public float flashWeight(int tick, float partialTick) {
            return flashing ? 1 - Mth.clamp((tick - flashStart + partialTick) / TRANSIENT_TICKS, 0, 1) : 0;
        }

        public float progress(int tick, float partialTick) {
            return duration == 0 ? 0 : Mth.clamp((tick - start + partialTick) / duration, 0, 1);
        }

        public void flash(int tick, boolean refused) {
            flashStart = tick;
            flashing = true;
            dry = refused;
            recoveryOrigin = null;
        }

        public Pose sample(int tick, float partialTick, boolean hasSupply) {
            float flash = flashWeight(tick, partialTick);
            if (flash == 0) flashing = false;
            Pose current = pose(phase, progress(tick, partialTick), hasSupply, flash, dry);
            if (recoveryOrigin == null) return current;
            float elapsed = (tick - recoveryStart + partialTick) / TRANSIENT_TICKS;
            if (elapsed < 1) return settle(recoveryOrigin, current, elapsed);
            recoveryOrigin = null;
            return current;
        }
    }

    /** Recognizes one completed virtual cycle, not its preview, refusal, or invalidation. */
    public static boolean completedCycle(Phase before, Phase after, int kind) {
        return before == Phase.CYCLING && after == Phase.READY && kind == GreyboxDisplay.STATE;
    }

    private GreyboxMotion() {}

    public static Pose pose(Phase phase, float progress, boolean hasSupply, float feedback, boolean refused) {
        float p = Mth.clamp(progress, 0, 1);
        float eased = ease(p);
        float arch = 4 * p * (1 - p);
        float side = 0, travel = .18F, height = SPINE_TOP, lean = 0, roll = 0;
        Light light = hasSupply ? Light.READY : Light.EMPTY;
        switch (phase) {
            case NEEDS_CYCLE -> {
                light = Light.AMBER;
                travel += .18F;
            }
            case CYCLING -> {
                light = Light.AMBER;
                travel += .18F * (1 - eased);
                height += .19F * arch;
                lean = -11 * arch;
            }
            case CHARGING -> {
                light = p < 1 ? Light.TEAL : Light.LIT;
                travel += .38F * eased;
                height += .072F * eased;
                lean = -5 * eased;
            }
            case REPLENISHING -> {
                // The old vertical dip put the entire marker behind the spine. Move it across
                // the side instead and leave its top above the spine at every point.
                light = Light.VIOLET;
                side = .29F * arch;
                height -= .047F * arch;
                lean = 14 * arch;
                roll = -10 * arch;
            }
            default -> { }
        }
        if (feedback > 0) {
            float power = Mth.clamp(feedback, 0, 1);
            light = refused ? Light.RED : Light.LIT;
            lean -= power * (refused ? 3 : 7);
            if (refused) roll += 5 * power;
            else height += .09F * power;
        }
        return new Pose(side, travel, height, lean, roll, light);
    }

    /** Keep the last visible position momentarily, but use the new stable colour immediately. */
    public static Pose settle(Pose origin, Pose stable, float progress) {
        if (progress >= 1) return stable;
        float p = ease(Mth.clamp(progress, 0, 1));
        return new Pose(Mth.lerp(p, origin.markerSide, stable.markerSide),
                Mth.lerp(p, origin.markerTravel, stable.markerTravel),
                Mth.lerp(p, origin.markerHeight, stable.markerHeight),
                Mth.lerp(p, origin.lean, stable.lean), Mth.lerp(p, origin.roll, stable.roll), stable.light);
    }

    private static float ease(float p) {
        return p * p * (3 - 2 * p);
    }
}
