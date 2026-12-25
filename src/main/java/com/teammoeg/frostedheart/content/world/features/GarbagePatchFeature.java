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

package com.teammoeg.frostedheart.content.world.features;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.DiskConfiguration;

/** Places a surface disk on a buried footprint one block wider than the visible pile. */
public class GarbagePatchFeature extends Feature<DiskConfiguration> {
    public GarbagePatchFeature(Codec<DiskConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<DiskConfiguration> context) {
        var config = context.config();
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        if (!level.isEmptyBlock(origin) || !config.target().test(level, origin.below())) {
            return false;
        }

        int radius = config.radius().sample(context.random());
        int outer = radius + 1;
        boolean placed = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -outer; dx <= outer; dx++) {
            for (int dz = -outer; dz <= outer; dz++) {
                int distanceSq = dx * dx + dz * dz;
                if (distanceSq > outer * outer) {
                    continue;
                }
                int x = origin.getX() + dx;
                int z = origin.getZ() + dz;
                // Follow gentle slopes, but keep the patch off adjacent cliffs and underwater terrain.
                int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
                if (Math.abs(y - origin.getY()) > config.halfHeight()
                        || !level.isEmptyBlock(pos.set(x, y, z))) {
                    continue;
                }
                pos.setY(y - 1);
                if (!config.target().test(level, pos)) {
                    continue;
                }
                if (level.setBlock(pos, config.stateProvider().getState(level, context.random(), pos), 2)) {
                    placed = true;
                    if (distanceSq <= radius * radius) {
                        pos.setY(y);
                        level.setBlock(pos, config.stateProvider().getState(level, context.random(), pos), 2);
                    }
                }
            }
        }
        return placed;
    }
}
