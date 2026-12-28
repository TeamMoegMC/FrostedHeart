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

import java.util.UUID;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.teammoeg.chorda.multiblock.components.IOwnerState;

import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockContext;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockState;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.AdvBlastFurnaceLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.AssemblerLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.AutoWorkbenchLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.CrusherLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.FermenterLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.MetalPressLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.SqueezerLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.arcfurnace.ArcFurnaceLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.bottling_machine.BottlingMachineLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.mixer.MixerLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.sawmill.SawmillLogic;
import net.minecraft.nbt.CompoundTag;

/**
 * Lets the machines that research unlocks remember the team that formed them. {@code TemplateMultiblockMixin} sets the
 * owner when a player forms the structure; machines formed before this was added have none.
 */
@Pseudo // Immersive Industry is optional.
@Mixin(value = {AssemblerLogic.State.class, MetalPressLogic.State.class, SqueezerLogic.State.class, FermenterLogic.State.class,
        CrusherLogic.State.class, SawmillLogic.State.class, AutoWorkbenchLogic.State.class, AdvBlastFurnaceLogic.State.class,
        ArcFurnaceLogic.State.class, BottlingMachineLogic.State.class, MixerLogic.State.class},
        targets = {"com.teammoeg.immersiveindustry.content.carkiln.CarKilnState",
        "com.teammoeg.immersiveindustry.content.rotarykiln.RotaryKilnState",
        "com.teammoeg.immersiveindustry.content.chemical_reactor.ChemicalState",
        "com.teammoeg.immersiveindustry.content.electrolyzer.IndustrialElectrolyzerState",
        "com.teammoeg.immersiveindustry.content.steamturbine.SteamTurbineState"}, remap = false)
public abstract class OwnerableStateMixin implements IMultiblockState,IOwnerState<Object> {
	private UUID owner;
	public OwnerableStateMixin() {
	}

	@Override
	public UUID getOwner() {
		return owner;
	}

	@Override
	public void setOwner(UUID owner) {
		this.owner=owner;
	}

	@Override
	public void onOwnerChange(IMultiblockContext<?> ctx) {
		
	}
	@Inject(at=@At("TAIL"),method="writeSaveNBT",remap=false)
	public void fh$writeSaveNBT(CompoundTag nbt,CallbackInfo cbi) {
		if(owner!=null)
			nbt.putUUID("owner", owner);
	}

	@Inject(at=@At("TAIL"),method="readSaveNBT",remap=false)
	public void fh$readSaveNBT(CompoundTag nbt,CallbackInfo cbi) {
		if(nbt.contains("owner"))
			owner=nbt.getUUID("owner");
	}

}
