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

import com.teammoeg.frostedheart.content.climate.thermal.mesh.AirBackingMeter;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialBoundaryRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.ThermalRetentionPolicy;
import com.teammoeg.frostedheart.content.climate.thermal.profile.ThermalSignatureTable;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import org.apache.commons.lang3.ArrayUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;

/**
 * Exact material energy checkpoints, sorted by Page-local block index (x | z << 4 | y << 8).
 * Energy is in joules; paletteIndexes selects the BlockState and shared law for each record.
 * savedTicks is allocated only when record times differ from the common savedTick.
 * Editor copies shared arrays before mutation; Air residual packing is a separate format.
 */
public final class MaterialSectionState {
    public static final byte CAUSE_NONE = 0;
    public static final byte CAUSE_REPLACE = 1;
    public static final byte CAUSE_MASS_CHANGE = 2;
    public static final byte CAUSE_THERMAL_TRANSITION = 3;
    public static final byte CAUSE_GAMEPLAY_TRANSITION = 4;

    private final short[] positions;
    private final double[] enthalpiesJ;
    private final byte[] branches;
    private final int[] paletteIndexes;
    private final int[] stateIds;
    private final MaterialThermalLaw[] laws;
    private final long brickMask;
    private final long savedTick;
    private long[] savedTicks;

    private MaterialSectionState(
            short[] positions,
            double[] enthalpiesJ,
            byte[] branches,
            int[] paletteIndexes,
            int[] stateIds,
            MaterialThermalLaw[] laws,
            long savedTick,
            long[] savedTicks) {
        this.positions = positions;
        this.enthalpiesJ = enthalpiesJ;
        this.branches = branches;
        this.paletteIndexes = paletteIndexes;
        this.stateIds = stateIds;
        this.laws = laws;
        this.savedTick = savedTick;
        this.savedTicks = savedTicks;
        long mask = 0;
        for (short position : positions) mask |= 1L << brickIndex(position);
        brickMask = mask;
    }

    public int size() {
        return positions.length;
    }

    public void recordBacking(AirBackingMeter meter) {
        meter.bytes(80L + 128L * laws.length);
        meter.array(positions); meter.array(enthalpiesJ); meter.array(branches);
        meter.array(paletteIndexes); meter.array(stateIds); meter.array(laws); meter.array(savedTicks);
    }

    public int position(int index) {
        return Short.toUnsignedInt(positions[index]);
    }

    public double enthalpyJ(int index) {
        return enthalpiesJ[index];
    }

    public byte branch(int index) {
        return branches[index];
    }

    public long savedTick(int index) {
        return savedTicks == null ? savedTick : savedTicks[index];
    }

    public int stateId(int index) {
        return stateIds[paletteIndexes[index]];
    }

    public MaterialThermalLaw law(int index) {
        return laws[paletteIndexes[index]];
    }

    public int find(int position) {
        return Arrays.binarySearch(positions, (short) position);
    }

    public double temperatureC(int index) {
        return law(index).temperatureC(enthalpiesJ[index], branches[index]);
    }

    public long brickMask() {
        return brickMask;
    }

    public long wakeBrickMask() {
        long mask = 0L;
        for (int i = 0; i < positions.length; i++) {
            if (branches[i] == MaterialThermalLaw.HEATING) {
                int local = Short.toUnsignedInt(positions[i]);
                int brick = (local & 15) >>> 2 | ((local >>> 4 & 15) >>> 2) << 2 | ((local >>> 8) >>> 2) << 4;
                mask |= 1L << brick;
            }
        }
        return mask;
    }

    /** A bounded scan records removals; publication copies survivors once and preserves their clocks. */
    public final class Retirement {
        private final long eligibleBricks, tick;
        private final double naturalC, sensibleRate, phaseRate;
        private final MinecraftThermalProfiles.Snapshot profiles;
        /** Natural temperature of each Page block, when bodies are measured against their own block. */
        private final java.util.function.IntToDoubleFunction naturalAt;
        private final long[] removed = new long[64];
        private final MaterialSample sample = new MaterialSample();
        private int cursor, removedCount;
        private long projectedSensibleTick = Long.MIN_VALUE;
        private long projectedPhaseTick = Long.MIN_VALUE;
        private double sensibleFraction;
        private double phaseFraction;

        public Retirement(long eligibleBricks, long tick, double naturalC, double rate) {
            this(eligibleBricks, tick, naturalC, rate, rate, null, null);
        }

        public Retirement(
                long eligibleBricks,
                long tick,
                double naturalC,
                double sensibleRate,
                double phaseRate,
                MinecraftThermalProfiles.Snapshot profiles) {
            this(eligibleBricks, tick, naturalC, sensibleRate, phaseRate, profiles, null);
        }

        private Retirement(
                long eligibleBricks,
                long tick,
                double naturalC,
                double sensibleRate,
                double phaseRate,
                MinecraftThermalProfiles.Snapshot profiles,
                java.util.function.IntToDoubleFunction naturalAt) {
            this.eligibleBricks = eligibleBricks;
            this.tick = tick;
            this.naturalC = naturalC;
            this.sensibleRate = sensibleRate;
            this.phaseRate = phaseRate;
            this.profiles = profiles;
            this.naturalAt = naturalAt;
        }

        public boolean advance(int maximumRecords) {
            int end = Math.min(size(), cursor + maximumRecords);
            for (; cursor < end; cursor++) {
                if ((eligibleBricks & 1L << brickIndex(position(cursor))) == 0) {
                    continue;
                }
                boolean phaseState = profiles != null && profiles.isDormantPhaseMaterialState(stateId(cursor));
                long saved = savedTick(cursor);
                double legRate;
                double legFraction;
                if (phaseState) {
                    if (projectedPhaseTick != saved) {
                        projectedPhaseTick = saved;
                        phaseFraction = DormantThermalCooling.fraction(saved, tick, phaseRate);
                    }
                    legRate = phaseRate;
                    legFraction = phaseFraction;
                } else {
                    if (projectedSensibleTick != saved) {
                        projectedSensibleTick = saved;
                        sensibleFraction = DormantThermalCooling.fraction(saved, tick, sensibleRate);
                    }
                    legRate = sensibleRate;
                    legFraction = sensibleFraction;
                }
                double natural = naturalAt == null ? naturalC : naturalAt.applyAsDouble(position(cursor));
                read(cursor, law(cursor), tick, natural, legRate, phaseRate, legFraction, sample);
                if (!ThermalRetentionPolicy.retains(sample.law(), sample.enthalpyJ(), sample.branch(), natural)) {
                    remove(cursor);
                }
            }
            return cursor == size();
        }

        /** Also used after verifying that a stored BlockState has really been replaced. */
        public void remove(int index) {
            long bit = 1L << (index & 63);
            if ((removed[index >>> 6] & bit) == 0) { removed[index >>> 6] |= bit; removedCount++; }
        }

        public MaterialSectionState finish() {
            if (removedCount == 0) return MaterialSectionState.this;
            int count = size() - removedCount;
            if (count == 0) return null;
            short[] nextPositions = new short[count];
            double[] nextEnergy = new double[count];
            byte[] nextBranches = new byte[count];
            int[] nextPalettes = new int[count];
            long[] ticks = savedTicks == null ? null : new long[count];
            for (int index = 0, next = 0; index < size(); index++) {
                if ((removed[index >>> 6] & 1L << (index & 63)) != 0) continue;
                nextPositions[next] = positions[index]; nextEnergy[next] = enthalpiesJ[index];
                nextBranches[next] = branches[index]; nextPalettes[next] = paletteIndexes[index];
                if (ticks != null) ticks[next] = savedTicks[index];
                next++;
            }
            return new MaterialSectionState(nextPositions, nextEnergy, nextBranches, nextPalettes,
                    stateIds, laws, savedTick, ticks);
        }
    }

    public MaterialSectionState retain(long eligibleBricks, long tick, double naturalC, double rate) {
        if ((brickMask & eligibleBricks) == 0) return this;
        var retirement = new Retirement(eligibleBricks, tick, naturalC, rate);
        retirement.advance(size());
        return retirement.finish();
    }

    /** Capture-time filter, without cooling: keeps bodies that depart from their own block's natural temperature. */
    public MaterialSectionState retain(long eligibleBricks, long tick, java.util.function.IntToDoubleFunction naturalAt) {
        if ((brickMask & eligibleBricks) == 0) return this;
        return retain(eligibleBricks, tick, naturalAt, 0);
    }

    /** Filter sleeping bodies using the natural background at their own coordinates and their original ages. */
    public MaterialSectionState retain(long eligibleBricks, long tick, java.util.function.IntToDoubleFunction naturalAt, double rate) {
        var retirement = new Retirement(eligibleBricks, tick, Double.NaN, rate, rate, null, naturalAt);
        retirement.advance(size());
        return retirement.finish();
    }

    public static boolean contentEquals(MaterialSectionState first, MaterialSectionState second) {
        return first == second
                || first != null
                        && second != null
                        && Arrays.equals(first.positions, second.positions)
                        && Arrays.equals(first.enthalpiesJ, second.enthalpiesJ)
                        && Arrays.equals(first.branches, second.branches)
                        && Arrays.equals(first.paletteIndexes, second.paletteIndexes)
                        && Arrays.equals(first.stateIds, second.stateIds)
                        && Arrays.equals(first.laws, second.laws)
                        && first.savedTick == second.savedTick
                        && Arrays.equals(first.savedTicks, second.savedTicks);
    }

    /** Same positions, so editing data/palettes does not rescan the Section's Brick mask. */
    private MaterialSectionState(
            MaterialSectionState previous,
            double[] energies,
            byte[] branches,
            int[] indexes,
            int[] states,
            MaterialThermalLaw[] laws) {
        positions = previous.positions;
        brickMask = previous.brickMask;
        enthalpiesJ = energies;
        this.branches = branches;
        paletteIndexes = indexes;
        stateIds = states;
        this.laws = laws;
        savedTick = previous.savedTick;
        savedTicks = previous.savedTicks;
    }

    /** Main-thread edits copy once after a snapshot is shared; removals compact only when publishing. */
    public static final class Editor {
        private MaterialSectionState state;
        private boolean shared = true;
        private int size;
        private int[] references;
        private MaterialSample changeSample;

        public Editor(MaterialSectionState initial) {
            state = initial;
            size = initial == null ? 0 : initial.size();
        }

        public int find(int position) {
            int index = state == null ? -1 : state.find(position);
            return index < 0 || state.paletteIndexes[index] < 0 ? -1 : index;
        }

        public boolean isEmpty() {
            return size == 0;
        }

        public DormantChunkThermalState.MaterialRead read(
                int position, int stateId, MaterialSample out) {
            int index = find(position);
            if (index < 0) return DormantChunkThermalState.MaterialRead.MISSING;
            if (state.stateId(index) != stateId)
                return DormantChunkThermalState.MaterialRead.MISMATCH;
            state.readCheckpoint(index, out);
            return DormantChunkThermalState.MaterialRead.MATCH;
        }

        public int readCheckpoint(int position, MaterialSample out) {
            int index = find(position);
            if (index < 0) {
                return -1;
            }
            state.readCheckpoint(index, out);
            return state.stateId(index);
        }

        public MaterialSectionState snapshot() {
            if (state == null) return null;
            if (size != state.size()) {
                short[] positions = new short[size];
                double[] energies = new double[size];
                byte[] branches = new byte[size];
                int[] indexes = new int[size];
                long[] ticks = state.savedTicks == null ? null : new long[size];
                for (int i = 0, next = 0; i < state.size(); i++) {
                    if (state.paletteIndexes[i] < 0) continue;
                    positions[next] = state.positions[i];
                    energies[next] = state.enthalpiesJ[i];
                    branches[next] = state.branches[i];
                    indexes[next] = state.paletteIndexes[i];
                    if (ticks != null) ticks[next] = state.savedTick(i);
                    next++;
                }
                state =
                        new MaterialSectionState(
                                positions,
                                energies,
                                branches,
                                indexes,
                                state.stateIds,
                                state.laws,
                                state.savedTick,
                                ticks);
            }
            shared = true;
            return state;
        }

        public boolean applyChange(
                int position,
                int stateId,
                MaterialThermalLaw nextLaw,
                byte cause,
                double naturalC,
                long tick,
                double coolingRate,
                double coolingNaturalC) {
            return applyChange(
                    position,
                    stateId,
                    nextLaw,
                    cause,
                    naturalC,
                    tick,
                    coolingRate,
                    coolingRate,
                    coolingNaturalC);
        }

        public boolean applyChange(
                int position,
                int stateId,
                MaterialThermalLaw nextLaw,
                byte cause,
                double naturalC,
                long tick,
                double sensibleCoolingRate,
                double phaseCoolingRate,
                double coolingNaturalC) {
            int index = find(position);
            if (index < 0) return false;
            if (nextLaw == null) return removeAt(index);
            double energy = state.enthalpiesJ[index];
            byte branch = state.branches[index];
            if (cause != CAUSE_REPLACE && (sensibleCoolingRate > 0.0D || phaseCoolingRate > 0.0D)) {
                if (changeSample == null) changeSample = new MaterialSample();
                state.readCheckpoint(index, changeSample);
                double sensibleFraction = DormantThermalCooling.fraction(
                        changeSample.sampleTick(), tick, sensibleCoolingRate);
                DormantThermalCooling.project(
                        changeSample, tick, coolingNaturalC, sensibleCoolingRate, phaseCoolingRate, sensibleFraction);
                energy = changeSample.enthalpyJ();
                branch = changeSample.branch();
            }
            boolean lawChanged = !state.law(index).equals(nextLaw);
            if (cause == CAUSE_REPLACE) {
                energy = nextLaw.enthalpyAtTemperature(naturalC);
            } else if (cause == CAUSE_MASS_CHANGE || (cause == 0 && lawChanged)) {
                energy = state.law(index).afterMassChange(energy, nextLaw, naturalC);
            } else if (cause == CAUSE_GAMEPLAY_TRANSITION) {
                energy =
                        nextLaw.enthalpyAtTemperature(
                                state.law(index).temperatureC(energy, branch));
            }
            byte nextBranch = (cause == 0 && !lawChanged) ? branch : 0;
            return updateAt(index, stateId, nextLaw, energy, nextBranch, tick);
        }

        public boolean update(
                int position,
                int stateId,
                MaterialThermalLaw law,
                double energy,
                byte branch,
                long tick) {
            int index = find(position);
            return index >= 0 && updateAt(index, stateId, law, energy, branch, tick);
        }

        private boolean updateAt(
                int index,
                int stateId,
                MaterialThermalLaw law,
                double energy,
                byte branch,
                long tick) {
            if (state.stateId(index) == stateId
                    && state.law(index).equals(law)
                    && Double.doubleToLongBits(state.enthalpiesJ[index])
                            == Double.doubleToLongBits(energy)
                    && state.branches[index] == branch
                    && state.savedTick(index) == tick) return false;
            writable();
            int palette = 0;
            while (palette < references.length
                    && (state.stateIds[palette] != stateId || !law.equals(state.laws[palette])))
                palette++;
            references[state.paletteIndexes[index]]--;
            if (palette == references.length) {
                palette = 0;
                while (palette < references.length && references[palette] != 0) palette++;
                if (palette == references.length) {
                    references = Arrays.copyOf(references, palette + 1);
                    state =
                            new MaterialSectionState(
                                    state,
                                    state.enthalpiesJ,
                                    state.branches,
                                    state.paletteIndexes,
                                    Arrays.copyOf(state.stateIds, palette + 1),
                                    Arrays.copyOf(state.laws, palette + 1));
                }
                state.stateIds[palette] = stateId;
                state.laws[palette] = law;
            }
            references[palette]++;
            state.paletteIndexes[index] = palette;
            state.enthalpiesJ[index] = energy;
            state.branches[index] = branch;
            if (state.savedTicks == null && tick != state.savedTick) {
                state.savedTicks = new long[state.size()];
                Arrays.fill(state.savedTicks, state.savedTick);
            }
            if (state.savedTicks != null) state.savedTicks[index] = tick;
            return true;
        }

        public boolean remove(int position) {
            int index = find(position);
            return index >= 0 && removeAt(index);
        }

        private boolean removeAt(int index) {
            if (size == 1) {
                state = null;
                size = 0;
                references = null;
                return true;
            }
            writable();
            references[state.paletteIndexes[index]]--;
            state.paletteIndexes[index] = -1;
            size--;
            return true;
        }

        private void writable() {
            if (shared) {
                state =
                        new MaterialSectionState(
                                state,
                                state.enthalpiesJ.clone(),
                                state.branches.clone(),
                                state.paletteIndexes.clone(),
                                state.stateIds.clone(),
                                state.laws.clone());
                if (state.savedTicks != null) state.savedTicks = state.savedTicks.clone();
                shared = false;
            }
            if (references == null) {
                references = new int[state.stateIds.length];
                for (int palette : state.paletteIndexes) if (palette >= 0) references[palette]++;
            }
        }
    }

    private BitSet referencedPalettes() {
        BitSet used = new BitSet(stateIds.length);
        for (int palette : paletteIndexes) used.set(palette);
        return used;
    }

    /** Insert one untracked body in position order, reusing the snapshot's material palette when possible. */
    public static MaterialSectionState startPhase(MaterialSectionState previous, int position, int stateId,
            MaterialThermalLaw law, double energyJ, byte branch, long tick) {
        if (previous == null) {
            return new MaterialSectionState(new short[]{(short) position}, new double[]{energyJ},
                    new byte[]{branch}, new int[]{0}, new int[]{stateId}, new MaterialThermalLaw[]{law}, tick, null);
        }
        int found = previous.find(position);
        if (found >= 0) return previous;
        int insert = ~found;
        int[] states = previous.stateIds;
        MaterialThermalLaw[] laws = previous.laws;
        int palette = 0;
        while (palette < states.length && (states[palette] != stateId || !law.equals(laws[palette]))) palette++;
        if (palette == states.length) {
            states = ArrayUtils.add(states, stateId);
            laws = ArrayUtils.add(laws, law);
        }
        long[] ticks = previous.savedTicks;
        if (ticks != null) ticks = ArrayUtils.insert(insert, ticks, tick);
        else if (tick != previous.savedTick) {
            ticks = new long[previous.size() + 1];
            Arrays.fill(ticks, previous.savedTick);
            ticks[insert] = tick;
        }
        return new MaterialSectionState(ArrayUtils.insert(insert, previous.positions, (short) position),
                ArrayUtils.insert(insert, previous.enthalpiesJ, energyJ), ArrayUtils.insert(insert, previous.branches, branch),
                ArrayUtils.insert(insert, previous.paletteIndexes, palette), states, laws, previous.savedTick, ticks);
    }

    /** Replace only sampled Bricks; untouched dormant material remains owned by the chunk. */
    public static MaterialSectionState merge(
            MaterialSectionState previous, MaterialSectionState current, long sampledBricks) {
        if (previous == null) return current;
        int retained = 0;
        for (short position : previous.positions)
            if ((sampledBricks & 1L << brickIndex(position)) == 0) retained++;
        if (retained == 0) return current;
        int count = retained + (current == null ? 0 : current.size());
        short[] positions = new short[count];
        double[] energy = new double[count];
        byte[] branches = new byte[count];
        int[] indexes = new int[count];
        long[] ticks = null;
        long firstTick = previous.savedTick(0);
        LinkedHashMap<PaletteKey, Integer> palette = new LinkedHashMap<>();
        int oldIndex = 0, newIndex = 0;
        for (int index = 0; index < count; index++) {
            while (oldIndex < previous.size()
                    && (sampledBricks & 1L << brickIndex(previous.positions[oldIndex])) != 0)
                oldIndex++;
            boolean takeOld =
                    oldIndex < previous.size()
                            && (current == null
                                    || newIndex == current.size()
                                    || previous.positions[oldIndex] < current.positions[newIndex]);
            MaterialSectionState source = takeOld ? previous : current;
            int sourceIndex = takeOld ? oldIndex++ : newIndex++;
            positions[index] = source.positions[sourceIndex];
            energy[index] = source.enthalpiesJ[sourceIndex];
            branches[index] = source.branches[sourceIndex];
            long tick = source.savedTick(sourceIndex);
            if (index == 0) firstTick = tick;
            if (ticks == null && tick != firstTick) {
                ticks = new long[count];
                Arrays.fill(ticks, 0, index, firstTick);
            }
            if (ticks != null) ticks[index] = tick;
            PaletteKey key = new PaletteKey(source.stateId(sourceIndex), source.law(sourceIndex));
            indexes[index] = palette.computeIfAbsent(key, ignored -> palette.size());
        }
        int[] states = new int[palette.size()];
        MaterialThermalLaw[] laws = new MaterialThermalLaw[palette.size()];
        for (var entry : palette.entrySet()) {
            states[entry.getValue()] = entry.getKey().stateId;
            laws[entry.getValue()] = entry.getKey().law;
        }
        return new MaterialSectionState(
                positions, energy, branches, indexes, states, laws, firstTick, ticks);
    }

    private record PaletteKey(int stateId, MaterialThermalLaw law) {}

    private static int brickIndex(int position) {
        return (position & 15) >>> 2
                | (position >>> 4 & 15) >>> 2 << 2
                | (position >>> 8 & 15) >>> 2 << 4;
    }

    private void readCheckpoint(int index, MaterialSample out) {
        var law = law(index);
        double energy = enthalpiesJ[index];
        byte branch = branches[index];
        // Old climate shifts could leave a sensible checkpoint past its transition threshold.
        if (branch == MaterialThermalLaw.SENSIBLE && (law.heating() != null || law.cooling() != null))
            branch = law.initialBranch(law.temperatureC(energy, branch));
        out.setStored(energy, law, branch, savedTick(index));
    }

    public void read(
            int index,
            MaterialThermalLaw currentLaw,
            long tick,
            double naturalC,
            double coolingRate,
            MaterialSample out) {
        read(
                index,
                currentLaw,
                tick,
                naturalC,
                coolingRate,
                DormantThermalCooling.fraction(savedTick(index), tick, coolingRate),
                out);
    }

    public void read(
            int index,
            MaterialThermalLaw currentLaw,
            long tick,
            double naturalC,
            double coolingRate,
            double sensibleFraction,
            MaterialSample out) {
        read(index, currentLaw, tick, naturalC, coolingRate, coolingRate, sensibleFraction, out);
    }

    public void read(
            int index,
            MaterialThermalLaw currentLaw,
            long tick,
            double naturalC,
            double sensibleRate,
            double phaseRate,
            double sensibleFraction,
            MaterialSample out) {
        readCheckpoint(index, out);
        DormantThermalCooling.project(out, tick, naturalC, sensibleRate, phaseRate, sensibleFraction);
        adaptLaw(out, currentLaw);
    }

    /** A different saved state is usable only after its recorded transition really completed. */
    public boolean readMatchingState(int index, int currentStateId, MaterialThermalLaw currentLaw,
            long tick, double naturalC, double coolingRate, MaterialSample out) {
        return readMatchingState(index, currentStateId, currentLaw, tick, naturalC, coolingRate, coolingRate, out);
    }

    public boolean readMatchingState(
            int index,
            int currentStateId,
            MaterialThermalLaw currentLaw,
            long tick,
            double naturalC,
            double sensibleRate,
            double phaseRate,
            MaterialSample out) {
        if (stateId(index) == currentStateId) {
            read(
                    index,
                    currentLaw,
                    tick,
                    naturalC,
                    sensibleRate,
                    phaseRate,
                    DormantThermalCooling.fraction(savedTick(index), tick, sensibleRate),
                    out);
            return true;
        }
        MaterialThermalLaw storedLaw = law(index);
        double energy = enthalpyJ(index);
        byte effectiveBranch = branch(index);
        if (effectiveBranch == MaterialThermalLaw.SENSIBLE
                && (storedLaw.heating() != null || storedLaw.cooling() != null)) {
            effectiveBranch = storedLaw.initialBranch(storedLaw.temperatureC(energy, effectiveBranch));
        }
        var edge = storedLaw.transition(effectiveBranch);
        if (edge == null || !edge.complete(energy) || edge.targetStateId() != currentStateId) {
            return false;
        }
        out.setStored(
                energy,
                currentLaw,
                currentLaw.initialBranch(currentLaw.temperatureC(energy, MaterialThermalLaw.SENSIBLE)),
                savedTick(index));
        double sensibleFraction = DormantThermalCooling.fraction(out.sampleTick(), tick, sensibleRate);
        DormantThermalCooling.project(out, tick, naturalC, sensibleRate, phaseRate, sensibleFraction);
        return true;
    }

    public static void adaptLaw(MaterialSample out, MaterialThermalLaw currentLaw) {
        MaterialThermalLaw previous = out.law();
        double energy = out.enthalpyJ();
        byte branch = out.branch();
        if (!previous.equals(currentLaw)) {
            double temperature = previous.temperatureC(energy, branch);
            var oldEdge = previous.transition(branch);
            var newEdge = currentLaw.transition(branch);
            if (oldEdge != null
                    && newEdge != null
                    && oldEdge.targetStateId() == newEdge.targetStateId()) {
                energy =
                        newEdge.sourceEnthalpyJ()
                                + oldEdge.progress(energy)
                                        * (newEdge.targetEnthalpyJ() - newEdge.sourceEnthalpyJ());
            } else {
                double latentRemainder = energy - previous.enthalpyAtTemperature(temperature);
                energy = currentLaw.enthalpyAtTemperature(temperature) + latentRemainder;
                branch = MaterialThermalLaw.SENSIBLE;
            }
        }
        out.setStored(energy, currentLaw, branch, out.sampleTick());
    }

    public static final class CaptureScratch {
        final double[] enthalpies = new double[4096];
        final byte[] branches = new byte[4096];
        final int[] palettes = new int[4096];
        final long[] presence = new long[64];
        final Int2IntOpenHashMap paletteByState = new Int2IntOpenHashMap();
        final ArrayList<Integer> states = new ArrayList<>();
        final ArrayList<MaterialThermalLaw> laws = new ArrayList<>();
        final MaterialSample sample = new MaterialSample();
        private long[] recordTicks;

        public void enableMixedTicks() { if (recordTicks == null) recordTicks = new long[4096]; }
        public void clearMixedTicks() { recordTicks = null; }
    }

    public record Capture(boolean valid, long sampledBricks, MaterialSectionState state) {}

    /** Exact fixed-cell values using the same BlockState/law palette as v7 saves. */
    public static MaterialSectionState captureCells(int[] signatures, double[] enthalpiesJ, byte[] branches,
            long tick, ThermalSignatureTable table, MaterialBoundaryRegistry materials, CaptureScratch scratch) {
        return captureCells(signatures, enthalpiesJ, branches, tick, table, materials, scratch, -1L, null);
    }

    /** Captures fixed-cell materials for selected bricks, optionally filtering by ThermalRetentionPolicy. */
    public static MaterialSectionState captureCells(int[] signatures, double[] enthalpiesJ, byte[] branches,
            long tick, ThermalSignatureTable table, MaterialBoundaryRegistry materials, CaptureScratch scratch,
            long brickMask, java.util.function.IntToDoubleFunction naturalAt) {
        resetCapture(scratch);
        int count = 0;
        for (int position = 0; position < 4096; position++) {
            int brick = (position & 15) >>> 2 | ((position >>> 4 & 15) >>> 2) << 2 | ((position >>> 8) >>> 2) << 4;
            if ((brickMask & (1L << brick)) == 0L) {
                continue;
            }
            int signature = signatures[position];
            if (!table.valid(signature) || table.isAir(signature)) {
                continue;
            }
            MaterialBoundaryRegistry.Profile profile = materials.profileOrNull(table.materialProfileId(signature));
            if (profile == null) {
                continue;
            }
            MaterialThermalLaw law = profile.thermalLaw();
            if (naturalAt != null) {
                double naturalC = naturalAt.applyAsDouble(position);
                // Stored records below freezing pay latent heat, which would wake the neighbors of passive cells later.
                if (law.isPassiveCold(enthalpiesJ[position], branches[position], naturalC)
                        || !ThermalRetentionPolicy.retains(law, enthalpiesJ[position], branches[position], naturalC)) {
                    continue;
                }
            }
            int state = table.materialStateId(signature);
            int palette = scratch.paletteByState.get(state);
            if (palette < 0) {
                palette = scratch.states.size();
                scratch.paletteByState.put(state, palette);
                scratch.states.add(state);
                scratch.laws.add(law);
            }
            scratch.presence[position >>> 6] |= 1L << (position & 63);
            scratch.enthalpies[position] = enthalpiesJ[position];
            scratch.branches[position] = branches[position];
            scratch.palettes[position] = palette;
            count++;
        }
        return finishCapture(scratch, count, brickMask, tick, null).state();
    }

    /** Strips per-record ticks by unifying on the oldest saved tick (conservative, never creates free heat). */
    public MaterialSectionState stripMixedTicks() {
        if (savedTicks == null) {
            return this;
        }
        long commonTick = savedTicks.length > 0 ? savedTicks[0] : savedTick;
        for (int i = 1; i < savedTicks.length; i++) {
            if (savedTicks[i] < commonTick) {
                commonTick = savedTicks[i];
            }
        }
        return new MaterialSectionState(
                positions, enthalpiesJ, branches, paletteIndexes, stateIds, laws, commonTick, null);
    }

    /** Builds a pruned copy keeping only records whose index is marked true in {@code keep}. */
    public MaterialSectionState filterByMask(boolean[] keep) {
        int kept = 0;
        for (int i = 0; i < positions.length; i++) {
            if (keep[i]) {
                kept++;
            }
        }
        if (kept == positions.length) {
            return this;
        }
        if (kept == 0) {
            return null;
        }
        short[] nextPos = new short[kept];
        double[] nextH = new double[kept];
        byte[] nextBranches = new byte[kept];
        int[] nextPalettes = new int[kept];
        long[] nextTicks = savedTicks == null ? null : new long[kept];
        int out = 0;
        for (int i = 0; i < positions.length; i++) {
            if (!keep[i]) {
                continue;
            }
            nextPos[out] = positions[i];
            nextH[out] = enthalpiesJ[i];
            nextBranches[out] = branches[i];
            nextPalettes[out] = paletteIndexes[i];
            if (nextTicks != null) {
                nextTicks[out] = savedTicks[i];
            }
            out++;
        }
        return new MaterialSectionState(nextPos, nextH, nextBranches, nextPalettes, stateIds, laws, savedTick, nextTicks);
    }

    private static void resetCapture(CaptureScratch scratch) {
        Arrays.fill(scratch.presence, 0);
        scratch.paletteByState.clear(); scratch.paletteByState.defaultReturnValue(-1);
        scratch.states.clear(); scratch.laws.clear();
    }

    private static Capture finishCapture(CaptureScratch scratch, int count, long sampledBricks, long tick, long[] ticks) {
        if (count == 0) return new Capture(true, sampledBricks, null);
        short[] positions = new short[count];
        double[] enthalpies = new double[count];
        byte[] branches = new byte[count];
        int[] palettes = new int[count];
        long[] recordTicks = ticks == null ? null : new long[count];
        int index = 0;
        for (int word = 0; word < 64; word++) {
            long remaining = scratch.presence[word];
            while (remaining != 0) {
                int position = word * 64 + Long.numberOfTrailingZeros(remaining);
                remaining &= remaining - 1;
                positions[index] = (short) position;
                enthalpies[index] = scratch.enthalpies[position];
                branches[index] = scratch.branches[position];
                palettes[index] = scratch.palettes[position];
                if (recordTicks != null) recordTicks[index] = ticks[position];
                index++;
            }
        }
        int[] stateIds = new int[scratch.states.size()];
        for (int i = 0; i < stateIds.length; i++) stateIds[i] = scratch.states.get(i);
        return new Capture(
                true,
                sampledBricks,
                new MaterialSectionState(
                        positions,
                        enthalpies,
                        branches,
                        palettes,
                        stateIds,
                        scratch.laws.toArray(MaterialThermalLaw[]::new),
                        tick,
                        recordTicks));
    }

    CompoundTag encode() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("tick", savedTick);
        if (savedTicks != null) tag.putLongArray("ticks", savedTicks);
        byte[] encodedPositions = new byte[positions.length * 2];
        long[] energies = new long[positions.length];
        for (int index = 0; index < positions.length; index++) {
            encodedPositions[index * 2] = (byte) (positions[index] >>> 8);
            encodedPositions[index * 2 + 1] = (byte) positions[index];
            energies[index] = Double.doubleToRawLongBits(enthalpiesJ[index]);
        }
        tag.putByteArray("positions", encodedPositions);
        tag.putLongArray("enthalpy", energies);
        tag.putByteArray("branches", branches);
        BitSet used = referencedPalettes();
        int[] encodedIndexes = paletteIndexes;
        if (used.cardinality() != stateIds.length) {
            int[] remap = new int[stateIds.length];
            int next = 0;
            for (int index = used.nextSetBit(0); index >= 0; index = used.nextSetBit(index + 1))
                remap[index] = next++;
            encodedIndexes = new int[paletteIndexes.length];
            for (int index = 0; index < encodedIndexes.length; index++)
                encodedIndexes[index] = remap[paletteIndexes[index]];
        }
        tag.putIntArray("palette_indexes", encodedIndexes);
        ListTag palette = new ListTag();
        for (int index = used.nextSetBit(0); index >= 0; index = used.nextSetBit(index + 1)) {
            CompoundTag entry = new CompoundTag();
            entry.put(
                    "state",
                    NbtUtils.writeBlockState(Block.BLOCK_STATE_REGISTRY.byId(stateIds[index])));
            entry.putDouble("capacity", laws[index].capacityJPerK());
            entry.putDouble("offset", laws[index].offsetJ());
            writeEdge(entry, "heating", laws[index].heating());
            writeEdge(entry, "cooling", laws[index].cooling());
            palette.add(entry);
        }
        tag.put("palette", palette);
        return tag;
    }

    static MaterialSectionState decode(CompoundTag tag) {
        byte[] encoded = tag.getByteArray("positions"), branches = tag.getByteArray("branches");
        long[] energies = tag.getLongArray("enthalpy");
        int[] indexes = tag.getIntArray("palette_indexes");
        long tick = tag.getLong("tick");
        long[] ticks = tag.contains("ticks", Tag.TAG_LONG_ARRAY) ? tag.getLongArray("ticks") : null;
        if (energies.length == 0
                || encoded.length != energies.length * 2
                || branches.length != energies.length
                || indexes.length != energies.length
                || ticks != null && ticks.length != energies.length) return null;
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        int[] stateIds = new int[palette.size()];
        MaterialThermalLaw[] laws = new MaterialThermalLaw[palette.size()];
        for (int index = 0; index < palette.size(); index++) {
            CompoundTag entry = palette.getCompound(index);
            var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry.getCompound("state"));
            // Older saves tracked lava. Leave its law absent so only those rows are skipped below.
            if (state.is(Blocks.LAVA)) {
                continue;
            }
            stateIds[index] = Block.getId(state);
            double capacity = entry.getDouble("capacity"), offset = entry.getDouble("offset");
            if (!Double.isFinite(capacity) || capacity <= 0 || !Double.isFinite(offset)) continue;
            laws[index] =
                    new MaterialThermalLaw(
                            capacity,
                            offset,
                            readEdge(entry, "heating"),
                            readEdge(entry, "cooling"));
        }
        short[] positions = new short[energies.length];
        double[] enthalpies = new double[energies.length];
        int count = 0, previous = -1;
        for (int index = 0; index < energies.length; index++) {
            int position =
                    Byte.toUnsignedInt(encoded[index * 2]) << 8
                            | Byte.toUnsignedInt(encoded[index * 2 + 1]);
            double energy = Double.longBitsToDouble(energies[index]);
            int entry = indexes[index];
            if (position <= previous
                    || position >= 4096
                    || !Double.isFinite(energy)
                    || entry < 0
                    || entry >= laws.length
                    || laws[entry] == null) continue;
            previous = position;
            positions[count] = (short) position;
            enthalpies[count] = energy;
            branches[count] = branches[index];
            if (ticks != null) ticks[count] = ticks[index];
            indexes[count++] = entry;
        }
        return count == 0
                ? null
                : new MaterialSectionState(
                        Arrays.copyOf(positions, count),
                        Arrays.copyOf(enthalpies, count),
                        Arrays.copyOf(branches, count),
                        Arrays.copyOf(indexes, count),
                        stateIds,
                        laws,
                        tick,
                        ticks == null ? null : Arrays.copyOf(ticks, count));
    }

    private static void writeEdge(
            CompoundTag parent, String key, MaterialThermalLaw.Transition edge) {
        if (edge == null) return;
        CompoundTag tag = new CompoundTag();
        tag.put(
                "target",
                NbtUtils.writeBlockState(Block.BLOCK_STATE_REGISTRY.byId(edge.targetStateId())));
        tag.putDouble("temperature", edge.transitionTemperatureC());
        tag.putDouble("source_energy", edge.sourceEnthalpyJ());
        tag.putDouble("target_energy", edge.targetEnthalpyJ());
        parent.put(key, tag);
    }

    private static MaterialThermalLaw.Transition readEdge(CompoundTag parent, String key) {
        if (!parent.contains(key, Tag.TAG_COMPOUND)) return null;
        CompoundTag tag = parent.getCompound(key);
        double temperature = tag.getDouble("temperature"),
                source = tag.getDouble("source_energy"),
                target = tag.getDouble("target_energy");
        if (!Double.isFinite(temperature)
                || !Double.isFinite(source)
                || !Double.isFinite(target)
                || source == target) return null;
        return new MaterialThermalLaw.Transition(
                readState(tag.getCompound("target")), temperature, source, target);
    }

    private static int readState(CompoundTag state) {
        return Block.BLOCK_STATE_REGISTRY.getId(
                NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), state));
    }
}
