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

import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialBoundaryRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class ThermalStoredFixtureSupport {
    private ThermalStoredFixtureSupport() {
    }

    public static MaterialSectionState storedBrick(GameTestHelper helper, BlockPos material, double temperatureC) {
        MinecraftThermalProfiles.Snapshot profiles = MinecraftThermalProfiles.prepare();
        BlockState state = helper.getLevel().getBlockState(material);
        int signature = profiles.states().signatureId(state);
        int materialProfileId = profiles.signatures().materialProfileId(signature);
        MaterialBoundaryRegistry.Profile profile = profiles.materials().profileOrNull(materialProfileId);
        helper.assertTrue(profile != null, "Block at " + material + " must have a thermal material profile: " + state);
        MaterialThermalLaw law = profile.thermalLaw();
        int localIndex = (material.getX() & 15) | ((material.getZ() & 15) << 4) | ((material.getY() & 15) << 8);
        return MaterialSectionState.startPhase(
                null,
                localIndex,
                Block.getId(state),
                law,
                law.enthalpyAtTemperature(temperatureC),
                MaterialThermalLaw.SENSIBLE,
                helper.getLevel().getGameTime());
    }
}
