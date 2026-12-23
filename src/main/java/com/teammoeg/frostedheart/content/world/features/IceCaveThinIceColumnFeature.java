package com.teammoeg.frostedheart.content.world.features;

import com.mojang.serialization.Codec;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** A vertical cylinder of thin ice clipped to the carved wall and its natural rock. */
public final class IceCaveThinIceColumnFeature extends Feature<NoneFeatureConfiguration> {
    public IceCaveThinIceColumnFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        if (!IceCaveIceBody.canRead(level, origin) || !level.getBlockState(origin).isAir()) return false;
        RandomSource random = context.random();
        BlockPos wall = IceCaveIceBody.findWall(level, origin, Direction.Plane.HORIZONTAL.getRandomDirection(random));
        if (wall == null) return false;
        return tryPlace(level, origin, wall, 4 + random.nextInt(13), 4 + random.nextInt(5), random);
    }

    /** Clips the cylinder to rock, preserving the original air and every ore inclusion. */
    static boolean tryPlace(WorldGenLevel level, BlockPos origin, BlockPos wall, int height, int diameter,
            RandomSource random) {
        BlockState ice = IceCaveThinIce.formation(random);
        IceCaveIceBody body = new IceCaveIceBody(level, origin);
        int radius = diameter / 2;
        int radiusSquared = diameter * diameter;
        int halfCell = 1 - diameter % 2;
        int exposedRows = 0;
        for (int dy = -height / 2; dy < height - height / 2; dy++) {
            boolean exposed = false;
            for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                int x = 2 * dx - halfCell;
                int z = 2 * dz - halfCell;
                if (x * x + z * z > radiusSquared) continue;
                BlockPos pos = wall.offset(dx, dy, dz);
                if (!IceCaveIceBody.canRead(level, pos)) return false;
                BlockState old = level.getBlockState(pos);
                if (old.is(FHBlocks.THIN_ICE_BLOCK.get())) return false;
                if (!IceCaveTerrain.stone(old) || !IceCaveIceBody.isBase(old)) continue;
                if (!body.add(pos, ice)) return false;
                if (!exposed) {
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        BlockPos neighbor = pos.relative(side);
                        if (IceCaveIceBody.canRead(level, neighbor) && level.getBlockState(neighbor).isAir()) {
                            exposed = true;
                            break;
                        }
                    }
                }
            }
            if (exposed) exposedRows++;
        }
        return exposedRows >= 4 && body.place();
    }
}
