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

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import static com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput.MAX_PUBLICATION_AGE_TICKS;

import com.teammoeg.frostedheart.content.climate.ClimateCover;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.climate.network.InfraredBrickCodec;
import com.teammoeg.frostedheart.content.climate.network.InfraredNaturalClimate;
import com.teammoeg.frostedheart.content.climate.network.InfraredWindow;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticFieldIndex;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockBrickLayout;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MinecraftThermalChunkAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput.InfraredSnapshot;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.ThermalSectionTracker;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Viewer-scoped r = 4 infrared capture reading directly from TiledThermalField accepted frames. */
final class InfraredCapture implements AutoCloseable {
    private static final int INFRARED_PAGE_CAPACITY = 9 * 9 * 9;
    private static final int[] PAGE_ORDER = IntStream.range(0, INFRARED_PAGE_CAPACITY).boxed()
            .sorted(Comparator.comparingInt(local -> {
                int x = local % 9 - 4;
                int y = local / 81 - 4;
                int z = local / 9 % 9 - 4;
                return x * x + y * y + z * z;
            })).mapToInt(Integer::intValue).toArray();
    static final int INFRARED_PRESENCE_WORDS = 12;
    private static final long[] NO_INFRARED_PRESENCE = new long[0];

    private final long[] presence = new long[INFRARED_PRESENCE_WORDS];
    private final long[] fieldPages = new long[INFRARED_PRESENCE_WORDS];
    private final long[] storedPresence = new long[INFRARED_PRESENCE_WORDS];
    private final long[] remappedPresence = new long[INFRARED_PRESENCE_WORDS];
    private final long[] remappedFields = new long[INFRARED_PRESENCE_WORDS];
    private final InfraredDisplayCache displays = new InfraredDisplayCache();
    private final LevelChunk[] loadedChunks = new LevelChunk[81];
    private final double[] storedTemperatures = new double[4096];
    private final MaterialSample storedSample = new MaterialSample();
    private final TiledThermalField.Sample fieldSample = new TiledThermalField.Sample();
    private int profileEpoch = -1;
    private long profileRevision;
    private final short[] blocks = new short[64];
    private final double[] rawBlocks = new double[64];
    private final ArrayList<ThermalAnalyticField> fields = new ArrayList<>();
    private final ArrayList<ThermalAnalyticField> brickFields = new ArrayList<>();
    private final ThermalAnalyticFieldIndex.Sample analyticSample = new ThermalAnalyticFieldIndex.Sample();
    private final BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
    private final InfraredBrickCodec.Builder payload = new InfraredBrickCodec.Builder();
    private final boolean[] loadedNeighbors = new boolean[9];
    private boolean neighborsReady;
    private ServerLevel level;
    private int originX;
    private int originY;
    private int originZ;

    InfraredSnapshot capture(
            TiledThermalField field,
            SectionResidencyManager residency,
            long generation,
            int currentEpoch,
            ServerPlayer player,
            boolean forceFull,
            long knownGeneration,
            long knownCenter,
            int lastEpoch,
            long[] knownPresence,
            boolean knownReadable,
            long[] knownFieldPages,
            long knownStoredEpoch,
            long knownStoredSampleTick,
            int knownDisplayRequestId,
            int requestId) {
        return capture(field, residency, generation, currentEpoch, player, forceFull, knownGeneration, knownCenter,
                lastEpoch, knownPresence, knownReadable, knownFieldPages, knownStoredEpoch, knownStoredSampleTick,
                knownDisplayRequestId, requestId, InfraredNaturalClimate.UNTRACKED);
    }

    InfraredSnapshot capture(
            TiledThermalField field,
            SectionResidencyManager residency,
            long generation,
            int currentEpoch,
            ServerPlayer player,
            boolean forceFull,
            long knownGeneration,
            long knownCenter,
            int lastEpoch,
            long[] knownPresence,
            boolean knownReadable,
            long[] knownFieldPages,
            long knownStoredEpoch,
            long knownStoredSampleTick,
            int knownDisplayRequestId,
            int requestId,
            long knownNaturalRevision) {
        level = player.serverLevel();
        int cx = Mth.floor(player.getX()) >> 4;
        int cy = Mth.floor(player.getEyeY()) >> 4;
        int cz = Mth.floor(player.getZ()) >> 4;
        int networkBits = com.teammoeg.frostedheart.infrastructure.config.FHConfig.SERVER.CLIMATE.infraredNetworkBits.get();
        // A different width requires a full refresh, including unchanged stored materials.
        generation = (generation << 2) | InfraredBrickCodec.widthTag(networkBits);
        InfraredNaturalClimate natural = naturalClimate(cx, cz);
        originX = (cx - 4) * 16;
        originY = (cy - 4) * 16;
        originZ = (cz - 4) * 16;
        long center = SectionPos.asLong(cx, cy, cz);
        long tick = level.getGameTime();
        boolean moved = knownCenter != center;
        boolean overlap = InfraredWindow.overlaps(knownCenter, center);
        if (moved && overlap) {
            InfraredWindow.remap(knownPresence, remappedPresence, knownCenter, center);
            knownPresence = remappedPresence;
            if (knownFieldPages.length != 0) {
                InfraredWindow.remap(knownFieldPages, remappedFields, knownCenter, center);
                knownFieldPages = remappedFields;
            }
        }
        boolean cache = requestId >= 0;
        if (cache && forceFull) {
            displays.remove(player.getUUID());
        }
        InfraredDisplayCache.Display previousDisplay = cache
                ? displays.find(player.getUUID(), level.dimension(), knownGeneration, knownCenter, knownDisplayRequestId)
                : null;
        try {
            if (profileEpoch != MinecraftThermalProfiles.profileEpoch()) {
                profileEpoch = MinecraftThermalProfiles.profileEpoch();
                profileRevision = DormantChunkThermalState.nextMaterialRevision();
            }
            boolean readable = field != null && field.hasFreshSample(tick, MAX_PUBLICATION_AGE_TICKS);
            if (field != null && !readable && knownReadable && !forceFull) {
                // Keep a readable client baseline rather than mistaking an unpublished field for deletion.
                return null;
            }
            collectFields();
            collectStoredMaterials(cx, cy, cz);
            long storedEpoch = DormantChunkThermalState.currentMaterialRevision();
            int epoch = readable ? Math.max(1, currentEpoch) : 0;
            boolean full = forceFull
                    || knownGeneration != generation
                    || (moved && !overlap)
                    || knownStoredEpoch > storedEpoch
                    || knownStoredSampleTick > tick
                    || knownReadable != readable
                    || (readable && (lastEpoch == 0 || lastEpoch > epoch));

            InfraredDisplayCache.Page[] displayPages = cache && hasFieldPages()
                    ? (previousDisplay != null && !moved ? previousDisplay.pages()
                            : new InfraredDisplayCache.Page[INFRARED_PAGE_CAPACITY])
                    : null;
            boolean sharedPages = displayPages != null && previousDisplay != null && displayPages == previousDisplay.pages();
            payload.reset(networkBits);
            Arrays.fill(presence, 0L);

            for (int local : PAGE_ORDER) {
                int word = local >>> 6;
                int sectionX = cx - 4 + local % 9;
                int sectionY = cy - 4 + local / 81;
                int sectionZ = cz - 4 + local / 9 % 9;
                long sectionKey = SectionPos.asLong(sectionX, sectionY, sectionZ);
                long liveBricks = 0L;
                if (readable && field.hasPublishedSection(sectionKey)) {
                    long age = tick - field.sectionSampleTick(sectionKey);
                    if (age >= 0L && (age <= MAX_PUBLICATION_AGE_TICKS || field.frozen(sectionKey))) {
                        liveBricks = field.activeBricks(sectionKey);
                    }
                }
                if (liveBricks != 0L) {
                    presence[word] |= 1L << (local & 63);
                }
                long previousFields = full || knownFieldPages.length == 0 ? 0L : knownFieldPages[word];
                long work = presence[word]
                        | storedPresence[word]
                        | fieldPages[word]
                        | (full ? 0L : knownPresence[word] | previousFields);
                if ((work & (1L << (local & 63))) == 0L) {
                    continue;
                }
                LevelChunk chunk = loadedChunks[local % 81];
                MinecraftThermalChunkAttachment attachment = (MinecraftThermalChunkAttachment) (Object) chunk;
                DormantChunkThermalState state = attachment == null ? null : attachment.frostedheart$getDormantThermalState();
                MaterialSectionState stored = state == null ? null : state.materials(sectionY);
                long storedMask = stored == null ? 0L : (stored.brickMask() & ~liveBricks);
                if (storedMask != 0L) {
                    presence[word] |= 1L << (local & 63);
                    state.naturalTemperature(level, sectionX, sectionY, sectionZ, tick, position);
                }
                long storedRevision = attachment == null ? 0L
                        : Math.max(attachment.frostedheart$getMaterialRevision(),
                                state == null ? 0L : state.materialRevision(sectionY));
                boolean refresh = presenceBit(fieldPages, local) || (previousFields & (1L << (local & 63))) != 0L;
                boolean replace = full || refresh || presenceBit(presence, local) != presenceBit(knownPresence, local);
                long changed = replace ? -1L : (liveBricks != 0L && lastEpoch < epoch ? liveBricks : 0L);
                if (storedRevision > knownStoredEpoch || (storedMask != 0L && profileRevision > knownStoredEpoch)) {
                    changed = -1L;
                }
                if (storedMask != 0L) {
                    changed |= readStoredPage(stored, storedMask, local, tick, knownStoredSampleTick, changed);
                }
                if (changed == 0L) {
                    continue;
                }
                ThermalSectionTracker tracker = residency == null ? null : residency.tracker(sectionKey);
                payload.beginPage();
                int pageStart = payload.pageStart();
                writePage(field, tracker, liveBricks, storedMask, local, changed, full);
                int oldPage = previousDisplay == null ? -1
                        : InfraredWindow.previousPage(local, previousDisplay.center(), center);
                InfraredDisplayCache.Page previous = oldPage < 0 ? null : previousDisplay.pages()[oldPage];
                if (previous != null || (displayPages != null && presenceBit(fieldPages, local))) {
                    byte[] encoded = payload.finishPage(pageStart, full || previous == null ? null : previous.encoded);
                    InfraredDisplayCache.Page next = null;
                    if (displayPages != null && presenceBit(fieldPages, local)) {
                        next = displays.page(level.dimension(), sectionKey, encoded, previous);
                    }
                    if (displayPages != null && displayPages[local] != next) {
                        if (sharedPages) {
                            displayPages = displayPages.clone();
                            sharedPages = false;
                        }
                        displayPages[local] = next;
                    }
                }
            }

            boolean changedPresence = !Arrays.equals(presence, knownPresence);
            if (!full
                    && !moved
                    && !changedPresence
                    && payload.size() == 0
                    && sameFieldPages(knownFieldPages)
                    && (knownNaturalRevision == InfraredNaturalClimate.UNTRACKED
                            || natural.revision() == knownNaturalRevision)) {
                return null;
            }
            InfraredSnapshot result = new InfraredSnapshot(
                    cx,
                    cz,
                    cy,
                    generation,
                    epoch,
                    readable,
                    full,
                    full || changedPresence ? presence.clone() : NO_INFRARED_PRESENCE,
                    hasFieldPages() ? fieldPages.clone() : NO_INFRARED_PRESENCE,
                    payload.finishParts(),
                    DormantChunkThermalState.currentMaterialRevision(),
                    tick,
                    natural, networkBits);
            if (cache) {
                displays.put(player.getUUID(), displayPages == null ? null
                        : new InfraredDisplayCache.Display(level.dimension(), generation, center, requestId, displayPages));
            }
            return result;
        } finally {
            Arrays.fill(loadedChunks, null);
            fields.clear();
            brickFields.clear();
            level = null;
            payload.reset();
        }
    }

    private InfraredNaturalClimate naturalClimate(int cx, int cz) {
        int limit = ClimateCover.limit();
        int levels = limit + 1;
        WorldClimate climate = WorldClimate.getCapability(level).resolve().orElse(null);
        byte[] chunkTables = new byte[InfraredNaturalClimate.WINDOW_CHUNKS];
        float[] climates;
        if (climate == null) {
            climates = new float[levels];
        } else {
            ArrayList<float[]> tables = new ArrayList<>();
            tables.add(climate.openCoveredClimates(limit));
            for (int z = 0; z < InfraredWindow.WIDTH; z++) {
                for (int x = 0; x < InfraredWindow.WIDTH; x++) {
                    int chunkX = cx - 4 + x;
                    int chunkZ = cz - 4 + z;
                    if (!climate.hasWhiteCurtainAt(chunkX, chunkZ)) {
                        continue;
                    }
                    chunkTables[x + InfraredWindow.WIDTH * z] = (byte) tables.size();
                    tables.add(climate.coveredClimates(chunkX, chunkZ, limit));
                }
            }
            climates = new float[levels * tables.size()];
            for (int table = 0; table < tables.size(); table++) {
                System.arraycopy(tables.get(table), 0, climates, table * levels, levels);
            }
        }
        return InfraredNaturalClimate.of(
                WorldTemperature.hasNoUnderground(level),
                FHConfig.SERVER.CLIMATE.absoluteZeroCelsius.get().floatValue(),
                levels,
                climates,
                chunkTables);
    }

    private void collectStoredMaterials(int cx, int cy, int cz) {
        Arrays.fill(storedPresence, 0L);
        for (int z = 0; z < 9; z++) {
            for (int x = 0; x < 9; x++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx - 4 + x, cz - 4 + z);
                loadedChunks[x + 9 * z] = chunk;
                if (chunk == null) {
                    continue;
                }
                MinecraftThermalChunkAttachment attachment = (MinecraftThermalChunkAttachment) (Object) chunk;
                DormantChunkThermalState state = attachment.frostedheart$getDormantThermalState();
                if (state == null) {
                    continue;
                }
                for (int y = 0; y < 9; y++) {
                    int local = x + 9 * (z + 9 * y);
                    if (state.hasMaterials(cy - 4 + y)) {
                        storedPresence[local >>> 6] |= 1L << (local & 63);
                    }
                }
            }
        }
    }

    private void collectFields() {
        Arrays.fill(fieldPages, 0L);
        fields.clear();
        ThermalAnalyticFieldIndex index = MinecraftGameplayFields.existing(level);
        if (index == null) {
            return;
        }
        index.collectIntersecting(
                originX + 0.5D, originY + 0.5D, originZ + 0.5D,
                originX + 143.5D, originY + 143.5D, originZ + 143.5D,
                fields);
        for (ThermalAnalyticField field : fields) {
            int minX = clippedPage(field.min(0), originX);
            int maxX = clippedPage(field.max(0), originX);
            int minY = clippedPage(field.min(1), originY);
            int maxY = clippedPage(field.max(1), originY);
            int minZ = clippedPage(field.min(2), originZ);
            int maxZ = clippedPage(field.max(2), originZ);
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    for (int x = minX; x <= maxX; x++) {
                        int bx = originX + x * 16;
                        int by = originY + y * 16;
                        int bz = originZ + z * 16;
                        if (!field.intersects(bx + 0.5D, by + 0.5D, bz + 0.5D, bx + 15.5D, by + 15.5D, bz + 15.5D)) {
                            continue;
                        }
                        int local = x + 9 * (z + 9 * y);
                        fieldPages[local >>> 6] |= 1L << (local & 63);
                    }
                }
            }
        }
    }

    private static int clippedPage(double coordinate, int origin) {
        return (int) Math.max(0, Math.min(8, Math.floor((coordinate - origin) / 16.0D)));
    }

    private boolean hasFieldPages() {
        for (long word : fieldPages) {
            if (word != 0L) {
                return true;
            }
        }
        return false;
    }

    private boolean sameFieldPages(long[] known) {
        return known.length == 0 ? !hasFieldPages() : Arrays.equals(fieldPages, known);
    }

    private void writePage(
            TiledThermalField field,
            ThermalSectionTracker tracker,
            long liveBricks,
            long storedMask,
            int local,
            long changed,
            boolean full) {
        int x = originX + local % 9 * 16;
        int z = originZ + local / 9 % 9 * 16;
        int y = originY + local / 81 * 16;
        boolean withFields = presenceBit(fieldPages, local)
                && !level.isOutsideBuildHeight(y)
                && loadedChunks[local % 81] != null;
        neighborsReady = false;
        while (changed != 0L) {
            int brick = Long.numberOfTrailingZeros(changed);
            changed &= changed - 1L;
            int bx = x + (brick & 3) * 4;
            int by = y + (brick >>> 4) * 4;
            int bz = z + (brick >>> 2 & 3) * 4;
            brickFields.clear();
            if (withFields) {
                for (int i = 0; i < fields.size(); i++) {
                    ThermalAnalyticField analytic = fields.get(i);
                    if (analytic.intersects(bx + 0.5D, by + 0.5D, bz + 0.5D, bx + 3.5D, by + 3.5D, bz + 3.5D)) {
                        brickFields.add(analytic);
                    }
                }
            }
            writeBrick(field, tracker, (liveBricks & (1L << brick)) != 0L, (storedMask & (1L << brick)) != 0L,
                    local, brick, full, bx, by, bz);
        }
    }

    private long readStoredPage(
            MaterialSectionState stored,
            long mask,
            int local,
            long tick,
            long previousTick,
            long changed) {
        Arrays.fill(storedTemperatures, Double.NaN);
        LevelChunk chunk = loadedChunks[local % 81];
        if (chunk == null) {
            return changed;
        }
        int x = originX + local % 9 * 16;
        int z = originZ + local / 9 % 9 * 16;
        int y = originY + local / 81 * 16;
        MinecraftThermalProfiles.Snapshot profiles = MinecraftThermalProfiles.currentOrPrepare();
        double sensibleRate = DormantThermalCooling.rate(profiles.tuning().storedHeatHalfLife());
        double phaseRate = DormantThermalCooling.rate(profiles.tuning().storedPhaseHalfLife());
        long cachedSensibleTick = Long.MIN_VALUE;
        long cachedPhaseTick = Long.MIN_VALUE;
        double sensibleCurrentFraction = 0.0D;
        double sensiblePreviousFraction = 0.0D;
        double phaseCurrentFraction = 0.0D;
        double phasePreviousFraction = 0.0D;
        for (int index = 0; index < stored.size(); index++) {
            int block = stored.position(index);
            int brick = (block & 15) >>> 2 | ((block >>> 4 & 15) >>> 2) << 2 | ((block >>> 8) >>> 2) << 4;
            if ((mask & (1L << brick)) == 0L) {
                continue;
            }
            BlockState state = chunk.getBlockState(position.set(x + (block & 15), y + (block >>> 8), z + (block >>> 4 & 15)));
            int stateId = Block.BLOCK_STATE_REGISTRY.getId(state);
            if (stateId != stored.stateId(index)) {
                continue;
            }
            var law = MinecraftThermalProfiles.materialLaw(state);
            if (law == null) {
                continue;
            }
            boolean phaseState = profiles.isDormantPhaseMaterialState(stateId);
            double natural = WorldTemperature.naturalAir(level, position);
            long savedTick = stored.savedTick(index);
            double legRate;
            double currentFraction;
            double previousFraction;
            if (phaseState) {
                if (savedTick != cachedPhaseTick) {
                    cachedPhaseTick = savedTick;
                    phaseCurrentFraction = DormantThermalCooling.fraction(savedTick, tick, phaseRate);
                    phasePreviousFraction = DormantThermalCooling.fraction(savedTick, previousTick, phaseRate);
                }
                legRate = phaseRate;
                currentFraction = phaseCurrentFraction;
                previousFraction = phasePreviousFraction;
            } else {
                if (savedTick != cachedSensibleTick) {
                    cachedSensibleTick = savedTick;
                    sensibleCurrentFraction = DormantThermalCooling.fraction(savedTick, tick, sensibleRate);
                    sensiblePreviousFraction = DormantThermalCooling.fraction(savedTick, previousTick, sensibleRate);
                }
                legRate = sensibleRate;
                currentFraction = sensibleCurrentFraction;
                previousFraction = sensiblePreviousFraction;
            }
            stored.read(index, law, tick, natural, legRate, phaseRate, currentFraction, storedSample);
            storedTemperatures[block] = storedSample.temperatureC();
            if (legRate != 0 && tick != previousTick && (changed & (1L << brick)) == 0L) {
                short current = InfraredBrickCodec.quantize(storedSample.temperatureC());
                stored.read(index, law, previousTick, natural, legRate, phaseRate, previousFraction, storedSample);
                if (current != InfraredBrickCodec.quantize(storedSample.temperatureC())) {
                    changed |= 1L << brick;
                }
            }
        }
        return changed;
    }

    private void writeBrick(
            TiledThermalField field,
            ThermalSectionTracker tracker,
            boolean live,
            boolean stored,
            int localPage,
            int brick,
            boolean full,
            int x,
            int y,
            int z) {
        int address = localPage * 64 + brick;
        boolean compose = !brickFields.isEmpty();
        if (!live && !stored && !compose) {
            payload.writeInvalid(address, full);
            return;
        }
        boolean anyValue = false;
        for (int block = 0; block < 64; block++) {
            int px = x + (block & 3);
            int py = y + (block >>> 4);
            int pz = z + (block >>> 2 & 3);
            int pageBlock = BlockBrickLayout.pageBlock(brick, block);
            double value = Double.NaN;
            if (live && field != null && (tracker == null || !tracker.hasPendingEditAt(pageBlock))) {
                if (field.read(BlockPos.asLong(px, py, pz), true, fieldSample)) {
                    value = fieldSample.temperatureC();
                }
            }
            if (!Double.isFinite(value) && stored) {
                value = storedTemperatures[pageBlock];
            }
            if (compose) {
                rawBlocks[block] = value;
            } else {
                blocks[block] = InfraredBrickCodec.quantize(value);
                if (Double.isFinite(value)) {
                    anyValue = true;
                }
            }
        }
        if (compose) {
            for (int block = 0; block < 64; block++) {
                int px = x + (block & 3);
                int py = y + (block >>> 4);
                int pz = z + (block >>> 2 & 3);
                analyticSample.clear();
                for (int i = 0; i < brickFields.size(); i++) {
                    analyticSample.include(brickFields.get(i), px + 0.5D, py + 0.5D, pz + 0.5D);
                }
                double temperature = rawBlocks[block];
                if (analyticSample.present()) {
                    boolean needsNatural = analyticSample.requiresNatural()
                            || (!Double.isFinite(temperature) && analyticSample.requiresBase());
                    if (needsNatural && !neighborsReady) {
                        prepareNeighbors(x >> 4, z >> 4);
                    }
                    if (!needsNatural || hasBiomeNeighbors((px & ~3) + 2, (pz & ~3) + 2)) {
                        double natural = needsNatural ? WorldTemperature.naturalAir(level, position.set(px, py, pz)) : 0.0D;
                        temperature = analyticSample.compose(natural, Double.isFinite(temperature) ? temperature : natural);
                    }
                }
                blocks[block] = InfraredBrickCodec.quantize(temperature);
                if (Double.isFinite(temperature)) {
                    anyValue = true;
                }
            }
        }
        if (!anyValue) {
            payload.writeInvalid(address, full);
            return;
        }
        payload.writeBrick(address, blocks, full);
    }

    private void prepareNeighbors(int cx, int cz) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                loadedNeighbors[(dz + 1) * 3 + dx + 1] = level.getChunkSource().getChunkNow(cx + dx, cz + dz) != null;
            }
        }
        neighborsReady = true;
    }

    private boolean hasBiomeNeighbors(int x, int z) {
        int dx = (x & 15) < 2 ? -1 : (x & 15) >= 14 ? 1 : 0;
        int dz = (z & 15) < 2 ? -1 : (z & 15) >= 14 ? 1 : 0;
        return loadedNeighbors[4 + dx]
                && loadedNeighbors[4 + dz * 3]
                && loadedNeighbors[4 + dz * 3 + dx];
    }

    @Override
    public void close() {
        payload.close();
        displays.clear();
    }

    InfraredDisplayCache.Statistics displayStatistics() {
        return displays.statistics();
    }

    void forget(UUID observer) {
        displays.remove(observer);
    }

    void unload(ServerLevel level) {
        displays.removeDimension(level.dimension());
    }

    private static boolean presenceBit(long[] presence, int page) {
        return presence.length != 0 && (presence[page >>> 6] & (1L << (page & 63))) != 0L;
    }
}
