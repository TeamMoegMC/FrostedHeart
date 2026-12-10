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

package com.teammoeg.frostedheart.content.climate;

import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.SURROUNDINGS;

import com.sun.management.ThreadMXBean;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.ClimateType;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.DayClimateData;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MinecraftThermalChunkAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * GameTests for the stateless phase wind-drift and cohesion snow accumulation and thaw rules.
 */
@GameTestHolder("frostedheart_snow_accumulation")
@PrefixGameTestTemplate(false)
public final class SnowAccumulationGameTests {
    private static final ThreadMXBean ALLOCATION_COUNTER = findAllocationCounter();

    private SnowAccumulationGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_smooth_and_cap", timeoutTicks = 120)
    public static void smoothAccumulationCapAndWorldgenPreservation(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        int width = 10;
        int depth = 10;
        BlockPos origin = findOpenSkyOrigin(helper, 32, 16, width + 4, depth + 4);

        try (BlockCleanup cleanup = new BlockCleanup(level);
             BiomeScope ignoredBiome = BiomeScope.snowyPlains(level, origin, width + 4, depth + 4);
             WeatherScope ignoredWeather = WeatherScope.storm(level);
             TemperatureField ignoredTemp = TemperatureField.at(level, "smooth_cap",
                     origin.offset(width / 2, 1, depth / 2), 20.0, -25.0)) {
            for (int dx = 0; dx < width; dx++) {
                for (int dz = 0; dz < depth; dz++) {
                    BlockPos ground = origin.offset(dx, 0, dz);
                    cleanup.place(ground, Blocks.DIRT.defaultBlockState());
                    cleanup.place(ground.above(), snowLayers(1));
                }
            }
            BlockPos worldgenRamp = origin.offset(width + 2, 1, depth / 2);
            cleanup.place(worldgenRamp.below(), Blocks.STONE.defaultBlockState());
            cleanup.place(worldgenRamp, snowLayers(7));

            Random random = new Random(20261210L);
            for (int step = 0; step < 220; step++) {
                int x = origin.getX() + random.nextInt(width);
                int z = origin.getZ() + random.nextInt(depth);
                LevelChunk chunk = level.getChunkAt(new BlockPos(x, origin.getY() + 1, z));
                SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, x, z);
            }

            int totalLayers = 0;
            int maxLayers = 0;
            int permafrostConverted = 0;
            int pairCount = 0;
            int totalDiff = 0;
            int bigSteps = 0;
            for (int dx = 0; dx < width; dx++) {
                for (int dz = 0; dz < depth; dz++) {
                    BlockPos snowPos = origin.offset(dx, 1, dz);
                    BlockState state = level.getBlockState(snowPos);
                    helper.assertTrue(state.is(Blocks.SNOW), "field column must remain snow at " + snowPos);
                    int layers = state.getValue(SnowLayerBlock.LAYERS);
                    totalLayers += layers;
                    if (layers > maxLayers) {
                        maxLayers = layers;
                    }
                    BlockState ground = level.getBlockState(snowPos.below());
                    if (ground.is(FHBlocks.DIRT_PERMAFROST.get())
                            && ground.getValue(BlockStateProperties.SNOWY)) {
                        permafrostConverted++;
                    }
                    if (dx + 1 < width) {
                        int eastLayers = level.getBlockState(snowPos.east()).getValue(SnowLayerBlock.LAYERS);
                        int diff = Math.abs(layers - eastLayers);
                        totalDiff += diff;
                        pairCount++;
                        if (diff >= 2) {
                            bigSteps++;
                        }
                    }
                    if (dz + 1 < depth) {
                        int southLayers = level.getBlockState(snowPos.south()).getValue(SnowLayerBlock.LAYERS);
                        int diff = Math.abs(layers - southLayers);
                        totalDiff += diff;
                        pairCount++;
                        if (diff >= 2) {
                            bigSteps++;
                        }
                    }
                }
            }
            double meanLayers = totalLayers / (double) (width * depth);
            double meanDiff = totalDiff / (double) pairCount;
            helper.assertTrue(meanLayers >= 2.2, "expected meaningful accumulation, got meanLayers=" + meanLayers);
            helper.assertTrue(maxLayers <= SnowAccumulationRules.MAX_EXTRA_SNOW_LAYERS,
                    "accumulation must cap at 5 layers, got maxLayers=" + maxLayers);
            helper.assertTrue(meanDiff <= 0.40,
                    "expected smooth snowfield (mean |diff| <= 0.40), got " + meanDiff);
            helper.assertTrue(bigSteps == 0,
                    "cohesive accumulation must avoid 2+-layer steps on a flat field, got bigSteps=" + bigSteps);
            helper.assertTrue(permafrostConverted > 0,
                    "extra snow accumulation must convert dirt below placed snow to snowy permafrost");
            helper.assertTrue(level.getBlockState(worldgenRamp).getValue(SnowLayerBlock.LAYERS) == 7,
                    "7-layer worldgen snow must remain untouched by accumulation");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_base_sheet", timeoutTicks = 120)
    public static void baseSnowfallSpreadsCohesiveSheetUpToGameruleCap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        int size = 8;
        BlockPos origin = findOpenSkyOrigin(helper, 48, 16, size, size);

        try (BlockCleanup cleanup = new BlockCleanup(level);
             TemperatureField ignoredTemp = TemperatureField.at(level, "base_sheet",
                     origin.offset(size / 2, 1, size / 2), 16.0, -25.0)) {
            for (int dx = 0; dx < size; dx++) {
                for (int dz = 0; dz < size; dz++) {
                    cleanup.place(origin.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                }
            }
            Random random = new Random(1337L);
            for (int step = 0; step < 160; step++) {
                int x = origin.getX() + random.nextInt(size);
                int z = origin.getZ() + random.nextInt(size);
                LevelChunk chunk = level.getChunkAt(new BlockPos(x, origin.getY() + 1, z));
                SnowAccumulationRules.tryAccumulateBaseSnow(level, chunk, x, z, 1);
            }

            int covered = 0;
            for (int dx = 0; dx < size; dx++) {
                for (int dz = 0; dz < size; dz++) {
                    BlockState state = level.getBlockState(origin.offset(dx, 1, dz));
                    if (state.is(Blocks.SNOW)) {
                        covered++;
                        helper.assertTrue(state.getValue(SnowLayerBlock.LAYERS) == 1,
                                "base snowfall with cap=1 must not exceed 1 layer");
                    }
                }
            }
            helper.assertTrue(covered >= 48, "expected cohesive bare-ground fill, got covered=" + covered);

            for (int step = 0; step < 120; step++) {
                int x = origin.getX() + random.nextInt(size);
                int z = origin.getZ() + random.nextInt(size);
                LevelChunk chunk = level.getChunkAt(new BlockPos(x, origin.getY() + 1, z));
                SnowAccumulationRules.tryAccumulateBaseSnow(level, chunk, x, z, 2);
            }
            int twoLayerCount = 0;
            for (int dx = 0; dx < size; dx++) {
                for (int dz = 0; dz < size; dz++) {
                    BlockState state = level.getBlockState(origin.offset(dx, 1, dz));
                    if (state.is(Blocks.SNOW)) {
                        int layers = state.getValue(SnowLayerBlock.LAYERS);
                        helper.assertTrue(layers <= 2, "base snowfall with cap=2 must not exceed 2 layers");
                        if (layers == 2) {
                            twoLayerCount++;
                        }
                    }
                }
            }
            helper.assertTrue(twoLayerCount > 0, "base snowfall with cap=2 must deepen snow to 2 layers");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_wind_lee", timeoutTicks = 120)
    public static void windDriftSolidWallLeeAndPorousLeaves(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        int fieldSize = 15;
        int center = fieldSize / 2;
        BlockPos solidOrigin = findOpenSkyOrigin(helper, 64, 16, fieldSize, fieldSize);

        double direction = SnowAccumulationRules.windDirection(level);
        double windX = Math.cos(direction);
        double windZ = Math.sin(direction);
        double perpX = -windZ;
        double perpZ = windX;

        try (BlockCleanup cleanup = new BlockCleanup(level);
             BiomeScope ignoredSolidBiome = BiomeScope.snowyPlains(level, solidOrigin, fieldSize + 2, fieldSize + 2);
             WeatherScope ignoredWeather = WeatherScope.storm(level);
             TemperatureField ignoredSolidTemp = TemperatureField.at(level, "lee_solid",
                     solidOrigin.offset(center, 1, center), 20.0, -25.0)) {
            for (int dx = 0; dx < fieldSize; dx++) {
                for (int dz = 0; dz < fieldSize; dz++) {
                    cleanup.place(solidOrigin.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                    cleanup.place(solidOrigin.offset(dx, 1, dz), snowLayers(1));
                }
            }

            int leeOffsetX = (int) Math.round(windX * 2.0);
            int leeOffsetZ = (int) Math.round(windZ * 2.0);
            BlockPos leePos = solidOrigin.offset(center + leeOffsetX, 1, center + leeOffsetZ);
            LevelChunk leeChunk = level.getChunkAt(leePos);

            double barePhase = SnowAccumulationRules.samplePhaseWind(level, leeChunk, leePos.getX(), leePos.getZ());

            // Run bare-field accumulation first at the exact same coordinates to cancel world-seed base noise.
            Random bareRandom = new Random(9001L);
            for (int step = 0; step < 260; step++) {
                int x = solidOrigin.getX() + bareRandom.nextInt(fieldSize);
                int z = solidOrigin.getZ() + bareRandom.nextInt(fieldSize);
                LevelChunk chunk = level.getChunkAt(new BlockPos(x, solidOrigin.getY() + 1, z));
                SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, x, z);
            }
            double bareLeeLift = leeLiftOverField(level, solidOrigin, fieldSize, center, windX, windZ, perpX, perpZ);

            // Reset field to 1 layer and place a compact 3-block-wide porous leaf wall: must add zero lee.
            for (int dx = 0; dx < fieldSize; dx++) {
                for (int dz = 0; dz < fieldSize; dz++) {
                    cleanup.place(solidOrigin.offset(dx, 1, dz), snowLayers(1));
                }
            }
            BlockState persistentLeaf = Blocks.SPRUCE_LEAVES.defaultBlockState()
                    .setValue(LeavesBlock.PERSISTENT, true);
            for (int alongWall = -1; alongWall <= 1; alongWall++) {
                int wallDx = center + (int) Math.round(perpX * alongWall);
                int wallDz = center + (int) Math.round(perpZ * alongWall);
                for (int dy = 1; dy <= 3; dy++) {
                    cleanup.place(solidOrigin.offset(wallDx, dy, wallDz), persistentLeaf);
                }
            }
            double leafLeePhase = SnowAccumulationRules.samplePhaseWind(level, leeChunk, leePos.getX(), leePos.getZ());
            helper.assertTrue(Math.abs(leafLeePhase - barePhase) < 1.0e-6,
                    "porous leaf wall must not add solid-obstacle lee: bare=" + barePhase + ", leaf=" + leafLeePhase);

            // Replace the leaf wall with a 3-block-tall solid stone wall at the exact same coordinates.
            for (int alongWall = -1; alongWall <= 1; alongWall++) {
                int wallDx = center + (int) Math.round(perpX * alongWall);
                int wallDz = center + (int) Math.round(perpZ * alongWall);
                for (int dy = 1; dy <= 3; dy++) {
                    cleanup.place(solidOrigin.offset(wallDx, dy, wallDz), Blocks.STONE.defaultBlockState());
                }
            }
            double solidLeePhase = SnowAccumulationRules.samplePhaseWind(level, leeChunk, leePos.getX(), leePos.getZ());
            helper.assertTrue(solidLeePhase > leafLeePhase + 0.4,
                    "solid wall must raise downwind lee phase above porous leaf wall: solid="
                            + solidLeePhase + ", leaf=" + leafLeePhase);

            // Accumulate across the solid-wall field and verify lee drifts gain relative depth over the bare baseline.
            Random solidRandom = new Random(9001L);
            for (int step = 0; step < 260; step++) {
                int x = solidOrigin.getX() + solidRandom.nextInt(fieldSize);
                int z = solidOrigin.getZ() + solidRandom.nextInt(fieldSize);
                LevelChunk chunk = level.getChunkAt(new BlockPos(x, solidOrigin.getY() + 1, z));
                SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, x, z);
            }
            double walledLeeLift = leeLiftOverField(level, solidOrigin, fieldSize, center, windX, windZ, perpX, perpZ);
            helper.assertTrue(walledLeeLift > bareLeeLift + 0.35,
                    "downwind lee of solid wall must gain relative depth over bare baseline: walledLift="
                            + walledLeeLift + ", bareLift=" + bareLeeLift);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_steps_and_bounds", timeoutTicks = 120)
    public static void elevationStepsRoofSeparationAndThermalLightBounds(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos origin = findOpenSkyOrigin(helper, 32, 48, 12, 10);

        BlockCleanup cleanup = new BlockCleanup(level);
        BiomeScope biomeScope = BiomeScope.snowyPlains(level, origin, 12, 12);
        WeatherScope weatherScope = WeatherScope.storm(level);
        TemperatureField coldField = TemperatureField.at(level, "bounds_cold",
                origin.offset(5, 1, 5), 16.0, -25.0, 10_000);
        TemperatureField warmField = TemperatureField.at(level, "bounds_warm",
                origin.offset(8, 2, 2), 1.6, 5.0, 20_000);
        // Lower terrace (x=0..4, y=0) and upper terrace (x=5..9, y=1), plus a detached roof (x=0..2, y=4).
        for (int dx = 0; dx < 10; dx++) {
            int height = dx < 5 ? 0 : 1;
            for (int dz = 0; dz < 6; dz++) {
                for (int y = 0; y <= height; y++) {
                    cleanup.place(origin.offset(dx, y, dz), Blocks.STONE.defaultBlockState());
                }
                if (dx != 8 || dz != 2) {
                    cleanup.place(origin.offset(dx, height + 1, dz), snowLayers(1));
                }
            }
        }
        // Detached roof platform 4 blocks above the lower terrace (|dy| > 2).
        for (int dx = 0; dx <= 2; dx++) {
            for (int dz = 6; dz <= 8; dz++) {
                cleanup.place(origin.offset(dx, 4, dz), Blocks.STONE.defaultBlockState());
            }
        }
        // Light source next to (1, 1, 1) so it exceeds block light 10.
        BlockPos litSnow = origin.offset(1, 1, 1);
        cleanup.place(litSnow.west(), Blocks.GLOWSTONE.defaultBlockState());
        BlockPos warmColumn = origin.offset(8, 2, 2);

        helper.runAfterDelay(10, () -> {
            try {
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, litSnow) >= 10,
                        "lit snow fixture must reach block light >= 10");
                helper.assertTrue((float) WorldTemperature.getTempAtBlock(level, warmColumn, SURROUNDINGS) > 0.0F,
                        "warm column fixture must stay above freezing");

                for (int step = 0; step < 120; step++) {
                    int x = origin.getX() + 3 + (step % 4);
                    int z = origin.getZ() + 2 + ((step / 4) % 3);
                    LevelChunk chunk = level.getChunkAt(new BlockPos(x, origin.getY() + 1, z));
                    SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, x, z);
                }

                // Lower terrace prefers settling before upper step, and neither crosses onto the roof, lit, or warm cell.
                int lowerTotal = 0;
                for (int dz = 2; dz <= 4; dz++) {
                    lowerTotal += level.getBlockState(origin.offset(3, 1, dz)).getValue(SnowLayerBlock.LAYERS);
                    lowerTotal += level.getBlockState(origin.offset(4, 1, dz)).getValue(SnowLayerBlock.LAYERS);
                }
                helper.assertTrue(lowerTotal > 10, "expected lower terrace to accumulate snow, got " + lowerTotal);
                helper.assertTrue(level.getBlockState(litSnow).getValue(SnowLayerBlock.LAYERS) == 1,
                        "lit column (blockLight >= 10) must not gain extra snow");
                helper.assertTrue(level.getBlockState(warmColumn).isAir(),
                        "warm column (> -13 C) must not gain snow");
                for (int dx = 0; dx <= 2; dx++) {
                    for (int dz = 6; dz <= 8; dz++) {
                        helper.assertTrue(level.getBlockState(origin.offset(dx, 5, dz)).isAir(),
                                "snow must not jump across > 2 blocks vertically onto detached roof");
                    }
                }
                helper.succeed();
            } finally {
                warmField.close();
                coldField.close();
                weatherScope.close();
                biomeScope.closeQuietly();
                cleanup.close();
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_ambient_thaw", timeoutTicks = 160)
    public static void ambientWarmThawPeelsSmoothlyWithoutDormantStateLeak(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        int fieldSize = 15;
        int center = fieldSize / 2;
        BlockPos origin = findOpenSkyOrigin(helper, 64, 48, fieldSize, fieldSize);

        double direction = SnowAccumulationRules.windDirection(level);
        double windX = Math.cos(direction);
        double windZ = Math.sin(direction);
        double perpX = -windZ;
        double perpZ = windX;

        try (BlockCleanup cleanup = new BlockCleanup(level);
             WeatherScope ignoredClear = WeatherScope.clear(level);
             ClimateHourScope ignoredWarm = ClimateHourScope.warm(level, 0.0F);
             WorldTempScope ignoredWorldTemp = WorldTempScope.set(level, 15.0F)) {
            for (int dx = 0; dx < fieldSize; dx++) {
                for (int dz = 0; dz < fieldSize; dz++) {
                    cleanup.place(origin.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                    cleanup.place(origin.offset(dx, 1, dz), snowLayers(5));
                }
            }

            BlockPos samplePos = origin.offset(2, 1, 2);
            LevelChunk sampleChunk = level.getChunkAt(samplePos);
            double ambientTemp = WorldTemperature.getTempAtBlock(level, samplePos, SURROUNDINGS);
            helper.assertTrue(ambientTemp >= WorldTemperature.WATER_ICE_MELTS,
                    "warm climate fixture must reach >= 2 C, got " + ambientTemp);
            helper.assertTrue(!MinecraftThermalInput.isThermallyManagedSnow(level, sampleChunk, samplePos),
                    "open-sky snow without a heat source must not be thermally managed");

            // Run bare-field thaw first at the exact same coordinates so world-seed base noise cancels out.
            Random bareRandom = new Random(4242L);
            for (int step = 0; step < 520; step++) {
                int x = origin.getX() + bareRandom.nextInt(fieldSize);
                int z = origin.getZ() + bareRandom.nextInt(fieldSize);
                LevelChunk chunk = level.getChunkAt(new BlockPos(x, origin.getY() + 1, z));
                SnowAccumulationRules.tryAmbientThaw(level, chunk, x, z);
            }
            double bareLeeLift = leeLiftOverField(level, origin, fieldSize, center, windX, windZ, perpX, perpZ);

            // Reset field to 5 layers and add the compact 3-block solid stone wall.
            for (int dx = 0; dx < fieldSize; dx++) {
                for (int dz = 0; dz < fieldSize; dz++) {
                    cleanup.place(origin.offset(dx, 1, dz), snowLayers(5));
                }
            }
            for (int alongWall = -1; alongWall <= 1; alongWall++) {
                int wallDx = center + (int) Math.round(perpX * alongWall);
                int wallDz = center + (int) Math.round(perpZ * alongWall);
                for (int dy = 1; dy <= 3; dy++) {
                    cleanup.place(origin.offset(wallDx, dy, wallDz), Blocks.STONE.defaultBlockState());
                }
            }

            // Exercise ClimateBlockUpdates.tickAfterThunder random ticks: must not punch 5->0 holes or leak dormant state.
            for (int tick = 0; tick < 40; tick++) {
                ClimateBlockUpdates.tickAfterThunder(level, sampleChunk, 64);
            }
            DormantChunkThermalState dormant = ((MinecraftThermalChunkAttachment) (Object) sampleChunk)
                    .frostedheart$getDormantThermalState();
            for (int dx = 0; dx < fieldSize; dx++) {
                for (int dz = 0; dz < fieldSize; dz++) {
                    BlockPos pos = origin.offset(dx, 1, dz);
                    if (level.getBlockState(pos).is(Blocks.SNOW) && level.getChunkAt(pos) == sampleChunk) {
                        int block = (pos.getX() & 15) | ((pos.getZ() & 15) << 4) | ((pos.getY() & 15) << 8);
                        helper.assertTrue(dormant == null || !dormant.hasMaterial(pos.getY() >> 4, block),
                                "open-sky warm thaw must not allocate dormant thermal state at " + pos);
                    }
                }
            }

            // Drive ambient thaw picks until roughly half the snow has melted.
            Random random = new Random(4242L);
            for (int step = 0; step < 520; step++) {
                int x = origin.getX() + random.nextInt(fieldSize);
                int z = origin.getZ() + random.nextInt(fieldSize);
                LevelChunk chunk = level.getChunkAt(new BlockPos(x, origin.getY() + 1, z));
                SnowAccumulationRules.tryAmbientThaw(level, chunk, x, z);
            }

            int snowColumns = 0;
            int totalLayers = 0;
            int pairCount = 0;
            int totalDiff = 0;
            int bigHoles = 0;
            for (int dx = 0; dx < fieldSize; dx++) {
                for (int dz = 0; dz < fieldSize; dz++) {
                    BlockPos pos = origin.offset(dx, 1, dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.STONE)) {
                        continue;
                    }
                    int layers = state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
                    totalLayers += layers;
                    snowColumns++;
                    if (dx + 1 < fieldSize) {
                        BlockState east = level.getBlockState(pos.east());
                        if (!east.is(Blocks.STONE)) {
                            int eastLayers = east.is(Blocks.SNOW) ? east.getValue(SnowLayerBlock.LAYERS) : 0;
                            int diff = Math.abs(layers - eastLayers);
                            totalDiff += diff;
                            pairCount++;
                            if (diff >= 3) {
                                bigHoles++;
                            }
                        }
                    }
                    if (dz + 1 < fieldSize) {
                        BlockState south = level.getBlockState(pos.south());
                        if (!south.is(Blocks.STONE)) {
                            int southLayers = south.is(Blocks.SNOW) ? south.getValue(SnowLayerBlock.LAYERS) : 0;
                            int diff = Math.abs(layers - southLayers);
                            totalDiff += diff;
                            pairCount++;
                            if (diff >= 3) {
                                bigHoles++;
                            }
                        }
                    }
                }
            }
            double meanLayers = totalLayers / (double) snowColumns;
            double meanDiff = totalDiff / (double) pairCount;
            helper.assertTrue(meanLayers > 1.0 && meanLayers < 4.2,
                    "expected mid-thaw snow depth, got meanLayers=" + meanLayers);
            helper.assertTrue(meanDiff <= 0.55,
                    "ambient thaw must peel smoothly (mean |diff| <= 0.55), got " + meanDiff);
            helper.assertTrue(bigHoles == 0,
                    "ambient thaw must not punch 3+-layer holes, got bigHoles=" + bigHoles);

            double walledLeeLift = leeLiftOverField(level, origin, fieldSize, center, windX, windZ, perpX, perpZ);
            helper.assertTrue(walledLeeLift > bareLeeLift + 0.35,
                    "lee drifts behind solid wall must linger longer than bare baseline during thaw: walledLift="
                            + walledLeeLift + ", bareLift=" + bareLeeLift);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_thermal_and_shelter", timeoutTicks = 120)
    public static void shelteredAndThermallyOwnedSnowKeepThermalPhaseRules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos origin = findOpenSkyOrigin(helper, 96, 48, 12, 6);
        BlockPos shelteredPos = origin.offset(2, 1, 2);
        BlockPos heatedPos = origin.offset(8, 1, 2);

        try (BlockCleanup cleanup = new BlockCleanup(level);
             ClimateHourScope ignoredWarm = ClimateHourScope.warm(level, 0.0F);
             WorldTempScope ignoredWorldTemp = WorldTempScope.set(level, 15.0F);
             TemperatureField ignoredHeater = TemperatureField.at(level, "heated_snow",
                     heatedPos, 2.5, 42.0)) {
            cleanup.place(shelteredPos.below(), Blocks.STONE.defaultBlockState());
            cleanup.place(shelteredPos, snowLayers(3));
            cleanup.place(shelteredPos.above(3), Blocks.STONE.defaultBlockState());

            cleanup.place(heatedPos.below(), Blocks.STONE.defaultBlockState());
            cleanup.place(heatedPos, snowLayers(3));

            LevelChunk chunk = level.getChunkAt(origin);
            helper.assertTrue(!SnowAccumulationRules.isOpenSkySurfaceSnow(chunk, shelteredPos,
                    level.getBlockState(shelteredPos)), "snow under a roof must not count as open-sky surface snow");
            helper.assertTrue(MinecraftThermalInput.isThermallyManagedSnow(level, chunk, heatedPos),
                    "snow inside a >= 2 C gameplay heat floor must be thermally managed");
            helper.assertTrue(!SnowAccumulationRules.tryAmbientThaw(level, chunk, heatedPos.getX(), heatedPos.getZ()),
                    "ambient thaw must not alter thermally managed snow");
            helper.assertTrue(level.getBlockState(heatedPos).getValue(SnowLayerBlock.LAYERS) == 3,
                    "ambient thaw skip must leave thermally managed snow intact for the thermal engine");

            // Direct random tick on heated snow must still apply thermal phase -> air.
            level.getBlockState(heatedPos).randomTick(level, heatedPos, level.random);
            helper.assertTrue(level.getBlockState(heatedPos).isAir(),
                    "thermally managed snow must keep full thermal phase transition");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_block_light_thaw", timeoutTicks = 120)
    public static void blockLightThawPeelsConnectedLitSnowOnly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos origin = findOpenSkyOrigin(helper, 32, 80, 10, 6);

        BlockCleanup cleanup = new BlockCleanup(level);
        TemperatureField coldField = TemperatureField.at(level, "light_cold",
                origin.offset(4, 1, 2), 16.0, -10.0);
        for (int dx = 0; dx < 8; dx++) {
            cleanup.place(origin.offset(dx, 0, 2), Blocks.STONE.defaultBlockState());
            cleanup.place(origin.offset(dx, 1, 2), snowLayers(3));
        }
        // Glowstone beside dx=0 lights dx=0..2 above 11 while dx=5..7 stay below 11.
        cleanup.place(origin.offset(0, 1, 1), Blocks.GLOWSTONE.defaultBlockState());

        BlockPos litPos = origin.offset(0, 1, 2);
        BlockPos darkPos = origin.offset(6, 1, 2);
        helper.runAfterDelay(10, () -> {
            try {
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, litPos) > 11,
                        "lit snow fixture must exceed block light 11");
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, darkPos) <= 11,
                        "dark snow fixture must stay at or below block light 11");

                for (int step = 0; step < 5; step++) {
                    BlockState current = level.getBlockState(litPos);
                    if (current.is(Blocks.SNOW)) {
                        ClimateBlockUpdates.tickSnowLayer(current, level, litPos);
                    }
                }
                int litTotal = 0;
                for (int dx = 0; dx <= 2; dx++) {
                    BlockState state = level.getBlockState(origin.offset(dx, 1, 2));
                    litTotal += state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
                }
                helper.assertTrue(litTotal < 9, "lit connected snow must peel layers under block light > 11");
                for (int dx = 5; dx <= 7; dx++) {
                    BlockState state = level.getBlockState(origin.offset(dx, 1, 2));
                    helper.assertTrue(state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 3,
                            "unlit snow must not be melted by adjacent block-light thaw at dx=" + dx);
                }
                helper.succeed();
            } finally {
                coldField.close();
                cleanup.close();
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_custom_light_melt", timeoutTicks = 120)
    public static void customSnowLayerBlocksMeltUnderBlockLight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos origin = findOpenSkyOrigin(helper, 96, 80, 10, 6);

        BlockCleanup cleanup = new BlockCleanup(level);
        TemperatureField coldField = TemperatureField.at(level, "custom_light_cold",
                origin.offset(4, 1, 2), 16.0, -15.0);
        for (int dx = 0; dx < 8; dx++) {
            cleanup.place(origin.offset(dx, 0, 2), Blocks.STONE.defaultBlockState());
        }
        cleanup.place(origin.offset(1, 1, 1), Blocks.GLOWSTONE.defaultBlockState());

        BlockPos debrisLitPos = origin.offset(0, 1, 2);
        BlockPos oreLitPos = origin.offset(1, 1, 2);
        BlockPos twigsLitPos = origin.offset(2, 1, 2);
        BlockPos sludgeLitPos = origin.offset(3, 1, 2);
        BlockPos debrisDarkPos = origin.offset(7, 1, 2);

        cleanup.place(debrisLitPos, FHBlocks.BESNOWED_DEBRIS.get().defaultBlockState()
                .setValue(SnowLayerBlock.LAYERS, 3));
        cleanup.place(oreLitPos, FHBlocks.CONDENSED_IRON_ORE.get().defaultBlockState()
                .setValue(SnowLayerBlock.LAYERS, 2));
        cleanup.place(twigsLitPos, FHBlocks.BESNOWED_TWIGS.get().defaultBlockState()
                .setValue(SnowLayerBlock.LAYERS, 1));
        cleanup.place(sludgeLitPos, FHBlocks.IRON_SLUDGE.get().defaultBlockState()
                .setValue(SnowLayerBlock.LAYERS, 2));
        cleanup.place(debrisDarkPos, FHBlocks.BESNOWED_DEBRIS.get().defaultBlockState()
                .setValue(SnowLayerBlock.LAYERS, 3));

        AABB dropBounds = new AABB(twigsLitPos).inflate(1.5);
        helper.runAfterDelay(10, () -> {
            try {
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, debrisLitPos) > 11,
                        "lit besnowed debris must exceed block light 11");
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, oreLitPos) > 11,
                        "lit condensed ore must exceed block light 11");
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, twigsLitPos) > 11,
                        "lit besnowed twigs must exceed block light 11");
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, sludgeLitPos) > 11,
                        "lit iron sludge must exceed block light 11");
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, debrisDarkPos) <= 11,
                        "dark besnowed debris must stay at or below block light 11");

                level.getBlockState(debrisLitPos).randomTick(level, debrisLitPos, level.random);
                level.getBlockState(oreLitPos).randomTick(level, oreLitPos, level.random);
                level.getBlockState(twigsLitPos).randomTick(level, twigsLitPos, level.random);
                level.getBlockState(sludgeLitPos).randomTick(level, sludgeLitPos, level.random);
                level.getBlockState(debrisDarkPos).randomTick(level, debrisDarkPos, level.random);

                BlockState debrisAfter = level.getBlockState(debrisLitPos);
                helper.assertTrue(debrisAfter.is(FHBlocks.BESNOWED_DEBRIS.get())
                        && debrisAfter.getValue(SnowLayerBlock.LAYERS) == 2,
                        "lit besnowed debris must lose 1 layer, got " + debrisAfter);
                BlockState oreAfter = level.getBlockState(oreLitPos);
                helper.assertTrue(oreAfter.is(FHBlocks.CONDENSED_IRON_ORE.get())
                        && oreAfter.getValue(SnowLayerBlock.LAYERS) == 1,
                        "lit condensed ore must lose 1 layer, got " + oreAfter);
                helper.assertTrue(level.getBlockState(twigsLitPos).isAir(),
                        "1-layer lit besnowed twigs must melt to air");
                BlockState sludgeAfter = level.getBlockState(sludgeLitPos);
                helper.assertTrue(sludgeAfter.is(FHBlocks.IRON_SLUDGE.get())
                        && sludgeAfter.getValue(SnowLayerBlock.LAYERS) == 1,
                        "lit iron sludge must lose 1 layer, got " + sludgeAfter);
                BlockState darkAfter = level.getBlockState(debrisDarkPos);
                helper.assertTrue(darkAfter.is(FHBlocks.BESNOWED_DEBRIS.get())
                        && darkAfter.getValue(SnowLayerBlock.LAYERS) == 3,
                        "unlit besnowed debris must keep all 3 layers, got " + darkAfter);
                helper.succeed();
            } finally {
                for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, dropBounds)) {
                    item.discard();
                }
                coldField.close();
                cleanup.close();
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_thaw_rate_and_config", timeoutTicks = 160)
    public static void ambientWarmThawDecoupledFromAccumulationConfigAndScalesWithTemperature(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        int size = 12;
        BlockPos origin = findOpenSkyOrigin(helper, 32, 112, size, size);

        helper.assertTrue(SnowAccumulationRules.ambientThawChance(1.9) == 0.0,
                "ambient thaw chance must be 0 below melting threshold");
        helper.assertTrue(Math.abs(SnowAccumulationRules.ambientThawChance(2.0)
                - SnowAccumulationRules.AMBIENT_THAW_MIN_CHANCE) < 1.0e-6,
                "ambient thaw chance at 2 C must match minimum chance");
        helper.assertTrue(SnowAccumulationRules.ambientThawChance(3.0)
                < SnowAccumulationRules.ambientThawChance(10.0),
                "ambient thaw chance must rise with temperature between 3 C and 10 C");
        helper.assertTrue(SnowAccumulationRules.ambientThawChance(10.0)
                < SnowAccumulationRules.ambientThawChance(20.0),
                "ambient thaw chance must rise with temperature between 10 C and 20 C");
        helper.assertTrue(Math.abs(SnowAccumulationRules.ambientThawChance(20.0) - 1.0) < 1.0e-6,
                "ambient thaw chance must reach 1.0 at 20 C");

        try (BlockCleanup cleanup = new BlockCleanup(level);
             WeatherScope ignoredClear = WeatherScope.clear(level);
             ClimateHourScope ignoredWarm = ClimateHourScope.warm(level, 0.0F)) {
            for (int dx = 0; dx < size; dx++) {
                for (int dz = 0; dz < size; dz++) {
                    cleanup.place(origin.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                    cleanup.place(origin.offset(dx, 1, dz), snowLayers(5));
                }
            }
            LevelChunk chunk = level.getChunkAt(origin);
            BlockPos centerPos = origin.offset(size / 2, 1, size / 2);

            double baselineOffset;
            try (WorldTempScope ignoredZero = WorldTempScope.set(level, 0.0F)) {
                baselineOffset = WorldTemperature.getTempAtBlock(level, centerPos, SURROUNDINGS);
            }

            // Part A: Ambient thaw through tickAfterThunder must not depend on snowAccumulationDifficulty.
            FHConfig.SERVER.WORLDGEN.enableSnowAccumulationDuringWeather.set(false);
            FHConfig.SERVER.WORLDGEN.snowAccumulationDifficulty.set(1_000_000);
            try (WorldTempScope ignoredHot = WorldTempScope.set(level, (float) (20.0 - baselineOffset))) {
                for (int tick = 0; tick < 320; tick++) {
                    ClimateBlockUpdates.tickAfterThunder(level, chunk, 3);
                }
            }
            int decoupledMelted = (size * size * 5) - countSnowLayers(level, origin, size);
            helper.assertTrue(decoupledMelted >= 15,
                    "ambient warm thaw must stay active even when snowAccumulationDifficulty is 1,000,000, melted="
                            + decoupledMelted);

            // Part B: Higher temperature must melt significantly faster than barely above freezing.
            int coolMelted;
            try (WorldTempScope ignoredCool = WorldTempScope.set(level, (float) (3.0 - baselineOffset))) {
                double coolTemp = WorldTemperature.getTempAtBlock(level, centerPos, SURROUNDINGS);
                helper.assertTrue(coolTemp >= 2.5 && coolTemp <= 3.5,
                        "cool thaw fixture must sit near 3 C, got " + coolTemp);
                for (int dx = 0; dx < size; dx++) {
                    for (int dz = 0; dz < size; dz++) {
                        level.setBlockAndUpdate(origin.offset(dx, 1, dz), snowLayers(5));
                    }
                }
                Random random = new Random(777L);
                for (int step = 0; step < 300; step++) {
                    int x = origin.getX() + random.nextInt(size);
                    int z = origin.getZ() + random.nextInt(size);
                    SnowAccumulationRules.tryScheduledAmbientThaw(level, chunk, x, z);
                }
                coolMelted = (size * size * 5) - countSnowLayers(level, origin, size);
            }

            int hotMelted;
            try (WorldTempScope ignoredHot = WorldTempScope.set(level, (float) (20.0 - baselineOffset))) {
                double hotTemp = WorldTemperature.getTempAtBlock(level, centerPos, SURROUNDINGS);
                helper.assertTrue(hotTemp >= 19.0,
                        "hot thaw fixture must reach >= 19 C, got " + hotTemp);
                for (int dx = 0; dx < size; dx++) {
                    for (int dz = 0; dz < size; dz++) {
                        level.setBlockAndUpdate(origin.offset(dx, 1, dz), snowLayers(5));
                    }
                }
                Random random = new Random(777L);
                for (int step = 0; step < 300; step++) {
                    int x = origin.getX() + random.nextInt(size);
                    int z = origin.getZ() + random.nextInt(size);
                    SnowAccumulationRules.tryScheduledAmbientThaw(level, chunk, x, z);
                }
                hotMelted = (size * size * 5) - countSnowLayers(level, origin, size);
            }

            helper.assertTrue(coolMelted >= 40 && coolMelted <= 160,
                    "3 C thaw over 300 probes must melt gently (~90 layers), got " + coolMelted);
            helper.assertTrue(hotMelted >= 250,
                    "20 C thaw over 300 probes must melt at full rate (~300 layers), got " + hotMelted);
            helper.assertTrue(hotMelted > (coolMelted * 2),
                    "20 C thaw must be more than 2x faster than 3 C thaw: hot=" + hotMelted
                            + ", cool=" + coolMelted);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snow_accum_boundary_and_alloc", timeoutTicks = 160)
    public static void chunkBoundarySafetyAndZeroWarmAllocation(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        int size = 12;
        int center = size / 2;
        BlockPos origin = findOpenSkyOrigin(helper, 64, 80, size, size);

        try (BlockCleanup cleanup = new BlockCleanup(level);
             BiomeScope ignoredBiome = BiomeScope.snowyPlains(level, origin, size + 2, size + 2);
             WeatherScope ignoredWeather = WeatherScope.storm(level)) {
            for (int dx = 0; dx < size; dx++) {
                for (int dz = 0; dz < size; dz++) {
                    cleanup.place(origin.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                    cleanup.place(origin.offset(dx, 1, dz), snowLayers(SnowAccumulationRules.MAX_EXTRA_SNOW_LAYERS));
                }
            }
            // Add a 3-block solid wall so active-pick profiling exercises obstacle lee and windward banking.
            for (int along = -1; along <= 1; along++) {
                for (int dy = 1; dy <= 3; dy++) {
                    cleanup.place(origin.offset(center, dy, center + along), Blocks.STONE.defaultBlockState());
                }
            }

            LevelChunk chunk = level.getChunkAt(origin);
            int sampleX = origin.getX() + 2;
            int sampleZ = origin.getZ() + 2;
            int loadedBefore = level.getChunkSource().getLoadedChunksCount();

            try (TemperatureField ignoredCold = TemperatureField.at(level, "alloc_cold",
                    origin.offset(center, 1, center), 20.0, -25.0)) {
                BlockPos.MutableBlockPos reusablePos = new BlockPos.MutableBlockPos(sampleX, origin.getY() + 1, sampleZ);
                // Warm up caches and C2 JIT across all fast paths before measuring allocations and timing.
                for (int i = 0; i < 4000; i++) {
                    SnowAccumulationRules.samplePhaseWind(level, chunk, sampleX, sampleZ);
                    WorldTemperature.getTempAtBlock(level, reusablePos, SURROUNDINGS);
                    SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, sampleX, sampleZ);
                    SnowAccumulationRules.tryScheduledAmbientThaw(level, chunk, sampleX, sampleZ);
                }
                if (ALLOCATION_COUNTER != null) {
                    for (int i = 0; i < 32; i++) {
                        ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes();
                    }
                }
                int loadedAfter = level.getChunkSource().getLoadedChunksCount();
                helper.assertTrue(loadedAfter == loadedBefore,
                        "snow accumulation and thaw must never force-load chunks: before="
                                + loadedBefore + ", after=" + loadedAfter);

                int iterations = 1000;

                long phaseBytes = 0L;
                long tempBytes = 0L;
                long saturatedExtraBytes = 0L;
                long coldThawBytes = 0L;

                long phaseStartNs = System.nanoTime();
                long beforePhase = ALLOCATION_COUNTER != null ? ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() : 0L;
                double phaseSum = 0.0;
                for (int i = 0; i < iterations; i++) {
                    phaseSum += SnowAccumulationRules.samplePhaseWind(level, chunk, sampleX, sampleZ);
                }
                if (ALLOCATION_COUNTER != null) {
                    phaseBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforePhase;
                }
                long phaseNs = System.nanoTime() - phaseStartNs;

                long tempStartNs = System.nanoTime();
                long beforeTemp = ALLOCATION_COUNTER != null ? ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() : 0L;
                double tempSum = 0.0;
                for (int i = 0; i < iterations; i++) {
                    tempSum += WorldTemperature.getTempAtBlock(level, reusablePos, SURROUNDINGS);
                }
                if (ALLOCATION_COUNTER != null) {
                    tempBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforeTemp;
                }
                long tempNs = System.nanoTime() - tempStartNs;

                long satStartNs = System.nanoTime();
                long beforeSat = ALLOCATION_COUNTER != null ? ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() : 0L;
                for (int i = 0; i < iterations; i++) {
                    SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, sampleX, sampleZ);
                }
                if (ALLOCATION_COUNTER != null) {
                    saturatedExtraBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforeSat;
                }
                long satNs = System.nanoTime() - satStartNs;

                long coldThawStartNs = System.nanoTime();
                long beforeColdThaw = ALLOCATION_COUNTER != null
                        ? ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() : 0L;
                for (int i = 0; i < iterations; i++) {
                    SnowAccumulationRules.tryScheduledAmbientThaw(level, chunk, sampleX, sampleZ);
                }
                if (ALLOCATION_COUNTER != null) {
                    coldThawBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforeColdThaw;
                }
                long coldThawNs = System.nanoTime() - coldThawStartNs;

                // Warm up and measure active mid-storm 2-layer picks on the walled field.
                Random warmupRandom = new Random(101L);
                for (int round = 0; round < 4; round++) {
                    for (int dx = 0; dx < size; dx++) {
                        for (int dz = 0; dz < size; dz++) {
                            BlockPos pos = origin.offset(dx, 1, dz);
                            if (level.getBlockState(pos).is(Blocks.SNOW)) {
                                level.setBlockAndUpdate(pos, snowLayers(2));
                            }
                        }
                    }
                    for (int i = 0; i < 64; i++) {
                        int x = origin.getX() + warmupRandom.nextInt(size);
                        int z = origin.getZ() + warmupRandom.nextInt(size);
                        SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, x, z);
                    }
                }
                for (int dx = 0; dx < size; dx++) {
                    for (int dz = 0; dz < size; dz++) {
                        BlockPos pos = origin.offset(dx, 1, dz);
                        if (level.getBlockState(pos).is(Blocks.SNOW)) {
                            level.setBlockAndUpdate(pos, snowLayers(2));
                        }
                    }
                }
                int activePicks = 64;
                int[] pickX = new int[activePicks];
                int[] pickZ = new int[activePicks];
                Random pickRandom = new Random(202L);
                for (int i = 0; i < activePicks; i++) {
                    int dx = pickRandom.nextInt(size);
                    int dz = pickRandom.nextInt(size);
                    if (dx == center && Math.abs(dz - center) <= 1) {
                        dx = 2;
                    }
                    pickX[i] = origin.getX() + dx;
                    pickZ[i] = origin.getZ() + dz;
                }
                long activeAccumBytes = 0L;
                int activeAccumPlaced = 0;
                long activeAccumStartNs = System.nanoTime();
                long beforeActiveAccum = ALLOCATION_COUNTER != null
                        ? ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() : 0L;
                for (int i = 0; i < activePicks; i++) {
                    if (SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, pickX[i], pickZ[i])) {
                        activeAccumPlaced++;
                    }
                }
                if (ALLOCATION_COUNTER != null) {
                    activeAccumBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforeActiveAccum;
                }
                long activeAccumNs = System.nanoTime() - activeAccumStartNs;

                // Measure bare setBlockAndUpdate baseline to separate search cost from Minecraft block mutation cost.
                long baselineSetBytes = 0L;
                BlockState layerTwo = snowLayers(2);
                BlockState layerThree = snowLayers(3);
                long baselineStartNs = System.nanoTime();
                long beforeBaseline = ALLOCATION_COUNTER != null
                        ? ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() : 0L;
                for (int i = 0; i < activePicks; i++) {
                    BlockPos pos = new BlockPos(pickX[i], origin.getY() + 1, pickZ[i]);
                    BlockState next = level.getBlockState(pos).equals(layerTwo) ? layerThree : layerTwo;
                    level.setBlockAndUpdate(pos, next);
                }
                if (ALLOCATION_COUNTER != null) {
                    baselineSetBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforeBaseline;
                }
                long baselineNs = System.nanoTime() - baselineStartNs;

                FHMain.LOGGER.info(
                        "SnowAccumulation profile (cold): phaseWind={} us/call ({} B total), "
                                + "getTempAtBlock={} us/call ({} B total), "
                                + "saturatedExtraSnow={} us/pick ({} B total), "
                                + "coldNoOpThaw={} us/pick ({} B total), "
                                + "activeExtraSnow={} us/pick ({} B/pick), "
                                + "baselineSetBlock={} us/call ({} B/call)",
                        String.format("%.2f", phaseNs / (iterations * 1000.0)), phaseBytes,
                        String.format("%.2f", tempNs / (iterations * 1000.0)), tempBytes,
                        String.format("%.2f", satNs / (iterations * 1000.0)), saturatedExtraBytes,
                        String.format("%.2f", coldThawNs / (iterations * 1000.0)), coldThawBytes,
                        String.format("%.2f", activeAccumNs / (activePicks * 1000.0)), activeAccumBytes / activePicks,
                        String.format("%.2f", baselineNs / (activePicks * 1000.0)), baselineSetBytes / activePicks);

                helper.assertTrue(Double.isFinite(phaseSum) && Double.isFinite(tempSum),
                        "profiled sums must stay finite");
                helper.assertTrue(activeAccumPlaced == activePicks,
                        "expected all 64 mid-storm picks to place snow, placed=" + activeAccumPlaced);
                if (ALLOCATION_COUNTER != null) {
                    helper.assertTrue(phaseBytes == 0L,
                            "warm samplePhaseWind must allocate 0 B, got " + phaseBytes + " B");
                    helper.assertTrue(tempBytes == 0L,
                            "warm WorldTemperature.getTempAtBlock must allocate 0 B, got " + tempBytes + " B");
                    helper.assertTrue(saturatedExtraBytes == 0L,
                            "saturated 5-layer tryAccumulateExtraSnow must allocate 0 B, got "
                                    + saturatedExtraBytes + " B");
                    helper.assertTrue(coldThawBytes == 0L,
                            "warm cold tryScheduledAmbientThaw must allocate 0 B, got " + coldThawBytes + " B");
                }
            }

            // Measure active warm 3-layer ambient thaw picks with no cold TemperatureField active.
            try (ClimateHourScope ignoredWarm = ClimateHourScope.warm(level, 0.0F);
                 WorldTempScope ignoredWorldTemp = WorldTempScope.set(level, 25.0F)) {
                int activePicks = 64;
                int[] pickX = new int[activePicks];
                int[] pickZ = new int[activePicks];
                Random pickRandom = new Random(303L);
                for (int i = 0; i < activePicks; i++) {
                    int dx = pickRandom.nextInt(size);
                    int dz = pickRandom.nextInt(size);
                    if (dx == center && Math.abs(dz - center) <= 1) {
                        dx = 2;
                    }
                    pickX[i] = origin.getX() + dx;
                    pickZ[i] = origin.getZ() + dz;
                }
                for (int round = 0; round < 4; round++) {
                    for (int dx = 0; dx < size; dx++) {
                        for (int dz = 0; dz < size; dz++) {
                            BlockPos pos = origin.offset(dx, 1, dz);
                            if (level.getBlockState(pos).is(Blocks.SNOW)) {
                                level.setBlockAndUpdate(pos, snowLayers(3));
                            }
                        }
                    }
                    for (int i = 0; i < activePicks; i++) {
                        SnowAccumulationRules.tryAmbientThaw(level, chunk, pickX[i], pickZ[i]);
                    }
                }
                for (int dx = 0; dx < size; dx++) {
                    for (int dz = 0; dz < size; dz++) {
                        BlockPos pos = origin.offset(dx, 1, dz);
                        if (level.getBlockState(pos).is(Blocks.SNOW)) {
                            level.setBlockAndUpdate(pos, snowLayers(3));
                        }
                    }
                }
                long activeThawBytes = 0L;
                int activeThawRemoved = 0;
                long activeThawStartNs = System.nanoTime();
                long beforeActiveThaw = ALLOCATION_COUNTER != null
                        ? ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() : 0L;
                for (int i = 0; i < activePicks; i++) {
                    if (SnowAccumulationRules.tryAmbientThaw(level, chunk, pickX[i], pickZ[i])) {
                        activeThawRemoved++;
                    }
                }
                if (ALLOCATION_COUNTER != null) {
                    activeThawBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforeActiveThaw;
                }
                long activeThawNs = System.nanoTime() - activeThawStartNs;
                helper.assertTrue(activeThawRemoved == activePicks,
                        "expected all 64 mid-thaw picks to peel snow, removed=" + activeThawRemoved);
                FHMain.LOGGER.info(
                        "SnowAccumulation profile (warm): activeAmbientThaw={} us/pick ({} B/pick, incl setBlockAndUpdate)",
                        String.format("%.2f", activeThawNs / (activePicks * 1000.0)), activeThawBytes / activePicks);
            }
        }
        helper.succeed();
    }

    private static double leeLiftOverField(ServerLevel level, BlockPos origin, int fieldSize, int center,
                                           double windX, double windZ, double perpX, double perpZ) {
        int fieldLayers = 0;
        int fieldCount = 0;
        for (int dx = 0; dx < fieldSize; dx++) {
            for (int dz = 0; dz < fieldSize; dz++) {
                BlockState state = level.getBlockState(origin.offset(dx, 1, dz));
                if (state.is(Blocks.STONE)) {
                    continue;
                }
                fieldLayers += state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
                fieldCount++;
            }
        }
        int leeLayers = 0;
        int leeCount = 0;
        for (int dist = 1; dist <= 2; dist++) {
            for (int alongWall = -1; alongWall <= 1; alongWall++) {
                int dx = center + (int) Math.round((windX * dist) + (perpX * alongWall));
                int dz = center + (int) Math.round((windZ * dist) + (perpZ * alongWall));
                BlockState state = level.getBlockState(origin.offset(dx, 1, dz));
                if (!state.is(Blocks.STONE)) {
                    leeLayers += state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
                    leeCount++;
                }
            }
        }
        double meanField = fieldLayers / (double) fieldCount;
        double meanLee = leeLayers / (double) leeCount;
        return meanLee - meanField;
    }

    private static int countSnowLayers(ServerLevel level, BlockPos origin, int size) {
        int total = 0;
        for (int dx = 0; dx < size; dx++) {
            for (int dz = 0; dz < size; dz++) {
                BlockState state = level.getBlockState(origin.offset(dx, 1, dz));
                if (state.is(Blocks.SNOW)) {
                    total += state.getValue(SnowLayerBlock.LAYERS);
                }
            }
        }
        return total;
    }

    private static BlockState snowLayers(int layers) {
        return Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
    }

    private static BlockPos findOpenSkyOrigin(GameTestHelper helper, int offsetX, int offsetZ, int width, int depth) {
        ServerLevel level = helper.getLevel();
        BlockPos raw = helper.absolutePos(new BlockPos(offsetX, 0, offsetZ));
        int baseX = (raw.getX() >> 4) << 4;
        int baseZ = (raw.getZ() >> 4) << 4;
        int maxSurfaceY = level.getMinBuildHeight();
        int halo = SnowAccumulationRules.LEE_MAX_DISTANCE + 2;
        for (int dx = -halo; dx < width + halo; dx += 4) {
            for (int dz = -halo; dz < depth + halo; dz += 4) {
                int worldX = baseX + dx;
                int worldZ = baseZ + dz;
                LevelChunk chunk = level.getChunkSource().getChunkNow(worldX >> 4, worldZ >> 4);
                if (chunk == null) {
                    continue;
                }
                int surfaceY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, worldX & 15, worldZ & 15);
                if (surfaceY > maxSurfaceY) {
                    maxSurfaceY = surfaceY;
                }
            }
        }
        int clearSectionY = ((Math.max(160, maxSurfaceY + 32)) >> 4) << 4;
        return new BlockPos(baseX, clearSectionY, baseZ);
    }

    private static ThreadMXBean findAllocationCounter() {
        var bean = ManagementFactory.getThreadMXBean();
        if (bean instanceof ThreadMXBean extended && extended.isThreadAllocatedMemorySupported()) {
            if (!extended.isThreadAllocatedMemoryEnabled()) {
                extended.setThreadAllocatedMemoryEnabled(true);
            }
            return extended;
        }
        return null;
    }

    private static final class BlockCleanup implements AutoCloseable {
        private final ServerLevel level;
        private final Map<BlockPos, BlockState> originals = new LinkedHashMap<>();

        BlockCleanup(ServerLevel level) {
            this.level = level;
        }

        void place(BlockPos pos, BlockState state) {
            BlockPos immutable = pos.immutable();
            this.originals.putIfAbsent(immutable, this.level.getBlockState(immutable));
            this.level.setBlockAndUpdate(immutable, state);
        }

        @Override
        public void close() {
            List<Map.Entry<BlockPos, BlockState>> entries = new ArrayList<>(this.originals.entrySet());
            for (int index = entries.size() - 1; index >= 0; index--) {
                Map.Entry<BlockPos, BlockState> entry = entries.get(index);
                this.level.setBlockAndUpdate(entry.getKey(), entry.getValue());
            }
        }
    }

    private static final class TemperatureField implements AutoCloseable {
        private final ServerLevel level;
        private final ThermalFieldKey key;

        private TemperatureField(ServerLevel level, ThermalFieldKey key) {
            this.level = level;
            this.key = key;
        }

        static TemperatureField at(ServerLevel level, String name, BlockPos center, double radius, double tempC) {
            return at(level, name, center, radius, tempC, 10_000);
        }

        static TemperatureField at(ServerLevel level, String name, BlockPos center,
                                   double radius, double tempC, int priority) {
            ThermalFieldKey key = new ThermalFieldKey(
                    new ResourceLocation("frostedheart", "snow_accum_test_" + name), 0, center.asLong(), 0);
            MinecraftGameplayFields.upsertSphere(level, key, priority, ThermalAnalyticField.CombineMode.OVERRIDE,
                    center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5, radius, tempC);
            return new TemperatureField(level, key);
        }

        @Override
        public void close() {
            MinecraftGameplayFields.remove(this.level, this.key);
        }
    }

    private static final class WeatherScope implements AutoCloseable {
        private final ServerLevel level;
        private final ServerLevelData data;
        private final boolean raining;
        private final boolean thundering;
        private final int clearTime;
        private final int rainTime;
        private final int thunderTime;
        private final float rainLevel;
        private final boolean snowEnabled;
        private final int snowDifficulty;
        private final int randomTickSpeed;

        private WeatherScope(ServerLevel level, boolean storm) {
            this.level = level;
            this.data = (ServerLevelData) level.getLevelData();
            this.raining = this.data.isRaining();
            this.thundering = this.data.isThundering();
            this.clearTime = this.data.getClearWeatherTime();
            this.rainTime = this.data.getRainTime();
            this.thunderTime = this.data.getThunderTime();
            this.rainLevel = level.getRainLevel(1.0F);
            this.snowEnabled = FHConfig.SERVER.WORLDGEN.enableSnowAccumulationDuringWeather.get();
            this.snowDifficulty = FHConfig.SERVER.WORLDGEN.snowAccumulationDifficulty.get();
            this.randomTickSpeed = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
            FHConfig.SERVER.WORLDGEN.enableSnowAccumulationDuringWeather.set(true);
            FHConfig.SERVER.WORLDGEN.snowAccumulationDifficulty.set(16);
            if (storm) {
                level.setWeatherParameters(0, 1200, true, false);
                level.setRainLevel(1.0F);
            } else {
                level.setWeatherParameters(1200, 0, false, false);
                level.setRainLevel(0.0F);
            }
        }

        static WeatherScope storm(ServerLevel level) {
            return new WeatherScope(level, true);
        }

        static WeatherScope clear(ServerLevel level) {
            return new WeatherScope(level, false);
        }

        @Override
        public void close() {
            FHConfig.SERVER.WORLDGEN.enableSnowAccumulationDuringWeather.set(this.snowEnabled);
            FHConfig.SERVER.WORLDGEN.snowAccumulationDifficulty.set(this.snowDifficulty);
            this.data.setRaining(this.raining);
            this.data.setThundering(this.thundering);
            this.data.setClearWeatherTime(this.clearTime);
            this.data.setRainTime(this.rainTime);
            this.data.setThunderTime(this.thunderTime);
            this.level.setRainLevel(this.rainLevel);
            this.level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING)
                    .set(this.randomTickSpeed, this.level.getServer());
        }
    }

    private static final class ClimateHourScope implements AutoCloseable {
        private final DayClimateData.HourData hourData;
        private final int savedPacked;

        private ClimateHourScope(DayClimateData.HourData hourData, float tempC, ClimateType type) {
            this.hourData = hourData;
            this.savedPacked = hourData != null ? hourData.pack() : 0;
            if (hourData != null) {
                hourData.unpack(new DayClimateData.HourData(tempC, type, hourData.getWindSpeed()).pack());
            }
        }

        static ClimateHourScope warm(ServerLevel level, float tempC) {
            WorldClimate climate = WorldClimate.get(level);
            DayClimateData.HourData hourData = climate != null ? climate.getHourData() : null;
            return new ClimateHourScope(hourData, tempC, ClimateType.NONE);
        }

        @Override
        public void close() {
            if (this.hourData != null) {
                this.hourData.unpack(this.savedPacked);
            }
        }
    }

    private static final class WorldTempScope implements AutoCloseable {
        private final ServerLevel level;
        private final Float previous;
        private final boolean hadPrevious;

        private WorldTempScope(ServerLevel level, float tempC) {
            this.level = level;
            this.hadPrevious = WorldTemperature.worldCache.containsKey(level);
            this.previous = WorldTemperature.worldCache.put(level, tempC);
        }

        static WorldTempScope set(ServerLevel level, float tempC) {
            return new WorldTempScope(level, tempC);
        }

        @Override
        public void close() {
            if (this.hadPrevious) {
                WorldTemperature.worldCache.put(this.level, this.previous);
            } else {
                WorldTemperature.worldCache.remove(this.level);
            }
        }
    }

    private static final class BiomeScope implements AutoCloseable {
        private final List<LevelChunk> chunks = new ArrayList<>();
        private final List<List<PalettedContainerRO<Holder<Biome>>>> savedBiomes = new ArrayList<>();

        static BiomeScope snowyPlains(ServerLevel level, BlockPos origin, int width, int depth) throws Exception {
            BiomeScope scope = new BiomeScope();
            Holder<Biome> snowy = level.registryAccess().registryOrThrow(Registries.BIOME)
                    .getHolderOrThrow(Biomes.SNOWY_PLAINS);
            int minChunkX = (origin.getX() - 4) >> 4;
            int maxChunkX = (origin.getX() + width + 4) >> 4;
            int minChunkZ = (origin.getZ() - 4) >> 4;
            int maxChunkZ = (origin.getZ() + depth + 4) >> 4;
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    LevelChunk chunk = level.getChunk(cx, cz);
                    List<PalettedContainerRO<Holder<Biome>>> saved = new ArrayList<>();
                    for (LevelChunkSection section : chunk.getSections()) {
                        saved.add(section.getBiomes());
                    }
                    scope.chunks.add(chunk);
                    scope.savedBiomes.add(saved);
                    chunk.fillBiomesFromNoise((x, y, z, sampler) -> snowy,
                            level.getChunkSource().randomState().sampler());
                }
            }
            return scope;
        }

        @Override
        public void close() throws Exception {
            Field biomesField = findBiomesField();
            for (int c = 0; c < this.chunks.size(); c++) {
                LevelChunkSection[] sections = this.chunks.get(c).getSections();
                List<PalettedContainerRO<Holder<Biome>>> saved = this.savedBiomes.get(c);
                for (int s = 0; s < sections.length; s++) {
                    biomesField.set(sections[s], saved.get(s));
                }
            }
        }

        void closeQuietly() {
            try {
                close();
            } catch (Exception ignored) {
                // Best-effort biome restore on async GameTest exit.
            }
        }

        private static Field findBiomesField() throws NoSuchFieldException {
            for (Field field : LevelChunkSection.class.getDeclaredFields()) {
                if (PalettedContainerRO.class.equals(field.getType())) {
                    field.setAccessible(true);
                    return field;
                }
            }
            Field fallback = LevelChunkSection.class.getDeclaredField("biomes");
            fallback.setAccessible(true);
            return fallback;
        }
    }
}
