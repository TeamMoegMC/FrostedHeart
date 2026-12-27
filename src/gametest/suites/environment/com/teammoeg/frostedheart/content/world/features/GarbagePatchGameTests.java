package com.teammoeg.frostedheart.content.world.features;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.world.FHFeatures;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.configurations.DiskConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedBlockStateProvider;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Exercises surface selection with the real ocean-floor heightmap above the test enclosure. */
@GameTestHolder("frostedheart_garbage_patch")
@PrefixGameTestTemplate(false)
public final class GarbagePatchGameTests {
    @GameTest(template = "phase0a_empty", timeoutTicks = 60)
    public static void surfaceAndObstacles(GameTestHelper helper) {
        var level = helper.getLevel();
        var anchor = helper.absolutePos(new BlockPos(9, 24, 9));
        int height = anchor.getY();
        for (BlockPos pos : BlockPos.betweenClosed(anchor.offset(-4, 0, -4), anchor.offset(4, 0, 4))) {
            height = Math.max(height, level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()));
        }
        var center = new BlockPos(anchor.getX(), height + 4, anchor.getZ());
        var pile = FHBlocks.GARBAGE_PILE.get();
        var config = new DiskConfiguration(RuleBasedBlockStateProvider.simple(pile),
                BlockPredicate.matchesBlocks(Blocks.STONE, Blocks.DIRT, Blocks.CHEST, Blocks.OAK_LOG),
                ConstantInt.of(3), 2);
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-4, -1, -4), center.offset(4, -1, 4))) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        }
        level.setBlock(center, Blocks.CHEST.defaultBlockState(), 2);
        level.setBlock(center.east(), Blocks.SNOW.defaultBlockState(), 2);
        level.setBlock(center.west().below(), Blocks.DIRT.defaultBlockState(), 2);
        level.setBlock(center.west(), Blocks.GRASS.defaultBlockState(), 2);
        level.setBlock(center.north(), Blocks.WATER.defaultBlockState(), 2);
        level.setBlock(center.south(), Blocks.OAK_LOG.defaultBlockState(), 2);
        level.setBlock(center.east(2), Blocks.BRICKS.defaultBlockState(), 2);
        level.setBlock(center.west(2).above(), Blocks.STONE.defaultBlockState(), 2);
        level.setBlock(center.west(3).above(2), Blocks.STONE.defaultBlockState(), 2);
        helper.assertTrue(FHFeatures.GARBAGE_PATCH.get().place(config, level,
                level.getChunkSource().getGenerator(), level.random, center), "Blocked center cancelled patch");
        helper.assertTrue(level.getBlockState(center.east()).is(pile)
                && level.getBlockState(center.east().below()).is(pile), "Snow and stone should be replaced");
        helper.assertTrue(level.getBlockState(center.west()).is(pile), "Grass should be replaced");
        helper.assertTrue(level.getBlockState(center.west(2).above(2)).is(pile)
                && level.getBlockState(center.west(3).above(2)).is(Blocks.STONE), "Slope cutoff");
        helper.assertTrue(level.getBlockState(center.east(4).below()).is(pile)
                && level.isEmptyBlock(center.east(4)), "Outer ring should be buried");
        helper.assertTrue(level.getBlockState(center).is(Blocks.CHEST)
                && level.getBlockState(center.north()).is(Blocks.WATER)
                && level.getBlockState(center.north().below()).is(Blocks.STONE)
                && level.getBlockState(center.south()).is(Blocks.OAK_LOG)
                && level.getBlockState(center.east(2)).is(Blocks.BRICKS), "Protected column changed");
        helper.succeed();
    }
}
