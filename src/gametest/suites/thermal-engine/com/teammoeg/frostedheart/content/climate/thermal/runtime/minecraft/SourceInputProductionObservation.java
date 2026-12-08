/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.content.climate.thermal.source.AirMixingRegion;
import com.teammoeg.frostedheart.content.climate.thermal.source.SpatialSourceTimeline;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.WorkerPhysicalSourceBindings;
import net.minecraft.core.BlockPos;
import it.unimi.dsi.fastutil.longs.LongSet;

/** Passive observer of actual source events and mixing acknowledgements; never changes thermal state. */
public final class SourceInputProductionObservation {
    private static BlockPos fire;
    private static WorkerPhysicalSourceBindings owner;
    private static boolean emitting;
    private static int emissionChanges, commits, futurePending, unrelatedPending;
    private static String failure;

    public static synchronized void begin(BlockPos position) {
        fire = position.immutable(); owner = null;
        emissionChanges = commits = futurePending = unrelatedPending = 0;
        failure = null; emitting = false;
    }

    public static synchronized void afterEvent(WorkerPhysicalSourceBindings bindings, SpatialSourceTimeline.Descriptor descriptor, boolean registration) {
        if (fire == null) return;
        if (owner == null && registration
                && descriptor.x() == fire.getX() && descriptor.y() == fire.getY()
                && descriptor.z() == fire.getZ()) owner = bindings;
        if (owner != bindings) return;
        var mixing = new AirMixingRegion();
        mixing.reset(fire.getX() & ~3, fire.getY() & ~3, fire.getZ() & ~3);
        bindings.collectMixingSources(mixing);
        boolean active = mask(mixing) != 0;
        if (active != emitting) {
            emitting = active;
            emissionChanges++;
        }
    }

    public static synchronized void committed(WorkerPhysicalSourceBindings bindings,
            long cutoff, it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap pending) {
        committed(bindings, cutoff, null, pending);
    }

    public static synchronized void committed(WorkerPhysicalSourceBindings bindings,
            long cutoff, LongSet positions, it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap pending) {
        if (owner != bindings) return;
        for (var entry : pending.long2LongEntrySet()) {
            long revision = entry.getLongValue();
            if (revision <= cutoff && (positions == null || positions.contains(entry.getLongKey())))
                failure = "A completed mixing revision was not acknowledged";
            else if (revision <= cutoff) unrelatedPending++;
            else futurePending++;
        }
        commits++;
    }

    private static long mask(AirMixingRegion mixing) {
        long result = 0;
        int x = fire.getX() & ~3, y = fire.getY() & ~3, z = fire.getZ() & ~3;
        for (int block = 0; block < 64; block++) if (mixing.volumeScale(
                x + (block & 3) + .5, y + (block >>> 4) + .5, z + (block >>> 2 & 3) + .5) > 1)
            result |= 1L << block;
        return result;
    }

    public static synchronized boolean emitting() { return emitting; }
    public static synchronized int emissionChanges() { return emissionChanges; }
    public static synchronized int commits() { return commits; }
    public static synchronized String failure() { return failure; }
    public static synchronized String summary() {
        return "emissionChanges=" + emissionChanges + ",commits=" + commits + ",futurePendingObserved=" + futurePending
                + ",unrelatedPendingObserved=" + unrelatedPending + ",failure=" + failure;
    }
    public static synchronized void end() { fire = null; owner = null; }
}
