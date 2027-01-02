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

import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticFieldIndex;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialBoundaryRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.profile.ResolvedThermalSignature;
import com.teammoeg.frostedheart.content.climate.thermal.profile.ThermalSignatureTable;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.RadiationService;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.minecraft.MinecraftRadiationOcclusion;
import com.teammoeg.frostedheart.content.climate.thermal.radiation.minecraft.RadiantSurfaceCache;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.ThermalDimensionWorker;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftEnvironmentCapture;
import com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalExchangeKernel;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.ThermalHeatStep;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import java.util.Arrays;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

public final class ThermalHeadlessValidationMain {
    private static final double RELATIVE_CONSERVATION_TOLERANCE = 1e-12;

    private ThermalHeadlessValidationMain() {
    }

    public static void main(String[] args) throws Exception {
        List<String> failures = new ArrayList<>();
        runCheck("zeroReflectionBarrier", ThermalHeadlessValidationMain::checkZeroReflectionBarrier, failures);
        runCheck("steamBurnerExactConservation", ThermalHeadlessValidationMain::checkSteamBurnerExactConservation, failures);
        runCheck("phasePlateauConservation", ThermalHeadlessValidationMain::checkPhasePlateauConservation, failures);
        runCheck("extremeConductanceStability", ThermalHeadlessValidationMain::checkExtremeConductanceStability, failures);
        runCheck("climateBoundary", ThermalHeadlessValidationMain::checkClimateBoundary, failures);
        runCheck("pausedChunkClockAndBoundary", ThermalHeadlessValidationMain::checkPausedChunkClockAndBoundary, failures);
        runCheck("dormantWaterCoolingProbe", ThermalHeadlessValidationMain::checkDormantWaterCoolingProbe, failures);
        runCheck("analyticFieldSpatialBucketParity", ThermalHeadlessValidationMain::checkAnalyticFieldSpatialBucketParity, failures);
        runCheck("sealedFixtureNumericalDigest", ThermalHeadlessValidationMain::checkSealedFixtureNumericalDigest, failures);
        runCheck("frameSwapConcurrencyTorture", ThermalHeadlessValidationMain::checkFrameSwapConcurrencyTorture, failures);
        runCheck("realWorkerConcurrencyAndCancelConservation", ThermalHeadlessValidationMain::checkRealWorkerConcurrencyAndCancelConservation, failures);
        runCheck("synthetic3200SectionCapacity", ThermalHeadlessValidationMain::checkSynthetic3200SectionCapacity, failures);
        runCheck("workerResidencySummaryParity", ThermalHeadlessValidationMain::checkWorkerResidencySummaryParity, failures);
        runCheck("directionalWaitingAndVetoResidencyParity", ThermalHeadlessValidationMain::checkDirectionalWaitingAndVetoResidencyParity, failures);
        runCheck("dormantMidTransitionClassifier", ThermalHeadlessValidationMain::checkDormantMidTransitionClassifier, failures);
        runCheck("tier4SolidTargetInspectionAndNonDeferrableStep", ThermalHeadlessValidationMain::checkTier4SolidTargetInspectionAndNonDeferrableStep, failures);
        runCheck("radiantSurfaceCacheAndNearFieldKernel", ThermalHeadlessValidationMain::checkRadiantSurfaceCacheAndNearFieldKernel, failures);
        runCheck("skyAndLateralFarFieldConductance", ThermalHeadlessValidationMain::checkSkyAndLateralFarFieldConductance, failures);
        runCheck("ambientPassiveColdAdmissionAndWakeup", ThermalHeadlessValidationMain::checkAmbientPassiveColdAdmissionAndWakeup, failures);
        runCheck("pastTargetConvertedEnthalpyNoJump", ThermalHeadlessValidationMain::checkPastTargetConvertedEnthalpyNoJump, failures);
        runCheck("boundedMultiRoundPhaseCollectionFairness", ThermalHeadlessValidationMain::checkBoundedMultiRoundPhaseCollectionFairness, failures);
        runCheck("growRestoresDormantHeatAndConserves", ThermalHeadlessValidationMain::checkGrowRestoresDormantHeatAndConserves, failures);
        runCheck("incompleteRadiationTracesAreNotCached", ThermalHeadlessValidationMain::checkIncompleteRadiationTracesAreNotCached, failures);
        runCheck("weakReferenceChunkGcCheck", ThermalHeadlessValidationMain::checkWeakReferenceChunkGc, failures);

        if (!failures.isEmpty()) {
            for (String failure : failures) {
                System.err.println("FAIL: " + failure);
            }
            System.exit(1);
        }
        System.out.println("PASS: all thermal headless invariant checks succeeded.");
    }

    @FunctionalInterface
    private interface Check {
        void run() throws Exception;
    }

    private static void runCheck(String name, Check check, List<String> failures) {
        try {
            check.run();
            System.out.println("  [OK] " + name);
        } catch (Throwable failure) {
            failures.add(name + ": " + failure.getMessage());
        }
    }

    private static void checkZeroReflectionBarrier() throws IOException {
        Path suiteDir = Path.of("src/gametest/suites/thermal-behavior");
        if (!Files.isDirectory(suiteDir)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(suiteDir)) {
            List<Path> javaFiles = paths
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.getFileName().toString().equals("ThermalHeadlessValidationMain.java"))
                    .toList();
            for (Path file : javaFiles) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                if (text.contains("java.lang.reflect")
                        || text.contains("getDeclaredField")
                        || text.contains("getDeclaredMethod")) {
                    throw new AssertionError("Reflection forbidden in thermal-behavior suite: " + file);
                }
            }
        }
    }

    private static void checkSteamBurnerExactConservation() {
        MaterialThermalLaw burner = MaterialThermalLaw.sensible(5400.0);
        MaterialThermalLaw stone = MaterialThermalLaw.sensible(5400.0);
        double burnerJ = burner.enthalpyAtTemperature(120.0);
        double stoneJ = stone.enthalpyAtTemperature(100.0);
        double initialTotal = burnerJ + stoneJ;
        ThermalExchangeKernel.MutableMaterialPairResult out = new ThermalExchangeKernel.MutableMaterialPairResult();

        ThermalExchangeKernel.exchangeMaterialsInto(
                burner, burnerJ, MaterialThermalLaw.SENSIBLE, false,
                stone, stoneJ, MaterialThermalLaw.SENSIBLE, false,
                30.0, 1.0, out);

        double expectedGain = 54000.0 * (1.0 - Math.exp(-60.0 / 5400.0));
        double actualGain = out.secondJ() - stoneJ;
        assertNear(expectedGain, actualGain, 1e-6, "1s burner->stone gain");
        double finalTotal = out.firstJ() + out.secondJ();
        assertRelativeNear(initialTotal, finalTotal, RELATIVE_CONSERVATION_TOLERANCE, "burner->stone total enthalpy");
    }

    private static void checkPhasePlateauConservation() {
        MaterialThermalLaw.Transition melt = new MaterialThermalLaw.Transition(2, 0.0, 0.0, 390800.0);
        MaterialThermalLaw ice = new MaterialThermalLaw(2100.0, 0.0, melt, null);
        MaterialThermalLaw stone = MaterialThermalLaw.sensible(12000.0);

        double[] durations = {0.05, 0.5, 1.0, 3.0};
        ThermalExchangeKernel.MutableMaterialPairResult out = new ThermalExchangeKernel.MutableMaterialPairResult();
        for (double dt : durations) {
            double iceJ = ice.enthalpyAtTemperature(-10.0);
            double stoneJ = stone.enthalpyAtTemperature(600.0);
            byte iceBranch = MaterialThermalLaw.SENSIBLE;
            byte stoneBranch = MaterialThermalLaw.SENSIBLE;
            boolean iceWaiting = false;
            boolean stoneWaiting = false;
            double initialTotal = iceJ + stoneJ;

            int steps = (int) Math.ceil(60.0 / dt);
            for (int step = 0; step < steps; step++) {
                ThermalExchangeKernel.exchangeMaterialsInto(
                        ice, iceJ, iceBranch, iceWaiting,
                        stone, stoneJ, stoneBranch, stoneWaiting,
                        15.0, dt, out);
                iceJ = out.firstJ();
                stoneJ = out.secondJ();
                iceBranch = out.firstBranch();
                stoneBranch = out.secondBranch();
                iceWaiting = out.firstWaiting();
                stoneWaiting = out.secondWaiting();
                assertFinite(iceJ, "iceJ");
                assertFinite(stoneJ, "stoneJ");
                assertRelativeNear(initialTotal, iceJ + stoneJ, RELATIVE_CONSERVATION_TOLERANCE, "phase conservation dt=" + dt);
                if (iceWaiting) {
                    break;
                }
            }
            if (!iceWaiting) {
                throw new AssertionError("Ice should reach melt completion under hot stone for dt=" + dt);
            }
        }
    }

    private static void checkExtremeConductanceStability() {
        MaterialThermalLaw thinSnow = MaterialThermalLaw.sensible(90.0);
        MaterialThermalLaw burner = MaterialThermalLaw.sensible(5400.0);
        ThermalExchangeKernel.MutableMaterialPairResult out = new ThermalExchangeKernel.MutableMaterialPairResult();

        double snowJ = thinSnow.enthalpyAtTemperature(-20.0);
        double burnerJ = burner.enthalpyAtTemperature(200.0);
        double initialTotal = snowJ + burnerJ;

        ThermalExchangeKernel.exchangeMaterialsInto(
                thinSnow, snowJ, MaterialThermalLaw.SENSIBLE, false,
                burner, burnerJ, MaterialThermalLaw.SENSIBLE, false,
                30.0, 3.0, out);

        double snowT = thinSnow.temperatureC(out.firstJ(), out.firstBranch());
        double burnerT = burner.temperatureC(out.secondJ(), out.secondBranch());
        assertFinite(snowT, "snowT");
        assertFinite(burnerT, "burnerT");
        if (snowT < -20.0 || snowT > 200.0 || burnerT < -20.0 || burnerT > 200.0 || snowT > burnerT + 1e-9) {
            throw new AssertionError("Monotonicity/stability violated: snowT=" + snowT + ", burnerT=" + burnerT);
        }
        assertRelativeNear(initialTotal, out.firstJ() + out.secondJ(), RELATIVE_CONSERVATION_TOLERANCE, "extreme G/C total");

        MaterialThermalLaw airA = MaterialThermalLaw.sensible(1200.0);
        MaterialThermalLaw airB = MaterialThermalLaw.sensible(1200.0);
        double aJ = airA.enthalpyAtTemperature(50.0);
        double bJ = airB.enthalpyAtTemperature(-30.0);
        ThermalExchangeKernel.exchangeMaterialsInto(
                airA, aJ, MaterialThermalLaw.SENSIBLE, false,
                airB, bJ, MaterialThermalLaw.SENSIBLE, false,
                768.0, 1.0, out);
        double aT = airA.temperatureC(out.firstJ(), out.firstBranch());
        double bT = airB.temperatureC(out.secondJ(), out.secondBranch());
        if (aT < bT - 1e-9 || aT > 50.0 || bT < -30.0) {
            throw new AssertionError("Air buoyancy stability violated: aT=" + aT + ", bT=" + bT);
        }
        assertRelativeNear(aJ + bJ, out.firstJ() + out.secondJ(), RELATIVE_CONSERVATION_TOLERANCE, "air pair total");
    }

    private static void checkClimateBoundary() {
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.4D, 10.0D, MaterialThermalLaw.sensible(5400.0D))));
        ThermalSignatureTable.Builder builder = ThermalSignatureTable.builder();
        int air = builder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int solid = builder.intern(new ResolvedThermalSignature(0, 1, 1, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        ThermalSignatureTable table = builder.build();
        for (int signature : new int[]{air, solid}) {
            int[] cells = new int[4096];
            Arrays.fill(cells, signature);
            for (double bath : new double[]{-40, 40}) {
                try (TiledThermalField field = new TiledThermalField(new ThermalMemoryBudget(16L << 20),
                        table, materials, 1200, 96, 0.25, 8, 0L)) {
                    if (!field.admit(0L, cells, 1L, 0)) throw new AssertionError("Admission failed");
                    double initial = field.totalEnthalpyJ();
                    double external = field.externalEnergyJ();
                    if (!field.ambient(0L, bath) || initial != field.totalEnthalpyJ()
                            || external != field.externalEnergyJ()) throw new AssertionError("Climate moved energy");
                    stepFixedHeat(field, 1, 0, 20, 0, 0);
                    double change = field.totalEnthalpyJ() - initial;
                    if (!(change * bath > 0)) throw new AssertionError("Missing boundary exchange");
                    assertRelativeNear(change, external - field.externalEnergyJ(), 1e-10, "External energy ledger");
                }
            }
            try (TiledThermalField field = new TiledThermalField(new ThermalMemoryBudget(16L << 20),
                    table, materials, 1200, 96, 0, 8, 0L)) {
                long adjacent = SectionPos.asLong(1, 0, 0);
                if (!field.admit(0L, cells, 8L, 10) || !field.admit(adjacent, cells, 1L, 10)
                        || !field.ambient(adjacent, -30)) throw new AssertionError("Sealed pair setup");
                stepFixedHeat(field, 1, 0, 20, 0, 0);
                if (field.sectionMaxDepartureC(0L) > 1e-8) throw new AssertionError("Spurious climate gradient");
            }
        }
    }

    /** A loaded chunk can stop block ticking while an adjacent chunk continues its normal solver steps. */
    private static void checkPausedChunkClockAndBoundary() {
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.4D, 10.0D, MaterialThermalLaw.sensible(5400.0D))));
        ThermalSignatureTable.Builder builder = ThermalSignatureTable.builder();
        int air = builder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int solid = builder.intern(new ResolvedThermalSignature(0, 1, 77, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        int[] cells = new int[4096];
        Arrays.fill(cells, air);
        cells[13 | 1 << 4 | 1 << 8] = solid;
        long hot = SectionPos.asLong(0, 0, 0), cold = SectionPos.asLong(1, 0, 0);
        long stove = BlockPos.asLong(13, 1, 1), outlet = BlockPos.asLong(15, 1, 1);
        try (TiledThermalField field = new TiledThermalField(new ThermalMemoryBudget(16L << 20),
                builder.build(), materials, 1200, 96, 0.25, 8, 0L)) {
            if (field.hasAdvancingSections() || !field.admit(hot, cells, 8L, 30) || !field.admit(cold, cells, 1L, -10)) {
                throw new AssertionError("Adjacent chunk setup failed");
            }
            stepFixedHeat(field, 1, 0, 0, 0, 0);
            double initial = field.totalEnthalpyJ();
            if (!field.freeze(hot) || !field.freeze(hot) || !field.hasAdvancingSections() || !field.ambient(hot, -40)) {
                throw new AssertionError("Repeated freeze changed the active section count");
            }
            LongOpenHashSet chunks = new LongOpenHashSet();
            field.forEachResidentChunk(chunks::add);
            if (chunks.size() != 2 || !chunks.contains(0L) || !chunks.contains(1L)) {
                throw new AssertionError("Frozen chunk missing from resident directory");
            }
            byte[] actions = new byte[4];
            field.resolveCutRecords(new long[]{stove, outlet, stove, stove}, new int[]{-1, 0, -1, 0},
                    new int[]{77, -1, 78, -1}, 4, new int[4], actions);
            if (!Arrays.equals(actions, new byte[]{TiledThermalField.CUT_RECORD_KEEP_PENDING,
                    TiledThermalField.CUT_RECORD_KEEP_PENDING, TiledThermalField.CUT_RECORD_DROP_STALE,
                    TiledThermalField.CUT_RECORD_DROP_STALE})) throw new AssertionError("Frozen input ownership");
            var step = new ConstantHeatStep(2, 0, 20, 0, 0, 0);
            if (!field.begin(step) || field.freeze(cold) || field.resumeFrozen(hot, 20)) {
                throw new AssertionError("In-flight step allowed a participating section to change clocks");
            }
            while (!field.advance(Long.MAX_VALUE)) { }
            if (!field.commit() || field.sectionSampleTick(hot) != 0 || field.acceptedTick() != 20
                    || initial != field.totalEnthalpyJ()) throw new AssertionError("Heat crossed the frozen boundary");
            var sample = new TiledThermalField.Sample();
            if (!field.read(stove, true, sample) || !sample.frozen()) throw new AssertionError("Frozen stove");
            assertNear(30, sample.temperatureC(), 1e-9, "Frozen stove temperature");
            if (!field.sampleAir(15.5, 1.5, 1.5, sample) || !sample.frozen()) throw new AssertionError("Frozen air");
            assertNear(30, sample.temperatureC(), 1e-9, "Frozen air temperature");
            if (!field.sampleAir(16.5, 1.5, 1.5, sample) || sample.frozen()) throw new AssertionError("Active air");
            assertNear(-10, sample.temperatureC(), 1e-9, "Active air temperature");
            if (!field.sampleAir(13.5, 1.5, 1.5, sample) || !sample.frozen()) throw new AssertionError("Frozen fallback");
            assertNear(30, sample.temperatureC(), 1e-9, "Frozen fallback temperature");
            if (!field.hasFreshSample(10000, 100)) throw new AssertionError("Published frozen sample expired");
            if (!field.freeze(cold) || field.hasAdvancingSections() || !field.resumeFrozen(hot, 10000)
                    || !field.resumeFrozen(cold, 10000) || field.acceptedTick() != 10000
                    || field.totalEnthalpyJ() != initial || !field.read(stove, true, sample) || sample.frozen()
                    || sample.sampleTick() != 10000 || sample.temperatureC() != 30) {
                throw new AssertionError("Resume projected elapsed time onto the saved heat");
            }
            stepFixedHeat(field, 3, 10000, 10020, 0, 0);
            if (!field.read(BlockPos.asLong(16, 1, 1), false, sample) || sample.temperatureC() <= -10
                    || !field.freeze(hot) || !field.retire(hot) || !field.hasAdvancingSections()) {
                throw new AssertionError("Cross-chunk conduction or frozen retirement failed");
            }
        }
    }

    private static void checkDormantWaterCoolingProbe() {
        double capacity = 6600.0;
        double freezeTempC = -5.0;
        double sourceJ = capacity * freezeTempC;
        double targetJ = sourceJ - 363200.0;
        MaterialThermalLaw.Transition freeze = new MaterialThermalLaw.Transition(3, freezeTempC, sourceJ, targetJ);
        MaterialThermalLaw water = new MaterialThermalLaw(capacity, 0.0, null, freeze);
        double rate = DormantThermalCooling.rate(30.0);

        MaterialSample frozen = new MaterialSample();
        frozen.setStored(sourceJ - 50, water, MaterialThermalLaw.COOLING, 7L);
        DormantThermalCooling.project(frozen, 90000L, 30, DormantThermalCooling.rate(Double.POSITIVE_INFINITY));
        if (frozen.enthalpyJ() != sourceJ - 50 || frozen.branch() != MaterialThermalLaw.COOLING
                || frozen.sampleTick() != 7L) throw new AssertionError("Frozen checkpoint mutated");

        MaterialSample colderBath = new MaterialSample();
        colderBath.setStored(water.enthalpyAtTemperature(-12.0), water, MaterialThermalLaw.SENSIBLE, 0L);
        DormantThermalCooling.project(colderBath, 6000L, -15.0, rate);
        boolean frozeInColderBath = colderBath.branch() == MaterialThermalLaw.COOLING && freeze.complete(colderBath.enthalpyJ());
        if (!frozeInColderBath) {
            throw new AssertionError("Water at -12 C in -15 C bath failed to reach freeze completion: branch="
                    + colderBath.branch() + ", H=" + colderBath.enthalpyJ() + ", target=" + targetJ);
        }

        MaterialSample warmerSubzeroBath = new MaterialSample();
        warmerSubzeroBath.setStored(water.enthalpyAtTemperature(-12.0), water, MaterialThermalLaw.SENSIBLE, 0L);
        DormantThermalCooling.project(warmerSubzeroBath, 16000L, -8.0, rate);
        boolean frozeInWarmerSubzeroBath = warmerSubzeroBath.branch() == MaterialThermalLaw.COOLING
                && freeze.complete(warmerSubzeroBath.enthalpyJ());
        if (!frozeInWarmerSubzeroBath) {
            throw new AssertionError("Supercooled water at -12 C in -8 C bath failed to freeze: branch="
                    + warmerSubzeroBath.branch() + ", T=" + warmerSubzeroBath.temperatureC());
        }
    }

    private static void checkAnalyticFieldSpatialBucketParity() {
        ThermalAnalyticFieldIndex index = new ThermalAnalyticFieldIndex();
        ResourceLocation provider = new ResourceLocation("frostedheart", "test_fields");
        ThermalAnalyticField floor = new ThermalAnalyticField(
                new ThermalFieldKey(provider, 1L, 0L, 0), 10, ThermalAnalyticField.CombineMode.FLOOR_FROM_NATURAL,
                0.0, 64.0, 0.0, 20.0, 15.0);
        ThermalAnalyticField delta = new ThermalAnalyticField(
                new ThermalFieldKey(provider, 2L, 0L, 0), 20, ThermalAnalyticField.CombineMode.ADD_DELTA,
                ThermalAnalyticField.Shape.CUBE, 8.0, 64.0, 8.0, 12.0, 12.0, 12.0, -50.0);
        ThermalAnalyticField override = new ThermalAnalyticField(
                new ThermalFieldKey(provider, 3L, 0L, 0), 5, ThermalAnalyticField.CombineMode.OVERRIDE,
                ThermalAnalyticField.Shape.PILLAR, 16.0, 64.0, 16.0, 10.0, 16.0, 16.0, 22.0);
        ThermalAnalyticField largeGlobal = new ThermalAnalyticField(
                new ThermalFieldKey(provider, 4L, 0L, 0), 1, ThermalAnalyticField.CombineMode.MAX_HEAT,
                0.0, 64.0, 0.0, 160.0, -5.0);
        ThermalAnalyticField negativeFloor = new ThermalAnalyticField(
                new ThermalFieldKey(provider, 5L, 0L, 0), 8, ThermalAnalyticField.CombineMode.FLOOR_FROM_NATURAL,
                -24.0, 64.0, -24.0, 18.0, 28.0);
        ThermalAnalyticField negativeDelta = new ThermalAnalyticField(
                new ThermalFieldKey(provider, 6L, 0L, 0), 12, ThermalAnalyticField.CombineMode.ADD_DELTA,
                ThermalAnalyticField.Shape.CUBE, -20.0, 64.0, -20.0, 10.0, 10.0, 10.0, -10.0);
        ThermalAnalyticField largeCool = new ThermalAnalyticField(
                new ThermalFieldKey(provider, 7L, 0L, 0), 2, ThermalAnalyticField.CombineMode.MIN_COOL,
                -10.0, 64.0, -10.0, 180.0, 5.0);
        List<ThermalAnalyticField> allFields = List.of(
                delta, override, floor, largeGlobal, negativeFloor, negativeDelta, largeCool);
        for (ThermalAnalyticField field : allFields) {
            index.upsert(field);
        }
        List<ThermalAnalyticField> sortedOracle = new ArrayList<>(allFields);
        sortedOracle.sort(
                Comparator.comparingInt((ThermalAnalyticField field) -> field.combineMode().ordinal())
                        .thenComparingInt(ThermalAnalyticField::priority)
                        .thenComparing(ThermalAnalyticField::key));

        double[][] points = {
                {0.5, 64.5, 0.5},
                {15.5, 64.5, 15.5},
                {16.5, 64.5, 16.5},
                {40.5, 64.5, 40.5},
                {200.5, 64.5, 200.5},
                {-24.5, 64.5, -24.5},
                {-16.5, 64.5, -16.5},
                {-15.5, 64.5, -15.5},
                {-1.5, 64.5, -1.5},
                {-220.5, 64.5, -220.5}
        };
        ThermalAnalyticFieldIndex.Sample sample = new ThermalAnalyticFieldIndex.Sample();
        for (double[] point : points) {
            double x = point[0];
            double y = point[1];
            double z = point[2];
            double oracleComposed = -18.0;
            List<ThermalAnalyticField> oracleFields = new ArrayList<>();
            for (ThermalAnalyticField field : sortedOracle) {
                double value = field.temperatureCAt(x, y, z);
                if (!Double.isNaN(value)) {
                    oracleFields.add(field);
                    oracleComposed = switch (field.combineMode()) {
                        case FLOOR_FROM_NATURAL -> Math.max(oracleComposed, -20.0 + value);
                        case OVERRIDE -> value;
                        case MAX_HEAT -> Math.max(oracleComposed, value);
                        case MIN_COOL -> Math.min(oracleComposed, value);
                        case ADD_DELTA -> oracleComposed + value;
                    };
                }
            }
            double direct = index.compose(x, y, z, -20.0, -18.0);
            index.sample(x, y, z, sample);
            double viaSample = sample.compose(-20.0, -18.0);
            assertNear(direct, oracleComposed, 1e-12, "bucket compose vs oracle at " + x + "," + z);
            assertNear(viaSample, oracleComposed, 1e-12, "bucket sample vs oracle at " + x + "," + z);
            List<ThermalAnalyticField> atPoint = index.fieldsAt(x, y, z);
            if (!atPoint.equals(oracleFields)) {
                throw new AssertionError("fieldsAt order/content mismatch at " + x + "," + z
                        + ": actual=" + atPoint.size() + ", expected=" + oracleFields.size());
            }
            if (index.appliesAt(x, y, z) != !oracleFields.isEmpty()) {
                throw new AssertionError("appliesAt mismatch at " + x + "," + z);
            }
        }
        // Verify OVERRIDE(22) clamped by MIN_COOL(5) then ADD_DELTA(-50) = -45.0.
        assertNear(index.compose(16.5, 64.5, 16.5, -20.0, -18.0), -45.0, 1e-12,
                "canonical merge order of OVERRIDE + MIN_COOL + ADD_DELTA");
        // Verify FLOOR_FROM_NATURAL(-20 + 28 = +8) clamped by MIN_COOL(5) then ADD_DELTA(-10) = -5.0.
        assertNear(index.compose(-24.5, 64.5, -24.5, -20.0, -18.0), -5.0, 1e-12,
                "negative chunk bucket FLOOR_FROM_NATURAL + MIN_COOL + ADD_DELTA");
        // Verify removing a field updates buckets cleanly.
        index.remove(largeCool.key());
        assertNear(index.compose(16.5, 64.5, 16.5, -20.0, -18.0), -28.0, 1e-12,
                "post-remove OVERRIDE(22) + ADD_DELTA(-50)");
    }

    private static void checkSealedFixtureNumericalDigest() {
        MaterialThermalLaw.Transition melt = new MaterialThermalLaw.Transition(1, 0.0, 0.0, 36000.0);
        MaterialThermalLaw snow = new MaterialThermalLaw(360.0, 18000.0, melt, null);
        MaterialThermalLaw stone = MaterialThermalLaw.sensible(5400.0);
        ThermalExchangeKernel.MutableMaterialPairResult out = new ThermalExchangeKernel.MutableMaterialPairResult();
        double snowJ = snow.enthalpyAtTemperature(-15.0);
        double stoneJ = stone.enthalpyAtTemperature(120.0);
        byte snowBranch = MaterialThermalLaw.SENSIBLE;
        byte stoneBranch = MaterialThermalLaw.SENSIBLE;
        boolean snowWaiting = false;
        boolean stoneWaiting = false;
        long digest = 0xcbf29ce484222325L;
        for (int step = 0; step < 120; step++) {
            ThermalExchangeKernel.exchangeMaterialsInto(
                    snow, snowJ, snowBranch, snowWaiting,
                    stone, stoneJ, stoneBranch, stoneWaiting,
                    1.5, 0.5, out);
            snowJ = out.firstJ();
            stoneJ = out.secondJ();
            snowBranch = out.firstBranch();
            stoneBranch = out.secondBranch();
            snowWaiting = out.firstWaiting();
            stoneWaiting = out.secondWaiting();
            digest = mixDigest(digest, Double.doubleToLongBits(snowJ));
            digest = mixDigest(digest, Double.doubleToLongBits(stoneJ));
            digest = mixDigest(digest, snowBranch);
        }
        long expectedDigest = 0xafa7861518df32f7L;
        if (digest != expectedDigest) {
            throw new AssertionError("Sealed fixture numerical digest drift: expected="
                    + Long.toHexString(expectedDigest) + ", actual=" + Long.toHexString(digest));
        }
        System.out.println("    [DIGEST] sealedSnowStone=" + Long.toHexString(digest));
    }

    private static long mixDigest(long hash, long value) {
        hash ^= value;
        return hash * 0x100000001b3L;
    }

    private static void checkFrameSwapConcurrencyTorture() throws Exception {
        final double[][] frames = new double[2][4096];
        final AtomicBoolean stop = new AtomicBoolean(false);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final int[] acceptedIndex = {0};
        final CountDownLatch started = new CountDownLatch(1);
        final AtomicBoolean workerReady = new AtomicBoolean(false);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> worker = pool.submit(() -> {
                started.countDown();
                try {
                    long cut = 0;
                    while (!stop.get()) {
                        if (workerReady.get()) {
                            Thread.onSpinWait();
                            continue;
                        }
                        int spare = 1 - acceptedIndex[0];
                        double value = ++cut;
                        double[] target = frames[spare];
                        for (int i = 0; i < target.length; i++) {
                            target[i] = value;
                        }
                        workerReady.set(true);
                    }
                } catch (Throwable error) {
                    failure.compareAndSet(null, error);
                }
            });

            if (!started.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("Worker did not start");
            }
            int swaps = 0;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (swaps < 2000 && System.nanoTime() < deadline) {
                if (workerReady.get()) {
                    int nextAccepted = 1 - acceptedIndex[0];
                    acceptedIndex[0] = nextAccepted;
                    double[] front = frames[nextAccepted];
                    double expected = front[0];
                    for (int i = 1; i < front.length; i++) {
                        if (front[i] != expected) {
                            throw new AssertionError("Torn frame observed at swap " + swaps);
                        }
                    }
                    swaps++;
                    workerReady.set(false);
                } else {
                    Thread.onSpinWait();
                }
            }
            stop.set(true);
            worker.get(5, TimeUnit.SECONDS);
            if (failure.get() != null) {
                throw new AssertionError("Worker failed", failure.get());
            }
            if (swaps < 2000) {
                throw new AssertionError("Expected 2000 swaps, completed " + swaps);
            }
        } finally {
            stop.set(true);
            pool.shutdownNow();
        }
    }

    private static void checkWeakReferenceChunkGc() {
        Object syntheticChunk = new byte[1024 * 64];
        WeakReference<Object> reference = new WeakReference<>(syntheticChunk);
        syntheticChunk = null;
        for (int attempt = 0; attempt < 10 && reference.get() != null; attempt++) {
            System.gc();
            try {
                Thread.sleep(20);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (reference.get() != null) {
            throw new AssertionError("Unreferenced object was not collected");
        }
    }

    private static void checkSynthetic3200SectionCapacity() throws Exception {
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.4D, 10.0D, MaterialThermalLaw.sensible(5400.0D))));
        ThermalSignatureTable.Builder builder = ThermalSignatureTable.builder();
        int airSig = builder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int stoneSig = builder.intern(new ResolvedThermalSignature(0, 1, 1, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        ThermalSignatureTable signatures = builder.build();

        long maxBudgetBytes = 160L * 1024L * 1024L;
        ThermalMemoryBudget budget = new ThermalMemoryBudget(maxBudgetBytes);
        int[] captured = new int[4096];
        Arrays.fill(captured, airSig);
        for (int i = 0; i < 4096; i += 8) {
            captured[i] = stoneSig;
        }
        long bricks24 = 0x00FF_FFFFL;
        try (TiledThermalField field = new TiledThermalField(
                budget, signatures, materials, 1200.0D, 96.0D, 0.0D, 0.0D, 3200, 0L, null)) {
            int admitted = 0;
            for (int x = 0; x < 40; x++) {
                for (int z = 0; z < 40; z++) {
                    for (int y = 0; y < 2; y++) {
                        long section = SectionPos.asLong(x * 2, y, z * 2);
                        if (!field.admit(section, captured, bricks24, -15.0D)) {
                            throw new AssertionError("Admit refused at section #" + admitted
                                    + ", usedBytes=" + budget.usedBytes());
                        }
                        admitted++;
                    }
                }
            }
            if (field.tileCount() != 3200) {
                throw new AssertionError("Expected 3200 tiles, got " + field.tileCount());
            }
            long usedBytes = budget.usedBytes();
            if (usedBytes > maxBudgetBytes) {
                throw new AssertionError("3200 sections @ 24 bricks exceeded 160 MiB: " + usedBytes);
            }
            double usedMiB = usedBytes / (1024.0D * 1024.0D);
            System.out.println("    [CAPACITY] 3200 sections (4,915,200 cells) used="
                    + String.format(java.util.Locale.ROOT, "%.2f", usedMiB) + " MiB");
            ThermalDimensionWorker worker = new ThermalDimensionWorker("capacity_test", field);
            try {
                ConstantHeatStep emptyStep = new ConstantHeatStep(1L, 0L, 1L, 0L, 0, 0.0D);
                if (!field.begin(emptyStep)) {
                    throw new AssertionError("Failed to begin capacity step");
                }
                if (!worker.submitStep()) {
                    throw new AssertionError("Failed to submit capacity step");
                }
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                while (!worker.consumeReady()) {
                    if (worker.failure() != null) {
                        throw new AssertionError("Worker failed during capacity step", worker.failure());
                    }
                    if (System.nanoTime() > deadline) {
                        throw new AssertionError("Capacity step timed out");
                    }
                    Thread.sleep(1L);
                }
                if (!field.commit()) {
                    throw new AssertionError("Failed to commit capacity step");
                }
            } finally {
                worker.close();
            }
        }
        if (budget.usedBytes() != 0L) {
            throw new AssertionError("Memory budget leaked bytes after close: " + budget.usedBytes());
        }
    }

    private static void checkRealWorkerConcurrencyAndCancelConservation() throws Exception {
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.4D, 10.0D, MaterialThermalLaw.sensible(5400.0D))));
        ThermalSignatureTable.Builder builder = ThermalSignatureTable.builder();
        int airSig = builder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int stoneSig = builder.intern(new ResolvedThermalSignature(0, 1, 1, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        ThermalSignatureTable signatures = builder.build();

        ThermalMemoryBudget budget = new ThermalMemoryBudget(32L * 1024L * 1024L);
        int[] captured = new int[4096];
        Arrays.fill(captured, airSig);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                captured[x | (z << 4)] = stoneSig;
            }
        }
        long secA = SectionPos.asLong(0, 0, 0);
        long secB = SectionPos.asLong(1, 0, 0);
        long heatPos = BlockPos.asLong(8, 1, 8);
        try (TiledThermalField field = new TiledThermalField(
                budget, signatures, materials, 1200.0D, 96.0D, 0.0D, 0.0D, 16, 0L, null)) {
            if (!field.admit(secA, captured, 0xFFFFL, -10.0D)
                    || !field.admit(secB, captured, 0xFFFFL, -10.0D)) {
                throw new AssertionError("Failed to admit concurrency test sections");
            }
            double initialEnthalpy = field.totalEnthalpyJ();
            double totalInjected = 0.0D;
            TiledThermalField.Sample sample = new TiledThermalField.Sample();
            TiledThermalField.SectionSnapshot snapshot = new TiledThermalField.SectionSnapshot();
            ThermalDimensionWorker worker = new ThermalDimensionWorker("torture_test", field);
            try {
                long tick = 0L;
                int cuts = 2000;
                for (int cut = 1; cut <= cuts; cut++) {
                    double joules = 400.0D;
                    ConstantHeatStep step = new ConstantHeatStep(cut, tick, tick + 1L, heatPos, 0, joules);
                    if (!field.begin(step)) {
                        throw new AssertionError("Failed to begin cut " + cut);
                    }
                    if (!worker.submitStep()) {
                        throw new AssertionError("Failed to submit cut " + cut);
                    }
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    while (!worker.consumeReady()) {
                        if (worker.failure() != null) {
                            throw new AssertionError("Worker failed at cut " + cut, worker.failure());
                        }
                        if (!field.sampleAir(8.5D, 1.5D, 8.5D, sample) || !Double.isFinite(sample.temperatureC())) {
                            throw new AssertionError("Invalid concurrent air read at cut " + cut);
                        }
                        if (!field.read(BlockPos.asLong(8, 0, 8), true, sample)
                                || !Double.isFinite(sample.temperatureC())) {
                            throw new AssertionError("Invalid concurrent material read at cut " + cut);
                        }
                        if ((cut & 63) == 0 && !field.snapshotAccepted(secA, snapshot)) {
                            throw new AssertionError("Invalid concurrent snapshot at cut " + cut);
                        }
                        if (System.nanoTime() > deadline) {
                            throw new AssertionError("Timed out waiting for worker at cut " + cut);
                        }
                        Thread.onSpinWait();
                    }
                    if (!field.commit()) {
                        throw new AssertionError("Failed to commit cut " + cut);
                    }
                    if (field.acceptedTick() != tick + 1L) {
                        throw new AssertionError("Non-monotonic acceptedTick at cut " + cut);
                    }
                    totalInjected += joules - step.deferred;
                    tick++;
                }
                double finalEnthalpy = field.totalEnthalpyJ();
                assertRelativeNear(initialEnthalpy + totalInjected, finalEnthalpy,
                        RELATIVE_CONSERVATION_TOLERANCE, "2000-cut real worker energy conservation");

                // Test mid-step close and cancel joule conservation.
                ConstantHeatStep abortedStep = new ConstantHeatStep(cuts + 1L, tick, tick + 1L, heatPos, 0, 5000.0D);
                if (!field.begin(abortedStep)) {
                    throw new AssertionError("Failed to begin abort-test step");
                }
                worker.submitStep();
                long closeStart = System.nanoTime();
                worker.close();
                long closeMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - closeStart);
                if (closeMs > 500L) {
                    throw new AssertionError("Non-blocking close exceeded 500 ms: " + closeMs + " ms");
                }
                if (!field.idle()) {
                    field.cancel();
                }
                if (!abortedStep.cancelled && !abortedStep.committed) {
                    throw new AssertionError("Aborted step was neither cancelled nor committed");
                }
            } finally {
                worker.close();
            }
        }
    }

    private static void checkWorkerResidencySummaryParity() {
        MaterialThermalLaw.Transition phaseMelt = new MaterialThermalLaw.Transition(1, -10.0D, 0.0D, 36000.0D);
        MaterialThermalLaw phaseLaw = new MaterialThermalLaw(360.0D, 0.0D, phaseMelt, null);
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.4D, 10.0D, MaterialThermalLaw.sensible(3000.0D)),
                new MaterialBoundaryRegistry.Profile(2, 0.5D, 10.0D, phaseLaw)));
        ThermalSignatureTable.Builder sigBuilder = ThermalSignatureTable.builder();
        int airSig = sigBuilder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int stoneSig = sigBuilder.intern(new ResolvedThermalSignature(0, 1, 1, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        int phaseSig = sigBuilder.intern(new ResolvedThermalSignature(0, 2, 2, 63, false, 2,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        ThermalSignatureTable signatures = sigBuilder.build();
        ThermalMemoryBudget budget = new ThermalMemoryBudget(64L * 1024L * 1024L);
        int[] captured = new int[4096];
        Arrays.fill(captured, airSig);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                captured[x | (z << 4)] = stoneSig;
            }
        }
        // Place a phase material in brick 15 (14, 0, 14) so phaseBrickMask is exercised independently of departure.
        int phaseLocal = 14 | (14 << 4);
        captured[phaseLocal] = phaseSig;
        long sec = SectionPos.asLong(0, 0, 0);
        long heatPos = BlockPos.asLong(6, 2, 6);
        long phasePos = BlockPos.asLong(14, 0, 14);
        long phaseBrickBit = 1L << 15;
        long boundaryBrickBit = 1L << 3;
        try (TiledThermalField field = new TiledThermalField(
                budget, signatures, materials, 1200.0D, 96.0D, 0.0D, 0.0D, 16, 0L, null)) {
            if (!field.admit(sec, captured, 0xFFFFL, -10.0D)) {
                throw new AssertionError("Failed to admit residency parity test section");
            }
            for (int cut = 1; cut <= 15; cut++) {
                ConstantHeatStep step = new ConstantHeatStep(cut, (cut - 1L) * 20L, cut * 20L, heatPos, 0, 20000.0D);
                if (!field.begin(step)) {
                    throw new AssertionError("Failed to begin cut " + cut);
                }
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (!field.advance(deadline)) {
                    if (System.nanoTime() > deadline) {
                        throw new AssertionError("Timed out advancing parity cut " + cut);
                    }
                }
                if (!field.commit()) {
                    throw new AssertionError("Failed to commit cut " + cut);
                }
            }
            // Place brick 15's air at natural and its phase cell mid-transition at 0 departure so phaseBrickMask is sole keeper.
            field.restoreIdleAirBricks(sec, phaseBrickBit, (brick, cell, naturalC) -> naturalC, false);
            int phaseGen = field.currentMaterialGeneration(phasePos);
            if (phaseGen <= 0 || !field.applyMaterialControl(
                    phasePos, phaseGen, 18000.0D, MaterialThermalLaw.HEATING, false, 0L)) {
                throw new AssertionError("Failed to place phase test cell mid-transition");
            }
            field.restoreIdleAirBricks(sec, boundaryBrickBit,
                    (brick, cell, naturalC) -> (cell & 3) == 0 ? naturalC + 0.45D : naturalC + 0.55D, false);
            ConstantHeatStep refreshStep = new ConstantHeatStep(16L, 300L, 301L, heatPos, 0, 0.0D);
            if (!field.begin(refreshStep)) {
                throw new AssertionError("Failed to begin summary refresh cut");
            }
            long refreshDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!field.advance(refreshDeadline)) {
                if (System.nanoTime() > refreshDeadline) {
                    throw new AssertionError("Timed out advancing summary refresh cut");
                }
            }
            if (!field.commit()) {
                throw new AssertionError("Failed to commit summary refresh cut");
            }
            if (!field.hasValidResidencySummary(sec)) {
                throw new AssertionError("Expected valid worker residency summary after commit");
            }
            if (!field.hasActivePhaseInBrick(sec, 15)) {
                throw new AssertionError("Expected brick 15 to remain phase-active after refresh cut");
            }
            TiledThermalField.ResidencyAnalysis summaryOut = new TiledThermalField.ResidencyAnalysis();
            TiledThermalField.ResidencyAnalysis directOut = new TiledThermalField.ResidencyAnalysis();
            double[] exactThresholds = {0.5D, 2.0D, 6.0D, 12.75D};
            for (double enterC : exactThresholds) {
                if (!field.analyzeSectionResidency(sec, enterC, 0.2D, summaryOut)
                        || !field.analyzeSectionResidencyDirect(sec, enterC, 0.2D, directOut)) {
                    throw new AssertionError("analyzeSectionResidency failed at enterC=" + enterC);
                }
                if (summaryOut.activeOrPhaseMask == 0L || (summaryOut.activeOrPhaseMask & phaseBrickBit) == 0L) {
                    throw new AssertionError("Expected non-zero activeOrPhaseMask including phase brick 15 at enterC="
                            + enterC + ", got=" + Long.toHexString(summaryOut.activeOrPhaseMask));
                }
                if (enterC <= 2.0D && summaryOut.expandBrickMask == 0L) {
                    throw new AssertionError("Expected non-zero expandBrickMask at enterC=" + enterC);
                }
                if (summaryOut.allocatedMask != directOut.allocatedMask
                        || summaryOut.activeOrPhaseMask != directOut.activeOrPhaseMask
                        || summaryOut.expandBrickMask != directOut.expandBrickMask) {
                    throw new AssertionError("Residency mask mismatch at enterC=" + enterC
                            + ": summary=(" + summaryOut.activeOrPhaseMask + "," + summaryOut.expandBrickMask
                            + "), direct=(" + directOut.activeOrPhaseMask + "," + directOut.expandBrickMask + ")");
                }
                for (int brick = 0; brick < 64; brick++) {
                    if (summaryOut.expandFaceMasks[brick] != directOut.expandFaceMasks[brick]) {
                        throw new AssertionError("Face mask mismatch at enterC=" + enterC + ", brick=" + brick
                                + ": summary=" + summaryOut.expandFaceMasks[brick]
                                + ", direct=" + directOut.expandFaceMasks[brick]);
                    }
                }
            }
            double[] fallbackThresholds = {0.49D, 0.53D, 12.8D, Math.nextUp(1.7D)};
            for (double enterC : fallbackThresholds) {
                boolean summaryOk = field.analyzeSectionResidency(sec, enterC, 0.2D, summaryOut);
                boolean directOk = field.analyzeSectionResidencyDirect(sec, enterC, 0.2D, directOut);
                if (!summaryOk || !directOk
                        || summaryOut.allocatedMask != directOut.allocatedMask
                        || summaryOut.activeOrPhaseMask != directOut.activeOrPhaseMask
                        || summaryOut.expandBrickMask != directOut.expandBrickMask
                        || !Arrays.equals(summaryOut.expandFaceMasks, directOut.expandFaceMasks)) {
                    throw new AssertionError("Non-exact threshold fallback mismatch at enterC=" + enterC);
                }
            }
            double summaryMax = field.sectionMaxDepartureC(sec);
            // Bump mutationRevision on brick 12 (cold corner) and verify fallback updates both max and masks.
            long coldCornerBit = 1L << 12;
            field.analyzeSectionResidency(sec, 6.0D, 0.2D, summaryOut);
            boolean coldCornerExpandedBefore = (summaryOut.expandBrickMask & coldCornerBit) != 0L;
            field.restoreIdleAirBricks(sec, coldCornerBit, (brick, cell, naturalC) -> naturalC + 25.0D, false);
            if (field.hasValidResidencySummary(sec)) {
                throw new AssertionError("Expected residency summary invalidation after main-thread mutation");
            }
            double fallbackMax = field.sectionMaxDepartureC(sec);
            if (!(fallbackMax >= 25.0D - 1e-6D && fallbackMax >= summaryMax)) {
                throw new AssertionError("Fallback sectionMaxDepartureC missed mutation: fallback=" + fallbackMax + ", before=" + summaryMax);
            }
            field.analyzeSectionResidency(sec, 6.0D, 0.2D, summaryOut);
            if (coldCornerExpandedBefore || (summaryOut.expandBrickMask & coldCornerBit) == 0L) {
                throw new AssertionError("Fallback residency analysis failed to reflect post-mutation heated brick");
            }
        }
    }

    private static void checkDirectionalWaitingAndVetoResidencyParity() {
        // 1. Kernel directional waiting + exact conservation + hysteresis.
        MaterialThermalLaw.Transition cooling = new MaterialThermalLaw.Transition(9, -10.0D, 162_000.0D, -66_000.0D);
        MaterialThermalLaw dirtLaw = new MaterialThermalLaw(6_600.0D, 228_000.0D, null, cooling);
        MaterialThermalLaw airLaw = MaterialThermalLaw.sensible(1_200.0D);
        ThermalExchangeKernel.MutableMaterialPairResult out = new ThermalExchangeKernel.MutableMaterialPairResult();

        double waitingH = cooling.targetEnthalpyJ();
        double coldAirH = airLaw.enthalpyAtTemperature(-20.0D);
        ThermalExchangeKernel.exchangeMaterialsInto(
                dirtLaw, waitingH, MaterialThermalLaw.COOLING, true,
                airLaw, coldAirH, MaterialThermalLaw.SENSIBLE, false,
                20.0D, 1.0D, out);
        assertNear(waitingH, out.firstJ(), 1e-12D, "Waiting cooling cell must not cool past targetEnthalpyJ");
        assertNear(coldAirH, out.secondJ(), 1e-12D, "Colder partner must not gain energy from clamped cell");
        if (!out.firstWaiting()) {
            throw new AssertionError("Clamped waiting cooling cell must remain waiting");
        }

        // Tiny warming perturbation (< 2% latent heat) stays waiting (hysteresis) while conserving exact energy.
        double slightlyWarmAirH = airLaw.enthalpyAtTemperature(-9.5D);
        double totalBeforeTiny = waitingH + slightlyWarmAirH;
        ThermalExchangeKernel.exchangeMaterialsInto(
                dirtLaw, waitingH, MaterialThermalLaw.COOLING, true,
                airLaw, slightlyWarmAirH, MaterialThermalLaw.SENSIBLE, false,
                2.0D, 0.5D, out);
        assertNear(totalBeforeTiny, out.firstJ() + out.secondJ(), 1e-9D, "Tiny retreat must conserve exact energy");
        if (!(out.firstJ() > waitingH)) {
            throw new AssertionError("Directional waiting must allow warming retreat: " + out.firstJ());
        }
        if (!out.firstWaiting()) {
            throw new AssertionError("Tiny warming retreat inside hysteresis band must preserve waiting state");
        }

        // Larger warming (> 2% latent heat) clears waiting while conserving exact energy.
        double hotAirH = airLaw.enthalpyAtTemperature(80.0D);
        double totalBeforeLarge = waitingH + hotAirH;
        ThermalExchangeKernel.exchangeMaterialsInto(
                dirtLaw, waitingH, MaterialThermalLaw.COOLING, true,
                airLaw, hotAirH, MaterialThermalLaw.SENSIBLE, false,
                200.0D, 1.0D, out);
        assertNear(totalBeforeLarge, out.firstJ() + out.secondJ(), 1e-9D, "Warming retreat must conserve exact energy");
        if (out.firstWaiting()) {
            throw new AssertionError("Substantial warming retreat must clear waiting state: progress="
                    + cooling.progress(out.firstJ()));
        }

        // 2. Field-level veto equilibrium residency parity + requestSequence stability under hysteresis.
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 0.5D, 10.0D, dirtLaw)));
        ThermalSignatureTable.Builder sigBuilder = ThermalSignatureTable.builder();
        int airSig = sigBuilder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int dirtSig = sigBuilder.intern(new ResolvedThermalSignature(0, 1, 77, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        ThermalSignatureTable signatures = sigBuilder.build();
        ThermalMemoryBudget budget = new ThermalMemoryBudget(64L * 1024L * 1024L);
        long sec = SectionPos.asLong(0, 0, 0);
        int[] captured = new int[4096];
        Arrays.fill(captured, airSig);
        captured[0] = dirtSig; // (0,0,0) = dirt in brick 0
        try (TiledThermalField field = new TiledThermalField(
                budget, signatures, materials, 1_200.0D, 1.0D, 0.0D, 0.0D, 8, 0L, null)) {
            if (!field.admit(sec, captured, 1L, -20.0D)) {
                throw new AssertionError("Failed to admit test tile");
            }
            long dirtPos = BlockPos.asLong(0, 0, 0);
            if (!field.forcePhaseIntent(dirtPos, 77, MaterialThermalLaw.COOLING)) {
                throw new AssertionError("Failed to arm cooling phase");
            }
            TiledThermalField.Sample sample = new TiledThermalField.Sample();
            if (!field.read(dirtPos, true, sample) || !sample.waiting() || sample.requestSequence() <= 0L) {
                throw new AssertionError("Armed cell must be waiting with positive requestSequence");
            }
            int gen = sample.materialGeneration();
            long initialSeq = sample.requestSequence();
            if (!field.setPhaseVetoed(dirtPos, gen, MaterialThermalLaw.COOLING, true)) {
                throw new AssertionError("setPhaseVetoed(true) must succeed on waiting cell");
            }
            // Step once with zero external input at -20 C ambient so worker summary builds with vetoed cell.
            ConstantHeatStep idleStep = new ConstantHeatStep(1L, 0L, 20L, BlockPos.asLong(1, 0, 0), 0, 0.0D);
            if (!field.begin(idleStep)) {
                throw new AssertionError("Failed to begin idle step");
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!field.advance(deadline)) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("Timed out advancing idle step");
                }
            }
            if (!field.commit()) {
                throw new AssertionError("Failed to commit idle step");
            }
            if (!field.hasValidResidencySummary(sec)) {
                throw new AssertionError("Expected valid worker residency summary after commit");
            }
            TiledThermalField.ResidencyAnalysis summaryOut = new TiledThermalField.ResidencyAnalysis();
            TiledThermalField.ResidencyAnalysis directOut = new TiledThermalField.ResidencyAnalysis();
            field.analyzeSectionResidency(sec, 0.5D, 0.25D, summaryOut);
            field.analyzeSectionResidencyDirect(sec, 0.5D, 0.25D, directOut);
            if (summaryOut.activeOrPhaseMask != 0L || directOut.activeOrPhaseMask != 0L) {
                throw new AssertionError("Equilibrium vetoed dirt at -20 C must not pin residency: summary="
                        + summaryOut.activeOrPhaseMask + ", direct=" + directOut.activeOrPhaseMask);
            }
            if (summaryOut.expandBrickMask != 0L || directOut.expandBrickMask != 0L) {
                throw new AssertionError("Equilibrium vetoed dirt must not expand residency");
            }
            if (field.sectionMaxDepartureC(sec) != 0.0D) {
                throw new AssertionError("Equilibrium vetoed dirt must report 0 departure: " + field.sectionMaxDepartureC(sec));
            }
            int[] collected = {0};
            field.collectCompletedPhaseRequests((pos, s, g, p, st, b, t, h, seq) -> collected[0]++);
            if (collected[0] != 0) {
                throw new AssertionError("Vetoed cell must be skipped by collectCompletedPhaseRequests");
            }
            // Tiny heat deposit (< 1% latent) preserves waiting + requestSequence.
            ConstantHeatStep tinyWarmWithGen = new ConstantHeatStep(2L, 20L, 40L, dirtPos, -1, 1_000.0D, gen);
            if (!field.begin(tinyWarmWithGen)) {
                throw new AssertionError("Failed to begin tiny warm step");
            }
            deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!field.advance(deadline)) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("Timed out advancing tiny warm step");
                }
            }
            field.commit();
            if (!field.read(dirtPos, true, sample) || !sample.waiting() || sample.requestSequence() != initialSeq) {
                throw new AssertionError("Tiny warm deposit must preserve waiting and requestSequence: waiting="
                        + sample.waiting() + ", seq=" + sample.requestSequence() + ", initial=" + initialSeq);
            }
            // Large heat deposit (> 5% latent) retreats out of waiting, clearing vetoed and requestSequence.
            ConstantHeatStep largeWarm = new ConstantHeatStep(3L, 40L, 60L, dirtPos, -1, 20_000.0D, gen);
            if (!field.begin(largeWarm)) {
                throw new AssertionError("Failed to begin large warm step");
            }
            deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!field.advance(deadline)) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("Timed out advancing large warm step");
                }
            }
            field.commit();
            if (!field.read(dirtPos, true, sample) || sample.waiting() || sample.vetoed() || sample.requestSequence() != 0L) {
                throw new AssertionError("Large warm deposit must clear waiting, vetoed, and requestSequence: waiting="
                        + sample.waiting() + ", vetoed=" + sample.vetoed() + ", seq=" + sample.requestSequence());
            }
            // Cold admission below freezing starts ambientPassive=true (no phantom departure or immediate waiting);
            // explicit cooling arming still sets waiting=true and clearSectionPhaseVetoes clears veto bits.
            long coldSec = SectionPos.asLong(1, 0, 0);
            if (!field.admit(coldSec, captured, 1L, -50.0D)) {
                throw new AssertionError("Failed to admit cold section");
            }
            long coldDirtPos = BlockPos.asLong(16, 0, 0);
            if (!field.read(coldDirtPos, true, sample) || sample.waiting() || !sample.ambientPassive()) {
                throw new AssertionError("Cold admission must initialize ambientPassive=true and waiting=false");
            }
            if (!field.forcePhaseIntent(coldDirtPos, 77, MaterialThermalLaw.COOLING)) {
                throw new AssertionError("Failed to arm cooling phase on cold dirt");
            }
            if (!field.read(coldDirtPos, true, sample) || !sample.waiting() || sample.ambientPassive()) {
                throw new AssertionError("Armed cold dirt must clear ambientPassive and set waiting=true");
            }
            int coldGen = sample.materialGeneration();
            if (!field.setPhaseVetoed(coldDirtPos, coldGen, MaterialThermalLaw.COOLING, true)) {
                throw new AssertionError("Failed to mark cold dirt vetoed");
            }
            if (!field.clearSectionPhaseVetoes(coldSec)) {
                throw new AssertionError("clearSectionPhaseVetoes must succeed on idle field");
            }
            if (!field.read(coldDirtPos, true, sample) || sample.vetoed()) {
                throw new AssertionError("clearSectionPhaseVetoes must clear veto bit on cold cell");
            }
        }
        // 3. Verify ThermalAnalyticFieldIndex.revision() bumps on real changes and stays steady on no-op upserts.
        ThermalAnalyticFieldIndex revIndex = new ThermalAnalyticFieldIndex();
        ResourceLocation revProvider = new ResourceLocation("frostedheart", "rev_test");
        ThermalFieldKey revKey = new ThermalFieldKey(revProvider, 1L, 0L, 0);
        long rev0 = revIndex.revision();
        revIndex.upsertSphere(revKey, 10, ThermalAnalyticField.CombineMode.FLOOR_FROM_NATURAL, 0.0D, 0.0D, 0.0D, 8.0D, 20.0D);
        long rev1 = revIndex.revision();
        revIndex.upsertSphere(revKey, 10, ThermalAnalyticField.CombineMode.FLOOR_FROM_NATURAL, 0.0D, 0.0D, 0.0D, 8.0D, 20.0D);
        long rev2 = revIndex.revision();
        revIndex.remove(revKey);
        long rev3 = revIndex.revision();
        if (!(rev1 > rev0 && rev2 == rev1 && rev3 > rev2)) {
            throw new AssertionError("Analytic field revision must bump only on real changes: "
                    + rev0 + " -> " + rev1 + " -> " + rev2 + " -> " + rev3);
        }
    }

    private static final class ConstantHeatStep implements ThermalHeatStep {
        private final long sequence;
        private final long fromTick;
        private final long toTick;
        private final long position;
        private final int face;
        private final double joules;
        private final int generation;
        double deferred;
        boolean committed;
        boolean cancelled;

        ConstantHeatStep(long sequence, long fromTick, long toTick, long position, int face, double joules) {
            this(sequence, fromTick, toTick, position, face, joules, 0);
        }

        ConstantHeatStep(long sequence, long fromTick, long toTick, long position, int face, double joules, int generation) {
            this.sequence = sequence;
            this.fromTick = fromTick;
            this.toTick = toTick;
            this.position = position;
            this.face = face;
            this.joules = joules;
            this.generation = generation;
        }

        @Override public long sequence() { return sequence; }
        @Override public long fromTick() { return fromTick; }
        @Override public long toTick() { return toTick; }
        @Override public int size() { return joules == 0.0D ? 0 : 1; }
        @Override public long position(int slot) { return position; }
        @Override public int materialGeneration(int slot) { return generation; }
        @Override public int face(int slot) { return face; }
        @Override public double joules(int slot) { return joules; }
        @Override public double pendingJoules(int slot) { return 0.0D; }
        @Override public void defer(int slot, double amount) { deferred += amount; }
        @Override public void commit() { committed = true; }
        @Override public void cancel() { cancelled = true; }
    }

    private static void checkDormantMidTransitionClassifier() {
        MaterialThermalLaw stoneLaw = MaterialThermalLaw.sensible(5_400.0D);
        if (DormantThermalCooling.isMidTransition(stoneLaw, stoneLaw.enthalpyAtTemperature(20.0D), MaterialThermalLaw.SENSIBLE)) {
            throw new AssertionError("Pure sensible law must never be classified as mid-transition");
        }
        if (DormantThermalCooling.isMidTransition(null, 0.0D, MaterialThermalLaw.SENSIBLE)) {
            throw new AssertionError("Null law must not be classified as mid-transition");
        }
        MaterialThermalLaw.Transition cooling = new MaterialThermalLaw.Transition(101, -10.0D, -66_000.0D, -266_000.0D);
        MaterialThermalLaw.Transition heating = new MaterialThermalLaw.Transition(102, 100.0D, 660_000.0D, 860_000.0D);
        MaterialThermalLaw dirtLaw = new MaterialThermalLaw(6_600.0D, 0.0D, heating, cooling);
        if (DormantThermalCooling.isMidTransition(dirtLaw, dirtLaw.enthalpyAtTemperature(20.0D), MaterialThermalLaw.SENSIBLE)) {
            throw new AssertionError("Warm sensible dirt must not be classified as mid-transition");
        }
        if (DormantThermalCooling.isMidTransition(dirtLaw, cooling.sourceEnthalpyJ(), MaterialThermalLaw.SENSIBLE)) {
            throw new AssertionError("Threshold dirt at cooling progress=0 (SENSIBLE) must not be classified as mid-transition");
        }
        if (DormantThermalCooling.isMidTransition(dirtLaw, cooling.sourceEnthalpyJ(), MaterialThermalLaw.COOLING)) {
            throw new AssertionError("Threshold dirt at cooling progress=0 (COOLING) must not be classified as mid-transition");
        }
        if (DormantThermalCooling.isMidTransition(dirtLaw, heating.sourceEnthalpyJ(), MaterialThermalLaw.SENSIBLE)) {
            throw new AssertionError("Threshold dirt at heating progress=0 (SENSIBLE) must not be classified as mid-transition");
        }
        if (DormantThermalCooling.isMidTransition(dirtLaw, heating.sourceEnthalpyJ(), MaterialThermalLaw.HEATING)) {
            throw new AssertionError("Threshold dirt at heating progress=0 (HEATING) must not be classified as mid-transition");
        }
        if (!DormantThermalCooling.isMidTransition(dirtLaw, -166_000.0D, MaterialThermalLaw.COOLING)) {
            throw new AssertionError("Half-frozen dirt (cooling progress=0.5) must be classified as mid-transition");
        }
        if (!DormantThermalCooling.isMidTransition(dirtLaw, cooling.targetEnthalpyJ(), MaterialThermalLaw.COOLING)) {
            throw new AssertionError("Completed/waiting dirt (cooling progress=1.0) must be classified as mid-transition");
        }
        if (!DormantThermalCooling.isMidTransition(dirtLaw, 760_000.0D, MaterialThermalLaw.HEATING)) {
            throw new AssertionError("Half-heated dual-edge law (heating progress=0.5) must be classified as mid-transition");
        }
        if (!DormantThermalCooling.isMidTransition(dirtLaw, heating.targetEnthalpyJ(), MaterialThermalLaw.HEATING)) {
            throw new AssertionError("Completed heating transition (progress=1.0) must be classified as mid-transition");
        }
        if (!DormantThermalCooling.isMidTransition(dirtLaw, -100_000.0D, MaterialThermalLaw.SENSIBLE)) {
            throw new AssertionError("SENSIBLE checkpoint past cooling threshold must promote to mid-transition");
        }
        if (!DormantThermalCooling.isMidTransition(dirtLaw, 700_000.0D, MaterialThermalLaw.SENSIBLE)) {
            throw new AssertionError("SENSIBLE checkpoint past heating threshold must promote to mid-transition");
        }
        if (DormantThermalCooling.isMidTransition(dirtLaw, Double.NaN, MaterialThermalLaw.COOLING)
                || DormantThermalCooling.isMidTransition(dirtLaw, Double.POSITIVE_INFINITY, MaterialThermalLaw.HEATING)
                || DormantThermalCooling.isMidTransition(dirtLaw, Double.NEGATIVE_INFINITY, MaterialThermalLaw.COOLING)) {
            throw new AssertionError("Non-finite enthalpy must not be classified as mid-transition");
        }

        // Two-rate DormantThermalCooling.project continuity and path-independence checks.
        double sensibleRate = DormantThermalCooling.rate(1_800.0D);
        double phaseRate = DormantThermalCooling.rate(30.0D);
        long t0 = 0L;
        long t30s = 600L;
        double sensibleFrac30s = DormantThermalCooling.fraction(t0, t30s, sensibleRate);

        // Zero-progress threshold dirt cooling toward -20 C must immediately use phaseRate on the plateau (continuous with progress > 0).
        MaterialSample atBoundary = new MaterialSample();
        atBoundary.setStored(cooling.sourceEnthalpyJ(), dirtLaw, MaterialThermalLaw.COOLING, t0);
        DormantThermalCooling.project(atBoundary, t30s, -20.0D, sensibleRate, phaseRate, sensibleFrac30s);

        MaterialSample justInside = new MaterialSample();
        justInside.setStored(cooling.sourceEnthalpyJ() - 1.0D, dirtLaw, MaterialThermalLaw.COOLING, t0);
        DormantThermalCooling.project(justInside, t30s, -20.0D, sensibleRate, phaseRate, sensibleFrac30s);

        MaterialSample purePhase = new MaterialSample();
        purePhase.setStored(cooling.sourceEnthalpyJ(), dirtLaw, MaterialThermalLaw.COOLING, t0);
        DormantThermalCooling.project(purePhase, t30s, -20.0D, phaseRate);

        assertNear(purePhase.enthalpyJ(), atBoundary.enthalpyJ(), 1e-6D,
                "Zero-progress plateau traversal must use phaseRate");
        assertNear(atBoundary.enthalpyJ() - 1.0D, justInside.enthalpyJ(), 1e-6D,
                "Plateau projection must be continuous across progress=0 boundary");

        // Warm dirt (+20 C) cooling in -20 C over 3660 s reaches -10 C at 3600 s then spends 60 s partially inside the 30 s plateau.
        long t3660s = 73_200L;
        MaterialSample oneShot = new MaterialSample();
        oneShot.setStored(dirtLaw.enthalpyAtTemperature(20.0D), dirtLaw, MaterialThermalLaw.SENSIBLE, t0);
        DormantThermalCooling.project(oneShot, t3660s, -20.0D, sensibleRate, phaseRate,
                DormantThermalCooling.fraction(t0, t3660s, sensibleRate));

        MaterialSample incremental = new MaterialSample();
        incremental.setStored(dirtLaw.enthalpyAtTemperature(20.0D), dirtLaw, MaterialThermalLaw.SENSIBLE, t0);
        for (long stepTick = 600L; stepTick <= t3660s; stepTick += 600L) {
            DormantThermalCooling.project(incremental, stepTick, -20.0D, sensibleRate, phaseRate,
                    DormantThermalCooling.fraction(incremental.sampleTick(), stepTick, sensibleRate));
        }
        assertNear(oneShot.enthalpyJ(), incremental.enthalpyJ(), 1e-3D,
                "Two-rate projection crossing threshold must be path-independent across loaded vs unloaded intervals");
        if (oneShot.enthalpyJ() >= cooling.sourceEnthalpyJ() - 1_000.0D
                || oneShot.enthalpyJ() <= cooling.targetEnthalpyJ() + 1_000.0D) {
            throw new AssertionError("Warm dirt over 3660 s in -20 C must sit strictly inside the freezing plateau: H="
                    + oneShot.enthalpyJ());
        }

        // Mid-transition dirt (progress=0.5) retreating in +20 C spring: plateau at 30 s, then sensible leg at 1800 s.
        long t600s = 12_000L;
        MaterialSample retreatOneShot = new MaterialSample();
        retreatOneShot.setStored(-166_000.0D, dirtLaw, MaterialThermalLaw.COOLING, t0);
        DormantThermalCooling.project(retreatOneShot, t600s, 20.0D, sensibleRate, phaseRate,
                DormantThermalCooling.fraction(t0, t600s, sensibleRate));

        MaterialSample retreatIncremental = new MaterialSample();
        retreatIncremental.setStored(-166_000.0D, dirtLaw, MaterialThermalLaw.COOLING, t0);
        for (long stepTick = 200L; stepTick <= t600s; stepTick += 200L) {
            DormantThermalCooling.project(retreatIncremental, stepTick, 20.0D, sensibleRate, phaseRate,
                    DormantThermalCooling.fraction(retreatIncremental.sampleTick(), stepTick, sensibleRate));
        }
        assertNear(retreatOneShot.enthalpyJ(), retreatIncremental.enthalpyJ(), 1e-3D,
                "Two-rate retreat off plateau into sensible leg must be path-independent");
        if (retreatOneShot.temperatureC() <= -10.0D || retreatOneShot.temperatureC() >= 5.0D) {
            throw new AssertionError("Retreating dirt should clear plateau at 30 s then warm slowly at 1800 s: T="
                    + retreatOneShot.temperatureC());
        }
    }

    private static void checkTier4SolidTargetInspectionAndNonDeferrableStep() {
        MaterialThermalLaw stoneLaw = MaterialThermalLaw.sensible(5_400.0D);
        MaterialThermalLaw.Transition snowMelt = new MaterialThermalLaw.Transition(
                10, 0.0D, 0.0D, 4_500.0D);
        MaterialThermalLaw snowLaw = new MaterialThermalLaw(90.0D, 0.0D, snowMelt, null);
        MaterialThermalLaw.Transition thinIceMelt = new MaterialThermalLaw.Transition(
                11, 0.0D, 1_520_000.0D, 1_889_200.0D);
        MaterialThermalLaw.Transition thinIceFreeze = new MaterialThermalLaw.Transition(
                12, -20.0D, 1_412_000.0D, 997_200.0D);
        MaterialThermalLaw thinIceLaw = new MaterialThermalLaw(5_400.0D, 1_520_000.0D, thinIceMelt, thinIceFreeze);

        ThermalSignatureTable.Builder sigBuilder = ThermalSignatureTable.builder();
        int airSig = sigBuilder.intern(new ResolvedThermalSignature(100, 0));
        int stoneSig = sigBuilder.intern(new ResolvedThermalSignature(0, 1, 101, 63, false, 1));
        int snowSig = sigBuilder.intern(new ResolvedThermalSignature(0, 2, 102, 63, false, 2));
        int thinIceSig = sigBuilder.intern(new ResolvedThermalSignature(0, 3, 103, 63, false, 3));
        ThermalSignatureTable signatures = sigBuilder.build();
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.4D, 10.0D, stoneLaw),
                new MaterialBoundaryRegistry.Profile(2, 0.3D, 2.0D, snowLaw),
                new MaterialBoundaryRegistry.Profile(3, 1.0D, 5.0D, thinIceLaw)));

        ThermalMemoryBudget budget = new ThermalMemoryBudget(64L * 1024L * 1024L);
        long sec = SectionPos.asLong(0, 0, 0);
        int[] captured = new int[4096];
        Arrays.fill(captured, airSig);
        captured[0] = stoneSig;   // (0,0,0) stone
        captured[1] = snowSig;    // (1,0,0) cold sensible snow
        captured[2] = snowSig;    // (2,0,0) waiting HEATING snow
        captured[3] = snowSig;    // (3,0,0) mid-plateau HEATING snow
        captured[4] = thinIceSig; // (4,0,0) waiting COOLING thin_ice

        try (TiledThermalField field = new TiledThermalField(
                budget, signatures, materials, 1_200.0D, 1.0D, 0.0D, 0.0D, 8, 0L, null)) {
            if (!field.admit(sec, captured, 3L, -10.0D)) {
                throw new AssertionError("Failed to admit Tier-4 test tile");
            }
            long stonePos = BlockPos.asLong(0, 0, 0);
            long coldSnowPos = BlockPos.asLong(1, 0, 0);
            long waitingHeatSnowPos = BlockPos.asLong(2, 0, 0);
            long plateauSnowPos = BlockPos.asLong(3, 0, 0);
            long waitingCoolIcePos = BlockPos.asLong(4, 0, 0);
            long airPos = BlockPos.asLong(5, 0, 0);
            long unloadedPos = BlockPos.asLong(32, 0, 0);

            if (!field.forcePhaseIntent(waitingHeatSnowPos, 102, MaterialThermalLaw.HEATING)) {
                throw new AssertionError("Failed to arm heating phase on snow");
            }
            if (!field.restoreIdleMaterialCell(plateauSnowPos, 102, 4_480.0D, MaterialThermalLaw.HEATING)) {
                throw new AssertionError("Failed to place snow near top of heating plateau");
            }
            if (!field.forcePhaseIntent(waitingCoolIcePos, 103, MaterialThermalLaw.COOLING)) {
                throw new AssertionError("Failed to arm cooling phase on thin_ice");
            }

            long[] positions = {stonePos, coldSnowPos, waitingHeatSnowPos, plateauSnowPos, waitingCoolIcePos, airPos, unloadedPos};
            int[] gens = new int[positions.length];
            int[] stateIds = new int[positions.length];
            double[] headroom = new double[positions.length];
            field.inspectSolidHeatTargets(positions, positions.length, 300.0D, gens, stateIds, headroom);

            if (gens[0] <= 0 || stateIds[0] != 101) {
                throw new AssertionError("Stone must be eligible for Tier-4 spill: gen=" + gens[0] + ", state=" + stateIds[0]);
            }
            assertNear(5_400.0D * 310.0D, headroom[0], 1e-6D, "Stone headroom from -10 C to 300 C ceiling");
            if (gens[1] <= 0 || stateIds[1] != 102) {
                throw new AssertionError("Cold sensible snow must be eligible for Tier-4 melt spill");
            }
            assertNear(90.0D * 10.0D + 4_500.0D, headroom[1], 1e-6D, "Cold sensible snow finite headroom up to melt target");
            if (gens[2] >= 0 || headroom[2] != 0.0D) {
                throw new AssertionError("Waiting heating snow must be skipped: gen=" + gens[2] + ", headroom=" + headroom[2]);
            }
            if (gens[3] <= 0 || !Double.isInfinite(headroom[3]) || headroom[3] <= 0.0D) {
                throw new AssertionError("In-plateau melting snow must get uncapped positive headroom to avoid Zeno stall: gen="
                        + gens[3] + ", headroom=" + headroom[3]);
            }
            if (gens[4] >= 0 || headroom[4] != 0.0D) {
                throw new AssertionError("Waiting cooling thin_ice must be skipped: gen=" + gens[4] + ", headroom=" + headroom[4]);
            }
            if (gens[5] >= 0 || headroom[5] != 0.0D) {
                throw new AssertionError("Air cell must not be returned as solid Tier-4 target");
            }
            if (gens[6] >= 0 || headroom[6] != 0.0D) {
                throw new AssertionError("Unloaded cell must not be returned as solid Tier-4 target");
            }

            // Verify zero-dt non-deferrable ThermalHeatStep rejects exact overflow (4,600 J) + unloaded (500 J) = 5,100 J
            // into externalEnergyJ/rejectedInputJ and never calls defer().
            double[] deferred = {0.0D};
            double injectedJ = 10_000.0D; // Cold snow headroom is exactly 90*10 + 4,500 = 5,400 J -> 4,600 J overflow.
            double externalBefore = field.externalEnergyJ();
            double rejectedBefore = field.rejectedInputJ();
            ThermalHeatStep nonDeferStep = new ThermalHeatStep() {
                @Override public long sequence() { return 1L; }
                @Override public long fromTick() { return 0L; }
                @Override public long toTick() { return 0L; }
                @Override public int size() { return 2; }
                @Override public long position(int slot) { return slot == 0 ? coldSnowPos : unloadedPos; }
                @Override public int materialGeneration(int slot) { return slot == 0 ? gens[1] : 1; }
                @Override public int face(int slot) { return -1; }
                @Override public double joules(int slot) { return slot == 0 ? injectedJ : 500.0D; }
                @Override public double pendingJoules(int slot) { return 0.0D; }
                @Override public boolean deferrable(int slot) { return false; }
                @Override public void defer(int slot, double amount) { deferred[0] += amount; }
                @Override public void commit() {}
                @Override public void cancel() {}
            };
            if (!field.begin(nonDeferStep)) {
                throw new AssertionError("Failed to begin non-deferrable step");
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!field.advance(deadline)) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("Timed out advancing non-deferrable step");
                }
            }
            if (!field.commit()) {
                throw new AssertionError("Failed to commit non-deferrable step");
            }
            if (deferred[0] != 0.0D) {
                throw new AssertionError("Non-deferrable Tier-4 step must never call defer(): deferred=" + deferred[0]);
            }
            double rejectedDelta = field.rejectedInputJ() - rejectedBefore;
            double externalDelta = field.externalEnergyJ() - externalBefore;
            assertNear(5_100.0D, rejectedDelta, 1e-6D,
                    "Exact non-deferrable overflow (4,600 J) + unloaded (500 J) rejectedInputJ");
            assertRelativeNear(rejectedDelta, externalDelta, 1e-12D,
                    "In isolated field, rejected non-deferrable energy must match externalEnergyJ delta");

            // After heating stone to >= 300 C, headroom must drop to 0.
            if (!field.restoreIdleMaterialCell(stonePos, 101, stoneLaw.enthalpyAtTemperature(305.0D), MaterialThermalLaw.SENSIBLE)) {
                throw new AssertionError("Failed to set stone above ceiling");
            }
            field.inspectSolidHeatTargets(new long[]{stonePos}, 1, 300.0D, gens, stateIds, headroom);
            if (gens[0] >= 0 || headroom[0] != 0.0D) {
                throw new AssertionError("Stone above 300 C ceiling must have zero headroom: gen=" + gens[0] + ", headroom=" + headroom[0]);
            }
        }
    }

    private static void checkRadiantSurfaceCacheAndNearFieldKernel() {
        double fluxAt2 = RadiationService.nearFieldHemisphereFlux(1_600.0D, 1.0D, 4.0D);
        double expectedAt2 = 1_600.0D / (2.0D * Math.PI * 4.5D);
        assertRelativeNear(expectedAt2, fluxAt2, 1e-12D, "Near-field hemisphere flux at d=2");
        double fluxAt0 = RadiationService.nearFieldHemisphereFlux(1_600.0D, 1.0D, 0.0D);
        assertFinite(fluxAt0, "Near-field flux at d=0");
        double fluxAt4 = RadiationService.nearFieldHemisphereFlux(1_600.0D, 1.0D, 16.0D);
        if (!(fluxAt0 > fluxAt2 && fluxAt2 > fluxAt4 && fluxAt4 > 0.0D)) {
            throw new AssertionError("Near-field flux must decrease monotonically with distance");
        }

        // 1. Sealed 5x5x5 box: sum(weights) must be <= 1.0 and capped at MAX_TARGETS_PER_SOURCE.
        RadiantSurfaceCache.VoxelSampler sealedRoom = new RadiantSurfaceCache.VoxelSampler() {
            @Override
            public boolean isMaterial(int x, int y, int z) {
                return Math.abs(x) >= 2 || Math.abs(z) >= 2 || y <= 0 || y >= 4;
            }

            @Override
            public byte occlusionMode(int x, int y, int z) {
                return isMaterial(x, y, z)
                        ? MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE
                        : MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT;
            }

            @Override
            public double bottomHeight(int x, int y, int z) {
                return 0.0D;
            }

            @Override
            public double topHeight(int x, int y, int z) {
                return 1.0D;
            }
        };
        RadiantSurfaceCache.SurfaceEntry roomEntry = RadiantSurfaceCache.buildStandalone(
                0, 1, 0, 0.5D, 1.75D, 0.5D, sealedRoom);
        if (roomEntry.targetPositions.length == 0
                || roomEntry.targetPositions.length > RadiantSurfaceCache.MAX_TARGETS_PER_SOURCE) {
            throw new AssertionError("Sealed room target count out of bounds: " + roomEntry.targetPositions.length);
        }
        double roomWeightSum = 0.0D;
        for (int i = 0; i < roomEntry.targetWeights.length; i++) {
            roomWeightSum += roomEntry.targetWeights[i];
        }
        if (Math.abs(roomWeightSum - 1.0D) > 1.0e-4D) {
            throw new AssertionError("Sealed room post-cap normalized weight sum must equal 1.0: " + roomWeightSum);
        }

        // 2. Open ground with flush campfire, snow at d=1/d=2/diagonal, opaque wall, and tall grass.
        RadiantSurfaceCache.VoxelSampler outdoorSnow = new RadiantSurfaceCache.VoxelSampler() {
            private boolean isSnow(int x, int y, int z) {
                if (y != 1) {
                    return false;
                }
                return (x == 1 && z == 0)
                        || (x == 2 && z == 0)
                        || (x == 1 && z == 1)
                        || (x == -2 && z == 0)
                        || (x == 0 && z == 2);
            }

            private boolean isWall(int x, int y, int z) {
                return x == -1 && (y == 1 || y == 2) && Math.abs(z) <= 1;
            }

            @Override
            public boolean isMaterial(int x, int y, int z) {
                return y <= 0 || isSnow(x, y, z) || isWall(x, y, z);
            }

            @Override
            public byte occlusionMode(int x, int y, int z) {
                if (y <= 0 || isWall(x, y, z)) {
                    return MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE;
                }
                if (isSnow(x, y, z)) {
                    return MinecraftRadiationOcclusion.OCCLUSION_BOTTOM_HALF;
                }
                return MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT;
            }

            @Override
            public double bottomHeight(int x, int y, int z) {
                return 0.0D;
            }

            @Override
            public double topHeight(int x, int y, int z) {
                return isSnow(x, y, z) ? 0.5D : 1.0D;
            }
        };
        RadiantSurfaceCache.SurfaceEntry outdoorEntry = RadiantSurfaceCache.buildStandalone(
                0, 1, 0, 0.5D, 1.75D, 0.5D, outdoorSnow);
        double wNear = findTargetWeight(outdoorEntry, BlockPos.asLong(1, 1, 0));
        double wDiag = findTargetWeight(outdoorEntry, BlockPos.asLong(1, 1, 1));
        double wFar = findTargetWeight(outdoorEntry, BlockPos.asLong(2, 1, 0));
        double wBehindWall = findTargetWeight(outdoorEntry, BlockPos.asLong(-2, 1, 0));
        double wBehindGrass = findTargetWeight(outdoorEntry, BlockPos.asLong(0, 1, 2));
        if (!(wNear > wDiag && wDiag > wFar && wFar > 0.0D)) {
            throw new AssertionError("Outdoor snow weights must order d=1 > diag > d=2 > 0: near="
                    + wNear + ", diag=" + wDiag + ", far=" + wFar);
        }
        if (wBehindWall != 0.0D) {
            throw new AssertionError("Opaque wall must occlude snow behind it: weight=" + wBehindWall);
        }
        if (!(wBehindGrass > 0.0D)) {
            throw new AssertionError("Transparent tall grass must not occlude snow behind it: weight=" + wBehindGrass);
        }
        double outdoorSum = 0.0D;
        for (int i = 0; i < outdoorEntry.targetWeights.length; i++) {
            outdoorSum += outdoorEntry.targetWeights[i];
        }
        if (outdoorSum > 1.0001D) {
            throw new AssertionError("Outdoor weight sum must never exceed 1.0: " + outdoorSum);
        }

        // 3. Raised campfire above snow hits snow directly beneath and adjacent.
        RadiantSurfaceCache.SurfaceEntry raisedEntry = RadiantSurfaceCache.buildStandalone(
                0, 2, 0, 0.5D, 2.75D, 0.5D, outdoorSnow);
        if (!(findTargetWeight(raisedEntry, BlockPos.asLong(1, 1, 0)) > 0.0D)) {
            throw new AssertionError("Raised campfire must radiate onto snow at (1, 1, 0)");
        }

        // 4. Open-air campfire with single distant block must not scale up sky losses.
        RadiantSurfaceCache.VoxelSampler openSky = new RadiantSurfaceCache.VoxelSampler() {
            @Override
            public boolean isMaterial(int x, int y, int z) {
                return x == 4 && y == 1 && z == 0;
            }

            @Override
            public byte occlusionMode(int x, int y, int z) {
                return isMaterial(x, y, z)
                        ? MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE
                        : MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT;
            }

            @Override
            public double bottomHeight(int x, int y, int z) {
                return 0.0D;
            }

            @Override
            public double topHeight(int x, int y, int z) {
                return 1.0D;
            }
        };
        RadiantSurfaceCache.SurfaceEntry skyEntry = RadiantSurfaceCache.buildStandalone(
                0, 1, 0, 0.5D, 1.75D, 0.5D, openSky);
        double skySum = 0.0D;
        for (int i = 0; i < skyEntry.targetWeights.length; i++) {
            skySum += skyEntry.targetWeights[i];
        }
        if (!(skySum > 0.0D && skySum < 0.05D)) {
            throw new AssertionError("Single distant block must keep small unscaled weight: " + skySum);
        }

        // 5. Flat thin-snow field (layers=1, OCCLUSION_TRANSPARENT, topHeight=0.125):
        // snow must completely shield the solid ground directly beneath it (zero double-counting).
        RadiantSurfaceCache.VoxelSampler flatThinSnow = new RadiantSurfaceCache.VoxelSampler() {
            private boolean isThinSnow(int x, int y, int z) {
                return y == 1 && !(x == 0 && z == 0);
            }

            @Override
            public boolean isMaterial(int x, int y, int z) {
                return y <= 0 || isThinSnow(x, y, z);
            }

            @Override
            public byte occlusionMode(int x, int y, int z) {
                if (y <= 0) {
                    return MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE;
                }
                return MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT;
            }

            @Override
            public double bottomHeight(int x, int y, int z) {
                return 0.0D;
            }

            @Override
            public double topHeight(int x, int y, int z) {
                return isThinSnow(x, y, z) ? 0.125D : 1.0D;
            }
        };
        RadiantSurfaceCache.SurfaceEntry thinSnowEntry = RadiantSurfaceCache.buildStandalone(
                0, 1, 0, 0.5D, 1.75D, 0.5D, flatThinSnow);
        if (!(findTargetWeight(thinSnowEntry, BlockPos.asLong(1, 1, 0)) > 0.0D)) {
            throw new AssertionError("Thin snow at (1, 1, 0) must receive radiant weight");
        }
        for (int gz = -RadiantSurfaceCache.HORIZONTAL_RADIUS; gz <= RadiantSurfaceCache.HORIZONTAL_RADIUS; gz++) {
            for (int gx = -RadiantSurfaceCache.HORIZONTAL_RADIUS; gx <= RadiantSurfaceCache.HORIZONTAL_RADIUS; gx++) {
                double groundWeight = findTargetWeight(thinSnowEntry, BlockPos.asLong(gx, 0, gz));
                if (groundWeight != 0.0D) {
                    throw new AssertionError("Ground beneath thin snow must not be double-counted at ("
                            + gx + ", 0, " + gz + "): weight=" + groundWeight);
                }
            }
        }

        // 5b. Grazing ray across thin snow at (1, 1, 0) toward bare ground at (2, 0, 0):
        // ray exits (1, 1, 0) at y = 1.1875, so 1-layer snow (0.125) clears while 2-layer snow (0.25) blocks it.
        RadiantSurfaceCache.VoxelSampler oneLayerGrazing = new RadiantSurfaceCache.VoxelSampler() {
            @Override
            public boolean isMaterial(int x, int y, int z) {
                return y <= 0 || (x == 1 && y == 1 && z == 0);
            }

            @Override
            public byte occlusionMode(int x, int y, int z) {
                return y <= 0
                        ? MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE
                        : MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT;
            }

            @Override
            public double bottomHeight(int x, int y, int z) {
                return 0.0D;
            }

            @Override
            public double topHeight(int x, int y, int z) {
                return (x == 1 && y == 1 && z == 0) ? 0.125D : 1.0D;
            }
        };
        RadiantSurfaceCache.VoxelSampler twoLayerGrazing = new RadiantSurfaceCache.VoxelSampler() {
            @Override
            public boolean isMaterial(int x, int y, int z) {
                return y <= 0 || (x == 1 && y == 1 && z == 0);
            }

            @Override
            public byte occlusionMode(int x, int y, int z) {
                return y <= 0
                        ? MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE
                        : MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT;
            }

            @Override
            public double bottomHeight(int x, int y, int z) {
                return 0.0D;
            }

            @Override
            public double topHeight(int x, int y, int z) {
                return (x == 1 && y == 1 && z == 0) ? 0.25D : 1.0D;
            }
        };
        RadiantSurfaceCache.SurfaceEntry oneLayerEntry = RadiantSurfaceCache.buildStandalone(
                0, 1, 0, 0.5D, 1.75D, 0.5D, oneLayerGrazing);
        RadiantSurfaceCache.SurfaceEntry twoLayerEntry = RadiantSurfaceCache.buildStandalone(
                0, 1, 0, 0.5D, 1.75D, 0.5D, twoLayerGrazing);
        if (!(findTargetWeight(oneLayerEntry, BlockPos.asLong(2, 0, 0)) > 0.0D)) {
            throw new AssertionError("Ray clearing 1-layer snow topHeight must reach bare ground at (2, 0, 0)");
        }
        if (findTargetWeight(twoLayerEntry, BlockPos.asLong(2, 0, 0)) != 0.0D) {
            throw new AssertionError("Ray dipping below 2-layer snow topHeight must be occluded from (2, 0, 0)");
        }

        // 6. seedBrickWeights change detection with identical seedBrickCoords + ty +- 1 watched bricks.
        RadiantSurfaceCache.VoxelSampler twoBlocksSameBrick = new RadiantSurfaceCache.VoxelSampler() {
            @Override
            public boolean isMaterial(int x, int y, int z) {
                return y == 1 && x == 1 && (z == 0 || z == 1);
            }

            @Override
            public byte occlusionMode(int x, int y, int z) {
                return isMaterial(x, y, z)
                        ? MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE
                        : MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT;
            }

            @Override
            public double bottomHeight(int x, int y, int z) {
                return 0.0D;
            }

            @Override
            public double topHeight(int x, int y, int z) {
                return 1.0D;
            }
        };
        RadiantSurfaceCache.VoxelSampler oneBlockSameBrick = new RadiantSurfaceCache.VoxelSampler() {
            @Override
            public boolean isMaterial(int x, int y, int z) {
                return y == 1 && z == 0 && x == 1;
            }

            @Override
            public byte occlusionMode(int x, int y, int z) {
                return isMaterial(x, y, z)
                        ? MinecraftRadiationOcclusion.OCCLUSION_FULL_OPAQUE
                        : MinecraftRadiationOcclusion.OCCLUSION_TRANSPARENT;
            }

            @Override
            public double bottomHeight(int x, int y, int z) {
                return 0.0D;
            }

            @Override
            public double topHeight(int x, int y, int z) {
                return 1.0D;
            }
        };
        RadiantSurfaceCache.SurfaceEntry seedWatchEntry = RadiantSurfaceCache.buildStandalone(
                0, 1, 0, 0.5D, 1.75D, 0.5D, twoBlocksSameBrick);
        long[] coordsBefore = seedWatchEntry.seedBrickCoords.clone();
        boolean changedOnWeightShift = RadiantSurfaceCache.rebuildStandalone(seedWatchEntry, oneBlockSameBrick);
        if (!java.util.Arrays.equals(coordsBefore, seedWatchEntry.seedBrickCoords)) {
            throw new AssertionError("Test fixture must keep identical seedBrickCoords across rebuild");
        }
        if (!changedOnWeightShift) {
            throw new AssertionError("rebuildStandalone must report seedsChanged when seedBrickWeights change");
        }
        if (RadiantSurfaceCache.rebuildStandalone(seedWatchEntry, oneBlockSameBrick)) {
            throw new AssertionError("Identical rebuildStandalone must report seedsChanged == false");
        }
        long[] lowerWatched = RadiantSurfaceCache.watchedBricksForSource(0, 6, 0);
        boolean foundLowerNeighborBrick = false;
        long expectedLowerBrick = BlockPos.asLong(0, 0, 0);
        for (int i = 0; i < lowerWatched.length; i++) {
            if (lowerWatched[i] == expectedLowerBrick) {
                foundLowerNeighborBrick = true;
                break;
            }
        }
        if (!foundLowerNeighborBrick) {
            throw new AssertionError("watchedBricksForSource must include ty - 1 neighbor brick below scan AABB");
        }
        long[] upperWatched = RadiantSurfaceCache.watchedBricksForSource(0, 3, 0);
        boolean foundUpperNeighborBrick = false;
        long expectedUpperBrick = BlockPos.asLong(0, 2, 0);
        for (int i = 0; i < upperWatched.length; i++) {
            if (upperWatched[i] == expectedUpperBrick) {
                foundUpperNeighborBrick = true;
                break;
            }
        }
        if (!foundUpperNeighborBrick) {
            throw new AssertionError("watchedBricksForSource must include ty + 1 neighbor brick above scan AABB");
        }
    }

    private static void checkSkyAndLateralFarFieldConductance() {
        assertNear(1.0D, MinecraftEnvironmentCapture.windScaleForWindLevel(0), 1e-12, "calm wind scale");
        assertNear(1.75D, MinecraftEnvironmentCapture.windScaleForWindLevel(50), 1e-12, "mid wind scale");
        assertNear(2.5D, MinecraftEnvironmentCapture.windScaleForWindLevel(100), 1e-12, "blizzard wind scale");
        assertNear(1.0D, MinecraftEnvironmentCapture.windScaleForWindLevel(-20), 1e-12, "negative wind clamped");
        assertNear(2.5D, MinecraftEnvironmentCapture.windScaleForWindLevel(250), 1e-12, "high wind clamped");

        ThermalSignatureTable.Builder sigBuilder = ThermalSignatureTable.builder();
        int airSig = sigBuilder.intern(new ResolvedThermalSignature(100, 0));
        ThermalSignatureTable signatures = sigBuilder.build();
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of());
        int[] allAir = new int[4096];
        Arrays.fill(allAir, airSig);
        long section = SectionPos.asLong(0, 0, 0);
        long centerCell = BlockPos.asLong(1, 1, 1);
        long singleBrickMask = 1L;
        byte[] openSky = new byte[256];
        byte[] coveredSky = new byte[256];
        Arrays.fill(coveredSky, (byte) 16);

        double calm20NoLat = runSingleBrickSkyCooling(signatures, materials, allAir, section, singleBrickMask,
                openSky, centerCell, 20.0D, 0.0D, 1.0D);
        double calm20 = runSingleBrickSkyCooling(signatures, materials, allAir, section, singleBrickMask,
                openSky, centerCell, 20.0D, 12.0D, 1.0D);
        double windy20 = runSingleBrickSkyCooling(signatures, materials, allAir, section, singleBrickMask,
                openSky, centerCell, 20.0D, 12.0D, 2.5D);
        double legacy242 = runSingleBrickSkyCooling(signatures, materials, allAir, section, singleBrickMask,
                openSky, centerCell, 242.1D, 0.0D, 1.0D);
        if (!(calm20 > windy20 + 0.5D)) {
            throw new AssertionError("2.5x wind must cool open-sky brick faster than calm: calm=" + calm20
                    + ", windy=" + windy20);
        }
        if (!(calm20NoLat > legacy242 + 1.0D)) {
            throw new AssertionError("20 W/K sky must stay warmer than legacy 242.1 W/K sky: calm20NoLat="
                    + calm20NoLat + ", legacy242=" + legacy242);
        }
        if (!(calm20NoLat > calm20 + 0.5D)) {
            throw new AssertionError("12 W/K lateral far-field must cool cut-off plume: noLat="
                    + calm20NoLat + ", withLat=" + calm20);
        }

        // Covered brick (skyY = 16) must stay strictly adiabatic even with sky + lateralSky enabled.
        try (TiledThermalField covered = new TiledThermalField(
                new ThermalMemoryBudget(16L << 20), signatures, materials,
                1_200.0D, 96.0D, 0.0D, 20.0D, 12.0D, 8, 0L, null)) {
            if (!covered.admit(section, allAir, singleBrickMask, -20.0D, 0L, null)) {
                throw new AssertionError("Failed to admit covered section");
            }
            covered.setSky(section, coveredSky);
            stepFixedHeat(covered, 1L, 0L, 20L, centerCell, 20_000.0D);
            double energyBefore = sumBrickAirEnergyJ(covered, 0, 0, 0, 1_200.0D);
            for (int i = 2; i <= 10; i++) {
                stepFixedHeat(covered, i, (i - 1L) * 20L, i * 20L, centerCell, 0.0D);
            }
            double energyAfter = sumBrickAirEnergyJ(covered, 0, 0, 0, 1_200.0D);
            assertRelativeNear(energyBefore, energyAfter, RELATIVE_CONSERVATION_TOLERANCE,
                    "covered brick must not lose heat to sky or lateral far-field");
        }

        // Sky-exposed lateral far-field (skyConductance = 0, lateralSkyConductance = 12) must cool
        // symmetrically across -X/+X and -Z/+Z frontiers.
        try (TiledThermalField lateral = new TiledThermalField(
                new ThermalMemoryBudget(16L << 20), signatures, materials,
                1_200.0D, 96.0D, 0.0D, 0.0D, 12.0D, 8, 0L, null)) {
            if (!lateral.admit(section, allAir, singleBrickMask, -20.0D, 0L, null)) {
                throw new AssertionError("Failed to admit lateral section");
            }
            lateral.setSky(section, openSky);
            ThermalHeatStep symmetricStep = new ThermalHeatStep() {
                private final long[] positions = {BlockPos.asLong(1, 1, 1), BlockPos.asLong(2, 1, 2)};
                @Override public long sequence() { return 1L; }
                @Override public long fromTick() { return 0L; }
                @Override public long toTick() { return 20L; }
                @Override public int size() { return 2; }
                @Override public long position(int slot) { return positions[slot]; }
                @Override public int materialGeneration(int slot) { return -1; }
                @Override public int face(int slot) { return -1; }
                @Override public double joules(int slot) { return 10_000.0D; }
                @Override public double pendingJoules(int slot) { return 0.0D; }
                @Override public void defer(int slot, double deferred) { }
                @Override public void commit() { }
                @Override public void cancel() { }
            };
            if (!lateral.begin(symmetricStep)) {
                throw new AssertionError("Failed to begin symmetric lateral step");
            }
            while (!lateral.advance(Long.MAX_VALUE)) {
            }
            if (!lateral.commit()) {
                throw new AssertionError("Failed to commit symmetric lateral step");
            }
            double energyAfterHeat = sumBrickAirEnergyJ(lateral, 0, 0, 0, 1_200.0D);
            for (int i = 2; i <= 11; i++) {
                stepFixedHeat(lateral, i, (i - 1L) * 20L, i * 20L, centerCell, 0.0D);
            }
            double energyAfterCool = sumBrickAirEnergyJ(lateral, 0, 0, 0, 1_200.0D);
            if (!(energyAfterCool < energyAfterHeat - 1_000.0D)) {
                throw new AssertionError("Sky-exposed lateral frontier must lose heat sideways: before="
                        + energyAfterHeat + ", after=" + energyAfterCool);
            }
            TiledThermalField.Sample negX = new TiledThermalField.Sample();
            TiledThermalField.Sample posX = new TiledThermalField.Sample();
            TiledThermalField.Sample negZ = new TiledThermalField.Sample();
            TiledThermalField.Sample posZ = new TiledThermalField.Sample();
            if (!lateral.read(BlockPos.asLong(0, 1, 1), false, negX)
                    || !lateral.read(BlockPos.asLong(3, 1, 2), false, posX)
                    || !lateral.read(BlockPos.asLong(1, 1, 0), false, negZ)
                    || !lateral.read(BlockPos.asLong(2, 1, 3), false, posZ)) {
                throw new AssertionError("Failed to read lateral symmetry cells");
            }
            assertNear(negX.temperatureC(), posX.temperatureC(), 1e-3, "lateral -X/+X symmetry");
            assertNear(negZ.temperatureC(), posZ.temperatureC(), 1e-3, "lateral -Z/+Z symmetry");
        }

        // A frozen active lateral neighbor must NOT be treated as an open far-field frontier.
        long neighborEast = SectionPos.asLong(1, 0, 0);
        try (TiledThermalField frozenNeighbor = new TiledThermalField(
                new ThermalMemoryBudget(16L << 20), signatures, materials,
                1_200.0D, 96.0D, 0.0D, 0.0D, 12.0D, 8, 0L, null)) {
            // Brick 3 sits on the +X edge of section (0,0,0), adjacent to brick 0 of section (1,0,0).
            if (!frozenNeighbor.admit(section, allAir, 1L << 3, -20.0D, 0L, null)) {
                throw new AssertionError("Failed to admit west section");
            }
            if (!frozenNeighbor.admit(neighborEast, allAir, 1L, -20.0D, 0L, null)) {
                throw new AssertionError("Failed to admit east section");
            }
            // Only interior +X face columns of brick 3 (x=15, z=1..2) are sky-exposed; other columns covered.
            byte[] eastEdgeSky = new byte[256];
            Arrays.fill(eastEdgeSky, (byte) 16);
            for (int z = 1; z <= 2; z++) {
                eastEdgeSky[15 | (z << 4)] = 0;
            }
            frozenNeighbor.setSky(section, eastEdgeSky);
            frozenNeighbor.freeze(neighborEast);
            long eastFaceCell = BlockPos.asLong(15, 1, 1);
            stepFixedHeat(frozenNeighbor, 1L, 0L, 20L, eastFaceCell, 10_000.0D);
            double energyBefore = sumBrickAirEnergyJ(frozenNeighbor, 12, 0, 0, 1_200.0D);
            for (int i = 2; i <= 8; i++) {
                stepFixedHeat(frozenNeighbor, i, (i - 1L) * 20L, i * 20L, eastFaceCell, 0.0D);
            }
            double energyAfter = sumBrickAirEnergyJ(frozenNeighbor, 12, 0, 0, 1_200.0D);
            assertRelativeNear(energyBefore, energyAfter, RELATIVE_CONSERVATION_TOLERANCE,
                    "frozen active lateral neighbor must not leak heat to far-field");
        }
    }

    private static double sumBrickAirEnergyJ(
            TiledThermalField field, int baseX, int baseY, int baseZ, double airCapacity) {
        double sum = 0.0D;
        TiledThermalField.Sample sample = new TiledThermalField.Sample();
        for (int dy = 0; dy < 4; dy++) {
            for (int dz = 0; dz < 4; dz++) {
                for (int dx = 0; dx < 4; dx++) {
                    if (!field.read(BlockPos.asLong(baseX + dx, baseY + dy, baseZ + dz), false, sample)) {
                        throw new AssertionError("Failed to read air cell in brick sum");
                    }
                    sum += sample.temperatureC() * airCapacity;
                }
            }
        }
        return sum;
    }

    private static double runSingleBrickSkyCooling(
            ThermalSignatureTable signatures,
            MaterialBoundaryRegistry materials,
            int[] allAir,
            long section,
            long brickMask,
            byte[] sky,
            long heatCell,
            double skyConductance,
            double lateralSkyConductance,
            double windScale) {
        try (TiledThermalField field = new TiledThermalField(
                new ThermalMemoryBudget(16L << 20), signatures, materials,
                1_200.0D, 96.0D, 0.0D, skyConductance, lateralSkyConductance, 8, 0L, null)) {
            if (!field.admit(section, allAir, brickMask, -20.0D, 0L, null)) {
                throw new AssertionError("Failed to admit sky cooling test section");
            }
            field.setSky(section, sky);
            field.windScale(windScale);
            for (int i = 1; i <= 60; i++) {
                stepFixedHeat(field, i, (i - 1L) * 20L, i * 20L, heatCell, 6_400.0D);
            }
            return sumBrickAirEnergyJ(field, 0, 0, 0, 1_200.0D) / (64.0D * 1_200.0D);
        }
    }

    private static void stepFixedHeat(
            TiledThermalField field, long seq, long fromTick, long toTick, long pos, double joules) {
        ThermalHeatStep step = new ThermalHeatStep() {
            @Override public long sequence() { return seq; }
            @Override public long fromTick() { return fromTick; }
            @Override public long toTick() { return toTick; }
            @Override public int size() { return joules > 0.0D ? 1 : 0; }
            @Override public long position(int slot) { return pos; }
            @Override public int materialGeneration(int slot) { return -1; }
            @Override public int face(int slot) { return -1; }
            @Override public double joules(int slot) { return joules; }
            @Override public double pendingJoules(int slot) { return 0.0D; }
            @Override public void defer(int slot, double deferred) { }
            @Override public void commit() { }
            @Override public void cancel() { }
        };
        if (!field.begin(step)) {
            throw new AssertionError("Failed to begin step " + seq);
        }
        while (!field.advance(Long.MAX_VALUE)) {
        }
        if (!field.commit()) {
            throw new AssertionError("Failed to commit step " + seq);
        }
    }

    private static MaterialSectionState captureMaterials(int[] captured, double[] enthalpyJ, byte[] branches,
            ThermalSignatureTable signatures, MaterialBoundaryRegistry materials) {
        return MaterialSectionState.captureCells(captured, enthalpyJ, branches, 0L, signatures, materials,
                new MaterialSectionState.CaptureScratch(), 1L, local -> -28.85D);
    }

    private static void checkAmbientPassiveColdAdmissionAndWakeup() {
        double dirtCap = 6_600.0D;
        double dirtOffset = 228_000.0D;
        MaterialThermalLaw.Transition dirtCooling = new MaterialThermalLaw.Transition(
                101, -10.0D, dirtOffset + dirtCap * (-10.0D), dirtCap * (-10.0D));
        MaterialThermalLaw dirtLaw = new MaterialThermalLaw(dirtCap, dirtOffset, null, dirtCooling);

        double waterCap = 6_600.0D;
        double waterOffset = 1_889_200.0D;
        MaterialThermalLaw.Transition waterCooling = new MaterialThermalLaw.Transition(
                102, -5.0D, waterOffset + waterCap * (-5.0D), 1_520_000.0D + 5_400.0D * (-5.0D));
        MaterialThermalLaw waterLaw = new MaterialThermalLaw(waterCap, waterOffset, null, waterCooling);

        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.4D, 10.0D, dirtLaw),
                new MaterialBoundaryRegistry.Profile(2, 1.4D, 10.0D, waterLaw)));
        ThermalSignatureTable.Builder sigBuilder = ThermalSignatureTable.builder();
        int airSig = sigBuilder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int dirtSig = sigBuilder.intern(new ResolvedThermalSignature(0, 1, 77, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        int waterSig = sigBuilder.intern(new ResolvedThermalSignature(0, 2, 78, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        ThermalSignatureTable signatures = sigBuilder.build();

        int[] captured = new int[4096];
        Arrays.fill(captured, airSig);
        captured[0] = dirtSig;
        captured[1] = waterSig;

        double[] temps = {-28.85D, -53.0D};
        for (double ambientC : temps) {
            ThermalMemoryBudget budget = new ThermalMemoryBudget(64L * 1024L * 1024L);
            long sec = SectionPos.asLong(0, 0, 0);
            try (TiledThermalField field = new TiledThermalField(
                    budget, signatures, materials, 1_200.0D, 96.0D, 0.0D, 20.0D, 8, 0L, null)) {
                if (!field.admit(sec, captured, 1L, ambientC)) {
                    throw new AssertionError("Failed to admit section at " + ambientC);
                }
                TiledThermalField.Sample sample = new TiledThermalField.Sample();
                long dirtPos = BlockPos.asLong(0, 0, 0);
                long waterPos = BlockPos.asLong(1, 0, 0);
                if (!field.read(dirtPos, true, sample) || !sample.ambientPassive()
                        || sample.branch() != MaterialThermalLaw.SENSIBLE || sample.waiting()) {
                    throw new AssertionError("Cold dirt must start ambientPassive sensible at " + ambientC);
                }
                assertNear(ambientC, sample.temperatureC(), 1e-6D, "cold dirt initial temp at " + ambientC);
                if (!field.read(waterPos, true, sample) || !sample.ambientPassive()
                        || sample.branch() != MaterialThermalLaw.SENSIBLE || sample.waiting()) {
                    throw new AssertionError("Cold water must start ambientPassive sensible at " + ambientC);
                }
                assertNear(ambientC, sample.temperatureC(), 1e-6D, "cold water initial temp at " + ambientC);

                // Step with zero input: neither dirt nor water may inject phantom heat or expand residency.
                stepFixedHeat(field, 1L, 0L, 20L, BlockPos.asLong(2, 0, 0), 0.0D);
                assertNear(0.0D, field.sectionMaxDepartureC(sec), 1e-6D,
                        "Zero-input step on cold dirt/water must stay at 0 departure at " + ambientC);
                TiledThermalField.ResidencyAnalysis analysis = new TiledThermalField.ResidencyAnalysis();
                if (!field.analyzeSectionResidency(sec, 0.5D, 0.5D, analysis)) {
                    throw new AssertionError("Residency analysis failed at " + ambientC);
                }
                if (analysis.expandBrickMask != 0L || analysis.activeOrPhaseMask != 0L) {
                    throw new AssertionError("Cold dirt/water must not pin or expand residency: expand="
                            + analysis.expandBrickMask + ", active=" + analysis.activeOrPhaseMask);
                }

                // Growing a new brick containing cold dirt/water must preserve ambientPassive across prepareTile + commit.
                int[] grownCaptured = captured.clone();
                grownCaptured[4] = dirtSig;  // (4,0,0) in brick 1
                grownCaptured[5] = waterSig; // (5,0,0) in brick 1
                if (!field.grow(sec, grownCaptured, 1L << 1, null)) {
                    throw new AssertionError("Failed to grow brick 1 at " + ambientC);
                }
                stepFixedHeat(field, 2L, 20L, 40L, BlockPos.asLong(2, 0, 0), 0.0D);
                long grownDirtPos = BlockPos.asLong(4, 0, 0);
                long grownWaterPos = BlockPos.asLong(5, 0, 0);
                if (!field.read(grownDirtPos, true, sample) || !sample.ambientPassive()
                        || sample.branch() != MaterialThermalLaw.SENSIBLE || sample.waiting()) {
                    throw new AssertionError("Grown cold dirt must stay ambientPassive sensible at " + ambientC
                            + ": passive=" + sample.ambientPassive() + ", branch=" + sample.branch());
                }
                assertNear(ambientC, sample.temperatureC(), 1e-6D, "grown cold dirt temp at " + ambientC);
                if (!field.read(grownWaterPos, true, sample) || !sample.ambientPassive()
                        || sample.branch() != MaterialThermalLaw.SENSIBLE || sample.waiting()) {
                    throw new AssertionError("Grown cold water must stay ambientPassive sensible at " + ambientC
                            + ": passive=" + sample.ambientPassive() + ", branch=" + sample.branch());
                }
                assertNear(ambientC, sample.temperatureC(), 1e-6D, "grown cold water temp at " + ambientC);
                assertNear(0.0D, field.sectionMaxDepartureC(sec), 1e-6D,
                        "Grown cold dirt/water must stay at 0 departure at " + ambientC);
            }
        }

        // A passive cell matches natural terrain, so storage keeps no record that would later freeze with latent heat.
        double[] storedJ = new double[4096];
        byte[] storedBranches = new byte[4096];
        storedJ[0] = dirtLaw.enthalpyAtTemperature(-28.85D);
        storedJ[1] = waterLaw.enthalpyAtTemperature(-20.0D);
        if (captureMaterials(captured, storedJ, storedBranches, signatures, materials) != null) {
            throw new AssertionError("Ambient passive cells must not be written to storage");
        }
        storedJ[0] = dirtCooling.sourceEnthalpyJ() - 1_000.0D;
        storedBranches[0] = MaterialThermalLaw.COOLING;
        storedJ[1] = waterLaw.enthalpyAtTemperature(4.0D);
        MaterialSectionState kept = captureMaterials(captured, storedJ, storedBranches, signatures, materials);
        if (kept == null || kept.size() != 2) {
            throw new AssertionError("Freezing and warm cells must keep their record: kept=" + (kept == null ? 0 : kept.size()));
        }

        // Verify warming an ambientPassive dirt cell above -10 C clears ambientPassive so subsequent cooling freezes.
        ThermalMemoryBudget budget = new ThermalMemoryBudget(64L * 1024L * 1024L);
        long sec = SectionPos.asLong(0, 0, 0);
        try (TiledThermalField field = new TiledThermalField(
                budget, signatures, materials, 1_200.0D, 96.0D, 20.0D, 0.0D, 8, 0L, null)) {
            if (!field.admit(sec, captured, 1L, -28.85D)) {
                throw new AssertionError("Failed to admit wakeup section");
            }
            long dirtPos = BlockPos.asLong(0, 0, 0);
            TiledThermalField.Sample sample = new TiledThermalField.Sample();
            if (!field.read(dirtPos, true, sample)) {
                throw new AssertionError("Failed to read dirt");
            }
            int dirtGen = sample.materialGeneration();
            // Warm by ~30 K (6600 * 30 = 198,000 J -> ~+1.15 C, well above -10 C).
            ConstantHeatStep warmStep = new ConstantHeatStep(1L, 0L, 20L, dirtPos, -1, 220_000.0D, dirtGen);
            if (!field.begin(warmStep)) {
                throw new AssertionError("Failed to begin warm step");
            }
            while (!field.advance(Long.MAX_VALUE)) {
            }
            if (!field.commit()) {
                throw new AssertionError("Failed to commit warm step");
            }
            if (!field.read(dirtPos, true, sample) || sample.ambientPassive() || sample.temperatureC() <= -10.0D) {
                throw new AssertionError("Warming dirt above -10 C must clear ambientPassive: passive="
                        + sample.ambientPassive() + ", T=" + sample.temperatureC());
            }
            // Subsequent cooling in -28.85 C bath must enter COOLING branch normally.
            for (int step = 2; step <= 60; step++) {
                stepFixedHeat(field, step, (step - 1L) * 20L, step * 20L, BlockPos.asLong(2, 0, 0), 0.0D);
                if (field.read(dirtPos, true, sample) && sample.branch() == MaterialThermalLaw.COOLING) {
                    break;
                }
            }
            if (!field.read(dirtPos, true, sample) || sample.branch() != MaterialThermalLaw.COOLING) {
                throw new AssertionError("Warmed dirt cooling back down must enter COOLING branch: branch="
                        + sample.branch() + ", T=" + sample.temperatureC());
            }
        }
    }

    private static void checkPastTargetConvertedEnthalpyNoJump() {
        double dirtCap = 6_600.0D;
        double dirtOffset = 228_000.0D;
        MaterialThermalLaw permafrostLaw = new MaterialThermalLaw(dirtCap, 0.0D, null, null);
        MaterialThermalLaw.Transition dirtCooling = new MaterialThermalLaw.Transition(
                101, -10.0D, dirtOffset + dirtCap * (-10.0D), dirtCap * (-10.0D));
        MaterialThermalLaw dirtLaw = new MaterialThermalLaw(dirtCap, dirtOffset, null, dirtCooling);

        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.4D, 10.0D, dirtLaw),
                new MaterialBoundaryRegistry.Profile(2, 1.4D, 10.0D, permafrostLaw)));
        ThermalSignatureTable.Builder sigBuilder = ThermalSignatureTable.builder();
        int airSig = sigBuilder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int dirtSig = sigBuilder.intern(new ResolvedThermalSignature(0, 1, 77, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        int permafrostSig = sigBuilder.intern(new ResolvedThermalSignature(0, 2, 101, 63, false, 2,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        ThermalSignatureTable signatures = sigBuilder.build();

        int[] captured = new int[4096];
        Arrays.fill(captured, airSig);
        captured[0] = dirtSig;
        ThermalMemoryBudget budget = new ThermalMemoryBudget(64L * 1024L * 1024L);
        long sec = SectionPos.asLong(0, 0, 0);
        try (TiledThermalField field = new TiledThermalField(
                budget, signatures, materials, 1_200.0D, 96.0D, 0.0D, 0.0D, 8, 0L, null)) {
            if (!field.admit(sec, captured, 1L, -53.0D)) {
                throw new AssertionError("Failed to admit -53 C section");
            }
            long pos = BlockPos.asLong(0, 0, 0);
            TiledThermalField.Sample sample = new TiledThermalField.Sample();
            if (!field.read(pos, true, sample)) {
                throw new AssertionError("Failed to read dirt");
            }
            // Simulate a legacy -53 C waiting dirt cell with h = dirtLaw.enthalpyAtTemperature(-53 C) = -121,800 J.
            double legacyH = dirtLaw.enthalpyAtTemperature(-53.0D);
            if (!field.restoreIdleMaterialCell(pos, 77, legacyH, MaterialThermalLaw.COOLING)) {
                throw new AssertionError("Failed to install legacy past-target dirt state");
            }
            // Convert dirt -> dirt_permafrost via Change.PHASE.
            if (!field.changeCell(pos, permafrostSig, TiledThermalField.Change.PHASE)) {
                throw new AssertionError("Failed to schedule PHASE conversion");
            }
            stepFixedHeat(field, 1L, 0L, 20L, BlockPos.asLong(2, 0, 0), 0.0D);
            if (!field.read(pos, true, sample)) {
                throw new AssertionError("Failed to read converted permafrost");
            }
            assertNear(-53.0D, sample.temperatureC(), 1e-6D,
                    "Converted past-target -53 C dirt must remain at -53 C without +34.55 K jump");
            assertNear(0.0D, field.sectionMaxDepartureC(sec), 1e-6D,
                    "Converted past-target -53 C dirt must leave zero departure");
        }
    }

    private static void checkBoundedMultiRoundPhaseCollectionFairness() {
        double cap = 6_600.0D;
        MaterialThermalLaw.Transition cooling = new MaterialThermalLaw.Transition(
                101, -10.0D, cap * (-10.0D), cap * (-10.0D) - 10_000.0D);
        MaterialThermalLaw.Transition heating = new MaterialThermalLaw.Transition(
                102, 0.0D, 0.0D, 4_500.0D);
        MaterialThermalLaw coolingLaw = new MaterialThermalLaw(cap, 0.0D, null, cooling);
        MaterialThermalLaw heatingLaw = new MaterialThermalLaw(90.0D, 0.0D, heating, null);
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.0D, 1.0D, coolingLaw),
                new MaterialBoundaryRegistry.Profile(2, 1.0D, 1.0D, heatingLaw)));
        ThermalSignatureTable.Builder sigBuilder = ThermalSignatureTable.builder();
        int airSig = sigBuilder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int coolSig = sigBuilder.intern(new ResolvedThermalSignature(0, 1, 77, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        int heatSig = sigBuilder.intern(new ResolvedThermalSignature(0, 2, 78, 63, false, 2,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        ThermalSignatureTable signatures = sigBuilder.build();

        // 1. Five sections with 12 cooling cells each + 4 heating cells in the last section.
        ThermalMemoryBudget budget = new ThermalMemoryBudget(64L * 1024L * 1024L);
        try (TiledThermalField field = new TiledThermalField(
                budget, signatures, materials, 1_200.0D, 1.0D, 0.0D, 0.0D, 16, 0L, null)) {
            int[] captured = new int[4096];
            for (int s = 0; s < 5; s++) {
                Arrays.fill(captured, airSig);
                for (int i = 0; i < 12; i++) {
                    captured[i] = coolSig;
                }
                if (s == 4) {
                    for (int i = 12; i < 16; i++) {
                        captured[i] = heatSig;
                    }
                }
                long secKey = SectionPos.asLong(s, 0, 0);
                if (!field.admit(secKey, captured, -1L, -5.0D)) {
                    throw new AssertionError("Failed to admit section " + s);
                }
                for (int i = 0; i < 12; i++) {
                    if (!field.forcePhaseIntent(BlockPos.asLong((s << 4) + i, 0, 0), 77, MaterialThermalLaw.COOLING)) {
                        throw new AssertionError("Failed to arm cooling cell " + i + " in section " + s);
                    }
                }
                if (s == 4) {
                    for (int i = 12; i < 16; i++) {
                        if (!field.forcePhaseIntent(BlockPos.asLong((s << 4) + i, 0, 0), 78, MaterialThermalLaw.HEATING)) {
                            throw new AssertionError("Failed to arm heating cell " + i);
                        }
                    }
                }
            }
            // Publish all 5 tiles with a zero-heat step.
            stepFixedHeat(field, 1L, 0L, 20L, BlockPos.asLong(0, 1, 0), 0.0D);

            // Heating collection immediately gets all 4 heating requests despite 60 cooling cells ahead.
            LongOpenHashSet heatingSeen = new LongOpenHashSet();
            int heatCount = field.collectCompletedPhaseRequests(
                    MaterialThermalLaw.HEATING, 256, 8, heatingSeen::contains,
                    (pos, sec, g, p, st, b, t, h, seq) -> heatingSeen.add(pos));
            if (heatCount != 4 || heatingSeen.size() != 4) {
                throw new AssertionError("Heating collection must find all 4 heating cells: count=" + heatCount);
            }

            // Cooling collection in top-up slices of 10 (perTile=8, hitting mid-tile on section 1!)
            // across 6 slices must collect all 60 unique cells with zero skipped sections.
            LongOpenHashSet coolingSeen = new LongOpenHashSet();
            for (int slice = 0; slice < 6; slice++) {
                int before = coolingSeen.size();
                int got = field.collectCompletedPhaseRequests(
                        MaterialThermalLaw.COOLING, 10, 8, coolingSeen::contains,
                        (pos, sec, g, p, st, b, t, h, seq) -> {
                            if (!coolingSeen.add(pos)) {
                                throw new AssertionError("Duplicate cooling position collected: " + pos);
                            }
                        });
                if (got != 10 || coolingSeen.size() - before != 10) {
                    throw new AssertionError("Slice " + slice + " must collect 10 unique cooling requests: got=" + got);
                }
            }
            if (coolingSeen.size() != 60) {
                throw new AssertionError("All 60 cooling cells must be collected without skipping: " + coolingSeen.size());
            }
        }

        // 2. Single section with 160 heating cells must fill all 160 in one multi-round cut (no 8/cut throttle).
        ThermalMemoryBudget singleBudget = new ThermalMemoryBudget(64L * 1024L * 1024L);
        try (TiledThermalField field = new TiledThermalField(
                singleBudget, signatures, materials, 1_200.0D, 1.0D, 0.0D, 0.0D, 8, 0L, null)) {
            int[] captured = new int[4096];
            Arrays.fill(captured, airSig);
            for (int i = 0; i < 160; i++) {
                captured[i] = heatSig;
            }
            long secKey = SectionPos.asLong(0, 0, 0);
            if (!field.admit(secKey, captured, -1L, -5.0D)) {
                throw new AssertionError("Failed to admit single-section throughput tile");
            }
            for (int i = 0; i < 160; i++) {
                int x = i & 15;
                int z = (i >>> 4) & 15;
                if (!field.forcePhaseIntent(BlockPos.asLong(x, 0, z), 78, MaterialThermalLaw.HEATING)) {
                    throw new AssertionError("Failed to arm heating cell " + i);
                }
            }
            stepFixedHeat(field, 1L, 0L, 20L, BlockPos.asLong(0, 1, 0), 0.0D);
            LongOpenHashSet seen = new LongOpenHashSet();
            int collected = field.collectCompletedPhaseRequests(
                    MaterialThermalLaw.HEATING, 256, 8, seen::contains,
                    (pos, sec, g, p, st, b, t, h, seq) -> seen.add(pos));
            if (collected != 160 || seen.size() != 160) {
                throw new AssertionError("Single section must collect all 160 heating cells in one cut: collected="
                        + collected + ", unique=" + seen.size());
            }
        }
    }

    private static void checkGrowRestoresDormantHeatAndConserves() {
        MaterialThermalLaw stoneLaw = MaterialThermalLaw.sensible(5_400.0D);
        MaterialBoundaryRegistry materials = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(1, 1.4D, 10.0D, stoneLaw)));
        ThermalSignatureTable.Builder builder = ThermalSignatureTable.builder();
        int airSig = builder.intern(new ResolvedThermalSignature(100, 0, 0, 0, true, -1, 0, 100, 100));
        int stoneSig = builder.intern(new ResolvedThermalSignature(0, 1, 1, 63, false, 1,
                ResolvedThermalSignature.patchesForFullFaces(63), 0, 100));
        ThermalSignatureTable signatures = builder.build();

        int[] captured = new int[4096];
        Arrays.fill(captured, airSig);
        captured[0] = stoneSig;
        captured[4] = stoneSig;
        long sec = SectionPos.asLong(0, 0, 0);
        long grownStonePos = BlockPos.asLong(4, 0, 0);
        long grownAirPos = BlockPos.asLong(6, 0, 0);
        double restoredC = 10.0D;
        for (boolean pendingEdit : new boolean[] {false, true}) {
            String label = pendingEdit ? " with pending edit" : "";
            ThermalMemoryBudget budget = new ThermalMemoryBudget(64L * 1024L * 1024L);
            try (TiledThermalField field = new TiledThermalField(
                    budget, signatures, materials, 1_200.0D, 96.0D, 0.0D, 0.0D, 8, 0L, null)) {
                if (!field.admit(sec, captured, 1L, -20.0D)) {
                    throw new AssertionError("Failed to admit brick 0" + label);
                }
                if (pendingEdit && !field.changeCell(BlockPos.asLong(1, 0, 0), stoneSig, TiledThermalField.Change.PHYSICAL)) {
                    throw new AssertionError("Failed to queue pending edit before grow");
                }
                double ledgerBefore = field.totalEnthalpyJ() + field.externalEnergyJ();
                if (!field.grow(sec, captured, 1L << 1, null)) {
                    throw new AssertionError("Failed to grow brick 1" + label);
                }
                if (!field.restoreIdleAirBricks(sec, 1L << 1, (brick, cell, naturalC) -> restoredC, false)) {
                    throw new AssertionError("Failed to restore grown air brick" + label);
                }
                if (!field.restoreIdleMaterialCell(grownStonePos, 1,
                        stoneLaw.enthalpyAtTemperature(restoredC), MaterialThermalLaw.SENSIBLE)) {
                    throw new AssertionError("Restoring a freshly grown material cell must succeed" + label);
                }
                TiledThermalField.Sample sample = new TiledThermalField.Sample();
                if (!field.read(grownAirPos, false, sample)) {
                    throw new AssertionError("Failed to read grown air" + label);
                }
                assertNear(restoredC, sample.temperatureC(), 1e-9D, "grown air after restore" + label);
                if (!field.read(grownStonePos, true, sample)) {
                    throw new AssertionError("Failed to read grown stone" + label);
                }
                assertNear(restoredC, sample.temperatureC(), 1e-9D, "grown stone after restore" + label);

                TiledThermalField.SectionSnapshot snapshot = new TiledThermalField.SectionSnapshot();
                if (!field.snapshot(sec, snapshot)) {
                    throw new AssertionError("Failed to snapshot grown section" + label);
                }
                assertNear(restoredC * 1_200.0D, snapshot.enthalpyJ[6], 1e-6D, "projected snapshot of grown air" + label);
                assertNear(stoneLaw.enthalpyAtTemperature(restoredC), snapshot.enthalpyJ[4], 1e-6D,
                        "projected snapshot of grown stone" + label);

                stepFixedHeat(field, 1L, 0L, 1L, BlockPos.asLong(2, 0, 0), 0.0D);
                if (!field.read(grownAirPos, false, sample)) {
                    throw new AssertionError("Failed to read grown air after step" + label);
                }
                if (sample.temperatureC() < restoredC - 1.0D) {
                    throw new AssertionError("Grown air lost restored heat after step" + label + ": T=" + sample.temperatureC());
                }
                if (!field.read(grownStonePos, true, sample)) {
                    throw new AssertionError("Failed to read grown stone after step" + label);
                }
                if (sample.temperatureC() < restoredC - 1.0D) {
                    throw new AssertionError("Grown stone lost restored heat after step" + label + ": T=" + sample.temperatureC());
                }
                double ledgerAfter = field.totalEnthalpyJ() + field.externalEnergyJ();
                assertRelativeNear(ledgerBefore, ledgerAfter, RELATIVE_CONSERVATION_TOLERANCE,
                        "grow and restore ledger conservation" + label);

                if (!field.shrink(sec, 1L)) {
                    throw new AssertionError("Failed to shrink back to brick 0" + label);
                }
                if (field.sectionCellCount(sec) != 64) {
                    throw new AssertionError("Shrink must drop brick 1" + label + ": cells=" + field.sectionCellCount(sec));
                }
                double ledgerAfterShrink = field.totalEnthalpyJ() + field.externalEnergyJ();
                assertRelativeNear(ledgerBefore, ledgerAfterShrink, RELATIVE_CONSERVATION_TOLERANCE,
                        "shrink ledger conservation" + label);
            }
        }
    }

    private static void checkIncompleteRadiationTracesAreNotCached() {
        RadiationService.Parameters parameters = new RadiationService.Parameters(
                64, 8, 32, 8, 24, 8, 64, 16.0D, 0.0D, 0.5D, 0.1D, 0.9D, 1.6D);
        RadiationService.SourceIndex sources = (sectionX, sectionY, sectionZ, visitor) -> {
            if (sectionX == 0 && sectionY == 0 && sectionZ == 0) {
                visitor.visit(1L, 7L, 8.5D, 1.5D, 8.5D, 1_000.0D, 1.0D);
            }
        };
        RadiationService.TraceStatus[] outcome = {RadiationService.TraceStatus.VISIBLE};
        RadiationService.OcclusionTracer tracer = new RadiationService.OcclusionTracer() {
            @Override
            public void trace(double sourceX, double sourceY, double sourceZ, double targetX, double targetY,
                    double targetZ, int maximumSteps, boolean collectWitnesses, RadiationService.MutableTrace result) {
                result.finish(outcome[0]);
            }

            @Override
            public long currentSectionRevision(long packedSectionKey) {
                return 0L;
            }
        };
        RadiationService.TraceStatus[] incompleteStatuses = {
                RadiationService.TraceStatus.BUDGET_LIMITED, RadiationService.TraceStatus.UNRESOLVED};
        for (RadiationService.TraceStatus incomplete : incompleteStatuses) {
            RadiationService service = RadiationService.tryCreate(
                    parameters, sources, null, tracer, new ThermalMemoryBudget(64L * 1024L * 1024L));
            if (service == null) {
                throw new AssertionError("Failed to create radiation service");
            }
            try {
                RadiationService.MutableSample sample = new RadiationService.MutableSample();
                outcome[0] = incomplete;
                service.samplePlayer(11L, 0, 12.5D, 1.0D, 2.62D, 8.5D, sample);
                assertNear(0.0D, sample.radiantFluxWPerM2(), 0.0D, "player flux on " + incomplete + " trace");
                service.sampleItem(12L, 0, 12.5D, 1.5D, 8.5D, sample);
                assertNear(0.0D, sample.radiantFluxWPerM2(), 0.0D, "item flux on " + incomplete + " trace");

                outcome[0] = RadiationService.TraceStatus.VISIBLE;
                service.samplePlayer(11L, 0, 12.5D, 1.0D, 2.62D, 8.5D, sample);
                if (!(sample.radiantFluxWPerM2() > 0.0D)) {
                    throw new AssertionError("Player must re-trace after a cached " + incomplete + " trace");
                }
                service.sampleItem(12L, 0, 12.5D, 1.5D, 8.5D, sample);
                if (!(sample.radiantFluxWPerM2() > 0.0D)) {
                    throw new AssertionError("Item must re-trace after a cached " + incomplete + " trace");
                }
            } finally {
                service.close();
            }
        }
    }

    private static double findTargetWeight(RadiantSurfaceCache.SurfaceEntry entry, long pos) {
        for (int i = 0; i < entry.targetPositions.length; i++) {
            if (entry.targetPositions[i] == pos) {
                return entry.targetWeights[i];
            }
        }
        return 0.0D;
    }

    private static void assertFinite(double value, String label) {
        if (!Double.isFinite(value)) {
            throw new AssertionError(label + " is not finite: " + value);
        }
    }

    private static void assertNear(double expected, double actual, double tolerance, String label) {
        if (!(Math.abs(expected - actual) <= tolerance)) {
            throw new AssertionError(label + ": expected=" + expected + ", actual=" + actual);
        }
    }

    private static void assertRelativeNear(double expected, double actual, double relativeTolerance, String label) {
        double scale = Math.max(1.0, Math.abs(expected));
        if (Math.abs(expected - actual) > relativeTolerance * scale) {
            throw new AssertionError(label + ": expected=" + expected + ", actual=" + actual);
        }
    }
}
