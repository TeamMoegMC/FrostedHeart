package com.teammoeg.frostedheart.content.world.features;

import com.mojang.serialization.Codec;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Places sparse crystals against underground stone walls with bounded local searches. */
public final class SaltpeterCrystalFeature extends Feature<NoneFeatureConfiguration> {
    public SaltpeterCrystalFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }
    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        var level = ctx.level();
        for (int attempt = 0; attempt < 48; attempt++) {
            BlockPos pos = ctx.origin().offset(ctx.random().nextInt(15)-7, ctx.random().nextInt(15)-7, ctx.random().nextInt(15)-7);
            if (pos.getY() >= 64 || !IceCaveSmallCrystalFeature.canSearch(level, pos)
                    || !level.isEmptyBlock(pos) || level.canSeeSky(pos)) continue;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos support = pos.relative(side);
                if (!IceCaveSmallCrystalFeature.canSearch(level, support)) continue;
                var base = level.getBlockState(support);
                if (!base.is(net.minecraftforge.common.Tags.Blocks.STONE)) continue;
                var state = FHBlocks.SALTPETER_CRYSTAL.get().defaultBlockState().setValue(AmethystClusterBlock.FACING, side.getOpposite());
                if (state.canSurvive(level, pos) && level.ensureCanWrite(pos)) {
                    level.setBlock(pos, state, 2);
                    return true;
                }
            }
        }
        return false;
    }
}
