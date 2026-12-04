/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ResolvedGeometryBatch;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ThermalCompletion;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ThermalInputBatch;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ThermalInputEnvelope;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.SpatialSourceTimeline;
import com.teammoeg.frostedheart.content.climate.thermal.source.ThermalSourceMode;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.WorkerPhysicalSourceBindings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Same-build, fixed-geometry curves using the production producer, coordinator and numerical field. */
@GameTestHolder("frostedheart_campfire_calibration")
@PrefixGameTestTemplate(false)
public final class CampfireCalibrationGameTests {
    record Result(double body60, double body180, double ground180, double body300, double ground300,
            double groundJ180, double airJ180, double bodyJ180, double externalJ180,
            double bodyAtExtinction, double maximumBurningBody, double finalBody, double finalGround) { }
    private static final Path OUTPUT = Path.of("campfire-calibration");

    @GameTest(template = "phase0a_empty", batch = "campfire_calibration", timeoutTicks = 6000)
    public static void coldEnclosedAndContinuedBurnsUseProductionParameters(GameTestHelper helper) throws Exception {
        run(helper, -40, false, 180);
        run(helper, -20, true, 180);
        for (double natural : new double[]{-20, 0}) {
            var continued = run(helper, natural, false, 900);
            helper.assertTrue(continued.bodyAtExtinction() >= 200 && continued.maximumBurningBody() <= 300,
                    "The mean body remains within the target after fifteen minutes in the declared open scene");
        }
        helper.succeed();
    }

    /** Samples a fueled and then cooling campfire using the solver's actual production profile. */
    static Result run(GameTestHelper helper, double naturalC, boolean enclosed, int burnSeconds) throws Exception {
        var origin = new BlockPos(446464, 192, 446464);
        var fire = origin.offset(5, 4, 5);
        var level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        for (int x = 0; x < 12; x++) for (int y = 0; y < 12; y++) for (int z = 0; z < 12; z++)
            level.setBlockAndUpdate(origin.offset(x, y, z), (y < 4 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        if (enclosed) for (Direction face : Direction.values()) level.setBlockAndUpdate(fire.relative(face), Blocks.STONE.defaultBlockState());
        MinecraftThermalInput.closeActiveLevel(level);
        String scene = "production_" + (enclosed ? "enclosed" : "open") + "_" + (int) naturalC
                + (burnSeconds == 180 ? "" : "_burn" + burnSeconds);
        var csv = new StringBuilder("second,lit,body_c,below_c,deep_c,near_air_c,body_input_j,air_input_j,radiation_j,body_delta_j,ground_delta_j,air_delta_j,external_delta_j,balance_error_j,downward_instantaneous_w,sample_tick\n");
        double body60 = Double.NaN, body180 = Double.NaN, ground180 = Double.NaN;
        double groundJ180 = 0, airJ180 = 0, bodyJ180 = 0, externalJ180 = 0;
        double body300 = Double.NaN, ground300 = Double.NaN, bodyAtExtinction = Double.NaN;
        double maximumBurningBody = Double.NEGATIVE_INFINITY;
        Result result;
        try (var sim = new ThermalMaterialBehaviorGameTests.Simulation(helper, origin, 12, 12, 12, naturalC, true);
                var producer = new SpatialSourceTimeline(sim.budget.createCategory(), 16)) {
            var profiles = sim.profiles;
            var source = profiles.tuning().campfire();
            var materials = profiles.materials();
            int fireSignature = profiles.states().signatureId(level.getBlockState(fire));
            var fireMaterial = materials.profileOrNull(profiles.signatures().materialProfileId(fireSignature));
            double fireG = fireMaterial.solidFaceConductanceWPerK();
            int stone = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
            double stoneG = materials.profileOrNull(profiles.signatures().materialProfileId(stone)).solidFaceConductanceWPerK();
            double contactG = 2 * fireG * stoneG / (fireG + stoneG);
            helper.assertTrue(producer.register(new SpatialSourceTimeline.Descriptor(fire.asLong(), 1, ThermalSourceMode.POWER_SOURCE,
                    fire.getX(), fire.getY(), fire.getZ(), source.profileId(), WorkerPhysicalSourceBindings.initialPorts(fire.asLong(), source)),
                    source.ratedPowerW(), true, 0), "Register the real source producer");
            submit(helper, sim, producer, 0);
            double initialExternal = sim.fixed.externalEnergyJ();
            double initialBody = enthalpy(helper, sim, fire, true);
            var snapshot = new TiledThermalField.SectionSnapshot();
            var sample = new TiledThermalField.Sample();
            double bodyW = source.ratedPowerW() * source.port(2).powerShare();
            double plumeW = source.ratedPowerW() * source.port(0).powerShare();
            double radiationW = source.ratedPowerW() * source.port(1).powerShare();
            double initialTotal = sim.fixed.totalEnthalpyJ();
            for (int second = 1; second <= burnSeconds + 120; second++) {
                if (second == burnSeconds + 1) producer.enabled(fire.asLong(), false, burnSeconds * 20L);
                submit(helper, sim, producer, second * 20L);
                helper.assertTrue(sim.fixed.read(fire.asLong(), true, sample) && sample.sampleTick() == second * 20L,
                        "Use current Accepted samples, never worker lag as a calibration factor");
                double bodyC = sample.temperatureC(), bodyDelta = sample.enthalpyJ() - initialBody;
                double belowC = temperature(helper, sim, fire.below(), true);
                double deepC = temperature(helper, sim, fire.below(3), true);
                double nearC = temperature(helper, sim, fire.east(2).above(), false);
                double groundJ = 0, airJ = 0;
                for (long section : sim.pages.keySet()) {
                    helper.assertTrue(sim.fixed.snapshotAccepted(section, snapshot), "Capture one complete Accepted energy ledger");
                    for (int cell = 0; cell < 4096; cell++) {
                        int signature = snapshot.signatures[cell];
                        if (!profiles.signatures().valid(signature)) continue;
                        long position = BlockPos.asLong((SectionPos.x(section) << 4) + (cell & 15),
                                (SectionPos.y(section) << 4) + (cell >>> 8), (SectionPos.z(section) << 4) + (cell >>> 4 & 15));
                        if (position == fire.asLong()) continue;
                        if (profiles.signatures().isAir(signature)) airJ += snapshot.enthalpyJ[cell] - naturalC * sim.fixed.airCapacityJPerK();
                        else {
                            var law = profiles.materials().profileOrNull(profiles.signatures().materialProfileId(signature)).thermalLaw();
                            groundJ += snapshot.enthalpyJ[cell] - law.enthalpyAtTemperature(naturalC);
                        }
                    }
                }
                double secondsLit = Math.min(second, burnSeconds);
                double received = secondsLit * (bodyW + (enclosed ? 0 : plumeW));
                double external = sim.fixed.externalEnergyJ() - initialExternal;
                double error = bodyDelta + groundJ + airJ + external - received;
                helper.assertTrue(Math.abs(error) < 1e-6 * Math.max(1, received), "Source heat balances storage and environment: " + error);
                helper.assertTrue(Math.abs(sim.fixed.totalEnthalpyJ() - initialTotal - bodyDelta - groundJ - airJ) < 1e-5,
                        "The component ledger covers every captured thermal cell exactly once");
                double downW = contactG * (bodyC - belowC);
                csv.append(String.format(Locale.ROOT, "%d,%s,%.8f,%.8f,%.8f,%.8f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.9f,%.6f,%d%n",
                        second, second <= burnSeconds, bodyC, belowC, deepC, nearC, secondsLit * bodyW,
                        secondsLit * (enclosed ? 0 : plumeW), secondsLit * radiationW,
                        bodyDelta, groundJ, airJ, external, error, downW, sample.sampleTick()));
                if (second == 60) body60 = bodyC;
                if (second <= burnSeconds) maximumBurningBody = Math.max(maximumBurningBody, bodyC);
                if (second == burnSeconds) bodyAtExtinction = bodyC;
                if (second == 300) { body300 = bodyC; ground300 = belowC - naturalC; }
                if (second == 180) {
                    body180 = bodyC; ground180 = belowC - naturalC;
                    groundJ180 = groundJ; airJ180 = airJ; bodyJ180 = bodyDelta; externalJ180 = external;
                }
            }
            result = new Result(body60, body180, ground180, body300, ground300,
                    groundJ180, airJ180, bodyJ180, externalJ180, bodyAtExtinction, maximumBurningBody,
                    temperature(helper, sim, fire, true), temperature(helper, sim, fire.below(), true) - naturalC);
            FHMain.LOGGER.info("CAMPFIRE_CALIBRATION,scene={},bodyW={},plumeW={},radiationW={},bodyC_J_K={},faceG_W_K={},body60C={},body180C={},belowRise180K={},body300C={},belowRise300K={},bodyJ180={},groundJ180={},airJ180={},environmentJ180={},burnSeconds={},bodyAtExtinctionC={},maximumBurningBodyC={},finalBodyC={},finalBelowRiseK={}",
                    scene, bodyW, plumeW, radiationW, fireMaterial.thermalLaw().capacityJPerK(), fireG,
                    result.body60, result.body180, result.ground180, result.body300, result.ground300,
                    result.bodyJ180, result.groundJ180, result.airJ180, result.externalJ180,
                    burnSeconds, result.bodyAtExtinction, result.maximumBurningBody, result.finalBody, result.finalGround);
        } finally { MinecraftThermalInput.closeActiveLevel(level); }
        Files.createDirectories(OUTPUT);
        Files.writeString(OUTPUT.resolve(scene + ".csv"), csv);
        return result;
    }

    private static void submit(GameTestHelper helper, ThermalMaterialBehaviorGameTests.Simulation sim, SpatialSourceTimeline producer, long tick) {
        sim.tick = tick;
        var batch = new ThermalInputBatch(1, ++sim.sequence, tick, ThermalInputBatch.NO_ADMISSIONS,
                ThermalInputBatch.NO_RETIREMENTS, ThermalInputBatch.NO_RESIDENCY_UPDATES, ResolvedGeometryBatch.EMPTY,
                ThermalInputBatch.NO_ENVIRONMENT_UPDATES, ThermalInputBatch.NO_PHASE_ACKS, Double.NaN);
        helper.assertTrue(RegionalEngineTestDriver.submit(helper, sim.engine, new ThermalInputEnvelope(batch, producer.seal(tick)))
                .status() == ThermalCompletion.Status.COMPLETED, "The production coordinator completes the source cut");
    }

    private static double temperature(GameTestHelper helper, ThermalMaterialBehaviorGameTests.Simulation sim, BlockPos point, boolean material) {
        var sample = new TiledThermalField.Sample();
        helper.assertTrue(sim.fixed.read(point.asLong(), material, sample), "Read calibrated point " + point);
        return sample.temperatureC();
    }

    private static double enthalpy(GameTestHelper helper, ThermalMaterialBehaviorGameTests.Simulation sim, BlockPos point, boolean material) {
        var sample = new TiledThermalField.Sample();
        helper.assertTrue(sim.fixed.read(point.asLong(), material, sample), "Read initial energy");
        return sample.enthalpyJ();
    }
}
