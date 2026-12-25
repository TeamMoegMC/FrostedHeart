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
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.DiskConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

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

        int radius = config.radius().sample(context.random());
        int outer = radius + 1;
        List<BoundingBox> structures = structurePieces(level, origin, outer);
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
                int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
                if (Math.abs(y - origin.getY()) > config.halfHeight()) {
                    continue;
                }
                BlockState cover = level.getBlockState(pos.set(x, y, z));
                if (!canClear(cover) || insideStructure(structures, pos)) {
                    continue;
                }
                pos.setY(y - 1);
                BlockState ground = level.getBlockState(pos);
                if (protectedBlock(ground) || !config.target().test(level, pos)
                        || insideStructure(structures, pos)) {
                    continue;
                }
                if (level.setBlock(pos, config.stateProvider().getState(level, context.random(), pos), 2)) {
                    placed = true;
                    pos.setY(y);
                    if (distanceSq <= radius * radius) {
                        level.setBlock(pos, config.stateProvider().getState(level, context.random(), pos), 2);
                    } else if (!cover.isAir() && !cover.canSurvive(level, pos)) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                    } else {
                        continue;
                    }
                    if (cover.getBlock() instanceof DoublePlantBlock
                            && level.getBlockState(pos.above()).is(cover.getBlock())) {
                        level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }
        }
        return placed;
    }

    private static boolean protectedBlock(BlockState state) {
        return state.hasBlockEntity() || !state.getFluidState().isEmpty()
                || state.is(BlockTags.FEATURES_CANNOT_REPLACE) || state.is(BlockTags.LOGS)
                || state.is(BlockTags.LEAVES) || state.is(BlockTags.SAPLINGS);
    }

    private static boolean canClear(BlockState state) {
        return state.isAir() || (!protectedBlock(state)
                && (state.is(Blocks.SNOW) || state.canBeReplaced()));
    }

    /** Collect piece bounds once per patch, including pieces crossing chunk borders. */
    private static List<BoundingBox> structurePieces(WorldGenLevel level, BlockPos origin, int radius) {
        var manager = level.getLevel().structureManager();
        if (level instanceof WorldGenRegion region) {
            manager = manager.forWorldGenRegion(region);
        }
        List<BoundingBox> boxes = new ArrayList<>();
        for (int x = (origin.getX() - radius) >> 4; x <= (origin.getX() + radius) >> 4; x++) {
            for (int z = (origin.getZ() - radius) >> 4; z <= (origin.getZ() + radius) >> 4; z++) {
                for (var start : manager.startsForStructure(new ChunkPos(x, z), structure -> true)) {
                    for (var piece : start.getPieces()) {
                        boxes.add(piece.getBoundingBox());
                    }
                }
            }
        }
        return boxes;
    }

    private static boolean insideStructure(List<BoundingBox> boxes, BlockPos pos) {
        for (var box : boxes) {
            if (box.isInside(pos)) {
                return true;
            }
        }
        return false;
    }
}
