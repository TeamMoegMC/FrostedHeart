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

package com.teammoeg.frostedheart.mixin.immersiveengineering;

import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import com.teammoeg.frostedheart.content.research.observation.MachineRunCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Counts a finished recipe on Immersive Industry's machines, which do not use Immersive Engineering's process classes. These
 * hand out their products through {@code RecipeProcessResult.runOperations}; for the rotary kiln see {@link RotaryKilnRunMixin}.
 */
@Pseudo
@Mixin(targets = {"com.teammoeg.immersiveindustry.content.carkiln.CarKilnLogic",
        "com.teammoeg.immersiveindustry.content.chemical_reactor.ChemicalLogic",
        "com.teammoeg.immersiveindustry.content.electrolyzer.IndustrialElectrolyzerLogic"}, remap = false)
public abstract class IndustryMachineRunMixin {
    @Inject(method = "tickServer", at = @At(value = "INVOKE",
            target = "Lcom/teammoeg/immersiveindustry/util/RecipeProcessResult;runOperations"))
    private void frost$countRun(IMultiblockContext<?> context, CallbackInfo ci) {
        if (context.getState() instanceof MachineRunCounter machine) machine.frost$countRun();
    }
}
