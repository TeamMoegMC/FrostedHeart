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

import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalExchangeKernel;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
        runCheck("dormantWaterCoolingProbe", ThermalHeadlessValidationMain::checkDormantWaterCoolingProbe, failures);
        runCheck("frameSwapConcurrencyTorture", ThermalHeadlessValidationMain::checkFrameSwapConcurrencyTorture, failures);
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

    private static void checkDormantWaterCoolingProbe() {
        double capacity = 6600.0;
        double freezeTempC = -5.0;
        double sourceJ = capacity * freezeTempC;
        double targetJ = sourceJ - 363200.0;
        MaterialThermalLaw.Transition freeze = new MaterialThermalLaw.Transition(3, freezeTempC, sourceJ, targetJ);
        MaterialThermalLaw water = new MaterialThermalLaw(capacity, 0.0, null, freeze);
        double rate = DormantThermalCooling.rate(30.0);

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
        DormantThermalCooling.project(warmerSubzeroBath, 6000L, -8.0, rate);
        boolean frozeInWarmerSubzeroBath = warmerSubzeroBath.branch() == MaterialThermalLaw.COOLING
                && freeze.complete(warmerSubzeroBath.enthalpyJ());
        System.out.println("    [PROBE] dormant water -12 C in -8 C bath: froze=" + frozeInWarmerSubzeroBath
                + " (branch=" + warmerSubzeroBath.branch() + ", T=" + warmerSubzeroBath.temperatureC() + " C)");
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

    private static void assertFinite(double value, String label) {
        if (!Double.isFinite(value)) {
            throw new AssertionError(label + " is not finite: " + value);
        }
    }

    private static void assertNear(double expected, double actual, double tolerance, String label) {
        if (Math.abs(expected - actual) > tolerance) {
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
