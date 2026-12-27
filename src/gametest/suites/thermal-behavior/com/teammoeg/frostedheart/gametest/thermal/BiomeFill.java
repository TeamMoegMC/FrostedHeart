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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 */

package com.teammoeg.frostedheart.gametest.thermal;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/** Gives the chunk of a position and its neighbors one biome at every height, and restores the old biomes on close. */
public final class BiomeFill implements AutoCloseable {
    private final Climate.Sampler sampler;
    private final List<LevelChunk> chunks = new ArrayList<>(9);
    private final List<List<PalettedContainerRO<Holder<Biome>>>> originals = new ArrayList<>(9);

    private BiomeFill(ServerLevel level) {
        this.sampler = level.getChunkSource().randomState().sampler();
    }

    public static BiomeFill around(ServerLevel level, BlockPos position, ResourceKey<Biome> key) {
        Holder<Biome> biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(key);
        BiomeFill fill = new BiomeFill(level);
        // Biome lookups blend across chunk borders, so the neighbors are filled as well.
        for (int offsetX = -1; offsetX <= 1; offsetX++) {
            for (int offsetZ = -1; offsetZ <= 1; offsetZ++) {
                LevelChunk chunk = level.getChunk((position.getX() >> 4) + offsetX, (position.getZ() >> 4) + offsetZ);
                List<PalettedContainerRO<Holder<Biome>>> sections = new ArrayList<>(chunk.getSectionsCount());
                for (LevelChunkSection section : chunk.getSections()) {
                    sections.add(section.getBiomes());
                }
                fill.chunks.add(chunk);
                fill.originals.add(sections);
                chunk.fillBiomesFromNoise((x, y, z, sampler) -> biome, fill.sampler);
            }
        }
        return fill;
    }

    @Override
    public void close() {
        for (int index = 0; index < chunks.size(); index++) {
            LevelChunk chunk = chunks.get(index);
            List<PalettedContainerRO<Holder<Biome>>> sections = originals.get(index);
            chunk.fillBiomesFromNoise((x, y, z, sampler) ->
                    sections.get((y >> 2) - chunk.getMinSection()).get(x & 3, y & 3, z & 3), sampler);
        }
    }
}
