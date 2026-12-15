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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class ThermalStoredFixtureSupport {
    private ThermalStoredFixtureSupport() {
    }

    public static MaterialSectionState storedBrick(GameTestHelper helper, BlockPos material, double temperatureC) {
        MinecraftThermalProfiles.Snapshot profiles = MinecraftThermalProfiles.prepare();
        ServerLevel level = helper.getLevel();
        long tick = level.getGameTime();
        int minX = material.getX() & ~3;
        int minY = material.getY() & ~3;
        int minZ = material.getZ() & ~3;
        MaterialSectionState state = null;
        boolean capturedTarget = false;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy < 4; dy++) {
            for (int dz = 0; dz < 4; dz++) {
                for (int dx = 0; dx < 4; dx++) {
                    int wx = minX + dx;
                    int wy = minY + dy;
                    int wz = minZ + dz;
                    cursor.set(wx, wy, wz);
                    BlockState blockState = level.getBlockState(cursor);
                    int signature = profiles.states().signatureId(blockState);
                    int materialProfileId = profiles.signatures().materialProfileId(signature);
                    MaterialBoundaryRegistry.Profile profile = profiles.materials().profileOrNull(materialProfileId);
                    if (profile == null) {
                        continue;
                    }
                    MaterialThermalLaw law = profile.thermalLaw();
                    int localIndex = (wx & 15) | ((wz & 15) << 4) | ((wy & 15) << 8);
                    boolean isTarget = wx == material.getX() && wy == material.getY() && wz == material.getZ();
                    double initialTemp = isTarget ? temperatureC : 0.0D;
                    state = MaterialSectionState.startPhase(
                            state,
                            localIndex,
                            Block.getId(blockState),
                            law,
                            law.enthalpyAtTemperature(initialTemp),
                            MaterialThermalLaw.SENSIBLE,
                            tick);
                    if (isTarget) {
                        capturedTarget = true;
                    }
                }
            }
        }
        helper.assertTrue(capturedTarget && state != null,
                "Block at " + material + " must have a thermal material profile: " + level.getBlockState(material));
        return state;
    }
}
