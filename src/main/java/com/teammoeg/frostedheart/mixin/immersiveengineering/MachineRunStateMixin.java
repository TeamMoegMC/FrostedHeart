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

import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.AutoWorkbenchLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.CrusherLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.FermenterLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.MetalPressLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.SqueezerLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.arcfurnace.ArcFurnaceLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.bottling_machine.BottlingMachineLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.mixer.MixerLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.sawmill.SawmillLogic;
import com.teammoeg.frostedheart.content.research.observation.MachineRunCounter;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the number of finished recipes in the machines whose finish is reported: {@link MultiblockProcessMixin} and
 * {@link SawmillRunMixin} for Immersive Engineering, {@link IndustryMachineRunMixin} and {@link RotaryKilnRunMixin} for
 * Immersive Industry.
 */
@Pseudo // Immersive Industry is optional.
@Mixin(value = {MetalPressLogic.State.class, SqueezerLogic.State.class, FermenterLogic.State.class, CrusherLogic.State.class,
        AutoWorkbenchLogic.State.class, ArcFurnaceLogic.State.class, BottlingMachineLogic.State.class, MixerLogic.State.class,
        SawmillLogic.State.class},
        targets = {"com.teammoeg.immersiveindustry.content.carkiln.CarKilnState",
        "com.teammoeg.immersiveindustry.content.chemical_reactor.ChemicalState",
        "com.teammoeg.immersiveindustry.content.electrolyzer.IndustrialElectrolyzerState",
        "com.teammoeg.immersiveindustry.content.rotarykiln.RotaryKilnState"}, remap = false)
public abstract class MachineRunStateMixin implements MachineRunCounter {
    @Unique
    private int frost$runs;

    @Override
    public int frost$finishedRuns() {
        return frost$runs;
    }

    @Override
    public void frost$countRun() {
        frost$runs++;
    }

    @Inject(method = "writeSaveNBT", at = @At("TAIL"))
    private void frost$writeRuns(CompoundTag nbt, CallbackInfo ci) {
        if (frost$runs > 0) nbt.putInt("finishedRuns", frost$runs);
    }

    @Inject(method = "readSaveNBT", at = @At("TAIL"))
    private void frost$readRuns(CompoundTag nbt, CallbackInfo ci) {
        frost$runs = nbt.getInt("finishedRuns");
    }
}
