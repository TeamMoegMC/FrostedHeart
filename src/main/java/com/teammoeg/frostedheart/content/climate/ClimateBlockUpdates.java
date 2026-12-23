/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate;

import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.content.climate.block.EaveIcicleBlock;
import com.teammoeg.frostedheart.content.climate.block.IcicleBlock;
import com.teammoeg.frostedheart.content.climate.data.PlantTempData;
import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeafRules;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftPhaseController;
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

/**
 * Main-thread climate gameplay, with extra weather snow after the chunk's random samples.
 * The pass is split into small methods, so that a change of weather does not leave all of it running interpreted.
 */
public final class ClimateBlockUpdates {
    private ClimateBlockUpdates() {}

    /** Runs the pass with the weather and configuration of this moment. */
    public static void tickAfterThunder(ServerLevel level, LevelChunk chunk, int randomTickSpeed) {
        ClimatePassContext context = new ClimatePassContext();
        context.refresh(level);
        tickAfterThunder(level, chunk, randomTickSpeed, context);
    }

    public static void tickAfterThunder(
            ServerLevel level, LevelChunk chunk, int randomTickSpeed, ClimatePassContext context) {
        ChunkPos chunkPos = chunk.getPos();
        boolean snowing = randomTickSpeed > 0 && isSnowing(level, chunkPos, context);
        level.getProfiler().popPush("weather");
        if (randomTickSpeed > 0
                && (level.getGameTime() + chunkPos.x + chunkPos.z) % context.surfaceIntervalTicks == 0) {
            tickSurface(level, chunk, randomTickSpeed, snowing, context.surfaceIntervalTicks);
        }
        level.getProfiler().popPush("tickBlocks");
        if (randomTickSpeed > 0) {
            tickSections(level, chunk, randomTickSpeed, snowing);
        }
        level.getProfiler().pop();
        updateWeatherSnow(level, chunk, randomTickSpeed, context);
    }

    private static boolean isSnowing(ServerLevel level, ChunkPos chunkPos, ClimatePassContext context) {
        return context.climate == null
                ? level.isRaining()
                : context.climate.getClimate(chunkPos).isSnowyOrBlizzard();
    }

    private static void tickSurface(
            ServerLevel level, LevelChunk chunk, int randomTickSpeed, boolean snowing, int intervalTicks) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        // With a fixed number of picks per tick the position generator repeats and never reaches some columns.
        if (level.random.nextBoolean()) {
            level.getBlockRandomPos(minX, 0, minZ, 15);
        }
        BlockPos top = level.getHeightmapPos(
                Heightmap.Types.MOTION_BLOCKING, level.getBlockRandomPos(minX, 0, minZ, 15));
        // Empty heightmap columns resolve to the dimension's minimum build height.
        // Do not move below it: dimensions such as the End use 0 rather than -64.
        BlockPos ground = top.getY() > level.getMinBuildHeight() ? top.below() : top;
        BlockState surface = chunk.getBlockState(ground);
        EaveIcicleBlock.randomRoofTick(level, ground, snowing, randomTickSpeed, intervalTicks, level.random);
        if (surface.is(Blocks.WATER)) {
            MinecraftThermalInput.tryMaterialPhaseAtRandomTick(level, chunk, ground, surface);
        }
        if (snowing) {
            tickSnowySurface(level, chunk, top, ground);
        }
    }

    private static void tickSnowySurface(ServerLevel level, LevelChunk chunk, BlockPos top, BlockPos ground) {
        Biome biome = CUtils.fastGetBiome(chunk, ground).value();
        int accumulationHeight = level.getGameRules().getInt(GameRules.RULE_SNOW_ACCUMULATION_HEIGHT);
        if (accumulationHeight > 0) {
            SnowAccumulationRules.tryAccumulateBaseSnow(level, chunk, top.getX(), top.getZ(), accumulationHeight);
        }
        Biome.Precipitation precipitation = biome.getPrecipitationAt(ground);
        if (precipitation != Biome.Precipitation.NONE) {
            BlockState state = level.getBlockState(ground);
            state.getBlock().handlePrecipitation(state, level, ground, precipitation);
        }
    }

    private static void tickSections(ServerLevel level, LevelChunk chunk, int randomTickSpeed, boolean snowing) {
        LevelChunkSection[] sections = chunk.getSections();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section.hasOnlyAir()) {
                continue;
            }
            if (section.isRandomlyTicking() || (ClimateTickFlags.of(section) & ClimateTickFlags.SECTION_ELIGIBLE) != 0) {
                int minY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
                tickSection(level, chunk, section, minY, randomTickSpeed, snowing);
            }
        }
    }

    private static void tickSection(
            ServerLevel level, LevelChunk chunk, LevelChunkSection section, int minY, int randomTickSpeed, boolean snowing) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        for (int sample = 0; sample < randomTickSpeed; sample++) {
            BlockPos picked = level.getBlockRandomPos(minX, minY, minZ, 15);
            int x = picked.getX();
            int y = picked.getY();
            int z = picked.getZ();
            BlockState state = section.getBlockState(x - minX, y - minY, z - minZ);
            int flags = ClimateTickFlags.of(state);
            if (flags != 0) {
                // A separate position keeps the picked one local, so samples without a rule do not allocate.
                tickState(level, chunk, new BlockPos(x, y, z), state, flags, snowing);
            }
        }
    }

    /** Vanilla random ticks are skipped when a temperature rule has already handled the block. */
    private static void tickState(
            ServerLevel level, LevelChunk chunk, BlockPos position, BlockState state, int flags, boolean snowing) {
        if ((flags & ClimateTickFlags.TRANSITION) != 0 && tickTransition(level, chunk, position, state)) {
            return;
        }
        if ((flags & ClimateTickFlags.SNOWABLE_LEAF) != 0
                && SnowyLeafRules.randomTickLeaf(level, chunk, position, state, snowing)) {
            return;
        }
        if ((flags & ClimateTickFlags.PLANT) != 0 && tickPlant(level, position, state)) {
            return;
        }
        if ((flags & ClimateTickFlags.ICICLE_ROOT) != 0) {
            IcicleBlock.randomRootTick(level, position, state, level.random);
        }
        if ((flags & (ClimateTickFlags.RANDOM_BLOCK | ClimateTickFlags.TRANSITION | ClimateTickFlags.ICICLE_ROOT)) != 0) {
            state.randomTick(level, position, level.random);
        }
        if ((flags & ClimateTickFlags.RANDOM_FLUID) != 0) {
            state.getFluidState().randomTick(level, position, level.random);
        }
    }

    private static boolean tickTransition(ServerLevel level, LevelChunk chunk, BlockPos position, BlockState state) {
        if (SnowAccumulationRules.isManagedSurfaceSnow(level, chunk, position, state)
                && !MinecraftThermalInput.isThermallyManagedSnow(level, chunk, position)) {
            SnowAccumulationRules.tryBlockLightThaw(level, chunk, position, state);
            return true;
        }
        return MinecraftThermalInput.tryMaterialPhaseAtRandomTick(level, chunk, position, state)
                == MinecraftPhaseController.PhaseAttempt.CHANGED;
    }

    /** Additional weather snow accumulation and ambient warm thaw run here, after the chunk's random pass. */
    private static void updateWeatherSnow(
            ServerLevel level, LevelChunk chunk, int randomTickSpeed, ClimatePassContext context) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        if (context.accumulatesWeatherSnow && level.random.nextInt(context.weatherSnowDifficulty) == 0) {
            BlockPos column = level.getBlockRandomPos(minX, 0, minZ, 15);
            SnowAccumulationRules.tryAccumulateExtraSnow(level, chunk, column.getX(), column.getZ());
        }
        if (randomTickSpeed > 0
                && level.random.nextInt(SnowAccumulationRules.AMBIENT_THAW_CHECK_INTERVAL) == 0) {
            int thawX = minX + level.random.nextInt(16);
            int thawZ = minZ + level.random.nextInt(16);
            SnowAccumulationRules.tryScheduledAmbientThaw(level, chunk, thawX, thawZ);
        }
    }

    private static boolean tickPlant(ServerLevel level, BlockPos position, BlockState state) {
        PlantTempData plantData = PlantTempData.getPlantData(state.getBlock());
        return plantData != null && updatePlantBasedOnTemperature(level, position, plantData);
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
