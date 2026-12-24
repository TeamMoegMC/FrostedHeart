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
import com.teammoeg.frostedheart.content.climate.block.stove.IronRoomStoveBlock;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_thermal_behavior")
@PrefixGameTestTemplate(false)
public final class ThermalEnclosureSpillBehaviorGameTests {
    private ThermalEnclosureSpillBehaviorGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_sealed_cabin", timeoutTicks = 220)
    public static void sealedCabinHoldsHeatAndWallInsulatesOutside(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 10);
        ThermalBehaviorSupport.buildHollowBox(
                level, origin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());

        BlockPos fire = origin.offset(2, 1, 2);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);
        BlockPos inside = origin.offset(1, 2, 2);
        BlockPos outside = origin.offset(6, 2, 2);

        helper.runAfterDelay(160, () -> {
            double natural = WorldTemperature.naturalAir(level, inside);
            double insideC = ThermalBehaviorSupport.sampleAirC(level, inside);
            double outsideC = ThermalBehaviorSupport.sampleAirC(level, outside);
            ThermalBehaviorSupport.assertFinite(helper, insideC, "inside cabin air");
            ThermalBehaviorSupport.assertFinite(helper, outsideC, "outside cabin air");
            helper.assertTrue(insideC > natural + 1.0,
                    "Sealed cabin must warm well above natural: inside=" + insideC + ", natural=" + natural);
            helper.assertTrue(insideC - outsideC > 0.8,
                    "Cabin walls must insulate interior from exterior: inside=" + insideC + ", outside=" + outsideC);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_slab_enclosure", timeoutTicks = 220)
    public static void slabFloorAndSlabCeilingInsulateRoom(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 10);
        BlockState bottomSlab = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState topSlab = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
        ThermalBehaviorSupport.buildHollowBox(
                level, origin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                bottomSlab,
                topSlab);

        BlockPos fire = origin.offset(2, 1, 2);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);
        BlockPos inside = origin.offset(1, 2, 2);

        helper.runAfterDelay(160, () -> {
            double natural = WorldTemperature.naturalAir(level, inside);
            double insideC = ThermalBehaviorSupport.sampleAirC(level, inside);
            ThermalBehaviorSupport.assertFinite(helper, insideC, "slab room air");
            helper.assertTrue(insideC > natural + 0.8,
                    "Slab-floored/roofed room should retain warmth: inside=" + insideC + ", natural=" + natural);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_glass_pane", timeoutTicks = 220)
    public static void glassPanesSealConvectionBetterThanOpenHole(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 14, 6, 8);

        BlockPos glazedOrigin = origin.offset(0, 0, 0);
        ThermalBehaviorSupport.buildHollowBox(
                level, glazedOrigin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        for (int z = 1; z <= 3; z++) {
            level.setBlockAndUpdate(glazedOrigin.offset(4, 2, z), Blocks.GLASS_PANE.defaultBlockState());
        }
        ThermalBehaviorSupport.placeLitCampfire(level, glazedOrigin.offset(2, 1, 2));

        BlockPos openOrigin = origin.offset(7, 0, 0);
        ThermalBehaviorSupport.buildHollowBox(
                level, openOrigin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        for (int z = 1; z <= 3; z++) {
            level.setBlockAndUpdate(openOrigin.offset(4, 2, z), Blocks.AIR.defaultBlockState());
        }
        ThermalBehaviorSupport.placeLitCampfire(level, openOrigin.offset(2, 1, 2));

        helper.runAfterDelay(160, () -> {
            double glazedC = ThermalBehaviorSupport.sampleAirC(level, glazedOrigin.offset(1, 2, 2));
            double openC = ThermalBehaviorSupport.sampleAirC(level, openOrigin.offset(1, 2, 2));
            ThermalBehaviorSupport.assertFinite(helper, glazedC, "glazed room air");
            ThermalBehaviorSupport.assertFinite(helper, openC, "open room air");
            helper.assertTrue(glazedC > openC,
                    "Glass pane window should retain more warmth than open hole: glazed=" + glazedC + ", open=" + openC);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_door_toggle", timeoutTicks = 260)
    public static void repeatedDoorTogglePreservesRoomWarmth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 10);
        ThermalBehaviorSupport.buildHollowBox(
                level, origin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());

        BlockPos doorLower = origin.offset(4, 1, 2);
        BlockPos doorUpper = doorLower.above();
        BlockState closedLower = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER).setValue(DoorBlock.OPEN, false);
        BlockState closedUpper = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER).setValue(DoorBlock.OPEN, false);
        level.setBlockAndUpdate(doorLower, closedLower);
        level.setBlockAndUpdate(doorUpper, closedUpper);
        ThermalBehaviorSupport.placeLitCampfire(level, origin.offset(2, 1, 2));
        BlockPos inside = origin.offset(1, 2, 2);

        helper.runAfterDelay(140, () -> {
            double beforeToggle = ThermalBehaviorSupport.sampleAirC(level, inside);
            for (int toggle = 0; toggle < 4; toggle++) {
                boolean open = (toggle & 1) == 0;
                level.setBlockAndUpdate(doorLower, closedLower.setValue(DoorBlock.OPEN, open));
                level.setBlockAndUpdate(doorUpper, closedUpper.setValue(DoorBlock.OPEN, open));
            }
            helper.runAfterDelay(40, () -> {
                double afterToggle = ThermalBehaviorSupport.sampleAirC(level, inside);
                double natural = WorldTemperature.naturalAir(level, inside);
                ThermalBehaviorSupport.assertFinite(helper, afterToggle, "after door toggle");
                helper.assertTrue(afterToggle > natural + 0.8,
                        "Repeated door toggling must not reset room to natural: before=" + beforeToggle + ", after=" + afterToggle + ", natural=" + natural);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_iron_bars_vs_wall", timeoutTicks = 300)
    public static void ironBarsEqualizeRoomsWhileWallsInsulate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 14);
        ThermalBehaviorSupport.buildHollowBox(
                level, origin, 9, 4, 5,
                Blocks.STONE_BRICKS.defaultBlockState(),
                Blocks.STONE_BRICKS.defaultBlockState(),
                Blocks.STONE_BRICKS.defaultBlockState());
        for (int y = 1; y <= 2; y++) {
            for (int z = 1; z <= 3; z++) {
                level.setBlockAndUpdate(origin.offset(4, y, z), Blocks.IRON_BARS.defaultBlockState());
            }
        }
        ThermalBehaviorSupport.placeLitCampfire(level, origin.offset(2, 1, 2));

        BlockPos walledOrigin = origin.offset(0, 0, 7);
        ThermalBehaviorSupport.buildHollowBox(
                level, walledOrigin, 9, 4, 5,
                Blocks.STONE_BRICKS.defaultBlockState(),
                Blocks.STONE_BRICKS.defaultBlockState(),
                Blocks.STONE_BRICKS.defaultBlockState());
        for (int y = 1; y <= 2; y++) {
            for (int z = 1; z <= 3; z++) {
                level.setBlockAndUpdate(walledOrigin.offset(4, y, z), Blocks.STONE_BRICKS.defaultBlockState());
            }
        }
        ThermalBehaviorSupport.placeLitCampfire(level, walledOrigin.offset(2, 1, 2));

        helper.runAfterDelay(240, () -> {
            double barsAdjacent = ThermalBehaviorSupport.sampleAirC(level, origin.offset(5, 2, 2));
            double barsNatural = WorldTemperature.naturalAir(level, origin.offset(5, 2, 2));
            double walledAdjacent = ThermalBehaviorSupport.sampleAirC(level, walledOrigin.offset(5, 2, 2));
            double walledNatural = WorldTemperature.naturalAir(level, walledOrigin.offset(5, 2, 2));
            ThermalBehaviorSupport.assertFinite(helper, barsAdjacent, "bars adjacent");
            ThermalBehaviorSupport.assertFinite(helper, walledAdjacent, "walled adjacent");
            double barsRise = barsAdjacent - barsNatural;
            double walledRise = walledAdjacent - walledNatural;
            helper.assertTrue(barsRise > 0.3 && barsRise > walledRise + 0.25,
                    "Iron bars must allow significantly more heat into adjacent room than a solid wall: barsRise="
                            + barsRise + ", walledRise=" + walledRise);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_cross_chunk_cabin", timeoutTicks = 220)
    public static void crossChunkCabinHeatsSmoothlyAcrossBoundary(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = ThermalBehaviorSupport.alignedOrigin(helper);
        int boundaryX = ((base.getX() >> 4) + 1) << 4;
        BlockPos origin = new BlockPos(boundaryX - 2, base.getY(), base.getZ());
        ThermalBehaviorSupport.clearAir(level, origin, 8, 6, 8);
        ThermalBehaviorSupport.buildHollowBox(
                level, origin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());

        ThermalBehaviorSupport.placeLitCampfire(level, origin.offset(2, 1, 2));
        BlockPos westChunkProbe = origin.offset(1, 2, 2);
        BlockPos eastChunkProbe = origin.offset(3, 2, 2);

        helper.runAfterDelay(160, () -> {
            double westC = ThermalBehaviorSupport.sampleAirC(level, westChunkProbe);
            double eastC = ThermalBehaviorSupport.sampleAirC(level, eastChunkProbe);
            double natural = WorldTemperature.naturalAir(level, westChunkProbe);
            ThermalBehaviorSupport.assertFinite(helper, westC, "west chunk probe");
            ThermalBehaviorSupport.assertFinite(helper, eastC, "east chunk probe");
            helper.assertTrue(westC > natural + 0.8 && eastC > natural + 0.8,
                    "Both sides of chunk boundary must warm: west=" + westC + ", east=" + eastC + ", natural=" + natural);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_spill_thin_snow", timeoutTicks = 280)
    public static void blockedStoveOutletSpillsOverThinSnowWithoutPowerLoss(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 14, 7, 8);

        BlockPos openRoom = origin.offset(0, 0, 0);
        ThermalBehaviorSupport.buildHollowBox(
                level, openRoom, 5, 5, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos openStove = openRoom.offset(2, 1, 2);
        placeLitIronStove(level, openStove);

        BlockPos blockedRoom = origin.offset(7, 0, 0);
        ThermalBehaviorSupport.buildHollowBox(
                level, blockedRoom, 5, 5, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos blockedStove = blockedRoom.offset(2, 1, 2);
        placeLitIronStove(level, blockedStove);
        level.setBlockAndUpdate(blockedStove.above(), Blocks.STONE_BRICKS.defaultBlockState());
        BlockState twoLayerSnow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2);
        BlockState bottomSlab = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        level.setBlockAndUpdate(blockedStove.west(), twoLayerSnow);
        level.setBlockAndUpdate(blockedStove.east(), twoLayerSnow);
        level.setBlockAndUpdate(blockedStove.north(), bottomSlab);
        level.setBlockAndUpdate(blockedStove.south(), bottomSlab);

        helper.runAfterDelay(220, () -> {
            double openRiseSum = 0.0;
            double blockedRiseSum = 0.0;
            int samples = 0;
            for (int x = 1; x <= 3; x++) {
                for (int y = 2; y <= 3; y++) {
                    for (int z = 1; z <= 3; z++) {
                        if (x == 2 && y == 2 && z == 2) {
                            continue;
                        }
                        BlockPos openCell = openRoom.offset(x, y, z);
                        BlockPos blockedCell = blockedRoom.offset(x, y, z);
                        double openVal = ThermalBehaviorSupport.sampleAirC(level, openCell)
                                - WorldTemperature.naturalAir(level, openCell);
                        double blockedVal = ThermalBehaviorSupport.sampleAirC(level, blockedCell)
                                - WorldTemperature.naturalAir(level, blockedCell);
                        ThermalBehaviorSupport.assertFinite(helper, openVal, "open stove room cell");
                        ThermalBehaviorSupport.assertFinite(helper, blockedVal, "blocked stove room cell");
                        openRiseSum += openVal;
                        blockedRiseSum += blockedVal;
                        samples++;
                    }
                }
            }
            double openRise = openRiseSum / samples;
            double blockedRise = blockedRiseSum / samples;
            level.destroyBlock(openStove, false);
            level.destroyBlock(blockedStove, false);
            helper.assertTrue(openRise > 2.0,
                    "Open iron stove room must warm clearly: openRise=" + openRise);
            helper.assertTrue(blockedRise >= openRise * 0.80,
                    "Blocked stove over thin snow and bottom slabs must retain >= 80% rise via Tier-3 eave spill: openRise="
                            + openRise + ", blockedRise=" + blockedRise);
            helper.succeed();
        });
    }

    @AfterBatch(batch = "behavior_spill_tier4_cap")
    public static void releaseClimateAfterEntombedSource(ServerLevel level) {
        NaturalClimatePin.release(level);
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_spill_tier4_cap", timeoutTicks = 520)
    public static void entombedSourceTier4CappedAndHoldsResidual(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        NaturalClimatePin.pin(level, origin, -6.0F);
        ThermalBehaviorSupport.clearAir(level, origin, 14, 7, 7);

        // 1. Completely entombed radiator top block inside a 3x3x3 oak plank cube (Tier 4 only, no body port).
        BlockPos radSource = origin.offset(2, 1, 2);
        BlockPos radTop = radSource.above(2);
        ThermalBehaviorSupport.fill(level, radTop.offset(-1, -1, -1), 3, 3, 3, Blocks.OAK_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(radSource, Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(radSource.above(), Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(radTop, Blocks.STONE_BRICKS.defaultBlockState());
        MinecraftThermalInput.onRadiatorTick(level, radSource, radTop.above(), 1.0D, true);

        // 2. Completely entombed iron stove inside a 3x3x3 oak plank cube to check ceiling + residual after pause.
        BlockPos stovePos = origin.offset(9, 2, 2);
        ThermalBehaviorSupport.fill(level, stovePos.offset(-1, -1, -1), 3, 3, 3, Blocks.OAK_PLANKS.defaultBlockState());
        placeLitIronStove(level, stovePos);

        BlockPos radNeighbor = radTop.east();
        BlockPos stoveNeighbor = stovePos.east();

        helper.runAfterDelay(240, () -> {
            MaterialSample radSample = new MaterialSample();
            MaterialSample stoveBody = new MaterialSample();
            MaterialSample stoveWall = new MaterialSample();
            boolean hasRad = MinecraftThermalInput.sampleMaterialTemperature(level, radNeighbor, radSample);
            boolean hasBody = MinecraftThermalInput.sampleMaterialTemperature(level, stovePos, stoveBody);
            boolean hasWall = MinecraftThermalInput.sampleMaterialTemperature(level, stoveNeighbor, stoveWall);
            double radNatural = WorldTemperature.naturalAir(level, radNeighbor);
            double stoveNatural = WorldTemperature.naturalAir(level, stovePos);
            MinecraftThermalInput.onPhysicalSourceRemoved(level, radSource);
            BlockState stoveState = level.getBlockState(stovePos);
            if (stoveState.hasProperty(IronRoomStoveBlock.LIT)) {
                level.setBlockAndUpdate(stovePos, stoveState.setValue(IronRoomStoveBlock.LIT, false));
            }
            helper.assertTrue(hasRad && Double.isFinite(radSample.temperatureC()),
                    "Entombed radiator neighbor must have finite material sample");
            helper.assertTrue(radSample.temperatureC() > radNatural + 1.2,
                    "Entombed radiator must warm surrounding oak planks via Tier-4 spill: temp="
                            + radSample.temperatureC() + ", natural=" + radNatural);
            helper.assertTrue(radSample.temperatureC() <= 305.0,
                    "Entombed radiator Tier-4 neighbor must stay capped at <= 300 C ceiling: temp=" + radSample.temperatureC());
            helper.assertTrue(hasBody && hasWall
                            && Double.isFinite(stoveBody.temperatureC())
                            && Double.isFinite(stoveWall.temperatureC()),
                    "Entombed iron stove body and neighbor must be finite");
            helper.assertTrue(stoveBody.temperatureC() <= 380.0 && stoveWall.temperatureC() <= 350.0,
                    "Entombed stove must stay capped below runaway: body="
                            + stoveBody.temperatureC() + ", wall=" + stoveWall.temperatureC());

            // Wait one cut for any in-flight stove cut to settle before taking the post-pause baseline.
            helper.runAfterDelay(25, () -> {
                MaterialSample settledBody = new MaterialSample();
                boolean hasSettled = MinecraftThermalInput.sampleMaterialTemperature(level, stovePos, settledBody);
                helper.assertTrue(hasSettled && Double.isFinite(settledBody.temperatureC()),
                        "Settled paused iron stove must have finite temperature");
                double bodyBeforeCool = settledBody.temperatureC();
                helper.runAfterDelay(160, () -> {
                    MaterialSample pausedBody = new MaterialSample();
                    boolean hasPaused = MinecraftThermalInput.sampleMaterialTemperature(level, stovePos, pausedBody);
                    level.destroyBlock(stovePos, false);
                    helper.assertTrue(hasPaused && Double.isFinite(pausedBody.temperatureC()),
                            "Paused iron stove must keep finite residual body temperature");
                    helper.assertTrue(pausedBody.temperatureC() > stoveNatural + 1.0
                                    && pausedBody.temperatureC() < bodyBeforeCool,
                            "Iron stove body must retain residual warmth and cool smoothly after pause: before="
                                    + bodyBeforeCool + ", after=" + pausedBody.temperatureC() + ", natural=" + stoveNatural);
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_radiator_spill_hysteresis", timeoutTicks = 280)
    public static void radiatorSpillsHorizontallyUnderLowCeilingAndHandlesTransientBlock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 16, 7, 8);

        // Room 1: 3-block interior height (y=1..3), solid ceiling at y=4 blocks radiator above(3) -> Tier 2 at y=3.
        BlockPos lowRoom = origin.offset(0, 0, 0);
        ThermalBehaviorSupport.buildHollowBox(
                level, lowRoom, 7, 5, 7,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos lowSource = lowRoom.offset(3, 1, 3);
        level.setBlockAndUpdate(lowSource, Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(lowSource.above(), Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(lowSource.above(2), Blocks.STONE_BRICKS.defaultBlockState());
        MinecraftThermalInput.onRadiatorTick(level, lowSource, lowSource.above(3), 1.0D, true);

        // Room 2: 4-block interior height (y=1..4) where above(3) is open air, tested with a within-cut transient block.
        BlockPos tallRoom = origin.offset(8, 0, 0);
        ThermalBehaviorSupport.buildHollowBox(
                level, tallRoom, 7, 6, 7,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos tallSource = tallRoom.offset(3, 1, 3);
        level.setBlockAndUpdate(tallSource, Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(tallSource.above(), Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(tallSource.above(2), Blocks.STONE_BRICKS.defaultBlockState());
        MinecraftThermalInput.onRadiatorTick(level, tallSource, tallSource.above(3), 1.0D, true);

        BlockPos lowEast = lowRoom.offset(5, 3, 3);
        BlockPos lowWest = lowRoom.offset(1, 3, 3);
        BlockPos tallProbe = tallRoom.offset(3, 4, 2);

        helper.runAfterDelay(85, () -> {
            level.setBlockAndUpdate(tallSource.above(3), Blocks.STONE_BRICKS.defaultBlockState());
        });
        helper.runAfterDelay(93, () -> {
            level.setBlockAndUpdate(tallSource.above(3), Blocks.AIR.defaultBlockState());
        });

        helper.runAfterDelay(180, () -> {
            double lowNatural = WorldTemperature.naturalAir(level, lowEast);
            double eastRise = ThermalBehaviorSupport.sampleAirC(level, lowEast) - lowNatural;
            double westRise = ThermalBehaviorSupport.sampleAirC(level, lowWest) - lowNatural;
            double tallNatural = WorldTemperature.naturalAir(level, tallProbe);
            double tallRise = ThermalBehaviorSupport.sampleAirC(level, tallProbe) - tallNatural;
            MinecraftThermalInput.onPhysicalSourceRemoved(level, lowSource);
            MinecraftThermalInput.onPhysicalSourceRemoved(level, tallSource);
            ThermalBehaviorSupport.assertFinite(helper, eastRise, "low ceiling east rise");
            ThermalBehaviorSupport.assertFinite(helper, westRise, "low ceiling west rise");
            ThermalBehaviorSupport.assertFinite(helper, tallRise, "transient block tall room rise");
            helper.assertTrue(eastRise > 1.0 && westRise > 1.0,
                    "Radiator under 3-block ceiling must spill symmetrically to y+2 horizontal air: east="
                            + eastRise + ", west=" + westRise);
            helper.assertTrue(Math.abs(eastRise - westRise) < 0.5,
                    "Horizontal radiator spill must split symmetrically across open sides: east="
                            + eastRise + ", west=" + westRise);
            helper.assertTrue(tallRise > 1.0,
                    "Transient within-cut obstruction must not stall radiator heating: tallRise=" + tallRise);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_spill_melts_snow", timeoutTicks = 460)
    public static void entombedSourceMeltsSnowAndOpensAirSpill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int oldRandomTickSpeed = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 9, 7, 9);

        ThermalBehaviorSupport.buildHollowBox(
                level, origin, 7, 5, 7,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos radSource = origin.offset(3, 1, 3);
        BlockPos radTop = radSource.above(2);
        level.setBlockAndUpdate(radSource, Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(radSource.above(), Blocks.STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(radTop, Blocks.STONE_BRICKS.defaultBlockState());

        // Block Tier 1 (ceiling at y=4), Tier 2 (1-layer snow on 4 sides of radTop), and Tier 3 (ceiling above snow).
        BlockState oneLayerSnow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos side = radTop.relative(dir);
            level.setBlockAndUpdate(side.below(), Blocks.STONE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(side, oneLayerSnow);
        }
        MinecraftThermalInput.onRadiatorTick(level, radSource, radTop.above(), 1.0D, true);

        BlockPos roomProbe = origin.offset(1, 3, 3);
        helper.runAfterDelay(400, () -> {
            try {
                int meltedSides = 0;
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    if (level.getBlockState(radTop.relative(dir)).isAir()) {
                        meltedSides++;
                    }
                }
                double natural = WorldTemperature.naturalAir(level, roomProbe);
                double rise = ThermalBehaviorSupport.sampleAirC(level, roomProbe) - natural;
                MaterialSample westSample = new MaterialSample();
                MinecraftThermalInput.sampleMaterialTemperature(level, radTop.west(), westSample);
                ThermalBehaviorSupport.assertFinite(helper, rise, "room air rise after snow melt");
                helper.assertTrue(meltedSides >= 2,
                        "Entombed Tier-4 spill must melt surrounding snow without waiting-phase deadlock: meltedSides="
                                + meltedSides + ", westState=" + level.getBlockState(radTop.west())
                                + ", westTemp=" + westSample.temperatureC());
                helper.assertTrue(rise > 0.8,
                        "Once snow melts into air, spill must upgrade to Tier 2 and warm the room: rise=" + rise);
                helper.succeed();
            } finally {
                MinecraftThermalInput.onPhysicalSourceRemoved(level, radSource);
                level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(oldRandomTickSpeed, level.getServer());
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_spill_campfire_generator", timeoutTicks = 280)
    public static void blockedCampfireAndGeneratorHorizontalOutletsSpillCleanly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 18, 7, 10);

        // 1. Blocked campfire inside a 5x5x5 cabin with stone directly above -> Tier 2 cardinal side air spill.
        BlockPos campRoom = origin.offset(0, 0, 0);
        ThermalBehaviorSupport.buildHollowBox(
                level, campRoom, 5, 5, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos campPos = campRoom.offset(2, 1, 2);
        ThermalBehaviorSupport.placeLitCampfire(level, campPos);
        level.setBlockAndUpdate(campPos.above(), Blocks.STONE_BRICKS.defaultBlockState());

        // 2. Generator horizontal exhaust (+2, 2, 0) plugged with stone -> Tier 2 orthogonal air spill at (+2, 3, 0).
        BlockPos genRoom = origin.offset(8, 0, 0);
        ThermalBehaviorSupport.buildHollowBox(
                level, genRoom, 9, 6, 7,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos genSource = genRoom.offset(3, 1, 3);
        BlockPos eastExhaust = genSource.offset(2, 2, 0);
        level.setBlockAndUpdate(eastExhaust, Blocks.STONE_BRICKS.defaultBlockState());
        MinecraftThermalInput.onGeneratorTick(
                level, genSource, genSource, MinecraftPhysicalSourceProfile.GENERATOR, 1.0D, true);

        BlockPos campSideProbe = campPos.west();
        BlockPos genSpillProbe = eastExhaust.above();

        helper.runAfterDelay(180, () -> {
            try {
                double campRise = ThermalBehaviorSupport.sampleAirC(level, campSideProbe)
                        - WorldTemperature.naturalAir(level, campSideProbe);
                double genSpillRise = ThermalBehaviorSupport.sampleAirC(level, genSpillProbe)
                        - WorldTemperature.naturalAir(level, genSpillProbe);
                ThermalBehaviorSupport.assertFinite(helper, campRise, "blocked campfire side spill rise");
                ThermalBehaviorSupport.assertFinite(helper, genSpillRise, "blocked generator horizontal spill rise");
                helper.assertTrue(campRise > 1.0,
                        "Blocked campfire must spill cleanly to cardinal side air: rise=" + campRise);
                helper.assertTrue(genSpillRise > 1.0,
                        "Plugged generator horizontal exhaust must spill orthogonally into open air: rise="
                                + genSpillRise);
                helper.succeed();
            } finally {
                level.destroyBlock(campPos, false);
                MinecraftThermalInput.onPhysicalSourceRemoved(level, genSource);
            }
        });
    }

    private static void placeLitIronStove(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, FHBlocks.IRON_ROOM_STOVE.get().defaultBlockState());
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity != null) {
            entity.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(handler -> {
                handler.insertItem(0, new ItemStack(Items.COAL, 4), false);
            });
        }
    }
}
