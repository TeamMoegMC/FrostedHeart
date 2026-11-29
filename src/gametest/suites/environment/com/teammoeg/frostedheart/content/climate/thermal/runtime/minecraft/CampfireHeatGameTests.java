/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_campfire_heat")
@PrefixGameTestTemplate(false)
public final class CampfireHeatGameTests {
    /** Existing saved campfire bodies retain their temperature when the effective heat capacity is recalibrated. */
    @GameTest(template = "phase0a_empty", batch = "campfire_calibrated_restore", timeoutTicks = 100)
    public static void previousCampfireCapacityRestoresWithoutATemperatureJump(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        for (double previousDryCapacity : new double[]{900, 240})
            for (boolean waterlogged : new boolean[]{false, true}) for (double temperature : new double[]{-20, 100, 500}) {
            var state = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false)
                    .setValue(CampfireBlock.WATERLOGGED, waterlogged);
            int stateId = Block.getId(state);
            var oldLaw = MaterialThermalLaw.sensible(previousDryCapacity + (waterlogged ? 1650 : 0));
            int signature = profiles.states().signatureId(state);
            var current = profiles.materials().profileOrNull(profiles.signatures().materialProfileId(signature)).thermalLaw();
            var saved = MaterialSectionState.startPhase(null, 0, stateId, oldLaw, oldLaw.enthalpyAtTemperature(temperature), MaterialThermalLaw.SENSIBLE, 0);
            var sample = new MaterialSample();
            helper.assertTrue(saved.readMatchingState(0, stateId, current, 0, -20, 0, sample), "The stored campfire identity remains readable");
            helper.assertTrue(Math.abs(sample.temperatureC() - temperature) < 1e-9,
                    "Recalibration preserves saved temperature, including waterlogging");
            helper.assertTrue(Math.abs(sample.enthalpyJ() - current.enthalpyAtTemperature(temperature)) < 1e-6,
                    "The existing restore contract maps temperature into the new law");
        }
        helper.succeed();
    }

    /** Quantified gameplay targets supplement the original contact-connectivity check. */
    @GameTest(template = "phase0a_empty", batch = "campfire_calibrated_curve", timeoutTicks = 600)
    public static void calibratedBodyAndStoneWarmAtTheDeclaredRates(GameTestHelper helper) throws Exception {
        var result = CampfireCalibrationGameTests.run(helper, -20, false, 180);
        helper.assertTrue(result.body60() >= 170 && result.body60() <= 300, "The mean body approaches its operating range within 60 simulated seconds");
        helper.assertTrue(result.body180() >= 200 && result.body180() <= 300, "The burning mean body reaches the requested 200-300C range");
        helper.assertTrue(result.ground180() >= 8 && result.ground180() <= 15, "The supporting stone warms by 8-15K in three minutes");
        helper.assertTrue(result.body300() < result.body180() && result.body300() > -15,
                "After two minutes without fuel power, the body is cooling and remains warmer than the -20C background");
        helper.assertTrue(result.ground300() >= 5, "The ground retains stored heat after extinction");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "campfire_six_face_heat", timeoutTicks = 850)
    public static void blockedCampfireHeatsItsBodyAndAllSixSolidNeighbors(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // The west and upper neighbors cross Chunk and Section boundaries respectively.
        BlockPos fire = new BlockPos(20736, 95, 20744);
        int chunkX = fire.getX() >> 4;
        int chunkZ = fire.getZ() >> 4;
        level.setChunkForced(chunkX, chunkZ, true);
        level.setChunkForced(chunkX - 1, chunkZ, true);
        for (BlockPos position : BlockPos.betweenClosed(fire.offset(-1, -1, -1), fire.offset(1, 1, 1))) {
            level.setBlockAndUpdate(position, Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        ((ICampfireExtra) level.getBlockEntity(fire)).setLifeTime(2_000);
        ContinuousAirProductionGameTests.useItem(helper, fire, Items.FLINT_AND_STEEL);

        MaterialSample sample = new MaterialSample();
        double[] before = new double[1];
        long[] extinguishedAt = new long[1];
        helper.startSequence().thenIdle(320).thenWaitUntil(() -> {
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = fire.relative(direction);
                helper.assertTrue(MinecraftThermalInput.sampleMaterialTemperature(level, neighbor, sample)
                                && sample.source() == MaterialSample.Source.LIVE
                                && sample.temperatureC() > WorldTemperature.naturalAir(level, neighbor) + 0.05,
                        "The campfire must warm the solid neighbor to the " + direction + ": " + sample.temperatureC());
            }
            helper.assertTrue(MinecraftThermalInput.sampleMaterialTemperature(level, fire, sample)
                            && sample.source() == MaterialSample.Source.LIVE
                            && sample.temperatureC() > WorldTemperature.naturalAir(level, fire) + 10,
                    "An enclosed campfire must have a hot material body with the upper Air outlet blocked");
            before[0] = sample.temperatureC();
            helper.assertTrue(Math.abs(WorldTemperature.getTempAtBlock(level, fire) - before[0]) < 1e-4,
                    "The block temperature probe must read the heated body");
        }).thenExecute(() -> {
            ContinuousAirProductionGameTests.useItem(helper, fire, Items.IRON_SHOVEL);
            extinguishedAt[0] = level.getGameTime();
        }).thenIdle(100).thenWaitUntil(() -> {
            helper.assertTrue(MinecraftThermalInput.sampleMaterialTemperature(level, fire, sample)
                            && sample.source() == MaterialSample.Source.LIVE
                            && sample.sampleTick() >= extinguishedAt[0] + 80
                            && sample.temperatureC() < before[0] - 0.5
                            && sample.temperatureC() > WorldTemperature.naturalAir(level, fire) + 5,
                    "The extinguished body must retain heat and cool: " + sample.temperatureC() + " vs " + before[0]);
        }).thenExecute(() -> {
            level.setChunkForced(chunkX, chunkZ, false);
            level.setChunkForced(chunkX - 1, chunkZ, false);
        }).thenSucceed();
    }
}
