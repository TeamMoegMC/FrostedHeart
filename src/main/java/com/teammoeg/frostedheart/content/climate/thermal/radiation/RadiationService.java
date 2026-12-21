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

package com.teammoeg.frostedheart.content.climate.thermal.radiation;

import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.Objects;

/** Bounded main-thread direct-radiation query and receiver witness cache. */
public final class RadiationService implements AutoCloseable {
    public static final int ITEM_MAXIMUM_RECEIVERS = 64;
    public static final int ITEM_MAXIMUM_CANDIDATE_VISITS = 32;
    public static final int ITEM_MAXIMUM_CANDIDATES = 4;
    public static final int ITEM_MAXIMUM_RAYS = 4;
    public static final long NO_SECTION_REVISION = Long.MIN_VALUE;
    public static final long STATIC_BLOCK_REVISION = -1L;
    private static final double TWO_PI = 2.0D * Math.PI;
    private static final double NEAR_FIELD_DISTANCE_SQUARED_OFFSET = 0.5D;
    private static final TraceStatus[] TRACE_STATUSES = TraceStatus.values();

    private final Thread ownerThread = Thread.currentThread();
    private final Parameters parameters;
    private final SourceIndex sources;
    private final NearbySourceIndex nearbySources;
    private final OcclusionTracer tracer;
    private final ThermalMemoryBudget.Reservation reservation;
    private final Long2ObjectOpenHashMap<ReceiverCache> receiverCaches =
            new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ReceiverCache> itemReceiverCaches =
            new Long2ObjectOpenHashMap<>();
    private final long[] candidateKeys;
    private final long[] candidateRevisions;
    private final double[] candidateX;
    private final double[] candidateY;
    private final double[] candidateZ;
    private final double[] candidatePower;
    private final double[] candidateDirectionalBound;
    private final double[] candidateUpperBounds;
    private final MutableTrace traceScratch;
    private final SourceVisitor sourceVisitor = this::visitSource;

    private double discoveryX;
    private double discoveryFeetY;
    private double discoveryEyeY;
    private double discoveryZ;
    private int candidateCount;
    private int candidateVisits;
    private boolean candidateLimited;
    private int discoveryMaximumCandidateVisits;
    private int discoveryMaximumCandidates;
    private boolean discoveryItem;
    private long sampleSequence;
    private boolean closed;

    private RadiationService(
            Parameters parameters,
            SourceIndex sources,
            NearbySourceIndex nearbySources,
            OcclusionTracer tracer,
            ThermalMemoryBudget.Reservation reservation
    ) {
        this.parameters = parameters;
        this.sources = sources;
        this.nearbySources = nearbySources;
        this.tracer = tracer;
        this.reservation = reservation;
        int candidates = parameters.maximumCandidatesPerReceiver();
        candidateKeys = new long[candidates];
        candidateRevisions = new long[candidates];
        candidateX = new double[candidates];
        candidateY = new double[candidates];
        candidateZ = new double[candidates];
        candidatePower = new double[candidates];
        candidateDirectionalBound = new double[candidates];
        candidateUpperBounds = new double[candidates];
        traceScratch = new MutableTrace(
                parameters.maximumWitnessSectionsPerRay());
    }

    public static RadiationService tryCreate(
            Parameters parameters,
            SourceIndex sources,
            NearbySourceIndex nearbySources,
            OcclusionTracer tracer,
            ThermalMemoryBudget dimensionBudget
    ) {
        Objects.requireNonNull(parameters, "parameters");
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(tracer, "tracer");
        Objects.requireNonNull(dimensionBudget, "dimensionBudget");
        ThermalMemoryBudget.Reservation reservation = dimensionBudget.tryReserve(
                projectedMaximumBytes(parameters));
        return reservation == null ? null : new RadiationService(
                parameters, sources, nearbySources, tracer, reservation);
    }

    public static long projectedMaximumBytes(Parameters parameters) {
        Objects.requireNonNull(parameters, "parameters");
        long revisionBytes = Math.multiplyExact(
                parameters.maximumTrackedSections(), 48L);
        long witnessesPerReceiver = Math.multiplyExact(
                parameters.maximumCandidatesPerReceiver(), 3L);
        long witnessBytes = Math.addExact(
                80L,
                Math.multiplyExact(
                        parameters.maximumWitnessSectionsPerRay(),
                        2L * Long.BYTES));
        long receiverBytes = Math.multiplyExact(
                parameters.maximumReceivers(),
                Math.addExact(
                        96L,
                        Math.multiplyExact(
                                witnessesPerReceiver, witnessBytes)));
        long itemReceiverBytes = Math.multiplyExact(
                ITEM_MAXIMUM_RECEIVERS,
                Math.addExact(
                        96L,
                        Math.multiplyExact(
                                ITEM_MAXIMUM_CANDIDATES, witnessBytes)));
        long scratchBytes = Math.addExact(
                Math.multiplyExact(
                        parameters.maximumCandidatesPerReceiver(), 64L),
                Math.multiplyExact(
                        parameters.maximumWitnessSectionsPerRay(), 16L));
        return Math.addExact(
                revisionBytes,
                Math.addExact(
                        Math.addExact(receiverBytes, itemReceiverBytes),
                        scratchBytes));
    }

    public void samplePlayer(
            long receiverKey,
            int receiverGeneration,
            double receiverX,
            double receiverFeetY,
            double receiverEyeY,
            double receiverZ,
            MutableSample out
    ) {
        requireOwnerThread();
        requireOpen();
        Objects.requireNonNull(out, "out").clear();
        if (receiverGeneration < 0) {
            throw new IllegalArgumentException(
                    "receiver generation must be non-negative");
        }
        requireFinite("receiverX", receiverX);
        requireFinite("receiverFeetY", receiverFeetY);
        requireFinite("receiverEyeY", receiverEyeY);
        requireFinite("receiverZ", receiverZ);
        discover(
                receiverX, receiverFeetY, receiverEyeY, receiverZ,
                parameters.maximumCandidateVisits(),
                parameters.maximumCandidatesPerReceiver(), false);
        ReceiverCache cache = null;
        double totalFlux = 0.0D;
        int rays = 0;
        rayLoop:
        for (int candidate = 0;
             candidate < candidateCount;
             candidate++) {
            boolean staticBlock = candidateRevisions[candidate]
                    == STATIC_BLOCK_REVISION;
            int rayCount = staticBlock ? 1 : 3;
            for (int ray = 0; ray < rayCount; ray++) {
                if (rays++ >= parameters.maximumRaysPerReceiver()) {
                    break rayLoop;
                }
                double targetY = staticBlock
                        ? receiverEyeY
                        : receiverFeetY + parameters.receiverOffset(ray);
                TraceStatus status;
                if (staticBlock) {
                    traceScratch.clear();
                    tracer.trace(
                            candidateX[candidate],
                            candidateY[candidate],
                            candidateZ[candidate],
                            receiverX,
                            targetY,
                            receiverZ,
                            parameters.maximumDdaStepsPerRay(),
                            false,
                            traceScratch);
                    status = traceScratch.status();
                } else {
                    if (cache == null) {
                        cache = receiverCache(
                                receiverCaches,
                                receiverKey, receiverGeneration,
                                parameters.maximumReceivers(),
                                parameters.maximumCandidatesPerReceiver() * 3);
                    }
                    int quarterX = floorQuarter(receiverX);
                    int quarterY = floorQuarter(targetY);
                    int quarterZ = floorQuarter(receiverZ);
                    int witness = cache.find(
                            candidateKeys[candidate],
                            candidateRevisions[candidate],
                            ray, quarterX, quarterY, quarterZ);
                    if (witness >= 0
                            && cache.revisionsMatch(witness, tracer)) {
                        status = cache.status(witness);
                        cache.touch(witness, sampleSequence);
                    } else {
                        traceScratch.clear();
                        tracer.trace(
                                candidateX[candidate],
                                candidateY[candidate],
                                candidateZ[candidate],
                                receiverX,
                                targetY,
                                receiverZ,
                                parameters.maximumDdaStepsPerRay(),
                                true,
                                traceScratch);
                        status = traceScratch.status();
                        if (status == TraceStatus.VISIBLE || status == TraceStatus.BLOCKED) {
                            cache.store(
                                    witness,
                                    candidateKeys[candidate],
                                    candidateRevisions[candidate],
                                    ray, quarterX, quarterY, quarterZ,
                                    traceScratch, sampleSequence);
                        }
                    }
                }
                if (status == TraceStatus.VISIBLE) {
                    double dx = receiverX - candidateX[candidate];
                    double dy = targetY - candidateY[candidate];
                    double dz = receiverZ - candidateZ[candidate];
                    double distanceSquared = Math.max(
                            dx * dx + dy * dy + dz * dz,
                            parameters.minimumDistanceBlocksSquared());
                    totalFlux = finiteSum(
                            totalFlux,
                            flux(
                                    candidatePower[candidate],
                                    candidateDirectionalBound[candidate],
                                    distanceSquared)
                                    / (staticBlock ? 1.0D : 3.0D));
                }
            }
        }
        out.finish(totalFlux);
        sampleSequence = Math.incrementExact(sampleSequence);
    }

    /** Samples one item point without consuming player receiver cache capacity. */
    public void sampleItem(
            long receiverKey,
            int receiverGeneration,
            double receiverX,
            double receiverY,
            double receiverZ,
            MutableSample out
    ) {
        requireOwnerThread();
        requireOpen();
        Objects.requireNonNull(out, "out").clear();
        if (receiverGeneration < 0) {
            throw new IllegalArgumentException(
                    "receiver generation must be non-negative");
        }
        requireFinite("receiverX", receiverX);
        requireFinite("receiverY", receiverY);
        requireFinite("receiverZ", receiverZ);
        discover(
                receiverX, receiverY, receiverY, receiverZ,
                ITEM_MAXIMUM_CANDIDATE_VISITS,
                ITEM_MAXIMUM_CANDIDATES, true);
        ReceiverCache cache = null;
        double totalFlux = 0.0D;
        int rays = 0;
        for (int candidate = 0; candidate < candidateCount; candidate++) {
            if (rays++ >= ITEM_MAXIMUM_RAYS) break;
            boolean staticBlock = candidateRevisions[candidate]
                    == STATIC_BLOCK_REVISION;
            TraceStatus status;
            if (staticBlock) {
                traceScratch.clear();
                tracer.trace(
                        candidateX[candidate], candidateY[candidate],
                        candidateZ[candidate], receiverX, receiverY, receiverZ,
                        parameters.maximumDdaStepsPerRay(), false, traceScratch);
                status = traceScratch.status();
            } else {
                if (cache == null) {
                    cache = receiverCache(
                            itemReceiverCaches,
                            receiverKey, receiverGeneration,
                            ITEM_MAXIMUM_RECEIVERS,
                            ITEM_MAXIMUM_CANDIDATES);
                }
                int quarterX = floorQuarter(receiverX);
                int quarterY = floorQuarter(receiverY);
                int quarterZ = floorQuarter(receiverZ);
                int witness = cache.find(
                        candidateKeys[candidate], candidateRevisions[candidate],
                        0, quarterX, quarterY, quarterZ);
                if (witness >= 0 && cache.revisionsMatch(witness, tracer)) {
                    status = cache.status(witness);
                    cache.touch(witness, sampleSequence);
                } else {
                    traceScratch.clear();
                    tracer.trace(
                            candidateX[candidate], candidateY[candidate],
                            candidateZ[candidate], receiverX, receiverY, receiverZ,
                            parameters.maximumDdaStepsPerRay(), true, traceScratch);
                    status = traceScratch.status();
                    if (status == TraceStatus.VISIBLE || status == TraceStatus.BLOCKED) {
                        cache.store(
                                witness,
                                candidateKeys[candidate], candidateRevisions[candidate],
                                0, quarterX, quarterY, quarterZ,
                                traceScratch, sampleSequence);
                    }
                }
            }
            if (status == TraceStatus.VISIBLE) {
                double dx = receiverX - candidateX[candidate];
                double dy = receiverY - candidateY[candidate];
                double dz = receiverZ - candidateZ[candidate];
                double distanceSquared = Math.max(
                        dx * dx + dy * dy + dz * dz,
                        parameters.minimumDistanceBlocksSquared());
                totalFlux = finiteSum(
                        totalFlux,
                        flux(
                                candidatePower[candidate],
                                candidateDirectionalBound[candidate],
                                distanceSquared));
            }
        }
        out.finish(totalFlux);
        sampleSequence = Math.incrementExact(sampleSequence);
    }

    private void discover(
            double x,
            double feetY,
            double eyeY,
            double z,
            int maximumCandidateVisits,
            int maximumCandidates,
            boolean item
    ) {
        discoveryX = x;
        discoveryFeetY = feetY;
        discoveryEyeY = eyeY;
        discoveryZ = z;
        candidateCount = 0;
        candidateVisits = 0;
        candidateLimited = false;
        discoveryMaximumCandidateVisits = maximumCandidateVisits;
        discoveryMaximumCandidates = maximumCandidates;
        discoveryItem = item;
        double range = parameters.maximumRangeBlocks();
        int minX = floorSection(x - range);
        int maxX = floorSection(x + range);
        int minY = floorSection(
                feetY + parameters.feetOffsetBlocks() - range);
        int maxY = floorSection(
                feetY + parameters.headOffsetBlocks() + range);
        int minZ = floorSection(z - range);
        int maxZ = floorSection(z + range);
        discovery:
        for (int sectionY = minY; sectionY <= maxY; sectionY++) {
            for (int sectionZ = minZ; sectionZ <= maxZ; sectionZ++) {
                for (int sectionX = minX;
                     sectionX <= maxX;
                     sectionX++) {
                    sources.visitSection(
                            sectionX, sectionY, sectionZ, sourceVisitor);
                    if (candidateLimited
                            && candidateVisits
                                    >= discoveryMaximumCandidateVisits) {
                        break discovery;
                    }
                }
            }
        }
        if (nearbySources != null) {
            nearbySources.visitNearby(
                    x,
                    eyeY,
                    z,
                    Math.max(0,
                            discoveryMaximumCandidateVisits
                                    - candidateVisits),
                    sourceVisitor);
        }
    }

    private boolean visitSource(
            long sourceKey,
            long sourceRevision,
            double sourceX,
            double sourceY,
            double sourceZ,
            double radiativePowerW,
            double directionalUpperBound
    ) {
        if (candidateVisits++ >= discoveryMaximumCandidateVisits) {
            candidateLimited = true;
            return false;
        }
        double minimumDistance = minimumRayDistanceSquared(
                sourceRevision, sourceX, sourceY, sourceZ,
                discoveryX, discoveryFeetY, discoveryEyeY, discoveryZ);
        if (minimumDistance > parameters.maximumRangeBlocksSquared()) {
            return true;
        }
        double upperBound = flux(
                radiativePowerW,
                directionalUpperBound,
                Math.max(
                        minimumDistance,
                        parameters.minimumDistanceBlocksSquared()));
        if (upperBound < parameters.minimumRadiantFluxWPerM2()) {
            return true;
        }
        int insertion = insertionIndex(
                sourceKey, upperBound, candidateCount);
        if (candidateCount < discoveryMaximumCandidates) {
            shiftCandidates(insertion, candidateCount);
            writeCandidate(
                    insertion,
                    sourceKey,
                    sourceRevision,
                    sourceX, sourceY, sourceZ,
                    radiativePowerW,
                    directionalUpperBound,
                    upperBound);
            candidateCount++;
        } else {
            candidateLimited = true;
            if (insertion < candidateCount) {
                shiftCandidates(insertion, candidateCount - 1);
                writeCandidate(
                        insertion,
                        sourceKey,
                        sourceRevision,
                        sourceX, sourceY, sourceZ,
                        radiativePowerW,
                        directionalUpperBound,
                        upperBound);
            }
        }
        return true;
    }

    private void writeCandidate(
            int index,
            long key,
            long revision,
            double x,
            double y,
            double z,
            double power,
            double directionalBound,
            double upperBound
    ) {
        candidateKeys[index] = key;
        candidateRevisions[index] = revision;
        candidateX[index] = x;
        candidateY[index] = y;
        candidateZ[index] = z;
        candidatePower[index] = power;
        candidateDirectionalBound[index] = directionalBound;
        candidateUpperBounds[index] = upperBound;
    }

    private int insertionIndex(long key, double upperBound, int count) {
        int index = 0;
        while (index < count) {
            int fluxOrder = Double.compare(
                    upperBound, candidateUpperBounds[index]);
            if (fluxOrder > 0 || fluxOrder == 0
                    && Long.compareUnsigned(key, candidateKeys[index]) < 0) {
                break;
            }
            index++;
        }
        return index;
    }

    private void shiftCandidates(int insertion, int lastDestination) {
        for (int index = lastDestination; index > insertion; index--) {
            candidateKeys[index] = candidateKeys[index - 1];
            candidateRevisions[index] = candidateRevisions[index - 1];
            candidateX[index] = candidateX[index - 1];
            candidateY[index] = candidateY[index - 1];
            candidateZ[index] = candidateZ[index - 1];
            candidatePower[index] = candidatePower[index - 1];
            candidateDirectionalBound[index] =
                    candidateDirectionalBound[index - 1];
            candidateUpperBounds[index] = candidateUpperBounds[index - 1];
        }
    }

    private ReceiverCache receiverCache(
            Long2ObjectOpenHashMap<ReceiverCache> caches,
            long receiverKey,
            int receiverGeneration,
            int maximumReceivers,
            int maximumWitnesses
    ) {
        ReceiverCache cache = caches.get(receiverKey);
        if (cache != null) {
            if (cache.receiverGeneration != receiverGeneration) {
                cache.clear(receiverGeneration);
            }
            cache.lastSampleSequence = sampleSequence;
            return cache;
        }
        if (caches.size() >= maximumReceivers) {
            long oldestKey = 0L;
            long oldestSequence = Long.MAX_VALUE;
            for (Long2ObjectMap.Entry<ReceiverCache> entry
                    : caches.long2ObjectEntrySet()) {
                if (entry.getValue().lastSampleSequence < oldestSequence) {
                    oldestKey = entry.getLongKey();
                    oldestSequence = entry.getValue().lastSampleSequence;
                }
            }
            caches.remove(oldestKey);
        }
        cache = new ReceiverCache(
                receiverGeneration,
                maximumWitnesses,
                parameters.maximumWitnessSectionsPerRay());
        cache.lastSampleSequence = sampleSequence;
        caches.put(receiverKey, cache);
        return cache;
    }

    private double minimumRayDistanceSquared(
            long sourceRevision,
            double sourceX,
            double sourceY,
            double sourceZ,
            double receiverX,
            double receiverFeetY,
            double receiverEyeY,
            double receiverZ
    ) {
        double dx = receiverX - sourceX;
        double dz = receiverZ - sourceZ;
        double horizontal = dx * dx + dz * dz;
        if (discoveryItem || sourceRevision == STATIC_BLOCK_REVISION) {
            double dy = receiverEyeY - sourceY;
            return horizontal + dy * dy;
        }
        double minimum = Double.POSITIVE_INFINITY;
        for (int ray = 0; ray < 3; ray++) {
            double dy = receiverFeetY
                    + parameters.receiverOffset(ray) - sourceY;
            minimum = Math.min(minimum, horizontal + dy * dy);
        }
        return minimum;
    }

    public static double nearFieldHemisphereFlux(
            double power,
            double directionalBound,
            double distanceSquared
    ) {
        double result = directionalBound * power
                / (TWO_PI * (distanceSquared + NEAR_FIELD_DISTANCE_SQUARED_OFFSET));
        if (!Double.isFinite(result) || result < 0.0D) {
            throw new ArithmeticException(
                    "radiant flux exceeded the finite domain");
        }
        return result;
    }

    private static double flux(
            double power,
            double directionalBound,
            double distanceSquared
    ) {
        return nearFieldHemisphereFlux(power, directionalBound, distanceSquared);
    }

    public void removeReceiver(long receiverKey) {
        requireOwnerThread();
        requireOpen();
        receiverCaches.remove(receiverKey);
    }

    @Override
    public void close() {
        requireOwnerThread();
        if (closed) {
            return;
        }
        closed = true;
        receiverCaches.clear();
        itemReceiverCaches.clear();
        reservation.close();
    }

    private void requireOwnerThread() {
        if (Thread.currentThread() != ownerThread) {
            throw new IllegalStateException(
                    "radiation service is main-thread owned");
        }
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("radiation service is closed");
        }
    }

    private static int floorSection(double blockCoordinate) {
        double section = Math.floor(blockCoordinate / 16.0D);
        if (section < Integer.MIN_VALUE || section > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "radiation coordinate is out of section range");
        }
        return (int) section;
    }

    private static int floorQuarter(double blockCoordinate) {
        double quarter = Math.floor(blockCoordinate * 4.0D);
        if (quarter < Integer.MIN_VALUE || quarter > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "receiver coordinate is out of quarter range");
        }
        return (int) quarter;
    }

    public static long packSection(int x, int y, int z) {
        if (x < -2_097_152 || x > 2_097_151
                || z < -2_097_152 || z > 2_097_151
                || y < -524_288 || y > 524_287) {
            throw new IllegalArgumentException(
                    "radiation section coordinate is out of range");
        }
        return ((long) x & 0x3f_ffffL) << 42
                | ((long) z & 0x3f_ffffL) << 20
                | ((long) y & 0x0f_ffffL);
    }

    public static int sectionX(long packed) {
        return signExtend(packed >>> 42, 22);
    }

    public static int sectionY(long packed) {
        return signExtend(packed, 20);
    }

    public static int sectionZ(long packed) {
        return signExtend(packed >>> 20, 22);
    }

    private static int signExtend(long value, int bits) {
        int shift = Long.SIZE - bits;
        return (int) (value << shift >> shift);
    }

    private static double finiteSum(double first, double second) {
        double result = first + second;
        if (!Double.isFinite(result)) {
            throw new ArithmeticException(
                    "radiant flux sum exceeded the finite domain");
        }
        return result;
    }

    private static void requireFinite(String name, double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite");
        }
    }

    private static void requireNonNegativeFinite(String name, double value) {
        requireFinite(name, value);
        if (value < 0.0D) {
            throw new IllegalArgumentException(name + " must be non-negative");
        }
    }

    private static void requirePositiveFinite(String name, double value) {
        requireFinite(name, value);
        if (value <= 0.0D) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }

    public record Parameters(
            int maximumTrackedSections,
            int maximumReceivers,
            int maximumCandidateVisits,
            int maximumCandidatesPerReceiver,
            int maximumRaysPerReceiver,
            int maximumWitnessSectionsPerRay,
            int maximumDdaStepsPerRay,
            double maximumRangeBlocks,
            double minimumRadiantFluxWPerM2,
            double minimumDistanceBlocks,
            double feetOffsetBlocks,
            double torsoOffsetBlocks,
            double headOffsetBlocks
    ) {
        public Parameters {
            if (maximumTrackedSections <= 0 || maximumReceivers <= 0
                    || maximumCandidateVisits <= 0
                    || maximumCandidatesPerReceiver <= 0
                    || maximumRaysPerReceiver <= 0
                    || maximumWitnessSectionsPerRay <= 0
                    || maximumDdaStepsPerRay <= 0) {
                throw new IllegalArgumentException(
                        "radiation caps must be positive");
            }
            requirePositiveFinite(
                    "maximumRangeBlocks", maximumRangeBlocks);
            requireNonNegativeFinite(
                    "minimumRadiantFluxWPerM2",
                    minimumRadiantFluxWPerM2);
            requirePositiveFinite(
                    "minimumDistanceBlocks", minimumDistanceBlocks);
            requireNonNegativeFinite("feetOffsetBlocks", feetOffsetBlocks);
            requireNonNegativeFinite("torsoOffsetBlocks", torsoOffsetBlocks);
            requireNonNegativeFinite("headOffsetBlocks", headOffsetBlocks);
            if (!(feetOffsetBlocks < torsoOffsetBlocks
                    && torsoOffsetBlocks < headOffsetBlocks)) {
                throw new IllegalArgumentException(
                        "receiver offsets must be ordered");
            }
        }

        double maximumRangeBlocksSquared() {
            return maximumRangeBlocks * maximumRangeBlocks;
        }

        double minimumDistanceBlocksSquared() {
            return minimumDistanceBlocks * minimumDistanceBlocks;
        }

        double receiverOffset(int ray) {
            return switch (ray) {
                case 0 -> feetOffsetBlocks;
                case 1 -> torsoOffsetBlocks;
                case 2 -> headOffsetBlocks;
                default -> throw new IllegalArgumentException(
                        "ray index is out of range");
            };
        }
    }

    public interface SourceIndex {
        void visitSection(
                int sectionX,
                int sectionY,
                int sectionZ,
                SourceVisitor visitor);
    }

    public interface NearbySourceIndex {
        void visitNearby(
                double receiverX,
                double receiverY,
                double receiverZ,
                int maximumVisits,
                SourceVisitor visitor);
    }

    public interface SourceVisitor {
        boolean visit(
                long sourceKey,
                long sourceRevision,
                double sourceX,
                double sourceY,
                double sourceZ,
                double radiativePowerW,
                double directionalUpperBound);
    }

    public enum TraceStatus {
        VISIBLE,
        BLOCKED,
        UNRESOLVED,
        BUDGET_LIMITED
    }

    public interface OcclusionTracer {
        void trace(
                double sourceX,
                double sourceY,
                double sourceZ,
                double targetX,
                double targetY,
                double targetZ,
                int maximumSteps,
                boolean collectWitnesses,
                MutableTrace result);

        long currentSectionRevision(long packedSectionKey);
    }

    public static final class MutableTrace {
        private final long[] sectionKeys;
        private final long[] sectionRevisions;
        private TraceStatus status = TraceStatus.BUDGET_LIMITED;
        private int sectionCount;

        public MutableTrace(int maximumSections) {
            if (maximumSections <= 0) {
                throw new IllegalArgumentException(
                        "maximumSections must be positive");
            }
            sectionKeys = new long[maximumSections];
            sectionRevisions = new long[maximumSections];
        }

        public void clear() {
            status = TraceStatus.BUDGET_LIMITED;
            sectionCount = 0;
        }

        public boolean addSection(long key, long revision) {
            if (sectionCount > 0
                    && sectionKeys[sectionCount - 1] == key) {
                return true;
            }
            if (revision == NO_SECTION_REVISION
                    || sectionCount >= sectionKeys.length) {
                status = TraceStatus.BUDGET_LIMITED;
                return false;
            }
            sectionKeys[sectionCount] = key;
            sectionRevisions[sectionCount++] = revision;
            return true;
        }

        public void finish(TraceStatus status) {
            this.status = Objects.requireNonNull(status, "status");
        }

        public TraceStatus status() { return status; }
        public int sectionCount() { return sectionCount; }
        public long sectionKey(int index) { return sectionKeys[index]; }
        public long sectionRevision(int index) {
            return sectionRevisions[index];
        }
    }

    public static final class MutableSample {
        private double radiantFluxWPerM2;

        public double radiantFluxWPerM2() { return radiantFluxWPerM2; }

        private void clear() {
            radiantFluxWPerM2 = 0.0D;
        }

        private void finish(double flux) {
            radiantFluxWPerM2 = flux;
        }
    }

    private static final class ReceiverCache {
        private int receiverGeneration;
        private long lastSampleSequence;
        private final byte[] live;
        private final long[] sourceKeys;
        private final long[] sourceRevisions;
        private final byte[] rayIndices;
        private final int[] quarterX;
        private final int[] quarterY;
        private final int[] quarterZ;
        private final byte[] statuses;
        private final int[] sectionCounts;
        private final long[] lastUsed;
        private final long[] sectionKeys;
        private final long[] sectionRevisions;
        private final int maximumSections;

        private ReceiverCache(
                int receiverGeneration,
                int maximumWitnesses,
                int maximumSections
        ) {
            this.receiverGeneration = receiverGeneration;
            this.maximumSections = maximumSections;
            live = new byte[maximumWitnesses];
            sourceKeys = new long[maximumWitnesses];
            sourceRevisions = new long[maximumWitnesses];
            rayIndices = new byte[maximumWitnesses];
            quarterX = new int[maximumWitnesses];
            quarterY = new int[maximumWitnesses];
            quarterZ = new int[maximumWitnesses];
            statuses = new byte[maximumWitnesses];
            sectionCounts = new int[maximumWitnesses];
            lastUsed = new long[maximumWitnesses];
            sectionKeys = new long[maximumWitnesses * maximumSections];
            sectionRevisions =
                    new long[maximumWitnesses * maximumSections];
        }

        private void clear(int generation) {
            receiverGeneration = generation;
            for (int index = 0; index < live.length; index++) {
                live[index] = 0;
                sectionCounts[index] = 0;
            }
        }

        private int find(
                long sourceKey,
                long sourceRevision,
                int ray,
                int x,
                int y,
                int z
        ) {
            for (int index = 0; index < live.length; index++) {
                if (live[index] != 0
                        && sourceKeys[index] == sourceKey
                        && sourceRevisions[index] == sourceRevision
                        && Byte.toUnsignedInt(rayIndices[index]) == ray
                        && quarterX[index] == x
                        && quarterY[index] == y
                        && quarterZ[index] == z) {
                    return index;
                }
            }
            return -1;
        }

        private boolean revisionsMatch(
                int witness,
                OcclusionTracer tracer
        ) {
            int offset = witness * maximumSections;
            for (int index = 0; index < sectionCounts[witness]; index++) {
                if (tracer.currentSectionRevision(
                        sectionKeys[offset + index])
                        != sectionRevisions[offset + index]) {
                    return false;
                }
            }
            return true;
        }

        private TraceStatus status(int witness) {
            return TRACE_STATUSES[
                    Byte.toUnsignedInt(statuses[witness])];
        }

        private void touch(int witness, long sequence) {
            lastUsed[witness] = sequence;
        }

        private void store(
                int preferred,
                long sourceKey,
                long sourceRevision,
                int ray,
                int x,
                int y,
                int z,
                MutableTrace trace,
                long sequence
        ) {
            int witness = preferred >= 0
                    ? preferred : replacementSlot();
            live[witness] = 1;
            sourceKeys[witness] = sourceKey;
            sourceRevisions[witness] = sourceRevision;
            rayIndices[witness] = (byte) ray;
            quarterX[witness] = x;
            quarterY[witness] = y;
            quarterZ[witness] = z;
            statuses[witness] = (byte) trace.status().ordinal();
            sectionCounts[witness] = trace.sectionCount();
            lastUsed[witness] = sequence;
            int offset = witness * maximumSections;
            for (int index = 0; index < trace.sectionCount(); index++) {
                sectionKeys[offset + index] = trace.sectionKey(index);
                sectionRevisions[offset + index] =
                        trace.sectionRevision(index);
            }
        }

        private int replacementSlot() {
            int oldest = 0;
            long sequence = Long.MAX_VALUE;
            for (int index = 0; index < live.length; index++) {
                if (live[index] == 0) {
                    return index;
                }
                if (lastUsed[index] < sequence) {
                    oldest = index;
                    sequence = lastUsed[index];
                }
            }
            return oldest;
        }
    }
}
