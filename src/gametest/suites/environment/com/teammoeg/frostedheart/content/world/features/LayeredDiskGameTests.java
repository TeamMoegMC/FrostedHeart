package com.teammoeg.frostedheart.content.world.features;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.world.FHFeatures;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedBlockStateProvider;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Checks the two-layer patches (thin ice over frozen clay or gravel) on level, raised and lowered ground. */
@GameTestHolder("frostedheart_layered_disk")
@PrefixGameTestTemplate(false)
public final class LayeredDiskGameTests {
    private static final int RADIUS = 3;

    @GameTest(template = "phase0a_empty", timeoutTicks = 60)
    public static void bottomLayerLiesUnderEveryTopBlock(GameTestHelper helper) {
        var level = helper.getLevel();
        // The heightmap placement hands the feature the first free block above the ground.
        var origin = helper.absolutePos(new BlockPos(9, 8, 9));
        var ground = FHBlocks.DIRT_PERMAFROST.get().defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-RADIUS, -4, -RADIUS), origin.offset(RADIUS, 3, RADIUS))) {
            level.setBlock(p, p.getY() < origin.getY() ? ground : Blocks.AIR.defaultBlockState(), 2);
        }
        var raised = origin.east(2);
        var lowered = origin.west(2);
        var overStone = origin.south(2);
        level.setBlock(raised, ground, 2);
        level.setBlock(lowered.below(), Blocks.AIR.defaultBlockState(), 2);
        level.setBlock(overStone.below(2), Blocks.STONE.defaultBlockState(), 2);

        var ice = FHBlocks.LAYERED_THIN_ICE.get();
        var clay = FHBlocks.CLAY_PERMAFROST.get();
        var config = new LayeredDiskConfiguration(RuleBasedBlockStateProvider.simple(ice),
                RuleBasedBlockStateProvider.simple(clay), BlockPredicate.matchesBlocks(ground.getBlock()),
                ConstantInt.of(RADIUS), 1);
        helper.assertTrue(FHFeatures.LAYERED_DISK.get().place(config, level,
                level.getChunkSource().getGenerator(), level.random, origin), "Patch was not placed");

        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-RADIUS, 0, -RADIUS), origin.offset(RADIUS, 0, RADIUS))) {
            if (p.distSqr(origin) > RADIUS * RADIUS || p.equals(raised) || p.equals(lowered) || p.equals(overStone)) continue;
            helper.assertTrue(level.getBlockState(p.below()).is(ice), "Level ground should end in ice");
            helper.assertTrue(level.getBlockState(p.below(2)).is(clay), "Ice on level ground has no clay below");
            helper.assertTrue(level.getBlockState(p.below(3)).is(ground.getBlock()), "Clay should be one block thick");
        }
        helper.assertTrue(level.getBlockState(raised).is(ice) && level.getBlockState(raised.below()).is(clay)
                && level.getBlockState(raised.below(2)).is(ground.getBlock()), "Raised column");
        helper.assertTrue(level.getBlockState(lowered.below(2)).is(ground.getBlock()), "Column outside the vertical span changed");
        helper.assertTrue(level.getBlockState(overStone.below()).is(ice)
                && level.getBlockState(overStone.below(2)).is(Blocks.STONE), "Blocks outside the target changed");
        helper.succeed();
    }
}
