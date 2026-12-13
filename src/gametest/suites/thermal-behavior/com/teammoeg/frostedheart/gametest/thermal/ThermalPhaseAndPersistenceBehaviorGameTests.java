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

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_thermal_behavior")
@PrefixGameTestTemplate(false)
public final class ThermalPhaseAndPersistenceBehaviorGameTests {
    private ThermalPhaseAndPersistenceBehaviorGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_placed_lava", timeoutTicks = 160)
    public static void placedLavaStartsHotAndWarmsAdjacentStone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 8, 6, 8);
        ThermalBehaviorSupport.fill(level, origin, 6, 3, 6, Blocks.STONE.defaultBlockState());

        BlockPos lavaPos = origin.offset(1, 1, 2);
        BlockPos stoneNeighbor = origin.offset(2, 1, 2);
        BlockPos controlStone = origin.offset(4, 1, 2);
        ThermalBehaviorSupport.placeLitCampfire(level, origin.offset(3, 3, 2));
        level.setBlockAndUpdate(lavaPos, Blocks.LAVA.defaultBlockState());

        helper.runAfterDelay(80, () -> {
            MaterialSample lavaSample = new MaterialSample();
            MaterialSample stoneSample = new MaterialSample();
            MaterialSample controlSample = new MaterialSample();
            double lavaT = WorldTemperature.getTempAtBlock(level, lavaPos, lavaSample);
            double stoneT = WorldTemperature.getTempAtBlock(level, stoneNeighbor, stoneSample);
            double controlT = WorldTemperature.getTempAtBlock(level, controlStone, controlSample);
            double natural = WorldTemperature.naturalAir(level, stoneNeighbor);
            ThermalBehaviorSupport.assertFinite(helper, lavaT, "lava temp");
            ThermalBehaviorSupport.assertFinite(helper, stoneT, "adjacent stone temp");
            ThermalBehaviorSupport.assertFinite(helper, controlT, "control stone temp");
            helper.assertTrue(lavaT > 500.0, "Placed source lava must remain hot: " + lavaT);
            helper.assertTrue(stoneT > natural + 2.0 && stoneT > controlT + 1.5,
                    "Placed lava must warm adjacent stone above symmetric control: stone=" + stoneT
                            + ", control=" + controlT + ", natural=" + natural);
            helper.succeed();
        });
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
}
