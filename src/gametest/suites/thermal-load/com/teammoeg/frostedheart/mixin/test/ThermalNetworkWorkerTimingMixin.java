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

package com.teammoeg.frostedheart.mixin.test;

import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.ThermalDimensionWorker;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.ThermalNetworkWorkerTiming;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ThermalDimensionWorker.class, remap = false)
public abstract class ThermalNetworkWorkerTimingMixin {
    @Redirect(
            method = "workerLoop",
            at = @At(value = "INVOKE", target = "Lcom/teammoeg/frostedheart/content/climate/thermal/solver/TiledThermalField;advance(J)Z"),
            remap = false)
    private boolean thermalLoad$measureWorkerStep(TiledThermalField field, long deadline) {
        return ThermalNetworkWorkerTiming.step(field, deadline);
    }
}
