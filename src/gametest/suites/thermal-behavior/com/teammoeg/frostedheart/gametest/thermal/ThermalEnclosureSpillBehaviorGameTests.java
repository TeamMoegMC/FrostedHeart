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
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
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
}
