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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.mesh;

import com.teammoeg.frostedheart.content.climate.thermal.profile.ThermalSignatureTable;

import java.util.Arrays;

/**
 * Immutable worker-to-main geometry and phase publication for one Page.
 * The worker Page slot is an opaque QueryPublication index and is never wired.
 */
public final class PagePublication {
    private static final int NO_COVERAGE = -1;
    public static final int NO_AIR_POINT = -1;
    public static final PagePublication EMPTY = new PagePublication(
            -1, -1L, -1L, emptyBricks());

    private final int workerPageSlot;
    private final long geometryRevision;
    private final long topologyGeneration;
    private final Brick[] bricks;

    private PagePublication(
            int workerPageSlot,
            long geometryRevision,
            long topologyGeneration,
            Brick[] bricks
    ) {
        validateIdentities(workerPageSlot, geometryRevision, topologyGeneration);
        if (bricks == null || bricks.length != ThermalPageHandle.BASE_BRICK_COUNT) {
            throw new IllegalArgumentException("Page publication requires 64 Bricks");
        }
        this.workerPageSlot = workerPageSlot;
        this.geometryRevision = geometryRevision;
        this.topologyGeneration = topologyGeneration;
        this.bricks = bricks;
        for (Brick brick : this.bricks) {
            if (brick == null) {
                throw new IllegalArgumentException("Page publication contains a null Brick");
            }
        }
    }

    private PagePublication(
            long geometryRevision,
            long topologyGeneration,
            PagePublication previous
    ) {
        validateIdentities(
                previous.workerPageSlot, geometryRevision, topologyGeneration);
        this.workerPageSlot = previous.workerPageSlot;
        this.geometryRevision = geometryRevision;
        this.topologyGeneration = topologyGeneration;
        bricks = previous.bricks;
    }

    public static PagePublication owned(
            int workerPageSlot,
            long geometryRevision,
            long topologyGeneration,
            Brick[] bricks
    ) {
        return new PagePublication(
                workerPageSlot, geometryRevision, topologyGeneration, bricks);
    }

    public PagePublication withIdentities(
            long geometryRevision,
            long topologyGeneration
    ) {
        if (this.geometryRevision == geometryRevision
                && this.topologyGeneration == topologyGeneration) {
            return this;
        }
        return new PagePublication(
                geometryRevision, topologyGeneration, this);
    }

    public long geometryRevision() {
        return geometryRevision;
    }

    public int workerPageSlot() {
        return workerPageSlot;
    }

    public long topologyGeneration() {
        return topologyGeneration;
    }

    public Brick[] copyBricks() {
        return bricks.clone();
    }

    public void recordBacking(AirBackingMeter meter) {
        if (!meter.objectOnce(this, 48)) return;
        meter.array(bricks);
        for (var brick : bricks) recordBrickBacking(meter, brick);
    }

    /** Charge retained versions together. Equal ends delimit the part of the previous page that needs a visit. */
    public void recordBackingWithPrevious(AirBackingMeter meter, PagePublication previous) {
        recordBacking(meter);
        if (previous == null || previous == this) return;
        Brick[] prior = previous.bricks;
        if (prior == bricks) {
            meter.objectOnce(previous, 48);
            return;
        }
        int first = 0, end = bricks.length;
        if (prior[0] != bricks[0] && prior[end - 1] != bricks[end - 1]) {
            previous.recordBacking(meter);
            return;
        }
        if (!meter.objectOnce(previous, 48)) return;
        meter.array(prior);
        while (first < end && prior[first] == bricks[first]) first++;
        while (end > first && prior[end - 1] == bricks[end - 1]) end--;
        for (int index = first; index < end; index++) recordBrickBacking(meter, prior[index]);
    }

    private static void recordBrickBacking(AirBackingMeter meter, Brick brick) {
        if (meter.objectOnce(brick, 64) && brick.blockLayout() != null) brick.blockLayout().recordBacking(meter);
    }

    public Brick brick(int index) {
        if (index < 0 || index >= bricks.length) {
            throw new IllegalArgumentException("Brick index must be within [0, 63]");
        }
        return bricks[index];
    }

    public Brick brickAt(int localX, int localY, int localZ) {
        if (localX < 0 || localX >= 16
                || localY < 0 || localY >= 16
                || localZ < 0 || localZ >= 16) {
            throw new IllegalArgumentException(
                    "local coordinates must be within [0, 15]");
        }
        return bricks[(localX >>> 2)
                | (localZ >>> 2) << 2
                | (localY >>> 2) << 4];
    }

    public int resolveAirPoint(int localX, int localY, int localZ) {
        Brick brick=brickAt(localX,localY,localZ);
        if (!brick.resolved || brick.firstSlot<0 || brick.airNodeCount==0) return NO_AIR_POINT;
        if (brick.blockLayout==null) return brick.firstSlot;
        int node=brick.blockLayout.airNodeAt((localX&3)|(localZ&3)<<2|(localY&3)<<4);
        return node<0 ? NO_AIR_POINT : brick.firstSlot+node;
    }

    private static Brick[] emptyBricks() {
        Brick[] result = new Brick[ThermalPageHandle.BASE_BRICK_COUNT];
        Arrays.fill(result, Brick.EMPTY);
        return result;
    }

    private static void validateIdentities(
            int workerPageSlot,
            long geometryRevision,
            long topologyGeneration
    ) {
        if (workerPageSlot < -1
                || geometryRevision < -1L
                || topologyGeneration < -1L) {
            throw new IllegalArgumentException(
                    "Page publication identities are invalid");
        }
    }

    /** One immutable Brick's query-facing coverage and geometry. */
    public record Brick(
            int firstSlot,
            int arenaGeneration,
            Object signaturePayload,
            BlockBrickLayout blockLayout,
            int airNodeCount,
            boolean resolved
    ) {
        public int signatureAtBlock(int block) {
            return signaturePayload == null ? ThermalSignatureTable.UNRESOLVED
                    : PageSignatures.valueAt(signaturePayload, block);
        }
        public static final Brick EMPTY = new Brick(
                NO_COVERAGE,
                0,
                null,
                null,
                0,
                false);

        public Brick {
            if (firstSlot < NO_COVERAGE || arenaGeneration < 0) {
                throw new IllegalArgumentException("Brick coverage identity is invalid");
            }
            if (signaturePayload != null
                    && !(signaturePayload instanceof Integer)
                    && !(signaturePayload instanceof char[])
                    && !(signaturePayload instanceof int[])) {
                throw new IllegalArgumentException("Brick signature payload is invalid");
            }
            if (signaturePayload instanceof char[] values
                    && values.length != PageSignatures.ENTRIES_PER_BRICK) {
                throw new IllegalArgumentException("compact Brick signatures are invalid");
            }
            if (signaturePayload instanceof int[] values
                    && values.length != PageSignatures.ENTRIES_PER_BRICK) {
                throw new IllegalArgumentException("wide Brick signatures are invalid");
            }
        }
    }

}
