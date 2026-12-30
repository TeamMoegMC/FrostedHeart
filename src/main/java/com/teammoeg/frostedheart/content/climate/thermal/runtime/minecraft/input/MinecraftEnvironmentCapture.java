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

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input;

import com.teammoeg.frostedheart.content.climate.ClimateCover;
import com.teammoeg.frostedheart.content.climate.ClimateCoverChunk;
import com.teammoeg.frostedheart.content.climate.ClimateCoverColumns;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.climate.thermal.solver.NaturalProfile;
import com.teammoeg.frostedheart.content.climate.thermal.solver.NaturalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Bounded main-thread natural-temperature, cover-column, and sky-column capture.
 * Uses a round-robin list instead of a priority queue so per-tick work is strictly O(budget).
 */
public final class MinecraftEnvironmentCapture implements AutoCloseable {
    private static final long REFRESH_INTERVAL_TICKS = 200L;
    private static final int MAX_NATURAL_REFRESHES_PER_TICK = 16;
    private static final int MAX_SKY_COLUMNS_PER_TICK = 64;
    private static final int MAX_COVER_COLUMNS_PER_TICK = 64;
    private static final double NATURAL_DELTA_C = 0.25D;
    private static final double CLIMATE_DELTA_C = 0.05D;
    private static final double WIND_GAIN = 1.5D;
    private static final double WIND_SCALE_DELTA = 0.05D;

    private final ServerLevel level;
    private final NaturalProfiles profiles;
    private final Long2ObjectOpenHashMap<Entry> entries = new Long2ObjectOpenHashMap<>();
    private final LongArrayList sectionOrder = new LongArrayList();
    private final LongLinkedOpenHashSet dirtyColumns = new LongLinkedOpenHashSet();
    private final LongLinkedOpenHashSet dirtyCoverColumns = new LongLinkedOpenHashSet();
    private final BlockPos.MutableBlockPos temperaturePosition = new BlockPos.MutableBlockPos();
    private int refreshCursor;
    private long nextWindRefreshTick;
    private double capturedWindScale = Double.NaN;
    private double windScaleOverride = Double.NaN;

    public MinecraftEnvironmentCapture(ServerLevel level, NaturalProfiles profiles) {
        this.level = level;
        this.profiles = profiles;
    }

    public static double windScaleForWindLevel(int windLevel) {
        double clamped = Math.max(0.0D, Math.min(100.0D, windLevel));
        return 1.0D + WIND_GAIN * clamped / 100.0D;
    }

    public void setWindScaleOverride(double scale) {
        if (Double.isFinite(scale) && scale > 0.0D) {
            this.windScaleOverride = scale;
        } else {
            this.windScaleOverride = Double.NaN;
        }
        this.capturedWindScale = Double.NaN;
        this.nextWindRefreshTick = Long.MIN_VALUE;
    }

    public void resetWindScale() {
        this.capturedWindScale = Double.NaN;
        this.nextWindRefreshTick = Long.MIN_VALUE;
    }

    public Captured capture(long sectionKey, LevelChunk chunk, long residentBrickMask) {
        int sectionX = SectionPos.x(sectionKey);
        int sectionY = SectionPos.y(sectionKey);
        int sectionZ = SectionPos.z(sectionKey);
        if (chunk.getPos().x != sectionX || chunk.getPos().z != sectionZ) {
            throw new IllegalArgumentException("environment chunk does not own its section");
        }
        double natural = naturalTemperature(sectionKey);
        byte[] sky = new byte[256];
        Arrays.fill(sky, (byte) 16);
        int minX = SectionPos.sectionToBlockCoord(sectionX);
        int minY = SectionPos.sectionToBlockCoord(sectionY);
        int minZ = SectionPos.sectionToBlockCoord(sectionZ);
        long topBricks = (residentBrickMask | residentBrickMask >>> 16 | residentBrickMask >>> 32 | residentBrickMask >>> 48) & 0xffffL;
        while (topBricks != 0L) {
            int brick = Long.numberOfTrailingZeros(topBricks);
            int brickMinX = (brick & 3) << 2;
            int brickMinZ = (brick >>> 2 & 3) << 2;
            for (int z = brickMinZ; z < brickMinZ + 4; z++) {
                for (int x = brickMinX; x < brickMinX + 4; x++) {
                    int exposedY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, minX + x, minZ + z);
                    sky[x | z << 4] = (byte) Math.max(0, Math.min(16, exposedY - minY));
                }
            }
            topBricks &= topBricks - 1L;
        }
        return new Captured(natural, sky, naturalProfile(sectionKey, chunk));
    }

    private NaturalProfile naturalProfile(long sectionKey, LevelChunk chunk) {
        int minX = SectionPos.sectionToBlockCoord(SectionPos.x(sectionKey));
        int minY = SectionPos.sectionToBlockCoord(SectionPos.y(sectionKey));
        int minZ = SectionPos.sectionToBlockCoord(SectionPos.z(sectionKey));
        float dimension = WorldTemperature.dimension(level);
        float[] brickBase = new float[64];
        for (int brick = 0; brick < 64; brick++) {
            temperaturePosition.set(
                    minX + ((brick & 3) << 2) + 2,
                    minY + ((brick >>> 4) << 2) + 2,
                    minZ + ((brick >>> 2 & 3) << 2) + 2);
            brickBase[brick] = dimension + WorldTemperature.biome(level, temperaturePosition);
        }
        byte[] cover = new byte[4096];
        ClimateCoverColumns columns = ((ClimateCoverChunk) chunk).frostedheart$getClimateCover();
        int limit = ClimateCover.limit();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    cover[x | z << 4 | y << 8] = (byte) columns.coverAbove(chunk, minX + x, minY + y, minZ + z, limit);
                }
            }
        }
        return new NaturalProfile(brickBase, cover, coveredClimate(sectionKey, limit), minY,
                WorldTemperature.hasNoUnderground(level),
                FHConfig.SERVER.CLIMATE.absoluteZeroCelsius.get().floatValue());
    }

    private float[] coveredClimate(long sectionKey, int limit) {
        temperaturePosition.set(
                SectionPos.sectionToBlockCoord(SectionPos.x(sectionKey)) + 8,
                SectionPos.sectionToBlockCoord(SectionPos.y(sectionKey)) + 8,
                SectionPos.sectionToBlockCoord(SectionPos.z(sectionKey)) + 8);
        float[] climate = new float[limit + 1];
        for (int cover = 0; cover <= limit; cover++) {
            climate[cover] = WorldClimate.getCoveredTemp(level, temperaturePosition, cover);
        }
        return climate;
    }

    private static boolean climateMoved(float[] previous, float[] next) {
        if (previous.length != next.length) {
            return true;
        }
        for (int index = 0; index < next.length; index++) {
            if (Math.abs(previous[index] - next[index]) >= CLIMATE_DELTA_C) {
                return true;
            }
        }
        return false;
    }

    public void markCoverColumn(int worldX, int worldZ) {
        dirtyCoverColumns.add((long) worldX << 32 | worldZ & 0xffff_ffffL);
    }

    public void markSkyColumn(int worldX, int worldZ) {
        dirtyColumns.add((long) worldX << 32 | worldZ & 0xffff_ffffL);
    }

    private void refreshCoverColumn(LevelChunk chunk, int worldX, int worldZ) {
        ClimateCoverColumns columns = ((ClimateCoverChunk) chunk).frostedheart$getClimateCover();
        int limit = ClimateCover.limit();
        int column = (worldX & 15) | (worldZ & 15) << 4;
        for (int sectionY = chunk.getMinSection(); sectionY < chunk.getMaxSection(); sectionY++) {
            long secKey = SectionPos.asLong(chunk.getPos().x, sectionY, chunk.getPos().z);
            Entry entry = entries.get(secKey);
            if (entry == null || entry.profile == null) {
                continue;
            }
            byte[] cover = null;
            for (int y = 0; y < 16; y++) {
                int index = column | y << 8;
                int value = columns.coverAbove(chunk, worldX, SectionPos.sectionToBlockCoord(sectionY) + y, worldZ, limit);
                if (Byte.toUnsignedInt(entry.profile.cover()[index]) == value) {
                    continue;
                }
                if (cover == null) {
                    cover = entry.profile.cover().clone();
                }
                cover[index] = (byte) value;
            }
            if (cover == null) {
                continue;
            }
            entry.profile = entry.profile.withCover(cover);
            profiles.put(secKey, entry.profile);
        }
    }

    public void captureNewBricks(long sectionKey, LevelChunk chunk, long addedBrickMask, TiledThermalField field) {
        Entry entry = entries.get(sectionKey);
        if (entry == null) {
            return;
        }
        long topBricks = (addedBrickMask | addedBrickMask >>> 16 | addedBrickMask >>> 32 | addedBrickMask >>> 48) & 0xffffL;
        int minX = SectionPos.sectionToBlockCoord(SectionPos.x(sectionKey));
        int minY = SectionPos.sectionToBlockCoord(SectionPos.y(sectionKey));
        int minZ = SectionPos.sectionToBlockCoord(SectionPos.z(sectionKey));
        while (topBricks != 0L) {
            int brick = Long.numberOfTrailingZeros(topBricks);
            int brickMinX = (brick & 3) << 2;
            int brickMinZ = (brick >>> 2 & 3) << 2;
            for (int z = brickMinZ; z < brickMinZ + 4; z++) {
                for (int x = brickMinX; x < brickMinX + 4; x++) {
                    int exposedY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, minX + x, minZ + z);
                    int localY = Math.max(0, Math.min(16, exposedY - minY));
                    int column = x | z << 4;
                    if (Byte.toUnsignedInt(entry.firstExposedLocalY[column]) != localY) {
                        entry.firstExposedLocalY[column] = (byte) localY;
                        field.setSkyColumn(sectionKey, column, localY);
                    }
                }
            }
            topBricks &= topBricks - 1L;
        }
    }

    public void track(long sectionKey, Captured captured, long gameTick) {
        Entry entry = new Entry(
                sectionKey,
                captured.naturalTemperatureC,
                captured.firstExposedLocalY.clone(),
                nextRefreshTick(sectionKey, gameTick));
        entry.profile = captured.profile;
        if (!entries.containsKey(sectionKey)) {
            entry.orderIndex = sectionOrder.size();
            sectionOrder.add(sectionKey);
        } else {
            entry.orderIndex = entries.get(sectionKey).orderIndex;
        }
        entries.put(sectionKey, entry);
        if (entry.profile != null) {
            profiles.put(sectionKey, entry.profile);
        }
    }

    public void untrack(long sectionKey) {
        Entry removed = entries.remove(sectionKey);
        if (removed != null) {
            profiles.remove(sectionKey);
            int lastIdx = sectionOrder.size() - 1;
            int idx = removed.orderIndex;
            if (idx >= 0 && idx <= lastIdx) {
                long swapped = sectionOrder.getLong(lastIdx);
                sectionOrder.removeLong(lastIdx);
                if (idx < lastIdx) {
                    sectionOrder.set(idx, swapped);
                    Entry moved = entries.get(swapped);
                    if (moved != null) {
                        moved.orderIndex = idx;
                    }
                }
            }
            if (refreshCursor >= sectionOrder.size()) {
                refreshCursor = 0;
            }
        }
    }

    /** Applies bounded wind, natural profile, sky column, and cover column updates directly to an idle field. */
    public void tick(long gameTick, TiledThermalField field) {
        if (gameTick >= nextWindRefreshTick) {
            nextWindRefreshTick = gameTick + REFRESH_INTERVAL_TICKS;
            double windScale = Double.isFinite(windScaleOverride)
                    ? windScaleOverride
                    : windScaleForWindLevel(WorldTemperature.wind(level));
            if (Double.isNaN(capturedWindScale) || Math.abs(capturedWindScale - windScale) >= WIND_SCALE_DELTA) {
                if (field.idle() && field.windScale(windScale)) {
                    capturedWindScale = windScale;
                } else {
                    nextWindRefreshTick = gameTick;
                }
            }
        }
        refreshNatural(gameTick, field);
        if (field.idle()) {
            int remaining = MAX_SKY_COLUMNS_PER_TICK;
            while (remaining-- > 0 && !dirtyColumns.isEmpty()) {
                long packed = dirtyColumns.removeFirstLong();
                int worldX = (int) (packed >> 32);
                int worldZ = (int) packed;
                LevelChunk chunk = level.getChunkSource().getChunkNow(
                        SectionPos.blockToSectionCoord(worldX),
                        SectionPos.blockToSectionCoord(worldZ));
                if (chunk == null) {
                    continue;
                }
                int exposedY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, worldX, worldZ);
                int column = SectionPos.sectionRelative(worldX) | (SectionPos.sectionRelative(worldZ) << 4);
                for (int sy = chunk.getMinSection(); sy < chunk.getMaxSection(); sy++) {
                    long secKey = SectionPos.asLong(chunk.getPos().x, sy, chunk.getPos().z);
                    Entry entry = entries.get(secKey);
                    if (entry == null) {
                        continue;
                    }
                    int localY = Math.max(0, Math.min(16, exposedY - SectionPos.sectionToBlockCoord(sy)));
                    if (Byte.toUnsignedInt(entry.firstExposedLocalY[column]) != localY) {
                        entry.firstExposedLocalY[column] = (byte) localY;
                        field.setSkyColumn(secKey, column, localY);
                    }
                }
            }
        }
        int coverRemaining = MAX_COVER_COLUMNS_PER_TICK;
        while (coverRemaining-- > 0 && !dirtyCoverColumns.isEmpty()) {
            long packed = dirtyCoverColumns.removeFirstLong();
            int worldX = (int) (packed >> 32);
            int worldZ = (int) packed;
            LevelChunk chunk = level.getChunkSource().getChunkNow(
                    SectionPos.blockToSectionCoord(worldX),
                    SectionPos.blockToSectionCoord(worldZ));
            if (chunk != null) {
                refreshCoverColumn(chunk, worldX, worldZ);
            }
        }
    }

    private void refreshNatural(long gameTick, TiledThermalField field) {
        if (!field.idle()) {
            return;
        }
        int total = sectionOrder.size();
        if (total == 0) {
            return;
        }
        int checked = 0;
        int refreshed = 0;
        int maxChecks = Math.min(total, MAX_NATURAL_REFRESHES_PER_TICK * 4);
        while (checked < maxChecks && refreshed < MAX_NATURAL_REFRESHES_PER_TICK) {
            if (refreshCursor >= sectionOrder.size()) {
                refreshCursor = 0;
            }
            long secKey = sectionOrder.getLong(refreshCursor++);
            checked++;
            Entry entry = entries.get(secKey);
            if (entry == null || entry.nextRefreshTick > gameTick) {
                continue;
            }
            double natural = naturalTemperature(secKey);
            if (Math.abs(natural - entry.naturalTemperatureC) >= NATURAL_DELTA_C) {
                entry.naturalTemperatureC = natural;
                if (field.idle()) {
                    field.ambient(secKey, natural);
                }
            }
            if (entry.profile != null) {
                float[] climate = coveredClimate(secKey, ClimateCover.limit());
                if (climateMoved(entry.profile.coveredClimate(), climate)) {
                    entry.profile = entry.profile.withClimate(climate);
                    profiles.put(secKey, entry.profile);
                }
            }
            LevelChunk chunk = level.getChunkSource().getChunkNow(
                    SectionPos.x(secKey), SectionPos.z(secKey));
            if (chunk != null) {
                int minX = SectionPos.sectionToBlockCoord(SectionPos.x(secKey));
                int minY = SectionPos.sectionToBlockCoord(SectionPos.y(secKey));
                int minZ = SectionPos.sectionToBlockCoord(SectionPos.z(secKey));
                boolean skyChanged = false;
                for (int z = 0; z < 16; z++) {
                    int columnBase = z << 4;
                    for (int x = 0; x < 16; x++) {
                        int exposedY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, minX + x, minZ + z);
                        int localY = Math.max(0, Math.min(16, exposedY - minY));
                        int column = x | columnBase;
                        if (Byte.toUnsignedInt(entry.firstExposedLocalY[column]) != localY) {
                            entry.firstExposedLocalY[column] = (byte) localY;
                            skyChanged = true;
                        }
                    }
                }
                if (skyChanged) {
                    field.setSky(secKey, entry.firstExposedLocalY);
                }
            }
            entry.nextRefreshTick = gameTick + REFRESH_INTERVAL_TICKS;
            refreshed++;
        }
    }

    private double naturalTemperature(long sectionKey) {
        temperaturePosition.set(
                SectionPos.sectionToBlockCoord(SectionPos.x(sectionKey)) + 8,
                SectionPos.sectionToBlockCoord(SectionPos.y(sectionKey)) + 8,
                SectionPos.sectionToBlockCoord(SectionPos.z(sectionKey)) + 8);
        return WorldTemperature.naturalAir(level, temperaturePosition);
    }

    private static long nextRefreshTick(long sectionKey, long gameTick) {
        long offset = Math.floorMod(sectionKey ^ sectionKey >>> 32, REFRESH_INTERVAL_TICKS);
        long interval = Math.floorDiv(gameTick, REFRESH_INTERVAL_TICKS) * REFRESH_INTERVAL_TICKS;
        long next = interval + offset;
        return next <= gameTick ? next + REFRESH_INTERVAL_TICKS : next;
    }

    @Override
    public void close() {
        entries.clear();
        sectionOrder.clear();
        dirtyColumns.clear();
        dirtyCoverColumns.clear();
        profiles.clear();
    }

    public record Captured(
            double naturalTemperatureC,
            byte[] firstExposedLocalY,
            NaturalProfile profile
    ) {
    }

    private static final class Entry {
        final long sectionKey;
        double naturalTemperatureC;
        final byte[] firstExposedLocalY;
        long nextRefreshTick;
        NaturalProfile profile;
        int orderIndex;

        Entry(long sectionKey, double naturalTemperatureC, byte[] firstExposedLocalY, long nextRefreshTick) {
            this.sectionKey = sectionKey;
            this.naturalTemperatureC = naturalTemperatureC;
            this.firstExposedLocalY = firstExposedLocalY;
            this.nextRefreshTick = nextRefreshTick;
        }
    }
}
