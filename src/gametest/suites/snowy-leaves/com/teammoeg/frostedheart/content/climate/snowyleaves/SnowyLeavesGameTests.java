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

package com.teammoeg.frostedheart.content.climate.snowyleaves;

import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.SURROUNDINGS;

import com.sun.management.ThreadMXBean;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.ClimateBlockUpdates;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.ClimateType;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.DayClimateData;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GlowLichenBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * GameTests for snowy leaves blocks (vanilla block states untouched), waterlogging invariants, and canopy snow rules.
 * Covers thawing, silent updates, worldgen equivalence, and zero-allocation hot paths.
 */
@GameTestHolder("frostedheart_snowy_leaves")
@PrefixGameTestTemplate(false)
public final class SnowyLeavesGameTests {
    private static final ThreadMXBean ALLOCATION_COUNTER = findAllocationCounter();
    private static final ResourceKey<Biome> PLAINS_BIOME = ResourceKey.create(
            Registries.BIOME,
            new ResourceLocation("minecraft", "plains")
    );
    private static final ResourceKey<Biome> LUSH_CAVES_BIOME = ResourceKey.create(
            Registries.BIOME,
            new ResourceLocation("minecraft", "lush_caves")
    );

    private SnowyLeavesGameTests() {
    }

    /**
     * Vanilla block state IDs of 1.20.1 from the vanilla server's block report. A property added to a vanilla block
     * (as the first snowy leaves did to every LeavesBlock) moves every later ID, and clients then read vanilla
     * servers' blocks wrong: snow layers turned into waterlogged hanging signs, which showed as water.
     */
    private static final int VANILLA_FIRST_OAK_LEAVES_ID = 237;
    private static final int VANILLA_SNOW_LAYER_ID = 5772;
    private static final int VANILLA_SNOW_BLOCK_ID = 5781;
    private static final int VANILLA_STONE_BRICKS_ID = 6538;
    private static final int VANILLA_LEAVES_STATE_COUNT = 28;

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_properties", timeoutTicks = 40)
    public static void snowyFormsLeaveVanillaBlockStatesAlone(GameTestHelper helper) {
        helper.assertTrue(Block.BLOCK_STATE_REGISTRY.getId(Blocks.OAK_LEAVES.getStateDefinition().getPossibleStates()
                        .get(0)) == VANILLA_FIRST_OAK_LEAVES_ID,
                "the first oak leaves state must keep vanilla ID " + VANILLA_FIRST_OAK_LEAVES_ID);
        helper.assertTrue(Block.BLOCK_STATE_REGISTRY.getId(Blocks.SNOW.defaultBlockState()) == VANILLA_SNOW_LAYER_ID,
                "one snow layer must keep vanilla ID " + VANILLA_SNOW_LAYER_ID + ", got "
                        + Block.BLOCK_STATE_REGISTRY.getId(Blocks.SNOW.defaultBlockState()));
        helper.assertTrue(Block.BLOCK_STATE_REGISTRY.getId(Blocks.SNOW_BLOCK.defaultBlockState())
                        == VANILLA_SNOW_BLOCK_ID, "the snow block must keep vanilla ID " + VANILLA_SNOW_BLOCK_ID);
        helper.assertTrue(Block.BLOCK_STATE_REGISTRY.getId(Blocks.STONE_BRICKS.defaultBlockState())
                        == VANILLA_STONE_BRICKS_ID, "stone bricks must keep vanilla ID " + VANILLA_STONE_BRICKS_ID);

        Block[] plainLeaves = new Block[] {
                Blocks.OAK_LEAVES, Blocks.SPRUCE_LEAVES, Blocks.BIRCH_LEAVES, Blocks.JUNGLE_LEAVES,
                Blocks.ACACIA_LEAVES, Blocks.CHERRY_LEAVES, Blocks.DARK_OAK_LEAVES, Blocks.MANGROVE_LEAVES,
                Blocks.AZALEA_LEAVES, Blocks.FLOWERING_AZALEA_LEAVES, FHBlocks.JACK_PINE.leaves().get()
        };
        helper.assertTrue(SnowyLeaves.snowyByBase().size() == plainLeaves.length,
                "expected " + plainLeaves.length + " snowy forms, found " + SnowyLeaves.snowyByBase().size());
        for (Block plain : plainLeaves) {
            ResourceLocation plainId = ForgeRegistries.BLOCKS.getKey(plain);
            BlockState plainDefault = plain.defaultBlockState();
            helper.assertTrue(plain.getStateDefinition().getPossibleStates().size() == VANILLA_LEAVES_STATE_COUNT,
                    plainId + " must keep its " + VANILLA_LEAVES_STATE_COUNT + " leaves states");
            helper.assertTrue(!plainDefault.hasProperty(SnowyLeavesBlock.SNOW), plainId + " must not carry snow");
            helper.assertTrue(SnowyLeaves.isSnowableLeaf(plainDefault), plainId + " must be snowable");
            helper.assertTrue(SnowyLeaves.getTier(plainDefault) == SnowyLeaves.MIN_TIER, plainId + " must be tier 0");

            SnowyLeavesBlock snowy = SnowyLeaves.snowyFormOf(plain);
            helper.assertTrue(snowy != null && snowy.getBase() == plain, plainId + " must have a snowy form");
            BlockState snowyDefault = snowy.defaultBlockState();
            helper.assertTrue(SnowyLeaves.isSnowableLeaf(snowyDefault), "the snowy form of " + plainId
                    + " must be snowable");
            helper.assertTrue(snowyDefault.is(BlockTags.LEAVES), "the snowy form of " + plainId
                    + " must be in #minecraft:leaves");
            helper.assertTrue(snowy.getLootTable().equals(plain.getLootTable()), "the snowy form of " + plainId
                    + " must drop by the plain loot table");
            helper.assertTrue(snowy.getDescriptionId().equals(plain.getDescriptionId()), "the snowy form of "
                    + plainId + " must be named as the plain leaves");
            helper.assertTrue(snowy.getCloneItemStack(helper.getLevel(), BlockPos.ZERO, snowyDefault).getItem()
                    == plain.asItem(), "picking the snowy form of " + plainId + " must give the plain item");

            for (BlockState plainState : plain.getStateDefinition().getPossibleStates()) {
                for (int tier = SnowyLeaves.MIN_TIER; tier <= SnowyLeaves.MAX_TIER; tier++) {
                    BlockState tiered = SnowyLeaves.withTier(plainState, tier);
                    helper.assertTrue(SnowyLeaves.getTier(tiered) == tier, plainId + " " + plainState
                            + " at tier " + tier + " reads back tier " + SnowyLeaves.getTier(tiered));
                    helper.assertTrue(tiered.getBlock() == (tier == SnowyLeaves.MIN_TIER ? plain : snowy),
                            plainId + " at tier " + tier + " must be the " + (tier == 0 ? "plain" : "snowy")
                                    + " block");
                    helper.assertTrue(tiered.getValue(LeavesBlock.DISTANCE).equals(plainState.getValue(
                                    LeavesBlock.DISTANCE))
                                    && tiered.getValue(LeavesBlock.PERSISTENT).equals(plainState.getValue(
                                    LeavesBlock.PERSISTENT))
                                    && tiered.getValue(LeavesBlock.WATERLOGGED).equals(plainState.getValue(
                                    LeavesBlock.WATERLOGGED)),
                            plainId + " at tier " + tier + " must keep distance, persistence and waterlogging");
                    helper.assertTrue(SnowyLeaves.withTier(tiered, SnowyLeaves.MIN_TIER) == plainState,
                            plainId + " at tier " + tier + " must return to the same plain state");
                }
            }
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_waterlogged", timeoutTicks = 40)
    public static void waterloggedLeavesClearAndNeverAccumulate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = findOpenSkyChunkOrigin(helper, 4, 4);
        BlockPos waterloggedPos = origin.offset(1, 5, 1);
        BlockPos belowWaterloggedPos = origin.offset(1, 4, 1);
        BlockPos forcedSnowyWaterloggedPos = origin.offset(2, 5, 1);

        try (BlockCleanup cleanup = new BlockCleanup(level);
             TemperatureField ignored = TemperatureField.at(level, "waterlogged_cold", origin.offset(1, 5, 1), 8.0, -20.0)) {
            cleanup.place(waterloggedPos, persistentLeaf(Blocks.SPRUCE_LEAVES, 3));
            cleanup.place(belowWaterloggedPos, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));

            boolean placed = ((SimpleWaterloggedBlock) level.getBlockState(waterloggedPos).getBlock()).placeLiquid(
                    level,
                    waterloggedPos,
                    level.getBlockState(waterloggedPos),
                    Fluids.WATER.getSource(false)
            );
            helper.assertTrue(placed, "placeLiquid should waterlog a dry snowy leaf");
            BlockState afterWaterlog = level.getBlockState(waterloggedPos);
            helper.assertTrue(afterWaterlog.getValue(LeavesBlock.WATERLOGGED),
                    "leaf should be waterlogged after placeLiquid");
            helper.assertTrue(afterWaterlog.getBlock() == Blocks.SPRUCE_LEAVES
                            && SnowyLeaves.getTier(afterWaterlog) == 0,
                    "waterlogging a snowy leaf must immediately turn it back into plain leaves");

            LevelChunk chunk = level.getChunkAt(waterloggedPos);
            helper.assertTrue(
                    SnowyLeafRules.computeAccumulationCap(
                            chunk,
                            belowWaterloggedPos.getX(),
                            belowWaterloggedPos.getY(),
                            belowWaterloggedPos.getZ()
                    ) == 0,
                    "dry leaf directly under a waterlogged leaf must have accumulation cap 0"
            );

            BlockState corrupted = persistentLeaf(Blocks.SPRUCE_LEAVES, 2)
                    .setValue(LeavesBlock.WATERLOGGED, Boolean.TRUE);
            cleanup.track(forcedSnowyWaterloggedPos);
            level.setBlock(forcedSnowyWaterloggedPos, corrupted, Block.UPDATE_CLIENTS);
            boolean changed = SnowyLeafRules.randomTickLeaf(
                    level,
                    chunk,
                    forcedSnowyWaterloggedPos,
                    level.getBlockState(forcedSnowyWaterloggedPos),
                    true
            );
            helper.assertTrue(changed, "random tick must clear SNOW from a waterlogged snowy leaf");
            helper.assertTrue(SnowyLeaves.getTier(level.getBlockState(forcedSnowyWaterloggedPos)) == 0,
                    "waterlogged leaf must reset to tier 0");

            boolean secondChanged = SnowyLeafRules.randomTickLeaf(
                    level,
                    chunk,
                    forcedSnowyWaterloggedPos,
                    level.getBlockState(forcedSnowyWaterloggedPos),
                    true
            );
            helper.assertTrue(!secondChanged, "waterlogged leaf must never accumulate snow");
            helper.assertTrue(SnowyLeaves.getTier(level.getBlockState(forcedSnowyWaterloggedPos)) == 0,
                    "waterlogged leaf must stay at tier 0");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_canopy_rules", timeoutTicks = 40)
    public static void canopyAccumulationGapsAndBlockers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = findOpenSkyChunkOrigin(helper, 10, 4);
        LevelChunk chunk = level.getChunkAt(origin);
        BlockPos center = origin.offset(5, 8, 1);

        try (BlockCleanup cleanup = new BlockCleanup(level);
             BiomeOverride ignoredBiome = BiomeOverride.forSection(chunk, origin.getY(), biomeHolder(level, PLAINS_BIOME));
             TemperatureField ignoredTemp = TemperatureField.at(level, "canopy_rules_cold", center, 20.0, -20.0)) {
            // Direct open sky: steps 0 -> 1 -> 2 -> 3 and stabilizes.
            BlockPos openSky = origin.offset(0, 4, 0);
            cleanup.place(openSky, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            helper.assertTrue(WorldTemperature.getTempAtBlock(level, openSky, SURROUNDINGS) < SnowyLeaves.ACCUMULATE_TEMP_C,
                    "cold fixture must place openSky below ACCUMULATE_TEMP_C");
            for (int expectedTier = 1; expectedTier <= SnowyLeaves.MAX_TIER; expectedTier++) {
                boolean updated = tickLeaf(level, chunk, openSky, true);
                helper.assertTrue(updated, "open sky leaf should step to tier " + expectedTier);
                assertTier(helper, level, openSky, expectedTier, "open sky step");
            }
            helper.assertTrue(!tickLeaf(level, chunk, openSky, true),
                    "open sky leaf should stabilize at MAX_TIER");

            // 1-layer snow, 2-layer snow, and full snow block on top of leaves all allow tier 3.
            BlockPos snowLayerOneLeaf = origin.offset(1, 4, 0);
            cleanup.place(snowLayerOneLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(snowLayerOneLeaf.above(),
                    Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1));
            convergeSnowfall(level, chunk, List.of(snowLayerOneLeaf), 10);
            assertTier(helper, level, snowLayerOneLeaf, 3, "leaf under 1 snow layer");

            BlockPos snowLayerTwoLeaf = origin.offset(2, 4, 0);
            cleanup.place(snowLayerTwoLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(snowLayerTwoLeaf.above(),
                    Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2));
            convergeSnowfall(level, chunk, List.of(snowLayerTwoLeaf), 10);
            assertTier(helper, level, snowLayerTwoLeaf, 3, "leaf under 2 snow layers");

            BlockPos snowBlockLeaf = origin.offset(3, 4, 0);
            cleanup.place(snowBlockLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(snowBlockLeaf.above(), Blocks.SNOW_BLOCK.defaultBlockState());
            convergeSnowfall(level, chunk, List.of(snowBlockLeaf), 10);
            assertTier(helper, level, snowBlockLeaf, 3, "leaf under snow block");

            // Stacked 4 leaves taper 3 -> 2 -> 1 -> 0.
            List<BlockPos> stack = List.of(
                    origin.offset(4, 7, 0),
                    origin.offset(4, 6, 0),
                    origin.offset(4, 5, 0),
                    origin.offset(4, 4, 0)
            );
            for (BlockPos pos : stack) {
                cleanup.place(pos, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            }
            convergeSnowfall(level, chunk, stack, 20);
            assertTier(helper, level, stack.get(0), 3, "stacked top");
            assertTier(helper, level, stack.get(1), 2, "stacked second");
            assertTier(helper, level, stack.get(2), 1, "stacked third");
            assertTier(helper, level, stack.get(3), 0, "stacked fourth");

            // Spruce whorl with 6 pass-through blocks (5 air + 1 snow layer) propagates 3 -> 2 -> 1.
            BlockPos whorlTop = origin.offset(5, 12, 0);
            BlockPos whorlLower = origin.offset(5, 5, 0);
            BlockPos whorlBottom = origin.offset(5, 4, 0);
            cleanup.place(whorlTop, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(whorlLower, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(whorlBottom, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(whorlLower.above(),
                    Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1));
            convergeSnowfall(level, chunk, List.of(whorlTop, whorlLower, whorlBottom), 20);
            assertTier(helper, level, whorlTop, 3, "whorl top");
            assertTier(helper, level, whorlLower, 2, "whorl lower after 6 pass-through blocks");
            assertTier(helper, level, whorlBottom, 1, "whorl bottom");

            // High air gap of 7 blocks stops propagation.
            BlockPos gapSevenTop = origin.offset(6, 13, 0);
            BlockPos gapSevenLower = origin.offset(6, 5, 0);
            cleanup.place(gapSevenTop, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(gapSevenLower, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            convergeSnowfall(level, chunk, List.of(gapSevenTop, gapSevenLower), 20);
            assertTier(helper, level, gapSevenTop, 3, "7-gap top");
            assertTier(helper, level, gapSevenLower, 0, "7-gap lower must stay 0");

            // Blockers above leaves: stone, glass, spruce log.
            BlockPos stoneRoofLeaf = origin.offset(7, 4, 0);
            cleanup.place(stoneRoofLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(stoneRoofLeaf.above(2), Blocks.STONE.defaultBlockState());

            BlockPos glassRoofLeaf = origin.offset(8, 4, 0);
            cleanup.place(glassRoofLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(glassRoofLeaf.above(2), Blocks.GLASS.defaultBlockState());

            BlockPos logRoofLeaf = origin.offset(9, 4, 0);
            cleanup.place(logRoofLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(logRoofLeaf.above(), Blocks.SPRUCE_LOG.defaultBlockState());

            convergeSnowfall(level, chunk, List.of(stoneRoofLeaf, glassRoofLeaf, logRoofLeaf), 10);
            assertTier(helper, level, stoneRoofLeaf, 0, "stone roof blocks snow");
            assertTier(helper, level, glassRoofLeaf, 0, "glass roof blocks snow");
            assertTier(helper, level, logRoofLeaf, 0, "log blocks snow");

            // Under-canopy vine and glow lichen lie below topBlockingY and block propagation.
            BlockPos underVineTop = origin.offset(0, 7, 2);
            BlockPos underVineLower = origin.offset(0, 5, 2);
            cleanup.place(underVineTop, persistentLeaf(Blocks.OAK_LEAVES, 0));
            cleanup.place(underVineLower, persistentLeaf(Blocks.OAK_LEAVES, 0));
            cleanup.place(underVineLower.above(),
                    Blocks.VINE.defaultBlockState().setValue(VineBlock.UP, Boolean.TRUE));

            BlockPos underLichenTop = origin.offset(1, 7, 2);
            BlockPos underLichenLower = origin.offset(1, 5, 2);
            cleanup.place(underLichenTop, persistentLeaf(Blocks.OAK_LEAVES, 0));
            cleanup.place(underLichenLower, persistentLeaf(Blocks.OAK_LEAVES, 0));
            cleanup.place(underLichenLower.above(),
                    Blocks.GLOW_LICHEN.defaultBlockState().setValue(GlowLichenBlock.getFaceProperty(Direction.DOWN), Boolean.TRUE));

            // Vine above topBlockingY on an open-sky leaf yields tier 3 in both runtime and worldgen.
            BlockPos openVineLeaf = origin.offset(2, 5, 2);
            cleanup.place(openVineLeaf, persistentLeaf(Blocks.OAK_LEAVES, 0));
            cleanup.place(openVineLeaf.above(),
                    Blocks.VINE.defaultBlockState().setValue(VineBlock.SOUTH, Boolean.TRUE));

            convergeSnowfall(level, chunk, List.of(
                    underVineTop, underVineLower, underLichenTop, underLichenLower, openVineLeaf
            ), 20);
            assertTier(helper, level, underVineTop, 3, "upper leaf above under-canopy vine");
            assertTier(helper, level, underVineLower, 0, "lower leaf blocked by under-canopy vine");
            assertTier(helper, level, underLichenTop, 3, "upper leaf above under-canopy glow lichen");
            assertTier(helper, level, underLichenLower, 0, "lower leaf blocked by under-canopy glow lichen");
            assertTier(helper, level, openVineLeaf, 3, "open-sky leaf with vine above topBlockingY");

            level.setBlockAndUpdate(openVineLeaf, persistentLeaf(Blocks.OAK_LEAVES, 0));
            int localX = openVineLeaf.getX() & 15;
            int localZ = openVineLeaf.getZ() & 15;
            SnowyLeafWorldgen.applyToChunkBounds(chunk, localX, localX, localZ, localZ);
            assertTier(helper, level, openVineLeaf, 3, "worldgen open-sky leaf with vine above topBlockingY");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_temperature", timeoutTicks = 50)
    public static void thawingDeadbandPersistenceAndHoistedSnowing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = findOpenSkyChunkOrigin(helper, 6, 6);
        LevelChunk chunk = level.getChunkAt(origin);

        try (BlockCleanup cleanup = new BlockCleanup(level)) {
            // Thawing above MELT_TEMP_C (+5 C) steps down 3 -> 2 -> 1 -> 0 even while snowing.
            BlockPos thawPos = origin.offset(1, 5, 1);
            cleanup.place(thawPos, persistentLeaf(Blocks.SPRUCE_LEAVES, 3));
            try (TemperatureField ignored = TemperatureField.at(level, "thaw_warm", thawPos, 4.0, 5.0)) {
                for (int expectedTier = 2; expectedTier >= 0; expectedTier--) {
                    boolean updated = tickLeaf(level, chunk, thawPos, true);
                    helper.assertTrue(updated, "warm leaf should thaw to tier " + expectedTier);
                    assertTier(helper, level, thawPos, expectedTier, "warm thaw step");
                }
                helper.assertTrue(!tickLeaf(level, chunk, thawPos, true),
                        "warm bare leaf should stay at tier 0");
            }

            // Deadband (-5 C, between -13 C and +2 C): neither accumulates nor melts.
            BlockPos deadbandSnowy = origin.offset(2, 5, 1);
            BlockPos deadbandBare = origin.offset(3, 5, 1);
            cleanup.place(deadbandSnowy, persistentLeaf(Blocks.SPRUCE_LEAVES, 2));
            cleanup.place(deadbandBare, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            try (TemperatureField ignored = TemperatureField.at(level, "deadband", deadbandSnowy, 4.0, -5.0)) {
                helper.assertTrue(!tickLeaf(level, chunk, deadbandSnowy, true),
                        "deadband tier-2 leaf must not change while snowing");
                helper.assertTrue(!tickLeaf(level, chunk, deadbandSnowy, false),
                        "deadband tier-2 leaf must not change in clear weather");
                helper.assertTrue(!tickLeaf(level, chunk, deadbandBare, true),
                        "deadband bare leaf must not accumulate snow");
                assertTier(helper, level, deadbandSnowy, 2, "deadband snowy stability");
                assertTier(helper, level, deadbandBare, 0, "deadband bare stability");
            }

            // Clear freezing weather (-20 C, isSnowing = false): existing snow persists and bare leaves stay bare.
            BlockPos clearSnowy = origin.offset(4, 5, 1);
            BlockPos clearBare = origin.offset(5, 5, 1);
            cleanup.place(clearSnowy, persistentLeaf(Blocks.SPRUCE_LEAVES, 3));
            cleanup.place(clearBare, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            try (TemperatureField ignored = TemperatureField.at(level, "clear_cold", clearSnowy, 4.0, -20.0)) {
                helper.assertTrue(!tickLeaf(level, chunk, clearSnowy, false),
                        "freezing clear weather must preserve tier-3 snow");
                helper.assertTrue(!tickLeaf(level, chunk, clearBare, false),
                        "freezing clear weather must not add snow to bare leaves");
            }
        }

        // Hoisted isSnowing must work on non-interval ticks in ClimateBlockUpdates.tickAfterThunder.
        ChunkPos chunkPos = chunk.getPos();
        int interval = FHConfig.SERVER.CLIMATE.tempBlockstateUpdateIntervalTicks.get();
        int delay = ((level.getGameTime() + chunkPos.x + chunkPos.z) % interval == 0 && interval > 1) ? 1 : 0;

        helper.runAfterDelay(delay, () -> {
            long gameTime = level.getGameTime();
            if (interval > 1) {
                helper.assertTrue((gameTime + chunkPos.x + chunkPos.z) % interval != 0,
                        "hoisted isSnowing check must run on a non-interval tick");
            }

            List<BlockPos> patch = new ArrayList<>(16);
            WorldClimate worldClimate = WorldClimate.get(level);
            DayClimateData.HourData hourData = worldClimate != null ? worldClimate.getHourData() : null;
            int savedPacked = hourData != null ? hourData.pack() : 0;
            boolean savedRaining = level.isRaining();

            try (BlockCleanup patchCleanup = new BlockCleanup(level);
                 TemperatureField ignored = TemperatureField.at(level, "hoisted_snow", origin.offset(2, 8, 2), 12.0, -20.0)) {
                for (int dx = 0; dx < 4; dx++) {
                    for (int dz = 0; dz < 4; dz++) {
                        BlockPos pos = origin.offset(dx, 8, dz);
                        patchCleanup.place(pos, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
                        patch.add(pos);
                    }
                }

                if (hourData != null) {
                    hourData.unpack(new DayClimateData.HourData(
                            hourData.getTemp(),
                            ClimateType.SNOW,
                            hourData.getWindSpeed()
                    ).pack());
                    helper.assertTrue(worldClimate.getClimate(chunkPos).isSnowyOrBlizzard(),
                            "WorldClimate fixture must report snowy weather");
                } else {
                    level.setWeatherParameters(0, 600, true, false);
                }

                boolean anySnowed = false;
                for (int attempt = 0; attempt < 20 && !anySnowed; attempt++) {
                    ClimateBlockUpdates.tickAfterThunder(level, chunk, 512);
                    for (BlockPos pos : patch) {
                        if (SnowyLeaves.getTier(level.getBlockState(pos)) > 0) {
                            anySnowed = true;
                            break;
                        }
                    }
                }
                helper.assertTrue(anySnowed,
                        "ClimateBlockUpdates.tickAfterThunder must accumulate snow on leaves during non-interval ticks");
            } finally {
                if (hourData != null) {
                    hourData.unpack(savedPacked);
                } else if (!savedRaining) {
                    level.setWeatherParameters(600, 0, false, false);
                }
            }

            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_silent_update", timeoutTicks = 40)
    public static void silentUpdateDoesNotPulseObserverOrScheduleNeighborLeaves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = findOpenSkyChunkOrigin(helper, 6, 6);
        LevelChunk chunk = level.getChunkAt(origin);

        BlockPos logPos = origin.offset(2, 5, 2);
        BlockPos leafPos = logPos.east();
        BlockPos observerPos = leafPos.east();
        BlockPos neighborLeafPos = leafPos.south();

        level.setBlockAndUpdate(logPos, Blocks.SPRUCE_LOG.defaultBlockState());
        level.setBlockAndUpdate(leafPos, Blocks.SPRUCE_LEAVES.defaultBlockState()
                .setValue(LeavesBlock.PERSISTENT, Boolean.FALSE)
                .setValue(LeavesBlock.DISTANCE, 1));
        level.setBlockAndUpdate(neighborLeafPos, Blocks.SPRUCE_LEAVES.defaultBlockState()
                .setValue(LeavesBlock.PERSISTENT, Boolean.FALSE)
                .setValue(LeavesBlock.DISTANCE, 2));
        level.setBlockAndUpdate(observerPos, Blocks.OBSERVER.defaultBlockState()
                .setValue(ObserverBlock.FACING, Direction.WEST));

        // Let initial placement ticks finish before testing silent transitions.
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(!level.getBlockState(observerPos).getValue(ObserverBlock.POWERED),
                    "observer must start unpowered");
            helper.assertTrue(!level.getBlockTicks().hasScheduledTick(observerPos, Blocks.OBSERVER),
                    "observer must have no pending tick before transition");
            helper.assertTrue(!level.getBlockTicks().hasScheduledTick(neighborLeafPos, Blocks.SPRUCE_LEAVES),
                    "neighbor leaf must have no pending tick before transition");

            try (TemperatureField ignored = TemperatureField.at(level, "silent_cold", leafPos, 4.0, -20.0)) {
                boolean changed = tickLeaf(level, chunk, leafPos, true);
                helper.assertTrue(changed, "leaf should silently step from tier 0 to tier 1");
                assertTier(helper, level, leafPos, 1, "silent accumulate");
            }

            helper.assertTrue(!level.getBlockTicks().hasScheduledTick(observerPos, Blocks.OBSERVER),
                    "flag 18 accumulate must not trigger observer tick");
            helper.assertTrue(!level.getBlockTicks().hasScheduledTick(neighborLeafPos, Blocks.SPRUCE_LEAVES),
                    "flag 18 accumulate must not schedule neighbor leaf distance tick");

            try (TemperatureField ignored = TemperatureField.at(level, "silent_warm", leafPos, 4.0, 5.0)) {
                boolean changed = tickLeaf(level, chunk, leafPos, false);
                helper.assertTrue(changed, "leaf should silently thaw from tier 1 to tier 0");
                assertTier(helper, level, leafPos, 0, "silent thaw");
            }

            helper.assertTrue(!level.getBlockTicks().hasScheduledTick(observerPos, Blocks.OBSERVER),
                    "flag 18 thaw must not trigger observer tick");
            helper.assertTrue(!level.getBlockTicks().hasScheduledTick(neighborLeafPos, Blocks.SPRUCE_LEAVES),
                    "flag 18 thaw must not schedule neighbor leaf distance tick");

            helper.runAfterDelay(2, () -> {
                try {
                    helper.assertTrue(!level.getBlockState(observerPos).getValue(ObserverBlock.POWERED),
                            "observer must remain unpowered after silent leaf transitions");

                    // Positive control: standard UPDATE_ALL triggers the observer.
                    level.setBlock(leafPos, SnowyLeaves.withTier(level.getBlockState(leafPos), 2), Block.UPDATE_ALL);
                    helper.assertTrue(level.getBlockTicks().hasScheduledTick(observerPos, Blocks.OBSERVER),
                            "positive control: UPDATE_ALL must trigger the facing observer");
                } finally {
                    level.removeBlock(observerPos, false);
                    level.removeBlock(neighborLeafPos, false);
                    level.removeBlock(leafPos, false);
                    level.removeBlock(logPos, false);
                }
                helper.succeed();
            });
        });
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_worldgen_equivalence", timeoutTicks = 40)
    public static void worldgenMatchesRuntimeSteadyStateAndRespectsBiomes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = findOpenSkyChunkOrigin(helper, 8, 6);
        LevelChunk chunk = level.getChunkAt(origin);
        int minLocalX = origin.getX() & 15;
        int minLocalZ = origin.getZ() & 15;

        Holder<Biome> plainsHolder = biomeHolder(level, PLAINS_BIOME);
        Holder<Biome> lushCavesHolder = biomeHolder(level, LUSH_CAVES_BIOME);

        try (BlockCleanup cleanup = new BlockCleanup(level);
             BiomeOverride ignoredPlains = BiomeOverride.forSection(chunk, origin.getY(), plainsHolder)) {
            List<BlockPos> rigLeaves = new ArrayList<>();

            // Column 0: 4-high stacked canopy (expected 3, 2, 1, 0).
            for (int dy = 3; dy >= 0; dy--) {
                BlockPos pos = origin.offset(0, 4 + dy, 0);
                cleanup.place(pos, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
                rigLeaves.add(pos);
            }

            // Column 1: spruce whorl with 5 air + 1 snow layer (6 pass-through blocks, expected 3, 2, 1).
            BlockPos whorlTop = origin.offset(1, 12, 0);
            BlockPos whorlLower = origin.offset(1, 5, 0);
            BlockPos whorlBottom = origin.offset(1, 4, 0);
            cleanup.place(whorlTop, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(whorlLower, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(whorlBottom, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(whorlLower.above(),
                    Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1));
            rigLeaves.add(whorlTop);
            rigLeaves.add(whorlLower);
            rigLeaves.add(whorlBottom);

            // Column 2: 7 air blocks gap (expected 3, 0).
            BlockPos gapTop = origin.offset(2, 13, 0);
            BlockPos gapLower = origin.offset(2, 5, 0);
            cleanup.place(gapTop, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(gapLower, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            rigLeaves.add(gapTop);
            rigLeaves.add(gapLower);

            // Column 3: 2-layer snow on top of leaf (expected 3).
            BlockPos snowTopLeaf = origin.offset(3, 5, 0);
            cleanup.place(snowTopLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(snowTopLeaf.above(),
                    Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2));
            rigLeaves.add(snowTopLeaf);

            // Column 4: open-sky leaf with vine above topBlockingY (expected 3).
            BlockPos openVineLeaf = origin.offset(4, 5, 0);
            cleanup.place(openVineLeaf, persistentLeaf(Blocks.OAK_LEAVES, 0));
            cleanup.place(openVineLeaf.above(),
                    Blocks.VINE.defaultBlockState().setValue(VineBlock.SOUTH, Boolean.TRUE));
            rigLeaves.add(openVineLeaf);

            // Column 5: under-canopy vine below upper leaf (expected 3, 0).
            BlockPos underVineTop = origin.offset(5, 7, 0);
            BlockPos underVineLower = origin.offset(5, 5, 0);
            cleanup.place(underVineTop, persistentLeaf(Blocks.OAK_LEAVES, 0));
            cleanup.place(underVineLower, persistentLeaf(Blocks.OAK_LEAVES, 0));
            cleanup.place(underVineLower.above(),
                    Blocks.VINE.defaultBlockState().setValue(VineBlock.UP, Boolean.TRUE));
            rigLeaves.add(underVineTop);
            rigLeaves.add(underVineLower);

            // Column 6: stone roof over leaf (expected 0).
            BlockPos roofedLeaf = origin.offset(6, 5, 0);
            cleanup.place(roofedLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(roofedLeaf.above(2), Blocks.STONE.defaultBlockState());
            rigLeaves.add(roofedLeaf);

            // Column 7: waterlogged leaf over dry leaf (expected 0, 0).
            BlockPos waterloggedLeaf = origin.offset(7, 6, 0);
            BlockPos underWaterlogged = origin.offset(7, 5, 0);
            cleanup.place(waterloggedLeaf,
                    persistentLeaf(Blocks.SPRUCE_LEAVES, 0).setValue(LeavesBlock.WATERLOGGED, Boolean.TRUE));
            cleanup.place(underWaterlogged, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            rigLeaves.add(waterloggedLeaf);
            rigLeaves.add(underWaterlogged);

            // Step A: run worldgen strictly on the rig's columns.
            boolean worldgenModified = SnowyLeafWorldgen.applyToChunkBounds(
                    chunk,
                    minLocalX,
                    minLocalX + 7,
                    minLocalZ,
                    minLocalZ
            );
            helper.assertTrue(worldgenModified, "worldgen should snow eligible leaves in the rig");

            Map<BlockPos, Integer> worldgenTiers = new LinkedHashMap<>();
            for (BlockPos pos : rigLeaves) {
                worldgenTiers.put(pos, SnowyLeaves.getTier(level.getBlockState(pos)));
            }

            // Step B: runtime freezing snowfall after worldgen must change zero blocks.
            try (TemperatureField ignored = TemperatureField.at(level, "worldgen_equiv", origin.offset(4, 8, 0), 20.0, -20.0)) {
                for (BlockPos pos : rigLeaves) {
                    boolean changed = tickLeaf(level, chunk, pos, true);
                    helper.assertTrue(!changed,
                            "runtime snowfall changed a worldgen steady-state leaf at " + pos
                                    + " (tier=" + worldgenTiers.get(pos) + ")");
                }

                // Step C: reset all leaves to 0 and converge purely via runtime snowfall.
                for (BlockPos pos : rigLeaves) {
                    BlockState state = level.getBlockState(pos);
                    level.setBlock(pos, SnowyLeaves.withTier(state, 0), Block.UPDATE_CLIENTS);
                }
                convergeSnowfall(level, chunk, rigLeaves, 25);

                for (Map.Entry<BlockPos, Integer> entry : worldgenTiers.entrySet()) {
                    BlockPos pos = entry.getKey();
                    int expected = entry.getValue();
                    int actual = SnowyLeaves.getTier(level.getBlockState(pos));
                    helper.assertTrue(actual == expected,
                            "worldgen/runtime mismatch at " + pos + ": worldgen=" + expected + ", runtime=" + actual);
                }
            }

            // Continuous 100%-coverage canopy across every column in bounds must propagate 3 -> 2 -> 1.
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    for (int dy = 0; dy < 3; dy++) {
                        cleanup.place(origin.offset(dx, 4 + dy, 2 + dz), persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
                    }
                }
            }
            SnowyLeafWorldgen.applyToChunkBounds(chunk, minLocalX, minLocalX + 2, minLocalZ + 2, minLocalZ + 4);
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    assertTier(helper, level, origin.offset(dx, 6, 2 + dz), 3, "full-coverage top");
                    assertTier(helper, level, origin.offset(dx, 5, 2 + dz), 2, "full-coverage middle");
                    assertTier(helper, level, origin.offset(dx, 4, 2 + dz), 1, "full-coverage bottom");
                }
            }

            // Biome exclusion: #frostedheart:not_improved_winter (minecraft:lush_caves) stays at tier 0.
            BlockPos excludedLeaf = origin.offset(5, 6, 3);
            cleanup.place(excludedLeaf, persistentLeaf(Blocks.OAK_LEAVES, 0));
            helper.assertTrue(SnowyLeafWorldgen.isExcludedBiome(lushCavesHolder),
                    "minecraft:lush_caves must be excluded via #frostedheart:not_improved_winter");
            helper.assertTrue(!SnowyLeafWorldgen.isExcludedBiome(plainsHolder),
                    "minecraft:plains must not be excluded");

            try (BiomeOverride ignoredExcluded = new BiomeOverride(level, lushCavesHolder, excludedLeaf)) {
                int exLocalX = excludedLeaf.getX() & 15;
                int exLocalZ = excludedLeaf.getZ() & 15;
                SnowyLeafWorldgen.applyToChunkBounds(chunk, exLocalX, exLocalX, exLocalZ, exLocalZ);
                assertTier(helper, level, excludedLeaf, 0, "excluded biome leaf must stay 0");
            }
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_empty_air_section", timeoutTicks = 40)
    public static void worldgenEmptyAirSectionUnderOverhangProcessesLowerTrees(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = findOpenSkyChunkOrigin(helper, 4, 4);
        LevelChunk chunk = level.getChunkAt(origin);
        int minLocalX = origin.getX() & 15;
        int minLocalZ = origin.getZ() & 15;

        // Place leaves in a lower section, leave the entire middle 16-block section empty air,
        // and place a stone overhang in the section above it.
        int baseSectionY = (origin.getY() >> 4) << 4;
        int lowerLeafY = baseSectionY + 4;
        int emptySectionStartY = baseSectionY + 16;
        int overhangY = baseSectionY + 34;

        BlockPos shelteredLeaf = new BlockPos(origin.getX(), lowerLeafY, origin.getZ());
        BlockPos openLowerLeaf = new BlockPos(origin.getX() + 1, lowerLeafY, origin.getZ());
        BlockPos overhangStone = new BlockPos(origin.getX(), overhangY, origin.getZ());

        try (BlockCleanup cleanup = new BlockCleanup(level);
             BiomeOverride ignoredPlains = BiomeOverride.forSection(chunk, baseSectionY, biomeHolder(level, PLAINS_BIOME))) {
            cleanup.place(shelteredLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(openLowerLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(overhangStone, Blocks.STONE.defaultBlockState());

            LevelChunkSection middleSection = chunk.getSection(chunk.getSectionIndex(emptySectionStartY));
            helper.assertTrue(middleSection.hasOnlyAir(),
                    "test fixture requires the middle 16-block section to contain only air");

            SnowyLeafWorldgen.applyToChunkBounds(chunk, minLocalX, minLocalX + 1, minLocalZ, minLocalZ);

            assertTier(helper, level, openLowerLeaf, 3,
                    "open-sky lower tree must still receive snow below an empty air section");
            assertTier(helper, level, shelteredLeaf, 0,
                    "leaf beneath high overhang must remain at tier 0");
        }

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "snowy_leaves_zero_alloc", timeoutTicks = 40)
    public static void zeroAllocationOnWarmTicksAndWorldgen(GameTestHelper helper) {
        helper.assertTrue(ALLOCATION_COUNTER != null,
                "JVM must expose com.sun.management.ThreadMXBean allocation tracking");

        ServerLevel level = helper.getLevel();
        BlockPos origin = findOpenSkyChunkOrigin(helper, 6, 4);
        LevelChunk chunk = level.getChunkAt(origin);
        int minLocalX = origin.getX() & 15;
        int minLocalZ = origin.getZ() & 15;

        BlockPos openSteadyLeaf = origin.offset(0, 6, 0);
        BlockPos shelteredLeaf = origin.offset(1, 5, 0);
        BlockPos waterloggedLeaf = origin.offset(2, 5, 0);

        try (BlockCleanup cleanup = new BlockCleanup(level);
             BiomeOverride ignoredPlains = BiomeOverride.forSection(chunk, origin.getY(), biomeHolder(level, PLAINS_BIOME));
             TemperatureField ignored = TemperatureField.at(level, "alloc_cold", origin.offset(1, 6, 0), 8.0, -20.0)) {
            cleanup.place(openSteadyLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 3));
            cleanup.place(shelteredLeaf, persistentLeaf(Blocks.SPRUCE_LEAVES, 0));
            cleanup.place(shelteredLeaf.above(2), Blocks.STONE.defaultBlockState());
            cleanup.place(waterloggedLeaf,
                    persistentLeaf(Blocks.SPRUCE_LEAVES, 0).setValue(LeavesBlock.WATERLOGGED, Boolean.TRUE));

            BlockState openState = level.getBlockState(openSteadyLeaf);
            BlockState shelteredState = level.getBlockState(shelteredLeaf);
            BlockState waterloggedState = level.getBlockState(waterloggedLeaf);
            BlockPos.MutableBlockPos reusablePos = new BlockPos.MutableBlockPos();

            // Warm up caches, ThreadLocal scratch, and JIT paths.
            for (int warmup = 0; warmup < 64; warmup++) {
                reusablePos.set(openSteadyLeaf);
                SnowyLeafRules.computeAccumulationCap(chunk, reusablePos.getX(), reusablePos.getY(), reusablePos.getZ());
                SnowyLeafRules.randomTickLeaf(level, chunk, reusablePos, openState, true);
                WorldTemperature.getTempAtBlock(level, reusablePos, SURROUNDINGS);
                reusablePos.set(shelteredLeaf);
                SnowyLeafRules.randomTickLeaf(level, chunk, reusablePos, shelteredState, true);
                SnowyLeafRules.randomTickLeaf(level, chunk, reusablePos, shelteredState, false);
                reusablePos.set(waterloggedLeaf);
                SnowyLeafRules.randomTickLeaf(level, chunk, reusablePos, waterloggedState, true);
                SnowyLeafWorldgen.applyToChunkBounds(chunk, minLocalX, minLocalX + 2, minLocalZ, minLocalZ);
            }

            // Strictly 0 B for cap scan, sheltered/clear/waterlogged leaf no-ops, and worldgen sweep.
            long beforePure = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 256; iteration++) {
                reusablePos.set(openSteadyLeaf);
                SnowyLeafRules.computeAccumulationCap(chunk, reusablePos.getX(), reusablePos.getY(), reusablePos.getZ());
                reusablePos.set(shelteredLeaf);
                SnowyLeafRules.randomTickLeaf(level, chunk, reusablePos, shelteredState, true);
                SnowyLeafRules.randomTickLeaf(level, chunk, reusablePos, shelteredState, false);
                reusablePos.set(waterloggedLeaf);
                SnowyLeafRules.randomTickLeaf(level, chunk, reusablePos, waterloggedState, true);
                SnowyLeafWorldgen.applyToChunkBounds(chunk, minLocalX, minLocalX + 2, minLocalZ, minLocalZ);
            }
            long pureAllocatedBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforePure;
            helper.assertTrue(pureAllocatedBytes == 0L,
                    "expected 0 B allocated across cap scan, no-op leaf ticks, and worldgen pass, got "
                            + pureAllocatedBytes + " B");

            // Tier-3 cold no-op must add 0 B on top of WorldTemperature.getTempAtBlock itself.
            reusablePos.set(openSteadyLeaf);
            long beforeTick = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 128; iteration++) {
                SnowyLeafRules.randomTickLeaf(level, chunk, reusablePos, openState, true);
            }
            long tickBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforeTick;

            long beforeTemp = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 128; iteration++) {
                WorldTemperature.getTempAtBlock(level, reusablePos, SURROUNDINGS);
            }
            long tempBytes = ALLOCATION_COUNTER.getCurrentThreadAllocatedBytes() - beforeTemp;

            helper.assertTrue(tickBytes <= tempBytes,
                    "expected 0 B overhead over WorldTemperature.getTempAtBlock: tick=" + tickBytes
                            + " B, temp=" + tempBytes + " B");
        }

        helper.succeed();
    }

    private static Holder<Biome> biomeHolder(ServerLevel level, ResourceKey<Biome> key) {
        return level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(key);
    }

    private static BlockState persistentLeaf(Block leafBlock, int snowTier) {
        return SnowyLeaves.withTier(leafBlock.defaultBlockState()
                .setValue(LeavesBlock.PERSISTENT, Boolean.TRUE)
                .setValue(LeavesBlock.WATERLOGGED, Boolean.FALSE), snowTier);
    }

    private static boolean tickLeaf(ServerLevel level, LevelChunk chunk, BlockPos pos, boolean isSnowing) {
        return SnowyLeafRules.randomTickLeaf(level, chunk, pos, level.getBlockState(pos), isSnowing);
    }

    private static void convergeSnowfall(ServerLevel level, LevelChunk chunk, List<BlockPos> positions, int maxPasses) {
        for (int pass = 0; pass < maxPasses; pass++) {
            boolean anyChanged = false;
            for (BlockPos pos : positions) {
                if (tickLeaf(level, chunk, pos, true)) {
                    anyChanged = true;
                }
            }
            if (!anyChanged) {
                return;
            }
        }
    }

    private static void assertTier(
            GameTestHelper helper,
            ServerLevel level,
            BlockPos pos,
            int expectedTier,
            String label
    ) {
        int actualTier = SnowyLeaves.getTier(level.getBlockState(pos));
        helper.assertTrue(actualTier == expectedTier,
                label + " at " + pos + ": expected SNOW=" + expectedTier + ", got " + actualTier);
    }

    /**
     * Finds a section-aligned open-sky origin strictly inside a single 16x16 chunk and well above
     * any overworld terrain generated above the GameTest template.
     */
    private static BlockPos findOpenSkyChunkOrigin(GameTestHelper helper, int width, int depth) {
        ServerLevel level = helper.getLevel();
        BlockPos boxMin = helper.absolutePos(new BlockPos(0, 0, 0));
        int offsetX = findChunkOffset(boxMin.getX(), width);
        int offsetZ = findChunkOffset(boxMin.getZ(), depth);
        int baseX = boxMin.getX() + offsetX;
        int baseZ = boxMin.getZ() + offsetZ;

        LevelChunk chunk = level.getChunk(baseX >> 4, baseZ >> 4);
        int maxSurfaceY = level.getMinBuildHeight();
        for (int dx = 0; dx < width; dx++) {
            for (int dz = 0; dz < depth; dz++) {
                int surfaceY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, (baseX + dx) & 15, (baseZ + dz) & 15);
                if (surfaceY > maxSurfaceY) {
                    maxSurfaceY = surfaceY;
                }
            }
        }

        int clearSectionY = ((Math.max(160, maxSurfaceY + 32)) >> 4) << 4;
        return new BlockPos(baseX, clearSectionY, baseZ);
    }

    private static int findChunkOffset(int minCoord, int span) {
        int localStart = minCoord & 15;
        if (localStart + span <= 16) {
            return 0;
        }
        return 16 - localStart;
    }

    private static ThreadMXBean findAllocationCounter() {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (bean instanceof ThreadMXBean sunBean && sunBean.isThreadAllocatedMemorySupported()) {
            if (!sunBean.isThreadAllocatedMemoryEnabled()) {
                sunBean.setThreadAllocatedMemoryEnabled(true);
            }
            return sunBean;
        }
        return null;
    }

    private static final class BlockCleanup implements AutoCloseable {
        private final ServerLevel level;
        private final List<BlockPos> placed = new ArrayList<>();

        private BlockCleanup(ServerLevel level) {
            this.level = level;
        }

        void place(BlockPos pos, BlockState state) {
            placed.add(pos.immutable());
            level.setBlockAndUpdate(pos, state);
        }

        void track(BlockPos pos) {
            placed.add(pos.immutable());
        }

        @Override
        public void close() {
            for (int index = placed.size() - 1; index >= 0; index--) {
                level.removeBlock(placed.get(index), false);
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

        static TemperatureField at(
                ServerLevel level,
                String name,
                BlockPos center,
                double radius,
                double targetTempC
        ) {
            ThermalFieldKey key = new ThermalFieldKey(
                    new ResourceLocation("frostedheart", "snowy_leaves_test_" + name),
                    0,
                    center.asLong(),
                    0
            );
            MinecraftGameplayFields.upsertSphere(
                    level,
                    key,
                    Integer.MAX_VALUE,
                    ThermalAnalyticField.CombineMode.OVERRIDE,
                    center.getX() + 0.5,
                    center.getY() + 0.5,
                    center.getZ() + 0.5,
                    radius,
                    targetTempC
            );
            return new TemperatureField(level, key);
        }

        @Override
        public void close() {
            MinecraftGameplayFields.remove(level, key);
        }
    }

    private static final class BiomeOverride implements AutoCloseable {
        private record Previous(
                PalettedContainer<Holder<Biome>> palette,
                int x,
                int y,
                int z,
                Holder<Biome> biome
        ) {
        }

        private final List<Previous> previous = new ArrayList<>();

        private BiomeOverride() {
        }

        static BiomeOverride forSection(LevelChunk chunk, int blockY, Holder<Biome> replacement) {
            BiomeOverride override = new BiomeOverride();
            @SuppressWarnings("unchecked")
            PalettedContainer<Holder<Biome>> palette =
                    (PalettedContainer<Holder<Biome>>) chunk.getSection(chunk.getSectionIndex(blockY)).getBiomes();
            for (int localX = 0; localX < 4; localX++) {
                for (int localY = 0; localY < 4; localY++) {
                    for (int localZ = 0; localZ < 4; localZ++) {
                        override.previous.add(new Previous(palette, localX, localY, localZ, palette.get(localX, localY, localZ)));
                        palette.set(localX, localY, localZ, replacement);
                    }
                }
            }
            return override;
        }

        BiomeOverride(ServerLevel level, Holder<Biome> replacement, BlockPos... positions) {
            for (BlockPos pos : positions) {
                int quartX = pos.getX() >> 2;
                int quartY = pos.getY() >> 2;
                int quartZ = pos.getZ() >> 2;
                for (int x = quartX - 1; x <= quartX + 1; x++) {
                    for (int z = quartZ - 1; z <= quartZ + 1; z++) {
                        for (int y = quartY - 1; y <= quartY + 1; y++) {
                            if (level.isOutsideBuildHeight(y << 2)) {
                                continue;
                            }
                            @SuppressWarnings("unchecked")
                            PalettedContainer<Holder<Biome>> palette =
                                    (PalettedContainer<Holder<Biome>>) level.getChunk(x >> 2, z >> 2)
                                            .getSection(level.getSectionIndex(y << 2))
                                            .getBiomes();
                            int localX = x & 3;
                            int localY = y & 3;
                            int localZ = z & 3;
                            previous.add(new Previous(palette, localX, localY, localZ, palette.get(localX, localY, localZ)));
                            palette.set(localX, localY, localZ, replacement);
                        }
                    }
                }
            }
        }

        @Override
        public void close() {
            for (int index = previous.size() - 1; index >= 0; index--) {
                Previous entry = previous.get(index);
                entry.palette.set(entry.x, entry.y, entry.z, entry.biome);
            }
        }
    }
}
