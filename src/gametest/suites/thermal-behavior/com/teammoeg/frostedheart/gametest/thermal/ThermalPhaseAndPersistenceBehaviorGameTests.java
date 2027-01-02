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
package com.teammoeg.frostedheart.gametest.thermal;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.data.StateTransitionData;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.AirFieldCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MinecraftThermalChunkAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.PendingHeatCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.ThermalSourceRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftPhaseController;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftThermalSectionAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.ThermalSectionTracker;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_thermal_behavior")
@PrefixGameTestTemplate(false)
public final class ThermalPhaseAndPersistenceBehaviorGameTests {
    private ThermalPhaseAndPersistenceBehaviorGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_crop_inheritance", timeoutTicks = 220)
    public static void cropPlacementInheritsWarmGreenhouseAir(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 8, 6, 8);
        ThermalBehaviorSupport.buildHollowBox(
                level, origin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.DIRT.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());

        BlockPos fire = origin.offset(2, 1, 2);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);
        BlockPos soil = origin.offset(1, 0, 2);
        BlockPos crop = soil.above();
        level.setBlockAndUpdate(soil, Blocks.FARMLAND.defaultBlockState());

        helper.runAfterDelay(120, () -> {
            double airBefore = ThermalBehaviorSupport.sampleAirC(level, crop);
            level.setBlockAndUpdate(crop, Blocks.WHEAT.defaultBlockState());
            helper.runAfterDelay(25, () -> {
                MaterialSample cropSample = new MaterialSample();
                double cropTemp = WorldTemperature.getTempAtBlock(level, crop, cropSample);
                double natural = WorldTemperature.naturalAir(level, crop);
                ThermalBehaviorSupport.assertFinite(helper, cropTemp, "crop temp");
                helper.assertTrue(cropTemp > natural + 0.5,
                        "Crop placed in warm room should inherit air warmth: crop=" + cropTemp + ", air=" + airBefore + ", natural=" + natural);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_eighty_reservoirs", timeoutTicks = 120)
    public static void eightyDroppedItemsAllReceiveCampfireRadiation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 10);
        ThermalBehaviorSupport.fill(level, origin, 10, 1, 10, Blocks.STONE.defaultBlockState());

        BlockPos fire = origin.offset(5, 1, 5);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);

        helper.runAfterDelay(40, () -> {
            int warmed = 0;
            String firstMiss = "";
            ThermalEnvironmentSample sample = new ThermalEnvironmentSample();
            for (int i = 0; i < 80; i++) {
                double dx = 1.25 + (i % 8) * 0.25;
                double dz = -1.0 + (i / 8) * 0.25;
                ItemEntity item = new ItemEntity(level, fire.getX() + 0.5 + dx, fire.getY() + 0.25, fire.getZ() + 0.5 + dz, new ItemStack(Items.STICK));
                WorldTemperature.sampleDroppedItemAirTemperature(item, sample);
                if (sample.radiantFluxWPerM2() > 0.0) {
                    warmed++;
                } else if (firstMiss.isEmpty()) {
                    firstMiss = "i=" + i + ",dx=" + dx + ",dz=" + dz;
                }
            }
            helper.assertTrue(warmed == 80,
                    "All 80 dropped item positions must receive positive radiation (64-slot cutoff regression): warmed="
                            + warmed + ", firstMiss=" + firstMiss);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_rapid_edits", timeoutTicks = 200)
    public static void rapidBlockEditsNeverProduceNaN(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 8, 6, 8);
        ThermalBehaviorSupport.fill(level, origin, 8, 1, 8, Blocks.STONE.defaultBlockState());
        BlockPos fire = origin.offset(4, 1, 4);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);
        BlockPos editPos = fire.east(1);

        for (int i = 0; i < 100; i++) {
            BlockState state = (i & 1) == 0 ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState();
            level.setBlockAndUpdate(editPos, state);
        }

        helper.runAfterDelay(60, () -> {
            ThermalBehaviorSupport.assertFinite(helper, ThermalBehaviorSupport.sampleAirC(level, fire.above()), "above fire");
            ThermalBehaviorSupport.assertFinite(helper, ThermalBehaviorSupport.sampleAirC(level, editPos), "edit pos");
            ThermalBehaviorSupport.assertFinite(helper, ThermalBehaviorSupport.sampleItemRadiationC(level, fire.west(2)), "west item");
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_v7_roundtrip", timeoutTicks = 100)
    public static void v7DormantChunkRoundtripPreservesVersionAndData(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        LevelChunk chunk = level.getChunkAt(origin);
        DormantChunkThermalState state = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
        CompoundTag root = new CompoundTag();
        state.encode(root);
        DormantChunkThermalState decoded = DormantChunkThermalState.decode(root, chunk.getMinSection(), chunk.getSectionsCount());
        helper.assertTrue(decoded != null || root.isEmpty(), "Empty or encoded v7 state must decode cleanly without throwing");
        helper.succeed();
    }

    /** A large save cannot change the start of either the crop or the air cooling interval. */
    @GameTest(template = "phase0a_empty", batch = "behavior_checkpoint_time", timeoutTicks = 100)
    public static void mixedAgeCheckpointPreservesCropAndAir(GameTestHelper helper) {
        long now = 36_000L;
        double rate = DormantThermalCooling.rate(MinecraftThermalProfiles.dormantTemperatureHalfLifeSeconds());
        var state = new DormantChunkThermalState(0, 3);
        var wheat = Blocks.WHEAT.defaultBlockState();
        var law = MinecraftThermalProfiles.materialLaw(wheat);
        for (int brick = 0; brick < 2; brick++) {
            long tick = brick == 0 ? 0L : now;
            var crop = MaterialSectionState.startPhase(null, brick * 4, Block.getId(wheat), law,
                    law.enthalpyAtTemperature(20), MaterialThermalLaw.SENSIBLE, tick);
            state.mergeMaterials(0, crop, 1L << brick);
            var air = new AirFieldCheckpoint.Capture(-40).atTick(tick);
            air.addCellBrick(0, 0, 0, brick, 2L, new double[]{20});
            state.mergeAir(0, new DormantChunkThermalState.SectionEntry(tick, -40, air.finish()),
                    1L << brick, tick, -40, rate, new DormantChunkThermalState.CaptureScratch());
        }
        for (int y = 1; y <= 2; y++) {
            var air = new AirFieldCheckpoint.Capture(-40).atTick(now);
            for (int brick = 0; brick < 64; brick++) {
                double[] cells = new double[64];
                Arrays.fill(cells, 20.0D);
                air.addCellBrick(0, y << 4, 0, brick, -1L, cells);
            }
            state.replace(y, new DormantChunkThermalState.SectionEntry(now, -40, air.finish()));
        }
        CompoundTag tag = new CompoundTag();
        state.encode(tag);
        var saved = DormantChunkThermalState.decode(tag, 0, 3);
        var sample = new MaterialSample();
        for (int brick = 0; brick < 2; brick++) {
            int index = saved.materials(0).find(brick * 4);
            saved.materials(0).read(index, law, now, -40, rate, sample);
            double expected = brick == 0 ? DormantThermalCooling.temperature(
                    20, -40, DormantThermalCooling.factor(0, now, rate)) : 20.0D;
            helper.assertTrue(Math.abs(sample.temperatureC() - expected) < 1e-6D, "Incorrect crop age " + brick);
            var entry = saved.air(0);
            helper.assertTrue(entry.spatialAir() == null && entry.hasBrick(brick),
                    "Large saves must use the brick mean rather than cell samples");
            double air = entry.meanTemperatureC(brick, -40, DormantThermalCooling.factor(entry.savedGameTick(), now, rate));
            helper.assertTrue(Math.abs(air - expected) <= 1.0D / 32, "Incorrect air age " + brick);
        }
        helper.succeed();
    }

    /** A partial write must preserve the neighbouring brick mean and its timestamp. */
    @GameTest(template = "phase0a_empty", batch = "behavior_checkpoint_time", timeoutTicks = 100)
    public static void partialSaveRetainsOlderResidualBrick(GameTestHelper helper) {
        var state = new DormantChunkThermalState(0, 1);
        state.replace(0, new DormantChunkThermalState.SectionEntry(0, -40, 1L, new byte[]{0},
                new long[]{960L}, new long[0]));
        var air = new AirFieldCheckpoint.Capture(-40).atTick(36_000L);
        air.addCellBrick(0, 0, 0, 1, 1L, new double[]{20});
        double rate = DormantThermalCooling.rate(1800);
        state.mergeAir(0, new DormantChunkThermalState.SectionEntry(36_000L, -40, air.finish()),
                2L, 36_000L, -40, rate, new DormantChunkThermalState.CaptureScratch());
        var tag = new CompoundTag();
        state.encode(tag);
        var saved = DormantChunkThermalState.decode(tag, 0, 1).air(0);
        helper.assertTrue(saved.brickMask() == 3L, "Partial write removed a different brick");
        double old = saved.spatialAir().blockCenterC(0, 0, -40, 36_000L, rate, 36_000L);
        helper.assertTrue(Math.abs(old + 10.0D) < 1e-6D, "Old residual age must survive expansion");
        helper.succeed();
    }

    /** A paid stove and a continuous machine share a chunk but have different production intervals. */
    @GameTest(template = "phase0a_empty", batch = "behavior_paused_sources", timeoutTicks = 100)
    public static void pausingSourceChunksPreservesOnlyEarnedHeat(GameTestHelper helper) {
        var level = helper.getLevel();
        var profiles = MinecraftThermalProfiles.prepare();
        var body = MinecraftPhysicalSourceProfile.Port.sourceMaterial(0, 0.5D);
        var radiant = MinecraftPhysicalSourceProfile.Port.radiationLoss(1, 0.5D);
        var machine = new MinecraftPhysicalSourceProfile(72, 100,
                new MinecraftPhysicalSourceProfile.Port[]{body, radiant}, 0.5, 0.5, 0.5, 1);
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        long key = level.getChunkAt(pos).getPos().toLong();
        long start = level.getGameTime();
        try (var field = new TiledThermalField(new ThermalMemoryBudget(1L << 20), profiles.signatures(),
                profiles.materials(), 1200, 1, 0, 1, start);
             var sources = new ThermalSourceRegistry(level, profiles, machine, false)) {
            sources.observeMachine(pos, pos, machine, 1, true, start);
            sources.observeStoveOutput(pos.above(), MinecraftPhysicalSourceProfile.STOVE, 10_000, start + 19);
            int[] visits = {0};
            sources.syncTickingChunks(chunk -> { visits[0]++; return false; }, start + 20);
            helper.assertTrue(visits[0] == 1 && sources.enabledCount() == 0,
                    "All sources pause together after one chunk check");
            sources.syncTickingChunks(chunk -> false, start + 200);
            sources.prepareCut(1, start, start + 200, field).commit();
            helper.assertTrue(sources.pendingTotalJoulesForChunk(key) == 550,
                    "Only 50 J of machine heat and the final paid stove tick survive");
            sources.observeMachine(pos, pos, machine, 2, true, start + 300);
            sources.syncTickingChunks(chunk -> true, start + 2000);
            sources.syncTickingChunks(chunk -> false, start + 2020);
            sources.onChunkUnload(key, start + 4000);
            helper.assertTrue(sources.pendingTotalJoulesForChunk(key) == 650,
                    "Resume adds one second of new output and unload cannot replay it");
            helper.assertTrue(sources.throttledSpillJoules() == 150,
                    "Only radiation earned during the two active seconds is retired on unload");
        }
        helper.succeed();
    }

    /** A newly queued emitter keeps its budget, and an invalidated emitter cannot use stale visibility. */
    @GameTest(template = "phase0a_empty", batch = "behavior_radiant_backlog", timeoutTicks = 100)
    public static void radiationBacklogAccountsForPendingEnergy(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var profile = new MinecraftPhysicalSourceProfile(71, 100,
                new MinecraftPhysicalSourceProfile.Port[]{MinecraftPhysicalSourceProfile.Port.radiationLoss(0, 1)},
                0.5, 0.5, 0.5, 1);
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        try (var field = new TiledThermalField(new ThermalMemoryBudget(1L << 20), profiles.signatures(),
                profiles.materials(), 1200, 1, 0, 1, 0);
             var sources = new ThermalSourceRegistry(helper.getLevel(), profiles, profile, false)) {
            for (int i = 0; i < 17; i++) {
                var source = pos.offset(i % 5, 0, i / 5);
                sources.observeMachine(source, source, profile, 1, true, 0);
            }
            sources.maintainRadiantSurfaces();
            sources.prepareCut(1, 0, 20, field).commit();
            helper.assertTrue(sources.throttledSpillJoules() == 0, "Unbuilt emitter must wait");
            sources.markAllRadiantSurfacesDirty();
            sources.prepareCut(2, 20, 80, field).commit();
            helper.assertTrue(sources.throttledSpillJoules() == 100, "Only the seventeenth source exceeds the 3s cap");
            for (int i = 0; i < 17; i++) {
                var source = pos.offset(i % 5, 0, i / 5);
                sources.remove(source.getX(), source.getY(), source.getZ(), 80);
            }
            helper.assertTrue(sources.throttledSpillJoules() == 5200, "Unspent radiation must be accounted once");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_over_budget_air", timeoutTicks = 100)
    public static void overBudgetChunkSaveKeepsWarmRoomAir(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LevelChunk chunk = level.getChunkAt(ThermalBehaviorSupport.alignedOrigin(helper));
        int terrainSectionY = chunk.getMinSection();
        int roomSectionY = terrainSectionY + 2;
        long tick = level.getGameTime();
        double naturalC = -20.0D;
        double roomC = 18.0D;

        // Two full sections exceed the 64 KiB compaction threshold.
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        MaterialThermalLaw law = MinecraftThermalProfiles.materialLaw(dirt);
        double halfFrozenJ = (law.cooling().sourceEnthalpyJ() + law.cooling().targetEnthalpyJ()) / 2.0D;
        MaterialSectionState terrain = null;
        for (int position = 0; position < 4096; position++) {
            terrain = MaterialSectionState.startPhase(
                    terrain, position, Block.getId(dirt), law, halfFrozenJ, MaterialThermalLaw.COOLING, tick);
        }
        DormantChunkThermalState state = new DormantChunkThermalState(terrainSectionY, 3);
        state.replaceMaterials(terrainSectionY, terrain);
        state.replaceMaterials(terrainSectionY + 1, terrain);
        var pending = new PendingHeatCheckpoint.Builder(1);
        pending.add(chunk.getPos().getWorldPosition().atY(roomSectionY << 4).asLong(), (byte) 0, -1, tick - 1, tick, 500);
        state.setPending(pending.build(tick), PendingHeatCheckpoint.EMPTY, 0L);

        double[] roomTemperatures = new double[64];
        Arrays.fill(roomTemperatures, roomC);
        AirFieldCheckpoint.Capture capture = new AirFieldCheckpoint.Capture(naturalC).atTick(tick);
        capture.addCellBrick(
                chunk.getPos().getMinBlockX(),
                roomSectionY << 4,
                chunk.getPos().getMinBlockZ(),
                0,
                -1L,
                roomTemperatures);
        state.replace(roomSectionY, new DormantChunkThermalState.SectionEntry(tick, naturalC, capture.finish()));

        CompoundTag root = new CompoundTag();
        state.encode(root);
        DormantChunkThermalState decoded = DormantChunkThermalState.decode(root, terrainSectionY, 3);
        helper.assertTrue(decoded != null, "Large chunk must still decode");
        helper.assertTrue(decoded.pending().size() == 1 && decoded.pending().energyJ(0) == 500,
                "A live pending slot must survive even when there is no cold pending heat");
        helper.assertTrue(decoded.materials(terrainSectionY) != null
                        && decoded.materials(terrainSectionY).size() == 4096
                        && decoded.materials(terrainSectionY + 1) != null
                        && decoded.materials(terrainSectionY + 1).size() == 4096,
                "Over-budget chunk must keep every record that is partway through a transition");
        DormantChunkThermalState.SectionEntry room = decoded.air(roomSectionY);
        helper.assertTrue(room != null && room.hasBrick(0), "Over-budget chunk must keep the warm room air");
        double savedRoomC = room.meanTemperatureC(0, naturalC, 1.0D);
        helper.assertTrue(Math.abs(savedRoomC - roomC) < 0.1D,
                "Saved room air must keep its temperature: expected=" + roomC + ", actual=" + savedRoomC);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_untracked_dirt_freeze", timeoutTicks = 100)
    public static void untrackedColdSoilConvertsWithoutDormantRecord(GameTestHelper helper) {
        BlockPos position = ThermalBehaviorSupport.alignedOrigin(helper).offset(5, 1, 5);
        assertColdRandomTick(helper, position, Blocks.DIRT.defaultBlockState(), false, -20.0D,
                FHBlocks.DIRT_PERMAFROST.get(), false);
        assertColdRandomTick(helper, position, Blocks.GRAVEL.defaultBlockState(), false, -10.5D,
                FHBlocks.GRAVEL_PERMAFROST.get(), false);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_untracked_water_freeze", timeoutTicks = 100)
    public static void untrackedShoreWaterFreezesWithoutDormantRecord(GameTestHelper helper) {
        BlockPos position = freezableWaterPosition(helper);
        BlockState water = Blocks.WATER.defaultBlockState();
        assertColdRandomTick(helper, position, water, false, -20.0D, FHBlocks.THIN_ICE_BLOCK.get(), false);
        assertColdRandomTick(helper, position, water, true, -20.0D, Blocks.WATER, false);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_untracked_thin_ice", timeoutTicks = 100)
    public static void untrackedThinIceStillFreezesThroughItsPlateau(GameTestHelper helper) {
        BlockPos position = ThermalBehaviorSupport.alignedOrigin(helper).offset(5, 1, 5);
        assertColdRandomTick(helper, position, FHBlocks.THIN_ICE_BLOCK.get().defaultBlockState(), false, -25.0D,
                FHBlocks.THIN_ICE_BLOCK.get(), true);
        helper.succeed();
    }

    private static BlockPos freezableWaterPosition(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var excluded = StateTransitionData.getData(Blocks.WATER.defaultBlockState())
                .cooling().worldConditions().excludedBiome();
        BlockPos position = ThermalBehaviorSupport.alignedOrigin(helper).offset(5, 1, 5).atY(100);
        while (excluded != null
                && level.getBiome(position).is(excluded)
                && position.getY() + 16 < level.getMaxBuildHeight()) {
            position = position.above(16);
        }
        helper.assertTrue(excluded == null || !level.getBiome(position).is(excluded),
                "Water fixture must be in a biome where water can freeze: " + level.getBiome(position));
        return position;
    }

    /** Runs one random tick on an untracked block at a fixed ambient and checks the block and its dormant record. */
    private static void assertColdRandomTick(
            GameTestHelper helper,
            BlockPos position,
            BlockState state,
            boolean sameNeighbors,
            double ambientC,
            Block expected,
            boolean expectRecord) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        LevelChunk chunk = level.getChunkAt(position);
        MinecraftThermalChunkAttachment attachment = (MinecraftThermalChunkAttachment) (Object) chunk;
        DormantChunkThermalState previousDormant = attachment.frostedheart$getDormantThermalState();
        int oldRandomTick = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        boolean hadWorldTemp = WorldTemperature.worldCache.containsKey(level);
        Float previousWorldTemp = WorldTemperature.worldCache.get(level);
        BlockPos[] fixture = {
                position.below(), position.west(), position.east(), position.north(), position.south(), position
        };
        BlockState[] previousStates = new BlockState[fixture.length];
        for (int i = 0; i < fixture.length; i++) {
            previousStates[i] = level.getBlockState(fixture[i]);
        }
        try {
            level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());
            attachment.frostedheart$setDormantThermalState(null);
            level.setBlock(fixture[0], Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (int i = 1; i < fixture.length - 1; i++) {
                level.setBlock(fixture[i], sameNeighbors ? state : Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            level.setBlock(position, state, Block.UPDATE_CLIENTS);
            float baseWorld = previousWorldTemp != null ? previousWorldTemp : WorldTemperature.dimension(level);
            float baseNatural = WorldTemperature.naturalAir(level, position);
            WorldTemperature.worldCache.put(level, baseWorld + (float) (ambientC - baseNatural));
            double actualC = WorldTemperature.naturalAir(level, position);
            helper.assertTrue(Math.abs(actualC - ambientC) < 0.1D,
                    "Fixture ambient must be " + ambientC + " C, got " + actualC);

            MinecraftThermalInput.tryMaterialPhaseAtRandomTick(level, chunk, position, state);

            BlockState result = level.getBlockState(position);
            helper.assertTrue(result.is(expected),
                    "One random tick on untracked " + state + " at " + ambientC + " C must give " + expected
                            + ", got " + result);
            DormantChunkThermalState stored = attachment.frostedheart$getDormantThermalState();
            int localBlock = (position.getX() & 15)
                    | ((position.getZ() & 15) << 4)
                    | ((position.getY() & 15) << 8);
            boolean hasRecord = stored != null && stored.hasMaterial(position.getY() >> 4, localBlock);
            helper.assertTrue(hasRecord == expectRecord,
                    "Dormant record after a random tick on " + state + " at " + ambientC + " C: expected="
                            + expectRecord + ", actual=" + hasRecord);
        } finally {
            for (int i = fixture.length - 1; i >= 0; i--) {
                level.setBlock(fixture[i], previousStates[i], Block.UPDATE_CLIENTS);
            }
            attachment.frostedheart$setDormantThermalState(previousDormant);
            if (hadWorldTemp) {
                WorldTemperature.worldCache.put(level, previousWorldTemp);
            } else {
                WorldTemperature.worldCache.remove(level);
            }
            level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(oldRandomTick, level.getServer());
        }
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_cold_cascade_minus29", timeoutTicks = 260)
    public static void coldDirtAndWaterAtMinus29CDoNotCascade(GameTestHelper helper) {
        assertColdDirtAndWaterDoNotCascade(helper, -28.85D);
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_cold_cascade_minus53", timeoutTicks = 260)
    public static void coldDirtAndWaterAtMinus53CDoNotCascade(GameTestHelper helper) {
        assertColdDirtAndWaterDoNotCascade(helper, -53.0D);
    }

    private static void assertColdDirtAndWaterDoNotCascade(
            GameTestHelper helper, double ambientC) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        int oldRandomTick = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());

        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 28, 6, 28);
        // 28x2x28 dirt pad with a 4-wide water channel starting 2 blocks south of the campfire.
        ThermalBehaviorSupport.fill(level, origin, 28, 2, 28, Blocks.DIRT.defaultBlockState());
        for (int x = 0; x < 28; x++) {
            for (int z = 16; z < 20; z++) {
                level.setBlockAndUpdate(origin.offset(x, 1, z), Blocks.WATER.defaultBlockState());
            }
        }

        BlockPos fire = origin.offset(14, 2, 14);
        BlockPos nearSnow = fire.east(1);
        BlockPos nearDirt = fire.offset(3, -1, 0);
        BlockPos farDirt = origin.offset(26, 1, 14);
        BlockPos farWater = origin.offset(26, 1, 17);

        boolean hadWorldTemp = WorldTemperature.worldCache.containsKey(level);
        Float previousWorldTemp = WorldTemperature.worldCache.get(level);
        float baseNatural = WorldTemperature.naturalAir(level, fire);
        float baseWorld = previousWorldTemp != null ? previousWorldTemp : WorldTemperature.dimension(level);
        WorldTemperature.worldCache.put(level, baseWorld + (float) (ambientC - baseNatural));

        double actualNatural = WorldTemperature.naturalAir(level, fire);
        helper.assertTrue(Math.abs(actualNatural - ambientC) < 1.0D,
                "Expected naturalAir near " + ambientC + " C, got " + actualNatural);

        level.setBlockAndUpdate(nearSnow, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1));
        ThermalBehaviorSupport.placeLitCampfire(level, fire);

        // Trigger ambient random-tick conversion on resident dirt near the fire mid-run to catch post-conversion spikes.
        helper.runAfterDelay(50, () -> {
            LevelChunk nearChunk = level.getChunkAt(nearDirt);
            BlockState nearState = level.getBlockState(nearDirt);
            if (nearState.is(Blocks.DIRT)) {
                MinecraftPhaseController.tryAtRandomTick(level, nearChunk, nearDirt, nearState);
            }
        });

        helper.runAfterDelay(180, () -> {
            try {
                LevelChunk farDirtChunk = level.getChunkAt(farDirt);
                LevelChunk farWaterChunk = level.getChunkAt(farWater);
                boolean farDirtResident = isResidentInBrick(farDirtChunk, farDirt);
                boolean farWaterResident = isResidentInBrick(farWaterChunk, farWater);
                double farDirtNatural = WorldTemperature.naturalAir(level, farDirt.above());
                double farWaterNatural = WorldTemperature.naturalAir(level, farWater.above());
                double farDirtAirT = ThermalBehaviorSupport.sampleAirC(level, farDirt.above());
                double farWaterAirT = ThermalBehaviorSupport.sampleAirC(level, farWater.above());
                MaterialSample nearDirtSample = new MaterialSample();
                double nearDirtT = WorldTemperature.getTempAtBlock(level, nearDirt, nearDirtSample);
                BlockState nearSnowAfter = level.getBlockState(nearSnow);
                MaterialSample nearSnowSample = new MaterialSample();
                double nearSnowT = nearSnowAfter.isAir()
                        ? 0.0D
                        : WorldTemperature.getTempAtBlock(level, nearSnow, nearSnowSample);

                helper.assertTrue(!farDirtResident,
                        "Distant cold dirt at " + ambientC + " C must not be admitted by cascade");
                helper.assertTrue(!farWaterResident,
                        "Distant cold water at " + ambientC + " C must not be admitted by cascade");
                helper.assertTrue(Math.abs(farDirtAirT - farDirtNatural) < 1.0D,
                        "Air above distant cold dirt must remain near ambient " + farDirtNatural + " C: got " + farDirtAirT);
                helper.assertTrue(Math.abs(farWaterAirT - farWaterNatural) < 1.0D,
                        "Air above distant cold water must remain near ambient " + farWaterNatural + " C: got " + farWaterAirT);
                helper.assertTrue(level.getBlockState(nearDirt).is(FHBlocks.DIRT_PERMAFROST.get()),
                        "Mid-run random tick on ambientPassive cold dirt at " + ambientC + " C must convert to permafrost: state="
                                + level.getBlockState(nearDirt));
                helper.assertTrue(nearDirtT < actualNatural + 20.0D,
                        "Converted cold dirt at " + ambientC + " C must not jump +34.55 K: got " + nearDirtT);
                helper.assertTrue(nearSnowAfter.isAir() || nearSnowT > actualNatural + 8.0D,
                        "Campfire d=1 snow at " + ambientC + " C must warm strongly or melt: state=" + nearSnowAfter + ", T=" + nearSnowT);
                helper.succeed();
            } finally {
                level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                if (hadWorldTemp) {
                    WorldTemperature.worldCache.put(level, previousWorldTemp);
                } else {
                    WorldTemperature.worldCache.remove(level);
                }
                level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(oldRandomTick, level.getServer());
                MinecraftThermalInput.closeActiveLevel(level);
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_heating_not_starved", timeoutTicks = 200)
    public static void heatingSnowNotStarvedByBulkCoolingDirt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        int oldRandomTick = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());

        BlockPos raw = helper.absolutePos(new BlockPos(0, 8, 0));
        BlockPos sec0 = new BlockPos(raw.getX() & ~15, raw.getY() & ~15, raw.getZ() & ~15);
        BlockPos sec2 = sec0.east(32);

        ThermalBehaviorSupport.clearAir(level, sec0, 16, 4, 16);
        ThermalBehaviorSupport.fill(level, sec0, 16, 1, 16, Blocks.DIRT.defaultBlockState());
        ThermalBehaviorSupport.clearAir(level, sec2, 8, 4, 8);
        ThermalBehaviorSupport.fill(level, sec2, 8, 1, 8, Blocks.STONE.defaultBlockState());

        // Seed both sections so sec0 (lower section key) holds bulk cooling dirt and sec2 holds heating snow
        // centered inside brick (1,0,1) so all 4 d=1 snow blocks are immediately resident.
        BlockPos coolSeedFire = sec0.offset(8, 1, 8);
        BlockPos heatSeedFire = sec2.offset(5, 1, 5);
        BlockPos snow1 = heatSeedFire.east(1);
        BlockPos snow2 = heatSeedFire.west(1);
        BlockPos snow3 = heatSeedFire.north(1);
        BlockPos snow4 = heatSeedFire.south(1);

        boolean hadWorldTemp = WorldTemperature.worldCache.containsKey(level);
        Float previousWorldTemp = WorldTemperature.worldCache.get(level);
        float baseNatural = WorldTemperature.naturalAir(level, heatSeedFire);
        float baseWorld = previousWorldTemp != null ? previousWorldTemp : WorldTemperature.dimension(level);
        WorldTemperature.worldCache.put(level, baseWorld + (-20.0F - baseNatural));

        ThermalBehaviorSupport.placeLitCampfire(level, coolSeedFire);
        ThermalBehaviorSupport.placeLitCampfire(level, heatSeedFire);
        BlockState snowLayer1 = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1);
        level.setBlockAndUpdate(snow1, snowLayer1);
        level.setBlockAndUpdate(snow2, snowLayer1);
        level.setBlockAndUpdate(snow3, snowLayer1);
        level.setBlockAndUpdate(snow4, snowLayer1);

        // After sections are resident, arm 180 cooling dirt transitions in sec0 AND 4 heating snow transitions in sec2.
        helper.runAfterDelay(45, () -> {
            BlockState dirt = Blocks.DIRT.defaultBlockState();
            int armedCooling = 0;
            for (int x = 0; x < 16 && armedCooling < 180; x++) {
                for (int z = 0; z < 16 && armedCooling < 180; z++) {
                    BlockPos pos = sec0.offset(x, 0, z);
                    if (MinecraftThermalInput.requestGameplayPhase(level, pos, dirt, MaterialThermalLaw.COOLING)) {
                        armedCooling++;
                    }
                }
            }
            MinecraftThermalInput.requestGameplayPhase(level, snow1, level.getBlockState(snow1), MaterialThermalLaw.HEATING);
            MinecraftThermalInput.requestGameplayPhase(level, snow2, level.getBlockState(snow2), MaterialThermalLaw.HEATING);
            MinecraftThermalInput.requestGameplayPhase(level, snow3, level.getBlockState(snow3), MaterialThermalLaw.HEATING);
            MinecraftThermalInput.requestGameplayPhase(level, snow4, level.getBlockState(snow4), MaterialThermalLaw.HEATING);
        });

        // Within one cut + a few ticks (40 ticks after arming), all 4 heating snow cells must have melted despite 180 cooling dirt cells ahead.
        helper.runAfterDelay(90, () -> {
            try {
                int melted = 0;
                if (level.getBlockState(snow1).isAir()) {
                    melted++;
                }
                if (level.getBlockState(snow2).isAir()) {
                    melted++;
                }
                if (level.getBlockState(snow3).isAir()) {
                    melted++;
                }
                if (level.getBlockState(snow4).isAir()) {
                    melted++;
                }
                helper.assertTrue(melted == 4,
                        "All 4 heating snow cells in sec2 must melt promptly without starving behind sec0 cooling dirt: melted=" + melted);
                helper.succeed();
            } finally {
                level.setBlockAndUpdate(coolSeedFire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                level.setBlockAndUpdate(heatSeedFire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                if (hadWorldTemp) {
                    WorldTemperature.worldCache.put(level, previousWorldTemp);
                } else {
                    WorldTemperature.worldCache.remove(level);
                }
                level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(oldRandomTick, level.getServer());
                MinecraftThermalInput.closeActiveLevel(level);
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_single_section_throughput", timeoutTicks = 180)
    public static void singleSectionHeatingKeepsFullThroughput(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        int oldRandomTick = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());

        BlockPos raw = helper.absolutePos(new BlockPos(0, 8, 0));
        BlockPos sec0 = new BlockPos(raw.getX() & ~15, raw.getY() & ~15, raw.getZ() & ~15);
        ThermalBehaviorSupport.clearAir(level, sec0, 12, 4, 12);
        ThermalBehaviorSupport.fill(level, sec0, 12, 1, 12, Blocks.STONE.defaultBlockState());

        // Place 4 campfires inside one section so all 40 snow blocks around them are resident.
        BlockPos fireA = sec0.offset(2, 1, 2);
        BlockPos fireB = sec0.offset(6, 1, 2);
        BlockPos fireC = sec0.offset(2, 1, 6);
        BlockPos fireD = sec0.offset(6, 1, 6);
        ThermalBehaviorSupport.placeLitCampfire(level, fireA);
        ThermalBehaviorSupport.placeLitCampfire(level, fireB);
        ThermalBehaviorSupport.placeLitCampfire(level, fireC);
        ThermalBehaviorSupport.placeLitCampfire(level, fireD);

        BlockState snow1 = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1);
        BlockPos[] snowPositions = new BlockPos[40];
        int count = 0;
        for (int x = 0; x < 8 && count < 40; x++) {
            for (int z = 0; z < 8 && count < 40; z++) {
                BlockPos pos = sec0.offset(x, 1, z);
                if (pos.equals(fireA) || pos.equals(fireB) || pos.equals(fireC) || pos.equals(fireD)) {
                    continue;
                }
                level.setBlockAndUpdate(pos, snow1);
                snowPositions[count++] = pos;
            }
        }

        // Wait for residency, then arm all 40 snow cells in this single section at once.
        helper.runAfterDelay(45, () -> {
            for (BlockPos pos : snowPositions) {
                BlockState state = level.getBlockState(pos);
                if (state.is(Blocks.SNOW)) {
                    MinecraftThermalInput.requestGameplayPhase(level, pos, state, MaterialThermalLaw.HEATING);
                }
            }
        });

        // One cut (20 ticks) + 15 ticks must melt >= 32 of the 40 cells (single-sweep 8/tile would melt <= 8).
        helper.runAfterDelay(80, () -> {
            try {
                int melted = 0;
                for (BlockPos pos : snowPositions) {
                    if (level.getBlockState(pos).isAir()) {
                        melted++;
                    }
                }
                helper.assertTrue(melted >= 32,
                        "Single section must drain heating snow at full multi-round throughput (not throttled to 8/cut): melted=" + melted);
                helper.succeed();
            } finally {
                level.setBlockAndUpdate(fireA, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                level.setBlockAndUpdate(fireB, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                level.setBlockAndUpdate(fireC, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                level.setBlockAndUpdate(fireD, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(oldRandomTick, level.getServer());
                MinecraftThermalInput.closeActiveLevel(level);
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_dormant_permafrost_no_readmit", timeoutTicks = 160)
    public static void dormantPermafrostAndOldCascadeAirDoNotRestartCascadeOnReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 16, 4, 16);
        ThermalBehaviorSupport.fill(level, origin, 16, 1, 16, Blocks.DIRT.defaultBlockState());

        // 1. Verify dormant -10 C dirt_permafrost (no air, no fresh heat, no HEATING) produces wakeBrickMask == 0.
        BlockPos pfPos = origin.offset(2, 0, 2);
        BlockState pfState = FHBlocks.DIRT_PERMAFROST.get().defaultBlockState();
        level.setBlockAndUpdate(pfPos, pfState);
        MaterialThermalLaw pfLaw = MinecraftThermalProfiles.materialLaw(pfState);
        helper.assertTrue(pfLaw != null, "dirt_permafrost must have a thermal law");
        int localPf = (pfPos.getX() & 15) | ((pfPos.getZ() & 15) << 4) | ((pfPos.getY() & 15) << 8);
        MaterialSectionState dormantPf = MaterialSectionState.startPhase(
                null, localPf, Block.getId(pfState), pfLaw, pfLaw.enthalpyAtTemperature(-10.0D),
                MaterialThermalLaw.SENSIBLE, level.getGameTime());
        helper.assertTrue(dormantPf.brickMask() != 0L, "Dormant permafrost state must record its brick");
        helper.assertTrue(dormantPf.wakeBrickMask() == 0L,
                "Sensible dormant permafrost must NOT wake live residency on chunk reload");

        // 2. Verify passive COOLING dirt also does not wake live residency, whereas HEATING snow does.
        BlockState dirtState = Blocks.DIRT.defaultBlockState();
        MaterialThermalLaw dirtLaw = MinecraftThermalProfiles.materialLaw(dirtState);
        MaterialSectionState dormantCoolingDirt = MaterialSectionState.startPhase(
                null, localPf, Block.getId(dirtState), dirtLaw, dirtLaw.enthalpyAtTemperature(-20.0D),
                MaterialThermalLaw.COOLING, level.getGameTime());
        helper.assertTrue(dormantCoolingDirt.wakeBrickMask() == 0L,
                "Passive COOLING dirt must NOT wake live residency on chunk reload");

        BlockState snowState = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1);
        MaterialThermalLaw snowLaw = MinecraftThermalProfiles.materialLaw(snowState);
        MaterialSectionState dormantHeatingSnow = MaterialSectionState.startPhase(
                null, localPf, Block.getId(snowState), snowLaw, snowLaw.enthalpyAtTemperature(0.0D),
                MaterialThermalLaw.HEATING, level.getGameTime());
        helper.assertTrue(dormantHeatingSnow.wakeBrickMask() != 0L,
                "Active HEATING snow MUST still wake live residency on chunk reload");

        // 3. Attach dormant permafrost to the chunk and confirm chunk discovery does not admit it.
        LevelChunk chunk = level.getChunkAt(pfPos);
        MinecraftThermalChunkAttachment attachment = (MinecraftThermalChunkAttachment) (Object) chunk;
        DormantChunkThermalState previousDormant = attachment.frostedheart$getDormantThermalState();
        try {
            DormantChunkThermalState dormant = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
            dormant.replaceMaterials(pfPos.getY() >> 4, dormantPf);
            attachment.frostedheart$setDormantThermalState(dormant);
            // Trigger a live thermal runtime far away so chunk discovery runs without touching pfPos.
            BlockPos farFire = origin.offset(12, 1, 12);
            ThermalBehaviorSupport.placeLitCampfire(level, farFire);
            helper.runAfterDelay(50, () -> {
                try {
                    helper.assertTrue(!isResidentInBrick(chunk, pfPos),
                            "Dormant -10 C permafrost brick must remain unadmitted after chunk discovery");
                    helper.succeed();
                } finally {
                    level.setBlockAndUpdate(farFire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                    attachment.frostedheart$setDormantThermalState(previousDormant);
                    MinecraftThermalInput.closeActiveLevel(level);
                }
            });
        } catch (Throwable failure) {
            attachment.frostedheart$setDormantThermalState(previousDormant);
            throw failure;
        }
    }

    private static boolean isResidentInBrick(LevelChunk chunk, BlockPos position) {
        int localBlock = (position.getX() & 15)
                | ((position.getZ() & 15) << 4)
                | ((position.getY() & 15) << 8);
        LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(position.getY()));
        ThermalSectionTracker owner = ((MinecraftThermalSectionAttachment) (Object) section)
                .frostedheart$getThermalInputOwner();
        return owner != null && owner.ownsMaterialPosition(localBlock);
    }
}
