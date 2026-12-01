/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.source;

import com.teammoeg.frostedheart.content.climate.thermal.mesh.AirBackingMeter;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.ThermalCellArena;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.WorkerPhysicalSourceBindings;
import com.teammoeg.frostedheart.content.climate.thermal.topology.RegionalContinuationBoundary;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * Source transport and binding have independent progress. This owner holds only
 * producer windows and scheduling references; all accepted J belongs to the store.
 * A Page's geometry, receipt or retirement never owns one of these queues.
 */
public final class SpatialSourceIngress implements AutoCloseable, ThermalSourceLedger.HeatConsumer {
    /** The accepted-J owner, independent of the numerical layout used to consume it. */
    public interface InputOwner {
        SpatialHeatStore inputStore();
        void prepareSourceWindow(SpatialSourceTimeline.Window window, SpatialHeatInput.Target[] origins);
        void prepareSpatialInput(int maximumRecords);
        void receiveSpatialHeat(SpatialHeatInput.Target target, long fromTick, long toTick, double joules);
        void sourceBound(long sourceId, LongSet sections);
        default boolean sourceControlReady(SpatialSourceTimeline.Descriptor source, long tick) { return true; }
    }
    public record Progress(int generation, long tick, long sequence, int ordinal) { }
    private record Offered(SpatialSourceTimeline.Window window, long sequence, int ordinal) { }
    @FunctionalInterface public interface Controls {
        void changed(SourceInputWindow window, LongSet positions);
    }
    @FunctionalInterface public interface PendingControl {
        void visit(SpatialSourceTimeline.Descriptor descriptor, long tick, long sequence);
    }
    public static long metadataBytes(int ports) {
        // Identity/queues/index entries, plus bounded scratch for 27 mixing bricks per physical port.
        return 1024L + 64L * 27 * ports;
    }
    private static final class Source {
        final long id;
        final ThermalMemoryBudget.Reservation metadata;
        final ArrayDeque<Offered> offered = new ArrayDeque<>();
        final ArrayDeque<SourceInputWindow> accepted = new ArrayDeque<>();
        Progress acceptedThrough, boundThrough;
        long bindingWait = -1;
        long frozenRevision = Long.MIN_VALUE;
        SpatialSourceTimeline.Descriptor frozenDescriptor;
        boolean frozenValue;
        boolean terminal, queued, processing;
        long boundaryVisit;
        int indexedGeneration = -1;
        SpatialSourceTimeline.Descriptor producer;
        SpatialSourceTimeline.ControlTail controlTail;
        final it.unimi.dsi.fastutil.longs.LongOpenHashSet indexedSections = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        long firstPendingTick() {
            long first = accepted.isEmpty() ? Long.MAX_VALUE : accepted.peekFirst().through();
            if (!offered.isEmpty()) first = Math.min(first, offered.peekFirst().window.fromTick);
            return controlTail == null ? first : Math.min(first, controlTail.firstTick());
        }
        Source(long id, ThermalMemoryBudget.Reservation metadata) { this.id = id; this.metadata = metadata; }
    }

    private final Object transport = new Object();
    private final Long2ObjectLinkedOpenHashMap<Source> sources = new Long2ObjectLinkedOpenHashMap<>();
    private final ArrayDeque<Source> scheduled = new ArrayDeque<>();
    private final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<ArrayList<Source>> bySection =
            new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    private final ThermalSourceLedger ledger;
    private final SpatialHeatStore store;
    private final WorkerPhysicalSourceBindings bindings;
    private final InputOwner inputOwner;
    private final ThermalCellArena arena;
    private final AirLoadTable airLoads;
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet boundSections = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(Integer.SIZE);
    private final ToLongFunction<SpatialSourceTimeline.Descriptor> bindingLimit;
    private final Predicate<SpatialSourceTimeline.Descriptor> frozen;
    private final java.util.function.LongSupplier freezeRevision;
    private final Controls controls;
    private long revision, controlRevision, dependencyRevision, boundaryVisit;

    public SpatialSourceIngress(ThermalSourceLedger ledger,
            WorkerPhysicalSourceBindings bindings, InputOwner inputOwner, ThermalCellArena arena,
            AirLoadTable airLoads, ToLongFunction<SpatialSourceTimeline.Descriptor> bindingLimit,
            Predicate<SpatialSourceTimeline.Descriptor> frozen, Controls controls) {
        this(ledger, bindings, inputOwner, arena, airLoads, bindingLimit, frozen, null, controls);
    }
    public SpatialSourceIngress(ThermalSourceLedger ledger,
            WorkerPhysicalSourceBindings bindings, InputOwner inputOwner, ThermalCellArena arena,
            AirLoadTable airLoads, ToLongFunction<SpatialSourceTimeline.Descriptor> bindingLimit,
            Predicate<SpatialSourceTimeline.Descriptor> frozen, java.util.function.LongSupplier freezeRevision, Controls controls) {
        this.ledger = ledger; this.bindings = bindings; this.inputOwner = inputOwner;
        this.store = inputOwner.inputStore(); this.arena = arena; this.airLoads = airLoads;
        this.bindingLimit = bindingLimit; this.frozen = frozen; this.controls = controls;
        this.freezeRevision = freezeRevision;
    }

    /** Snapshot membership changes with geometry or the snapshot, not every readiness visit. */
    private boolean blockedBySnapshot(Source source, SpatialSourceTimeline.Descriptor descriptor) {
        if (freezeRevision == null) return frozen.test(descriptor);
        long current = freezeRevision.getAsLong();
        if (source.frozenRevision != current || source.frozenDescriptor != descriptor) {
            source.frozenValue = frozen.test(descriptor); source.frozenDescriptor = descriptor; source.frozenRevision = current;
        }
        return source.frozenValue;
    }

    /** Main transfers a prepaid reference. No binding or numerical work runs under this lock. */
    public void enqueue(SpatialSourceTimeline.Window window, long sequence, int ordinal) {
        synchronized (transport) {
            var source = sources.get(window.descriptor.sourceId());
            if (source == null) {
                var metadata = window.takeIngressCredit();
                if (metadata == null) throw new IllegalStateException("Source ingress credit already transferred");
                source = new Source(window.descriptor.sourceId(), metadata); sources.put(source.id, source);
            }
            source.offered.addLast(new Offered(window, sequence, ordinal));
            source.producer = window.descriptor; source.controlTail = window.controlTail;
            window.announced();
            if (source.indexedGeneration != window.descriptor.generation()) {
                source.indexedGeneration = window.descriptor.generation();
                index(source, window.descriptor.section());
                for (int port = 0; port < window.descriptor.ports().length; port++) {
                    var origin = bindings.originalPort(window.descriptor, port);
                    if (origin == null) continue;
                    index(source, section(origin.position()));
                    if (origin.face() == SpatialHeatInput.MATERIAL) continue;
                    var face = com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace.fromOrdinal(origin.face() - 6);
                    index(source, section(BlockPos.asLong(BlockPos.getX(origin.position()) + face.stepX(),
                            BlockPos.getY(origin.position()) + face.stepY(), BlockPos.getZ(origin.position()) + face.stepZ())));
                }
            }
            if (!source.queued) { source.queued = true; scheduled.addLast(source); }
        }
    }
    private static long section(long position) {
        return SectionPos.asLong(BlockPos.getX(position) >> 4, BlockPos.getY(position) >> 4, BlockPos.getZ(position) >> 4);
    }
    private void index(Source source, long section) {
        if (source.indexedSections.add(section)) bySection.computeIfAbsent(section,
                ignored -> new ArrayList<>()).add(source);
    }
    private void retire(Source source) {
        sources.remove(source.id); source.metadata.close();
        for (long section : source.indexedSections) {
            var indexed = bySection.get(section); indexed.remove(source);
            if (indexed.isEmpty()) bySection.remove(section);
        }
    }

    public void dependenciesChanged() { revision++; dependencyRevision++; }
    public long revision() { return revision; }
    public long controlRevision() { return controlRevision; }
    /** Original source/receiver index, including bound outlets; no second dependency directory. */
    public void forEachIndexedSource(LongSet sections, java.util.function.LongConsumer visitor) {
        synchronized (transport) {
            long visit = ++boundaryVisit;
            for (long section : sections) {
                var indexed = bySection.get(section); if (indexed == null) continue;
                for (var source : indexed) if (source.boundaryVisit != visit) {
                    source.boundaryVisit = visit; visitor.accept(source.id);
                }
            }
        }
    }
    /** Control visibility does not depend on acceptance capacity, binding, or old-generation retirement. */
    public void forEachPendingControl(PendingControl visitor) {
        synchronized (transport) {
            for (var source : sources.values()) {
                long tail = source.controlTail == null ? Long.MAX_VALUE : source.controlTail.firstTick();
                if (tail != Long.MAX_VALUE) visitor.visit(source.producer, tail, Long.MAX_VALUE);
                for (var window : source.accepted) {
                    long tick = window.pendingControlTick();
                    if (tick != Long.MAX_VALUE) visitor.visit(window.descriptor, tick, window.sequence);
                }
                for (var offered : source.offered) {
                    var window = offered.window;
                    if (window.controlsChanged) visitor.visit(window.descriptor,
                            window.registration ? window.fromTick : window.boundaryTick, offered.sequence);
                }
            }
        }
    }
    private boolean acceptanceReady(Source source) {
        var next = source.offered.peekFirst();
        return next != null && source.accepted.size() < SourceInputWindow.MAXIMUM_OWNED_WINDOWS
                && !blockedBySnapshot(source, next.window.descriptor);
    }
    private boolean bindingReady(Source source) {
        var next = source.accepted.peekFirst();
        return next != null && source.bindingWait != dependencyRevision && !blockedBySnapshot(source, next.descriptor);
    }
    private boolean ready(Source source) {
        return acceptanceReady(source) || bindingReady(source);
    }
    public boolean hasReadyWork() {
        synchronized (transport) { for (var source : scheduled) if (ready(source)) return true; }
        return false;
    }
    public boolean hasWork() { synchronized (transport) { return !scheduled.isEmpty(); } }

    /** Rotate identities after every bounded operation, including an identity that cannot bind. */
    public void advance(long deadline) {
        int remaining = 32;
        do {
            Source source = null;
            synchronized (transport) {
                int count = scheduled.size();
                while (count-- > 0) {
                    var next = scheduled.removeFirst();
                    if (ready(next)) { source = next; source.processing = true; break; }
                    scheduled.addLast(next);
                }
            }
            if (source == null) return;
            // Bind the oldest accepted window first, so a busy source returns its own slot.
            if (bindingReady(source)) bind(source);
            else accept(source);
            synchronized (transport) {
                source.processing = false;
                if (source.offered.isEmpty() && source.accepted.isEmpty()) {
                    source.queued = false;
                    if (source.terminal) retire(source);
                } else scheduled.addLast(source);
            }
        } while (--remaining > 0 && System.nanoTime() < deadline);
    }

    private void accept(Source source) {
        Offered offered;
        synchronized (transport) { offered = source.offered.peekFirst(); }
        if (offered == null) return;
        var producer = offered.window;
        var origins = new SpatialHeatInput.Target[producer.descriptor.ports().length];
        for (int port = 0; port < origins.length; port++) origins[port] = bindings.originalPort(producer.descriptor, port);
        inputOwner.prepareSourceWindow(producer, origins);
        SourceInputWindow owned;
        synchronized (store) {
            // Producer totals and the original Store payload change owners together.
            owned = store.acceptSourceWindow(producer, offered.sequence, offered.ordinal, origins, ledger);
        }
        synchronized (transport) { source.offered.removeFirst(); source.accepted.addLast(owned); }
        source.acceptedThrough = new Progress(owned.descriptor.generation(), owned.toTick, owned.sequence, owned.ordinal);
        source.bindingWait = -1; source.terminal = false;
        revision++;
        observe(source, true);
    }

    private void bind(Source source) {
        var window = source.accepted.peekFirst();
        long previousControl = window.pendingControlTick();
        long through = Math.min(window.toTick, bindingLimit.applyAsLong(window.descriptor));
        // A membership fence publishes its mixing control before binding the later suffix.
        through = Math.min(through, window.nextControlTick());
        boolean applyControl = window.pendingControlTick() > through
                || inputOwner.sourceControlReady(window.descriptor, through);
        if (!applyControl && (window.first() && window.registration || window.awaitingControl())) {
            source.bindingWait = dependencyRevision; observe(source, false); return;
        }
        if (!window.canBind(through)) { source.bindingWait = dependencyRevision; observe(source, false); return; }
        int records = Math.multiplyExact(window.size + 1, window.portCount());
        inputOwner.prepareSpatialInput(records);
        boundSections.clear(); ledger.prepareSourcePrefix(window);
        long mixing = bindings.mixingRevision();
        synchronized (store) {
            // Saving must see either the original outlet or the resolved streams,
            // including when binding removes the last J from a source window.
            store.bindSourcePrefix(window, through, ledger, bindings, this, applyControl);
        }
        if (previousControl != window.pendingControlTick()) controlRevision++;
        synchronized (transport) { for (long section : boundSections) index(source, section); }
        synchronized (transport) { inputOwner.sourceBound(source.id, source.indexedSections); }
        source.boundThrough = new Progress(window.descriptor.generation(), through, window.sequence, window.ordinal);
        var changes = bindings.mixingChangesAfter(mixing);
        if (!changes.isEmpty()) controls.changed(window, changes);
        if (window.complete()) {
            source.accepted.removeFirst();
            source.terminal = window.unload;
            bindings.reclaimInputIdentities();
        }
        source.bindingWait = -1;
        revision++;
        observe(source, false);
    }

    /** The binding is still live here; pending input retains no table, slot allocation or source window. */
    @Override public void accept(SourceInputWindow window, long binding, int generation, long from, long to, double joules) {
        SpatialHeatInput.Target target;
        var source = window.descriptor;
        if (SourceBinding.isAirTarget(binding)) {
            var air = airLoads.get(SourceBinding.targetIndex(binding), generation);
            target = new SpatialHeatInput.Target(air.block(), (byte) air.face().ordinal(), -1, air.pageGeneration(), 0, 0,
                    source.sourceId(), source.generation());
        } else {
            int slot = SourceBinding.targetIndex(binding);
            long block = BlockPos.asLong(arena.minimum(slot, 0), arena.minimum(slot, 1), arena.minimum(slot, 2));
            target = new SpatialHeatInput.Target(block, SpatialHeatInput.MATERIAL, slot, generation,
                    arena.materialProfileId(slot), arena.materialIncarnation(slot), source.sourceId(), source.generation());
        }
        inputOwner.receiveSpatialHeat(target, from, to, joules);
        boundSections.add(section(target.position()));
    }

    private void observe(Source source, boolean accepted) {
        var observer = com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalDiagnostics.observer;
        if (observer == null) return;
        int queued; synchronized (transport) { queued = source.offered.size(); }
        double unboundJ = 0;
        for (var window : source.accepted) unboundJ += window.pendingEnergyJ();
        observer.sourceProgress(source.id, source.acceptedThrough, source.boundThrough, accepted, source.accepted.size(), queued, unboundJ,
                source.bindingWait == dependencyRevision);
    }

    /** Inactive sources may heartbeat only after all their prior J and due controls are bound. */
    public long pendingThrough(long sourceId) {
        synchronized (transport) {
            var source = sources.get(sourceId); if (source == null) return Long.MAX_VALUE;
            long tick = source.accepted.isEmpty() ? Long.MAX_VALUE : source.accepted.peekFirst().through();
            if (!source.offered.isEmpty()) tick = Math.min(tick, source.offered.peekFirst().window.fromTick);
            return tick;
        }
    }

    /** Earliest undelivered prefix that can affect an already captured fixed Section. */
    public long firstPendingTick(java.util.function.LongPredicate capturedSection) {
        synchronized (transport) {
            long first = Long.MAX_VALUE;
            for (var source : sources.values()) {
                long pending = source.firstPendingTick();
                if (pending >= first) continue;
                if (source.producer != null && blockedBySnapshot(source, source.producer)) continue;
                for (long section : source.indexedSections) if (capturedSection.test(section)) { first = pending; break; }
            }
            return first;
        }
    }
    /** Returns the original interval end limited by unfrozen source inputs touching captured recipient sections. */
    public long limitNumericalThrough(LongSet sections, java.util.function.LongPredicate capturedSection,
            long from, long through) {
        if (through <= from) return from;
        synchronized (transport) {
            long visit = ++boundaryVisit;
            var keys = sections.iterator();
            while (keys.hasNext()) {
                long section = keys.nextLong();
                var indexed = bySection.get(section);
                if (indexed == null || !capturedSection.test(section)) continue;
                for (int i = 0; i < indexed.size(); i++) {
                    var source = indexed.get(i);
                    if (source.boundaryVisit == visit) continue;
                    source.boundaryVisit = visit;
                    long pending = source.firstPendingTick();
                    if (pending >= through) continue;
                    if (source.producer != null && blockedBySnapshot(source, source.producer)) continue;
                    if (pending <= from) return from;
                    through = pending;
                }
            }
            return through;
        }
    }

    /** Earliest pending time across the given domain, without a caller-supplied interval. */
    public long firstPendingTick(LongSet sections, java.util.function.LongPredicate capturedSection) {
        return limitNumericalThrough(sections, capturedSection, Long.MIN_VALUE, Long.MAX_VALUE);
    }
    /** New identities can feed an existing region before their first binding creates its source index. */
    public long pendingFor(LongSet sections, java.util.function.LongPredicate knownSource,
            java.util.function.LongPredicate ownsTarget) {
        synchronized (transport) {
            long visit = ++boundaryVisit, through = Long.MAX_VALUE;
            for (long section : sections) {
                var indexed = bySection.get(section); if (indexed == null) continue;
                for (var source : indexed) {
                    if (source.boundaryVisit == visit || knownSource.test(source.id)) continue;
                    source.boundaryVisit = visit;
                    var owned = source.accepted.peekFirst(); var offered = source.offered.peekFirst();
                    var descriptor = owned != null ? owned.descriptor : offered == null ? null : offered.window.descriptor;
                    if (descriptor == null) continue;
                    for (int port = 0; port < descriptor.ports().length; port++) {
                        if (bindings.portTargets(descriptor, port, ownsTarget)) {
                            through = Math.min(through, pendingThrough(source.id)); break;
                        }
                    }
                }
            }
            return through;
        }
    }

    private static boolean due(SpatialSourceTimeline.Window window, long tick, long sequence) {
        if (window.fromTick < tick) return true;
        if (window.fromTick > tick || sequence < 0) return false;
        if (window.registration || window.controlsChanged && window.boundaryTick <= tick) return true;
        for (int i = 0; i < window.size; i++) {
            var span = window.span(i); if (span.fromTick() == span.toTick() && span.toTick() <= tick) return true;
        }
        return false;
    }
    public String firstBlocker(RegionalContinuationBoundary boundary, long tick, long sequence) {
        synchronized (transport) {
            var source = blockingSource(boundary, tick, sequence);
            return source == null ? null : blocker(source, tick, sequence);
        }
    }
    private Source blockingSource(RegionalContinuationBoundary boundary, long tick, long sequence) {
        long visit = ++boundaryVisit;
        for (long section : boundary.sections()) {
            var indexed = bySection.get(section); if (indexed == null) continue;
            for (var source : indexed) {
                if (source.boundaryVisit == visit) continue;
                source.boundaryVisit = visit;
                if (blocked(source, tick, sequence)) return source;
            }
        }
        return null;
    }
    private static boolean pending(SourceInputWindow window, long tick, long sequence) {
        boolean due = window.fromTick < tick || window.fromTick == tick && window.sequence <= sequence && window.hasEventThrough(tick);
        return due && (window.first() || window.through() < Math.min(tick, window.toTick));
    }
    private static boolean blocked(Source source, long tick, long sequence) {
        if (!source.accepted.isEmpty())
            for (var window : source.accepted) if (pending(window, tick, sequence)) return true;
        if (!source.offered.isEmpty())
            for (var offered : source.offered) if (due(offered.window, tick, offered.sequence <= sequence ? sequence : -1)) return true;
        return false;
    }
    private String blocker(Source source, long tick, long sequence) {
        for (var window : source.accepted) {
            if (pending(window, tick, sequence))
                return "source=" + source.id + ":generation=" + window.descriptor.generation()
                        + ":sequence=" + window.sequence + ":ordinal=" + window.ordinal
                        + ":accepted=" + source.acceptedThrough + ":bound=" + source.boundThrough
                        + ":needed=" + tick + ":limit=" + bindingLimit.applyAsLong(window.descriptor)
                        + ":frozen=" + frozen.test(window.descriptor);
        }
        for (var offered : source.offered) if (due(offered.window, tick, offered.sequence <= sequence ? sequence : -1))
            return "source=" + source.id + ":generation=" + offered.window.descriptor.generation()
                    + ":sequence=" + offered.sequence + ":ordinal=" + offered.ordinal + ":wait=acceptance:needed=" + tick;
        return null;
    }
    public boolean boundThrough(RegionalContinuationBoundary boundary, long tick, long sequence) {
        synchronized (transport) { return blockingSource(boundary, tick, sequence) == null; }
    }
    public boolean hasOfferedInChunk(long chunk) {
        synchronized (transport) {
            for (var entry : bySection.long2ObjectEntrySet()) {
                long section = entry.getLongKey();
                if (net.minecraft.world.level.ChunkPos.asLong(SectionPos.x(section), SectionPos.z(section)) != chunk) continue;
                for (var source : entry.getValue()) if (source.processing || !source.offered.isEmpty()) return true;
            }
            return false;
        }
    }
    public void recordBacking(AirBackingMeter meter) {
        recordWorkerBacking(meter);
        recordTransportBacking(meter);
    }

    /** Worker-owned section and binding metadata. */
    public void recordWorkerBacking(AirBackingMeter meter) {
        meter.container(boundSections, boundSections.size(), 8);
        airLoads.recordBacking(meter);
    }

    /** The producer may grow these two private directories during a worker inventory. */
    public void recordTransportBacking(AirBackingMeter meter) {
        synchronized (transport) { meter.container(sources, sources.size(), 32); meter.container(scheduled, scheduled.size(), 8); }
    }
    @Override public void close() {
        synchronized (transport) {
            for (var source : sources.values()) {
                for (var offered : source.offered) offered.window.close();
                source.metadata.close(); source.offered.clear(); source.accepted.clear();
            }
            sources.clear(); scheduled.clear(); bySection.clear(); boundSections.clear();
        }
    }
}
