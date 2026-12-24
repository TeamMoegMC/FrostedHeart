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
package com.teammoeg.frostedheart.content.climate.thermal.field;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Main-thread gameplay temperature fields, composed in mode/priority/key order outside the energy solver. */
public final class ThermalAnalyticFieldIndex {
    private static final int MAX_BUCKETED_CHUNKS_PER_FIELD = 64;
    private static final Comparator<ThermalAnalyticField> ORDER =
            Comparator.comparingInt((ThermalAnalyticField field) -> field.combineMode().ordinal())
                    .thenComparingInt(ThermalAnalyticField::priority)
                    .thenComparing(ThermalAnalyticField::key);
    private final Object2ObjectOpenHashMap<ThermalFieldKey, Entry> byKey =
            new Object2ObjectOpenHashMap<>();
    private final ArrayList<Entry> fields = new ArrayList<>();
    private final Long2ObjectOpenHashMap<ArrayList<ThermalAnalyticField>> chunkBuckets =
            new Long2ObjectOpenHashMap<>();
    private final ArrayList<ThermalAnalyticField> largeFields = new ArrayList<>();
    private long revision;

    public boolean isEmpty() {
        return fields.isEmpty();
    }

    public long revision() {
        return revision;
    }

    public void collectIntersecting(
            double minX,
            double minY,
            double minZ,
            double maxX,
            double maxY,
            double maxZ,
            List<ThermalAnalyticField> out) {
        out.clear();
        if (fields.isEmpty()) {
            return;
        }
        int minChunkX = Mth.floor(minX) >> 4;
        int maxChunkX = Mth.floor(maxX) >> 4;
        int minChunkZ = Mth.floor(minZ) >> 4;
        int maxChunkZ = Mth.floor(maxZ) >> 4;
        if (minChunkX == maxChunkX && minChunkZ == maxChunkZ) {
            ArrayList<ThermalAnalyticField> bucket = chunkBuckets.get(chunkKey(minChunkX, minChunkZ));
            if (largeFields.isEmpty()) {
                if (bucket != null) {
                    for (int i = 0; i < bucket.size(); i++) {
                        ThermalAnalyticField field = bucket.get(i);
                        if (field.intersects(minX, minY, minZ, maxX, maxY, maxZ)) {
                            out.add(field);
                        }
                    }
                }
                return;
            }
            if (bucket == null) {
                for (int i = 0; i < largeFields.size(); i++) {
                    ThermalAnalyticField field = largeFields.get(i);
                    if (field.intersects(minX, minY, minZ, maxX, maxY, maxZ)) {
                        out.add(field);
                    }
                }
                return;
            }
            int bucketIndex = 0;
            int largeIndex = 0;
            while (bucketIndex < bucket.size() && largeIndex < largeFields.size()) {
                ThermalAnalyticField bucketField = bucket.get(bucketIndex);
                ThermalAnalyticField largeField = largeFields.get(largeIndex);
                ThermalAnalyticField next;
                if (ORDER.compare(bucketField, largeField) <= 0) {
                    next = bucketField;
                    bucketIndex++;
                } else {
                    next = largeField;
                    largeIndex++;
                }
                if (next.intersects(minX, minY, minZ, maxX, maxY, maxZ)) {
                    out.add(next);
                }
            }
            while (bucketIndex < bucket.size()) {
                ThermalAnalyticField field = bucket.get(bucketIndex++);
                if (field.intersects(minX, minY, minZ, maxX, maxY, maxZ)) {
                    out.add(field);
                }
            }
            while (largeIndex < largeFields.size()) {
                ThermalAnalyticField field = largeFields.get(largeIndex++);
                if (field.intersects(minX, minY, minZ, maxX, maxY, maxZ)) {
                    out.add(field);
                }
            }
            return;
        }
        for (int i = 0; i < fields.size(); i++) {
            ThermalAnalyticField field = fields.get(i).field;
            if (field.intersects(minX, minY, minZ, maxX, maxY, maxZ)) {
                out.add(field);
            }
        }
    }

    private static final class Entry {
        ThermalAnalyticField field;
        boolean seen = true;

        Entry(ThermalAnalyticField field) {
            this.field = field;
        }
    }

    public void upsert(ThermalAnalyticField field) {
        Entry entry = byKey.get(field.key());
        if (entry == null) {
            entry = new Entry(field);
            byKey.put(field.key(), entry);
        } else {
            entry.seen = true;
            if (entry.field.combineMode() == field.combineMode()
                    && entry.field.priority() == field.priority()) {
                entry.field = field;
                rebuildBuckets();
                return;
            }
            fields.remove(entry);
            entry.field = field;
        }
        int low = 0;
        int high = fields.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (ORDER.compare(fields.get(middle).field, field) < 0) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        fields.add(low, entry);
        rebuildBuckets();
    }

    public void upsertSphere(
            ThermalFieldKey key,
            int priority,
            ThermalAnalyticField.CombineMode mode,
            double x,
            double y,
            double z,
            double radius,
            double value) {
        upsertSphere(key, priority, mode, x, y, z, radius, value, 0);
    }

    /** Publishes a sphere while reusing unchanged definitions, including its center boost. */
    public void upsertSphere(
            ThermalFieldKey key, int priority, ThermalAnalyticField.CombineMode mode,
            double x, double y, double z, double radius, double value, double centerBoostC) {
        Entry entry = byKey.get(key);
        if (entry != null
                && entry.field.matches(
                        priority,
                        mode,
                        ThermalAnalyticField.Shape.SPHERE,
                        x,
                        y,
                        z,
                        radius,
                        radius,
                        radius,
                        value,
                        centerBoostC)) {
            entry.seen = true;
            return;
        }
        upsert(new ThermalAnalyticField(key, priority, mode, x, y, z, radius, value, centerBoostC));
    }

    public boolean remove(ThermalFieldKey key) {
        Entry entry = byKey.remove(key);
        if (entry != null && fields.remove(entry)) {
            rebuildBuckets();
            return true;
        }
        return false;
    }

    public void beginProviderRefresh(ResourceLocation provider) {
        for (int i = 0; i < fields.size(); i++) {
            Entry entry = fields.get(i);
            if (entry.field.key().provider().equals(provider)) {
                entry.seen = false;
            }
        }
    }

    /** Call only after completing the provider's authoritative enumeration. */
    public void endProviderRefresh(ResourceLocation provider) {
        int retained = 0;
        for (int i = 0; i < fields.size(); i++) {
            Entry entry = fields.get(i);
            if (!entry.seen && entry.field.key().provider().equals(provider)) {
                byKey.remove(entry.field.key());
            } else {
                if (retained != i) {
                    fields.set(retained, entry);
                }
                retained++;
            }
        }
        if (retained < fields.size()) {
            fields.subList(retained, fields.size()).clear();
            rebuildBuckets();
        }
    }

    public double compose(double x, double y, double z, double natural, double base) {
        int size = fields.size();
        if (size == 0) {
            return base;
        }
        if (size <= 4) {
            double result = base;
            for (int i = 0; i < size; i++) {
                result = applyField(fields.get(i).field, x, y, z, natural, result);
            }
            return result;
        }
        ArrayList<ThermalAnalyticField> bucket = chunkBuckets.get(chunkKey(Mth.floor(x) >> 4, Mth.floor(z) >> 4));
        if (largeFields.isEmpty()) {
            if (bucket == null) {
                return base;
            }
            double result = base;
            for (int i = 0; i < bucket.size(); i++) {
                result = applyField(bucket.get(i), x, y, z, natural, result);
            }
            return result;
        }
        if (bucket == null) {
            double result = base;
            for (int i = 0; i < largeFields.size(); i++) {
                result = applyField(largeFields.get(i), x, y, z, natural, result);
            }
            return result;
        }
        double result = base;
        int bucketIndex = 0;
        int largeIndex = 0;
        while (bucketIndex < bucket.size() && largeIndex < largeFields.size()) {
            ThermalAnalyticField bucketField = bucket.get(bucketIndex);
            ThermalAnalyticField largeField = largeFields.get(largeIndex);
            if (ORDER.compare(bucketField, largeField) <= 0) {
                result = applyField(bucketField, x, y, z, natural, result);
                bucketIndex++;
            } else {
                result = applyField(largeField, x, y, z, natural, result);
                largeIndex++;
            }
        }
        while (bucketIndex < bucket.size()) {
            result = applyField(bucket.get(bucketIndex++), x, y, z, natural, result);
        }
        while (largeIndex < largeFields.size()) {
            result = applyField(largeFields.get(largeIndex++), x, y, z, natural, result);
        }
        return result;
    }

    private static double applyField(
            ThermalAnalyticField field, double x, double y, double z, double natural, double result) {
        double value = field.temperatureCAt(x, y, z);
        if (Double.isNaN(value)) {
            return result;
        }
        return switch (field.combineMode()) {
            case FLOOR_FROM_NATURAL -> Math.max(result, natural + value);
            case OVERRIDE -> value;
            case MAX_HEAT -> Math.max(result, value);
            case MIN_COOL -> Math.min(result, value);
            case ADD_DELTA -> result + value;
        };
    }

    public void sample(double x, double y, double z, Sample out) {
        out.clear();
        int size = fields.size();
        if (size == 0) {
            return;
        }
        if (size <= 4) {
            for (int i = 0; i < size; i++) {
                out.include(fields.get(i).field, x, y, z);
            }
            return;
        }
        ArrayList<ThermalAnalyticField> bucket = chunkBuckets.get(chunkKey(Mth.floor(x) >> 4, Mth.floor(z) >> 4));
        if (largeFields.isEmpty()) {
            if (bucket != null) {
                for (int i = 0; i < bucket.size(); i++) {
                    out.include(bucket.get(i), x, y, z);
                }
            }
            return;
        }
        if (bucket == null) {
            for (int i = 0; i < largeFields.size(); i++) {
                out.include(largeFields.get(i), x, y, z);
            }
            return;
        }
        int bucketIndex = 0;
        int largeIndex = 0;
        while (bucketIndex < bucket.size() && largeIndex < largeFields.size()) {
            ThermalAnalyticField bucketField = bucket.get(bucketIndex);
            ThermalAnalyticField largeField = largeFields.get(largeIndex);
            if (ORDER.compare(bucketField, largeField) <= 0) {
                out.include(bucketField, x, y, z);
                bucketIndex++;
            } else {
                out.include(largeField, x, y, z);
                largeIndex++;
            }
        }
        while (bucketIndex < bucket.size()) {
            out.include(bucket.get(bucketIndex++), x, y, z);
        }
        while (largeIndex < largeFields.size()) {
            out.include(largeFields.get(largeIndex++), x, y, z);
        }
    }

    public boolean appliesAt(double x, double y, double z) {
        int size = fields.size();
        if (size == 0) {
            return false;
        }
        if (size <= 4) {
            for (int i = 0; i < size; i++) {
                if (fields.get(i).field.contains(x, y, z)) {
                    return true;
                }
            }
            return false;
        }
        ArrayList<ThermalAnalyticField> bucket = chunkBuckets.get(chunkKey(Mth.floor(x) >> 4, Mth.floor(z) >> 4));
        if (bucket != null) {
            for (int i = 0; i < bucket.size(); i++) {
                if (bucket.get(i).contains(x, y, z)) {
                    return true;
                }
            }
        }
        for (int i = 0; i < largeFields.size(); i++) {
            if (largeFields.get(i).contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    public List<ThermalAnalyticField> fieldsAt(double x, double y, double z) {
        ArrayList<ThermalAnalyticField> result = new ArrayList<>();
        if (fields.isEmpty()) {
            return result;
        }
        ArrayList<ThermalAnalyticField> bucket = chunkBuckets.get(chunkKey(Mth.floor(x) >> 4, Mth.floor(z) >> 4));
        if (largeFields.isEmpty()) {
            if (bucket != null) {
                for (int i = 0; i < bucket.size(); i++) {
                    ThermalAnalyticField field = bucket.get(i);
                    if (field.contains(x, y, z)) {
                        result.add(field);
                    }
                }
            }
            return result;
        }
        if (bucket == null) {
            for (int i = 0; i < largeFields.size(); i++) {
                ThermalAnalyticField field = largeFields.get(i);
                if (field.contains(x, y, z)) {
                    result.add(field);
                }
            }
            return result;
        }
        int bucketIndex = 0;
        int largeIndex = 0;
        while (bucketIndex < bucket.size() && largeIndex < largeFields.size()) {
            ThermalAnalyticField bucketField = bucket.get(bucketIndex);
            ThermalAnalyticField largeField = largeFields.get(largeIndex);
            ThermalAnalyticField next;
            if (ORDER.compare(bucketField, largeField) <= 0) {
                next = bucketField;
                bucketIndex++;
            } else {
                next = largeField;
                largeIndex++;
            }
            if (next.contains(x, y, z)) {
                result.add(next);
            }
        }
        while (bucketIndex < bucket.size()) {
            ThermalAnalyticField field = bucket.get(bucketIndex++);
            if (field.contains(x, y, z)) {
                result.add(field);
            }
        }
        while (largeIndex < largeFields.size()) {
            ThermalAnalyticField field = largeFields.get(largeIndex++);
            if (field.contains(x, y, z)) {
                result.add(field);
            }
        }
        return result;
    }

    private void rebuildBuckets() {
        revision++;
        chunkBuckets.clear();
        largeFields.clear();
        for (int i = 0; i < fields.size(); i++) {
            ThermalAnalyticField field = fields.get(i).field;
            int minChunkX = Mth.floor(field.min(0)) >> 4;
            int maxChunkX = Mth.floor(field.max(0)) >> 4;
            int minChunkZ = Mth.floor(field.min(2)) >> 4;
            int maxChunkZ = Mth.floor(field.max(2)) >> 4;
            long spanX = (long) maxChunkX - (long) minChunkX + 1L;
            long spanZ = (long) maxChunkZ - (long) minChunkZ + 1L;
            if (spanX <= 0L || spanZ <= 0L || spanX * spanZ > MAX_BUCKETED_CHUNKS_PER_FIELD) {
                largeFields.add(field);
                continue;
            }
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                    long key = chunkKey(chunkX, chunkZ);
                    ArrayList<ThermalAnalyticField> bucket = chunkBuckets.get(key);
                    if (bucket == null) {
                        bucket = new ArrayList<>(4);
                        chunkBuckets.put(key, bucket);
                    }
                    bucket.add(field);
                }
            }
        }
    }

    private static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX & 0xFFFFFFFFL) | (((long) chunkZ & 0xFFFFFFFFL) << 32);
    }

    /** Reusable reductions for a local natural query or several phase thresholds. */
    public static final class Sample {
        private boolean present;
        private boolean hasOverride;
        private double relativeFloor = Double.NEGATIVE_INFINITY;
        private double override;
        private double floor = Double.NEGATIVE_INFINITY;
        private double ceiling = Double.POSITIVE_INFINITY;
        private double delta;

        public void clear() {
            present = false;
            hasOverride = false;
            relativeFloor = Double.NEGATIVE_INFINITY;
            floor = Double.NEGATIVE_INFINITY;
            ceiling = Double.POSITIVE_INFINITY;
            delta = 0;
        }

        public boolean present() {
            return present;
        }

        public boolean requiresNatural() {
            return !hasOverride && relativeFloor != Double.NEGATIVE_INFINITY;
        }

        public boolean requiresBase() {
            return !hasOverride;
        }

        /** Includes a field when it contains the query position, in the index's canonical order. */
        public void include(ThermalAnalyticField field, double x, double y, double z) {
            double value = field.temperatureCAt(x, y, z);
            if (Double.isNaN(value)) {
                return;
            }
            present = true;
            switch (field.combineMode()) {
                case FLOOR_FROM_NATURAL -> relativeFloor = Math.max(relativeFloor, value);
                case OVERRIDE -> {
                    override = value;
                    hasOverride = true;
                }
                case MAX_HEAT -> floor = Math.max(floor, value);
                case MIN_COOL -> ceiling = Math.min(ceiling, value);
                case ADD_DELTA -> delta += value;
            }
        }

        public double compose(double natural, double base) {
            double result = requiresNatural() ? Math.max(base, natural + relativeFloor) : base;
            if (hasOverride) result = override;
            return Math.min(Math.max(result, floor), ceiling) + delta;
        }

        public double guaranteedFloor(double natural) {
            return compose(natural, Double.NEGATIVE_INFINITY);
        }
    }
}
