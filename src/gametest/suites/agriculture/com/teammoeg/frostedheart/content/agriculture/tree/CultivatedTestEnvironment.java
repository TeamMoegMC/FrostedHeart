package com.teammoeg.frostedheart.content.agriculture.tree;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

/** Open-sky scene above natural terrain, independent of the template's underground origin. */
final class CultivatedTestEnvironment {
    private CultivatedTestEnvironment() {}

    static BlockPos origin(GameTestHelper helper) {
        var level = helper.getLevel();
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        BlockPos corner = helper.absolutePos(BlockPos.ZERO);
        int baseY = level.getMaxBuildHeight() - 48;
        BlockPos center = new BlockPos(corner.getX() + 9, baseY, corner.getZ() + 9);
        clearAbove(helper, center);
        return center;
    }

    /** Clears the same open-sky volume between cases that share a planting plot. */
    static void clearAbove(GameTestHelper helper, BlockPos center) {
        var level = helper.getLevel();
        for (BlockPos cell : BlockPos.betweenClosed(center.offset(-9, 0, -9),
                new BlockPos(center.getX() + 10, level.getMaxBuildHeight() - 1, center.getZ() + 10))) {
            if (!level.isEmptyBlock(cell)) level.setBlock(cell, Blocks.AIR.defaultBlockState(), 3);
        }
    }
}
