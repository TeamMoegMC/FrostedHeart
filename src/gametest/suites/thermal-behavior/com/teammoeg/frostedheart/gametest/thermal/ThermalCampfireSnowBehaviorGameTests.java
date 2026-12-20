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
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_thermal_behavior")
@PrefixGameTestTemplate(false)
public final class ThermalCampfireSnowBehaviorGameTests {
    private ThermalCampfireSnowBehaviorGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_campfire_radiation", timeoutTicks = 120)
    public static void campfireRadiationWarmsOpenAndStopsAtWall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 10);
        ThermalBehaviorSupport.fill(level, origin, 10, 1, 10, Blocks.STONE.defaultBlockState());

        BlockPos fire = origin.offset(5, 1, 5);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);
        BlockPos openProbe = fire.east(2);
        BlockPos wallBase = fire.west(1);
        for (int dy = 0; dy < 3; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlockAndUpdate(wallBase.offset(0, dy, dz), Blocks.STONE_BRICKS.defaultBlockState());
            }
        }
        BlockPos behindWallProbe = fire.west(2);

        helper.runAfterDelay(40, () -> {
            double openRad = ThermalBehaviorSupport.sampleItemRadiationDelta(level, openProbe);
            double blockedRad = ThermalBehaviorSupport.sampleItemRadiationDelta(level, behindWallProbe);
            ThermalBehaviorSupport.assertFinite(helper, openRad, "open radiation delta");
            ThermalBehaviorSupport.assertFinite(helper, blockedRad, "blocked radiation delta");
            helper.assertTrue(openRad > 2.0, "Open campfire radiation at d=2 should be positive: " + openRad);
            helper.assertTrue(blockedRad < openRad * 0.25, "Wall should block campfire radiation: open=" + openRad + ", blocked=" + blockedRad);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_campfire_slab_radiation", timeoutTicks = 120)
    public static void slabsCarpetsAndThinSnowDoNotBlindRadiation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 10);
        ThermalBehaviorSupport.fill(level, origin, 10, 1, 10, Blocks.STONE.defaultBlockState());

        BlockPos fire = origin.offset(5, 1, 5);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);

        BlockPos bareProbe = fire.east(2);
        BlockPos slabProbe = fire.west(2);
        BlockPos carpetProbe = fire.south(2);
        BlockPos snowProbe = fire.north(2);

        level.setBlockAndUpdate(slabProbe, Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
        level.setBlockAndUpdate(carpetProbe, Blocks.WHITE_CARPET.defaultBlockState());
        level.setBlockAndUpdate(snowProbe, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2));

        helper.runAfterDelay(40, () -> {
            double bare = ThermalBehaviorSupport.sampleItemRadiationDelta(level, bareProbe);
            double slab = ThermalBehaviorSupport.sampleItemRadiationDelta(level, slabProbe.above());
            double carpet = ThermalBehaviorSupport.sampleItemRadiationDelta(level, carpetProbe);
            double snow = ThermalBehaviorSupport.sampleItemRadiationDelta(level, snowProbe);
            helper.assertTrue(bare > 2.0, "Bare ground radiation must be positive: " + bare);
            helper.assertTrue(slab >= bare * 0.5, "Bottom slab should not blind radiation: slab=" + slab + ", bare=" + bare);
            helper.assertTrue(carpet >= bare * 0.7, "Carpet should not blind radiation: carpet=" + carpet + ", bare=" + bare);
            helper.assertTrue(snow >= bare * 0.7, "2-layer snow should not blind radiation: snow=" + snow + ", bare=" + bare);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_campfire_leanto", timeoutTicks = 220)
    public static void leanToWindbreakRetainsCampfireAirPocket(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 14, 6, 8);
        ThermalBehaviorSupport.fill(level, origin, 14, 1, 8, Blocks.STONE.defaultBlockState());

        BlockPos openFire = origin.offset(2, 1, 3);
        ThermalBehaviorSupport.placeLitCampfire(level, openFire);

        BlockPos shelterOrigin = origin.offset(8, 0, 1);
        ThermalBehaviorSupport.buildHollowBox(
                level, shelterOrigin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.STONE.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        for (int y = 1; y <= 2; y++) {
            for (int z = 1; z <= 3; z++) {
                level.setBlockAndUpdate(shelterOrigin.offset(0, y, z), Blocks.AIR.defaultBlockState());
            }
        }
        BlockPos shelterFire = shelterOrigin.offset(2, 1, 2);
        ThermalBehaviorSupport.placeLitCampfire(level, shelterFire);

        helper.runAfterDelay(160, () -> {
            double openTemp = ThermalBehaviorSupport.sampleAirC(level, openFire.offset(1, 1, 0));
            double shelterTemp = ThermalBehaviorSupport.sampleAirC(level, shelterFire.offset(1, 1, 0));
            double natural = WorldTemperature.naturalAir(level, shelterFire.above());
            ThermalBehaviorSupport.assertFinite(helper, openTemp, "open campfire air");
            ThermalBehaviorSupport.assertFinite(helper, shelterTemp, "shelter campfire air");
            helper.assertTrue(shelterTemp > natural + 0.5,
                    "Lean-to shelter should warm above natural: shelter=" + shelterTemp + ", natural=" + natural);
            helper.assertTrue(shelterTemp >= openTemp,
                    "Lean-to shelter should retain at least as much heat as open field: shelter=" + shelterTemp + ", open=" + openTemp);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_campfire_snow_layers", timeoutTicks = 900)
    public static void campfireMeltsSnowLayerByLayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 10);
        ThermalBehaviorSupport.fill(level, origin, 10, 1, 10, Blocks.STONE.defaultBlockState());

        BlockPos fire = origin.offset(5, 1, 5);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);
        BlockPos nearSnow = fire.east(1);
        BlockState fourLayers = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4);
        level.setBlockAndUpdate(nearSnow, fourLayers);

        helper.runAfterDelay(700, () -> {
            BlockState after = level.getBlockState(nearSnow);
            int layers = after.is(Blocks.SNOW) ? after.getValue(SnowLayerBlock.LAYERS) : 0;
            MaterialSample sample = new MaterialSample();
            boolean hasMat = MinecraftThermalInput.sampleMaterialTemperature(level, nearSnow, sample);
            double natural = WorldTemperature.naturalAir(level, nearSnow);
            helper.assertTrue(layers < 4, "Campfire at d=1 should melt 4-layer snow: remaining layers=" + layers
                    + ", natural=" + natural + ", hasMat=" + hasMat + ", src=" + sample.source()
                    + ", temp=" + sample.temperatureC() + ", branch=" + sample.branch()
                    + ", h=" + sample.enthalpyJ());
            helper.assertTrue(layers >= 1, "Campfire should melt 4-layer snow gradually rather than vanishing instantly: layers=" + layers);
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_campfire_flush_and_raised_snow", timeoutTicks = 2800)
    public static void flushAndRaisedCampfiresBothMeltSnow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 14, 6, 10);
        ThermalBehaviorSupport.fill(level, origin, 14, 1, 10, Blocks.STONE.defaultBlockState());

        BlockState threeLayers = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3);
        BlockState twoLayers = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2);
        BlockPos flushFire = origin.offset(3, 1, 5);
        ThermalBehaviorSupport.placeLitCampfire(level, flushFire);
        BlockPos flushNearSnow = flushFire.east(1);
        level.setBlockAndUpdate(flushNearSnow, threeLayers);

        BlockPos raisedFire = origin.offset(10, 2, 5);
        level.setBlockAndUpdate(raisedFire.below(), Blocks.STONE.defaultBlockState());
        ThermalBehaviorSupport.placeLitCampfire(level, raisedFire);
        BlockPos raisedRimSnow = raisedFire.offset(1, -1, 0);
        level.setBlockAndUpdate(raisedRimSnow, twoLayers);

        helper.runAfterDelay(2600, () -> {
            BlockState flushAfter = level.getBlockState(flushNearSnow);
            int flushLayers = flushAfter.is(Blocks.SNOW) ? flushAfter.getValue(SnowLayerBlock.LAYERS) : 0;
            BlockState raisedAfter = level.getBlockState(raisedRimSnow);
            int raisedLayers = raisedAfter.is(Blocks.SNOW) ? raisedAfter.getValue(SnowLayerBlock.LAYERS) : 0;
            MaterialSample flushSample = new MaterialSample();
            MinecraftThermalInput.sampleMaterialTemperature(level, flushNearSnow, flushSample);
            MaterialSample raisedSample = new MaterialSample();
            MinecraftThermalInput.sampleMaterialTemperature(level, raisedRimSnow, raisedSample);
            helper.assertTrue(flushLayers < 3,
                    "Flush campfire must melt adjacent snow: remaining layers=" + flushLayers
                            + ", src=" + flushSample.source() + ", temp=" + flushSample.temperatureC()
                            + ", h=" + flushSample.enthalpyJ());
            helper.assertTrue(raisedLayers < 2,
                    "Raised campfire must melt lower-rim snow: remaining layers=" + raisedLayers
                            + ", src=" + raisedSample.source() + ", temp=" + raisedSample.temperatureC()
                            + ", h=" + raisedSample.enthalpyJ());
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_campfire_grass_vs_wall_snow", timeoutTicks = 1600)
    public static void replaceableGrassDoesNotBlockSnowMelt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 10);
        ThermalBehaviorSupport.fill(level, origin, 10, 1, 10, Blocks.STONE.defaultBlockState());
        ThermalBehaviorSupport.fill(level, origin, 10, 1, 10, Blocks.GRASS_BLOCK.defaultBlockState());

        BlockPos fire = origin.offset(5, 1, 5);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);
        BlockPos grassPos = fire.east(1);
        level.setBlockAndUpdate(grassPos, Blocks.GRASS.defaultBlockState());
        BlockPos snowBehindGrass = fire.east(2);
        BlockState twoLayers = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2);
        level.setBlockAndUpdate(snowBehindGrass, twoLayers);

        BlockPos wallBase = fire.west(1);
        for (int dy = 0; dy < 3; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlockAndUpdate(wallBase.offset(0, dy, dz), Blocks.STONE_BRICKS.defaultBlockState());
            }
        }
        BlockPos snowBehindWall = fire.west(2);
        level.setBlockAndUpdate(snowBehindWall, twoLayers);

        helper.runAfterDelay(1400, () -> {
            BlockState grassSide = level.getBlockState(snowBehindGrass);
            int grassLayers = grassSide.is(Blocks.SNOW) ? grassSide.getValue(SnowLayerBlock.LAYERS) : 0;
            BlockState wallSide = level.getBlockState(snowBehindWall);
            int wallLayers = wallSide.is(Blocks.SNOW) ? wallSide.getValue(SnowLayerBlock.LAYERS) : 0;
            MaterialSample grassSample = new MaterialSample();
            MinecraftThermalInput.sampleMaterialTemperature(level, snowBehindGrass, grassSample);
            MaterialSample wallSample = new MaterialSample();
            MinecraftThermalInput.sampleMaterialTemperature(level, snowBehindWall, wallSample);
            boolean grassMelting = grassLayers < 2
                    || (grassSample.temperatureC() >= -0.05D && grassSample.enthalpyJ() > 27_100.0D);
            boolean grassBeatsWall = grassLayers < wallLayers
                    || wallSample.source() == MaterialSample.Source.UNAVAILABLE
                    || wallSample.source() == MaterialSample.Source.ESTIMATED
                    || (Double.isFinite(wallSample.enthalpyJ())
                            && grassSample.enthalpyJ() > wallSample.enthalpyJ() + 400.0D);
            helper.assertTrue(grassMelting,
                    "Replaceable grass must not block radiant snow melt: remaining layers=" + grassLayers
                            + ", grassSrc=" + grassSample.source() + ", grassTemp=" + grassSample.temperatureC()
                            + ", grassH=" + grassSample.enthalpyJ()
                            + ", wallTemp=" + wallSample.temperatureC() + ", wallH=" + wallSample.enthalpyJ());
            helper.assertTrue(wallLayers == 2 && grassBeatsWall,
                    "Solid wall must block radiant snow melt behind it: grassLayers=" + grassLayers
                            + ", wallLayers=" + wallLayers
                            + ", grassH=" + grassSample.enthalpyJ() + ", wallH=" + wallSample.enthalpyJ());
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_covered_vs_open_sky", timeoutTicks = 320)
    public static void coveredBricksNeverLoseHeatToSky(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 14, 7, 8);
        ThermalBehaviorSupport.fill(level, origin, 14, 1, 8, Blocks.STONE.defaultBlockState());

        BlockPos roofedOrigin = origin.offset(1, 0, 1);
        ThermalBehaviorSupport.buildHollowBox(
                level, roofedOrigin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.STONE.defaultBlockState(),
                Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos roofedFire = roofedOrigin.offset(2, 1, 2);
        ThermalBehaviorSupport.placeLitCampfire(level, roofedFire);

        BlockPos openOrigin = origin.offset(8, 0, 1);
        ThermalBehaviorSupport.buildHollowBox(
                level, openOrigin, 5, 4, 5,
                Blocks.OAK_PLANKS.defaultBlockState(),
                Blocks.STONE.defaultBlockState(),
                Blocks.AIR.defaultBlockState());
        BlockPos openFire = openOrigin.offset(2, 1, 2);
        ThermalBehaviorSupport.placeLitCampfire(level, openFire);

        helper.runAfterDelay(240, () -> {
            double roofedTemp = ThermalBehaviorSupport.sampleAirC(level, roofedFire.offset(1, 1, 0));
            double openTemp = ThermalBehaviorSupport.sampleAirC(level, openFire.offset(1, 1, 0));
            double natural = WorldTemperature.naturalAir(level, roofedFire.above());
            ThermalBehaviorSupport.assertFinite(helper, roofedTemp, "roofed room air");
            ThermalBehaviorSupport.assertFinite(helper, openTemp, "open-top room air");
            helper.assertTrue(roofedTemp > natural + 2.0D,
                    "Roofed box must retain warmth above natural: roofed=" + roofedTemp + ", natural=" + natural);
            helper.assertTrue(roofedTemp > openTemp + 1.0D,
                    "Covered room must stay warmer than open-sky twin: roofed=" + roofedTemp + ", open=" + openTemp);
            helper.succeed();
        });
    }
}
