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

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.ThermalHeatStep;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_campfire_heat")
@PrefixGameTestTemplate(false)
public final class CampfireHeatGameTests {
    @GameTest(template = "phase0a_empty", batch = "campfire_calibrated_restore", timeoutTicks = 100)
    public static void previousCampfireCapacityRestoresWithoutATemperatureJump(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        for (double previousDryCapacity : new double[]{900, 240}) {
            for (boolean waterlogged : new boolean[]{false, true}) {
                for (double temperature : new double[]{-20, 100, 500}) {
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
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "campfire_calibrated_curve", timeoutTicks = 600)
    public static void calibratedBodyAndStoneWarmAtTheDeclaredRates(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var tuning = profiles.tuning();
        var source = tuning.campfire();
        double naturalC = -20.0D;
        int stoneSig = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
        int airSig = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
        int fireSig = profiles.states().signatureId(Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        int[] captured = new int[4096];
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    captured[x | (z << 4) | (y << 8)] = y < 4 ? stoneSig : airSig;
                }
            }
        }
        BlockPos firePos = new BlockPos(5, 4, 5);
        captured[5 | (5 << 4) | (4 << 8)] = fireSig;
        long sec = SectionPos.asLong(0, 0, 0);
        byte[] sky = new byte[256];
        Arrays.fill(sky, (byte) 4);
        double skyG = tuning.farFieldConductanceWPerK() / 32.0D;
        var budget = new ThermalMemoryBudget(32L << 20);
        double body60 = Double.NaN;
        double body180 = Double.NaN;
        double ground180 = Double.NaN;
        double body300 = Double.NaN;
        double ground300 = Double.NaN;
        try (var field = new TiledThermalField(budget, profiles.signatures(), profiles.materials(),
                tuning.airHeatCapacityJPerBlockK(), tuning.airMixingWPerBlockK(), 0.0D, skyG, 8, 0L, null)) {
            helper.assertTrue(field.admit(sec, captured, -1L, naturalC, 0L, null), "admit calibration tile");
            field.setSky(sec, sky);
            int fireGen = field.currentMaterialGeneration(firePos.asLong());
            double bodyW = source.ratedPowerW() * source.port(2).powerShare();
            double plumeW = source.ratedPowerW() * source.port(0).powerShare();
            int plumeFace = source.port(0).targetFace().ordinal();
            long plumePos = firePos.above().asLong();
            var sample = new TiledThermalField.Sample();
            for (int second = 1; second <= 300; second++) {
                long from = (second - 1L) * 20L;
                long to = second * 20L;
                boolean lit = second <= 180;
                double bJ = lit ? bodyW : 0.0D;
                double pJ = lit ? plumeW : 0.0D;
                long seq = second;
                ThermalHeatStep step = new ThermalHeatStep() {
                    @Override public long sequence() { return seq; }
                    @Override public long fromTick() { return from; }
                    @Override public long toTick() { return to; }
                    @Override public int size() { return lit ? 2 : 0; }
                    @Override public long position(int slot) { return slot == 0 ? plumePos : firePos.asLong(); }
                    @Override public int materialGeneration(int slot) { return slot == 0 ? -1 : fireGen; }
                    @Override public int face(int slot) { return slot == 0 ? plumeFace : -1; }
                    @Override public double joules(int slot) { return slot == 0 ? pJ : bJ; }
                    @Override public double pendingJoules(int slot) { return 0.0D; }
                    @Override public void defer(int slot, double joules) { }
                    @Override public void commit() { }
                    @Override public void cancel() { }
                };
                helper.assertTrue(field.begin(step), "begin calibration step " + second);
                while (!field.advance(Long.MAX_VALUE)) {
                }
                helper.assertTrue(field.commit(), "commit calibration step " + second);
                if (second == 60) {
                    field.read(firePos.asLong(), true, sample);
                    body60 = sample.temperatureC();
                } else if (second == 180) {
                    field.read(firePos.asLong(), true, sample);
                    body180 = sample.temperatureC();
                    field.read(firePos.below().asLong(), true, sample);
                    ground180 = sample.temperatureC() - naturalC;
                } else if (second == 300) {
                    field.read(firePos.asLong(), true, sample);
                    body300 = sample.temperatureC();
                    field.read(firePos.below().asLong(), true, sample);
                    ground300 = sample.temperatureC() - naturalC;
                }
            }
        }
        helper.assertTrue(body60 >= 170 && body60 <= 300,
                "The mean body approaches its operating range within 60 simulated seconds: " + body60);
        helper.assertTrue(body180 >= 200 && body180 <= 300,
                "The burning mean body reaches the requested 200-300C range: " + body180);
        helper.assertTrue(ground180 >= 8 && ground180 <= 15,
                "The supporting stone warms by 8-15K in three minutes: " + ground180);
        helper.assertTrue(body300 < body180 && body300 > -15,
                "After two minutes without fuel power, the body is cooling and remains warmer than -20C: " + body300);
        helper.assertTrue(ground300 >= 5, "The ground retains stored heat after extinction: " + ground300);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "campfire_six_face_heat", timeoutTicks = 850)
    public static void blockedCampfireHeatsItsBodyAndAllSixSolidNeighbors(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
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
        ThermalLoadedWorldGameTests.useItem(helper, fire, Items.FLINT_AND_STEEL);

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
            ThermalLoadedWorldGameTests.useItem(helper, fire, Items.IRON_SHOVEL);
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
