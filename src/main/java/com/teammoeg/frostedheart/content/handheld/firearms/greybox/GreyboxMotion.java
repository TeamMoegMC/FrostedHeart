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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

/** Client clocks, inspection gestures and held-view feedback. */
public final class GreyboxMotion {
    private static final int TRANSIENT_TICKS = 4;
    public enum Light { READY, EMPTY, AMBER, TEAL, LIT, VIOLET, RED }

    /** First-person pose weight in [0, 1]. Measured along the view ray in Minecraft blocks. */
    public static float wallLowering(Player player) {
        return wallLowering(player, player.level());
    }

    /** Probe the view center and the held side against the same Minecraft collision shapes. */
    static float wallLowering(Player player, BlockGetter world) {
        final double reach = 1.15;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(reach));
        double side = player.getMainArm() == HumanoidArm.RIGHT ? -.18 : .18;
        double yaw = Math.toRadians(player.getYRot());
        Vec3 heldEnd = end.add(Math.cos(yaw) * side, -.08, Math.sin(yaw) * side);
        double nearest = Math.min(clearFraction(player, world, eye, end), clearFraction(player, world, eye, heldEnd));
        return (float) Mth.clamp((1 - nearest) * reach / (reach - .35), 0, 1);
    }

    private static double clearFraction(Player player, BlockGetter world, Vec3 from, Vec3 to) {
        var hit = world.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? 1 : Math.sqrt(from.distanceToSqr(hit.getLocation()) / from.distanceToSqr(to));
    }

    /** Faster tuck, slower return. Advance once per client tick and interpolate for rendering. */
    public static float approachLowering(float current, float target) {
        return current + Mth.clamp(target - current, -.20F, .35F);
    }

    /** Monotonic client input time for one real key press. A cleared gesture cannot be completed by its late release. */
    public static final class InspectionGesture {
        public static final int HOLD_MILLIS = 300;
        public static final int TURN_MILLIS = 780;
        public static final int RETURN_MILLIS = 420;
        private boolean tracking;
        private long pressedAt, releasedAt;
        private float releaseWeight;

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
            if (!tracking) return false;
            boolean tap = !isInspecting(now);
            releaseWeight = poseWeight(now);
            releasedAt = now;
            tracking = false;
            return tap;
        }

        public boolean isInspecting(long now) {
            return tracking && now - pressedAt >= HOLD_MILLIS;
        }

        /** Reveal the synchronized count when the held inspection reaches its reading pose. */
        public boolean canRead(long now) {
            return tracking && now - pressedAt >= HOLD_MILLIS + TURN_MILLIS;
        }

        /** Scrubs back from the visible pose on normal release. Conflicting actions clear it outright. */
        public float poseWeight(long now) {
            if (tracking) return ease(Mth.clamp((now - pressedAt - HOLD_MILLIS) / (float) TURN_MILLIS, 0, 1));
            if (releaseWeight <= 0) return 0;
            float elapsed = (now - releasedAt) / (RETURN_MILLIS * releaseWeight);
            return releaseWeight * (1 - ease(Mth.clamp(elapsed, 0, 1)));
        }

        public boolean isPresenting(long now) {
            return isInspecting(now) || (!tracking && poseWeight(now) > 0);
        }

        public void clear() {
            tracking = false;
            releaseWeight = 0;
        }
    }

    /** Client samples a clock anchored by a server edge; no packet or item write is performed here. */
    public static final class Playback {
        private Phase phase = Phase.UNBOUND;
        private GreyboxDisplay.ReloadView reload = GreyboxDisplay.ReloadView.IDLE;

        /** Model-local gesture selected from the original authoritative request. */
        public GreyboxDisplay.ReloadView reload() { return reload; }

        public void setReload(GreyboxDisplay.ReloadView next) { reload = next; }
        private net.minecraft.nbt.CompoundTag fields;
        private int channelsAt, channelGeneration;

        /** Apply a sparse authoritative snapshot. Held effects use this clock between input edges. */
        public void setFields(net.minecraft.nbt.CompoundTag next, int tick) {
            boolean sounded = hasActiveChannel();
            fields = next;
            if (sounded != hasActiveChannel()) ++channelGeneration;
            channelsAt = tick;
        }
        public int channelGeneration() { return channelGeneration; }
        public boolean hasActiveChannel() {
            return fields != null && (fields.contains(ChargeChannels.PRIMARY_CLOCK) || fields.contains(ChargeChannels.AUXILIARY_CLOCK));
        }
        /** Named presentation supplied by the active equipped mechanism. Empty uses the ordinary slot. */
        public String sight() { return fields == null || !fields.contains("sight") ? "iron" : fields.getString("sight"); }
        public String actionSlot() { return fields == null ? "" : fields.getString("action"); }
        public float actionProgress(double now) {
            if (fields == null) return 0;
            int duration = fields.getInt("actionDuration");
            return duration > 0 ? Math.max(0, clockProgress("actionElapsed", duration, now)) : field("actionProgress", 0);
        }
        /** Returns a model-published numeric field or its configured default. */
        public float field(String key, float fallback) {
            return fields != null && fields.contains(key, net.minecraft.nbt.Tag.TAG_ANY_NUMERIC) ? fields.getFloat(key) : fallback;
        }
        public float channelProgress(boolean secondary, int holdTicks, int tick, float partial) {
            return clockProgress(secondary ? ChargeChannels.AUXILIARY_CLOCK : ChargeChannels.PRIMARY_CLOCK, holdTicks, tick + (double) partial);
        }
        /** Sample a named elapsed-tick field against its last authoritative update. */
        public float clockProgress(String key, int duration, double now) {
            float elapsed = field(key, -1);
            return elapsed < 0 ? -1 : Mth.clamp((float) ((elapsed + now - channelsAt) / duration), 0, 1);
        }
        private long lastSession;
        private int lastRevision;

        /** Full snapshots can skip revisions. Duplicate and older edges, including effects, are ignored. */
        public void clearRevision() { lastSession = 0; lastRevision = 0; }

        public boolean acceptRevision(long lease, int revision) {
            if (lease < lastSession || (lease == lastSession && revision <= lastRevision)) return false;
            lastSession = lease;
            lastRevision = revision;
            return true;
        }

        private long session;
        private int start, duration;
        private double flashStart;
        private double shotTick = Double.NEGATIVE_INFINITY;
        private boolean flashing, dry;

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

        /** Anchors playback to the server's action duration and the remaining ticks at this edge. */
        public void update(long nextSession, Phase next, int remaining, int nextDuration, int tick) {
            if (nextSession != session || next != phase) {
                if (nextSession != session || nextDuration > 0 || next == Phase.UNBOUND) flashing = false;
            }
            if (next == Phase.UNBOUND || session != nextSession) {
                shotTick = Double.NEGATIVE_INFINITY;
                setFields(null, tick);
            }
            session = nextSession;
            phase = next;
            if (next != Phase.REPLENISHING && next != Phase.CYCLING) reload = GreyboxDisplay.ReloadView.IDLE;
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
            return flashing ? 1 - Mth.clamp((float) ((tick + (double) partialTick - flashStart) / TRANSIENT_TICKS), 0, 1) : 0;
        }

        /** Time since the most recent accepted shot, in render ticks for this equipment session. */
        public float shotAge(int tick, float partialTick) {
            return (float) Math.max(0, tick + (double) partialTick - shotTick);
        }

        public int duration() { return duration; }

        /** Elapsed time in ticks without a normalized-time round trip at server markers. */
        public float elapsedTicks(int tick, float partialTick) {
            return Mth.clamp(tick - start + partialTick, 0, duration);
        }

        public float progress(int tick, float partialTick) {
            return duration == 0 ? 0 : elapsedTicks(tick, partialTick) / duration;
        }

        /** A refusal can light the indicator without cutting off a shot or its return to rest. */
        public void flash(double now, boolean refused) {
            if (refused && flashing && !dry && now - flashStart < TRANSIENT_TICKS) return;
            flashStart = now;
            flashing = true;
            dry = refused;
            if (!refused) shotTick = now;
        }

        /** Indicator colour for the current phase and any active feedback flash. */
        public Light indicatorLight(int tick, float partialTick, boolean hasSupply) {
            if (flashWeight(tick, partialTick) > 0) return dry ? Light.RED : Light.LIT;
            return switch (phase) {
                case NEEDS_CYCLE, CYCLING -> Light.AMBER;
                case CHARGING -> progress(tick, partialTick) < 1 ? Light.TEAL : Light.LIT;
                case REPLENISHING -> Light.VIOLET;
                default -> hasSupply ? Light.READY : Light.EMPTY;
            };
        }
    }

    /** Recognizes one completed virtual cycle, not its preview, refusal, or invalidation. */
    public static boolean completedCycle(Phase before, Phase after, int kind) {
        return before == Phase.CYCLING && after == Phase.READY && kind == GreyboxDisplay.STATE;
    }

    private GreyboxMotion() {}

    private static float ease(float p) {
        return p * p * (3 - 2 * p);
    }
}
