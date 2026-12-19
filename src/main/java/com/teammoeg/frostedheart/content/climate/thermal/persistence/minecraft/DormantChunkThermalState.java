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
package com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.AirBackingMeter;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * LevelChunk 自有的、有界休眠温度 checkpoint。
 *
 * <p>保存 Air 温度残差及自然基准，以及材料本体 H/分支/状态身份和时间；
 * 不保存 topology、arena slot、source 历史或离线 solver 状态。</p>
 */
public final class DormantChunkThermalState {
    public enum MaterialRead {
        MISSING,
        MISMATCH,
        MATCH
    }

    private static final java.util.concurrent.atomic.AtomicLong MATERIAL_REVISION =
            new java.util.concurrent.atomic.AtomicLong();

    public static long nextMaterialRevision() {
        return MATERIAL_REVISION.incrementAndGet();
    }

    public static long currentMaterialRevision() {
        return MATERIAL_REVISION.get();
    }

    private static final String ROOT_TAG = "FrostedHeartThermal";
    private static final int FORMAT_VERSION = 7;
    private static final int BRICKS = 64;
    // Air stores signed temperature excess in sixteenths of a degree, relative to savedNaturalC.
    // All short values are valid here, including MIN_VALUE (unlike infrared's missing marker).
    private static final int RESIDUAL_SCALE = 16;
    private static final int PRUNE_RESIDUAL = 8; // Half a degree in sixteenths; equality is retained.
    private static final int MAX_AIR_PAYLOAD_BYTES = 8192;
    private static final int MAX_CHUNK_NBT_BYTES = 16384;
    private static final long CACHE_INTERVAL_TICKS = 20L;

    private final int minimumSectionY;
    private final SectionEntry[] entries;
    private final MaterialSectionState.Editor[] materialEntries;
    private long[] materialRevisions;
    private long[] cachedNaturalTicks;
    private double[] cachedNaturalTemperatures;
    private PendingHeatCheckpoint pending = PendingHeatCheckpoint.EMPTY;
    private PendingHeatCheckpoint coldPending = PendingHeatCheckpoint.EMPTY;
    private long restorationPageFloor;

    public PendingHeatCheckpoint pending() { return pending; }
    public PendingHeatCheckpoint coldPending() { return coldPending; }
    public long restorationPageFloor() { return restorationPageFloor; }
    public void restorationPageFloor(long floor) { if (restorationPageFloor == 0) restorationPageFloor = floor; }
    public void setPending(PendingHeatCheckpoint all, PendingHeatCheckpoint cold, long floor) {
        pending = java.util.Objects.requireNonNull(all); coldPending = java.util.Objects.requireNonNull(cold);
        restorationPageFloor = floor;
    }
    /** The independent intake now owns this immutable cold payload. */
    public void acceptedColdPending(PendingHeatCheckpoint expected) {
        if (coldPending != expected) return;
        coldPending = PendingHeatCheckpoint.EMPTY;
        if (pending == expected) pending = PendingHeatCheckpoint.EMPTY;
    }

    public DormantChunkThermalState(int minimumSectionY, int sectionCount) {
        if (sectionCount <= 0) {
            throw new IllegalArgumentException("sectionCount must be positive");
        }
        this.minimumSectionY = minimumSectionY;
        entries = new SectionEntry[sectionCount];
        materialEntries = new MaterialSectionState.Editor[sectionCount];
    }

    /** Isolated capture target; immutable Air and published material arrays are shared until changed. */
    public DormantChunkThermalState copyForCapture() {
        DormantChunkThermalState copy = new DormantChunkThermalState(minimumSectionY, entries.length);
        System.arraycopy(entries, 0, copy.entries, 0, entries.length);
        for (int index = 0; index < materialEntries.length; index++) {
            if (materialEntries[index] != null)
                copy.materialEntries[index] = new MaterialSectionState.Editor(materialEntries[index].snapshot());
        }
        if (materialRevisions != null) copy.materialRevisions = materialRevisions.clone();
        if (cachedNaturalTicks != null) {
            copy.cachedNaturalTicks = cachedNaturalTicks.clone();
        }
        if (cachedNaturalTemperatures != null) {
            copy.cachedNaturalTemperatures = cachedNaturalTemperatures.clone();
        }
        copy.pending = pending; copy.coldPending = coldPending; copy.restorationPageFloor = restorationPageFloor;
        return copy;
    }

    public long oldestAirSavedTick() {
        long oldest = Long.MAX_VALUE;
        for (SectionEntry entry : entries) if (entry != null) oldest = Math.min(oldest, entry.savedGameTick);
        return oldest == Long.MAX_VALUE ? -1 : oldest;
    }

    public static DormantChunkThermalState decode(
            CompoundTag chunkTag, int minimumSectionY, int sectionCount) {
        var stageObserver = com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalDiagnostics.observer;
        boolean observeStage = stageObserver != null;
        if (observeStage) stageObserver.stage("thermal_decode", true);
        try {
            if (!chunkTag.contains(ROOT_TAG, Tag.TAG_COMPOUND)) {
                return null;
            }
            CompoundTag root = chunkTag.getCompound(ROOT_TAG);
            // Unreleased historical thermal formats are intentionally not migrated.
            if (root.getInt("version") != FORMAT_VERSION) {
                return null;
            }
            DormantChunkThermalState result =
                    new DormantChunkThermalState(minimumSectionY, sectionCount);
            if (root.contains("pending", Tag.TAG_COMPOUND)) {
                result.pending = PendingHeatCheckpoint.decode(root.getCompound("pending")); result.coldPending = result.pending;
            }
            ListTag sections = root.getList("sections", Tag.TAG_COMPOUND);
            for (Tag tag : sections) {
                CompoundTag section = (CompoundTag) tag;
                int sectionY = section.getInt("y");
                int index = sectionY - minimumSectionY;
                if (index < 0 || index >= sectionCount || result.entries[index] != null) {
                    continue;
                }
                SectionEntry entry = SectionEntry.decode(section);
                if (entry != null) {
                    result.entries[index] = entry;
                    result.setDecodedNatural(sectionY, entry.savedNaturalC);
                }
                if (section.contains("materials", Tag.TAG_COMPOUND)) {
                    result.replaceMaterials(
                            sectionY, MaterialSectionState.decode(section.getCompound("materials")));
                }
                if (section.contains("natural_c", Tag.TAG_DOUBLE)) {
                    result.setDecodedNatural(sectionY, section.getDouble("natural_c"));
                }
            }
            return result.isEmpty() ? null : result;
        } finally { if (observeStage) stageObserver.stage("thermal_decode", false); }

    }

    public void encode(CompoundTag chunkTag) {
        var stageObserver = com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalDiagnostics.observer;
        boolean observeStage = stageObserver != null;
        if (observeStage) stageObserver.stage("thermal_encode", true);
        try {
            if (isEmpty()) {
                chunkTag.remove(ROOT_TAG);
                return;
            }
            CompoundTag root = encodeRoot(entries, snapshotAllMaterials());
            if (estimateNbtBytes(root) > MAX_CHUNK_NBT_BYTES) {
                root = encodeWithinBudget();
            }
            chunkTag.put(ROOT_TAG, root);
            // The next live write recaptures its current owner. Keep only truly cold
            // data in the chunk cache after vanilla has serialized the disk copy.
            pending = coldPending;
        } finally {
            if (observeStage) {
                stageObserver.stage("thermal_encode", false);
            }
        }
    }

    private MaterialSectionState[] snapshotAllMaterials() {
        MaterialSectionState[] result = new MaterialSectionState[entries.length];
        for (int index = 0; index < entries.length; index++) {
            result[index] = materials(minimumSectionY + index);
        }
        return result;
    }

    private CompoundTag encodeRoot(SectionEntry[] airEntries, MaterialSectionState[] matEntries) {
        return encodeRoot(airEntries, matEntries, pending);
    }

    private CompoundTag encodeRoot(
            SectionEntry[] airEntries,
            MaterialSectionState[] matEntries,
            PendingHeatCheckpoint pendingCheckpoint) {
        CompoundTag root = new CompoundTag();
        root.putInt("version", FORMAT_VERSION);
        ListTag sections = new ListTag();
        for (int index = 0; index < airEntries.length; index++) {
            SectionEntry entry = airEntries[index];
            MaterialSectionState material = matEntries[index];
            if (entry != null || material != null) {
                CompoundTag section = entry == null ? new CompoundTag() : entry.encode(minimumSectionY + index);
                section.putInt("y", minimumSectionY + index);
                if (material != null) {
                    section.put("materials", material.encode());
                    if (entry == null
                            && cachedNaturalTicks != null
                            && cachedNaturalTicks[index] != Long.MIN_VALUE
                            && Double.isFinite(cachedNaturalTemperatures[index])) {
                        section.putDouble("natural_c", cachedNaturalTemperatures[index]);
                    }
                }
                sections.add(section);
            }
        }
        root.put("sections", sections);
        if (!pendingCheckpoint.empty()) {
            root.put("pending", pendingCheckpoint.encode());
        }
        return root;
    }

    /** Compacts over-budget chunks while keeping v7 compatibility and never dropping Tier-0 records. */
    private CompoundTag encodeWithinBudget() {
        SectionEntry[] compactAir = new SectionEntry[entries.length];
        MaterialSectionState[] compactMats = snapshotAllMaterials();
        for (int i = 0; i < compactMats.length; i++) {
            if (compactMats[i] != null) {
                compactMats[i] = compactMats[i].stripMixedTicks();
            }
            compactAir[i] = entries[i] == null ? null : compactAirEntry(entries[i]);
        }
        PendingHeatCheckpoint encodedPending = pending;
        MaterialSectionState[] currentMats = compactMats;
        CompoundTag root = encodeRoot(compactAir, currentMats, encodedPending);
        int size = estimateNbtBytes(root);
        if (size <= MAX_CHUNK_NBT_BYTES) {
            return root;
        }
        // Rank droppable sensible material records chunk-wide across all Y sections.
        record Candidate(int sectionIdx, int recordIdx, int tier, double energyJ) { }
        ArrayList<Candidate> candidates = new ArrayList<>();
        boolean[][] keep = new boolean[compactMats.length][];
        for (int s = 0; s < compactMats.length; s++) {
            MaterialSectionState mat = compactMats[s];
            if (mat == null) {
                continue;
            }
            keep[s] = new boolean[mat.size()];
            Arrays.fill(keep[s], true);
            double refNatural;
            if (cachedNaturalTicks != null
                    && cachedNaturalTicks[s] != Long.MIN_VALUE
                    && Double.isFinite(cachedNaturalTemperatures[s])) {
                refNatural = cachedNaturalTemperatures[s];
            } else if (compactAir[s] != null && Double.isFinite(compactAir[s].savedNaturalC)) {
                refNatural = compactAir[s].savedNaturalC;
            } else {
                refNatural = 0.0D;
            }
            for (int r = 0; r < mat.size(); r++) {
                MaterialThermalLaw law = mat.law(r);
                byte branch = mat.branch(r);
                int stateId = mat.stateId(r);
                BlockState state = Block.BLOCK_STATE_REGISTRY.byId(stateId);
                boolean tier0 = branch != MaterialThermalLaw.SENSIBLE
                        || DormantThermalCooling.isMidTransition(law, mat.enthalpyJ(r), branch)
                        || Double.isFinite(law.freshTemperatureC())
                        || (state != null && (state.is(BlockTags.CROPS) || state.is(Blocks.SUGAR_CANE)));
                if (tier0) {
                    continue;
                }
                double dt = Math.abs(mat.temperatureC(r) - refNatural);
                int tier = dt >= 10.0D ? 1 : 2;
                double storedJ = Math.abs(mat.enthalpyJ(r) - law.enthalpyAtTemperature(refNatural));
                candidates.add(new Candidate(s, r, tier, storedJ));
            }
        }
        // Drop Tier 2 first (lowest energy first), then Tier 1 (lowest energy first).
        candidates.sort(Comparator.comparingInt(Candidate::tier).reversed()
                .thenComparingDouble(Candidate::energyJ));
        int excess = size - MAX_CHUNK_NBT_BYTES;
        int toDrop = Math.min(candidates.size(), (excess + 14) / 15 + 16);
        int dropped = 0;
        while (dropped < candidates.size()) {
            int batchEnd = Math.min(candidates.size(), dropped + Math.max(1, toDrop));
            for (int i = dropped; i < batchEnd; i++) {
                Candidate c = candidates.get(i);
                keep[c.sectionIdx()][c.recordIdx()] = false;
            }
            dropped = batchEnd;
            MaterialSectionState[] pruned = new MaterialSectionState[compactMats.length];
            for (int s = 0; s < compactMats.length; s++) {
                pruned[s] = compactMats[s] == null ? null : compactMats[s].filterByMask(keep[s]);
            }
            currentMats = pruned;
            root = encodeRoot(compactAir, currentMats, encodedPending);
            size = estimateNbtBytes(root);
            if (size <= MAX_CHUNK_NBT_BYTES) {
                return root;
            }
            excess = size - MAX_CHUNK_NBT_BYTES;
            toDrop = Math.max(16, (excess + 14) / 15);
        }
        if (encodedPending != coldPending) {
            encodedPending = coldPending;
            root = encodeRoot(compactAir, currentMats, encodedPending);
            size = estimateNbtBytes(root);
            if (size <= MAX_CHUNK_NBT_BYTES) {
                return root;
            }
        }
        ArrayList<Integer> airSections = new ArrayList<>();
        for (int s = 0; s < compactAir.length; s++) {
            if (compactAir[s] != null) {
                airSections.add(s);
            }
        }
        airSections.sort(Comparator.comparingInt(s -> compactAir[s].maxAbsResidual()));
        for (int s : airSections) {
            compactAir[s] = null;
            root = encodeRoot(compactAir, currentMats, encodedPending);
            size = estimateNbtBytes(root);
            if (size <= MAX_CHUNK_NBT_BYTES) {
                return root;
            }
        }
        FHMain.LOGGER.warn(
                "Thermal chunk NBT still exceeds {} byte budget after compaction ({} bytes)",
                MAX_CHUNK_NBT_BYTES,
                size);
        return root;
    }

    private static SectionEntry compactAirEntry(SectionEntry entry) {
        if (entry.spatialAir == null) {
            return entry;
        }
        long mask = entry.brickMask;
        int meansCount = Long.bitCount(mask);
        if (meansCount == 0) {
            return null;
        }
        short[] residuals = new short[meansCount];
        byte[] counts = new byte[meansCount];
        int idx = 0;
        for (int brick = 0; brick < 64; brick++) {
            if ((mask & (1L << brick)) == 0L) {
                continue;
            }
            double meanC = entry.spatialAir.meanC(brick);
            double diff = Double.isFinite(meanC) ? meanC - entry.savedNaturalC : 0.0D;
            residuals[idx++] = quantizeResidual(diff);
        }
        return new SectionEntry(entry.savedGameTick, entry.savedNaturalC, mask, counts, pack(residuals), new long[0]);
    }

    private static int estimateNbtBytes(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            int sum = 8;
            for (String key : compound.getAllKeys()) {
                sum += 4 + key.length() + estimateNbtBytes(compound.get(key));
            }
            return sum;
        }
        if (tag instanceof ListTag list) {
            int sum = 8;
            for (Tag element : list) {
                sum += estimateNbtBytes(element);
            }
            return sum;
        }
        if (tag instanceof ByteArrayTag arr) {
            return 8 + arr.getAsByteArray().length;
        }
        if (tag instanceof IntArrayTag arr) {
            return 8 + arr.getAsIntArray().length * 4;
        }
        if (tag instanceof LongArrayTag arr) {
            return 8 + arr.getAsLongArray().length * 8;
        }
        if (tag instanceof StringTag s) {
            return 4 + s.getAsString().length() * 3;
        }
        return 12;
    }

    public boolean replace(int sectionY, SectionEntry entry) {
        int index = index(sectionY);
        SectionEntry previous = entries[index];
        if (SectionEntry.contentEquals(previous, entry)) {
            return false;
        }
        entries[index] = entry;
        return true;
    }

    public SectionEntry air(int sectionY) { return entries[index(sectionY)]; }
    public boolean hasPendingHeat() { return !pending.empty() || !coldPending.empty(); }

    public boolean hasStoredState() {
        if (hasPendingHeat()) {
            return true;
        }
        for (SectionEntry entry : entries) {
            if (entry != null) {
                return true;
            }
        }
        for (MaterialSectionState.Editor editor : materialEntries) {
            if (editor != null) {
                return true;
            }
        }
        return false;
    }

    /** Both values come from the same main-thread maintenance cut. Older readers keep their arrays. */
    public boolean commitRetirement(int sectionY, SectionEntry expectedAir, MaterialSectionState expectedMaterial,
            SectionEntry nextAir, MaterialSectionState nextMaterial) {
        if (air(sectionY) != expectedAir || materials(sectionY) != expectedMaterial) return false;
        boolean changed = replace(sectionY, nextAir);
        if (expectedMaterial != nextMaterial) { replaceMaterials(sectionY, nextMaterial); changed = true; }
        return changed;
    }

    public MaterialSectionState materials(int sectionY) {
        int index = sectionY - minimumSectionY;
        return index < 0 || index >= materialEntries.length || materialEntries[index] == null
                ? null
                : materialEntries[index].snapshot();
    }

    /** Mutation-path lookup does not publish a snapshot or trigger its next copy-on-write. */
    public boolean hasMaterials(int sectionY) {
        int index = sectionY - minimumSectionY;
        return index >= 0 && index < materialEntries.length && materialEntries[index] != null;
    }

    public boolean hasMaterial(int sectionY, int position) {
        int index = sectionY - minimumSectionY;
        return index >= 0
                && index < materialEntries.length
                && materialEntries[index] != null
                && materialEntries[index].find(position) >= 0;
    }

    /** A scalar thermometer read shares no arrays with its caller. */
    public MaterialRead readMaterial(int sectionY, int position, int stateId, MaterialSample out) {
        int index = sectionY - minimumSectionY;
        return index >= 0 && index < materialEntries.length && materialEntries[index] != null
                ? materialEntries[index].read(position, stateId, out)
                : MaterialRead.MISSING;
    }

    /** Reads the stored checkpoint regardless of expected stateId, returning its stored stateId or -1 if absent. */
    public int readMaterialCheckpoint(int sectionY, int position, MaterialSample out) {
        int index = sectionY - minimumSectionY;
        if (index < 0 || index >= materialEntries.length || materialEntries[index] == null) {
            return -1;
        }
        return materialEntries[index].readCheckpoint(position, out);
    }

    /** Main-thread projection of an already-read checkpoint; never changes its stored H or timestamp. */
    public void projectMaterial(
            ServerLevel level,
            BlockPos position,
            int stateId,
            MaterialThermalLaw currentLaw,
            MaterialSample out,
            BlockPos.MutableBlockPos naturalPosition) {
        long tick = level.getGameTime();
        // The Section value keeps the material revision current; the body relaxes toward its own block's natural.
        naturalTemperature(
                level,
                position.getX() >> 4,
                position.getY() >> 4,
                position.getZ() >> 4,
                tick,
                naturalPosition);
        double natural = WorldTemperature.naturalAir(level, naturalPosition.set(position));
        MinecraftThermalProfiles.Snapshot profiles = MinecraftThermalProfiles.currentOrPrepare();
        double phaseRate = DormantThermalCooling.rate(
                profiles.tuning().dormantPhaseMaterialHalfLifeSeconds());
        double sensibleRate = profiles.isDormantPhaseMaterialState(stateId)
                ? phaseRate
                : DormantThermalCooling.rate(profiles.tuning().dormantTemperatureHalfLifeSeconds());
        double sensibleFraction = DormantThermalCooling.fraction(out.sampleTick(), tick, sensibleRate);
        DormantThermalCooling.project(
                out,
                tick,
                natural,
                sensibleRate,
                phaseRate,
                sensibleFraction);
        MaterialSectionState.adaptLaw(out, currentLaw);
    }

    public boolean applyMaterialChange(
            int sectionY,
            int position,
            int stateId,
            MaterialThermalLaw law,
            byte cause,
            double naturalC,
            long tick,
            double coolingRate,
            double coolingNaturalC) {
        return applyMaterialChange(
                sectionY,
                position,
                stateId,
                law,
                cause,
                naturalC,
                tick,
                coolingRate,
                coolingRate,
                coolingNaturalC);
    }

    public boolean applyMaterialChange(
            int sectionY,
            int position,
            int stateId,
            MaterialThermalLaw law,
            byte cause,
            double naturalC,
            long tick,
            double sensibleCoolingRate,
            double phaseCoolingRate,
            double coolingNaturalC) {
        int index = index(sectionY);
        var editor = materialEntries[index];
        if (editor == null
                || !editor.applyChange(
                        position,
                        stateId,
                        law,
                        cause,
                        naturalC,
                        tick,
                        sensibleCoolingRate,
                        phaseCoolingRate,
                        coolingNaturalC)) {
            return false;
        }
        if (editor.isEmpty()) {
            materialEntries[index] = null;
        }
        markMaterialChanged(index);
        return true;
    }

    public boolean updateMaterial(
            int sectionY,
            int position,
            int stateId,
            MaterialThermalLaw law,
            double energyJ,
            byte branch,
            long tick) {
        var editor = materialEntries[index(sectionY)];
        if (editor == null
                || !(law == null
                        ? editor.remove(position)
                        : editor.update(position, stateId, law, energyJ, branch, tick)))
            return false;
        if (editor.isEmpty()) materialEntries[index(sectionY)] = null;
        markMaterialChanged(index(sectionY));
        return true;
    }

    public boolean mergeMaterials(int sectionY, MaterialSectionState current, long sampledBricks) {
        MaterialSectionState previous = materials(sectionY);
        MaterialSectionState next = MaterialSectionState.merge(previous, current, sampledBricks);
        if (MaterialSectionState.contentEquals(previous, next)) return false;
        replaceMaterials(sectionY, next);
        return true;
    }

    public void replaceMaterials(int sectionY, MaterialSectionState state) {
        int index = index(sectionY);
        if (MaterialSectionState.contentEquals(materials(sectionY), state)) return;
        materialEntries[index] = state == null ? null : new MaterialSectionState.Editor(state);
        markMaterialChanged(index);
    }

    private void markMaterialChanged(int index) {
        if (materialRevisions == null) materialRevisions = new long[materialEntries.length];
        materialRevisions[index] = nextMaterialRevision();
    }

    public long materialRevision(int sectionY) {
        int index = sectionY - minimumSectionY;
        return materialRevisions == null || index < 0 || index >= materialRevisions.length
                ? 0
                : materialRevisions[index];
    }

    public double sample(
            int sectionY,
            int brick,
            long gameTick,
            double halfLifeSeconds,
            ServerLevel level,
            int sectionX,
            int sectionZ,
            BlockPos.MutableBlockPos naturalPosition) {
        int index = sectionY - minimumSectionY;
        if (index < 0 || index >= entries.length || brick < 0 || brick >= BRICKS) {
            return Double.NaN;
        }
        SectionEntry entry = entries[index];
        if (entry == null || !entry.hasBrick(brick)) {
            return Double.NaN;
        }
        double natural =
                naturalTemperature(level, sectionX, sectionY, sectionZ, gameTick, naturalPosition);
        return entry.temperature(
                entry.warmestResidual(brick),
                natural,
                DormantThermalCooling.factor(
                        entry.savedGameTick,
                        gameTick,
                        DormantThermalCooling.rate(halfLifeSeconds)));
    }

    public double sampleAt(double x, double y, double z, long gameTick, double halfLifeSeconds,
            ServerLevel level, BlockPos.MutableBlockPos naturalPosition) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        int sectionY = by >> 4;
        int entryIndex = sectionY - minimumSectionY;
        if (entryIndex < 0 || entryIndex >= entries.length || entries[entryIndex] == null) return Double.NaN;
        SectionEntry entry = entries[entryIndex];
        if (entry.spatialAir == null) {
            int brick = (bx & 15) >>> 2 | ((bz & 15) >>> 2) << 2 | ((by & 15) >>> 2) << 4;
            return sample(sectionY, brick, gameTick, halfLifeSeconds, level, bx >> 4, bz >> 4, naturalPosition);
        }
        // Stored air relaxes toward the natural temperature of its own block, not one value for the whole Section.
        naturalTemperature(level, bx >> 4, sectionY, bz >> 4, gameTick, naturalPosition);
        double natural = WorldTemperature.naturalAir(level, naturalPosition.set(bx, by, bz));
        return entry.spatialAir.sampleC(x, y, z, natural, gameTick, DormantThermalCooling.rate(halfLifeSeconds), entry.savedGameTick);
    }

    public boolean isEmpty() {
        if (!pending.empty() || !coldPending.empty()) return false;
        for (MaterialSectionState.Editor material : materialEntries) {
            if (material != null && !material.isEmpty()) return false;
        }
        for (SectionEntry entry : entries) {
            if (entry != null) {
                return false;
            }
        }
        return true;
    }

    public double naturalTemperature(
            ServerLevel level,
            int sectionX,
            int sectionY,
            int sectionZ,
            long gameTick,
            BlockPos.MutableBlockPos naturalPosition) {
        int index = index(sectionY);
        long boundary = Math.floorDiv(gameTick, CACHE_INTERVAL_TICKS) * CACHE_INTERVAL_TICKS;
        if (cachedNaturalTicks == null) {
            cachedNaturalTicks = new long[entries.length];
            cachedNaturalTemperatures = new double[entries.length];
            Arrays.fill(cachedNaturalTicks, Long.MIN_VALUE);
        }
        if (cachedNaturalTicks[index] != boundary) {
            naturalPosition.set(
                    SectionPos.sectionToBlockCoord(sectionX) + 8,
                    SectionPos.sectionToBlockCoord(sectionY) + 8,
                    SectionPos.sectionToBlockCoord(sectionZ) + 8);
            double natural = WorldTemperature.naturalAir(level, naturalPosition);
            if (cachedNaturalTicks[index] == Long.MIN_VALUE
                    || natural != cachedNaturalTemperatures[index]) {
                if (materialEntries[index] != null) markMaterialChanged(index);
                cachedNaturalTemperatures[index] = natural;
            }
            cachedNaturalTicks[index] = boundary;
        }
        return cachedNaturalTemperatures[index];
    }

    private int index(int sectionY) {
        int index = sectionY - minimumSectionY;
        if (index < 0 || index >= entries.length) {
            throw new IllegalArgumentException("sectionY is outside the owning chunk");
        }
        return index;
    }

    private static SectionEntry fromScratch(
            long sampleTick,
            double naturalTemperatureC,
            long brickMask,
            int exactNodes,
            CaptureScratch scratch) {
        if (brickMask == 0) return null;
        int means = Long.bitCount(brickMask);
        // Four residuals per long, plus one long block mask per exact node. Object overhead
        // and the byte counts are not part of this existing numeric payload limit.
        boolean exact =
                8 * ((means + exactNodes + 3) / 4) + 8 * exactNodes <= MAX_AIR_PAYLOAD_BYTES;
        short[] residuals = new short[means + (exact ? exactNodes : 0)];
        long[] masks = new long[exact ? exactNodes : 0];
        byte[] counts = new byte[means];
        int residualIndex = 0, brickRank = 0, nodeMaskIndex = 0;
        for (int brick = 0; brick < 64; brick++) {
            if ((brickMask & 1L << brick) == 0) continue;
            residuals[residualIndex++] = scratch.means[brick];
            int count = exact ? Byte.toUnsignedInt(scratch.counts[brick]) : 0;
            counts[brickRank++] = (byte) count;
            for (int node = 0; node < count; node++) {
                masks[nodeMaskIndex++] = scratch.nodeMasks[brick * 64 + node];
                residuals[residualIndex++] = scratch.nodeResiduals[brick * 64 + node];
            }
        }
        return new SectionEntry(
                sampleTick, naturalTemperatureC, brickMask, counts, pack(residuals), masks);
    }

    /** Only real captures rebase retained Air; serializing an unchanged checkpoint does not. */
    public double captureNatural(int sectionY, long tick, double naturalC) {
        int index = index(sectionY);
        if (Double.isFinite(naturalC)) {
            if (cachedNaturalTicks == null) {
                cachedNaturalTicks = new long[entries.length];
                cachedNaturalTemperatures = new double[entries.length];
                Arrays.fill(cachedNaturalTicks, Long.MIN_VALUE);
            }
            cachedNaturalTemperatures[index] = naturalC;
            cachedNaturalTicks[index] = Math.floorDiv(tick, CACHE_INTERVAL_TICKS) * CACHE_INTERVAL_TICKS;
        }
        SectionEntry previous = entries[index];
        return previous != null && previous.savedGameTick == tick
                ? previous.savedNaturalC
                : naturalC;
    }

    private void setDecodedNatural(int sectionY, double naturalC) {
        if (!Double.isFinite(naturalC)) {
            return;
        }
        int index = index(sectionY);
        if (cachedNaturalTicks == null) {
            cachedNaturalTicks = new long[entries.length];
            cachedNaturalTemperatures = new double[entries.length];
            Arrays.fill(cachedNaturalTicks, Long.MIN_VALUE);
        }
        cachedNaturalTemperatures[index] = naturalC;
        cachedNaturalTicks[index] = Long.MIN_VALUE + 1L;
    }

    public boolean mergeAir(
            int sectionY,
            SectionEntry current,
            long sampledBricks,
            long tick,
            double naturalC,
            double rate,
            CaptureScratch scratch) {
        SectionEntry previous = entries[index(sectionY)];
        if (previous == null || (previous.brickMask & ~sampledBricks) == 0)
            return replace(sectionY, current);
        if (current == null && sampledBricks == 0) return false;
        if (previous.spatialAir != null || current != null && current.spatialAir != null) {
            if (current != null && current.spatialAir == null) return replace(sectionY, current);
            AirFieldCheckpoint merged = AirFieldCheckpoint.mergeDated(previous.spatialAir, previous.savedGameTick,
                    current == null ? null : current.spatialAir, current == null ? tick : current.savedGameTick, sampledBricks);
            return replace(sectionY, merged == null ? null : new SectionEntry(tick, naturalC, merged));
        }
        long mask = 0;
        int exactNodes = 0;
        for (int brick = 0; brick < BRICKS; brick++) {
            SectionEntry source = (sampledBricks & 1L << brick) == 0 ? previous : current;
            if (source == null || !source.hasBrick(brick)) continue;
            double factor = DormantThermalCooling.factor(source.savedGameTick, tick, rate);
            short mean =
                    quantizeResidual(source.meanTemperatureC(brick, naturalC, factor) - naturalC);
            boolean retained = Math.abs(mean) >= PRUNE_RESIDUAL;
            int count = source.exactCount(brick);
            for (int n = 0; n < count; n++) {
                short value =
                        quantizeResidual(
                                source.temperature(
                                                residualAt(
                                                        source.residuals,
                                                        source.residualOffsets[brick] + 1 + n),
                                                naturalC,
                                                factor)
                                        - naturalC);
                scratch.nodeResiduals[brick * 64 + n] = value;
                scratch.nodeMasks[brick * 64 + n] =
                        source.blockMasks[source.nodeMaskOffsets[brick] + n];
                retained |= Math.abs(value) >= PRUNE_RESIDUAL;
            }
            if (!retained) continue;
            mask |= 1L << brick;
            scratch.means[brick] = mean;
            scratch.counts[brick] = (byte) count;
            exactNodes += count;
        }
        return replace(sectionY, fromScratch(tick, naturalC, mask, exactNodes, scratch));
    }

    public static final class CaptureScratch {
        final long[] nodeMasks = new long[4096];
        final short[] nodeResiduals = new short[4096], means = new short[64];
        final byte[] counts = new byte[64];
    }

    /**
     * Air checkpoint ordered by set bits of brickMask. Each Brick contributes its mean residual,
     * followed by exactCounts[brickRank] node residuals and their corresponding block masks.
     * residualOffsets indexes unpacked short values; nodeMaskOffsets indexes long block masks.
     * These spatial records remain meaningful after arena slots have been recycled.
     */
    public static final class SectionEntry {
        private final AirFieldCheckpoint spatialAir;
        private final long savedGameTick, brickMask;
        private final double savedNaturalC;
        private final byte[] exactCounts;
        private final long[] residuals, blockMasks;
        private final short[] residualOffsets = new short[64], nodeMaskOffsets = new short[64];

        public SectionEntry(
                long savedGameTick,
                double savedNaturalC,
                long brickMask,
                byte[] exactCounts,
                long[] residuals,
                long[] blockMasks) {
            this.spatialAir = null;
            this.savedGameTick = Math.max(0, savedGameTick);
            this.savedNaturalC = savedNaturalC;
            this.brickMask = brickMask;
            this.exactCounts = exactCounts;
            this.residuals = residuals;
            this.blockMasks = blockMasks;
            int residualIndex = 0, nodeMaskIndex = 0, brickRank = 0;
            for (int brick = 0; brick < 64; brick++)
                if (hasBrick(brick)) {
                    residualOffsets[brick] = (short) residualIndex;
                    nodeMaskOffsets[brick] = (short) nodeMaskIndex;
                    int nodeCount = Byte.toUnsignedInt(exactCounts[brickRank++]);
                    residualIndex += 1 + nodeCount;
                    nodeMaskIndex += nodeCount;
                }
        }

        public SectionEntry(long savedGameTick, double savedNaturalC, AirFieldCheckpoint spatialAir) {
            this.savedGameTick = savedGameTick;
            this.savedNaturalC = savedNaturalC;
            this.spatialAir = spatialAir;
            this.brickMask = spatialAir.brickMask();
            this.exactCounts = new byte[0];
            this.residuals = new long[0];
            this.blockMasks = new long[0];
        }

        public AirFieldCheckpoint spatialAir() { return spatialAir; }

        public SectionEntry retain(long eligibleBricks, double naturalC, long tick, double rate,
                java.util.function.IntToDoubleFunction naturalAt) {
            if ((eligibleBricks & brickMask) == 0) return this;
            if (spatialAir != null) {
                var retained = spatialAir.retain(eligibleBricks, naturalAt, tick, rate, savedGameTick);
                return retained == spatialAir ? this : retained == null ? null
                        : new SectionEntry(savedGameTick, savedNaturalC, retained);
            }
            double factor = DormantThermalCooling.factor(savedGameTick, tick, rate);
            long retainedMask = brickMask;
            for (int brick = 0; brick < 64; brick++) {
                if ((brickMask & eligibleBricks & 1L << brick) == 0) continue;
                boolean keep = false;
                for (int node = 0; node <= exactCount(brick); node++)
                    keep |= com.teammoeg.frostedheart.content.climate.thermal.persistence.ThermalRetentionPolicy.retains(
                            temperature(residualAt(residuals, residualOffsets[brick] + node), naturalC, factor) - naturalC);
                if (!keep) retainedMask &= ~(1L << brick);
            }
            if (retainedMask == brickMask) return this;
            if (retainedMask == 0) return null;
            var scratch = new CaptureScratch();
            int nodes = 0;
            for (int brick = 0; brick < 64; brick++) {
                if ((retainedMask & 1L << brick) == 0) continue;
                scratch.means[brick] = meanResidual(brick);
                int count = exactCount(brick); scratch.counts[brick] = (byte) count; nodes += count;
                for (int node = 0; node < count; node++) {
                    scratch.nodeResiduals[brick * 64 + node] = residualAt(residuals, residualOffsets[brick] + 1 + node);
                    scratch.nodeMasks[brick * 64 + node] = blockMasks[nodeMaskOffsets[brick] + node];
                }
            }
            return fromScratch(savedGameTick, savedNaturalC, retainedMask, nodes, scratch);
        }

        /** Immutable restored payload retained by either its chunk checkpoint or an input cut. */
        public void recordBacking(AirBackingMeter meter) {
            meter.bytes(64L);
            meter.array(exactCounts); meter.array(residuals); meter.array(blockMasks);
            meter.array(residualOffsets); meter.array(nodeMaskOffsets);
            if (spatialAir != null) spatialAir.recordBacking(meter);
        }

        private static SectionEntry decode(CompoundTag tag) {
            if (tag.contains("air", Tag.TAG_COMPOUND)) {
                AirFieldCheckpoint air = AirFieldCheckpoint.decode(tag.getCompound("air"));
                return air == null || air.brickMask() == 0 ? null : new SectionEntry(tag.getLong("tick"), tag.getDouble("natural"), air);
            }
            long bricks = tag.getLong("bricks");
            byte[] counts = tag.getByteArray("counts");
            long[] values = tag.getLongArray("residuals"), masks = tag.getLongArray("blocks");
            if (bricks == 0 || counts.length != Long.bitCount(bricks)) return null;
            int exact = 0;
            for (byte count : counts) {
                int n = Byte.toUnsignedInt(count);
                if (n > 64) return null;
                exact += n;
            }
            if (masks.length != exact
                    || values.length != (counts.length + exact + 3) / 4
                    || 8 * (values.length + masks.length) > MAX_AIR_PAYLOAD_BYTES) return null;
            int at = 0;
            for (byte count : counts) {
                long seen = 0;
                for (int n = 0; n < Byte.toUnsignedInt(count); n++) {
                    long m = masks[at++];
                    if (m == 0 || (seen & m) != 0) return null;
                    seen |= m;
                }
            }
            return new SectionEntry(
                    tag.getLong("tick"), tag.getDouble("natural"), bricks, counts, values, masks);
        }

        private CompoundTag encode(int sectionY) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("y", sectionY);
            tag.putLong("tick", savedGameTick);
            tag.putDouble("natural", savedNaturalC);
            tag.putLong("bricks", brickMask);
            if (spatialAir != null) {
                tag.put("air", spatialAir.encode());
                return tag;
            }
            tag.putByteArray("counts", exactCounts);
            tag.putLongArray("residuals", residuals);
            tag.putLongArray("blocks", blockMasks);
            return tag;
        }

        public long brickMask() { return brickMask; }
        public long savedGameTick() { return savedGameTick; }

        public boolean hasBrick(int brick) {
            return (brickMask & 1L << brick) != 0;
        }

        private int exactCount(int brick) {
            return Byte.toUnsignedInt(exactCounts[Long.bitCount(brickMask & lowerBits(brick))]);
        }

        private short meanResidual(int brick) {
            return residualAt(residuals, residualOffsets[brick]);
        }

        private int maxAbsResidual() {
            int maxAbs = 0;
            if (spatialAir != null) {
                for (int brick = 0; brick < BRICKS; brick++) {
                    if ((brickMask & (1L << brick)) == 0L) {
                        continue;
                    }
                    double meanC = spatialAir.meanC(brick);
                    if (Double.isFinite(meanC)) {
                        int abs = Math.abs((int) quantizeResidual(meanC - savedNaturalC));
                        if (abs > maxAbs) {
                            maxAbs = abs;
                        }
                    }
                }
                return maxAbs;
            }
            for (int brick = 0; brick < BRICKS; brick++) {
                if ((brickMask & (1L << brick)) == 0L) {
                    continue;
                }
                int abs = Math.abs((int) meanResidual(brick));
                if (abs > maxAbs) {
                    maxAbs = abs;
                }
            }
            return maxAbs;
        }

        public double meanTemperatureC(int brick, double natural, double factor) {
            if (spatialAir != null) return DormantThermalCooling.temperature(spatialAir.meanC(brick), natural, factor);
            return temperature(meanResidual(brick), natural, factor);
        }

        private double temperature(short residual, double natural, double factor) {
            return DormantThermalCooling.temperature(
                    savedNaturalC + residual / (double) RESIDUAL_SCALE, natural, factor);
        }

        public void fillBlockTemperatures(
                int brick, double natural, double factor, double[] target) {
            if (spatialAir != null) {
                for (int block = 0; block < 64; block++) {
                    double savedC = spatialAir.blockCenterC(brick, block);
                    target[block] = Double.isFinite(savedC) ? DormantThermalCooling.temperature(savedC, natural, factor) : natural;
                }
                return;
            }
            Arrays.fill(target, 0, 64, meanTemperatureC(brick, natural, factor));
            int count = exactCount(brick),
                    offset = residualOffsets[brick] + 1,
                    masks = nodeMaskOffsets[brick];
            for (int i = 0; i < count; i++) {
                double t = temperature(residualAt(residuals, offset + i), natural, factor);
                long mask = blockMasks[masks + i];
                while (mask != 0) {
                    int b = Long.numberOfTrailingZeros(mask);
                    mask &= mask - 1;
                    target[b] = t;
                }
            }
        }

        public short warmestResidual(int brick) {
            if (spatialAir != null) {
                double warmestC = Double.NEGATIVE_INFINITY;
                for (int block = 0; block < 64; block++) {
                    double temperatureC = spatialAir.blockCenterC(brick, block);
                    if (Double.isFinite(temperatureC)) warmestC = Math.max(warmestC, temperatureC);
                }
                return quantizeResidual(warmestC - savedNaturalC);
            }
            int n = exactCount(brick);
            short warmest = n == 0 ? meanResidual(brick) : Short.MIN_VALUE;
            for (int i = 0; i < n; i++)
                warmest =
                        (short)
                                Math.max(
                                        warmest,
                                        residualAt(residuals, residualOffsets[brick] + 1 + i));
            return warmest;
        }

        private static boolean contentEquals(SectionEntry a, SectionEntry b) {
            return a == b
                    || a != null
                            && b != null
                            && a.savedGameTick == b.savedGameTick
                            && a.savedNaturalC == b.savedNaturalC
                            && a.brickMask == b.brickMask
                            && a.spatialAir == b.spatialAir
                            && Arrays.equals(a.exactCounts, b.exactCounts)
                            && Arrays.equals(a.residuals, b.residuals)
                            && Arrays.equals(a.blockMasks, b.blockMasks);
        }
    }

    private static long[] pack(short[] values) {
        long[] result = new long[(values.length + 3) / 4];
        for (int i = 0; i < values.length; i++) putResidual(result, i, values[i]);
        return result;
    }

    private static short quantizeResidual(double residualC) {
        if (!Double.isFinite(residualC)) {
            throw new IllegalArgumentException("temperature residual must be finite");
        }
        return (short)
                Math.max(
                        Short.MIN_VALUE,
                        Math.min(Short.MAX_VALUE, Math.round(residualC * RESIDUAL_SCALE)));
    }

    private static long lowerBits(int bit) {
        return bit == 0 ? 0L : -1L >>> (Long.SIZE - bit);
    }

    private static short residualAt(long[] packed, int index) {
        return (short) (packed[index >>> 2] >>> ((index & 3) << 4));
    }

    private static void putResidual(long[] packed, int index, short value) {
        packed[index >>> 2] |= ((long) value & 0xffffL) << ((index & 3) << 4);
    }
}
