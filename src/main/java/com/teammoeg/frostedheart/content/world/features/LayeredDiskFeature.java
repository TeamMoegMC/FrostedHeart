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
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

public class LayeredDiskFeature extends Feature<LayeredDiskConfiguration> {
    public LayeredDiskFeature(Codec<LayeredDiskConfiguration> codec) {
        super(codec);
    }

    public boolean place(FeaturePlaceContext<LayeredDiskConfiguration> context) {
        LayeredDiskConfiguration config = context.config();
        BlockPos origin = context.origin();
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        boolean flag = false;
        int baseY = origin.getY();
        int maxY = baseY + config.verticalSpan(); // highest surface, inclusive
        int minY = baseY - config.verticalSpan() - 1; // lowest surface, exclusive

        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

        // Iterate over a horizontal disk
        int radius = config.radius().sample(random);
        for(BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, 0, -radius), origin.offset(radius, 0, radius))) {
            int dx = pos.getX() - origin.getX();
            int dz = pos.getZ() - origin.getZ();
            if (dx * dx + dz * dz <= radius * radius) {
                // Place the layered column at each horizontal position
                flag |= this.placeLayeredColumn(config, level, random, maxY, minY, mutablePos.set(pos));
            }
        }
        return flag;
    }

    /**
     * Replaces the highest matching block of the column with the top layer and the matching block right below it
     * with the bottom layer. Only the top layer is limited to the vertical span: on level ground the surface is
     * already the lowest block of that span.
     */
    protected boolean placeLayeredColumn(LayeredDiskConfiguration config, WorldGenLevel level, RandomSource random, int maxY, int minY, BlockPos.MutableBlockPos pos) {
        for (int y = maxY; y > minY; y--) {
            pos.setY(y);
            if (config.target().test(level, pos)) {
                level.setBlock(pos, config.topStateProvider().getState(level, random, pos), 2);
                this.markAboveForPostProcessing(level, pos);
                pos.setY(y - 1);
                if (config.target().test(level, pos)) {
                    level.setBlock(pos, config.bottomStateProvider().getState(level, random, pos), 2);
                }
                return true;
            }
        }
        return false;
    }
}
