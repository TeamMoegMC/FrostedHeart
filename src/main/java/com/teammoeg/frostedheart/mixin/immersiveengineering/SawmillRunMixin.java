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
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.sawmill.SawmillLogic;
import com.teammoeg.frostedheart.content.research.observation.MachineRunCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts an item that leaves the sawmill, which keeps its own queue instead of Immersive Engineering's process classes. */
@Mixin(value = SawmillLogic.class, remap = false)
public abstract class SawmillRunMixin {
    @Inject(method = "tickServer", at = @At(value = "INVOKE", target = "Ljava/util/Iterator;remove()V"))
    private void frost$countRun(IMultiblockContext<?> context, CallbackInfo ci) {
        if (context.getState() instanceof MachineRunCounter machine) machine.frost$countRun();
    }
}
