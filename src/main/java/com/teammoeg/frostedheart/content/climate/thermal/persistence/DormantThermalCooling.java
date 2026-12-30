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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.persistence;

import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalExchangeKernel;

/** Lazy exchange with a constant natural-temperature bath; no world access or ticking. */
public final class DormantThermalCooling {
    private DormantThermalCooling() {}

    public static double rate(double halfLifeSeconds) {
        return 0.6931471805599453 / halfLifeSeconds;
    }

    public static double factor(long savedTick, long tick, double rate) {
        return rate == 0 ? 1 : Math.exp(-rate * (Math.max(0L, tick - savedTick) / 20.0));
    }

    public static double fraction(long savedTick, long tick, double rate) {
        return rate == 0 ? 0 : -Math.expm1(-rate * (Math.max(0L, tick - savedTick) / 20.0));
    }

    public static double temperature(double initialC, double naturalC, double factor) {
        return factor == 1 ? initialC : naturalC + (initialC - naturalC) * factor;
    }

    /** True when a material record carries active or completed latent transition progress. */
    public static boolean isMidTransition(MaterialThermalLaw law, double enthalpyJ, byte branch) {
        if (law == null || !Double.isFinite(enthalpyJ)) {
            return false;
        }
        byte effectiveBranch = branch;
        if (effectiveBranch == MaterialThermalLaw.SENSIBLE
                && (law.heating() != null || law.cooling() != null)) {
            effectiveBranch = law.initialBranch(law.temperatureC(enthalpyJ, effectiveBranch));
        }
        MaterialThermalLaw.Transition transition = law.transition(effectiveBranch);
        return transition != null && transition.progress(enthalpyJ) > 0.0D;
    }

    /** Advances only this BlockState's law. A completed transition waits for world application. */
    public static void project(MaterialSample sample, long tick, double naturalC, double rate) {
        project(sample, tick, naturalC, rate, rate, fraction(sample.sampleTick(), tick, rate));
    }

    /** Batch readers can reuse the sensible fraction for records with the same timestamp. */
    public static void project(
            MaterialSample sample,
            long tick,
            double naturalC,
            double rate,
            double sensibleFraction) {
        project(sample, tick, naturalC, rate, rate, sensibleFraction);
    }

    /** Projects sensible legs at sensibleRate and latent plateau segments at phaseRate. */
    public static void project(
            MaterialSample sample,
            long tick,
            double naturalC,
            double sensibleRate,
            double phaseRate,
            double sensibleFraction) {
        if (sensibleRate == 0 && phaseRate == 0) return;
        double seconds = Math.max(0L, tick - sample.sampleTick()) / 20.0;
        MaterialThermalLaw law = sample.law();
        double energy = sample.enthalpyJ();
        byte branch = sample.branch();
        if (law.heating() == null && law.cooling() == null) {
            energy +=
                    law.capacityJPerK()
                            * (naturalC - law.temperatureC(energy, branch))
                            * sensibleFraction;
            sample.setStored(energy, law, MaterialThermalLaw.SENSIBLE, tick);
            return;
        }
        if (branch == MaterialThermalLaw.SENSIBLE) {
            MaterialThermalLaw.Transition cooling = law.cooling();
            MaterialThermalLaw.Transition heating = law.heating();
            if (cooling != null
                    && energy <= cooling.sourceEnthalpyJ()
                    && naturalC <= cooling.transitionTemperatureC()) {
                branch = MaterialThermalLaw.COOLING;
            } else if (heating != null
                    && energy >= heating.sourceEnthalpyJ()
                    && naturalC >= heating.transitionTemperatureC()) {
                branch = MaterialThermalLaw.HEATING;
            }
        }
        double sensibleConductance = sensibleRate * law.capacityJPerK();
        double phaseConductance = phaseRate * law.capacityJPerK();
        // Reverse plateau, sensible interval, then forward plateau: bounded independently of age.
        for (int segment = 0; segment < 4 && seconds > 0; segment++) {
            double delta = naturalC - law.temperatureC(energy, branch);
            if (delta == 0) {
                break;
            }
            double direction = Math.signum(delta);
            branch = law.selectBranch(energy, branch, direction);
            double limit = law.energyLimitJ(energy, branch, direction);
            if (limit == 0) {
                break;
            }
            delta = naturalC - law.temperatureC(energy, branch);
            if (delta == 0 || Math.signum(delta) != direction) {
                break;
            }
            double slope = law.slopeKPerJ(energy, branch);
            double conductance = slope == 0.0D ? phaseConductance : sensibleConductance;
            double absDelta = Math.abs(delta);
            double requested =
                    slope != 0.0D && segment == 0
                            ? absDelta / slope * sensibleFraction
                            : ThermalExchangeKernel.relaxSegmentRequestedJ(absDelta, slope, conductance, seconds);
            double transferred = Math.min(requested, limit);
            energy += direction * transferred;
            if (transferred == requested) {
                break;
            }
            double elapsed =
                    ThermalExchangeKernel.relaxSegmentElapsedSeconds(absDelta, slope, conductance, transferred);
            seconds = Math.max(0, seconds - elapsed);
        }
        sample.setStored(energy, law, branch, tick);
    }
}
