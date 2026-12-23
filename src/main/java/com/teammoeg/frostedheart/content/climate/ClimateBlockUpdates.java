/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate;

import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.content.climate.block.IcicleBlock;
import com.teammoeg.frostedheart.content.climate.data.PlantTempData;
import com.teammoeg.frostedheart.content.climate.data.StateTransitionData;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeafRules;
import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeaves;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftPhaseController;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;

/** Main-thread climate gameplay, with extra weather snow after the chunk's random samples. */
public final class ClimateBlockUpdates {
    private static final java.util.function.Predicate<BlockState> CLIMATE_RANDOM_ELIGIBILITY =
            ClimateBlockUpdates::needsClimateRandomTick;
    private ClimateBlockUpdates() {}

    private static boolean needsClimateRandomTick(BlockState state) {
        var phase = StateTransitionData.getData(state);
        return phase != null && phase.hasRandomTransitions()
                || IcicleBlock.canGrowRootFrom(state)
                || SnowyLeaves.isSnowableLeaf(state);
    }

    public static void tickAfterThunder(ServerLevel level, LevelChunk pChunk, int pRandomTickSpeed)
    {
        final long now = level.getGameTime();
        ChunkPos chunkpos = pChunk.getPos();
        // ConfigValue.get() 为 spec 值表查询：同一 tick 内配置恒定，hoist 到局部变量
        int tempBlockstateUpdateIntervalTicks = FHConfig.SERVER.CLIMATE.tempBlockstateUpdateIntervalTicks.get();

        WorldClimate wc = WorldClimate.get(level);

        boolean updateTempBlock = (now + chunkpos.x + chunkpos.z)
                % tempBlockstateUpdateIntervalTicks == 0;

        int i = chunkpos.getMinBlockX();
        int j = chunkpos.getMinBlockZ();
        boolean isSnowing = pRandomTickSpeed > 0
                && (wc == null ? level.isRaining() : wc.getClimate(chunkpos).isSnowyOrBlizzard());

        level.getProfiler().popPush("weather");
        if (pRandomTickSpeed > 0 && updateTempBlock)
        {
            // With a fixed number of picks per tick the position generator repeats and never reaches some columns.
            if (level.random.nextBoolean())
            {
                level.getBlockRandomPos(i, 0, j, 15);
            }
            BlockPos blockpos1 = level.getHeightmapPos(
                    Heightmap.Types.MOTION_BLOCKING,
                    level.getBlockRandomPos(i, 0, j, 15));
            // Empty heightmap columns resolve to the dimension's minimum build height.
            // Do not move below it: dimensions such as the End use 0 rather than -64.
            BlockPos blockpos2 = blockpos1.getY() > level.getMinBuildHeight()
                    ? blockpos1.below()
                    : blockpos1;

            BlockState surface = pChunk.getBlockState(blockpos2);
            com.teammoeg.frostedheart.content.climate.block.EaveIcicleBlock.randomRoofTick(
                    level, blockpos2, isSnowing, pRandomTickSpeed, tempBlockstateUpdateIntervalTicks, level.random);
            if (surface.is(Blocks.WATER)) {
                MinecraftThermalInput.tryMaterialPhaseAtRandomTick(level, pChunk, blockpos2, surface);
            }

            if (isSnowing)
            {
                Biome biome = CUtils.fastGetBiome(pChunk, blockpos2).value();
                int i1 = level.getGameRules().getInt(GameRules.RULE_SNOW_ACCUMULATION_HEIGHT);
                if (i1 > 0)
                {
                    SnowAccumulationRules.tryAccumulateBaseSnow(level, pChunk, blockpos1.getX(), blockpos1.getZ(), i1);
                }

                Biome.Precipitation biome$precipitation = biome.getPrecipitationAt(blockpos2);
                if (biome$precipitation != Biome.Precipitation.NONE)
                {
                    BlockState blockstate3 = level.getBlockState(blockpos2);
                    blockstate3.getBlock().handlePrecipitation(blockstate3, level, blockpos2, biome$precipitation);
                }
            }
        }

        // Add temperature profiler section

        // Continue with tickBlocks section
        level.getProfiler().popPush("tickBlocks");

        // Now manually implement the tickBlocks section from the original method
        if (pRandomTickSpeed > 0)
        {
            LevelChunkSection[] alevelchunksection = pChunk.getSections();

            for (int l = 0; l < alevelchunksection.length; ++l)
            {
                LevelChunkSection levelchunksection = alevelchunksection[l];
                if (levelchunksection.isRandomlyTicking()
                        || levelchunksection.getStates().maybeHas(CLIMATE_RANDOM_ELIGIBILITY))
                {
                    int j1 = pChunk.getSectionYFromSectionIndex(l);
                    int k1 = SectionPos.sectionToBlockCoord(j1);

                    for (int l1 = 0; l1 < pRandomTickSpeed; ++l1)
                    {
                        BlockPos blockpos3 = level.getBlockRandomPos(i, k1, j, 15);
                        level.getProfiler().push("randomTick");

                        BlockState blockstate2 = levelchunksection.getBlockState(
                                blockpos3.getX() - i,
                                blockpos3.getY() - k1,
                                blockpos3.getZ() - j);

                        boolean handled = false;

                        // Fast gate custom block state transition logic:
                        // only enter the method if this state actually has transition data.
                        StateTransitionData std = StateTransitionData.getData(blockstate2);
                        if (std != null && std.hasRandomTransitions())
                        {
                            if (SnowAccumulationRules.isManagedSurfaceSnow(level, pChunk, blockpos3, blockstate2)
                                    && !MinecraftThermalInput.isThermallyManagedSnow(level, pChunk, blockpos3))
                            {
                                SnowAccumulationRules.tryBlockLightThaw(level, pChunk, blockpos3, blockstate2);
                                handled = true;
                            }
                            else
                            {
                                handled = MinecraftThermalInput.tryMaterialPhaseAtRandomTick(level, pChunk, blockpos3, blockstate2)
                                        == MinecraftPhaseController.PhaseAttempt.CHANGED;
                            }
                        }

                        if (!handled && SnowyLeaves.isSnowableLeaf(blockstate2))
                        {
                            handled = SnowyLeafRules.randomTickLeaf(level, pChunk, blockpos3, blockstate2, isSnowing);
                        }

                        // Fast gate custom plant temperature logic:
                        // only enter the method if this block actually has plant temperature data.
                        if (!handled)
                        {
                            PlantTempData plantData = PlantTempData.getPlantData(blockstate2.getBlock());
                            if (plantData != null)
                            {
                                handled = updatePlantBasedOnTemperature(
                                        level, blockpos3, plantData);
                            }
                        }

                        if (!handled)
                        {
                            com.teammoeg.frostedheart.content.climate.block.IcicleBlock.randomRootTick(
                                    level, blockpos3, blockstate2, level.random);
                            //@khjxiaogu: omit randomtick from the original block if temperature modification occurred
                            if (blockstate2.isRandomlyTicking()
                                    || std != null && std.hasRandomTransitions()
                                    || IcicleBlock.canGrowRootFrom(blockstate2))
                            {
                                blockstate2.randomTick(level, blockpos3, level.random);
                            }

                            FluidState fluidstate = blockstate2.getFluidState();
                            if (fluidstate.isRandomlyTicking())
                            {
                                fluidstate.randomTick(level, blockpos3, level.random);
                            }
                        }

                        level.getProfiler().pop();
                    }
                }
            }
        }

        // Pop the final profiler section
        level.getProfiler().pop();
        updateWeatherSnow(level, pChunk, pRandomTickSpeed);
    }

    /** Additional weather snow accumulation and ambient warm thaw run here, after the chunk's random pass. */
    private static void updateWeatherSnow(ServerLevel level, LevelChunk chunk, int randomTickSpeed) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        if (FHConfig.SERVER.WORLDGEN.enableSnowAccumulationDuringWeather.get() && level.isRaining()) {
            int difficulty = FHConfig.SERVER.WORLDGEN.snowAccumulationDifficulty.get();
            if (level.random.nextInt(difficulty) == 0) {
                BlockPos column = level.getBlockRandomPos(minX, 0, minZ, 15);
                SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, column.getX(), column.getZ());
            }
        }
        if (randomTickSpeed > 0
                && level.random.nextInt(SnowAccumulationRules.AMBIENT_THAW_CHECK_INTERVAL) == 0) {
            int thawX = minX + level.random.nextInt(16);
            int thawZ = minZ + level.random.nextInt(16);
            SnowAccumulationRules.tryScheduledAmbientThaw(level, chunk, thawX, thawZ);
        }
    }

    // Plants should go separately
    private static boolean updatePlantBasedOnTemperature(ServerLevel level, BlockPos pos, PlantTempData selfData) {
        int heatCapacity = selfData.heatCapacity();
        if (!selfData.willDie() || heatCapacity <= 0) return false;
        var selfStatus = WorldTemperature.checkPlantStatus(level, pos, selfData);
        if (selfStatus.willDie() && level.getRandom().nextInt(heatCapacity) == 0)
        {
            var dead = selfData.dead();
            BlockPos belowPos = pos.below();
            BlockState belowBlockState = level.getBlockState(belowPos);

            if (dead == Blocks.DEAD_BUSH
                    && !belowBlockState.isAir()
                    && !belowBlockState.is(BlockTags.DEAD_BUSH_MAY_PLACE_ON))
            {
                level.setBlockAndUpdate(belowPos, Blocks.DIRT.defaultBlockState());
            }

            level.setBlockAndUpdate(pos, dead.defaultBlockState());
            return true;
        }
        return false;
    }


    /** Direct snow ticks keep the same material ownership guard as chunk samples. */
    public static void tickSnowLayer(BlockState state, ServerLevel level, BlockPos position) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
        var phase = MinecraftThermalInput.tryMaterialPhaseAtRandomTick(level, chunk, position, state);
        if (phase != MinecraftPhaseController.PhaseAttempt.GAMEPLAY) {
            return;
        }
        if (state.is(Blocks.SNOW) && MinecraftThermalInput.isThermallyManagedSnow(level, chunk, position)) {
            return;
        }
        SnowAccumulationRules.tryBlockLightThaw(level, chunk, position, state);
    }
}
