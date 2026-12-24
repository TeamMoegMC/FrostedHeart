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

package com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft;

import java.util.Arrays;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Main-thread loaded-only state-static signature capture for a 16x16x16 chunk section. */
public final class MinecraftSignatureCapture {
    private MinecraftSignatureCapture() {
    }

    /** Captures all 4096 block signatures of one chunk section in page-local order (x | z << 4 | y << 8). */
    public static void capture(LevelChunkSection section, MinecraftStateThermalTable states, int[] out) {
        if (section == null || section.hasOnlyAir()) {
            Arrays.fill(out, states.signatureId(Blocks.AIR.defaultBlockState()));
            return;
        }
        for (int y = 0; y < 16; y++) {
            int yBase = y << 8;
            for (int z = 0; z < 16; z++) {
                int zBase = yBase | (z << 4);
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.getBlockState(x, y, z);
                    out[zBase | x] = states.signatureIdFromCode(states.code(state));
                }
            }
        }
    }
}
