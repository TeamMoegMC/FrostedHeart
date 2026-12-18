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

package com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft;

import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import java.util.Arrays;
import java.util.LinkedHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Block;

/** Finite, signed, unconsumed energy in world coordinates. Contains no live solver addresses. */
public final class PendingHeatCheckpoint {
    public static final PendingHeatCheckpoint EMPTY = new PendingHeatCheckpoint(
            new long[0], new long[0], new long[0], new double[0], new byte[0], new int[0], Long.MAX_VALUE);

    private final long[] positions;
    private final long[] fromTicks;
    private final long[] toTicks;
    private final double[] joules;
    private final byte[] faces;
    private final int[] materialStateIds;
    private final long referenceTick;

    private PendingHeatCheckpoint(
            long[] positions,
            long[] fromTicks,
            long[] toTicks,
            double[] joules,
            byte[] faces,
            int[] materialStateIds,
            long referenceTick) {
        this.positions = positions;
        this.fromTicks = fromTicks;
        this.toTicks = toTicks;
        this.joules = joules;
        this.faces = faces;
        this.materialStateIds = materialStateIds;
        this.referenceTick = referenceTick;
    }

    public int size() {
        return positions.length;
    }

    public boolean empty() {
        return positions.length == 0;
    }

    public static PendingHeatCheckpoint merge(
            PendingHeatCheckpoint first, PendingHeatCheckpoint second) {
        boolean firstEmpty = first == null || first.empty();
        boolean secondEmpty = second == null || second.empty();
        if (firstEmpty) {
            return secondEmpty ? EMPTY : second;
        }
        if (secondEmpty) {
            return first;
        }
        Builder builder = new Builder(first.size() + second.size());
        appendClampedToReference(builder, first);
        appendClampedToReference(builder, second);
        long ref;
        if (first.referenceTick == Long.MAX_VALUE || second.referenceTick == Long.MAX_VALUE) {
            ref = Long.MAX_VALUE;
        } else {
            ref = Math.max(first.referenceTick, second.referenceTick);
        }
        return builder.build(ref);
    }

    private static void appendClampedToReference(Builder builder, PendingHeatCheckpoint source) {
        long sourceRef = source.referenceTick;
        for (int index = 0; index < source.size(); index++) {
            long from = source.fromTicks[index];
            long to = source.toTicks[index];
            if (sourceRef != Long.MAX_VALUE) {
                long middle = from + (to - from) / 2L;
                if (middle > sourceRef) {
                    from = sourceRef;
                    to = sourceRef;
                }
            }
            builder.add(
                    source.positions[index],
                    source.faces[index],
                    source.materialStateIds[index],
                    from,
                    to,
                    source.joules[index]);
        }
    }

    public long retainedBytes() {
        return positions.length == 0 ? 0L : 96L + positions.length * 37L;
    }

    public long referenceTick() {
        return referenceTick;
    }

    public long position(int index) {
        return positions[index];
    }

    public long fromTick(int index) {
        return fromTicks[index];
    }

    public long toTick(int index) {
        return toTicks[index];
    }

    public double energyJ(int index) {
        return joules[index];
    }

    public byte face(int index) {
        return faces[index];
    }

    public int materialStateId(int index) {
        return materialStateIds[index];
    }

    public boolean isAir(int index) {
        return faces[index] >= 0 || materialStateIds[index] < 0;
    }

    public double cooledEnergyJ(int index, long targetTick, double halfLifeSeconds) {
        double rate = DormantThermalCooling.rate(halfLifeSeconds);
        long middle = fromTicks[index] + (toTicks[index] - fromTicks[index]) / 2L;
        return joules[index] * DormantThermalCooling.factor(Math.min(middle, referenceTick), targetTick, rate);
    }

    public CompoundTag encode() {
        CompoundTag tag = new CompoundTag();
        if (referenceTick != Long.MAX_VALUE) {
            tag.putLong("reference_tick", referenceTick);
        }
        int size = positions.length;
        long[] encodedEnergy = new long[size];
        int[] states = new int[size];
        LinkedHashMap<Integer, Integer> paletteIndexes = new LinkedHashMap<>();
        ListTag palette = new ListTag();
        for (int index = 0; index < size; index++) {
            encodedEnergy[index] = Double.doubleToRawLongBits(joules[index]);
            int stateId = materialStateIds[index];
            states[index] = -1;
            if (!isAir(index) && stateId >= 0) {
                Integer selected = paletteIndexes.get(stateId);
                if (selected == null) {
                    selected = paletteIndexes.size();
                    paletteIndexes.put(stateId, selected);
                    palette.add(NbtUtils.writeBlockState(Block.BLOCK_STATE_REGISTRY.byId(stateId)));
                }
                states[index] = selected;
            }
        }
        tag.putLongArray("positions", positions.clone());
        tag.putLongArray("from", fromTicks.clone());
        tag.putLongArray("to", toTicks.clone());
        tag.putLongArray("joules", encodedEnergy);
        tag.putByteArray("faces", faces.clone());
        tag.putIntArray("states", states);
        tag.put("palette", palette);
        return tag;
    }

    public static PendingHeatCheckpoint decode(CompoundTag tag) {
        long[] positions = tag.getLongArray("positions");
        long[] from = tag.getLongArray("from");
        long[] to = tag.getLongArray("to");
        long[] energy = tag.getLongArray("joules");
        byte[] faces = tag.getByteArray("faces");
        int[] states = tag.getIntArray("states");
        int size = positions.length;
        if (size == 0 || from.length != size || to.length != size
                || energy.length != size || faces.length != size || states.length != size) {
            return EMPTY;
        }
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        int[] stateIds = new int[palette.size()];
        for (int index = 0; index < stateIds.length; index++) {
            stateIds[index] = Block.getId(
                    NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(index)));
        }
        Builder builder = new Builder(size);
        for (int index = 0; index < size; index++) {
            double value = Double.longBitsToDouble(energy[index]);
            if (!Double.isFinite(value) || value == 0.0D || from[index] < 0L || to[index] < from[index]
                    || faces[index] < -1 || faces[index] >= 12) {
                continue;
            }
            int state = states[index] >= 0 && states[index] < stateIds.length ? stateIds[states[index]] : -1;
            builder.add(positions[index], faces[index], state, from[index], to[index], value);
        }
        long ref = tag.contains("reference_tick") ? tag.getLong("reference_tick") : Long.MAX_VALUE;
        return builder.build(ref);
    }

    public static final class Builder {
        private long[] positions;
        private long[] fromTicks;
        private long[] toTicks;
        private double[] joules;
        private byte[] faces;
        private int[] materialStateIds;
        private int count;

        public Builder(int initialCapacity) {
            int cap = Math.max(4, initialCapacity);
            positions = new long[cap];
            fromTicks = new long[cap];
            toTicks = new long[cap];
            joules = new double[cap];
            faces = new byte[cap];
            materialStateIds = new int[cap];
        }

        public void add(long position, byte face, int materialStateId, long fromTick, long toTick, double energyJ) {
            if (!Double.isFinite(energyJ) || energyJ == 0.0D) {
                return;
            }
            if (count == positions.length) {
                int next = positions.length * 2;
                positions = Arrays.copyOf(positions, next);
                fromTicks = Arrays.copyOf(fromTicks, next);
                toTicks = Arrays.copyOf(toTicks, next);
                joules = Arrays.copyOf(joules, next);
                faces = Arrays.copyOf(faces, next);
                materialStateIds = Arrays.copyOf(materialStateIds, next);
            }
            positions[count] = position;
            faces[count] = face;
            materialStateIds[count] = materialStateId;
            fromTicks[count] = fromTick;
            toTicks[count] = Math.max(fromTick, toTick);
            joules[count] = energyJ;
            count++;
        }

        public PendingHeatCheckpoint build(long referenceTick) {
            if (count == 0) {
                return EMPTY;
            }
            return new PendingHeatCheckpoint(
                    Arrays.copyOf(positions, count),
                    Arrays.copyOf(fromTicks, count),
                    Arrays.copyOf(toTicks, count),
                    Arrays.copyOf(joules, count),
                    Arrays.copyOf(faces, count),
                    Arrays.copyOf(materialStateIds, count),
                    referenceTick);
        }
    }
}
