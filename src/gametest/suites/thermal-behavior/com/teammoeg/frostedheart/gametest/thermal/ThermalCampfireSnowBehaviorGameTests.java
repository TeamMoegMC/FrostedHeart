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

import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import com.teammoeg.frostedheart.content.climate.ClimateBlockUpdates;
import com.teammoeg.frostedheart.content.climate.SnowAccumulationRules;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftThermalSectionAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.ThermalSectionTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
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

    /** Fire has no block entity or heat output, so its only warmth is the tag-driven static radiation. */
    @GameTest(template = "phase0a_empty", batch = "behavior_plain_fire_radiation", timeoutTicks = 120)
    public static void plainFireRadiatesFromItsTag(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 10, 6, 10);
        ThermalBehaviorSupport.fill(level, origin, 10, 1, 10, Blocks.STONE.defaultBlockState());
        for (var block : new net.minecraft.world.level.block.Block[]{Blocks.FIRE, Blocks.SOUL_FIRE})
            helper.assertTrue(block.defaultBlockState().is(FHTags.Blocks.STATIC_FIRE_RADIATORS.tag),
                    block + " is missing from thermal/static_fire_radiators");

        // A campfire elsewhere keeps the thermal runtime running; the probe is out of its range.
        ThermalBehaviorSupport.placeLitCampfire(level, origin.offset(1, 1, 1));
        level.setBlockAndUpdate(origin.offset(8, 0, 8), Blocks.NETHERRACK.defaultBlockState());
        BlockPos fire = origin.offset(8, 1, 8);
        level.setBlockAndUpdate(fire, Blocks.FIRE.defaultBlockState());
        BlockPos probe = fire.west(2);
        double[] before = new double[1];
        // The static index covers a Brick only after a receiver first asks for it.
        helper.runAfterDelay(20, () -> ThermalBehaviorSupport.sampleItemRadiationDelta(level, probe));
        helper.runAfterDelay(40, () -> {
            before[0] = ThermalBehaviorSupport.sampleItemRadiationDelta(level, probe);
            helper.assertTrue(level.getBlockState(fire).is(Blocks.FIRE), "Fire on netherrack went out");
            level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
        });
        helper.runAfterDelay(90, () -> {
            double after = ThermalBehaviorSupport.sampleItemRadiationDelta(level, probe);
            helper.assertTrue(before[0] > after + 2.0, "Fire should radiate: burning=" + before[0] + ", out=" + after);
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

    @AfterBatch(batch = "behavior_covered_vs_open_sky")
    public static void releaseClimateAfterCoveredRoom(ServerLevel level) {
        NaturalClimatePin.release(level);
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_covered_vs_open_sky", timeoutTicks = 560)
    public static void coveredBricksNeverLoseHeatToSky(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        NaturalClimatePin.pin(level, origin, -6.0F);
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

        helper.runAfterDelay(480, () -> {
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

    @GameTest(template = "phase0a_empty", batch = "behavior_campfire_brick_boundary_snow", timeoutTicks = 120)
    public static void campfireDoesNotBlockLightMeltSnowAcrossBrickBoundary(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = ThermalBehaviorSupport.alignedOrigin(helper);
        ThermalBehaviorSupport.clearAir(level, origin, 14, 6, 10);
        ThermalBehaviorSupport.fill(level, origin, 14, 1, 10, Blocks.STONE.defaultBlockState());

        BlockState fiveLayers = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 5);
        for (int dx = 0; dx <= 9; dx++) {
            for (int dz = 0; dz <= 9; dz++) {
                level.setBlockAndUpdate(origin.offset(dx, 1, dz), fiveLayers);
            }
        }

        BlockPos fire = origin.offset(5, 1, 5);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);

        BlockPos openAcrossBoundary = fire.east(3);
        BlockPos shelteredAcrossBoundary = fire.south(3);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlockAndUpdate(shelteredAcrossBoundary.offset(dx, 3, dz), Blocks.STONE.defaultBlockState());
            }
        }

        BlockPos glowstoneSnow = origin.offset(12, 1, 5);
        BlockPos glowstonePos = origin.offset(13, 1, 5);
        level.setBlockAndUpdate(glowstoneSnow, fiveLayers);
        level.setBlockAndUpdate(glowstonePos, Blocks.GLOWSTONE.defaultBlockState());

        ThermalFieldKey coldFieldKey = new ThermalFieldKey(
                new ResourceLocation("frostedheart", "campfire_brick_boundary_cold"), 0, origin.asLong(), 0);
        MinecraftGameplayFields.upsertSphere(
                level,
                coldFieldKey,
                10_000,
                ThermalAnalyticField.CombineMode.OVERRIDE,
                origin.getX() + 7.5D,
                origin.getY() + 1.5D,
                origin.getZ() + 5.5D,
                16.0D,
                -50.0D);

        helper.runAfterDelay(40, () -> {
            try {
                LevelChunk openChunk = level.getChunkAt(openAcrossBoundary);
                LevelChunk shelteredChunk = level.getChunkAt(shelteredAcrossBoundary);
                LevelChunk glowstoneChunk = level.getChunkAt(glowstoneSnow);

                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, openAcrossBoundary) > 11,
                        "Campfire at d=3 across brick boundary must light snow above 11");
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, shelteredAcrossBoundary) > 11,
                        "Campfire at d=3 must light sheltered snow above 11");
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, glowstoneSnow) > 11,
                        "Distant glowstone must light adjacent snow above 11");
                helper.assertTrue(!SnowAccumulationRules.isManagedSurfaceSnow(
                        level, shelteredChunk, shelteredAcrossBoundary, level.getBlockState(shelteredAcrossBoundary)),
                        "Roofed snow fixture must exercise sheltered snow path");

                helper.assertTrue(!isResidentInBrick(openChunk, openAcrossBoundary),
                        "Open d=3 snow across 4x4 brick boundary should be in an unadmitted brick at -50 C");
                helper.assertTrue(!isResidentInBrick(shelteredChunk, shelteredAcrossBoundary),
                        "Sheltered d=3 snow across 4x4 brick boundary should be in an unadmitted brick at -50 C");

                helper.assertTrue(MinecraftThermalInput.isThermallyManagedSnow(level, openChunk, openAcrossBoundary),
                        "Unadmitted brick within campfire range must still be thermally managed");
                helper.assertTrue(MinecraftThermalInput.isThermallyManagedSnow(level, shelteredChunk, shelteredAcrossBoundary),
                        "Sheltered snow in unadmitted brick within campfire range must still be thermally managed");
                helper.assertTrue(!MinecraftThermalInput.isThermallyManagedSnow(level, glowstoneChunk, glowstoneSnow),
                        "Snow beside distant non-physical glowstone must not be thermally managed");

                for (int step = 0; step < 20; step++) {
                    ClimateBlockUpdates.tickAfterThunder(level, openChunk, 64);
                    BlockState openState = level.getBlockState(openAcrossBoundary);
                    if (openState.is(Blocks.SNOW)) {
                        ClimateBlockUpdates.tickSnowLayer(openState, level, openAcrossBoundary);
                        SnowAccumulationRules.tryBlockLightThaw(level, openChunk, openAcrossBoundary, openState);
                    }
                    BlockState shelteredState = level.getBlockState(shelteredAcrossBoundary);
                    if (shelteredState.is(Blocks.SNOW)) {
                        ClimateBlockUpdates.tickSnowLayer(shelteredState, level, shelteredAcrossBoundary);
                        SnowAccumulationRules.tryBlockLightThaw(level, shelteredChunk, shelteredAcrossBoundary, shelteredState);
                    }
                }

                BlockState openAfter = level.getBlockState(openAcrossBoundary);
                int openLayers = openAfter.is(Blocks.SNOW) ? openAfter.getValue(SnowLayerBlock.LAYERS) : 0;
                BlockState shelteredAfter = level.getBlockState(shelteredAcrossBoundary);
                int shelteredLayers = shelteredAfter.is(Blocks.SNOW) ? shelteredAfter.getValue(SnowLayerBlock.LAYERS) : 0;
                helper.assertTrue(openLayers == 5,
                        "Open snow across 4x4 brick boundary must not block-light melt at -50 C: layers=" + openLayers);
                helper.assertTrue(shelteredLayers == 5,
                        "Sheltered snow across 4x4 brick boundary must not block-light melt at -50 C: layers=" + shelteredLayers);

                for (int step = 0; step < 5; step++) {
                    BlockState current = level.getBlockState(glowstoneSnow);
                    if (current.is(Blocks.SNOW)) {
                        ClimateBlockUpdates.tickSnowLayer(current, level, glowstoneSnow);
                    }
                }
                BlockState glowstoneAfter = level.getBlockState(glowstoneSnow);
                int glowstoneLayers = glowstoneAfter.is(Blocks.SNOW) ? glowstoneAfter.getValue(SnowLayerBlock.LAYERS) : 0;
                helper.assertTrue(glowstoneLayers < 5,
                        "Distant glowstone must keep block-light snow thaw: layers=" + glowstoneLayers);

                level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                helper.assertTrue(!MinecraftThermalInput.isThermallyManagedSnow(level, openChunk, openAcrossBoundary),
                        "Extinguished campfire must release unadmitted snow back to unmanaged state");
                helper.succeed();
            } finally {
                MinecraftGameplayFields.remove(level, coldFieldKey);
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "behavior_base_snow_radiant_and_substrate", timeoutTicks = 120)
    public static void baseSnowRespectsRadiantSkinWarmSubstrateAndGlowstone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos aligned = ThermalBehaviorSupport.alignedOrigin(helper);
        int maxSurfaceY = level.getMinBuildHeight();
        for (int dx = -8; dx <= 30; dx += 4) {
            for (int dz = -8; dz <= 26; dz += 4) {
                int wx = aligned.getX() + dx;
                int wz = aligned.getZ() + dz;
                LevelChunk scanChunk = level.getChunkSource().getChunkNow(wx >> 4, wz >> 4);
                if (scanChunk != null) {
                    int surfaceY = scanChunk.getHeight(Heightmap.Types.MOTION_BLOCKING, wx & 15, wz & 15);
                    if (surfaceY > maxSurfaceY) {
                        maxSurfaceY = surfaceY;
                    }
                }
            }
        }
        int openSkyY = ((Math.max(160, maxSurfaceY + 32)) >> 4) << 4;
        BlockPos origin = new BlockPos(aligned.getX(), openSkyY, aligned.getZ());
        ThermalBehaviorSupport.clearAir(level, origin, 24, 6, 20);
        ThermalBehaviorSupport.fill(level, origin, 24, 1, 20, Blocks.STONE.defaultBlockState());

        BlockState surroundSnow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3);
        for (int dx = 0; dx < 24; dx++) {
            for (int dz = 0; dz < 20; dz++) {
                level.setBlockAndUpdate(origin.offset(dx, 1, dz), surroundSnow);
            }
        }

        BlockPos fire = origin.offset(4, 1, 5);
        ThermalBehaviorSupport.placeLitCampfire(level, fire);
        BlockPos[] nearFire = new BlockPos[] {
                fire.east(), fire.west(), fire.north(), fire.south()
        };
        for (BlockPos pos : nearFire) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }

        BlockPos farFireBare = fire.east(4);
        level.setBlockAndUpdate(farFireBare, Blocks.AIR.defaultBlockState());

        BlockPos warmTile = origin.offset(20, 1, 17);
        level.setBlockAndUpdate(warmTile.below(), Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(warmTile, Blocks.AIR.defaultBlockState());

        BlockPos glowstonePos = origin.offset(20, 1, 1);
        BlockPos glowTile = glowstonePos.west();
        level.setBlockAndUpdate(glowstonePos, Blocks.GLOWSTONE.defaultBlockState());
        level.setBlockAndUpdate(glowTile, Blocks.AIR.defaultBlockState());

        ThermalFieldKey coldFieldKey = new ThermalFieldKey(
                new ResourceLocation("frostedheart", "base_snow_radiant_substrate_cold"), 0, origin.asLong(), 0);
        ThermalFieldKey warmSubstrateFieldKey = new ThermalFieldKey(
                new ResourceLocation("frostedheart", "base_snow_warm_substrate_only"), 0, warmTile.below().asLong(), 0);
        MinecraftGameplayFields.upsertSphere(
                level,
                coldFieldKey,
                10_000,
                ThermalAnalyticField.CombineMode.OVERRIDE,
                origin.getX() + 12.0D,
                origin.getY() + 1.5D,
                origin.getZ() + 10.0D,
                26.0D,
                -28.0D);
        MinecraftGameplayFields.upsertSphere(
                level,
                warmSubstrateFieldKey,
                20_000,
                ThermalAnalyticField.CombineMode.OVERRIDE,
                warmTile.getX() + 0.5D,
                warmTile.getY() - 0.5D,
                warmTile.getZ() + 0.5D,
                0.45D,
                15.0D);

        helper.runAfterDelay(30, () -> {
            try {
                LevelChunk warmChunk = level.getChunkAt(warmTile);
                MaterialThermalLaw dirtLaw = MinecraftThermalProfiles.materialLaw(Blocks.DIRT.defaultBlockState());
                helper.assertTrue(dirtLaw != null, "Dirt must have a compiled MaterialThermalLaw");
                MinecraftThermalInput.startDormantPhase(
                        warmChunk,
                        warmTile.below(),
                        Blocks.DIRT.defaultBlockState(),
                        dirtLaw,
                        dirtLaw.enthalpyAtTemperature(15.0D),
                        MaterialThermalLaw.SENSIBLE,
                        level.getGameTime());

                double nearRadiantW = MinecraftThermalInput.sampleSurfaceRadiantPowerW(
                        level, fire.getX() + 1, fire.getY() - 1, fire.getY(), fire.getZ());
                helper.assertTrue(nearRadiantW > 50.0D,
                        "Cleared d=1 substrate beside lit campfire must receive strong radiant power: " + nearRadiantW);

                for (BlockPos pos : nearFire) {
                    LevelChunk chunk = level.getChunkAt(pos);
                    for (int attempt = 0; attempt < 16; attempt++) {
                        SnowAccumulationRules.tryAccumulateBaseSnow(level, chunk, pos.getX(), pos.getZ(), 1);
                    }
                    helper.assertTrue(level.getBlockState(pos).isAir(),
                            "Base snowfall must not re-cover cleared d=1 tile beside lit campfire at -28 C: " + pos);
                }

                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, farFireBare) >= SnowAccumulationRules.EXTRA_SNOW_MAX_BLOCK_LIGHT,
                        "d=4 tile beside campfire must have blockLight >= 10 to prove thermal bypass of light cutoff");
                LevelChunk farChunk = level.getChunkAt(farFireBare);
                int farMotionTop = farChunk.getHeight(
                        Heightmap.Types.MOTION_BLOCKING, farFireBare.getX() & 15, farFireBare.getZ() & 15);
                helper.assertTrue(farMotionTop == farFireBare.getY() - 1,
                        "Fixture must sit under open sky: motionTop=" + farMotionTop + ", expected=" + (farFireBare.getY() - 1));
                double farAirTemp = WorldTemperature.getTempAtBlock(
                        level, farFireBare, WorldTemperature.BlockTemperatureUse.SURROUNDINGS);
                double farSubTemp = MinecraftThermalInput.materialTemperature(level, farChunk, farFireBare.below(), null);
                double farRadW = MinecraftThermalInput.sampleSurfaceRadiantPowerW(
                        level, farFireBare.getX(), farFireBare.getY() - 1, farFireBare.getY(), farFireBare.getZ());
                boolean farManaged = MinecraftThermalInput.isThermallyManagedSnow(level, farChunk, farFireBare);
                boolean placedAtFar = SnowAccumulationRules.tryAccumulateBaseSnow(
                        level, farChunk, farFireBare.getX(), farFireBare.getZ(), 1);
                helper.assertTrue(placedAtFar && level.getBlockState(farFireBare).is(Blocks.SNOW),
                        "Base snowfall must still deposit at d=4 beside campfire where radiant skin stays frozen: "
                                + "placed=" + placedAtFar
                                + ", state=" + level.getBlockState(farFireBare)
                                + ", air=" + farAirTemp
                                + ", sub=" + farSubTemp
                                + ", radW=" + farRadW
                                + ", managed=" + farManaged);

                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, warmTile) == 0,
                        "Warm dark substrate test tile must have zero block light");
                double warmAirTemp = WorldTemperature.getTempAtBlock(
                        level, warmTile, WorldTemperature.BlockTemperatureUse.SURROUNDINGS);
                double warmSubstrateTemp = MinecraftThermalInput.materialTemperature(level, warmTile.below());
                helper.assertTrue(warmAirTemp < WorldTemperature.SNOW_REACHES_GROUND,
                        "Air above warm substrate must remain below snow threshold: " + warmAirTemp);
                helper.assertTrue(warmSubstrateTemp >= 5.0D,
                        "Warm substrate must report temperature >= 5 C: " + warmSubstrateTemp);
                for (int attempt = 0; attempt < 16; attempt++) {
                    SnowAccumulationRules.tryAccumulateBaseSnow(level, warmChunk, warmTile.getX(), warmTile.getZ(), 1);
                }
                helper.assertTrue(level.getBlockState(warmTile).isAir(),
                        "Base snowfall must not deposit onto warm dark substrate (>= 0 C)");

                LevelChunk glowChunk = level.getChunkAt(glowTile);
                helper.assertTrue(!MinecraftThermalInput.isThermallyManagedSnow(level, glowChunk, glowTile),
                        "Tile beside distant glowstone must not be thermally managed");
                helper.assertTrue(level.getBrightness(LightLayer.BLOCK, glowTile) >= SnowAccumulationRules.EXTRA_SNOW_MAX_BLOCK_LIGHT,
                        "Tile beside glowstone must have blockLight >= 10");
                for (int attempt = 0; attempt < 16; attempt++) {
                    SnowAccumulationRules.tryAccumulateBaseSnow(level, glowChunk, glowTile.getX(), glowTile.getZ(), 1);
                }
                helper.assertTrue(level.getBlockState(glowTile).isAir(),
                        "Base snowfall must not deposit onto non-thermal blockLight >= 10 tile beside glowstone");

                helper.succeed();
            } finally {
                MinecraftGameplayFields.remove(level, coldFieldKey);
                MinecraftGameplayFields.remove(level, warmSubstrateFieldKey);
                ThermalBehaviorSupport.clearAir(level, origin, 24, 6, 20);
            }
        });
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
